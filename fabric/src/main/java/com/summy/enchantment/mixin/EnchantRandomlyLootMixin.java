package com.summy.enchantment.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.summy.enchantment.config.SummyEnchantmentConfig;
import com.summy.enchantment.registry.ModEnchantments;
import net.minecraft.enchantment.Enchantment;
import net.minecraft.loot.function.EnchantRandomlyLootFunction;
import net.minecraft.registry.entry.RegistryEntry;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.List;

@Mixin(EnchantRandomlyLootFunction.class)
public abstract class EnchantRandomlyLootMixin {
	@ModifyExpressionValue(method = "process", at = @At(value = "INVOKE",
			target = "Ljava/util/stream/Stream;toList()Ljava/util/List;"))
	private List<RegistryEntry<Enchantment>> summyEnchantment$hideDisabledSharpnessPlus(
			List<RegistryEntry<Enchantment>> candidates) {
		if (SummyEnchantmentConfig.get().enableCustomSharpness) {
			return candidates;
		}
		// 随机附魔书跳过原版的物品适用性检查，需要在实际抽取前排除锋利 Plus。
		return candidates.stream().filter(candidate -> !ModEnchantments.SHARPNESS_PLUS.matches(candidate)).toList();
	}
}
