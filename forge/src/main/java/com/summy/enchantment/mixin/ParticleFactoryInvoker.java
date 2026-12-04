package com.summy.enchantment.mixin;

import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.client.particle.Particle;
import net.minecraft.core.particles.ParticleOptions;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** 仅构造粒子，供自定义粒子在入队前校验贴图。 */
@Mixin(ParticleEngine.class)
public interface ParticleFactoryInvoker {
	@Invoker("makeParticle")
	Particle summyEnchantment$createUnqueuedParticle(ParticleOptions effect, double x, double y, double z,
			double vx, double vy, double vz);
}
