package com.summy.enchantment.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import com.summy.enchantment.combat.ExtraHit;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.EnderDragonPart;
import net.minecraft.world.damagesource.DamageSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(EnderDragon.class)
public abstract class EnderDragonHitMixin {
	@Inject(method = "hurt(Lnet/minecraft/world/entity/boss/EnderDragonPart;Lnet/minecraft/world/damagesource/DamageSource;F)Z", at = @At("HEAD"))
	private void summyEnchantment$claimPartHit(EnderDragonPart part, DamageSource source, float amount,
			CallbackInfoReturnable<Boolean> cir, @Share("seDragonPartHit") LocalRef<ExtraHit.DragonHit> hit) {
		hit.set(ExtraHit.claimPart(part, source));
	}

	// 部位倍率和阶段规则在上游结算，只有转交给父龙的这一击需要跳过受伤冷却。
	@WrapOperation(method = "hurt(Lnet/minecraft/world/entity/boss/EnderDragonPart;Lnet/minecraft/world/damagesource/DamageSource;F)Z", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/entity/boss/enderdragon/EnderDragon;reallyHurt(Lnet/minecraft/world/damagesource/DamageSource;F)Z"))
	private boolean summyEnchantment$forwardPartHit(EnderDragon dragon, DamageSource source, float amount,
			Operation<Boolean> original, @Share("seDragonPartHit") LocalRef<ExtraHit.DragonHit> hit) {
		ExtraHit.DragonHit extra = hit.get();
		return extra == null ? original.call(dragon, source, amount)
				: extra.runParent(() -> original.call(dragon, source, amount));
	}
}
