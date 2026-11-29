package com.summy.enchantment.mixin;

import com.summy.enchantment.config.SummyEnchantmentConfig;
import com.summy.enchantment.registry.ModStatusEffects;
import net.minecraft.client.texture.StatusEffectSpriteManager;
import net.minecraft.entity.effect.StatusEffect;
import net.minecraft.entity.effect.StatusEffects;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(StatusEffectSpriteManager.class)
public abstract class StrengthIconMixin {
	// HUD 和背包共用效果图集取图入口，原版继续决定图标是否可见。
	@ModifyVariable(method = "getSprite(Lnet/minecraft/entity/effect/StatusEffect;)Lnet/minecraft/client/texture/Sprite;",
			at = @At("HEAD"), argsOnly = true)
	private StatusEffect summyEnchantment$strengthIcon(StatusEffect effect) {
		return effect == StatusEffects.STRENGTH && SummyEnchantmentConfig.get().enableStrengthRework
				? ModStatusEffects.STRENGTH : effect;
	}
}
