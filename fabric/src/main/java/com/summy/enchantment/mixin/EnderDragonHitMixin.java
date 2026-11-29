package com.summy.enchantment.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import com.summy.enchantment.combat.ExtraHit;
import net.minecraft.entity.boss.dragon.EnderDragonEntity;
import net.minecraft.entity.boss.dragon.EnderDragonPart;
import net.minecraft.entity.damage.DamageSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(EnderDragonEntity.class)
public abstract class EnderDragonHitMixin {
	@Inject(method = "damagePart(Lnet/minecraft/entity/boss/dragon/EnderDragonPart;Lnet/minecraft/entity/damage/DamageSource;F)Z", at = @At("HEAD"))
	private void summyEnchantment$claimPartHit(EnderDragonPart part, DamageSource source, float amount,
			CallbackInfoReturnable<Boolean> cir, @Share("seDragonPartHit") LocalRef<ExtraHit.DragonHit> hit) {
		hit.set(ExtraHit.claimPart(part, source));
	}

	// 部位倍率和阶段规则在上游结算，只有转交给父龙的这一击需要跳过受伤冷却。
	@WrapOperation(method = "damagePart(Lnet/minecraft/entity/boss/dragon/EnderDragonPart;Lnet/minecraft/entity/damage/DamageSource;F)Z", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/entity/boss/dragon/EnderDragonEntity;parentDamage(Lnet/minecraft/entity/damage/DamageSource;F)Z"))
	private boolean summyEnchantment$forwardPartHit(EnderDragonEntity dragon, DamageSource source, float amount,
			Operation<Boolean> original, @Share("seDragonPartHit") LocalRef<ExtraHit.DragonHit> hit) {
		ExtraHit.DragonHit extra = hit.get();
		return extra == null ? original.call(dragon, source, amount)
				: extra.runParent(() -> original.call(dragon, source, amount));
	}
}
