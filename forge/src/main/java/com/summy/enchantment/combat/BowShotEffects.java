package com.summy.enchantment.combat;

import com.summy.enchantment.SummyEnchantment;
import com.summy.enchantment.config.SummyEnchantmentConfig;
import com.summy.enchantment.network.ConfigSync;
import com.summy.enchantment.registry.ModEnchantments;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.item.ItemStack;

/**
 * 1.21.1 弓类武器在箭矢生成后的统一效果入口。
 */
public final class BowShotEffects {
	private BowShotEffects() {
	}

	public static void applyAfterArrowSpawn(ItemStack bow, AbstractArrow arrow, int drawTicks) {
		if (EnchantmentEffects.hasEndlessQuiver(bow)) {
			arrow.pickup = AbstractArrow.Pickup.CREATIVE_ONLY;
			if (SummyEnchantmentConfig.get().debugLogs) {
				SummyEnchantment.LOGGER.info("[SE] 无尽箭袋：主箭 pickup={}，类型={}",
						arrow.pickup, arrow.getType());
			}
		}
		applyArrowTraits(bow, arrow, drawTicks);
		// 由原版按附魔生成所有箭矢，每支箭只附加命中标记。
		if (SummyEnchantmentConfig.get().enableCrossbowCompat) {
			EnchantmentEffects.markMultishotArrow(bow, arrow);
		}
		if (EnchantmentEffects.rollPhantomArrow(bow)) {
			EnchantmentEffects.markExtraHitArrow(arrow);
			EnchantmentEffects.spawnExtraArrow(arrow);
		}
	}

	private static void applyArrowTraits(ItemStack bow, AbstractArrow arrow, int drawTicks) {
		SummyEnchantmentConfig config = SummyEnchantmentConfig.get();
		if (config.enableLightness && ModEnchantments.LIGHTNESS != null) {
			int level = ModEnchantments.LIGHTNESS.level(bow);
			if (level > 0) {
				ArrowTraits.setServerLightness(arrow, level);
				ConfigSync.sendArrowLightness(arrow, level);
			}
		}
		if (config.enableSkyWish && ModEnchantments.SKY_WISH != null
				&& ModEnchantments.SKY_WISH.level(bow) > 0) {
			float bonus = (float) Math.min(config.skyWishBonusPerTick * drawTicks, config.skyWishMaxBonus);
			if (bonus > 0.0F) {
				arrow.setBaseDamage(arrow.getBaseDamage() * (1.0D + bonus));
			}
		}
		if (config.enableDeathEye && ModEnchantments.DEATH_EYE != null
				&& ModEnchantments.DEATH_EYE.level(bow) > 0
				&& arrow.getOwner() instanceof LivingEntity shooter) {
			ArrowTraits.markDeathEye(arrow, shooter);
		}
	}
}
