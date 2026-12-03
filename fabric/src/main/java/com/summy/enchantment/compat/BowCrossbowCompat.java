package com.summy.enchantment.compat;

import com.summy.enchantment.registry.ModEnchantments;
import net.minecraft.enchantment.Enchantment;
import net.minecraft.enchantment.Enchantments;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.RegistryKey;

import java.util.function.Predicate;

public final class BowCrossbowCompat {
	private BowCrossbowCompat() {
	}

	/** 互通开关管理的附魔与武器组合，原版对应武器不会命中。 */
	public static boolean isCrossWeaponEnchantment(ItemStack weapon, Predicate<RegistryKey<Enchantment>> matches) {
		if (weapon.isOf(Items.CROSSBOW)) {
			return matches.test(Enchantments.POWER) || matches.test(Enchantments.INFINITY)
					|| matches.test(Enchantments.FLAME) || matches.test(Enchantments.PUNCH)
					|| matches.test(ModEnchantments.ARROW_VELOCITY.key())
					|| matches.test(ModEnchantments.PHANTOM_ARROW.key())
					|| matches.test(ModEnchantments.ENDLESS_QUIVER.key());
		}
		return weapon.isOf(Items.BOW) && (matches.test(Enchantments.MULTISHOT) || matches.test(Enchantments.PIERCING));
	}
}
