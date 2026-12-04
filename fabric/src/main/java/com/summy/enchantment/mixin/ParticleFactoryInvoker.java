package com.summy.enchantment.mixin;

import net.minecraft.client.particle.ParticleManager;
import net.minecraft.client.particle.Particle;
import net.minecraft.particle.ParticleEffect;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** 仅构造粒子，供自定义粒子在入队前校验贴图。 */
@Mixin(ParticleManager.class)
public interface ParticleFactoryInvoker {
	@Invoker("createParticle")
	Particle summyEnchantment$createUnqueuedParticle(ParticleEffect effect, double x, double y, double z,
			double vx, double vy, double vz);
}
