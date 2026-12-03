package com.summy.enchantment.mixin;

import net.minecraft.entity.Entity;
import net.minecraft.entity.effect.StatusEffects;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.summy.enchantment.SummyEnchantment;
import com.summy.enchantment.combat.CombatFormulas;
import com.summy.enchantment.combat.ExtraHit;
import com.summy.enchantment.config.SummyEnchantmentConfig;
import com.summy.enchantment.effect.StrengthRework;
import com.summy.enchantment.combat.EnchantmentEffects;
import com.summy.enchantment.compat.ExternalEnchantmentCompat;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.sugar.Local;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.boss.dragon.EnderDragonEntity;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 维护生物的 SE 战斗结算与旧力量效果迁移。 */
@Mixin(LivingEntity.class)
public abstract class LivingEntityMixin {
	@Shadow
	private boolean effectsChanged;
	@Inject(method = "damage(Lnet/minecraft/entity/damage/DamageSource;F)Z", at = @At("HEAD"))
	private void summyEnchantment$claimDragonHit(DamageSource source, float amount,
			CallbackInfoReturnable<Boolean> cir, @Share("seDragonHit") LocalRef<ExtraHit.DragonHit> hit) {
		hit.set(ExtraHit.claimParent((LivingEntity) (Object) this, source));
	}

	// 只改变本次伤害分支的判断值，实体原有的冷却和上一击记录留给后续普通攻击。
	@WrapOperation(method = "damage(Lnet/minecraft/entity/damage/DamageSource;F)Z", at = @At(value = "FIELD",
			target = "Lnet/minecraft/entity/LivingEntity;timeUntilRegen:I", opcode = Opcodes.GETFIELD))
	private int summyEnchantment$ignoreDragonCooldown(LivingEntity entity, Operation<Integer> original,
			@Share("seDragonHit") LocalRef<ExtraHit.DragonHit> hit) {
		ExtraHit.DragonHit dragonHit = hit.get();
		return dragonHit != null && dragonHit.bypassesCooldown() ? 0 : original.call(entity);
	}

	@WrapOperation(method = "damage(Lnet/minecraft/entity/damage/DamageSource;F)Z", at = @At(value = "FIELD",
			target = "Lnet/minecraft/entity/LivingEntity;timeUntilRegen:I", opcode = Opcodes.PUTFIELD))
	private void summyEnchantment$preserveDragonCooldown(LivingEntity entity, int cooldown, Operation<Void> original,
			@Share("seDragonHit") LocalRef<ExtraHit.DragonHit> hit) {
		ExtraHit.DragonHit dragonHit = hit.get();
		if (dragonHit == null || !dragonHit.bypassesCooldown()) {
			original.call(entity, cooldown);
		}
	}

	@WrapOperation(method = "damage(Lnet/minecraft/entity/damage/DamageSource;F)Z", at = @At(value = "FIELD",
			target = "Lnet/minecraft/entity/LivingEntity;lastDamageTaken:F", opcode = Opcodes.PUTFIELD))
	private void summyEnchantment$preserveDragonLastDamage(LivingEntity entity, float amount, Operation<Void> original,
			@Share("seDragonHit") LocalRef<ExtraHit.DragonHit> hit) {
		ExtraHit.DragonHit dragonHit = hit.get();
		if (dragonHit == null || !dragonHit.bypassesCooldown()) {
			original.call(entity, amount);
		}
	}

	@WrapOperation(method = "damage(Lnet/minecraft/entity/damage/DamageSource;F)Z", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/entity/LivingEntity;applyDamage(Lnet/minecraft/entity/damage/DamageSource;F)V"))
	private void summyEnchantment$measureDragonDamage(LivingEntity entity, DamageSource source, float amount,
			Operation<Void> original, @Share("seDragonHit") LocalRef<ExtraHit.DragonHit> hit) {
		ExtraHit.DragonHit extra = hit.get();
		if (extra == null) {
			original.call(entity, source, amount);
		} else {
			extra.measureDamage(() -> original.call(entity, source, amount));
		}
	}

	/** 死者之心的治疗缩放标记：避免"取消后重新回血"再次被缩放 */
	@Unique
	private boolean summyEnchantment$healRescaled;

	/**
	 * 灵动步伐：按几率完全无效化这次伤害。
	 *
	 * <p>放在 HEAD 且直接取消：虚空、指令等所有来源都能闪避，被闪避时连
	 * 无敌帧、击退与受伤动画都不会产生。
	 *
	 * <p>1.3.8 起同一个注入点先判<b>闪身步</b>：裤子带该附魔时，原版 {@code #minecraft:is_projectile}
	 * 标签内的伤害被完全免疫（末影人本体口径），并且因为是先判、直接取消，也不会消耗灵动步伐的随机数。
	 */
	@Inject(method = "damage(Lnet/minecraft/entity/damage/DamageSource;F)Z", at = @At("HEAD"), cancellable = true)
	private void summyEnchantment$nimbleStepsDodge(DamageSource source, float amount,
			CallbackInfoReturnable<Boolean> cir) {
		LivingEntity self = (LivingEntity) (Object) this;
		if (EnchantmentEffects.isPhaseStepImmune(self, source)) {
			EnchantmentEffects.spawnPhaseStepEffects(self);
			cir.setReturnValue(false);
			return;
		}
		if (EnchantmentEffects.rollNimbleSteps(self, source)) {
			cir.setReturnValue(false);
		}
	}

	/**
	 * 复仇：受伤且伤害真的落地时刷新"3 秒内伤害提高"的窗口。
	 */
	@Inject(method = "damage(Lnet/minecraft/entity/damage/DamageSource;F)Z", at = @At("RETURN"))
	private void summyEnchantment$markRevengeWindow(DamageSource source, float amount,
			CallbackInfoReturnable<Boolean> cir) {
		if (cir.getReturnValueZ()) {
			EnchantmentEffects.onDamaged((LivingEntity) (Object) this);
		}
	}

	/**
	 * 速食：缩短食物的使用时长（只动写进 {@code itemUseTimeLeft} 的那个值）。
	 *
	 * <p>调用点里 {@code activeItemStack} 已经赋值，所以这里用"当前正在使用的物品"判断，
	 * 双端执行同一段逻辑，进食节奏一致。
	 */
	@ModifyExpressionValue(
			method = "setCurrentHand(Lnet/minecraft/util/Hand;)V",
			at = @At(value = "INVOKE", target = "Lnet/minecraft/item/ItemStack;getMaxUseTime(Lnet/minecraft/entity/LivingEntity;)I")
	)
	private int summyEnchantment$quickEatUseTicks(int original) {
		LivingEntity self = (LivingEntity) (Object) this;
		ItemStack active = self.getActiveItem();
		return EnchantmentEffects.quickEatUseTicks(self, active, original);
	}

	@ModifyVariable(
			method = "addStatusEffect(Lnet/minecraft/entity/effect/StatusEffectInstance;Lnet/minecraft/entity/Entity;)Z",
			at = @At("HEAD"),
			argsOnly = true
	)
	private StatusEffectInstance summyEnchantment$convertLegacyStrengthOnAdd(StatusEffectInstance instance) {
		return StrengthRework.convertLegacy(instance);
	}

	@ModifyVariable(
			method = "setStatusEffect(Lnet/minecraft/entity/effect/StatusEffectInstance;Lnet/minecraft/entity/Entity;)V",
			at = @At("HEAD"),
			argsOnly = true
	)
	private StatusEffectInstance summyEnchantment$convertLegacyStrengthOnSet(StatusEffectInstance instance) {
		return StrengthRework.convertLegacy(instance);
	}

	@Inject(method = "readCustomDataFromNbt", at = @At("TAIL"))
	private void summyEnchantment$readStrength(NbtCompound tag, CallbackInfo ci) {
		LivingEntity self = (LivingEntity) (Object) this;
		if (!self.getWorld().isClient && StrengthRework.onVanillaRead(self)) {
			this.effectsChanged = true;
		}
	}

	@Inject(method = "onStatusEffectApplied", at = @At("TAIL"))
	private void summyEnchantment$applyStrengthModifierRule(StatusEffectInstance effect, Entity source, CallbackInfo ci) {
		if (effect.getEffectType() == StatusEffects.STRENGTH) {
			StrengthRework.syncAttackModifier((LivingEntity) (Object) this);
		}
	}

	@Inject(method = "onStatusEffectUpgraded", at = @At("TAIL"))
	private void summyEnchantment$updateStrengthModifierRule(StatusEffectInstance effect, boolean reapply,
			Entity source, CallbackInfo ci) {
		if (effect.getEffectType() == StatusEffects.STRENGTH) {
			StrengthRework.syncAttackModifier((LivingEntity) (Object) this);
		}
	}

	/** 死神祝福：受到伤害倍率（与其它受伤增减同乘区） */
	@ModifyVariable(
			method = "damage(Lnet/minecraft/entity/damage/DamageSource;F)Z",
			at = @At("HEAD"),
			argsOnly = true
	)
	private float summyEnchantment$deathsBlessingIncoming(float amount, DamageSource source) {
		LivingEntity self = (LivingEntity) (Object) this;
		float result = amount * EnchantmentEffects.deathsBlessingIncoming(self);
		// 玩家在难度换算前结算；龙分部的默认生物近战仍在原调用处结算。
		if (source != null && !(self instanceof PlayerEntity) && !(self instanceof EnderDragonEntity)) {
			result *= CombatFormulas.mobStrengthMultiplier(source, self);
		}
		// 1.3.7：死神祝福·造成侧改为"全类型"，统一在这里按攻击者结算（只算直接来源、排除定值真伤与自伤）。
		// 原来分散在近战/横扫、生物近战、矛刺、SR 斩击与投掷上的乘法已全部删除，避免重复叠加。
		// "抑制窗口"（1.3.7）里的伤害不再乘造成侧：SR 强力斩击整条链路按原设计不吃增伤乘区
		if (!EnchantmentEffects.isOutgoingSuppressed() && source != null
				&& source.getAttacker() instanceof LivingEntity attacker
				&& EnchantmentEffects.deathsBlessingOutgoingApplies(attacker, self, source)) {
			result *= EnchantmentEffects.deathsBlessingOutgoing(attacker);
		}
		return result;
	}

	/**
	 * 恶咒：直接在所有"设置生命值"的入口裁剪。
	 *
	 * <p>回血内部就是调 {@code setHealth}，在这里把超过 1 的值改成 1，
	 * 就不会出现"血量先升一帧、下一 tick 再压回"造成的红闪。
	 */
	@ModifyVariable(method = "setHealth(F)V", at = @At("HEAD"), argsOnly = true)
	private float summyEnchantment$calamityClampHealth(float value) {
		if (value <= 1.0F) {
			return value;
		}
		LivingEntity self = (LivingEntity) (Object) this;
		// 客户端血量以服务端同步为准。灵魂加护的短暂抑制无法跨线程共享，
		// 若客户端继续本地锁血，会把服务端刚同步的满血立即改回 1。
		if (self.getWorld().isClient) {
			return value;
		}
		// 构造期间（age == 0）装备栏还没建立，查附魔会 NPE（例如 Carpet/GCA 生成假玩家时），
		// 这里直接跳过；实体进入世界后由 tick 里的兜底逻辑负责压血。
		if (self.age <= 0) {
			return value;
		}
		try {
			if (EnchantmentEffects.isCalamityActive(self)
					&& !EnchantmentEffects.isCalamitySuppressed(self)) {
				return 1.0F;
			}
		} catch (Exception ignored) {
			// 实体状态还不完整时不做任何处理
		}
		return value;
	}

	/**
	 * 生命护盾：回复生命时按"实际回复量"累积护盾。
	 *
	 * <p>在 HEAD 处取回复前的血量，才能算出真正生效的回复量（满血时 heal 不产生护盾）。
	 *
	 * <p>生命修补（诅咒）：这次治疗若被用来修装备耐久，就把整段治疗取消掉
	 * （不回血、也不触发生命护盾等"基于回血"的联动）；没有可修的装备时照常回血。
	 * 满血时"实际回复量"为 0，但生命修补改为按<b>本次治疗量</b>换算耐久（见下），
	 * 于是满血喝治疗药水也能修装备，只是照旧不回血。
	 *
	 * <p>死者之心：先按配置把治疗量削掉一部分（默认 -50%），再走上面的流程——
	 * 用"取消后按缩放值重新回血"的写法，保证后面的每一处计算口径一致。
	 */
	@Inject(method = "heal(F)V", at = @At("HEAD"), cancellable = true)
	private void summyEnchantment$onHeal(float amount, CallbackInfo ci) {
		LivingEntity self = (LivingEntity) (Object) this;
		// 死者之心：缩放治疗量后重新进入本方法（第二次不再缩放，避免递归缩放）
		if (!this.summyEnchantment$healRescaled) {
			float factor = EnchantmentEffects.deadMansHeartHealFactor(self);
			if (factor < 1.0F) {
				this.summyEnchantment$healRescaled = true;
				try {
					self.heal(amount * factor);
				} finally {
					this.summyEnchantment$healRescaled = false;
				}
				ci.cancel();
				return;
			}
		}
		float health = self.getHealth();
		if (health <= 0.0F) {
			return;
		}
		float healed = Math.min(amount, self.getMaxHealth() - health);
		// 生命护盾/恶咒联动用"实际回复量"；生命修补用"本次治疗量"——
		// 满血时实际回复量是 0，此时按原始治疗量换算，满血也能修耐久。
		float mendingFuel = healed > 0.0F ? healed : amount;
		// 生命修补：修到耐久就吞掉这次治疗（优先级保持在生命护盾之前）
		if (mendingFuel > 0.0F) {
			int repaired = EnchantmentEffects.repairWithLifeMending(self, mendingFuel);
			if (repaired > 0) {
				if (SummyEnchantmentConfig.get().debugLogs) {
					SummyEnchantment.LOGGER.info(
							"[SE] 生命修补：治疗 {} 被用于修复 {} 点耐久（本次不累积生命护盾，Apotheosis 生命修补={}，SE 优先）",
							healed > 0.0F ? healed : amount, repaired,
							ExternalEnchantmentCompat.hasApotheosisLifeMending(self));
				}
				ci.cancel();
				return;
			}
		}
		if (healed <= 0.0F) {
			// 满血且没修到任何耐久：与之前一样，不累积护盾、不触发恶咒压血
			return;
		}
		EnchantmentEffects.onHeal(self, healed);
		// 恶咒：同一个 tick 内就把血量压回 1，避免客户端看到"回血又掉血"的闪烁
		EnchantmentEffects.applyCalamity(self);
	}

	/**
	 * 不死者加护：在护甲与保护附魔减伤之后、伤害吸收之前扣掉固定的点数（手持不死图腾时生效）。
	 *
	 * <p>{@code modifyAppliedDamage} 正好是"护甲/保护都算完"的那一步，返回值会被
	 * 立刻用于扣吸收值与血量，所以这里改返回值就是"最终伤害 -N"。
	 */
	@ModifyReturnValue(method = "modifyAppliedDamage(Lnet/minecraft/entity/damage/DamageSource;F)F", at = @At("RETURN"))
	private float summyEnchantment$undyingGraceReduction(float original) {
		LivingEntity self = (LivingEntity) (Object) this;
		float reduction = EnchantmentEffects.undyingGraceReduction(self);
		return reduction <= 0.0F ? original : Math.max(0.0F, original - reduction);
	}

	/**
	 * 藏剑破甲（1.3.8 增补）：这一刀带藏剑加成时，按充能进度把"被护甲扣掉的那部分"补回去。
	 *
	 * <p>{@code applyArmorToDamage} 只算"护甲 + 韧性"（原版 {@code DamageUtil.getDamageLeft}），
	 * 保护附魔在下一层 {@code modifyAppliedDamage} 里才结算——所以这里按比例补回只会削掉护甲层，
	 * 保护、抗性、伤害吸收照常生效。窗口外（比例 0）完全不动原来的返回值。
	 */
	@ModifyReturnValue(
			method = "applyArmorToDamage(Lnet/minecraft/entity/damage/DamageSource;F)F",
			at = @At("RETURN")
	)
	private float summyEnchantment$hiddenBladePierceArmor(float reduced,
			@Local(argsOnly = true) float incoming) {
		float pierce = EnchantmentEffects.hiddenBladePierceRatio();
		if (pierce <= 0.0F || reduced >= incoming) {
			return reduced;
		}
		// 被护甲扣掉的量按比例还回去：pierce = 1 时护甲减免归零
		return reduced + (incoming - reduced) * Math.min(1.0F, pierce);
	}

	/**
	 * 每 tick 维护装备附魔带来的属性（生命提升、迅捷打击）与恶咒的锁血。
	 *
	 * <p>恶咒刻意放在这里而非伤害流程：回血逻辑（含生命护盾）先正常执行，
	 * 随后血量被压回 1，因此"基于回血"的联动依然成立。
	 */
	@Inject(method = "tick()V", at = @At("TAIL"))
	private void summyEnchantment$tickEquipmentEffects(CallbackInfo ci) {
		LivingEntity self = (LivingEntity) (Object) this;
		// 客户端的属性完全由服务端同步，不必再本地算一遍：
		// 这一块是所有可见实体每 tick 都要跑的，放在客户端纯属冗余开销。
		if (self.getWorld().isClient) {
			return;
		}
		StrengthRework.syncAttackModifier(self);
		EnchantmentEffects.updateEquipmentAttributes(self);
		EnchantmentEffects.applyCalamity(self);
		// 生命护盾：数值存在属性里，所以每 tick 的维护改由这里驱动（内部有快速早退）
		EnchantmentEffects.tickLifeShield(self);
	}
}
