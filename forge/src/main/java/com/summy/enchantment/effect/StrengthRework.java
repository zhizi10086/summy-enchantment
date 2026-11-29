package com.summy.enchantment.effect;

import com.summy.enchantment.config.SummyEnchantmentConfig;
import com.summy.enchantment.mixin.StrengthEffectInstanceAccessor;
import com.summy.enchantment.registry.ModStatusEffects;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.resources.ResourceLocation;

public final class StrengthRework {
	private static final ResourceLocation VANILLA_ATTACK_MODIFIER = ResourceLocation.withDefaultNamespace("effect.strength");

	private StrengthRework() {
	}

	public static boolean appliesTo(LivingEntity entity) {
		SummyEnchantmentConfig config = SummyEnchantmentConfig.get();
		return config.enableStrengthRework && (entity instanceof Player || config.applyStrengthToMobs);
	}

	/** 保留旧的注册 ID，使旧存档和施加旧 ID 的脚本仍能进入原版力量。 */
	public static MobEffectInstance convertLegacy(MobEffectInstance legacy) {
		if (legacy == null || legacy.getEffect() != ModStatusEffects.STRENGTH) {
			return legacy;
		}
		MobEffectInstance hidden = ((StrengthEffectInstanceAccessor) legacy).summyEnchantment$getHiddenEffect();
		MobEffectInstance converted = new MobEffectInstance(MobEffects.DAMAGE_BOOST, legacy.getDuration(),
				legacy.getAmplifier(), legacy.isAmbient(), legacy.isVisible(), legacy.showIcon(),
				convertLegacy(hidden));
		converted.getCures().clear();
		converted.getCures().addAll(legacy.getCures());
		converted.copyBlendState(legacy);
		return converted;
	}

	/** 原版直接从 NBT 恢复活动效果。此处合并旧 ID，沿用原版读档的事件语义。 */
	public static boolean onVanillaRead(LivingEntity entity) {
		var effects = entity.getActiveEffectsMap();
		MobEffectInstance legacy = effects.remove(ModStatusEffects.STRENGTH);
		if (legacy != null) {
			MobEffectInstance converted = convertLegacy(legacy);
			MobEffectInstance current = effects.putIfAbsent(MobEffects.DAMAGE_BOOST, converted);
			if (current != null) {
				int previousAmplifier = current.getAmplifier();
				current.update(converted);
				if (!appliesTo(entity) && current.getAmplifier() != previousAmplifier) {
					MobEffects.DAMAGE_BOOST.value().addAttributeModifiers(entity.getAttributes(), current.getAmplifier());
				}
			}
		}
		syncAttackModifier(entity);
		return legacy != null;
	}

	/** 只移除力量自己的攻击力修饰符，保留同一实体上的其他属性来源。 */
	public static void syncAttackModifier(LivingEntity entity) {
		if (entity.level().isClientSide) {
			return;
		}
		MobEffectInstance effect = entity.getEffect(MobEffects.DAMAGE_BOOST);
		if (effect == null) {
			return;
		}
		var attack = entity.getAttribute(Attributes.ATTACK_DAMAGE);
		if (attack == null) {
			return;
		}
		boolean hasModifier = attack.getModifier(VANILLA_ATTACK_MODIFIER) != null;
		if (appliesTo(entity)) {
			if (hasModifier) {
				attack.removeModifier(VANILLA_ATTACK_MODIFIER);
			}
		} else if (!hasModifier) {
			// 沿用原版的属性修饰符定义与当前效果等级。
			MobEffects.DAMAGE_BOOST.value().addAttributeModifiers(entity.getAttributes(), effect.getAmplifier());
		}
	}
}
