package com.summy.enchantment.mixin;

import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** 读取粒子最终选用的图集贴图。 */
@Mixin(TextureSheetParticle.class)
public interface ParticleSpriteAccessor {
	@Accessor("sprite")
	TextureAtlasSprite summyEnchantment$getSprite();
}
