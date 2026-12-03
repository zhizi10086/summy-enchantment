package com.summy.enchantment.mixin;

import com.summy.enchantment.compat.SpearCompat;
import com.summy.enchantment.particle.MeleeParticles;
import com.notunanancyowen.spears.dataholders.SpearUser;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.LivingEntity;
import net.minecraft.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * 与矛模组 Backported Spears（mod id: spears）的可选兼容。
 *
 * <p>目标用字符串指定，所以**不需要把矛模组当依赖**：没装它时这个类永远不会有目标可应用，
 * 等于不存在；配置也标成非必需（{@code required: false}），其它版本上注入失败只记日志不报错。
 *
 * <p>这里在两类 {@code SpearUser.pierce} 调用点统一接入 SE 结算。
 * 1.4.7 会反解其重复基础伤害；1.5.0+ 只补充 SE 的力量Plus参数并原样复用上游基础伤害。
 * 左键刺击额外吃力量Plus，右键充能刺击不吃；死神祝福两条路径都吃。
 */
@Mixin(targets = "com.notunanancyowen.spears.items.SpearItem")
public abstract class SpearItemCompatMixin {
	/** 左键刺击：SpearItem.stab 里的 pierce 调用 */
	@WrapOperation(
			method = "stab",
			at = @At(
					value = "INVOKE",
					target = "Lcom/notunanancyowen/spears/dataholders/SpearUser;pierce(Lnet/minecraft/entity/EquipmentSlot;Lnet/minecraft/entity/Entity;FZZZ)Z"
			),
			require = 0
	)
	private boolean summyEnchantment$stabPierce(SpearUser spearUser, EquipmentSlot slot, Entity target, float damage,
			boolean dealDamage, boolean knockback, boolean dismount, Operation<Boolean> original) {
		// pierce 是接口方法，包装方法的第一个参数就是这个接收者；它同时也是攻击者本身
		LivingEntity attacker = (LivingEntity) spearUser;
		ItemStack spear = attacker.getEquippedStack(slot);
		SpearCompat.PierceAdjustment adjustment = SpearCompat.adjustPierceDamage(
				attacker, spear, target, damage, true);
		// 接口调用：接收者也算一个参数，必须一起传回原方法
		SpearCompat.PrimaryDamage primaryDamage = SpearCompat.PrimaryDamage.capture(target, dealDamage);
		boolean hit = original.call(
				spearUser, slot, target, adjustment.parameter(), dealDamage, knockback, dismount);
		boolean landed = primaryDamage.landed();
		if (dealDamage) {
			SpearCompat.settleHit(attacker, spear, target, damage, adjustment, landed, "spearStab");
		}
		if (landed) {
			// 近战粒子：左键刺击与普通近战同一套档位（右键充能刺击不生成）
			MeleeParticles.spawnOnHit(attacker, target);
		}
		return hit;
	}

	/** 右键充能刺击：SpearItem.usageTick（原版 Item 的"使用中每 tick"钩子）里的 pierce 调用 */
	@WrapOperation(
			method = "usageTick",
			at = @At(
					value = "INVOKE",
					target = "Lcom/notunanancyowen/spears/dataholders/SpearUser;pierce(Lnet/minecraft/entity/EquipmentSlot;Lnet/minecraft/entity/Entity;FZZZ)Z"
			),
			require = 0
	)
	private boolean summyEnchantment$chargePierce(SpearUser spearUser, EquipmentSlot slot, Entity target, float damage,
			boolean dealDamage, boolean knockback, boolean dismount, Operation<Boolean> original) {
		LivingEntity user = (LivingEntity) spearUser;
		ItemStack spear = user.getEquippedStack(slot);
		SpearCompat.PierceAdjustment adjustment = SpearCompat.adjustPierceDamage(
				user, spear, target, damage, false);
		SpearCompat.PrimaryDamage primaryDamage = SpearCompat.PrimaryDamage.capture(target, dealDamage);
		boolean hit = original.call(
				spearUser, slot, target, adjustment.parameter(), dealDamage, knockback, dismount);
		boolean landed = primaryDamage.landed();
		if (dealDamage) {
			SpearCompat.settleHit(user, spear, target, damage, adjustment, landed, "spearCharge");
		}
		return hit;
	}
}
