package com.summy.enchantment.mixin;

import net.minecraft.client.particle.SpriteBillboardParticle;
import net.minecraft.client.texture.Sprite;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** 读取粒子最终选用的图集贴图。 */
@Mixin(SpriteBillboardParticle.class)
public interface ParticleSpriteAccessor {
	@Accessor("sprite")
	Sprite summyEnchantment$getSprite();
}
