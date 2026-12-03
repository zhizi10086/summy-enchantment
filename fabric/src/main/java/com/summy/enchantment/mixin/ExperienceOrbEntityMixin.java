package com.summy.enchantment.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.summy.enchantment.combat.EnchantmentEffects;
import net.minecraft.entity.ExperienceOrbEntity;
import net.minecraft.entity.player.PlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * 经验学者：只在拾取经验球时加成。
 *
 * <p>只包装球实际给玩家经验的调用，保留经验修补，并避开直接授予的经验。
 */
// Clumps 先合并拾取处理器，SE 的配置插件随后接入最终经验发放。
@Mixin(value = ExperienceOrbEntity.class, priority = 1100)
public abstract class ExperienceOrbEntityMixin {
	@WrapOperation(
			method = "onPlayerCollision(Lnet/minecraft/entity/player/PlayerEntity;)V",
			at = @At(value = "INVOKE", target = "Lnet/minecraft/entity/player/PlayerEntity;addExperience(I)V")
	)
	private void summyEnchantment$grantScholarExperience(PlayerEntity player, int amount, Operation<Void> original) {
		original.call(player, EnchantmentEffects.scholarBonus(player, amount));
	}
}
