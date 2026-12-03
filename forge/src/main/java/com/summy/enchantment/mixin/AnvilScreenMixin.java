package com.summy.enchantment.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.summy.enchantment.combat.ExperienceMath;
import com.summy.enchantment.config.SummyEnchantmentConfig;
import net.minecraft.client.gui.screens.inventory.AnvilScreen;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.At;

/**
 * 铁砧界面：移除"过于昂贵"提示。
 *
 * <p>点数费用沿用原版的结果栏和可取出状态，跳过以等级费用为前提的过贵提示。
 */
@Mixin(AnvilScreen.class)
public abstract class AnvilScreenMixin {
	@ModifyExpressionValue(method = "renderLabels", at = @At(value = "FIELD",
			target = "Lnet/minecraft/world/entity/player/Abilities;instabuild:Z"))
	private boolean summyEnchantment$skipLevelWarning(boolean creative) {
		return creative || SummyEnchantmentConfig.get().enableAnvilXpCost;
	}

	/** 成本改成"等级 / 点数"共同显示（服务端存的是点数，这里反推等级） */
	@Redirect(
			method = "renderLabels",
			at = @At(
					value = "INVOKE",
					target = "Lnet/minecraft/network/chat/Component;translatable(Ljava/lang/String;[Ljava/lang/Object;)Lnet/minecraft/network/chat/MutableComponent;"
			)
	)
	private MutableComponent summyEnchantment$showLevelAndPoints(String key, Object[] args) {
		if (SummyEnchantmentConfig.get().enableAnvilXpCost
				&& "container.repair.cost".equals(key)
				&& args.length > 0
				&& args[0] instanceof Integer points) {
			return Component.translatable("text.summy_enchantment.anvil.cost",
					ExperienceMath.levelForPoints(points), points);
		}
		return Component.translatable(key, args);
	}
}
