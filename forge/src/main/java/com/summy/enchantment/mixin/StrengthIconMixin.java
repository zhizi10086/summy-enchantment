package com.summy.enchantment.mixin;

import com.summy.enchantment.config.SummyEnchantmentConfig;
import com.summy.enchantment.registry.ModStatusEffects;
import net.minecraft.client.resources.MobEffectTextureManager;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.core.Holder;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(MobEffectTextureManager.class)
public abstract class StrengthIconMixin {
	// HUD 和背包共用效果图集取图入口，原版继续决定图标是否可见。
	@ModifyVariable(method = "get(Lnet/minecraft/core/Holder;)Lnet/minecraft/client/renderer/texture/TextureAtlasSprite;",
			at = @At("HEAD"), argsOnly = true)
	private Holder<MobEffect> summyEnchantment$strengthIcon(Holder<MobEffect> effect) {
		return effect == MobEffects.DAMAGE_BOOST && SummyEnchantmentConfig.get().enableStrengthRework
				? ModStatusEffects.STRENGTH : effect;
	}
}
