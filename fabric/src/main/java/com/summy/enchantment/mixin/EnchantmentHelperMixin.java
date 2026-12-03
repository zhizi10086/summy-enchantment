package com.summy.enchantment.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.sugar.Local;
import com.summy.enchantment.compat.BowCrossbowCompat;
import com.summy.enchantment.config.SummyEnchantmentConfig;
import com.summy.enchantment.registry.ModEnchantments;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import net.minecraft.enchantment.Enchantment;
import net.minecraft.enchantment.EnchantmentHelper;
import net.minecraft.enchantment.EnchantmentLevelEntry;
import net.minecraft.enchantment.Enchantments;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.entry.RegistryEntry;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 1.21.1 随机可选范围的配置补丁。
 */
@Mixin(EnchantmentHelper.class)
public abstract class EnchantmentHelperMixin {
	// 只过滤实际参与效果结算的条目，旧装备的附魔组件和等级保持原样。
	@ModifyExpressionValue(
			method = {
					"forEachEnchantment(Lnet/minecraft/item/ItemStack;Lnet/minecraft/enchantment/EnchantmentHelper$Consumer;)V",
					"forEachEnchantment(Lnet/minecraft/item/ItemStack;Lnet/minecraft/entity/EquipmentSlot;Lnet/minecraft/entity/LivingEntity;Lnet/minecraft/enchantment/EnchantmentHelper$ContextAwareConsumer;)V"
			},
			at = @At(value = "INVOKE", target = "Lnet/minecraft/component/type/ItemEnchantmentsComponent;getEnchantmentEntries()Ljava/util/Set;")
	)
	private static Set<Object2IntMap.Entry<RegistryEntry<Enchantment>>> summyEnchantment$filterCrossWeaponEffects(
			Set<Object2IntMap.Entry<RegistryEntry<Enchantment>>> entries,
			@Local(argsOnly = true) ItemStack weapon) {
		if (SummyEnchantmentConfig.get().enableCrossbowCompat || entries.isEmpty()
				|| !(weapon.isOf(Items.BOW) || weapon.isOf(Items.CROSSBOW))) {
			return entries;
		}
		Set<Object2IntMap.Entry<RegistryEntry<Enchantment>>> filtered = new LinkedHashSet<>(entries);
		filtered.removeIf(entry -> BowCrossbowCompat.isCrossWeaponEnchantment(weapon, entry.getKey()::matchesKey));
		return filtered;
	}

	@ModifyReturnValue(
			method = "getPossibleEntries(ILnet/minecraft/item/ItemStack;Ljava/util/stream/Stream;)Ljava/util/List;",
			at = @At("RETURN")
	)
	private static List<EnchantmentLevelEntry> summyEnchantment$filterSharpness(
			List<EnchantmentLevelEntry> original) {
		boolean enabled = SummyEnchantmentConfig.get().enableCustomSharpness;
		List<EnchantmentLevelEntry> filtered = new ArrayList<>(original.stream()
				.filter(entry -> enabled ? !entry.enchantment.matchesKey(Enchantments.SHARPNESS)
						: !ModEnchantments.SHARPNESS_PLUS.matches(entry.enchantment))
				.toList());
		return filtered.size() == original.size() ? original : filtered;
	}
}
