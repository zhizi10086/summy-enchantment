package com.summy.enchantment.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.summy.enchantment.compat.BowCrossbowCompat;
import com.summy.enchantment.config.SummyEnchantmentConfig;
import com.summy.enchantment.registry.EnchantmentRef;
import com.summy.enchantment.registry.ModEnchantments;
import net.minecraft.core.Holder;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * 1.21.1 附魔动态定义中的兼容性补丁。
 */
@Mixin(Enchantment.class)
public abstract class EnchantmentMixin {
	@ModifyReturnValue(method = "areCompatible", at = @At("RETURN"))
	private static boolean summyEnchantment$applyPairCompatibility(boolean original,
			Holder<Enchantment> first, Holder<Enchantment> second) {
		SummyEnchantmentConfig config = SummyEnchantmentConfig.get();
		// 只改变当前这一对，保留同一物品上其余附魔的独立判定。
		if (config.enableInfinityMending
				&& ((first.is(Enchantments.INFINITY) && second.is(Enchantments.MENDING))
						|| (first.is(Enchantments.MENDING) && second.is(Enchantments.INFINITY)))) {
			return true;
		}
		if (config.enableCustomSharpness
				&& ((first.is(Enchantments.SHARPNESS) && ModEnchantments.SHARPNESS_PLUS.matches(second))
						|| (second.is(Enchantments.SHARPNESS) && ModEnchantments.SHARPNESS_PLUS.matches(first)))) {
			return false;
		}
		return original;
	}

	@ModifyReturnValue(method = {
			"canEnchant(Lnet/minecraft/world/item/ItemStack;)Z",
			"isSupportedItem(Lnet/minecraft/world/item/ItemStack;)Z"
	}, at = @At("RETURN"))
	private boolean summyEnchantment$applyItemCompatibility(boolean original, ItemStack stack) {
		Enchantment self = (Enchantment) (Object) this;
		SummyEnchantmentConfig config = SummyEnchantmentConfig.get();
		if (!config.enableCustomSharpness && ModEnchantments.SHARPNESS_PLUS.matchesValue(self)) {
			return false;
		}
		// 铁砧、指令与原版适用范围检查使用相同的开关。
		return BowCrossbowCompat.isCrossWeaponEnchantment(stack, key -> EnchantmentRef.valueMatches(self, key))
				? config.enableCrossbowCompat : original;
	}

	@ModifyReturnValue(method = "getMaxLevel()I", at = @At("RETURN"))
	private int summyEnchantment$configuredMaxLevel(int original) {
		Enchantment self = (Enchantment) (Object) this;
		SummyEnchantmentConfig config = SummyEnchantmentConfig.get();
		if (config.enableProtectionLevel5
				&& EnchantmentRef.valueMatches(self, Enchantments.PROTECTION)) {
			return config.protectionMaxLevel;
		}
		if (ModEnchantments.SHARPNESS_PLUS.matchesValue(self)) {
			return config.enableCustomSharpness ? config.sharpnessMaxLevel : original;
		}
		return original;
	}
}
