package com.summy.enchantment.effect;

import com.summy.enchantment.config.SummyEnchantmentConfig;
import com.summy.enchantment.mixin.StrengthEffectInstanceAccessor;
import com.summy.enchantment.registry.ModStatusEffects;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.player.PlayerEntity;
import java.util.UUID;

public final class StrengthRework {
	private static final UUID VANILLA_ATTACK_MODIFIER = UUID.fromString("648D7064-6A60-4F59-8ABE-C2C23A6DD7A9");

	private StrengthRework() {
	}

	public static boolean appliesTo(LivingEntity entity) {
		SummyEnchantmentConfig config = SummyEnchantmentConfig.get();
		return config.enableStrengthRework && (entity instanceof PlayerEntity || config.applyStrengthToMobs);
	}

	/** 保留旧的注册 ID，使旧存档和施加旧 ID 的脚本仍能进入原版力量。 */
	public static StatusEffectInstance convertLegacy(StatusEffectInstance legacy) {
		if (legacy == null || legacy.getEffectType() != ModStatusEffects.STRENGTH) {
			return legacy;
		}
		StatusEffectInstance hidden = ((StrengthEffectInstanceAccessor) legacy).summyEnchantment$getHiddenEffect();
		StatusEffectInstance converted = new StatusEffectInstance(StatusEffects.STRENGTH, legacy.getDuration(),
				legacy.getAmplifier(), legacy.isAmbient(), legacy.shouldShowParticles(), legacy.shouldShowIcon(),
				convertLegacy(hidden), legacy.getFactorCalculationData());
		return converted;
	}

	/** 原版直接从 NBT 恢复活动效果。此处合并旧 ID，沿用原版读档的事件语义。 */
	public static boolean onVanillaRead(LivingEntity entity) {
		var effects = entity.getActiveStatusEffects();
		StatusEffectInstance legacy = effects.remove(ModStatusEffects.STRENGTH);
		if (legacy != null) {
			StatusEffectInstance converted = convertLegacy(legacy);
			StatusEffectInstance current = effects.putIfAbsent(StatusEffects.STRENGTH, converted);
			if (current != null) {
				int previousAmplifier = current.getAmplifier();
				current.upgrade(converted);
				if (!appliesTo(entity) && current.getAmplifier() != previousAmplifier) {
					StatusEffects.STRENGTH.onApplied(entity, entity.getAttributes(), current.getAmplifier());
				}
			}
		}
		syncAttackModifier(entity);
		return legacy != null;
	}

	/** 只移除力量自己的攻击力修饰符，保留同一实体上的其他属性来源。 */
	public static void syncAttackModifier(LivingEntity entity) {
		if (entity.getWorld().isClient) {
			return;
		}
		StatusEffectInstance effect = entity.getStatusEffect(StatusEffects.STRENGTH);
		if (effect == null) {
			return;
		}
		var attack = entity.getAttributeInstance(EntityAttributes.GENERIC_ATTACK_DAMAGE);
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
			StatusEffects.STRENGTH.onApplied(entity, entity.getAttributes(), effect.getAmplifier());
		}
	}
}
