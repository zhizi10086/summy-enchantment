package com.summy.enchantment.combat;

import com.summy.enchantment.config.SummyEnchantmentConfig;
import com.summy.enchantment.effect.StrengthRework;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.damage.DamageTypes;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.player.PlayerEntity;

/**
 * 伤害相关的共用计算。
 *
 * <p>目标公式（满蓄力）：{@code (基础伤害 + 锋利加成) × 力量倍率 × 暴击倍率}，
 * 其中力量倍率 = {@code 1 + 每级倍率 × 等级}，等级 = amplifier + 1。
 */
public final class CombatFormulas {
	private CombatFormulas() {
	}

	/** 力量倍率；不参与重做或没有力量效果时返回 1.0 */
	public static float strengthMultiplier(LivingEntity entity) {
		if (!StrengthRework.appliesTo(entity)) {
			return 1.0F;
		}
		StatusEffectInstance effect = entity.getStatusEffect(StatusEffects.STRENGTH);
		if (effect == null) {
			return 1.0F;
		}
		return 1.0F + SummyEnchantmentConfig.get().strengthMultiplierPerLevel * (effect.getAmplifier() + 1);
	}

	/** 包含绕过默认近战方法的直接攻击，例如蜜蜂蜇刺和山羊冲撞。 */
	public static float mobStrengthMultiplier(DamageSource source, LivingEntity target) {
		if (source.getSource() instanceof LivingEntity attacker && attacker != target
				&& !(attacker instanceof PlayerEntity) && source.getAttacker() == attacker
				&& (source.isOf(DamageTypes.MOB_ATTACK) || source.isOf(DamageTypes.MOB_ATTACK_NO_AGGRO)
						|| source.isOf(DamageTypes.STING))) {
			return strengthMultiplier(attacker);
		}
		return 1.0F;
	}

	/**
	 * 复刻原版跳劈暴击判定。
	 *
	 * <p>"目标是生物"这一条由调用点保证：我们只注入 attack() 中位于
	 * {@code target instanceof LivingEntity} 分支内的那次附魔加成计算。
	 *
	 * @param attackCharge 原版 getAttackCooldownProgress(0.5F) 的返回值（计时器重置前）
	 */
	public static boolean isCriticalHit(PlayerEntity player, float attackCharge) {
		return attackCharge > 0.9F
				&& player.fallDistance > 0.0F
				&& !player.isOnGround()
				&& !player.isClimbing()
				&& !player.isTouchingWater()
				&& !player.hasStatusEffect(StatusEffects.BLINDNESS)
				&& !player.hasVehicle()
				&& !player.isSprinting();
	}

	/** 暴击倍率：原版固定 1.5 */
	public static float critFactor(PlayerEntity player, float attackCharge) {
		if (!SummyEnchantmentConfig.get().enableCustomSharpness) {
			// 总开关关闭：恢复原版暴击顺序（暴击只放大武器基础伤害）
			return 1.0F;
		}
		return isCriticalHit(player, attackCharge) ? 1.5F : 1.0F;
	}
}
