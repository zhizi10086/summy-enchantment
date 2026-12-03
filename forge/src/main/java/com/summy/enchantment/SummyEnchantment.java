package com.summy.enchantment;

import com.summy.enchantment.command.SummyEnchantmentCommand;
import com.summy.enchantment.compat.ExternalEnchantmentCompat;
import com.summy.enchantment.config.SummyEnchantmentConfig;
import com.summy.enchantment.effect.SharpnessDamageEffect;
import com.summy.enchantment.event.SummyEnchantmentEvents;
import net.minecraft.core.registries.Registries;
import net.neoforged.neoforge.registries.RegisterEvent;
import com.summy.enchantment.network.ConfigSync;
import com.summy.enchantment.registry.ModAttributes;
import com.summy.enchantment.registry.ModEnchantments;
import com.summy.enchantment.registry.ModItemGroups;
import com.summy.enchantment.registry.ModStatusEffects;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLEnvironment;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 模组入口（Forge 版）：读配置、注册自定义内容、挂事件。
 *
 * <p>注意：这里不覆盖任何原版注册表条目（不用 Registry.set，也不复用原版 id），
 * 原版锋利/力量/保护始终保留自己的注册表项。
 */
@Mod(SummyEnchantment.MOD_ID)
public class SummyEnchantment {
	public static final String MOD_ID = "summy_enchantment";
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	public SummyEnchantment(IEventBus modBus, ModContainer modContainer) {
		// 必须先读配置：自定义附魔的上限、保护上限都在运行时查询配置
		SummyEnchantmentConfig.load();

		// 生命护盾属性：玩家默认属性表已建好，用模组总线事件追加一条
		modBus.addListener(ModAttributes::onAttributeModification);
		modBus.addListener(ConfigSync::registerPayloadHandlers);

		// 自定义内容的注册统一走 Forge 的 RegisterEvent（模组构造器阶段注册表已锁定）
		modBus.addListener((RegisterEvent event) -> event.register(
				Registries.ENCHANTMENT_VALUE_EFFECT_TYPE, id("sharpness_damage"), () -> SharpnessDamageEffect.CODEC));
		ModStatusEffects.register(modBus);
		ModAttributes.register(modBus);
		ModEnchantments.register();
		ModItemGroups.register(modBus);

		// 网络：三条消息（配置同步 / 粒子上报 / 粒子索要）
		ConfigSync.registerServerReceivers();

		// 斩首、灵魂加护、本能释放、死亡粒子等（Forge 事件总线）
		SummyEnchantmentEvents.register();

		if (FMLEnvironment.dist == Dist.CLIENT) {
			com.summy.enchantment.client.SummyEnchantmentClient.init(modContainer);
		}

		ExternalEnchantmentCompat.logCompatibilityPolicies();
		SummyEnchantmentConfig config = SummyEnchantmentConfig.get();
		LOGGER.info("[Summy Enchantment] 已加载（Forge 版）：铁砧经验点数={}，锋利Plus={}（{} / 级），"
						+ "力量Plus={}（{} / 级），保护5级={}",
				config.enableAnvilXpCost, config.enableCustomSharpness, config.sharpnessDamagePerLevel,
				config.enableStrengthRework, config.strengthMultiplierPerLevel, config.enableProtectionLevel5);
	}

	/** 构造本模组的命名空间 id */
	public static ResourceLocation id(String path) {
		return ResourceLocation.fromNamespaceAndPath(MOD_ID, path);
	}
}
