package com.summy.enchantment.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.summy.enchantment.config.SummyEnchantmentConfig;
import com.summy.enchantment.registry.ModEnchantments;
import net.minecraft.core.Holder;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.level.storage.loot.functions.EnchantRandomlyFunction;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.List;

@Mixin(EnchantRandomlyFunction.class)
public abstract class EnchantRandomlyLootMixin {
	@ModifyExpressionValue(method = "run", at = @At(value = "INVOKE",
			target = "Ljava/util/stream/Stream;toList()Ljava/util/List;"))
	private List<Holder<Enchantment>> summyEnchantment$hideDisabledSharpnessPlus(
			List<Holder<Enchantment>> candidates) {
		if (SummyEnchantmentConfig.get().enableCustomSharpness) {
			return candidates;
		}
		// 随机附魔书跳过原版的物品适用性检查，需要在实际抽取前排除锋利 Plus。
		return candidates.stream().filter(candidate -> !ModEnchantments.SHARPNESS_PLUS.matches(candidate)).toList();
	}
}
