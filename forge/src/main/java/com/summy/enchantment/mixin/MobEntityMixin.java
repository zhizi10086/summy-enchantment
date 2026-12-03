package com.summy.enchantment.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.summy.enchantment.combat.CombatFormulas;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Mob;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/**
 * 保留默认生物近战对物品框、龙分部等非 LivingEntity 目标的力量倍率。
 */
@Mixin(Mob.class)
public abstract class MobEntityMixin {
	@Unique
	private LivingEntity summyEnchantment$self() {
		return (LivingEntity) (Object) this;
	}

	@WrapOperation(
			method = "doHurtTarget(Lnet/minecraft/world/entity/Entity;)Z",
			at = @At(
					value = "INVOKE",
					target = "Lnet/minecraft/world/entity/Entity;hurt(Lnet/minecraft/world/damagesource/DamageSource;F)Z"
			)
	)
	private boolean summyEnchantment$applyStrengthToMobAttack(Entity target, DamageSource source, float amount, Operation<Boolean> original) {
		if (target instanceof LivingEntity) {
			return original.call(target, source, amount);
		}
		return original.call(target, source, amount * CombatFormulas.strengthMultiplier(summyEnchantment$self()));
	}
}
