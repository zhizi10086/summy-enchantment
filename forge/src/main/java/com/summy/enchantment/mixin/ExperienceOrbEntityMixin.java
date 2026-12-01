package com.summy.enchantment.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.summy.enchantment.combat.EnchantmentEffects;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * 经验学者：只在拾取经验球时加成。
 *
 * <p>只包装球实际给玩家经验的调用，保留经验修补，并避开直接授予的经验。
 */
@Mixin(ExperienceOrb.class)
public abstract class ExperienceOrbEntityMixin {
	@WrapOperation(
			method = "playerTouch(Lnet/minecraft/world/entity/player/Player;)V",
			at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/player/Player;giveExperiencePoints(I)V")
	)
	private void summyEnchantment$grantScholarExperience(Player player, int amount, Operation<Void> original) {
		original.call(player, EnchantmentEffects.scholarBonus(player, amount));
	}
}
