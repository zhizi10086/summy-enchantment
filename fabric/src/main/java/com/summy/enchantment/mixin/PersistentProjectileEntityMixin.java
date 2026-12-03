package com.summy.enchantment.mixin;

import com.summy.enchantment.combat.EnchantmentEffects;
import com.summy.enchantment.combat.ArrowTraits;
import com.summy.enchantment.combat.ExtraHit;
import com.summy.enchantment.compat.SummyEnchantmentScriptHooks;
import com.summy.enchantment.config.ArrowParticleStyle;
import com.summy.enchantment.config.CustomParticle;
import com.summy.enchantment.network.CustomParticleSync;
import com.summy.enchantment.network.ParticlePreferences;
import net.minecraft.nbt.NbtCompound;
import com.summy.enchantment.particle.ArrowParticleCarrier;
import com.summy.enchantment.particle.ArrowParticleTrails;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.data.TrackedData;
import net.minecraft.entity.projectile.PersistentProjectileEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.hit.EntityHitResult;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 让"第二支箭"也能生效。
 *
 * <p>原版 {@code LivingEntity.damage} 里有一条硬规则：受击冷却期内、这次伤害不高于上次时
 * 直接返回 false（完全免疫）。所以同一 tick 射出的第二支箭（幻影箭额外箭、多重射击的
 * 第 2/3 支）默认打不出伤害。
 *
 * <p>需要生效的箭在生成时被打了命令 tag：命中前先清掉目标的受击冷却，让原版照常结算。
 *
 * <p>另外这里让箭携带"射手选定的箭矢粒子档位"：1.20.1 的客户端拿不到"这支箭是谁射的"
 * （出生包不带 NBT），所以档位必须写在箭本体上才能让其他玩家看到。
 *
 * <p>档位借用了原版同步字节 {@code PROJECTILE_FLAGS} 里没被用到的 4 个高位
 * （暴击/无碰撞/弩箭只占低 3 位）。这样不必新增同步字段——新增字段会让原版
 * 字段的 id 整体后移，客户端进原版服务器时会读错数据。
 */
@Mixin(PersistentProjectileEntity.class)
public abstract class PersistentProjectileEntityMixin implements ArrowParticleCarrier {
	@Unique
	private CustomParticle summyEnchantment$customParticle;

	@Override
	public CustomParticle summyEnchantment$getCustomParticle() {
		return summyEnchantment$customParticle == null ? CustomParticle.EMPTY : summyEnchantment$customParticle;
	}

	@Override
	public void summyEnchantment$setCustomParticle(CustomParticle particle) {
		summyEnchantment$customParticle = particle == null ? CustomParticle.EMPTY : particle;
		CustomParticleSync.broadcastArrow((PersistentProjectileEntity) (Object) this);
	}

	@Inject(method = "writeCustomDataToNbt", at = @At("TAIL"))
	private void summyEnchantment$saveParticleSnapshot(NbtCompound tag, CallbackInfo ci) {
		int style = summyEnchantment$getParticleStyle();
		if (style == ArrowParticleStyle.UNSET) return;
		tag.putInt("SummyParticleStyle", style);
		CustomParticle particle = summyEnchantment$getCustomParticle();
		tag.putString("SummyParticleId", particle.id());
		tag.putString("SummyParticleParameters", particle.parameters());
	}

	@Inject(method = "readCustomDataFromNbt", at = @At("TAIL"))
	private void summyEnchantment$loadParticleSnapshot(NbtCompound tag, CallbackInfo ci) {
		if (!tag.contains("SummyParticleStyle")) return;
		int style = tag.getInt("SummyParticleStyle");
		summyEnchantment$setParticleStyle(style >= 0 && style < ArrowParticleStyle.COUNT ? style : ArrowParticleStyle.UNSET);
		try {
			summyEnchantment$setCustomParticle(new CustomParticle(tag.getString("SummyParticleId"), tag.getString("SummyParticleParameters")));
		} catch (IllegalArgumentException exception) {
			summyEnchantment$setCustomParticle(CustomParticle.EMPTY);
		}
	}

	@Shadow
	@Final
	private static TrackedData<Byte> PROJECTILE_FLAGS;
	/** 原版"已插在方块里"标记（protected 字段，没有对应的 getter，用 @Shadow 读） */
	@Shadow
	protected boolean inGround;

	/** 档位占用的 4 个高位（8 / 16 / 32 / 64） */
	@Unique
	private static final int ENCHANTMENT_REFORGED$STYLE_MASK = 8 | 16 | 32 | 64;
	@Unique
	private static final int ENCHANTMENT_REFORGED$STYLE_SHIFT = 3;

	/**
	 * 用射手构造的投掷物（弓、弩、三叉戟等）继承射手的粒子档位。
	 *
	 * <p>在构造函数末尾写入，实体出生包就会把该值带给所有客户端；
	 * 客户端侧这张档位表恒为空，所以这里在客户端不生效。
	 */
	@Inject(
			method = "<init>(Lnet/minecraft/entity/EntityType;Lnet/minecraft/entity/LivingEntity;Lnet/minecraft/world/World;Lnet/minecraft/item/ItemStack;Lnet/minecraft/item/ItemStack;)V",
			at = @At("TAIL")
	)
	private void summyEnchantment$inheritShooterParticleStyle(EntityType<?> type, LivingEntity shooter,
			World world, ItemStack pickupItem, ItemStack weapon, CallbackInfo ci) {
		if (shooter == null) {
			return;
		}
		int style = ParticlePreferences.styleOf(shooter.getUuid());
		if (style != ArrowParticleStyle.UNSET) {
			summyEnchantment$setParticleStyle(style);
			summyEnchantment$setCustomParticle(ParticlePreferences.customParticle(shooter.getUuid(), ParticlePreferences.Channel.ARROW));
		}
	}

	@Override
	public int summyEnchantment$getParticleStyle() {
		int code = (summyEnchantment$rawFlags() & ENCHANTMENT_REFORGED$STYLE_MASK)
				>> ENCHANTMENT_REFORGED$STYLE_SHIFT;
		// 0 表示这支箭没有携带射手档位
		return code == 0 ? ArrowParticleStyle.UNSET : code - 1;
	}

	@Override
	public void summyEnchantment$setParticleStyle(int style) {
		int code = style == ArrowParticleStyle.UNSET
				? 0
				: Math.max(0, Math.min(ArrowParticleStyle.COUNT - 1, style)) + 1;
		int flags = summyEnchantment$rawFlags() & ~ENCHANTMENT_REFORGED$STYLE_MASK;
		flags |= (code << ENCHANTMENT_REFORGED$STYLE_SHIFT) & ENCHANTMENT_REFORGED$STYLE_MASK;
		((Entity) (Object) this).getDataTracker().set(PROJECTILE_FLAGS, (byte) flags);
	}

	@Override
	public boolean summyEnchantment$isInGround() {
		return this.inGround;
	}

	/** 原版同步字节的原始值（无符号） */
	@Unique
	private int summyEnchantment$rawFlags() {
		return ((Entity) (Object) this).getDataTracker().get(PROJECTILE_FLAGS) & 0xFF;
	}

	@Inject(method = "onEntityHit", at = @At("HEAD"))
	private void summyEnchantment$ensureExtraHit(EntityHitResult hitResult, CallbackInfo ci) {
		Entity self = (Entity) (Object) this;
		if (EnchantmentEffects.isExtraHitArrow(self) && hitResult.getEntity() instanceof LivingEntity target) {
			target.timeUntilRegen = 0;
		}
	}

	/** 远距离显示：服务端给开启该开关的观者代发轨迹粒子（客户端侧由本地渲染负责） */
	@Inject(method = "tick", at = @At("TAIL"))
	private void summyEnchantment$serverParticleTrail(CallbackInfo ci) {
		ArrowParticleTrails.tickServerTrail((PersistentProjectileEntity) (Object) this);
	}

	/**
	 * 轻盈：按本次 tick 实际准备施加的重力缩放，而不是抢占重力常量。
	 *
	 * <p>其它模组可能先把 {@code 0.05} 改成别的值，例如 Twilight Dusk 会把幻影箭
	 * 的常量减半。包装最终的速度写入可以读取"当前纵向速度 - 原方法准备写入的速度"
	 * 得到本次实际重力，再乘 SE 轻盈倍率。这样双方改为乘算共存，也不会再与
	 * {@code @ModifyConstant} 争同一个字节码常量。
	 */
	@WrapOperation(
			method = "tick",
			at = @At(
					value = "INVOKE",
					target = "Lnet/minecraft/entity/projectile/PersistentProjectileEntity;applyGravity()V"
			)
	)
	private void summyEnchantment$lightnessGravity(PersistentProjectileEntity arrow,
			Operation<Void> original) {
		Vec3d currentVelocity = arrow.getVelocity();
		original.call(arrow);
		Vec3d proposedVelocity = arrow.getVelocity();
		double effectiveGravity = currentVelocity.y - proposedVelocity.y;
		Vec3d adjustedVelocity = new Vec3d(proposedVelocity.x,
				currentVelocity.y - effectiveGravity * ArrowTraits.gravityFactor(arrow),
				proposedVelocity.z);
		arrow.setVelocity(adjustedVelocity);
	}

	/**
	 * 死亡之眼（1.3.7）：整箭落空结算 + 实体移除时清表。
	 *
	 * <p><b>硬规则</b>：只有"整段飞行未命中任何生物"且已插地 / 已移除的箭才掷清空概率；
	 * 命中过生物（包含穿透一箭多目标）后落地一律不掷、不清空。
	 */
	@Inject(method = "tick", at = @At("TAIL"))
	private void summyEnchantment$settleDeathEye(CallbackInfo ci) {
		PersistentProjectileEntity self = (PersistentProjectileEntity) (Object) this;
		if (self.getWorld().isClient) {
			return;
		}
		if (ArrowTraits.hasDeathEye(self) && !ArrowTraits.hitLiving(self.getId())
				&& (this.inGround || self.isRemoved()) && ArrowTraits.markSettled(self.getId())) {
			ArrowTraits.recordMiss(self);
		}
		if (self.isRemoved()) {
			ArrowTraits.forget(self.getId());
		}
	}

	/**
	 * 档位补写（1.3.5）：覆盖"先构造出实体、之后才 {@code setOwner(player)}"的自定义发射路径。
	 *
	 * <p>本树原本只在构造器末尾继承档位，所以那条路径上的箭不携带档位、整条粒子链路都不介入。
	 * 这里在服务端前 200 tick 内做一次幂等补写：箭类 + 档位仍未知 + owner 是已登记档位的玩家 → 写入一次。
	 * 写入后 {@code getParticleStyle() != UNSET}，后续 tick 自然短路。
	 */
	@Inject(method = "tick", at = @At("HEAD"))
	private void summyEnchantment$backfillShooterStyle(CallbackInfo ci) {
		PersistentProjectileEntity self = (PersistentProjectileEntity) (Object) this;
		if (self.getWorld().isClient || self.age > 200) {
			return;
		}
		if (summyEnchantment$getParticleStyle() != ArrowParticleStyle.UNSET) {
			return;
		}
		if (!(self.getOwner() instanceof ServerPlayerEntity shooter)) {
			return;
		}
		if (!ArrowParticleTrails.isArrow(self)) {
			return;
		}
		int style = ParticlePreferences.styleOf(shooter.getUuid());
		if (style != ArrowParticleStyle.UNSET) {
			summyEnchantment$setParticleStyle(style);
			summyEnchantment$setCustomParticle(ParticlePreferences.customParticle(shooter.getUuid(), ParticlePreferences.Channel.ARROW));
		}
	}

	/**
	 * 结算死亡之眼倍率，并记录这一次投射物伤害的真实结果。
	 *
	 * <p>额外箭只在命中入口前清一次受伤冷却；若伤害事件或保护规则仍返回失败，
	 * 不再次调用伤害管线，避免一次命中重复触发第三方事件。
	 */
	@WrapOperation(
			method = "onEntityHit",
			at = @At(
					value = "INVOKE",
					target = "Lnet/minecraft/entity/Entity;damage(Lnet/minecraft/entity/damage/DamageSource;F)Z"
			)
	)
	private boolean summyEnchantment$adjustProjectileHit(Entity target, DamageSource source, float amount,
			Operation<Boolean> original) {
		PersistentProjectileEntity self = (PersistentProjectileEntity) (Object) this;
		// 死亡之眼（1.3.7）：命中时先用"当前层数"放大本次伤害（穿透一箭多目标时每个目标各结算一次）
		float deathEyeMultiplier = ArrowTraits.deathEyeMultiplier(self);
		float adjusted = amount * deathEyeMultiplier;
		boolean extraHit = EnchantmentEffects.isExtraHitArrow(self);
		ExtraHit.DragonHit dragonHit = ExtraHit.forDragonPart(target, source, extraHit);
		boolean hit = dragonHit == null ? original.call(target, source, adjusted)
				: dragonHit.run(() -> original.call(target, source, adjusted));
		// 龙分部用父龙生命的实际扣减判断，普通生物仍按原命中规则结算。
		if (dragonHit == null ? hit && target instanceof LivingEntity : dragonHit.lostHealth()) {
			ArrowTraits.recordHit(self, target);
		}
		if (!self.getWorld().isClient) {
			LivingEntity attacker = source.getAttacker() instanceof LivingEntity living ? living : null;
			SummyEnchantmentScriptHooks.fireProjectileSettled(
					"arrow", attacker, target, self, ItemStack.EMPTY, source, amount, adjusted,
					dragonHit == null ? hit : dragonHit.landed(), extraHit, deathEyeMultiplier,
					0.0F, 0.0F, false);
		}
		return hit;
	}
}
