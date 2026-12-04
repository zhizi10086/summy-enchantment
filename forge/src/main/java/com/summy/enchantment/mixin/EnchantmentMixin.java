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
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.enchantment.ConditionalEffect;
import net.minecraft.world.item.enchantment.EnchantmentEffectComponents;
import net.minecraft.world.item.enchantment.LevelBasedValue;
import net.minecraft.world.item.enchantment.effects.AddValue;
import net.minecraft.world.item.enchantment.effects.EnchantmentValueEffect;
import net.minecraft.core.Holder;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/**
 * 1.21.1 附魔动态定义中的兼容性补丁。
 */
@Mixin(Enchantment.class)
public abstract class EnchantmentMixin {
	@Unique
	private static final ConditionalEffect<EnchantmentValueEffect> summyEnchantment$SHARPNESS_DAMAGE_MARKER =
			new ConditionalEffect<>(new AddValue(LevelBasedValue.constant(0)), Optional.empty());
	@Unique
	private static final ConditionalEffect<EnchantmentValueEffect> summyEnchantment$CONFIGURED_SHARPNESS_DAMAGE =
			new ConditionalEffect<>(SharpnessDamageEffect.INSTANCE, Optional.empty());

	@ModifyExpressionValue(method = "modifyDamageFilteredValue", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/item/enchantment/Enchantment;getEffects(Lnet/minecraft/core/component/DataComponentType;)Ljava/util/List;"))
	private List<ConditionalEffect<EnchantmentValueEffect>> summyEnchantment$configureSharpnessDamage(
			List<ConditionalEffect<EnchantmentValueEffect>> original, @Local(argsOnly = true) DataComponentType<?> component,
			@Local(argsOnly = true) ServerLevel world) {
		if (component != EnchantmentEffectComponents.DAMAGE) return original;
		int index = original.indexOf(summyEnchantment$SHARPNESS_DAMAGE_MARKER);
		if (index < 0 || world.registryAccess().registryOrThrow(Registries.ENCHANTMENT).get(ModEnchantments.SHARPNESS_PLUS.key())
				!= (Object) this) return original;
		// 同步定义保留原版编解码器，服务端在同一结算位置替换自带的零值效果。
		if (original.size() == 1) return List.of(summyEnchantment$CONFIGURED_SHARPNESS_DAMAGE);
		var effects = new ArrayList<>(original);
		effects.set(index, summyEnchantment$CONFIGURED_SHARPNESS_DAMAGE);
		return effects;
	}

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
