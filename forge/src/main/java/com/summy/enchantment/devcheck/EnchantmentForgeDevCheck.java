package com.summy.enchantment.devcheck;

import com.summy.enchantment.SummyEnchantment;
import com.summy.enchantment.api.SummyEnchantmentApi;
import com.summy.enchantment.combat.ArrowTraits;
import com.summy.enchantment.combat.CombatFormulas;
import com.summy.enchantment.combat.ElectricArc;
import com.summy.enchantment.combat.EnchantmentEffects;
import com.summy.enchantment.combat.ExperienceMath;
import com.summy.enchantment.combat.MeleeSettlement;
import com.summy.enchantment.compat.AnvilCostCompat;
import com.summy.enchantment.compat.SummyEnchantmentScriptHooks;
import com.summy.enchantment.config.SummyEnchantmentConfig;
import com.summy.enchantment.registry.EnchantmentRef;
import com.summy.enchantment.registry.ModEnchantments;
import com.summy.enchantment.registry.ModStatusEffects;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.boss.EnderDragonPart;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.enderdragon.phases.EnderDragonPhase;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.entity.projectile.ThrownTrident;
import net.minecraft.world.food.FoodData;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.EnchantmentInstance;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Scoreboard;
import net.minecraft.util.RandomSource;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * SE 的真实客户端开发自检。
 *
 * <p>只通过 {@code gradlew runClient -Pdevcheck} 启用；测试世界会清理玩家背包与装备，
 * 因此只能使用专用存档 {@code SeDevCheckWorld}。正式 jar 不包含本包。
 */
@EventBusSubscriber(modid = SummyEnchantment.MOD_ID, value = Dist.CLIENT)
public final class EnchantmentForgeDevCheck {
	private static final boolean ENABLED = Boolean.getBoolean("summy_enchantment.devcheck");
	/** full = 完整兼容自检；kubejs = KubeJS；spear = 矛模组专项。 */
	private static final String MODE = System.getProperty("summy_enchantment.devcheck.mode", "full");
	private static final int CLIENT_IDLE_STOP_TICKS = 1200;
	private static final int CLIENT_TOTAL_STOP_TICKS = 6000;
	private static final String TEST_TAG = "se_devcheck_target";

	private static final List<String> FAILURES = new ArrayList<>();
	private static int serverTick;
	private static int clientTick;
	private static int idleTicks;
	private static int totalClientTicks;
	private static int checks;
	private static boolean finished;
	private static Zombie electricPrimary;
	private static Zombie electricSecondary;
	private static Zombie electricTertiary;
	private static Zombie electricFriend;
	private static Wolf electricPet;
	private static ServerLevel electricWorld;
	private static Zombie soulGraceVictim;
	private static Zombie mobStrengthVictim;
	private static boolean mobStrengthOldRework;
	private static boolean mobStrengthOldApply;
	private static double mobStrengthBaseAttack;

	private EnchantmentForgeDevCheck() {
	}

	@SubscribeEvent
	public static void onServerTick(ServerTickEvent.Post event) {
		if (!ENABLED) {
			return;
		}
		if (event.getServer().getPlayerList().getPlayers().isEmpty()) {
			serverTick = 0;
			return;
		}
		ServerPlayer player = event.getServer().getPlayerList().getPlayers().get(0);
		serverTick++;
		try {
			if ("spear".equals(MODE)) {
				if (!isLoaded("spears")) {
					if (serverTick == 20) {
						check("矛专项前置", false, "未安装 mod id=spears");
						finish("缺少 Spears");
					}
					return;
				}
				SpearDevCheckResult result = SpearDevCheckBridge.tick(player, serverTick);
				checks += result.checks();
				FAILURES.addAll(result.failures());
				if (serverTick == 280) {
					finish("Forge 矛兼容自检结束");
				}
				return;
			}
			if ("anvilcompat".equals(MODE)) {
				if (serverTick == 20) {
					checkApothicAnvil(player);
					checkLifeMending(player);
					finish("NeoForge 神化铁砧与生命修补自检结束");
				}
				return;
			}
			if ("kubejs".equals(MODE)) {
				if (serverTick == 40) {
					checkKubeJSEvents(player);
				} else if (serverTick == 60) {
					finish("KubeJS-only 自检结束");
				}
				return;
			}
			if ("core".equals(MODE)) {
				switch (serverTick) {
					case 20 -> prepareWorld(player);
					case 22 -> checkAutoSmeltPipeline(player);
					case 24 -> checkExtraArrowFailureIsNotRetried(player);
					case 25 -> checkDragonParts(player);
					case 26 -> checkRevengeWindowCleanup(player);
					case 27 -> checkScholarPickup(player);
					case 40 -> checkCoreRules(player);
					case 50 -> checkMobStrengthToggle(player);
					case 55 -> checkMobStrengthAutoRestore();
					case 60 -> checkLifeShield(player);
					case 62 -> {
						checkEnchantmentCompatibilityMatrix(player);
						checkEnchantmentEntryPoints(player);
					}
					case 80 -> checkLifeMending(player);
					case 100 -> checkDeathsBlessing(player);
					case 110 -> checkSoulGrace(player);
					case 120 -> checkMeleeSettlement(player);
					case 140 -> checkElectricBladeResult(player);
					case 150 -> checkSoulGraceExpired();
					case 160 -> checkKubeJSEvents(player);
					case 180 -> finish("核心自检结束");
					default -> {
					}
				}
				return;
			}
			switch (serverTick) {
				case 20 -> prepareWorld(player);
				case 22 -> checkAutoSmeltPipeline(player);
				case 24 -> checkExtraArrowFailureIsNotRetried(player);
				case 25 -> checkDragonParts(player);
				case 26 -> checkRevengeWindowCleanup(player);
				case 27 -> checkScholarPickup(player);
				case 30 -> checkCompatibilityFixtures(player);
				case 40 -> checkLifeShield(player);
				case 62 -> {
					checkEnchantmentCompatibilityMatrix(player);
					checkEnchantmentEntryPoints(player);
				}
				case 60 -> checkLifeMending(player);
				case 80 -> checkDeathsBlessing(player);
				case 90 -> checkKubeJSEvents(player);
				case 110 -> finish("客户端自检结束");
				default -> {
				}
			}
		} catch (RuntimeException | Error throwable) {
			FAILURES.add("步骤 " + serverTick + " 异常：" + throwable);
			log("步骤 " + serverTick + " 异常：" + throwable);
			throwable.printStackTrace();
			finish("步骤异常");
		}
	}

	@SubscribeEvent
	public static void onClientTick(ClientTickEvent.Post event) {
		if (!ENABLED) {
			return;
		}
		Minecraft client = Minecraft.getInstance();
		totalClientTicks++;
		if (totalClientTicks > CLIENT_TOTAL_STOP_TICKS) {
			finish("硬停止：客户端总 tick 超限");
			return;
		}
		if (client.player == null || client.level == null) {
			idleTicks++;
			if (idleTicks > CLIENT_IDLE_STOP_TICKS) {
				finish("硬停止：等待测试世界超时");
			}
			return;
		}
		idleTicks = 0;
		if (clientTick == 0) {
			var config = SummyEnchantmentConfig.get();
			boolean enabled = config.enableStrengthRework;
			try {
				var sprites = Minecraft.getInstance().getMobEffectTextures();
				config.enableStrengthRework = true;
				var plus = sprites.get(MobEffects.DAMAGE_BOOST).contents().name();
				config.enableStrengthRework = false;
				var vanilla = sprites.get(MobEffects.DAMAGE_BOOST).contents().name();
				check("客户端力量图标随开关切换",
						plus.toString().equals("summy_enchantment:strength")
								&& vanilla.toString().equals("minecraft:strength"),
						"plus=" + plus + " vanilla=" + vanilla);
			} finally {
				config.enableStrengthRework = enabled;
			}
		}

		clientTick++;
		if (finished && clientTick > 20) {
			client.stop();
		}
	}

	private static void prepareWorld(ServerPlayer player) {
		ServerLevel level = player.serverLevel();
		player.getInventory().clearContent();
		player.removeAllEffects();
		player.setHealth(player.getMaxHealth());
		player.setAbsorptionAmount(0.0F);
		EnchantmentEffects.clearLifeShield(player);
		level.getEntitiesOfClass(Zombie.class, player.getBoundingBox().inflate(32.0D),
				zombie -> zombie.getTags().contains(TEST_TAG)).forEach(Zombie::discard);
		log("测试准备：维度=" + level.dimension().location()
				+ "，Celestial=" + isLoaded("celestial_enchantments")
				+ "，Apotheosis=" + isLoaded("apotheosis")
				+ "，Majrusz=" + isLoaded("majruszsenchantments")
				+ "，Farmer's Delight=" + isLoaded("farmersdelight")
				+ "，Twilight Dusk=" + isLoaded("twilight_dusk"));
		check("基础环境", level != null && player.isAlive(), "player=" + player.getName().getString());
		check("破空之愿/本能释放双向互斥",
				areMutuallyIncompatible(ModEnchantments.SKY_WISH, ModEnchantments.INSTINCTIVE_RELEASE),
				"sky_to_inst=" + !compatible(ModEnchantments.SKY_WISH, ModEnchantments.INSTINCTIVE_RELEASE)
						+ " inst_to_sky=" + !compatible(
								ModEnchantments.INSTINCTIVE_RELEASE, ModEnchantments.SKY_WISH));
	}

	private static void checkAutoSmeltPipeline(ServerPlayer player) {
		ServerLevel level = player.serverLevel();
		BlockPos pos = player.blockPosition().above(12);
		AABB probe = new AABB(
				pos.getX() - 2.0D, pos.getY() - 2.0D, pos.getZ() - 2.0D,
				pos.getX() + 3.0D, pos.getY() + 3.0D, pos.getZ() + 3.0D
		);
		SummyEnchantmentConfig config = SummyEnchantmentConfig.get();
		boolean oldAutoSmelt = config.enableAutoSmelt;
		boolean oldSneaking = player.isShiftKeyDown();
		try {
			config.enableAutoSmelt = true;
			player.setShiftKeyDown(false);
			clearDropProbe(level, probe);
			ItemStack tool = enchanted(Items.DIAMOND_PICKAXE, ModEnchantments.AUTO_SMELT, 1);
			Block.dropResources(Blocks.IRON_ORE.defaultBlockState(), level, pos, null, player, tool);
			List<ItemEntity> smeltedDrops = level.getEntitiesOfClass(ItemEntity.class, probe, entity -> true);
			long ingots = smeltedDrops.stream()
					.filter(entity -> entity.getItem().is(Items.IRON_INGOT))
					.count();
			long rawOre = smeltedDrops.stream()
					.filter(entity -> entity.getItem().is(Items.RAW_IRON))
					.count();
			check("自动熔炼保留原掉落入口并替换产物", ingots == 1 && rawOre == 0,
					"ingots=" + ingots + " raw_iron=" + rawOre);

			clearDropProbe(level, probe);
			player.setShiftKeyDown(true);
			Block.dropResources(Blocks.IRON_ORE.defaultBlockState(), level, pos, null, player, tool);
			List<ItemEntity> sneakingDrops = level.getEntitiesOfClass(ItemEntity.class, probe, entity -> true);
			long sneakingRaw = sneakingDrops.stream()
					.filter(entity -> entity.getItem().is(Items.RAW_IRON))
					.count();
			check("自动熔炼潜行时绕开", sneakingRaw == 1,
					"raw_iron=" + sneakingRaw);

			clearDropProbe(level, probe);
			player.setShiftKeyDown(false);
			Block.dropResources(Blocks.DIAMOND_ORE.defaultBlockState(), level, pos, null, player, tool);
			long experienceOrbs = level.getEntitiesOfClass(ExperienceOrb.class, probe, entity -> true).size();
			check("自动熔炼保留方块经验结算", experienceOrbs > 0,
					"experience_orbs=" + experienceOrbs);
		} finally {
			config.enableAutoSmelt = oldAutoSmelt;
			player.setShiftKeyDown(oldSneaking);
			clearDropProbe(level, probe);
		}
	}

	private static void clearDropProbe(ServerLevel level, AABB probe) {
		level.getEntitiesOfClass(ItemEntity.class, probe, entity -> true).forEach(ItemEntity::discard);
		level.getEntitiesOfClass(ExperienceOrb.class, probe, entity -> true).forEach(ExperienceOrb::discard);
	}


	private static void checkScholarPickup(ServerPlayer player) {
		var config = com.summy.enchantment.config.SummyEnchantmentConfig.get();
		boolean wasEnabled = config.enableScholar;
		var oldBonus = config.scholarBonusPerLevel;
		int oldLevel = player.experienceLevel;
		int oldTotal = player.totalExperience;
		float oldProgress = player.experienceProgress;
		int oldDelay = player.takeXpDelay;
		ItemStack oldHelmet = player.getItemBySlot(EquipmentSlot.HEAD);
		ItemStack oldWeapon = player.getItemBySlot(EquipmentSlot.MAINHAND);
		try {
			config.enableScholar = true;
			config.scholarBonusPerLevel = 0.5F;
			player.setItemSlot(EquipmentSlot.HEAD, ItemStack.EMPTY);
			player.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
			int plain = collectScholarOrb(player, 16);
			check("经验球未佩戴经验学者时原额发放", plain == 16, "xp=" + plain);

			player.setItemSlot(EquipmentSlot.HEAD, enchanted(Items.IRON_HELMET, ModEnchantments.SCHOLAR, 1));
			int boosted = collectScholarOrb(player, 16);
			check("经验学者只加成一次", boosted == 24, "xp=" + boosted);

			ItemStack mending = enchanted(Items.IRON_SWORD, player.serverLevel().registryAccess().registryOrThrow(Registries.ENCHANTMENT)
					.getHolderOrThrow(Enchantments.MENDING), 1);
			mending.setDamageValue(12);
			player.setItemSlot(EquipmentSlot.MAINHAND, mending);
			int repaired = collectScholarOrb(player, 16);
			check("经验学者只加成修补后的经验余额",
					mending.getDamageValue() == 0 && repaired == 15, "damage=" + mending.getDamageValue() + " xp=" + repaired);

			if (isLoaded("clumps")) {
				// 走原版发放入口，让 Clumps 合并两个不同面额的经验球。
				mending.setDamageValue(8);
				int beforeMerged = player.totalExperience;
				var world = player.serverLevel();
				var position = player.position().add(0.0D, 12.0D, 0.0D);
				var area = AABB.ofSize(position, 1.0D, 1.0D, 1.0D);
				ExperienceOrb.award(world, position, 7);
				ExperienceOrb.award(world, position, 3);
				var orbs = world.getEntitiesOfClass(ExperienceOrb.class, area, orb -> true);
				player.takeXpDelay = 0;
				orbs.forEach(orb -> orb.playerTouch(player));
				orbs.forEach(ExperienceOrb::discard);
				int granted = player.totalExperience - beforeMerged;
				check("Clumps 合并经验球只加成修补后的余额",
				        orbs.size() == 1 && mending.getDamageValue() == 0 && granted == 9,
				        "orbs=" + orbs.size() + " damage=" + mending.getDamageValue() + " xp=" + granted);
			}

			int before = player.totalExperience;
			player.giveExperiencePoints(16);
			int direct = player.totalExperience - before;
			check("直接发放经验不受经验学者影响", direct == 16, "xp=" + direct);
		} finally {
			player.setItemSlot(EquipmentSlot.HEAD, oldHelmet);
			player.setItemSlot(EquipmentSlot.MAINHAND, oldWeapon);
			player.experienceLevel = oldLevel;
			player.totalExperience = oldTotal;
			player.experienceProgress = oldProgress;
			player.takeXpDelay = oldDelay;
			config.enableScholar = wasEnabled;
			config.scholarBonusPerLevel = oldBonus;
		}
	}

	private static int collectScholarOrb(ServerPlayer player, int amount) {
		player.takeXpDelay = 0;
		int before = player.totalExperience;
		var orb = new ExperienceOrb(player.serverLevel(), player.getX(), player.getY(), player.getZ(), amount);
		orb.playerTouch(player);
		return player.totalExperience - before;
	}

	private static void checkDragonParts(ServerPlayer player) {
		ServerLevel world = player.serverLevel();
		EnderDragon dragon = EntityType.ENDER_DRAGON.create(world);
		if (dragon == null) {
			throw new IllegalStateException("无法创建末影龙回归测试实体");
		}
		var config = SummyEnchantmentConfig.get();
		float oldChance = config.surpriseChancePerLevel;
		try {
			dragon.getPhaseManager().setPhase(EnderDragonPhase.SITTING_SCANNING);
			var source = world.damageSources().playerAttack(player);
			dragon.head.hurt(source, 12.0F);
			int cooldown = dragon.invulnerableTime;
			float before = dragon.getHealth();
			ItemStack spellblade = enchanted(Items.IRON_SWORD, ModEnchantments.SPELLBLADE, 1);
			float magic = EnchantmentEffects.applySpellbladeReport(player, spellblade, dragon.head, 12.0F);
			check("末影龙头部魔剑在受伤冷却内实扣",
					cooldown > 10 && magic > 0.0F && Math.abs(before - dragon.getHealth() - magic) < 0.001F,
					"damage=" + (before - dragon.getHealth()) + " report=" + magic + " cooldown=" + cooldown);

			before = dragon.getHealth();
			dragon.head.hurt(source, 6.0F);
			check("末影龙普通后续伤害保留冷却及上一击门槛",
					dragon.getHealth() == before && dragon.invulnerableTime == cooldown,
					"damage=" + (before - dragon.getHealth()) + " cooldown=" + dragon.invulnerableTime);

			config.surpriseChancePerLevel = 1.0F;
			ItemStack surprise = enchanted(Items.IRON_SWORD, ModEnchantments.SURPRISE, 1);
			EnderDragonPart neck = java.util.Arrays.stream(dragon.getSubEntities())
					.filter(part -> part.name.equals("neck")).findFirst().orElseThrow();
			MeleeSettlement.settleHit("melee", player, surprise, neck, source,
					8.0F, 8.0F, true, true, true, true);
			check("末影龙近战出其不意保留颈部倍率",
					Math.abs(before - dragon.getHealth() - 3.0F) < 0.001F,
					"damage=" + (before - dragon.getHealth()));

			dragon.getPhaseManager().setPhase(EnderDragonPhase.HOVERING);
			dragon.invulnerableTime = 0;
			ItemStack tridentItem = enchanted(Items.TRIDENT, ModEnchantments.SURPRISE, 1);
			ThrownTrident trident = new ThrownTrident(world, player, tridentItem) {
				{ onHitEntity(new EntityHitResult(dragon.head)); }
			};
			trident.discard();
			check("末影龙投掷三叉戟出其不意实扣两段",
					Math.abs(before - dragon.getHealth() - 3.0F - 16.0F) < 0.001F,
					"trident_damage=" + (before - dragon.getHealth() - 3.0F));

			before = dragon.getHealth();
			hitDragonWithExtraArrow(world, player, dragon.head);
			check("末影龙额外箭在受伤冷却内实扣",
					Math.abs(before - dragon.getHealth() - 2.0F) < 0.001F,
					"damage=" + (before - dragon.getHealth()));


			ArrowTraits.clearPlayer(player);
			dragon.invulnerableTime = 0;
			before = dragon.getHealth();
			boolean headLanded = hitWithDeathEyeArrow(world, player, dragon.head);
			dragon.invulnerableTime = 0;
			boolean neckLanded = hitWithDeathEyeArrow(world, player, neck);
			check("死亡之眼按龙头和颈部的实际扣血累计两层",
					headLanded && neckLanded && dragon.getHealth() < before
							&& ArrowTraits.stacks(player.getUUID()) == 2,
					"healthLost=" + (before - dragon.getHealth()) + " stacks=" + ArrowTraits.stacks(player.getUUID()));

			dragon.getPhaseManager().setPhase(EnderDragonPhase.SITTING_SCANNING);
			before = dragon.getHealth();
			hitDragonWithExtraArrow(world, player, dragon.head);
			check("末影龙停栖仍免疫额外箭", dragon.getHealth() == before,
					"damage=" + (before - dragon.getHealth()));

			boolean immuneLanded = hitWithDeathEyeArrow(world, player, dragon.head);
			check("死亡之眼未将停栖免疫判为命中",
					!immuneLanded && dragon.getHealth() == before && ArrowTraits.stacks(player.getUUID()) == 2,
					"landed=" + immuneLanded + " stacks=" + ArrowTraits.stacks(player.getUUID()));
			ArrowTraits.clearPlayer(player);

			dragon.getPhaseManager().setPhase(EnderDragonPhase.DYING);
			magic = EnchantmentEffects.applySpellbladeReport(player, spellblade, dragon.head, 12.0F);
			check("末影龙免疫阶段的魔剑报告为零", magic == 0.0F && dragon.getHealth() == before,
					"damage=" + (before - dragon.getHealth()) + " report=" + magic);
		} finally {
			config.surpriseChancePerLevel = oldChance;
			dragon.discard();
		}
	}

	private static void hitDragonWithExtraArrow(ServerLevel world, ServerPlayer player, EnderDragonPart part) {
		Arrow arrow = new Arrow(EntityType.ARROW, world) {
			{
				setOwner(player);
				setDeltaMovement(1.0D, 0.0D, 0.0D);
				EnchantmentEffects.markExtraHitArrow(this);
				onHitEntity(new EntityHitResult(part));
			}
		};
		arrow.discard();
	}

	private static boolean hitWithDeathEyeArrow(ServerLevel world, ServerPlayer player, Entity target) {
		Arrow arrow = new Arrow(EntityType.ARROW, world) {
			{
				setOwner(player);
				setDeltaMovement(1.0D, 0.0D, 0.0D);
				ArrowTraits.markDeathEye(this, player);
				onHitEntity(new EntityHitResult(target));
			}
		};
		boolean landed = ArrowTraits.hitLiving(arrow.getId());
		arrow.discard();
		ArrowTraits.forget(arrow.getId());
		return landed;
	}

	private static void checkExtraArrowFailureIsNotRetried(ServerPlayer player) {
		ServerLevel level = player.serverLevel();
		BlockPos pos = player.blockPosition().above(18);
		RejectingZombie target = new RejectingZombie(level);
		target.moveTo(
				pos.getX() + 2.5D, pos.getY(), pos.getZ() + 0.5D, 0.0F, 0.0F);
		target.setNoAi(true);
		target.setNoGravity(true);
		target.setPersistenceRequired();
		target.addTag(TEST_TAG);
		level.addFreshEntity(target);

		AbstractArrow arrow = EntityType.ARROW.create(level);
		if (arrow == null) {
			throw new IllegalStateException("无法创建额外箭测试实体");
		}
		arrow.setOwner(player);
		arrow.moveTo(pos.getX() + 0.5D, pos.getY() + 0.9D, pos.getZ() + 0.5D, 0.0F, 0.0F);
		arrow.setNoGravity(true);
		arrow.setDeltaMovement(1.0D, 0.0D, 0.0D);
		EnchantmentEffects.markExtraHitArrow(arrow);
		level.addFreshEntity(arrow);
		for (int i = 0; i < 8 && !arrow.isRemoved() && target.damageAttempts == 0; i++) {
			arrow.tick();
		}
		check("额外箭首次伤害失败后不重试", target.damageAttempts == 1,
				"damage_attempts=" + target.damageAttempts);
		arrow.discard();
		target.discard();
	}

	private static void checkRevengeWindowCleanup(ServerPlayer player) {
		Map<Object, Object> windows = staticMap(EnchantmentEffects.class, "REVENGE_WINDOW");
		windows.clear();
		UUID playerId = player.getUUID();
		windows.put(playerId, player.level().getGameTime() - 1L);
		EnchantmentEffects.revengeMultiplier(player);
		check("复仇过期窗口即时清理", !windows.containsKey(playerId),
				"remaining=" + windows.size());

		windows.put(playerId, player.level().getGameTime() + 60L);
		EnchantmentEffects.clearRevengeWindow(playerId);
		check("复仇断线窗口清理", !windows.containsKey(playerId),
				"remaining=" + windows.size());

		windows.put(playerId, player.level().getGameTime() + 60L);
		windows.put(UUID.randomUUID(), player.level().getGameTime() + 60L);
		EnchantmentEffects.clearRevengeWindows();
		check("复仇停服窗口清理", windows.isEmpty(),
				"remaining=" + windows.size());
		windows.clear();
	}

	@SuppressWarnings("unchecked")
	private static Map<Object, Object> staticMap(Class<?> owner, String fieldName) {
		try {
			Field field = owner.getDeclaredField(fieldName);
			field.setAccessible(true);
			Object value = field.get(null);
			if (value instanceof Map<?, ?> map) {
				return (Map<Object, Object>) map;
			}
		} catch (ReflectiveOperationException exception) {
			log("读取静态映射失败：" + owner.getSimpleName() + "#" + fieldName + " " + exception);
		}
		return Map.of();
	}

	private static final class RejectingZombie extends Zombie {
		private int damageAttempts;

		private RejectingZombie(ServerLevel level) {
			super(EntityType.ZOMBIE, level);
		}

		@Override
		public boolean hurt(DamageSource source, float amount) {
			damageAttempts++;
			return false;
		}
	}

	private static void checkCoreRules(ServerPlayer player) {
		check("动态附魔 API 数量", SummyEnchantmentApi.enchantmentIds().size() == 32,
				"size=" + SummyEnchantmentApi.enchantmentIds().size());
		check("附魔等级元数据", SummyEnchantmentApi.enchantmentMaxLevel("sharpness_plus") == 5,
				"sharpness_plus=" + SummyEnchantmentApi.enchantmentMaxLevel("sharpness_plus"));
		check("宝藏与诅咒标签",
				SummyEnchantmentApi.isTreasure("execution")
						&& SummyEnchantmentApi.isTreasure("hidden_blade")
						&& SummyEnchantmentApi.isCursed("life_mending"),
				"execution=" + SummyEnchantmentApi.isTreasure("execution")
						+ " hidden_blade=" + SummyEnchantmentApi.isTreasure("hidden_blade")
						+ " life_mending=" + SummyEnchantmentApi.isCursed("life_mending"));
		check("未知附魔查询安全", SummyEnchantmentApi.enchantmentMaxLevel("missing:missing") == 0
						&& SummyEnchantmentApi.enchantmentRarity("missing:missing").isEmpty(),
				"max=" + SummyEnchantmentApi.enchantmentMaxLevel("missing:missing"));

		player.removeAllEffects();
		player.addEffect(new MobEffectInstance(MobEffects.DAMAGE_BOOST, 200, 0, false, false, false));
		check("力量 Plus 保留原版效果 ID",
				!player.hasEffect(ModStatusEffects.STRENGTH) && player.hasEffect(MobEffects.DAMAGE_BOOST),
				"custom=" + player.hasEffect(ModStatusEffects.STRENGTH)
						+ " vanilla=" + player.hasEffect(MobEffects.DAMAGE_BOOST));
		check("力量Plus I 倍率", Math.abs(CombatFormulas.strengthMultiplier(player) - 1.5F) < 0.001F,
				"multiplier=" + CombatFormulas.strengthMultiplier(player));
		player.removeAllEffects();

		var enchantments = player.serverLevel().registryAccess()
				.registryOrThrow(Registries.ENCHANTMENT);
		Holder<Enchantment> protection = enchantments.getHolder(Enchantments.PROTECTION).orElse(null);
		check("保护最大等级为 V", protection != null && protection.value().getMaxLevel() == 5,
				"max=" + (protection == null ? "missing" : protection.value().getMaxLevel()));

		Holder<Enchantment> power = enchantments.getHolder(Enchantments.POWER).orElse(null);
		boolean originalCrossbowCompat = com.summy.enchantment.config.SummyEnchantmentConfig.get()
				.enableCrossbowCompat;
		try {
			com.summy.enchantment.config.SummyEnchantmentConfig.get().enableCrossbowCompat = true;
			check("弓附魔可用于弩",
					power != null && power.value().canEnchant(new ItemStack(Items.CROSSBOW)),
					"power=" + (power != null));
			check("SE 弩专属附魔可用于弩",
					ModEnchantments.ARROW_VELOCITY.entry() != null
							&& ModEnchantments.ARROW_VELOCITY.entry().value()
									.canEnchant(new ItemStack(Items.CROSSBOW)),
					"arrow_velocity=" + (ModEnchantments.ARROW_VELOCITY.entry() != null));
		} finally {
			com.summy.enchantment.config.SummyEnchantmentConfig.get()
					.enableCrossbowCompat = originalCrossbowCompat;
		}

		Holder<Enchantment> loyalty = enchantments.getHolder(Enchantments.LOYALTY).orElse(null);
		ItemStack trident = enchanted(Items.TRIDENT, loyalty, 1);
		check("忠诚改版识别", EnchantmentEffects.isLoyaltyReworkActive(trident),
				"loyalty=" + (loyalty != null));
		player.getInventory().clearContent();
		player.setItemSlot(EquipmentSlot.MAINHAND, trident);
		EnchantmentEffects.setLoyaltyThrowCooldown(player);
		check("忠诚假三叉戟冷却已登记", player.getCooldowns().isOnCooldown(Items.TRIDENT),
				"cooling=" + player.getCooldowns().isOnCooldown(Items.TRIDENT));
		EnchantmentEffects.tickLoyaltyCooldown(player);
		check("无在飞假三叉戟时冷却撤销", !player.getCooldowns().isOnCooldown(Items.TRIDENT),
				"cooling=" + player.getCooldowns().isOnCooldown(Items.TRIDENT));

		AnvilMenu anvil = new AnvilMenu(1, player.getInventory());
		check("铁砧菜单加载与点数成本入口", anvil.getCost() == 0, "cost=" + anvil.getCost());

		EnchantmentEffects.clearHiddenBlade(player.getUUID());
		player.setItemSlot(EquipmentSlot.MAINHAND,
				enchanted(Items.IRON_SWORD, ModEnchantments.HIDDEN_BLADE, 1));
		for (int i = 0; i < 20; i++) {
			EnchantmentEffects.tickHiddenBlade(player);
		}
		check("藏剑蓄力累计",
				EnchantmentEffects.hiddenBladeChargedTicks(player) == 20
						&& EnchantmentEffects.hiddenBladeBonus(player) > 0.0F,
				"ticks=" + EnchantmentEffects.hiddenBladeChargedTicks(player)
						+ " bonus=" + EnchantmentEffects.hiddenBladeBonus(player));
		EnchantmentEffects.onHiddenBladeSwing(player, null, false);
		check("藏剑挥砍清空并进入冷却",
				EnchantmentEffects.hiddenBladeChargedTicks(player) == 0
						&& EnchantmentEffects.hiddenBladeCooldownRemaining(player) > 0,
				"ticks=" + EnchantmentEffects.hiddenBladeChargedTicks(player)
						+ " cooldown=" + EnchantmentEffects.hiddenBladeCooldownRemaining(player));
		EnchantmentEffects.clearHiddenBlade(player.getUUID());

		ArrowTraits.clearPlayer(player);
		AbstractArrow arrow = EntityType.ARROW.create(player.serverLevel());
		if (arrow == null) {
			check("死亡之眼箭实体创建", false, "EntityType.ARROW.create=null");
		} else {
			arrow.moveTo(player.getX(), player.getY() + 1.0D, player.getZ(), 0.0F, 0.0F);
			player.serverLevel().addFreshEntity(arrow);
			ArrowTraits.markDeathEye(arrow, player);
			Zombie target = spawnTarget(player, 100.0F, 100.0F);
			ArrowTraits.recordHit(arrow, target);
			check("死亡之眼命中加层",
					ArrowTraits.hasDeathEye(arrow) && ArrowTraits.stacks(player.getUUID()) == 1,
					"stacks=" + ArrowTraits.stacks(player.getUUID())
							+ " multiplier=" + ArrowTraits.deathEyeMultiplier(arrow));
			ArrowTraits.recordMiss(arrow);
			check("死亡之眼落空清层", ArrowTraits.stacks(player.getUUID()) == 0,
					"stacks=" + ArrowTraits.stacks(player.getUUID()));
			target.discard();
			arrow.discard();
		}
		player.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
	}

	/**
	 * 用官方 Farmer's Delight 1.3.4 与 Twilight Dusk 1.2fix1 做兼容行为断言。
	 *
	 * <p>版本号固定检查可以避免测试目录里残留旧 JAR 时“看似通过、实际没测到目标版本”。
	 */
	private static void checkCompatibilityFixtures(ServerPlayer player) {
		if (isLoaded("farmersdelight")) {
			String version = modVersion("farmersdelight");
			check("Farmer's Delight 官方测试版本", "1.20.1-1.3.4".equals(version), "version=" + version);
			checkBigStomachWithNourishment(player);
		}
		if (isLoaded("twilight_dusk")) {
			String version = modVersion("twilight_dusk");
			check("Twilight Dusk 官方测试版本", "1.2fix1".equals(version), "version=" + version);
			checkTwilightGravityCoexistence(player);
		}
	}

	/** 大胃袋的 40 点容量必须真实生效，且 Farmer's Delight 的滋养仍可让满值玩家进食。 */
	private static void checkBigStomachWithNourishment(ServerPlayer player) {
		player.setItemSlot(EquipmentSlot.CHEST,
				enchanted(Items.IRON_CHESTPLATE, ModEnchantments.BIG_STOMACH, 5));
		FoodData food = player.getFoodData();
		food.setFoodLevel(0);
		food.setSaturation(0.0F);
		food.eat(30, 0.0F);
		check("大胃袋与饥饿值上限共存：第一段进食", food.getFoodLevel() == 30,
				"food=" + food.getFoodLevel() + " cap=" + EnchantmentEffects.foodLevelCap(player));
		food.eat(20, 0.0F);
		check("大胃袋与饥饿值上限共存：到达 40", food.getFoodLevel() == 40,
				"food=" + food.getFoodLevel() + " cap=" + EnchantmentEffects.foodLevelCap(player));
		check("大胃袋与饥饿值上限共存：满值时 needsFood=false", !food.needsFood(),
				"food=" + food.getFoodLevel());

		Holder<MobEffect> nourishment = player.serverLevel().registryAccess()
				.registryOrThrow(Registries.MOB_EFFECT)
				.getHolder(ResourceKey.create(Registries.MOB_EFFECT,
						ResourceLocation.fromNamespaceAndPath("farmersdelight", "nourishment")))
				.orElse(null);
		if (nourishment == null) {
			check("Farmer's Delight 滋养效果已注册", false, "farmersdelight:nourishment=null");
		} else {
			player.addEffect(new MobEffectInstance(nourishment, 200, 0));
			check("Farmer's Delight 滋养在满值时仍允许进食", player.canEat(false),
					"food=" + food.getFoodLevel() + " nourishment=" + player.hasEffect(nourishment));
			player.removeEffect(nourishment);
		}

		player.setItemSlot(EquipmentSlot.CHEST, ItemStack.EMPTY);
		food.setFoodLevel(20);
		food.setSaturation(5.0F);
	}

	/**
	 * Twilight Dusk 只把幻影箭的原版重力常量减半；SE 应在此基础上再乘轻盈倍率。
	 *
	 * <p>不依赖私有字段或硬编码 0.05：直接让四支箭各 tick 一次，比较实际纵向速度。
	 */
	private static void checkTwilightGravityCoexistence(ServerPlayer player) {
		try {
			float normal = sampleArrowGravity(player, "github.gold_block.entity.KnightArrow", 0);
			float phantom = sampleArrowGravity(player, "github.gold_block.entity.PhantomKnightArrow", 0);
			float lightNormal = sampleArrowGravity(
					player, "github.gold_block.entity.KnightArrow", 2);
			float lightPhantom = sampleArrowGravity(
					player, "github.gold_block.entity.PhantomKnightArrow", 2);
			float twilightRatio = phantom / normal;
			float seOnNormalRatio = lightNormal / normal;
			float combinedOnPhantomRatio = lightPhantom / phantom;
			float expectedSeRatio = 1.0F - Math.min(0.9F,
					2.0F * com.summy.enchantment.config.SummyEnchantmentConfig.get()
							.lightnessGravityReductionPerLevel);

			check("Twilight Dusk 幻影箭重力为普通箭的一半",
					Math.abs(twilightRatio - 0.5F) < 0.01F,
					"normal=" + normal + " phantom=" + phantom + " ratio=" + twilightRatio);
			check("SE 轻盈与 Twilight Dusk 重力乘算（普通箭）",
					Math.abs(seOnNormalRatio - expectedSeRatio) < 0.01F,
					"ratio=" + seOnNormalRatio + " expected=" + expectedSeRatio);
			check("SE 轻盈与 Twilight Dusk 重力乘算（幻影箭）",
					Math.abs(combinedOnPhantomRatio - expectedSeRatio) < 0.01F,
					"ratio=" + combinedOnPhantomRatio + " expected=" + expectedSeRatio);
		} catch (ReflectiveOperationException exception) {
			check("Twilight Dusk 测试箭构造", false, exception.toString());
		}
	}

	private static float sampleArrowGravity(ServerPlayer player, String className, int lightness)
			throws ReflectiveOperationException {
		Class<?> arrowClass = Class.forName(className);
		Constructor<?> constructor = arrowClass.getConstructor(
				net.minecraft.world.level.Level.class, LivingEntity.class);
		AbstractArrow arrow = (AbstractArrow) constructor.newInstance(player.serverLevel(), player);
		arrow.moveTo(player.getX() + 4.0D, 160.0D, player.getZ(), 0.0F, 0.0F);
		arrow.setDeltaMovement(Vec3.ZERO);
		ArrowTraits.setServerLightness(arrow, lightness);
		player.serverLevel().addFreshEntity(arrow);
		arrow.tick();
		float velocityY = (float) arrow.getDeltaMovement().y;
		ArrowTraits.setServerLightness(arrow, 0);
		arrow.discard();
		return velocityY;
	}

	private static void checkLifeShield(ServerPlayer player) {
		Holder<Enchantment> celestial = external(player, "celestial_enchantments", "life_shield");
		ItemStack both = enchanted(Items.IRON_CHESTPLATE, ModEnchantments.LIFE_SHIELD, 5);
		if (celestial != null) {
			both.enchant(celestial, 5);
		}
		player.setItemSlot(EquipmentSlot.CHEST, both);
		EnchantmentEffects.clearLifeShield(player);
		player.setAbsorptionAmount(0.0F);
		player.setHealth(10.0F);
		player.heal(5.0F);
		float seShield = EnchantmentEffects.lifeShield(player);
		float absorption = player.getAbsorptionAmount();
		if (celestial != null) {
			check("Celestial 生命护盾：SE 退让", Math.abs(seShield) < 0.01F, "SE=" + seShield);
			check("Celestial 生命护盾：对方结算", absorption >= 5.0F,
					"absorption=" + absorption + " health=" + player.getHealth());
		} else {
			check("SE 生命护盾单装：属性累积", Math.abs(seShield - 5.0F) < 0.01F, "SE=" + seShield);
			check("SE 生命护盾单装：吸收池同步", absorption >= 5.0F, "absorption=" + absorption);
		}

		player.setItemSlot(EquipmentSlot.CHEST,
				enchanted(Items.IRON_CHESTPLATE, ModEnchantments.LIFE_SHIELD, 5));
		EnchantmentEffects.clearLifeShield(player);
		player.setAbsorptionAmount(0.0F);
		player.setHealth(10.0F);
		player.heal(5.0F);
		check("移除 Celestial 后 SE 恢复", EnchantmentEffects.lifeShield(player) >= 5.0F,
				"SE=" + EnchantmentEffects.lifeShield(player));
		check("SE 生命护盾上限", Math.abs(EnchantmentEffects.lifeShieldCap(player) - 20.0F) < 0.01F,
				"cap=" + EnchantmentEffects.lifeShieldCap(player));
		checkMixedAbsorptionPool(player);
	}

	private static void checkMixedAbsorptionPool(ServerPlayer player) {
		SummyEnchantmentConfig config = SummyEnchantmentConfig.get();
		boolean oldLifeShield = config.enableLifeShield;
		try {
			config.enableLifeShield = true;
			player.setItemSlot(EquipmentSlot.CHEST,
					enchanted(Items.IRON_CHESTPLATE, ModEnchantments.LIFE_SHIELD, 1));
			EnchantmentEffects.clearLifeShield(player);
			player.setAbsorptionAmount(0.0F);
			float cap = EnchantmentEffects.lifeShieldCap(player, 1);
			float added = EnchantmentEffects.addLifeShield(player, cap);
			float external = Math.max(0.5F, cap / 2.0F);
			ResourceLocation externalCapId = ResourceLocation.fromNamespaceAndPath(
					SummyEnchantment.MOD_ID, "devcheck_external_absorption");
			AttributeInstance absorptionCap = player.getAttribute(Attributes.MAX_ABSORPTION);
			if (absorptionCap != null) {
				absorptionCap.addOrUpdateTransientModifier(new AttributeModifier(
						externalCapId, external, AttributeModifier.Operation.ADD_VALUE));
			}
			check("生命护盾混合池：初始 SE 份额",
					Math.abs(added - cap) < 0.01F
							&& Math.abs(EnchantmentEffects.lifeShield(player) - cap) < 0.01F
							&& Math.abs(player.getAbsorptionAmount() - cap) < 0.01F,
					"cap=" + cap + " added=" + added
							+ " se=" + EnchantmentEffects.lifeShield(player)
							+ " absorption=" + player.getAbsorptionAmount());

			player.setAbsorptionAmount(cap + external);
			EnchantmentEffects.tickLifeShield(player);
			check("生命护盾混合池：外部吸收不改变 SE 名义值",
					Math.abs(EnchantmentEffects.lifeShield(player) - cap) < 0.01F,
					"se=" + EnchantmentEffects.lifeShield(player)
							+ " absorption=" + player.getAbsorptionAmount());

			player.setAbsorptionAmount(cap);
			EnchantmentEffects.tickLifeShield(player);
			check("生命护盾混合池：共享池下降优先结算 SE",
					Math.abs(EnchantmentEffects.lifeShield(player) - (cap - external)) < 0.01F,
					"se=" + EnchantmentEffects.lifeShield(player)
							+ " expected=" + (cap - external));

			EnchantmentEffects.clearLifeShield(player);
			check("生命护盾混合池：清除 SE 保留外部吸收",
					Math.abs(player.getAbsorptionAmount() - external) < 0.01F,
					"absorption=" + player.getAbsorptionAmount() + " external=" + external);

			float readded = EnchantmentEffects.addLifeShield(player, cap);
			check("生命护盾混合池：重新增加只增加 SE 份额",
					Math.abs(readded - cap) < 0.01F
							&& Math.abs(EnchantmentEffects.lifeShield(player) - cap) < 0.01F
							&& Math.abs(player.getAbsorptionAmount() - (external + cap)) < 0.01F,
					"added=" + readded + " se=" + EnchantmentEffects.lifeShield(player)
							+ " absorption=" + player.getAbsorptionAmount());
		} finally {
			EnchantmentEffects.clearLifeShield(player);
			player.setAbsorptionAmount(0.0F);
			AttributeInstance absorptionCap = player.getAttribute(Attributes.MAX_ABSORPTION);
			if (absorptionCap != null) {
				absorptionCap.removeModifier(ResourceLocation.fromNamespaceAndPath(
						SummyEnchantment.MOD_ID, "devcheck_external_absorption"));
			}
			player.setItemSlot(EquipmentSlot.CHEST, ItemStack.EMPTY);
			config.enableLifeShield = oldLifeShield;
		}
	}

	/** 使用真实铁砧菜单和原版命令验证相同的配对规则。 */
	private static void checkEnchantmentEntryPoints(ServerPlayer player) {
		var registry = player.serverLevel().registryAccess().registryOrThrow(Registries.ENCHANTMENT);
		var infinity = registry.getHolderOrThrow(Enchantments.INFINITY);
		var mending = registry.getHolderOrThrow(Enchantments.MENDING);
		var protection = registry.getHolderOrThrow(Enchantments.PROTECTION);
		var sharpness = registry.getHolderOrThrow(Enchantments.SHARPNESS);
		var smite = registry.getHolderOrThrow(Enchantments.SMITE);
		var bane = registry.getHolderOrThrow(Enchantments.BANE_OF_ARTHROPODS);
		var sharpnessPlus = ModEnchantments.SHARPNESS_PLUS.entry();
		var endlessQuiver = ModEnchantments.ENDLESS_QUIVER.entry();
		var config = SummyEnchantmentConfig.get();
		boolean oldInfinityMending = config.enableInfinityMending;
		boolean oldSharpness = config.enableCustomSharpness;
		float oldSharpnessDamage = config.sharpnessDamagePerLevel;
		boolean oldProtection = config.enableProtectionLevel5;
		int oldProtectionMax = config.protectionMaxLevel;
		ItemStack oldWeapon = player.getMainHandItem();
		try {
			var anvil = new net.minecraft.world.inventory.AnvilMenu(1, player.getInventory(), net.minecraft.world.inventory.ContainerLevelAccess.create(player.serverLevel(), player.blockPosition()));
			var mendingBook = net.minecraft.world.item.EnchantedBookItem.createForEnchantment(
					new net.minecraft.world.item.enchantment.EnchantmentInstance(mending, 1));
			for (boolean enabled : new boolean[] {false, true}) {
				config.enableInfinityMending = enabled;
				anvil.getSlot(0).set(enchanted(Items.BOW, infinity, 1));
				anvil.getSlot(1).set(mendingBook.copy());
				anvil.createResult();
				boolean combined = !anvil.getSlot(2).getItem().isEmpty();
				check("铁砧无限与经验修补开关", combined == enabled, "enabled=" + enabled + " result=" + combined);

				ItemStack bow = enchanted(Items.BOW, mending, 1);
				player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, bow);
				checkEnchantCommand(player, enabled, "无限与经验修补");
				ItemStack blockedBow = enchanted(Items.BOW, mending, 1);
				blockedBow.enchant(endlessQuiver, 1);
				player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, blockedBow);
				checkEnchantCommand(player, false, "保留无尽箭袋互斥");

				config.enableCustomSharpness = enabled;
				var sample = enchanted(Items.IRON_SWORD, sharpnessPlus, 3);
				for (float perLevel : new float[] {0.5F, 2.0F}) {
					config.sharpnessDamagePerLevel = perLevel;
					float bonus = net.minecraft.world.item.enchantment.EnchantmentHelper.modifyDamage(
							player.serverLevel(), sample, player, player.damageSources().playerAttack(player), 1.0F) - 1.0F;
					float expected = enabled ? 3 * perLevel : 0.0F;
					check("锋利Plus 使用当前伤害配置", bonus == expected,
							"enabled=" + enabled + " perLevel=" + perLevel + " bonus=" + bonus);
				}
				check("锋利开关只放行原版锋利配对",
						net.minecraft.world.item.enchantment.Enchantment.areCompatible(sharpnessPlus, sharpness) != enabled
								&& !net.minecraft.world.item.enchantment.Enchantment.areCompatible(sharpnessPlus, smite)
								&& !net.minecraft.world.item.enchantment.Enchantment.areCompatible(sharpnessPlus, bane),
						"enabled=" + enabled);
			}
			config.enableProtectionLevel5 = true;
			for (int max : new int[] {4, 5, 6}) {
				config.protectionMaxLevel = max;
				int actual = protection.value().getMaxLevel();
				check("保护上限来自配置", actual == max, "configured=" + max + " actual=" + actual);
			}
			config.enableProtectionLevel5 = false;
			check("关闭保护上限扩展", protection.value().getMaxLevel() == 4,
					"actual=" + protection.value().getMaxLevel());
		} finally {
			player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, oldWeapon);
			config.enableInfinityMending = oldInfinityMending;
			config.enableCustomSharpness = oldSharpness;
			config.sharpnessDamagePerLevel = oldSharpnessDamage;
			config.enableProtectionLevel5 = oldProtection;
			config.protectionMaxLevel = oldProtectionMax;
		}
	}

	private static void checkEnchantCommand(ServerPlayer player, boolean expected, String label) {
		checkEnchantCommand(player, expected, "minecraft:infinity", label);
	}

	private static void checkEnchantCommand(ServerPlayer player, boolean expected, String enchantmentId, String label) {
		boolean accepted;
		try {
			accepted = player.getServer().getCommands().getDispatcher()
					.execute("enchant @s " + enchantmentId + " 1", player.createCommandSourceStack().withPermission(4).withSuppressedOutput()) > 0;
		} catch (com.mojang.brigadier.exceptions.CommandSyntaxException expectedRejection) {
			accepted = false;
		}
		check("附魔命令：" + label, accepted == expected, "expected=" + expected + " actual=" + accepted);
	}

	private static void checkEnchantmentCompatibilityMatrix(ServerPlayer player) {
		SummyEnchantmentConfig config = SummyEnchantmentConfig.get();
		boolean oldSharpness = config.enableCustomSharpness;
		boolean oldCrossbowCompat = config.enableCrossbowCompat;
		boolean oldInfinityMending = config.enableInfinityMending;
		Registry<Enchantment> registry = player.serverLevel().registryAccess()
				.registryOrThrow(Registries.ENCHANTMENT);
		try {
			config.enableCustomSharpness = true;
			config.enableCrossbowCompat = true;
			config.enableInfinityMending = true;
			Holder<Enchantment> sharpness = registry.getHolderOrThrow(Enchantments.SHARPNESS);
			Holder<Enchantment> infinity = registry.getHolderOrThrow(Enchantments.INFINITY);
			Holder<Enchantment> mending = registry.getHolderOrThrow(Enchantments.MENDING);
			Holder<Enchantment> power = registry.getHolderOrThrow(Enchantments.POWER);
			Holder<Enchantment> piercing = registry.getHolderOrThrow(Enchantments.PIERCING);

			check("附魔互斥：锋利Plus与原版锋利",
					incompatible(sharpness, ModEnchantments.SHARPNESS_PLUS.entry())
							&& incompatible(ModEnchantments.SHARPNESS_PLUS.entry(), sharpness),
					"vanilla_to_custom=" + incompatible(sharpness, ModEnchantments.SHARPNESS_PLUS.entry())
							+ " custom_to_vanilla=" + incompatible(
									ModEnchantments.SHARPNESS_PLUS.entry(), sharpness));
			check("附魔互斥：自动熔炼与精准采集",
					incompatible(ModEnchantments.AUTO_SMELT.entry(),
							registry.getHolderOrThrow(Enchantments.SILK_TOUCH))
							&& incompatible(registry.getHolderOrThrow(Enchantments.SILK_TOUCH),
									ModEnchantments.AUTO_SMELT.entry()),
					"auto_to_silk=" + incompatible(ModEnchantments.AUTO_SMELT.entry(),
							registry.getHolderOrThrow(Enchantments.SILK_TOUCH))
							+ " silk_to_auto=" + incompatible(registry.getHolderOrThrow(Enchantments.SILK_TOUCH),
									ModEnchantments.AUTO_SMELT.entry()));
			check("附魔互斥：无尽箭袋与无限",
					incompatible(ModEnchantments.ENDLESS_QUIVER.entry(), infinity)
							&& incompatible(infinity, ModEnchantments.ENDLESS_QUIVER.entry()),
					"endless_to_infinity=" + incompatible(ModEnchantments.ENDLESS_QUIVER.entry(), infinity)
							+ " infinity_to_endless=" + incompatible(
									infinity, ModEnchantments.ENDLESS_QUIVER.entry()));
			check("附魔互斥：破空之愿与本能释放",
					incompatible(ModEnchantments.SKY_WISH.entry(), ModEnchantments.INSTINCTIVE_RELEASE.entry())
							&& incompatible(ModEnchantments.INSTINCTIVE_RELEASE.entry(),
									ModEnchantments.SKY_WISH.entry()),
					"sky_to_instinct=" + incompatible(
							ModEnchantments.SKY_WISH.entry(), ModEnchantments.INSTINCTIVE_RELEASE.entry())
							+ " instinct_to_sky=" + incompatible(
									ModEnchantments.INSTINCTIVE_RELEASE.entry(), ModEnchantments.SKY_WISH.entry()));
			check("附魔互通：弓弩物品可附性",
					power.value().canEnchant(new ItemStack(Items.CROSSBOW))
							&& piercing.value().canEnchant(new ItemStack(Items.BOW)),
					"crossbow_power=" + power.value().canEnchant(new ItemStack(Items.CROSSBOW))
							+ " bow_piercing=" + piercing.value().canEnchant(new ItemStack(Items.BOW)));
			check("附魔共存：无限与经验修补",
					compatible(infinity, mending) && compatible(mending, infinity),
					"infinity_to_mending=" + compatible(infinity, mending)
							+ " mending_to_infinity=" + compatible(mending, infinity));
			checkRangedCompatibility(player, registry);

			String forbiddenSelection = "";
			List<Item> candidateItems = List.of(Items.DIAMOND_SWORD, Items.DIAMOND_PICKAXE,
					Items.BOW, Items.CROSSBOW);
			for (int draw = 0; draw < 256 && forbiddenSelection.isEmpty(); draw++) {
				for (Item item : candidateItems) {
					Set<Holder<Enchantment>> candidates = new java.util.HashSet<>();
					for (EnchantmentInstance entry : EnchantmentHelper.selectEnchantment(
							RandomSource.create(0x5E5E5E5EL + draw), new ItemStack(item), 30,
							registry.holders().map(found -> (Holder<Enchantment>) found))) {
						candidates.add(entry.enchantment);
					}
					forbiddenSelection = candidateViolation(item, candidates, sharpness, infinity,
							registry.getHolderOrThrow(Enchantments.SILK_TOUCH));
					if (!forbiddenSelection.isEmpty()) {
						break;
					}
				}
			}
			check("附魔随机结果不含互斥组合", forbiddenSelection.isEmpty(),
					"rolls=1024 forbidden=" + !forbiddenSelection.isEmpty()
							+ " detail=" + forbiddenSelection);
		} finally {
			config.enableCustomSharpness = oldSharpness;
			config.enableCrossbowCompat = oldCrossbowCompat;
			config.enableInfinityMending = oldInfinityMending;
		}
	}

	private static void checkRangedCompatibility(ServerPlayer player, Registry<Enchantment> registry) {
		var world = player.serverLevel();
		var mode = player.gameMode.getGameModeForPlayer();
		var hand = net.minecraft.world.InteractionHand.MAIN_HAND;
		var offhand = net.minecraft.world.InteractionHand.OFF_HAND;
		ItemStack oldHand = player.getMainHandItem();
		ItemStack oldOffhand = player.getOffhandItem();
		var config = SummyEnchantmentConfig.get();
		float oldChance = config.phantomArrowChancePerLevel;
		boolean oldPhantom = config.enablePhantomArrow;
		boolean oldCompat = config.enableCrossbowCompat;
		var multishot = registry.getHolderOrThrow(Enchantments.MULTISHOT);
		var piercing = registry.getHolderOrThrow(Enchantments.PIERCING);
		var power = registry.getHolderOrThrow(Enchantments.POWER);
		var infinity = registry.getHolderOrThrow(Enchantments.INFINITY);
		var crossbow = (net.minecraft.world.item.CrossbowItem) Items.CROSSBOW;
		var probe = player.getBoundingBox().inflate(3.0D);
		try {
			player.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
			config.enablePhantomArrow = true;
			config.phantomArrowChancePerLevel = 1.0F;
			for (boolean enabled : new boolean[] {true, false, true}) {
				config.enableCrossbowCompat = enabled;
				var anvil = new AnvilMenu(1, player.getInventory(), net.minecraft.world.inventory.ContainerLevelAccess.create(world, player.blockPosition()));
				anvil.getSlot(0).set(new ItemStack(Items.CROSSBOW));
				anvil.getSlot(1).set(net.minecraft.world.item.EnchantedBookItem.createForEnchantment(new EnchantmentInstance(power, 1)));
				anvil.createResult();
				check("弓弩互通：生存铁砧力量弩", anvil.getSlot(2).getItem().isEmpty() != enabled,
						"enabled=" + enabled);
				player.setItemInHand(hand, new ItemStack(Items.BOW));
				checkEnchantCommand(player, enabled, "minecraft:piercing", "弓弩互通穿透弓");

				world.getEntitiesOfClass(AbstractArrow.class, probe, arrow -> arrow.getOwner() == player)
						.forEach(AbstractArrow::discard);
				player.setItemInHand(offhand, new ItemStack(Items.ARROW, 12));
				for (ItemStack weapon : List.of(new ItemStack(Items.BOW), enchanted(Items.BOW, multishot, 1),
						enchanted(Items.CROSSBOW, multishot, 1), enchanted(Items.BOW, piercing, 1),
						enchanted(Items.CROSSBOW, power, 1), enchanted(Items.BOW, power, 1),
						new ItemStack(Items.CROSSBOW), enchanted(Items.CROSSBOW, ModEnchantments.PHANTOM_ARROW, 1))) {
					player.setItemInHand(hand, weapon);
					if (weapon.is(Items.CROSSBOW)) {
						crossbow.releaseUsing(weapon, world, player, 0);
						crossbow.performShooting(world, player, hand, weapon, 3.15F, 0.0F, null);
					} else {
						weapon.getItem().releaseUsing(weapon, world, player, weapon.getUseDuration(player) - 15);
					}
					var arrows = world.getEntitiesOfClass(AbstractArrow.class, probe, arrow -> arrow.getOwner() == player);
					boolean isCrossbow = weapon.is(Items.CROSSBOW);
					boolean isMultishot = EnchantmentRef.level(weapon, Enchantments.MULTISHOT) != 0;
					boolean isPhantom = ModEnchantments.PHANTOM_ARROW.level(weapon) != 0;
					int expected = isMultishot && (isCrossbow || enabled) ? 3 : isPhantom && enabled ? 2 : 1;
					check("弓弩互通：实际产箭数", arrows.size() == expected,
							"enabled=" + enabled + " item=" + weapon + " multishot=" + isMultishot
									+ " phantom=" + isPhantom + " expected=" + expected + " actual=" + arrows.size());
					if (arrows.size() == 1 && EnchantmentRef.level(weapon, Enchantments.PIERCING) > 0) {
						int actual = arrows.getFirst().getPierceLevel();
						check("弓弩互通：穿透弓实际穿透", actual == (enabled ? 1 : 0),
								"enabled=" + enabled + " pierce=" + actual);
					}
					if (arrows.size() == 1 && (isCrossbow && !isMultishot && !isPhantom
							|| EnchantmentRef.level(weapon, Enchantments.POWER) > 0)) {
						var arrow = arrows.getFirst();
						float expectedBonus = EnchantmentRef.level(weapon, Enchantments.POWER) > 0
								&& (!isCrossbow || enabled) ? 0.5F : 0.0F;
						float actual = measureArrowDamage(world, player, arrow);
						check("弓弩互通：力量实际伤害结算一次", actual == 4.0F + 2.0F * expectedBonus,
								"enabled=" + enabled + " item=" + weapon + " actual=" + actual);
					}
					arrows.forEach(AbstractArrow::discard);
				}

				player.setItemInHand(offhand, ItemStack.EMPTY);
				ItemStack emptyCrossbow = enchanted(Items.CROSSBOW, infinity, 1);
				emptyCrossbow.enchant(ModEnchantments.PHANTOM_ARROW.entry(), 1);
				player.setItemInHand(hand, emptyCrossbow);
				crossbow.use(world, player, hand);
				boolean started = player.isUsingItem();
				crossbow.releaseUsing(emptyCrossbow, world, player, 0);
				player.stopUsingItem();
				boolean charged = net.minecraft.world.item.CrossbowItem.isCharged(emptyCrossbow);
				check("弓弩互通：无箭时只在开启状态正常蓄力", started == enabled && charged == enabled,
						"enabled=" + enabled + " started=" + started + " charged=" + charged);
				crossbow.performShooting(world, player, hand, emptyCrossbow, 3.15F, 0.0F, null);
				var emptyAmmoArrows = world.getEntitiesOfClass(AbstractArrow.class, probe, arrow -> arrow.getOwner() == player);
				check("弓弩互通：无箭旧幻影弩实际发射", emptyAmmoArrows.size() == (enabled ? 2 : 0),
						"enabled=" + enabled + " arrows=" + emptyAmmoArrows.size());
				emptyAmmoArrows.forEach(AbstractArrow::discard);
			}
		} finally {
			player.stopUsingItem();
			player.setItemInHand(hand, oldHand);
			player.setItemInHand(offhand, oldOffhand);
			player.setGameMode(mode);
			config.phantomArrowChancePerLevel = oldChance;
			config.enablePhantomArrow = oldPhantom;
			config.enableCrossbowCompat = oldCompat;
		}
	}

	private static float measureArrowDamage(ServerLevel world, ServerPlayer player, AbstractArrow arrow) {
		var target = EntityType.PIG.create(world);
		if (target == null) {
			throw new IllegalStateException("无法创建测伤目标");
		}
		// 将真实发射的箭和无甲目标放到固定距离，统一速度并取消暴击随机值。
		var pos = player.blockPosition().above(18);
		target.moveTo(pos.getX() + 2.5D, pos.getY(), pos.getZ() + 0.5D, 0.0F, 0.0F);
		target.setNoGravity(true);
		world.addFreshEntity(target);
		try {
			arrow.setPos(pos.getX() + 0.5D, pos.getY() + 0.45D, pos.getZ() + 0.5D);
			arrow.setNoGravity(true);
			arrow.setCritArrow(false);
			arrow.setDeltaMovement(2.0D, 0.0D, 0.0D);
			float before = target.getHealth();
			for (int tick = 0; tick < 2 && !arrow.isRemoved() && target.getHealth() == before; tick++) {
				arrow.tick();
			}
			return before - target.getHealth();
		} finally {
			target.discard();
			arrow.discard();
		}
	}

	private static boolean compatible(Holder<Enchantment> first, Holder<Enchantment> second) {
		return first != null && second != null
				&& EnchantmentHelper.isEnchantmentCompatible(List.of(first), second);
	}

	private static boolean incompatible(Holder<Enchantment> first, Holder<Enchantment> second) {
		return first != null && second != null && !compatible(first, second);
	}

	private static boolean containsPair(Set<Holder<Enchantment>> candidates,
			Holder<Enchantment> first, Holder<Enchantment> second) {
		return first != null && second != null
				&& candidates.contains(first) && candidates.contains(second);
	}

	private static String candidateViolation(Item item, Set<Holder<Enchantment>> candidates,
			Holder<Enchantment> sharpness, Holder<Enchantment> infinity, Holder<Enchantment> silkTouch) {
		if (candidates.contains(sharpness)) {
			return item + ":[vanilla_sharpness]";
		}
		if (containsPair(candidates, ModEnchantments.AUTO_SMELT.entry(), silkTouch)) {
			return item + ":[auto_smelt,silk_touch]";
		}
		if (containsPair(candidates, ModEnchantments.ENDLESS_QUIVER.entry(), infinity)) {
			return item + ":[endless_quiver,infinity]";
		}
		if (containsPair(candidates, ModEnchantments.SKY_WISH.entry(),
				ModEnchantments.INSTINCTIVE_RELEASE.entry())) {
			return item + ":[sky_wish,instinctive_release]";
		}
		return "";
	}

	/** 按真实菜单的预览成本点击输出槽，验证接管与扣费。 */
	private static void checkApothicAnvil(ServerPlayer player) {
		boolean upstream = isLoaded("apothic_enchanting");
		check("铁砧接管与加载的附魔模块一致", AnvilCostCompat.isApothicEnchantingLoaded() == upstream,
				"ApothicEnchanting=" + upstream + " Apotheosis=" + isLoaded("apotheosis"));
		var registry = player.serverLevel().registryAccess().registryOrThrow(Registries.ENCHANTMENT);
		var mending = registry.getHolderOrThrow(Enchantments.MENDING);
		var config = SummyEnchantmentConfig.get();
		boolean oldAnvil = config.enableAnvilXpCost;
		boolean oldCreative = player.getAbilities().instabuild;
		int oldLevel = player.experienceLevel;
		int oldTotal = player.totalExperience;
		float oldProgress = player.experienceProgress;
		try {
			config.enableAnvilXpCost = true;
			player.getAbilities().instabuild = false;
			player.experienceLevel = 30;
			player.totalExperience = ExperienceMath.totalPointsForLevel(30);
			player.experienceProgress = 0.0F;
			var access = net.minecraft.world.inventory.ContainerLevelAccess.create(
					player.serverLevel(), player.blockPosition());
			var menu = new net.minecraft.world.inventory.AnvilMenu(1, player.getInventory(), access);
			menu.getSlot(0).set(new ItemStack(Items.BOW));
			menu.getSlot(1).set(net.minecraft.world.item.EnchantedBookItem.createForEnchantment(
					new EnchantmentInstance(mending, 1)));
			int vanillaLevels = Math.max(1, mending.value().getAnvilCost() / 2);
			int expectedPoints = ExperienceMath.totalPointsForLevel(vanillaLevels);
			int quoted = menu.getCost();
			check("铁砧预览与当前接管方一致", quoted == (upstream ? vanillaLevels : expectedPoints)
					&& !menu.getSlot(2).getItem().isEmpty(), "quoted=" + quoted + " upstream=" + upstream);

			int before = player.totalExperience;
			menu.clicked(2, 0, net.minecraft.world.inventory.ClickType.PICKUP, player);
			int debited = before - player.totalExperience;
			check("铁砧结算扣费一次", debited == expectedPoints
					&& !menu.getCarried().isEmpty() && menu.getSlot(2).getItem().isEmpty(),
					"expected=" + expectedPoints + " debited=" + debited);
		} finally {
			player.getAbilities().instabuild = oldCreative;
			player.experienceLevel = oldLevel;
			player.totalExperience = oldTotal;
			player.experienceProgress = oldProgress;
			config.enableAnvilXpCost = oldAnvil;
		}
	}

	private static void checkLifeMending(ServerPlayer player) {
		Holder<Enchantment> apotheosis = external(player, "apothic_enchanting", "life_mending");
		if (isLoaded("apothic_enchanting")) {
			check("生命修补：上游注册项", apotheosis != null, "apothic_enchanting:life_mending");
		}
		ItemStack chest = damaged(Items.IRON_CHESTPLATE, ModEnchantments.LIFE_MENDING, 3, 20);
		ItemStack boots = apotheosis == null
				? ItemStack.EMPTY
				: damaged(Items.IRON_BOOTS, apotheosis, 1, 20);
		player.getInventory().clearContent();
		player.setItemSlot(EquipmentSlot.CHEST, chest);
		player.setItemSlot(EquipmentSlot.FEET, boots);
		player.setAbsorptionAmount(0.0F);
		EnchantmentEffects.clearLifeShield(player);
		player.setHealth(10.0F);
		player.heal(4.0F);
		check("生命修补：SE 优先", Math.abs(player.getHealth() - 10.0F) < 0.01F,
				"health=" + player.getHealth());
		check("生命修补：SE 修到 12 点", chest.getDamageValue() == 8,
				"damage=" + chest.getDamageValue());
		if (!boots.isEmpty()) {
			check("生命修补：Apoth 被跳过", boots.getDamageValue() == 20,
					"damage=" + boots.getDamageValue());
			player.setItemSlot(EquipmentSlot.CHEST,
					new ItemStack(Items.IRON_CHESTPLATE));
			boots.setDamageValue(2);
			player.setHealth(10.0F);
			player.heal(4.0F);
			check("生命修补：SE 无目标后 Apoth 生效", boots.getDamageValue() == 0,
					"damage=" + boots.getDamageValue());
			check("生命修补：Apoth 保留剩余治疗", Math.abs(player.getHealth() - 12.0F) < 0.01F,
					"health=" + player.getHealth());
		}
		player.setItemSlot(EquipmentSlot.CHEST, ItemStack.EMPTY);
		player.setItemSlot(EquipmentSlot.FEET, ItemStack.EMPTY);
	}

	private static void checkDeathsBlessing(ServerPlayer player) {
		Holder<Enchantment> majrusz = external(player, "majruszsenchantments", "death_wish");
		player.getInventory().clearContent();
		player.setItemSlot(EquipmentSlot.CHEST,
				enchanted(Items.IRON_CHESTPLATE, ModEnchantments.DEATHS_BLESSING, 1));
		if (majrusz != null) {
			player.setItemSlot(EquipmentSlot.MAINHAND,
					enchanted(Items.IRON_SWORD, majrusz, 1));
		}
		player.setHealth(10.0F);
		player.setAbsorptionAmount(0.0F);

		Zombie target = spawnTarget(player, 100.0F, 100.0F);
		target.hurt(player.damageSources().playerAttack(player), 10.0F);
		float outgoingLost = 100.0F - target.getHealth();
		check("死神祝福：造成侧只乘一层", Math.abs(outgoingLost - 15.0F) < 0.05F,
				"lost=" + outgoingLost + " Majrusz=" + (majrusz != null));
		target.discard();

		player.setItemSlot(EquipmentSlot.CHEST, ItemStack.EMPTY);
		player.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
		Zombie victim = spawnTarget(player, 100.0F, 50.0F);
		victim.setItemSlot(EquipmentSlot.CHEST,
				enchanted(Items.IRON_CHESTPLATE, ModEnchantments.DEATHS_BLESSING, 1));
		if (majrusz != null) {
			victim.setItemSlot(EquipmentSlot.MAINHAND,
					enchanted(Items.IRON_SWORD, majrusz, 1));
		}
		victim.hurt(player.damageSources().playerAttack(player), 10.0F);
		float incomingLost = 50.0F - victim.getHealth();
		check("死神祝福：受伤侧只乘一层", Math.abs(incomingLost - 9.5F) < 0.05F,
				"lost=" + incomingLost + " Majrusz=" + (majrusz != null));
		victim.discard();

		player.setHealth(player.getMaxHealth());
		player.setAbsorptionAmount(0.0F);
	}

	private static void checkSoulGrace(ServerPlayer player) {
		soulGraceVictim = spawnTarget(player, 100.0F, 1.0F);
		soulGraceVictim.setNoGravity(true);
		soulGraceVictim.moveTo(player.getX(), player.getY() + 20.0D, player.getZ(), 0.0F, 0.0F);
		soulGraceVictim.addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE, 1200, 0));
		ItemStack chest = enchanted(Items.IRON_CHESTPLATE, ModEnchantments.SOUL_GRACE, 1);
		chest.enchant(ModEnchantments.CALAMITY.entry(), 1);
		soulGraceVictim.setItemSlot(EquipmentSlot.CHEST, chest);
		EnchantmentEffects.clearSoulGraceCooldown(soulGraceVictim);
		soulGraceVictim.addEffect(new MobEffectInstance(MobEffects.POISON, 200, 0));
		soulGraceVictim.invulnerableTime = 0;
		boolean damaged = soulGraceVictim.hurt(
				player.damageSources().playerAttack(player), 100.0F);
		check("灵魂加护拦截致命伤害并满血复活",
				damaged && soulGraceVictim.isAlive()
						&& Math.abs(soulGraceVictim.getHealth() - soulGraceVictim.getMaxHealth()) < 0.01F,
				"damaged=" + damaged + " health=" + soulGraceVictim.getHealth());
		check("灵魂加护清除负面并挂抗性",
				!soulGraceVictim.hasEffect(MobEffects.POISON)
						&& soulGraceVictim.hasEffect(MobEffects.DAMAGE_RESISTANCE),
				"poison=" + soulGraceVictim.hasEffect(MobEffects.POISON)
						+ " resistance=" + soulGraceVictim.hasEffect(MobEffects.DAMAGE_RESISTANCE));
		check("灵魂加护冷却为内置计时显示",
				soulGraceVictim.hasEffect(ModStatusEffects.SOUL_GRACE),
				"display=" + soulGraceVictim.hasEffect(ModStatusEffects.SOUL_GRACE));
		check("灵魂加护窗口内恶咒被抑制",
				EnchantmentEffects.isCalamitySuppressed(soulGraceVictim),
				"suppressed=" + EnchantmentEffects.isCalamitySuppressed(soulGraceVictim));
		soulGraceVictim.removeEffect(ModStatusEffects.SOUL_GRACE);
		check("清除冷却显示效果后灵魂加护权威计时仍阻止重复触发",
				!EnchantmentEffects.trySoulGrace(soulGraceVictim),
				"secondTrigger=false");
	}

	private static void checkSoulGraceExpired() {
		if (soulGraceVictim == null) {
			check("灵魂加护恶咒窗口结束", false, "victim=null");
			return;
		}
		check("灵魂加护 2 秒后恢复恶咒锁血",
				!EnchantmentEffects.isCalamitySuppressed(soulGraceVictim)
						&& Math.abs(soulGraceVictim.getHealth() - 1.0F) < 0.01F,
				"suppressed=" + EnchantmentEffects.isCalamitySuppressed(soulGraceVictim)
						+ " health=" + soulGraceVictim.getHealth());
		EnchantmentEffects.clearSoulGraceCooldown(soulGraceVictim);
		soulGraceVictim.discard();
		soulGraceVictim = null;
	}

	private static void checkMobStrengthToggle(ServerPlayer player) {
		var config = com.summy.enchantment.config.SummyEnchantmentConfig.get();
		mobStrengthOldRework = config.enableStrengthRework;
		mobStrengthOldApply = config.applyStrengthToMobs;
		Zombie zombie = spawnTarget(player, 100.0F, 100.0F);
		mobStrengthVictim = zombie;
		mobStrengthBaseAttack = zombie.getAttributeValue(Attributes.ATTACK_DAMAGE);
		try {
			config.enableStrengthRework = true;
			config.applyStrengthToMobs = false;
			zombie.removeAllEffects();
			zombie.addEffect(new MobEffectInstance(MobEffects.DAMAGE_BOOST, 200, 1));
			check("关闭生物力量时保留原版力量",
					zombie.hasEffect(MobEffects.DAMAGE_BOOST)
							&& !zombie.hasEffect(ModStatusEffects.STRENGTH),
					"vanilla=" + zombie.hasEffect(MobEffects.DAMAGE_BOOST)
							+ " custom=" + zombie.hasEffect(ModStatusEffects.STRENGTH));
			check("原版力量生物不吃 SE 力量乘区",
					Math.abs(CombatFormulas.strengthMultiplier(zombie) - 1.0F) < 0.001F,
					"multiplier=" + CombatFormulas.strengthMultiplier(zombie));

			config.applyStrengthToMobs = true;
			zombie.removeAllEffects();
			zombie.addEffect(new MobEffectInstance(MobEffects.DAMAGE_BOOST, 200, 1));
			check("开启生物力量后仍可查询原版力量",
					zombie.hasEffect(MobEffects.DAMAGE_BOOST)
							&& !zombie.hasEffect(ModStatusEffects.STRENGTH),
					"vanilla=" + zombie.hasEffect(MobEffects.DAMAGE_BOOST)
							+ " custom=" + zombie.hasEffect(ModStatusEffects.STRENGTH));

			check("开启力量 Plus 只保留乘区",
					Math.abs(zombie.getAttributeValue(Attributes.ATTACK_DAMAGE) - mobStrengthBaseAttack) < 0.001
							&& CombatFormulas.strengthMultiplier(zombie) > 1.0F,
					"attribute=" + zombie.getAttributeValue(Attributes.ATTACK_DAMAGE)
							+ " multiplier=" + CombatFormulas.strengthMultiplier(zombie));

			checkBeeStrengthDamage(player);

			zombie.removeAllEffects();
			zombie.addEffect(new MobEffectInstance(ModStatusEffects.STRENGTH, 200, 1, true, false, false));
			var converted = zombie.getEffect(MobEffects.DAMAGE_BOOST);
			check("旧力量 ID 施加后保留等级、时长与显示标记",
					converted != null && converted.getAmplifier() == 1 && converted.getDuration() == 200
							&& converted.isAmbient() && !converted.isVisible() && !converted.showIcon(),
					"effect=" + converted);

			// 直接准备上一版本会写入的效果数据，再走原版存取档入口。
			zombie.getActiveEffectsMap().clear();
			zombie.getActiveEffectsMap().put(ModStatusEffects.STRENGTH,
					new MobEffectInstance(ModStatusEffects.STRENGTH, 90, 2, true, true, false));
			CompoundTag saved = new CompoundTag();
			zombie.addAdditionalSaveData(saved);
			zombie.getActiveEffectsMap().clear();
			zombie.readAdditionalSaveData(saved);
			var restored = zombie.getEffect(MobEffects.DAMAGE_BOOST);
			check("旧存档力量重载后迁移为原版效果",
					restored != null && restored.getAmplifier() == 2 && restored.getDuration() == 90
							&& !restored.showIcon() && zombie.getEffect(ModStatusEffects.STRENGTH) == null,
					"effect=" + restored);

			config.applyStrengthToMobs = false;
		} catch (Throwable throwable) {
			config.enableStrengthRework = mobStrengthOldRework;
			config.applyStrengthToMobs = mobStrengthOldApply;
			zombie.discard();
			mobStrengthVictim = null;
			throw throwable;
		}
	}

	private static void checkBeeStrengthDamage(ServerPlayer player) {
		var config = SummyEnchantmentConfig.get();
		var bee = java.util.Objects.requireNonNull(EntityType.BEE.create(player.serverLevel()));
		var target = spawnTarget(player, 100.0F, 100.0F);
		float before = target.getHealth();
		try {
			bee.doHurtTarget(target);
			float base = before - target.getHealth();

			config.applyStrengthToMobs = false;
			target.invulnerableTime = 0;
			target.setHealth(before);
			bee.addEffect(new MobEffectInstance(MobEffects.DAMAGE_BOOST, 200, 0));
			bee.doHurtTarget(target);
			float vanilla = before - target.getHealth();

			config.applyStrengthToMobs = true;
			target.invulnerableTime = 0;
			target.setHealth(before);
			bee.removeEffect(MobEffects.DAMAGE_BOOST);
			bee.addEffect(new MobEffectInstance(MobEffects.DAMAGE_BOOST, 200, 0));
			bee.doHurtTarget(target);
			float plus = before - target.getHealth();

			check("蜜蜂蜇刺：原版力量生效，力量 Plus 按配置只乘一次",
					base > 0.0F && vanilla > base
							&& Math.abs(plus - base * CombatFormulas.strengthMultiplier(bee)) < 0.001F
							&& bee.hasEffect(MobEffects.DAMAGE_BOOST),
					"base=" + base + " vanilla=" + vanilla + " plus=" + plus);
		} finally {
			bee.discard();
			target.discard();
		}
	}

	private static void checkMobStrengthAutoRestore() {
		var config = com.summy.enchantment.config.SummyEnchantmentConfig.get();
		Zombie zombie = mobStrengthVictim;
		try {
			check("关闭开关后原版效果仍可查询",
					zombie != null
							&& zombie.hasEffect(MobEffects.DAMAGE_BOOST)
							&& !zombie.hasEffect(ModStatusEffects.STRENGTH),
					zombie == null ? "victim=null"
							: "vanilla=" + zombie.hasEffect(MobEffects.DAMAGE_BOOST)
									+ " custom=" + zombie.hasEffect(ModStatusEffects.STRENGTH));
			check("关闭生物参与后恢复原版加算",
					zombie != null && Math.abs(zombie.getAttributeValue(Attributes.ATTACK_DAMAGE)
							- mobStrengthBaseAttack - 9.0) < 0.001
							&& CombatFormulas.strengthMultiplier(zombie) == 1.0F,
					zombie == null ? "victim=null" : "attribute=" + zombie.getAttributeValue(Attributes.ATTACK_DAMAGE));

		} finally {
			config.enableStrengthRework = mobStrengthOldRework;
			config.applyStrengthToMobs = mobStrengthOldApply;
			if (zombie != null) {
				zombie.discard();
			}
			mobStrengthVictim = null;
		}
	}

	private static void checkMeleeSettlement(ServerPlayer player) {
		player.getInventory().clearContent();
		player.removeAllEffects();
		player.setItemSlot(EquipmentSlot.CHEST, ItemStack.EMPTY);
		player.setHealth(10.0F);
		player.setAbsorptionAmount(0.0F);
		ItemStack weapon = enchanted(Items.IRON_SWORD, ModEnchantments.SPELLBLADE, 5);
		weapon.enchant(ModEnchantments.LIFESTEAL.entry(), 3);
		check("魔剑/嗜血公式",
				Math.abs(EnchantmentEffects.spellbladeMagic(weapon, 10.0F) - 4.0F) < 0.001F
						&& Math.abs(EnchantmentEffects.lifestealHeal(weapon, 10.0F) - 2.4F) < 0.001F,
				"magic=" + EnchantmentEffects.spellbladeMagic(weapon, 10.0F)
						+ " heal=" + EnchantmentEffects.lifestealHeal(weapon, 10.0F));

		Zombie target = spawnTarget(player, 100.0F, 100.0F);
		MeleeSettlement.settleHit("devcheck", player, weapon, target,
				player.damageSources().playerAttack(player), 10.0F, 10.0F,
				true, false, false, true);
		float lost = 100.0F - target.getHealth();
		float healed = player.getHealth() - 10.0F;
		check("魔剑追加伤害落地", Math.abs(lost - 4.0F) < 0.05F,
				"lost=" + lost);
		check("嗜血按实际伤害回复", Math.abs(healed - 2.4F) < 0.05F,
				"healed=" + healed);
		target.discard();

		checkSummyReliquaryIntegration(player);

		Zombie executable = spawnTarget(player, 100.0F, 10.0F);
		ItemStack execution = enchanted(Items.IRON_SWORD, ModEnchantments.EXECUTION, 1);
		boolean executed = EnchantmentEffects.tryExecuteReport(player, executable, execution);
		check("斩杀阈值内补刀",
				executed && (executable.isDeadOrDying() || executable.getHealth() <= 0.0F),
				"executed=" + executed + " health=" + executable.getHealth());
		executable.discard();

		Zombie protectedTarget = spawnTarget(player, 100.0F, 10.0F);
		protectedTarget.setInvulnerable(true);
		protectedTarget.invulnerableTime = 7;
		boolean blocked = EnchantmentEffects.tryExecuteReport(player, protectedTarget, execution);
		check("斩杀被保护拒绝时返回 false 且恢复无敌帧",
				!blocked && protectedTarget.invulnerableTime == 7,
				"executed=" + blocked + " invulnerableTime=" + protectedTarget.invulnerableTime);
		protectedTarget.discard();

		startElectricBlade(player);
		player.setHealth(player.getMaxHealth());
		player.setAbsorptionAmount(0.0F);
	}

	/**
	 * 验证 SR 的三个真实伤害入口都能被 SE 的可选 Mixin 接住。
	 *
	 * <p>测试类不直接引用 SR 类型，避免把 SR 变成 SE 的编译依赖；SR 不存在时整组测试跳过。
	 */
	private static void checkSummyReliquaryIntegration(ServerPlayer player) {
		if (!isLoaded("summy_reliquary")) {
			log("SR 未安装，跳过 SR 真实入口测试");
			return;
		}
		boolean debugBefore = com.summy.enchantment.config.SummyEnchantmentConfig.get().debugLogs;
		com.summy.enchantment.config.SummyEnchantmentConfig.get().debugLogs = true;
		try {
			player.getInventory().clearContent();
			player.removeAllEffects();
			player.setHealth(10.0F);
			player.setAbsorptionAmount(0.0F);
			ItemStack weapon = enchanted(Items.IRON_SWORD, ModEnchantments.SPELLBLADE, 5);
			weapon.enchant(ModEnchantments.LIFESTEAL.entry(), 3);
			player.setItemSlot(EquipmentSlot.MAINHAND, weapon);

			checkSrShadowDashStrike(player, weapon);
			checkSrShadowDashHeavySlash(player, weapon);
			checkSrThrownSpear(player, weapon);
		} catch (ReflectiveOperationException exception) {
			check("SR 真实入口测试夹具", false, exception.toString());
		} finally {
			com.summy.enchantment.config.SummyEnchantmentConfig.get().debugLogs = debugBefore;
			player.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
			player.setHealth(player.getMaxHealth());
			player.setAbsorptionAmount(0.0F);
		}
	}

	private static void checkSrShadowDashStrike(ServerPlayer player, ItemStack weapon)
			throws ReflectiveOperationException {
		Class<?> shadowDash = Class.forName("com.summy.reliquary.effect.ShadowDash");
		Method strike = shadowDash.getDeclaredMethod("strike", ServerPlayer.class, LivingEntity.class, float.class);
		strike.setAccessible(true);
		player.setHealth(10.0F);
		player.setAbsorptionAmount(0.0F);
		clearSrTestTargets(player);
		Zombie target = spawnTarget(player, 100.0F, 100.0F);
		target.invulnerableTime = 0;
		float healthBefore = player.getHealth();
		strike.invoke(null, player, target, 10.0F);
		float lost = 100.0F - target.getHealth();
		float healed = player.getHealth() - healthBefore;
		check("SR ShadowDash#strike 经 SE Mixin 结算",
				Math.abs(lost - 14.0F) < 0.05F && Math.abs(healed - 2.4F) < 0.05F,
				"lost=" + lost + " healed=" + healed);
		target.discard();
	}

	private static void checkSrShadowDashHeavySlash(ServerPlayer player, ItemStack weapon)
			throws ReflectiveOperationException {
		Class<?> shadowDash = Class.forName("com.summy.reliquary.effect.ShadowDash");
		Class<?> stateClass = Class.forName("com.summy.reliquary.effect.ShadowDash$State");
		Constructor<?> stateConstructor = stateClass.getDeclaredConstructor(
				boolean.class, ItemStack.class, int.class, Vec3.class,
				ResourceKey.class);
		stateConstructor.setAccessible(true);
		Object state = stateConstructor.newInstance(
				false, weapon, 0, player.position(), player.serverLevel().dimension());
		Field heavyDamage = stateClass.getDeclaredField("heavyDamage");
		heavyDamage.setAccessible(true);
		heavyDamage.setFloat(state, 10.0F);
		Method heavySlash = shadowDash.getDeclaredMethod("heavySlash", ServerPlayer.class, stateClass);
		heavySlash.setAccessible(true);
		player.setHealth(10.0F);
		player.setAbsorptionAmount(0.0F);
		clearSrTestTargets(player);
		Zombie target = spawnTarget(player, 100.0F, 100.0F);
		target.invulnerableTime = 0;
		float healthBefore = player.getHealth();
		heavySlash.invoke(null, player, state);
		float lost = 100.0F - target.getHealth();
		float healed = player.getHealth() - healthBefore;
		check("SR ShadowDash#heavySlash 经 SE Mixin 结算",
				Math.abs(lost - 14.0F) < 0.05F && Math.abs(healed - 2.4F) < 0.05F,
				"lost=" + lost + " healed=" + healed);
		target.discard();
	}

	private static void checkSrThrownSpear(ServerPlayer player, ItemStack weapon)
			throws ReflectiveOperationException {
		Class<?> spearClass = Class.forName("com.summy.reliquary.entity.ThrownSpear");
		Constructor<?> constructor = spearClass.getConstructor(
				net.minecraft.world.level.Level.class, LivingEntity.class, ItemStack.class, float.class);
		Method onHitEntity = spearClass.getDeclaredMethod(
				"onHitEntity", net.minecraft.world.phys.EntityHitResult.class);
		onHitEntity.setAccessible(true);
		double burstDamage = ((Number) Class.forName("com.summy.reliquary.effect.Synergies")
				.getMethod("holyBurstDamage", LivingEntity.class)
				.invoke(null, player)).doubleValue();
		ItemStack plain = new ItemStack(weapon.getItem());
		checkSrSpearSnapshot(player, constructor, onHitEntity, weapon, ItemStack.EMPTY, burstDamage, true);
		checkSrSpearSnapshot(player, constructor, onHitEntity, weapon, plain, burstDamage, true);
		checkSrSpearSnapshot(player, constructor, onHitEntity, plain, weapon, burstDamage, false);
	}

	private static void checkSrSpearSnapshot(ServerPlayer player, Constructor<?> constructor, Method onHitEntity,
			ItemStack thrown, ItemStack replacement, double burstDamage, boolean enchanted)
			throws ReflectiveOperationException {
		player.setHealth(10.0F);
		player.setAbsorptionAmount(0.0F);
		clearSrTestTargets(player);
		Zombie target = spawnTarget(player, 100.0F, 100.0F);
		target.invulnerableTime = 0;
		player.setItemSlot(EquipmentSlot.MAINHAND, thrown);
		Entity spear = (Entity) constructor.newInstance(player.serverLevel(), player, thrown, 10.0F);
		try {
			player.setItemSlot(EquipmentSlot.MAINHAND, replacement);
			float healthBefore = player.getHealth();
			onHitEntity.invoke(spear, new net.minecraft.world.phys.EntityHitResult(target));
			float lost = 100.0F - target.getHealth();
			float healed = player.getHealth() - healthBefore;
			double expectedLoss = (enchanted ? 14.0F : 10.0F) + burstDamage;
			float expectedHeal = enchanted ? 2.4F : 0.0F;
			check("SR 投矛命中以投出时的附魔结算",
					Math.abs(lost - expectedLoss) < 0.05F && Math.abs(healed - expectedHeal) < 0.05F,
					"enchanted=" + enchanted + " replacement=" + replacement + " lost=" + lost + " healed=" + healed);
		} finally {
			target.discard();
			spear.discard();
		}
	}

	private static void clearSrTestTargets(ServerPlayer player) {
		player.serverLevel().getEntitiesOfClass(
				LivingEntity.class,
				player.getBoundingBox().inflate(32.0D),
				entity -> entity != player && entity != soulGraceVictim && !(entity instanceof ServerPlayer))
				.forEach(LivingEntity::discard);
	}

	private static void startElectricBlade(ServerPlayer player) {
		electricWorld = player.serverLevel();
		electricPrimary = spawnTarget(player, 100.0F, 100.0F);
		electricFriend = spawnTarget(player, 100.0F, 100.0F);
		electricSecondary = spawnTarget(player, 100.0F, 100.0F);
		electricTertiary = spawnTarget(player, 100.0F, 100.0F);
		for (Zombie target : List.of(
				electricPrimary, electricFriend, electricSecondary, electricTertiary)) {
			target.setNoGravity(true);
			target.addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE, 1200, 0));
		}
		electricPet = EntityType.WOLF.create(player.serverLevel());
		if (electricPet == null) {
			throw new IllegalStateException("无法创建测试狼");
		}
		electricPet.setTame(true, true);
		electricPet.setOwnerUUID(player.getUUID());
		electricPet.setNoAi(true);
		electricPet.setNoGravity(true);
		electricPet.setPersistenceRequired();
		electricPet.addTag(TEST_TAG);
		electricPet.setHealth(electricPet.getMaxHealth());
		electricPrimary.moveTo(player.getX() + 3.0D, player.getY() + 10.0D, player.getZ(), 0.0F, 0.0F);
		electricFriend.moveTo(player.getX() + 3.4D, player.getY() + 10.0D, player.getZ(), 0.0F, 0.0F);
		electricPet.moveTo(player.getX() + 3.6D, player.getY() + 10.0D, player.getZ(), 0.0F, 0.0F);
		electricSecondary.moveTo(player.getX() + 4.7D, player.getY() + 10.0D, player.getZ(), 0.0F, 0.0F);
		electricTertiary.moveTo(player.getX() + 5.7D, player.getY() + 10.0D, player.getZ(), 0.0F, 0.0F);
		player.serverLevel().addFreshEntity(electricPet);

		Scoreboard scoreboard = player.serverLevel().getScoreboard();
		PlayerTeam team = scoreboard.getPlayerTeam("se_devcheck_friends");
		if (team == null) {
			team = scoreboard.addPlayerTeam("se_devcheck_friends");
		}
		scoreboard.addPlayerToTeam(player.getScoreboardName(), team);
		scoreboard.addPlayerToTeam(electricFriend.getScoreboardName(), team);

		ItemStack weapon = enchanted(Items.IRON_SWORD, ModEnchantments.ELECTRIC_BLADE, 4);
		ElectricArc.start(player, electricPrimary, weapon, 10.0F, Set.of(electricPrimary.getId()));
	}

	private static void checkElectricBladeResult(ServerPlayer player) {
		float secondLost = electricSecondary == null ? 0.0F : 100.0F - electricSecondary.getHealth();
		float thirdLost = electricTertiary == null ? 0.0F : 100.0F - electricTertiary.getHealth();
		check("电刀跨 tick 链式衰减",
				Math.abs(secondLost - 8.0F) < 0.05F && Math.abs(thirdLost - 6.4F) < 0.05F,
				"second=" + secondLost + " third=" + thirdLost + " primaryHealth="
						+ (electricPrimary == null ? "null" : electricPrimary.getHealth()));
		check("电刀跳过队友与攻击者宠物",
				electricFriend != null && electricPet != null
						&& Math.abs(electricFriend.getHealth() - 100.0F) < 0.01F
						&& Math.abs(electricPet.getHealth() - electricPet.getMaxHealth()) < 0.01F,
				"friend=" + (electricFriend == null ? "null" : electricFriend.getHealth())
						+ " pet=" + (electricPet == null ? "null" : electricPet.getHealth()));
		discardElectricTargets();
		player.setHealth(player.getMaxHealth());
		player.setAbsorptionAmount(0.0F);
	}

	private static void discardElectricTargets() {
		if (electricPrimary != null) {
			electricPrimary.discard();
		}
		if (electricSecondary != null) {
			electricSecondary.discard();
		}
		if (electricTertiary != null) {
			electricTertiary.discard();
		}
		if (electricFriend != null) {
			electricFriend.discard();
		}
		if (electricPet != null) {
			electricPet.discard();
		}
		if (electricWorld != null) {
			Scoreboard scoreboard = electricWorld.getScoreboard();
			PlayerTeam team = scoreboard.getPlayerTeam("se_devcheck_friends");
			if (team != null) {
				scoreboard.removePlayerTeam(team);
			}
		}
		electricPrimary = null;
		electricSecondary = null;
		electricTertiary = null;
		electricFriend = null;
		electricPet = null;
		electricWorld = null;
	}

	/** 只触发全部 KubeJS 只读事件；无 KubeJS 时核心桥自动短路。 */
	private static void checkKubeJSEvents(ServerPlayer player) {
		Zombie target = spawnTarget(player, 100.0F, 100.0F);
		ItemStack weapon = enchanted(Items.IRON_SWORD, ModEnchantments.SPELLBLADE, 1);
		SummyEnchantmentScriptHooks.fireLifeShieldChanged(player, "selftest", 2.0F, 3.0F, 20.0F);
		SummyEnchantmentScriptHooks.fireDeathEyeChanged(player, null, target, "reset", 2, 0);
		SummyEnchantmentScriptHooks.fireHiddenBladeConsumed(player, target, true, 20, 0.4F, 0.1F);
		SummyEnchantmentScriptHooks.fireMeleeSettled(
				"selftest", player, target, weapon, player.damageSources().playerAttack(player),
				10.0F, 12.0F, true, true, 1.0F, 2.0F, 0.5F, 0.25F, false, false, false);
		SummyEnchantmentScriptHooks.fireProjectileSettled(
				"selftest", player, target, target, weapon, player.damageSources().playerAttack(player),
				8.0F, 10.0F, true, false, 1.25F, 0.5F, 1.0F, false);
		SummyEnchantmentScriptHooks.fireElectricArcSettled(
				1L, 1, 2, 1, player, target, weapon, player.damageSources().playerAttack(player),
				12.0F, 9.6F, true, 0.5F, 1.0F);
		SummyEnchantmentScriptHooks.fireElectricArcFinished(1L, player, weapon, 1, 2, "no_target");
		log("KubeJS 事件桥已触发");
		target.discard();
	}

	private static Zombie spawnTarget(ServerPlayer player, float maxHealth, float health) {
		ServerLevel level = player.serverLevel();
		Zombie zombie = EntityType.ZOMBIE.create(level);
		if (zombie == null) {
			throw new IllegalStateException("无法创建测试僵尸");
		}
		zombie.moveTo(player.getX() + 3.0D, player.getY(), player.getZ(), 0.0F, 0.0F);
		zombie.setNoAi(true);
		zombie.setPersistenceRequired();
		zombie.setInvulnerable(false);
		zombie.addTag(TEST_TAG);
		zombie.getAttribute(Attributes.MAX_HEALTH).setBaseValue(maxHealth);
		zombie.getAttribute(Attributes.ARMOR).setBaseValue(0.0D);
		zombie.getAttribute(Attributes.ARMOR_TOUGHNESS).setBaseValue(0.0D);
		zombie.setHealth(health);
		zombie.setDeltaMovement(Vec3.ZERO);
		zombie.invulnerableTime = 0;
		zombie.addEffect(new MobEffectInstance(
				MobEffects.FIRE_RESISTANCE, 1200, 0, false, false, false));
		// 让测试僵尸具备正常战斗实体应有的“已完成首次 tick”状态；
		// SE 在 tickCount=0 时会跳过装备附魔读取，避免构造阶段装备栏尚未建立导致空指针。
		zombie.tickCount = 1;
		level.addFreshEntity(zombie);
		return zombie;
	}

	private static boolean areMutuallyIncompatible(EnchantmentRef first, EnchantmentRef second) {
		return first.entry() != null && second.entry() != null
				&& !compatible(first, second) && !compatible(second, first);
	}

	private static boolean compatible(EnchantmentRef first, EnchantmentRef second) {
		Holder<Enchantment> firstEntry = first.entry();
		Holder<Enchantment> secondEntry = second.entry();
		return firstEntry == null || secondEntry == null
				|| Enchantment.areCompatible(firstEntry, secondEntry);
	}

	private static ItemStack enchanted(Item item, EnchantmentRef enchantment, int level) {
		return enchanted(item, enchantment.entry(), level);
	}

	private static ItemStack enchanted(Item item, Holder<Enchantment> enchantment, int level) {
		ItemStack stack = new ItemStack(item);
		if (enchantment != null) {
			stack.enchant(enchantment, level);
		}
		return stack;
	}

	private static ItemStack damaged(Item item, EnchantmentRef enchantment, int level, int damage) {
		return damaged(item, enchantment.entry(), level, damage);
	}

	private static ItemStack damaged(Item item, Holder<Enchantment> enchantment, int level, int damage) {
		ItemStack stack = enchanted(item, enchantment, level);
		stack.setDamageValue(Math.min(damage, stack.getMaxDamage() - 1));
		return stack;
	}

	private static Holder<Enchantment> external(ServerPlayer player, String namespace, String path) {
		return player.serverLevel().registryAccess()
				.registryOrThrow(Registries.ENCHANTMENT)
				.getHolder(ResourceKey.create(Registries.ENCHANTMENT,
						ResourceLocation.fromNamespaceAndPath(namespace, path)))
				.orElse(null);
	}

	private static boolean isLoaded(String modId) {
		return ModList.get().isLoaded(modId);
	}

	private static String modVersion(String modId) {
		return ModList.get().getModContainerById(modId)
				.map(container -> container.getModInfo().getVersion().toString())
				.orElse("missing");
	}

	private static void check(String label, boolean ok, String detail) {
		checks++;
		if (!ok) {
			FAILURES.add(label + "｜" + detail);
		}
		log((ok ? "OK  " : "FAIL") + " " + label + "｜" + detail);
	}

	private static void finish(String reason) {
		if (finished) {
			return;
		}
		finished = true;
		log("===== " + reason + "：检查 " + checks + " 项，失败 " + FAILURES.size() + " 项 =====");
		for (String failure : FAILURES) {
			log("FAILED｜" + failure);
		}
		Minecraft.getInstance().execute(() -> Minecraft.getInstance().stop());
	}

	private static void log(String message) {
		SummyEnchantment.LOGGER.info("[SE-DEVCHECK] {}", message);
	}
}
