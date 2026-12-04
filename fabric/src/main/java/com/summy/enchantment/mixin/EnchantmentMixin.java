package com.summy.enchantment.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.sugar.Local;
import com.summy.enchantment.compat.BowCrossbowCompat;
import com.summy.enchantment.config.SummyEnchantmentConfig;
import com.summy.enchantment.effect.SharpnessDamageEffect;
import com.summy.enchantment.registry.EnchantmentRef;
import com.summy.enchantment.registry.ModEnchantments;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.component.ComponentType;
import net.minecraft.component.EnchantmentEffectComponentTypes;
import net.minecraft.enchantment.EnchantmentLevelBasedValue;
import net.minecraft.enchantment.effect.EnchantmentEffectEntry;
import net.minecraft.enchantment.effect.EnchantmentValueEffect;
import net.minecraft.enchantment.effect.value.AddEnchantmentEffect;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.enchantment.Enchantment;
import net.minecraft.enchantment.Enchantments;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/**
 * 1.21.1 附魔动态定义中的兼容性补丁。
 */
@Mixin(Enchantment.class)
public abstract class EnchantmentMixin {
	@Unique
	private static final EnchantmentEffectEntry<EnchantmentValueEffect> summyEnchantment$SHARPNESS_DAMAGE_MARKER =
			new EnchantmentEffectEntry<>(new AddEnchantmentEffect(EnchantmentLevelBasedValue.constant(0)), Optional.empty());
	@Unique
	private static final EnchantmentEffectEntry<EnchantmentValueEffect> summyEnchantment$CONFIGURED_SHARPNESS_DAMAGE =
			new EnchantmentEffectEntry<>(SharpnessDamageEffect.INSTANCE, Optional.empty());

	@ModifyExpressionValue(method = "modifyValue(Lnet/minecraft/component/ComponentType;Lnet/minecraft/server/world/ServerWorld;ILnet/minecraft/item/ItemStack;Lnet/minecraft/entity/Entity;Lnet/minecraft/entity/damage/DamageSource;Lorg/apache/commons/lang3/mutable/MutableFloat;)V", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/enchantment/Enchantment;getEffect(Lnet/minecraft/component/ComponentType;)Ljava/util/List;"))
	private List<EnchantmentEffectEntry<EnchantmentValueEffect>> summyEnchantment$configureSharpnessDamage(
			List<EnchantmentEffectEntry<EnchantmentValueEffect>> original, @Local(argsOnly = true) ComponentType<?> component,
			@Local(argsOnly = true) ServerWorld world) {
		if (component != EnchantmentEffectComponentTypes.DAMAGE) return original;
		int index = original.indexOf(summyEnchantment$SHARPNESS_DAMAGE_MARKER);
		if (index < 0 || world.getRegistryManager().get(RegistryKeys.ENCHANTMENT).get(ModEnchantments.SHARPNESS_PLUS.key())
				!= (Object) this) return original;
		// 同步定义保留原版编解码器，服务端在同一结算位置替换自带的零值效果。
		if (original.size() == 1) return List.of(summyEnchantment$CONFIGURED_SHARPNESS_DAMAGE);
		var effects = new ArrayList<>(original);
		effects.set(index, summyEnchantment$CONFIGURED_SHARPNESS_DAMAGE);
		return effects;
	}

	@ModifyReturnValue(method = "canBeCombined", at = @At("RETURN"))
	private static boolean summyEnchantment$applyPairCompatibility(boolean original,
			RegistryEntry<Enchantment> first, RegistryEntry<Enchantment> second) {
		SummyEnchantmentConfig config = SummyEnchantmentConfig.get();
		// 只改变当前这一对，保留同一物品上其余附魔的独立判定。
		if (config.enableInfinityMending
				&& ((first.matchesKey(Enchantments.INFINITY) && second.matchesKey(Enchantments.MENDING))
						|| (first.matchesKey(Enchantments.MENDING) && second.matchesKey(Enchantments.INFINITY)))) {
			return true;
		}
		if (config.enableCustomSharpness
				&& ((first.matchesKey(Enchantments.SHARPNESS) && ModEnchantments.SHARPNESS_PLUS.matches(second))
						|| (second.matchesKey(Enchantments.SHARPNESS) && ModEnchantments.SHARPNESS_PLUS.matches(first)))) {
			return false;
		}
		return original;
	}

	@ModifyReturnValue(method = {
			"isAcceptableItem(Lnet/minecraft/item/ItemStack;)Z",
			"isSupportedItem(Lnet/minecraft/item/ItemStack;)Z"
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
