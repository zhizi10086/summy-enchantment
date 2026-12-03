package com.summy.enchantment.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.sugar.Local;
import com.summy.enchantment.compat.BowCrossbowCompat;
import com.summy.enchantment.config.SummyEnchantmentConfig;
import com.summy.enchantment.registry.ModEnchantments;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.EnchantmentInstance;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.core.Holder;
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
					"runIterationOnItem(Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/enchantment/EnchantmentHelper$EnchantmentVisitor;)V",
					"runIterationOnItem(Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/entity/EquipmentSlot;Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/item/enchantment/EnchantmentHelper$EnchantmentInSlotVisitor;)V"
			},
			at = @At(value = "INVOKE", target = "Lnet/minecraft/world/item/enchantment/ItemEnchantments;entrySet()Ljava/util/Set;")
	)
	private static Set<Object2IntMap.Entry<Holder<Enchantment>>> summyEnchantment$filterCrossWeaponEffects(
			Set<Object2IntMap.Entry<Holder<Enchantment>>> entries,
			@Local(argsOnly = true) ItemStack weapon) {
		if (SummyEnchantmentConfig.get().enableCrossbowCompat || entries.isEmpty()
				|| !(weapon.is(Items.BOW) || weapon.is(Items.CROSSBOW))) {
			return entries;
		}
		Set<Object2IntMap.Entry<Holder<Enchantment>>> filtered = new LinkedHashSet<>(entries);
		filtered.removeIf(entry -> BowCrossbowCompat.isCrossWeaponEnchantment(weapon, entry.getKey()::is));
		return filtered;
	}

	@ModifyReturnValue(
			method = "getAvailableEnchantmentResults(ILnet/minecraft/world/item/ItemStack;Ljava/util/stream/Stream;)Ljava/util/List;",
			at = @At("RETURN")
	)
	private static List<EnchantmentInstance> summyEnchantment$filterSharpness(
			List<EnchantmentInstance> original) {
		boolean enabled = SummyEnchantmentConfig.get().enableCustomSharpness;
		List<EnchantmentInstance> filtered = new ArrayList<>(original.stream()
				.filter(entry -> enabled ? !entry.enchantment.is(Enchantments.SHARPNESS)
						: !ModEnchantments.SHARPNESS_PLUS.matches(entry.enchantment))
				.toList());
		return filtered.size() == original.size() ? original : filtered;
	}
}
