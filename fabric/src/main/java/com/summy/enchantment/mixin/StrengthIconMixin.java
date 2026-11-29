package com.summy.enchantment.mixin;

import com.summy.enchantment.config.SummyEnchantmentConfig;
import com.summy.enchantment.registry.ModStatusEffects;
import net.minecraft.client.texture.StatusEffectSpriteManager;
import net.minecraft.entity.effect.StatusEffect;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.registry.entry.RegistryEntry;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(StatusEffectSpriteManager.class)
public abstract class StrengthIconMixin {
	// HUD 和背包共用效果图集取图入口，原版继续决定图标是否可见。
	@ModifyVariable(method = "getSprite(Lnet/minecraft/registry/entry/RegistryEntry;)Lnet/minecraft/client/texture/Sprite;",
			at = @At("HEAD"), argsOnly = true)
	private RegistryEntry<StatusEffect> summyEnchantment$strengthIcon(RegistryEntry<StatusEffect> effect) {
		return effect == StatusEffects.STRENGTH && SummyEnchantmentConfig.get().enableStrengthRework
				? ModStatusEffects.STRENGTH : effect;
	}
}
