package com.summy.enchantment.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.summy.enchantment.combat.ExperienceMath;
import com.summy.enchantment.config.SummyEnchantmentConfig;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.inventory.DataSlot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 铁砧：消耗经验点数而不是等级，并移除"过于昂贵"。
 *
 * <p>铁砧先完成等级费用计算，再把结果与换算后的点数一起同步。取出判定与扣费均使用点数。
 */
@Mixin(AnvilMenu.class)
public abstract class AnvilScreenHandlerMixin {
	/** 原版把成本放在同步数据槽里（Mojang 名 cost），这里直接改写它的值 */
	@Shadow
	@Final
	private DataSlot cost;

	/** 等待 Allurement 应用封顶和重命名费用，再同步最终点数。 */
	@Inject(method = "createResult", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/inventory/AnvilMenu;broadcastChanges()V"))
	private void summyEnchantment$convertCostToPoints(CallbackInfo ci) {
		if (!SummyEnchantmentConfig.get().enableAnvilXpCost) {
			return;
		}
		int current = this.cost.get();
		if (current <= 0) {
			return;
		}
		// 成本封顶：反复使用同一件物品时原版成本会按 ×2+1 增长，这里把"等级"夹到上限，
		// 保证成本最多停在 anvil_max_cost_level 对应的点数（默认 30 级 = 1395 点），
		// 玩家只要有这些点数就一定取得出来，不会出现"越用越贵到用不了"。
		int level = Math.min(current, SummyEnchantmentConfig.get().anvilMaxCostLevel);
		int points = ExperienceMath.totalPointsForLevel(level);
		if (points != current) {
			this.cost.set(points);
		}
	}

	/** 取出判定：经验点数足够即可（原版判的是等级） */
	@Inject(method = "mayPickup(Lnet/minecraft/world/entity/player/Player;Z)Z", at = @At("HEAD"), cancellable = true)
	private void summyEnchantment$mayPickupWithPoints(Player player, boolean allowSecondSlot,
			CallbackInfoReturnable<Boolean> cir) {
		if (!SummyEnchantmentConfig.get().enableAnvilXpCost) {
			return;
		}
		int cost = ((AnvilMenu) (Object) this).getCost();
		// 可支付点数取"等级+进度折算"与累计计数中的较大者：
		// totalExperience 只是累计获得量，/xp … levels 这类命令只改等级不会同步它，
		// 用它判定会出现"1000 级却付不起 55 点"。扣费走 addExperience，本就会逐级往下扣，
		// 所以按等级折算才是玩家真正付得起的上限。
		int spendable = Math.max(player.totalExperience,
				ExperienceMath.spendablePoints(player.experienceLevel, player.experienceProgress));
		cir.setReturnValue((player.getAbilities().instabuild || spendable >= cost) && cost > 0);
	}

	/** SE 开启时扣一次点数，关闭时把扣费交回原版或已包装此调用的模组。 */
	@WrapOperation(
			method = "onTake(Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/item/ItemStack;)V",
			at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/player/Player;giveExperienceLevels(I)V")
	)
	private void summyEnchantment$payWithPoints(Player player, int costChange, Operation<Void> original) {
		if (SummyEnchantmentConfig.get().enableAnvilXpCost) {
			player.giveExperiencePoints(costChange);
		} else {
			original.call(player, costChange);
		}
	}

	/** 仅让纯重命名的截断比较和清空结果的比较通过，保留数据槽中的实际等级费用。 */
	@ModifyExpressionValue(method = "createResult", at = {
			@At(value = "INVOKE", target = "Lnet/minecraft/world/inventory/DataSlot;get()I", ordinal = 0),
			@At(value = "INVOKE", target = "Lnet/minecraft/world/inventory/DataSlot;get()I", ordinal = 1)
	}, require = 2)
	private int summyEnchantment$skipLevelLimitChecks(int current) {
		return SummyEnchantmentConfig.get().enableAnvilXpCost ? 0 : current;
	}
}
