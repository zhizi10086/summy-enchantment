package com.summy.enchantment.effect;

import com.mojang.serialization.MapCodec;
import com.summy.enchantment.config.SummyEnchantmentConfig;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.enchantment.effects.EnchantmentValueEffect;

/** 让原版附魔伤害结算读取当前锋利 Plus 配置。 */
public final class SharpnessDamageEffect implements EnchantmentValueEffect {
	private static final SharpnessDamageEffect INSTANCE = new SharpnessDamageEffect();
	public static final MapCodec<SharpnessDamageEffect> CODEC = MapCodec.unit(INSTANCE);

	private SharpnessDamageEffect() {
	}

	@Override
	public float process(int enchantmentLevel, RandomSource random, float damage) {
		var config = SummyEnchantmentConfig.get();
		return config.enableCustomSharpness ? damage + config.sharpnessDamagePerLevel * enchantmentLevel : damage;
	}

	@Override
	public MapCodec<SharpnessDamageEffect> codec() {
		return CODEC;
	}
}
