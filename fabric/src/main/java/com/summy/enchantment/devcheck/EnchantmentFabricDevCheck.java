package com.summy.enchantment.devcheck;

import com.summy.enchantment.SummyEnchantment;
import com.summy.enchantment.api.SummyEnchantmentApi;
import com.summy.enchantment.combat.ArrowTraits;
import com.summy.enchantment.combat.CombatFormulas;
import com.summy.enchantment.combat.ElectricArc;
import com.summy.enchantment.combat.EnchantmentEffects;
import com.summy.enchantment.combat.MeleeSettlement;
import com.summy.enchantment.compat.SummyEnchantmentScriptHooks;
import com.summy.enchantment.config.SummyEnchantmentConfig;
import com.summy.enchantment.registry.EnchantmentRef;
import com.summy.enchantment.registry.ModAttributes;
import com.summy.enchantment.registry.ModEnchantments;
import com.summy.enchantment.registry.ModStatusEffects;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.block.Block;
import net.minecraft.block.Blocks;
import net.minecraft.client.MinecraftClient;
import net.minecraft.enchantment.Enchantment;
import net.minecraft.enchantment.EnchantmentHelper;
import net.minecraft.enchantment.EnchantmentLevelEntry;
import net.minecraft.enchantment.Enchantments;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.ExperienceOrbEntity;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.attribute.AttributeContainer;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.attribute.EntityAttributeInstance;
import net.minecraft.entity.attribute.EntityAttributeModifier;
import net.minecraft.entity.boss.dragon.EnderDragonEntity;
import net.minecraft.entity.boss.dragon.EnderDragonPart;
import net.minecraft.entity.boss.dragon.phase.PhaseType;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.mob.ZombieEntity;
import net.minecraft.entity.passive.WolfEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.projectile.ArrowEntity;
import net.minecraft.entity.projectile.PersistentProjectileEntity;
import net.minecraft.entity.projectile.TridentEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.registry.Registry;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.screen.AnvilScreenHandler;
import net.minecraft.scoreboard.Scoreboard;
import net.minecraft.scoreboard.Team;
import net.minecraft.util.Identifier;
import net.minecraft.util.hit.EntityHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.math.random.Random;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * SE 的 Fabric 原生真实客户端自检。
 *
 * <p>只通过 {@code gradlew runClient -Pdevcheck -PexternalModsDir=...} 启用。
 * 自检会在专用世界中准备物品与僵尸目标，结束后自动退出客户端；
 * 正式 jar 排除本包，不影响发布行为。
 */
public final class EnchantmentFabricDevCheck {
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
	private static boolean registered;
	private static ZombieEntity electricPrimary;
	private static ZombieEntity electricSecondary;
	private static ZombieEntity electricTertiary;
	private static ZombieEntity electricFriend;
	private static WolfEntity electricPet;
	private static ServerWorld electricWorld;
	private static ZombieEntity soulGraceVictim;
	private static ZombieEntity mobStrengthVictim;
	private static boolean mobStrengthOldRework;
	private static boolean mobStrengthOldApply;
	private static double mobStrengthBaseAttack;

	private EnchantmentFabricDevCheck() {
	}

	/** 由客户端入口在 devcheck 开关打开时注册；重复调用不会重复挂事件。 */
	public static void register() {
		if (!ENABLED || registered) {
			return;
		}
		registered = true;
		ServerTickEvents.END_SERVER_TICK.register(server -> onServerTick(server));
		ClientTickEvents.END_CLIENT_TICK.register(EnchantmentFabricDevCheck::onClientTick);
	}

	private static void onServerTick(net.minecraft.server.MinecraftServer server) {
		if (!ENABLED) {
			return;
		}
		List<ServerPlayerEntity> players = server.getPlayerManager().getPlayerList();
		if (players.isEmpty()) {
			serverTick = 0;
			return;
		}
		ServerPlayerEntity player = players.get(0);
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
					finish("Fabric 矛兼容自检结束");
				}
				return;
			}
			if ("kubejs".equals(MODE)) {
				if (serverTick == 40) {
					checkKubeJSEvents(player);
				} else if (serverTick == 60) {
					finish("Fabric KubeJS-only 自检结束");
				}
				return;
			}
			if ("core".equals(MODE)) {
				switch (serverTick) {
					case 20 -> prepareCoreWorld(player);
					case 21 -> checkFabricPlayerAttributeMerge(player);
					case 22 -> checkAutoSmeltPipeline(player);
					case 24 -> checkExtraArrowFailureIsNotRetried(player);
					case 25 -> checkDragonParts(player);
					case 26 -> checkRevengeWindowCleanup(player);
					case 27 -> checkScholarPickup(player);
					case 61 -> checkMixedAbsorptionPool(player);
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
					case 180 -> finish("Fabric 核心自检结束");
					default -> {
					}
				}
				return;
			}
			switch (serverTick) {
				case 20 -> prepareWorld(player);
				case 21 -> checkFabricPlayerAttributeMerge(player);
				case 22 -> checkAutoSmeltPipeline(player);
				case 24 -> checkExtraArrowFailureIsNotRetried(player);
				case 25 -> checkDragonParts(player);
				case 26 -> checkRevengeWindowCleanup(player);
				case 27 -> checkScholarPickup(player);
				case 61 -> checkMixedAbsorptionPool(player);
				case 40 -> checkMajruszOutgoing(player);
				case 60 -> checkMajruszIncoming(player);
				case 62 -> {
					checkEnchantmentCompatibilityMatrix(player);
					checkEnchantmentEntryPoints(player);
				}
				case 70 -> checkKubeJSEvents(player);
				case 100 -> finish("Fabric 客户端自检结束");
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

	private static void onClientTick(MinecraftClient client) {
		if (!ENABLED) {
			return;
		}
		// 测试机窗口失焦时单人游戏会暂停；自检期间关闭该暂停，确保集成服务端继续推进。
		client.options.pauseOnLostFocus = false;
		totalClientTicks++;
		if (totalClientTicks > CLIENT_TOTAL_STOP_TICKS) {
			finish("硬停止：客户端总 tick 超限");
			return;
		}
		if (client.player == null || client.world == null) {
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
				var sprites = MinecraftClient.getInstance().getStatusEffectSpriteManager();
				config.enableStrengthRework = true;
				var plus = sprites.getSprite(StatusEffects.STRENGTH).getContents().getId();
				config.enableStrengthRework = false;
				var vanilla = sprites.getSprite(StatusEffects.STRENGTH).getContents().getId();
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

	private static void prepareWorld(ServerPlayerEntity player) {
		ServerWorld world = player.getServerWorld();
		player.getInventory().clear();
		player.setHealth(player.getMaxHealth());
		player.setAbsorptionAmount(0.0F);
		EnchantmentEffects.clearLifeShield(player);
		List<ZombieEntity> stale = world.getEntitiesByClass(
				ZombieEntity.class, player.getBoundingBox().expand(32.0D),
				zombie -> zombie.getCommandTags().contains(TEST_TAG));
		stale.forEach(ZombieEntity::discard);
		log("测试准备：维度=" + world.getRegistryKey().getValue()
				+ "，Majrusz=" + isLoaded("majruszsenchantments")
				+ "，MajruszLibrary=" + isLoaded("majruszlibrary"));
		check("Fabric 原生 Majrusz 前置已加载", isLoaded("majruszsenchantments")
				&& isLoaded("majruszlibrary"), "world=" + world.getRegistryKey().getValue());
		check("测试世界可写", player.isAlive(), "player=" + player.getName().getString());
		check("破空之愿/本能释放双向互斥",
				areMutuallyIncompatible(ModEnchantments.SKY_WISH, ModEnchantments.INSTINCTIVE_RELEASE),
				"sky_to_inst=" + !compatible(ModEnchantments.SKY_WISH, ModEnchantments.INSTINCTIVE_RELEASE)
						+ " inst_to_sky=" + !compatible(
								ModEnchantments.INSTINCTIVE_RELEASE, ModEnchantments.SKY_WISH));
	}

	private static void checkFabricPlayerAttributeMerge(ServerPlayerEntity player) {
		check("Fabric 玩家实例已挂载生命护盾属性",
				player.getAttributes().hasAttribute(ModAttributes.LIFE_SHIELD),
				"attribute=" + ModAttributes.LIFE_SHIELD);

		AttributeContainer competing = new AttributeContainer(
				PlayerEntity.createPlayerAttributes()
						.add(EntityAttributes.GENERIC_FLYING_SPEED, 2.0D)
						.build()
		);
		boolean merged = invokeEnsureLifeShieldAttribute(competing);
		check("Fabric 属性追加保留第三方默认属性",
				merged
						&& competing.hasAttribute(ModAttributes.LIFE_SHIELD)
						&& Math.abs(competing.getBaseValue(EntityAttributes.GENERIC_FLYING_SPEED) - 2.0D) < 1.0E-6D,
				"merged=" + merged
						+ " shield=" + competing.hasAttribute(ModAttributes.LIFE_SHIELD)
						+ " flying=" + competing.getBaseValue(EntityAttributes.GENERIC_FLYING_SPEED));

		AttributeContainer existing = new AttributeContainer(
				PlayerEntity.createPlayerAttributes()
						.add(ModAttributes.LIFE_SHIELD, 3.0D)
						.build()
		);
		boolean touchedExisting = invokeEnsureLifeShieldAttribute(existing);
		check("Fabric 属性追加不覆盖已有生命护盾",
				!touchedExisting
						&& Math.abs(existing.getBaseValue(ModAttributes.LIFE_SHIELD) - 3.0D) < 1.0E-6D,
				"touched=" + touchedExisting
						+ " base=" + existing.getBaseValue(ModAttributes.LIFE_SHIELD));

		AttributeContainer source = new AttributeContainer(PlayerEntity.createPlayerAttributes().build());
		boolean sourceEntry = invokeEnsureLifeShieldAttribute(source);
		AttributeContainer restored = new AttributeContainer(PlayerEntity.createPlayerAttributes().build());
		boolean restoredEntry = invokeEnsureLifeShieldAttribute(restored);
		if (sourceEntry) {
			source.getCustomInstance(ModAttributes.LIFE_SHIELD).setBaseValue(3.5D);
			restored.readNbt(source.toNbt());
		}
		check("Fabric 属性追加支持 NBT 恢复",
				sourceEntry
						&& restoredEntry
						&& Math.abs(restored.getBaseValue(ModAttributes.LIFE_SHIELD) - 3.5D) < 1.0E-6D,
				"source=" + sourceEntry
						+ " restored=" + restoredEntry
						+ " base=" + (restoredEntry ? restored.getBaseValue(ModAttributes.LIFE_SHIELD) : "missing"));
	}

	private static boolean invokeEnsureLifeShieldAttribute(AttributeContainer container) {
		try {
			Method method = ModAttributes.class.getDeclaredMethod(
					"ensureLifeShieldAttribute", AttributeContainer.class);
			method.setAccessible(true);
			Object changed = method.invoke(null, container);
			return changed instanceof Boolean value && value;
		} catch (ReflectiveOperationException exception) {
			log("调用 Fabric 属性追加入口失败：" + exception);
			return false;
		}
	}

	private static void checkAutoSmeltPipeline(ServerPlayerEntity player) {
		ServerWorld world = player.getServerWorld();
		BlockPos pos = player.getBlockPos().add(0, 12, 0);
		Box probe = new Box(
				pos.getX() - 2.0D, pos.getY() - 2.0D, pos.getZ() - 2.0D,
				pos.getX() + 3.0D, pos.getY() + 3.0D, pos.getZ() + 3.0D
		);
		SummyEnchantmentConfig config = SummyEnchantmentConfig.get();
		boolean oldAutoSmelt = config.enableAutoSmelt;
		boolean oldSneaking = player.isSneaking();
		try {
			config.enableAutoSmelt = true;
			player.setSneaking(false);
			clearDropProbe(world, probe);
			ItemStack tool = enchanted(Items.DIAMOND_PICKAXE, ModEnchantments.AUTO_SMELT, 1);
			Block.dropStacks(Blocks.IRON_ORE.getDefaultState(), world, pos, null, player, tool);
			List<ItemEntity> smeltedDrops = world.getEntitiesByClass(ItemEntity.class, probe, entity -> true);
			long ingots = smeltedDrops.stream()
					.filter(entity -> entity.getStack().isOf(Items.IRON_INGOT))
					.count();
			long rawOre = smeltedDrops.stream()
					.filter(entity -> entity.getStack().isOf(Items.RAW_IRON))
					.count();
			check("自动熔炼保留原掉落入口并替换产物", ingots == 1 && rawOre == 0,
					"ingots=" + ingots + " raw_iron=" + rawOre);

			clearDropProbe(world, probe);
			player.setSneaking(true);
			Block.dropStacks(Blocks.IRON_ORE.getDefaultState(), world, pos, null, player, tool);
			List<ItemEntity> sneakingDrops = world.getEntitiesByClass(ItemEntity.class, probe, entity -> true);
			long sneakingRaw = sneakingDrops.stream()
					.filter(entity -> entity.getStack().isOf(Items.RAW_IRON))
					.count();
			check("自动熔炼潜行时绕开", sneakingRaw == 1,
					"raw_iron=" + sneakingRaw);

			clearDropProbe(world, probe);
			player.setSneaking(false);
			Block.dropStacks(Blocks.DIAMOND_ORE.getDefaultState(), world, pos, null, player, tool);
			long experienceOrbs = world.getEntitiesByClass(ExperienceOrbEntity.class, probe, entity -> true).size();
			check("自动熔炼保留方块经验结算", experienceOrbs > 0,
					"experience_orbs=" + experienceOrbs);
		} finally {
			config.enableAutoSmelt = oldAutoSmelt;
			player.setSneaking(oldSneaking);
			clearDropProbe(world, probe);
		}
	}

	private static void clearDropProbe(ServerWorld world, Box probe) {
		world.getEntitiesByClass(ItemEntity.class, probe, entity -> true).forEach(ItemEntity::discard);
		world.getEntitiesByClass(ExperienceOrbEntity.class, probe, entity -> true)
				.forEach(ExperienceOrbEntity::discard);
	}


	private static void checkScholarPickup(ServerPlayerEntity player) {
		var config = com.summy.enchantment.config.SummyEnchantmentConfig.get();
		boolean wasEnabled = config.enableScholar;
		var oldBonus = config.scholarBonusPerLevel;
		int oldLevel = player.experienceLevel;
		int oldTotal = player.totalExperience;
		float oldProgress = player.experienceProgress;
		int oldDelay = player.experiencePickUpDelay;
		ItemStack oldHelmet = player.getEquippedStack(EquipmentSlot.HEAD);
		ItemStack oldWeapon = player.getEquippedStack(EquipmentSlot.MAINHAND);
		try {
			config.enableScholar = true;
			config.scholarBonusPerLevel = 0.5F;
			player.equipStack(EquipmentSlot.HEAD, ItemStack.EMPTY);
			player.equipStack(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
			int plain = collectScholarOrb(player, 16);
			check("经验球未佩戴经验学者时原额发放", plain == 16, "xp=" + plain);

			player.equipStack(EquipmentSlot.HEAD, enchanted(Items.IRON_HELMET, ModEnchantments.SCHOLAR, 1));
			int boosted = collectScholarOrb(player, 16);
			check("经验学者只加成一次", boosted == 24, "xp=" + boosted);

			ItemStack mending = enchanted(Items.IRON_SWORD, player.getServerWorld().getRegistryManager().get(RegistryKeys.ENCHANTMENT)
					.getEntry(Enchantments.MENDING).orElseThrow(), 1);
			mending.setDamage(12);
			player.equipStack(EquipmentSlot.MAINHAND, mending);
			int repaired = collectScholarOrb(player, 16);
			check("经验学者只加成修补后的经验余额",
					mending.getDamage() == 0 && repaired == 15, "damage=" + mending.getDamage() + " xp=" + repaired);

			if (isLoaded("clumps")) {
				// 走原版发放入口，让 Clumps 合并两个不同面额的经验球。
				mending.setDamage(8);
				int beforeMerged = player.totalExperience;
				var world = player.getServerWorld();
				var position = player.getPos().add(0.0D, 12.0D, 0.0D);
				var area = new Box(position, position).expand(0.5D);
				ExperienceOrbEntity.spawn(world, position, 7);
				ExperienceOrbEntity.spawn(world, position, 3);
				var orbs = world.getEntitiesByClass(ExperienceOrbEntity.class, area, orb -> true);
				player.experiencePickUpDelay = 0;
				orbs.forEach(orb -> orb.onPlayerCollision(player));
				orbs.forEach(ExperienceOrbEntity::discard);
				int granted = player.totalExperience - beforeMerged;
				check("Clumps 合并经验球只加成修补后的余额",
				        orbs.size() == 1 && mending.getDamage() == 0 && granted == 9,
				        "orbs=" + orbs.size() + " damage=" + mending.getDamage() + " xp=" + granted);
			}

			int before = player.totalExperience;
			player.addExperience(16);
			int direct = player.totalExperience - before;
			check("直接发放经验不受经验学者影响", direct == 16, "xp=" + direct);
		} finally {
			player.equipStack(EquipmentSlot.HEAD, oldHelmet);
			player.equipStack(EquipmentSlot.MAINHAND, oldWeapon);
			player.experienceLevel = oldLevel;
			player.totalExperience = oldTotal;
			player.experienceProgress = oldProgress;
			player.experiencePickUpDelay = oldDelay;
			config.enableScholar = wasEnabled;
			config.scholarBonusPerLevel = oldBonus;
		}
	}

	private static int collectScholarOrb(ServerPlayerEntity player, int amount) {
		player.experiencePickUpDelay = 0;
		int before = player.totalExperience;
		var orb = new ExperienceOrbEntity(player.getServerWorld(), player.getX(), player.getY(), player.getZ(), amount);
		orb.onPlayerCollision(player);
		return player.totalExperience - before;
	}

	private static void checkDragonParts(ServerPlayerEntity player) {
		ServerWorld world = player.getServerWorld();
		EnderDragonEntity dragon = EntityType.ENDER_DRAGON.create(world);
		if (dragon == null) {
			throw new IllegalStateException("无法创建末影龙回归测试实体");
		}
		var config = SummyEnchantmentConfig.get();
		float oldChance = config.surpriseChancePerLevel;
		try {
			dragon.getPhaseManager().setPhase(PhaseType.SITTING_SCANNING);
			var source = world.getDamageSources().playerAttack(player);
			dragon.head.damage(source, 12.0F);
			int cooldown = dragon.timeUntilRegen;
			float before = dragon.getHealth();
			ItemStack spellblade = enchanted(Items.IRON_SWORD, ModEnchantments.SPELLBLADE, 1);
			float magic = EnchantmentEffects.applySpellbladeReport(player, spellblade, dragon.head, 12.0F);
			check("末影龙头部魔剑在受伤冷却内实扣",
					cooldown > 10 && magic > 0.0F && Math.abs(before - dragon.getHealth() - magic) < 0.001F,
					"damage=" + (before - dragon.getHealth()) + " report=" + magic + " cooldown=" + cooldown);

			before = dragon.getHealth();
			dragon.head.damage(source, 6.0F);
			check("末影龙普通后续伤害保留冷却及上一击门槛",
					dragon.getHealth() == before && dragon.timeUntilRegen == cooldown,
					"damage=" + (before - dragon.getHealth()) + " cooldown=" + dragon.timeUntilRegen);

			config.surpriseChancePerLevel = 1.0F;
			ItemStack surprise = enchanted(Items.IRON_SWORD, ModEnchantments.SURPRISE, 1);
			EnderDragonPart neck = java.util.Arrays.stream(dragon.getBodyParts())
					.filter(part -> part.name.equals("neck")).findFirst().orElseThrow();
			MeleeSettlement.settleHit("melee", player, surprise, neck, source,
					8.0F, 8.0F, true, true, true, true);
			check("末影龙近战出其不意保留颈部倍率",
					Math.abs(before - dragon.getHealth() - 3.0F) < 0.001F,
					"damage=" + (before - dragon.getHealth()));

			dragon.getPhaseManager().setPhase(PhaseType.HOVER);
			dragon.timeUntilRegen = 0;
			ItemStack tridentItem = enchanted(Items.TRIDENT, ModEnchantments.SURPRISE, 1);
			TridentEntity trident = new TridentEntity(world, player, tridentItem) {
				{ onEntityHit(new EntityHitResult(dragon.head)); }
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
			dragon.timeUntilRegen = 0;
			before = dragon.getHealth();
			boolean headLanded = hitWithDeathEyeArrow(world, player, dragon.head);
			dragon.timeUntilRegen = 0;
			boolean neckLanded = hitWithDeathEyeArrow(world, player, neck);
			check("死亡之眼按龙头和颈部的实际扣血累计两层",
					headLanded && neckLanded && dragon.getHealth() < before
							&& ArrowTraits.stacks(player.getUuid()) == 2,
					"healthLost=" + (before - dragon.getHealth()) + " stacks=" + ArrowTraits.stacks(player.getUuid()));

			dragon.getPhaseManager().setPhase(PhaseType.SITTING_SCANNING);
			before = dragon.getHealth();
			hitDragonWithExtraArrow(world, player, dragon.head);
			check("末影龙停栖仍免疫额外箭", dragon.getHealth() == before,
					"damage=" + (before - dragon.getHealth()));

			boolean immuneLanded = hitWithDeathEyeArrow(world, player, dragon.head);
			check("死亡之眼未将停栖免疫判为命中",
					!immuneLanded && dragon.getHealth() == before && ArrowTraits.stacks(player.getUuid()) == 2,
					"landed=" + immuneLanded + " stacks=" + ArrowTraits.stacks(player.getUuid()));
			ArrowTraits.clearPlayer(player);

			dragon.getPhaseManager().setPhase(PhaseType.DYING);
			magic = EnchantmentEffects.applySpellbladeReport(player, spellblade, dragon.head, 12.0F);
			check("末影龙免疫阶段的魔剑报告为零", magic == 0.0F && dragon.getHealth() == before,
					"damage=" + (before - dragon.getHealth()) + " report=" + magic);
		} finally {
			config.surpriseChancePerLevel = oldChance;
			dragon.discard();
		}
	}

	private static void hitDragonWithExtraArrow(ServerWorld world, ServerPlayerEntity player, EnderDragonPart part) {
		ArrowEntity arrow = new ArrowEntity(EntityType.ARROW, world) {
			{
				setOwner(player);
				setVelocity(1.0D, 0.0D, 0.0D);
				EnchantmentEffects.markExtraHitArrow(this);
				onEntityHit(new EntityHitResult(part));
			}
		};
		arrow.discard();
	}

	private static boolean hitWithDeathEyeArrow(ServerWorld world, ServerPlayerEntity player, Entity target) {
		ArrowEntity arrow = new ArrowEntity(EntityType.ARROW, world) {
			{
				setOwner(player);
				setVelocity(1.0D, 0.0D, 0.0D);
				ArrowTraits.markDeathEye(this, player);
				onEntityHit(new EntityHitResult(target));
			}
		};
		boolean landed = ArrowTraits.hitLiving(arrow.getId());
		arrow.discard();
		ArrowTraits.forget(arrow.getId());
		return landed;
	}

	private static void checkExtraArrowFailureIsNotRetried(ServerPlayerEntity player) {
		ServerWorld world = player.getServerWorld();
		BlockPos pos = player.getBlockPos().add(0, 18, 0);
		RejectingZombieEntity target = new RejectingZombieEntity(world);
		target.refreshPositionAndAngles(
				pos.getX() + 2.5D, pos.getY(), pos.getZ() + 0.5D, 0.0F, 0.0F);
		target.setAiDisabled(true);
		target.setNoGravity(true);
		target.setPersistent();
		target.addCommandTag(TEST_TAG);
		world.spawnEntity(target);

		PersistentProjectileEntity arrow = EntityType.ARROW.create(world);
		if (arrow == null) {
			throw new IllegalStateException("无法创建额外箭测试实体");
		}
		arrow.setOwner(player);
		arrow.setPosition(pos.getX() + 0.5D, pos.getY() + 0.9D, pos.getZ() + 0.5D);
		arrow.setNoGravity(true);
		arrow.setVelocity(1.0D, 0.0D, 0.0D);
		EnchantmentEffects.markExtraHitArrow(arrow);
		world.spawnEntity(arrow);
		for (int i = 0; i < 8 && !arrow.isRemoved() && target.damageAttempts == 0; i++) {
			arrow.tick();
		}
		check("额外箭首次伤害失败后不重试", target.damageAttempts == 1,
				"damage_attempts=" + target.damageAttempts);
		arrow.discard();
		target.discard();
	}

	private static void checkRevengeWindowCleanup(ServerPlayerEntity player) {
		Map<Object, Object> windows = staticMap(EnchantmentEffects.class, "REVENGE_WINDOW");
		windows.clear();
		UUID playerId = player.getUuid();
		windows.put(playerId, player.getWorld().getTime() - 1L);
		EnchantmentEffects.revengeMultiplier(player);
		check("复仇过期窗口即时清理", !windows.containsKey(playerId),
				"remaining=" + windows.size());

		windows.put(playerId, player.getWorld().getTime() + 60L);
		EnchantmentEffects.clearRevengeWindow(playerId);
		check("复仇断线窗口清理", !windows.containsKey(playerId),
				"remaining=" + windows.size());

		windows.put(playerId, player.getWorld().getTime() + 60L);
		windows.put(UUID.randomUUID(), player.getWorld().getTime() + 60L);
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

	private static final class RejectingZombieEntity extends ZombieEntity {
		private int damageAttempts;

		private RejectingZombieEntity(ServerWorld world) {
			super(EntityType.ZOMBIE, world);
		}

		@Override
		public boolean damage(DamageSource source, float amount) {
			damageAttempts++;
			return false;
		}
	}

	private static void checkCoreRules(ServerPlayerEntity player) {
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

		player.clearStatusEffects();
		player.addStatusEffect(new StatusEffectInstance(
				StatusEffects.STRENGTH, 200, 0, false, false, false));
		check("力量 Plus 保留原版效果 ID",
				player.getStatusEffect(ModStatusEffects.STRENGTH) == null
						&& player.getStatusEffect(StatusEffects.STRENGTH) != null,
				"custom=" + (player.getStatusEffect(ModStatusEffects.STRENGTH) != null)
						+ " vanilla=" + (player.getStatusEffect(StatusEffects.STRENGTH) != null));
		check("力量Plus I 倍率", Math.abs(CombatFormulas.strengthMultiplier(player) - 1.5F) < 0.001F,
				"multiplier=" + CombatFormulas.strengthMultiplier(player));
		player.clearStatusEffects();

		Registry<Enchantment> enchantments = player.getServerWorld().getRegistryManager()
				.get(RegistryKeys.ENCHANTMENT);
		RegistryEntry<Enchantment> protection = enchantments.getEntry(Enchantments.PROTECTION)
				.orElse(null);
		check("保护最大等级为 V", protection != null && protection.value().getMaxLevel() == 5,
				"max=" + (protection == null ? "missing" : protection.value().getMaxLevel()));

		RegistryEntry<Enchantment> power = enchantments.getEntry(Enchantments.POWER).orElse(null);
		boolean originalCrossbowCompat = com.summy.enchantment.config.SummyEnchantmentConfig.get()
				.enableCrossbowCompat;
		try {
			com.summy.enchantment.config.SummyEnchantmentConfig.get().enableCrossbowCompat = true;
			check("弓附魔可用于弩",
					power != null && power.value().isAcceptableItem(new ItemStack(Items.CROSSBOW)),
					"power=" + (power != null));
			check("SE 弩专属附魔可用于弩",
					ModEnchantments.ARROW_VELOCITY.entry() != null
							&& ModEnchantments.ARROW_VELOCITY.entry().value()
									.isAcceptableItem(new ItemStack(Items.CROSSBOW)),
					"arrow_velocity=" + (ModEnchantments.ARROW_VELOCITY.entry() != null));
		} finally {
			com.summy.enchantment.config.SummyEnchantmentConfig.get()
					.enableCrossbowCompat = originalCrossbowCompat;
		}

		RegistryEntry<Enchantment> loyalty = enchantments.getEntry(Enchantments.LOYALTY).orElse(null);
		ItemStack trident = enchanted(Items.TRIDENT, loyalty, 1);
		check("忠诚改版识别", EnchantmentEffects.isLoyaltyReworkActive(trident),
				"loyalty=" + (loyalty != null));
		player.getInventory().clear();
		player.setStackInHand(net.minecraft.util.Hand.MAIN_HAND, trident);
		EnchantmentEffects.setLoyaltyThrowCooldown(player);
		check("忠诚假三叉戟冷却已登记",
				player.getItemCooldownManager().isCoolingDown(Items.TRIDENT),
				"cooling=" + player.getItemCooldownManager().isCoolingDown(Items.TRIDENT));
		EnchantmentEffects.tickLoyaltyCooldown(player);
		check("无在飞假三叉戟时冷却撤销",
				!player.getItemCooldownManager().isCoolingDown(Items.TRIDENT),
				"cooling=" + player.getItemCooldownManager().isCoolingDown(Items.TRIDENT));

		AnvilScreenHandler anvil = new AnvilScreenHandler(1, player.getInventory());
		check("铁砧菜单加载与点数成本入口", anvil.getLevelCost() == 0,
				"cost=" + anvil.getLevelCost());

		EnchantmentEffects.clearHiddenBlade(player.getUuid());
		player.setStackInHand(net.minecraft.util.Hand.MAIN_HAND,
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
		EnchantmentEffects.clearHiddenBlade(player.getUuid());

		ArrowTraits.clearPlayer(player);
		PersistentProjectileEntity arrow = net.minecraft.entity.EntityType.ARROW.create(player.getServerWorld());
		if (arrow == null) {
			check("死亡之眼箭实体创建", false, "EntityType.ARROW.create=null");
		} else {
			arrow.setPosition(player.getX(), player.getY() + 1.0D, player.getZ());
			player.getServerWorld().spawnEntity(arrow);
			ArrowTraits.markDeathEye(arrow, player);
			ZombieEntity target = spawnTarget(player, 100.0F, 100.0F);
			ArrowTraits.recordHit(arrow, target);
			check("死亡之眼命中加层",
					ArrowTraits.hasDeathEye(arrow) && ArrowTraits.stacks(player.getUuid()) == 1,
					"stacks=" + ArrowTraits.stacks(player.getUuid())
							+ " multiplier=" + ArrowTraits.deathEyeMultiplier(arrow));
			ArrowTraits.recordMiss(arrow);
			check("死亡之眼落空清层", ArrowTraits.stacks(player.getUuid()) == 0,
					"stacks=" + ArrowTraits.stacks(player.getUuid()));
			target.discard();
			arrow.discard();
		}
		player.setStackInHand(net.minecraft.util.Hand.MAIN_HAND, ItemStack.EMPTY);
	}

	private static void checkMajruszOutgoing(ServerPlayerEntity player) {
		RegistryEntry<Enchantment> majrusz = external(player, "majruszsenchantments", "death_wish");
		player.getInventory().clear();
		player.setStackInHand(net.minecraft.util.Hand.MAIN_HAND, enchanted(Items.IRON_SWORD, majrusz, 1));
		player.setStackInHand(net.minecraft.util.Hand.OFF_HAND, ItemStack.EMPTY);
		player.equipStack(net.minecraft.entity.EquipmentSlot.CHEST,
				enchanted(Items.IRON_CHESTPLATE, ModEnchantments.DEATHS_BLESSING, 1));
		player.equipStack(net.minecraft.entity.EquipmentSlot.LEGS, ItemStack.EMPTY);
		player.equipStack(net.minecraft.entity.EquipmentSlot.FEET, ItemStack.EMPTY);
		player.equipStack(net.minecraft.entity.EquipmentSlot.HEAD, ItemStack.EMPTY);
		player.setHealth(player.getMaxHealth() * 0.5F);
		player.setAbsorptionAmount(0.0F);

		ZombieEntity target = spawnTarget(player, 100.0F, 100.0F);
		target.damage(player.getDamageSources().playerAttack(player), 10.0F);
		float outgoingLost = 100.0F - target.getHealth();
		check("死神祝福：造成侧只乘一层", Math.abs(outgoingLost - 15.0F) < 0.05F,
				"lost=" + outgoingLost + " Majrusz=" + (majrusz != null));
		target.discard();
	}

	private static void checkMajruszIncoming(ServerPlayerEntity player) {
		RegistryEntry<Enchantment> majrusz = external(player, "majruszsenchantments", "death_wish");
		player.getInventory().clear();
		player.setHealth(player.getMaxHealth());
		player.setAbsorptionAmount(0.0F);
		ZombieEntity victim = spawnTarget(player, 100.0F, 50.0F);
		victim.equipStack(EquipmentSlot.CHEST,
				enchanted(Items.IRON_CHESTPLATE, ModEnchantments.DEATHS_BLESSING, 1));
		victim.setStackInHand(net.minecraft.util.Hand.MAIN_HAND, enchanted(Items.IRON_SWORD, majrusz, 1));
		victim.damage(player.getDamageSources().playerAttack(player), 10.0F);
		float incomingLost = 50.0F - victim.getHealth();
		check("死神祝福：受伤侧只乘一层", Math.abs(incomingLost - 9.5F) < 0.05F,
				"lost=" + incomingLost + " Majrusz=" + (majrusz != null));
		victim.discard();
		player.setHealth(player.getMaxHealth());
		player.setAbsorptionAmount(0.0F);
	}

	private static void checkSoulGrace(ServerPlayerEntity player) {
		soulGraceVictim = spawnTarget(player, 100.0F, 1.0F);
		soulGraceVictim.setNoGravity(true);
		soulGraceVictim.setPosition(player.getX(), player.getY() + 20.0D, player.getZ());
		soulGraceVictim.addStatusEffect(new StatusEffectInstance(StatusEffects.FIRE_RESISTANCE, 1200, 0));
		ItemStack chest = enchanted(Items.IRON_CHESTPLATE, ModEnchantments.SOUL_GRACE, 1);
		chest.addEnchantment(ModEnchantments.CALAMITY.entry(), 1);
		soulGraceVictim.equipStack(EquipmentSlot.CHEST, chest);
		EnchantmentEffects.clearSoulGraceCooldown(soulGraceVictim);
		soulGraceVictim.addStatusEffect(new StatusEffectInstance(StatusEffects.POISON, 200, 0));
		soulGraceVictim.timeUntilRegen = 0;
		boolean damaged = soulGraceVictim.damage(
				player.getDamageSources().playerAttack(player), 100.0F);
		check("灵魂加护拦截致命伤害并满血复活",
				damaged && soulGraceVictim.isAlive()
						&& Math.abs(soulGraceVictim.getHealth() - soulGraceVictim.getMaxHealth()) < 0.01F,
				"damaged=" + damaged + " health=" + soulGraceVictim.getHealth());
		check("灵魂加护清除负面并挂抗性",
				soulGraceVictim.getStatusEffect(StatusEffects.POISON) == null
						&& soulGraceVictim.getStatusEffect(StatusEffects.RESISTANCE) != null,
				"poison=" + (soulGraceVictim.getStatusEffect(StatusEffects.POISON) != null)
						+ " resistance=" + (soulGraceVictim.getStatusEffect(StatusEffects.RESISTANCE) != null));
		check("灵魂加护冷却为内置计时显示",
				soulGraceVictim.getStatusEffect(ModStatusEffects.SOUL_GRACE) != null,
				"display=" + (soulGraceVictim.getStatusEffect(ModStatusEffects.SOUL_GRACE) != null));
		check("灵魂加护窗口内恶咒被抑制",
				EnchantmentEffects.isCalamitySuppressed(soulGraceVictim),
				"suppressed=" + EnchantmentEffects.isCalamitySuppressed(soulGraceVictim));
		soulGraceVictim.removeStatusEffect(ModStatusEffects.SOUL_GRACE);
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

	private static void checkMobStrengthToggle(ServerPlayerEntity player) {
		var config = com.summy.enchantment.config.SummyEnchantmentConfig.get();
		mobStrengthOldRework = config.enableStrengthRework;
		mobStrengthOldApply = config.applyStrengthToMobs;
		ZombieEntity zombie = spawnTarget(player, 100.0F, 100.0F);
		mobStrengthVictim = zombie;
		mobStrengthBaseAttack = zombie.getAttributeValue(EntityAttributes.GENERIC_ATTACK_DAMAGE);
		try {
			config.enableStrengthRework = true;
			config.applyStrengthToMobs = false;
			zombie.clearStatusEffects();
			zombie.addStatusEffect(new StatusEffectInstance(StatusEffects.STRENGTH, 200, 1));
			check("关闭生物力量时保留原版力量",
					zombie.getStatusEffect(StatusEffects.STRENGTH) != null
							&& zombie.getStatusEffect(ModStatusEffects.STRENGTH) == null,
					"vanilla=" + (zombie.getStatusEffect(StatusEffects.STRENGTH) != null)
							+ " custom=" + (zombie.getStatusEffect(ModStatusEffects.STRENGTH) != null));
			check("原版力量生物不吃 SE 力量乘区",
					Math.abs(CombatFormulas.strengthMultiplier(zombie) - 1.0F) < 0.001F,
					"multiplier=" + CombatFormulas.strengthMultiplier(zombie));

			config.applyStrengthToMobs = true;
			zombie.clearStatusEffects();
			zombie.addStatusEffect(new StatusEffectInstance(StatusEffects.STRENGTH, 200, 1));
			check("开启生物力量后仍可查询原版力量",
					zombie.getStatusEffect(StatusEffects.STRENGTH) != null
							&& zombie.getStatusEffect(ModStatusEffects.STRENGTH) == null,
					"vanilla=" + (zombie.getStatusEffect(StatusEffects.STRENGTH) != null)
							+ " custom=" + (zombie.getStatusEffect(ModStatusEffects.STRENGTH) != null));

			check("开启力量 Plus 只保留乘区",
					Math.abs(zombie.getAttributeValue(EntityAttributes.GENERIC_ATTACK_DAMAGE) - mobStrengthBaseAttack) < 0.001
							&& CombatFormulas.strengthMultiplier(zombie) > 1.0F,
					"attribute=" + zombie.getAttributeValue(EntityAttributes.GENERIC_ATTACK_DAMAGE)
							+ " multiplier=" + CombatFormulas.strengthMultiplier(zombie));

			checkBeeStrengthDamage(player);

			zombie.clearStatusEffects();
			zombie.addStatusEffect(new StatusEffectInstance(ModStatusEffects.STRENGTH, 200, 1, true, false, false));
			var converted = zombie.getStatusEffect(StatusEffects.STRENGTH);
			check("旧力量 ID 施加后保留等级、时长与显示标记",
					converted != null && converted.getAmplifier() == 1 && converted.getDuration() == 200
							&& converted.isAmbient() && !converted.shouldShowParticles() && !converted.shouldShowIcon(),
					"effect=" + converted);

			// 直接准备上一版本会写入的效果数据，再走原版存取档入口。
			zombie.getActiveStatusEffects().clear();
			zombie.getActiveStatusEffects().put(ModStatusEffects.STRENGTH,
					new StatusEffectInstance(ModStatusEffects.STRENGTH, 90, 2, true, true, false));
			NbtCompound saved = new NbtCompound();
			zombie.writeCustomDataToNbt(saved);
			zombie.getActiveStatusEffects().clear();
			zombie.readCustomDataFromNbt(saved);
			var restored = zombie.getStatusEffect(StatusEffects.STRENGTH);
			check("旧存档力量重载后迁移为原版效果",
					restored != null && restored.getAmplifier() == 2 && restored.getDuration() == 90
							&& !restored.shouldShowIcon() && zombie.getStatusEffect(ModStatusEffects.STRENGTH) == null,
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

	private static void checkBeeStrengthDamage(ServerPlayerEntity player) {
		var config = SummyEnchantmentConfig.get();
		var bee = java.util.Objects.requireNonNull(EntityType.BEE.create(player.getServerWorld()));
		var target = spawnTarget(player, 100.0F, 100.0F);
		float before = target.getHealth();
		try {
			bee.tryAttack(target);
			float base = before - target.getHealth();

			config.applyStrengthToMobs = false;
			target.timeUntilRegen = 0;
			target.setHealth(before);
			bee.addStatusEffect(new StatusEffectInstance(StatusEffects.STRENGTH, 200, 0));
			bee.tryAttack(target);
			float vanilla = before - target.getHealth();

			config.applyStrengthToMobs = true;
			target.timeUntilRegen = 0;
			target.setHealth(before);
			bee.removeStatusEffect(StatusEffects.STRENGTH);
			bee.addStatusEffect(new StatusEffectInstance(StatusEffects.STRENGTH, 200, 0));
			bee.tryAttack(target);
			float plus = before - target.getHealth();

			check("蜜蜂蜇刺：原版力量生效，力量 Plus 按配置只乘一次",
					base > 0.0F && vanilla > base
							&& Math.abs(plus - base * CombatFormulas.strengthMultiplier(bee)) < 0.001F
							&& bee.hasStatusEffect(StatusEffects.STRENGTH),
					"base=" + base + " vanilla=" + vanilla + " plus=" + plus);
		} finally {
			bee.discard();
			target.discard();
		}
	}

	private static void checkMobStrengthAutoRestore() {
		var config = com.summy.enchantment.config.SummyEnchantmentConfig.get();
		ZombieEntity zombie = mobStrengthVictim;
		try {
			check("关闭开关后原版效果仍可查询",
					zombie != null
							&& zombie.getStatusEffect(StatusEffects.STRENGTH) != null
							&& zombie.getStatusEffect(ModStatusEffects.STRENGTH) == null,
					zombie == null ? "victim=null"
							: "vanilla=" + (zombie.getStatusEffect(StatusEffects.STRENGTH) != null)
									+ " custom="
									+ (zombie.getStatusEffect(ModStatusEffects.STRENGTH) != null));
			check("关闭生物参与后恢复原版加算",
					zombie != null && Math.abs(zombie.getAttributeValue(EntityAttributes.GENERIC_ATTACK_DAMAGE)
							- mobStrengthBaseAttack - 9.0) < 0.001
							&& CombatFormulas.strengthMultiplier(zombie) == 1.0F,
					zombie == null ? "victim=null" : "attribute=" + zombie.getAttributeValue(EntityAttributes.GENERIC_ATTACK_DAMAGE));

		} finally {
			config.enableStrengthRework = mobStrengthOldRework;
			config.applyStrengthToMobs = mobStrengthOldApply;
			if (zombie != null) {
				zombie.discard();
			}
			mobStrengthVictim = null;
		}
	}

	private static void checkMeleeSettlement(ServerPlayerEntity player) {
		player.getInventory().clear();
		player.clearStatusEffects();
		player.equipStack(EquipmentSlot.CHEST, ItemStack.EMPTY);
		player.setHealth(10.0F);
		player.setAbsorptionAmount(0.0F);
		ItemStack weapon = enchanted(Items.IRON_SWORD, ModEnchantments.SPELLBLADE, 5);
		weapon.addEnchantment(ModEnchantments.LIFESTEAL.entry(), 3);
		check("魔剑/嗜血公式",
				Math.abs(EnchantmentEffects.spellbladeMagic(weapon, 10.0F) - 4.0F) < 0.001F
						&& Math.abs(EnchantmentEffects.lifestealHeal(weapon, 10.0F) - 2.4F) < 0.001F,
				"magic=" + EnchantmentEffects.spellbladeMagic(weapon, 10.0F)
						+ " heal=" + EnchantmentEffects.lifestealHeal(weapon, 10.0F));

		ZombieEntity target = spawnTarget(player, 100.0F, 100.0F);
		MeleeSettlement.settleHit("devcheck", player, weapon, target,
				player.getDamageSources().playerAttack(player), 10.0F, 10.0F,
				true, false, false, true);
		float lost = 100.0F - target.getHealth();
		float healed = player.getHealth() - 10.0F;
		check("魔剑追加伤害落地", Math.abs(lost - 4.0F) < 0.05F, "lost=" + lost);
		check("嗜血按实际伤害回复", Math.abs(healed - 2.4F) < 0.05F, "healed=" + healed);
		target.discard();

		ZombieEntity executable = spawnTarget(player, 100.0F, 10.0F);
		ItemStack execution = enchanted(Items.IRON_SWORD, ModEnchantments.EXECUTION, 1);
		boolean executed = EnchantmentEffects.tryExecuteReport(player, executable, execution);
		check("斩杀阈值内补刀", executed && (executable.isDead() || executable.getHealth() <= 0.0F),
				"executed=" + executed + " health=" + executable.getHealth());
		executable.discard();

		ZombieEntity protectedTarget = spawnTarget(player, 100.0F, 10.0F);
		protectedTarget.setInvulnerable(true);
		protectedTarget.timeUntilRegen = 7;
		boolean blocked = EnchantmentEffects.tryExecuteReport(player, protectedTarget, execution);
		check("斩杀被保护拒绝时返回 false 且恢复无敌帧",
				!blocked && protectedTarget.timeUntilRegen == 7,
				"executed=" + blocked + " timeUntilRegen=" + protectedTarget.timeUntilRegen);
		protectedTarget.discard();

		startElectricBlade(player);
		player.setHealth(player.getMaxHealth());
		player.setAbsorptionAmount(0.0F);
	}

	private static void startElectricBlade(ServerPlayerEntity player) {
		electricWorld = player.getServerWorld();
		electricPrimary = spawnTarget(player, 100.0F, 100.0F);
		electricFriend = spawnTarget(player, 100.0F, 100.0F);
		electricSecondary = spawnTarget(player, 100.0F, 100.0F);
		electricTertiary = spawnTarget(player, 100.0F, 100.0F);
		for (ZombieEntity target : List.of(
				electricPrimary, electricFriend, electricSecondary, electricTertiary)) {
			target.setNoGravity(true);
			target.addStatusEffect(new StatusEffectInstance(StatusEffects.FIRE_RESISTANCE, 1200, 0));
		}
		electricPet = net.minecraft.entity.EntityType.WOLF.create(electricWorld);
		if (electricPet == null) {
			throw new IllegalStateException("无法创建测试狼");
		}
		electricPet.setTamed(true, true);
		electricPet.setOwnerUuid(player.getUuid());
		electricPet.setAiDisabled(true);
		electricPet.setNoGravity(true);
		electricPet.setPersistent();
		electricPet.addCommandTag(TEST_TAG);
		electricPet.setHealth(electricPet.getMaxHealth());
		electricPrimary.setPosition(player.getX() + 3.0D, player.getY() + 10.0D, player.getZ());
		electricFriend.setPosition(player.getX() + 3.4D, player.getY() + 10.0D, player.getZ());
		electricPet.setPosition(player.getX() + 3.6D, player.getY() + 10.0D, player.getZ());
		electricSecondary.setPosition(player.getX() + 4.7D, player.getY() + 10.0D, player.getZ());
		electricTertiary.setPosition(player.getX() + 5.7D, player.getY() + 10.0D, player.getZ());
		electricWorld.spawnEntity(electricPet);

		Scoreboard scoreboard = electricWorld.getScoreboard();
		Team team = scoreboard.getTeam("se_devcheck_friends");
		if (team == null) {
			team = scoreboard.addTeam("se_devcheck_friends");
		}
		scoreboard.addScoreHolderToTeam(player.getNameForScoreboard(), team);
		scoreboard.addScoreHolderToTeam(electricFriend.getNameForScoreboard(), team);
		ItemStack weapon = enchanted(Items.IRON_SWORD, ModEnchantments.ELECTRIC_BLADE, 4);
		ElectricArc.start(player, electricPrimary, weapon, 10.0F, Set.of(electricPrimary.getId()));
	}

	private static void checkElectricBladeResult(ServerPlayerEntity player) {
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
			Team team = electricWorld.getScoreboard().getTeam("se_devcheck_friends");
			if (team != null) {
				electricWorld.getScoreboard().removeTeam(team);
			}
		}
		electricPrimary = null;
		electricSecondary = null;
		electricTertiary = null;
		electricFriend = null;
		electricPet = null;
		electricWorld = null;
	}

	private static void prepareCoreWorld(ServerPlayerEntity player) {
		ServerWorld world = player.getServerWorld();
		player.getInventory().clear();
		player.clearStatusEffects();
		player.setHealth(player.getMaxHealth());
		player.setAbsorptionAmount(0.0F);
		EnchantmentEffects.clearLifeShield(player);
		world.getEntitiesByClass(ZombieEntity.class, player.getBoundingBox().expand(32.0D),
				zombie -> zombie.getCommandTags().contains(TEST_TAG)).forEach(ZombieEntity::discard);

		long loadedEnchantments = ModEnchantments.all().stream()
				.filter(ref -> ref.entry() != null)
				.count();
		check("32 个动态附魔已加载", loadedEnchantments == 32,
				"loaded=" + loadedEnchantments + " dimension=" + world.getRegistryKey().getValue());
		check("测试世界可写", player.isAlive(), "player=" + player.getName().getString());
		check("破空之愿/本能释放双向互斥",
				areMutuallyIncompatible(ModEnchantments.SKY_WISH, ModEnchantments.INSTINCTIVE_RELEASE),
				"sky_to_inst=" + !compatible(ModEnchantments.SKY_WISH, ModEnchantments.INSTINCTIVE_RELEASE)
						+ " inst_to_sky=" + !compatible(
								ModEnchantments.INSTINCTIVE_RELEASE, ModEnchantments.SKY_WISH));
	}

	private static void checkLifeShield(ServerPlayerEntity player) {
		RegistryEntry<Enchantment> celestial = external(
				player, "celestial_enchantments", "life_shield");
		ItemStack shielded = enchanted(Items.IRON_CHESTPLATE, ModEnchantments.LIFE_SHIELD, 5);
		if (celestial != null) {
			shielded.addEnchantment(celestial, 5);
		}
		player.equipStack(EquipmentSlot.CHEST, shielded);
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

		player.equipStack(EquipmentSlot.CHEST,
				enchanted(Items.IRON_CHESTPLATE, ModEnchantments.LIFE_SHIELD, 5));
		EnchantmentEffects.clearLifeShield(player);
		player.setAbsorptionAmount(0.0F);
		player.setHealth(10.0F);
		player.heal(5.0F);
		check("移除 Celestial 后 SE 恢复", EnchantmentEffects.lifeShield(player) >= 5.0F,
				"SE=" + EnchantmentEffects.lifeShield(player));
		check("SE 生命护盾上限", Math.abs(EnchantmentEffects.lifeShieldCap(player) - 20.0F) < 0.01F,
				"cap=" + EnchantmentEffects.lifeShieldCap(player));
	}

	private static void checkMixedAbsorptionPool(ServerPlayerEntity player) {
		SummyEnchantmentConfig config = SummyEnchantmentConfig.get();
		boolean oldLifeShield = config.enableLifeShield;
		try {
			config.enableLifeShield = true;
			player.equipStack(EquipmentSlot.CHEST,
					enchanted(Items.IRON_CHESTPLATE, ModEnchantments.LIFE_SHIELD, 1));
			EnchantmentEffects.clearLifeShield(player);
			player.setAbsorptionAmount(0.0F);
			float cap = EnchantmentEffects.lifeShieldCap(player, 1);
			float added = EnchantmentEffects.addLifeShield(player, cap);
			float external = Math.max(0.5F, cap / 2.0F);
			Identifier externalCapId = Identifier.of(
					SummyEnchantment.MOD_ID, "devcheck_external_absorption");
			EntityAttributeInstance absorptionCap = player.getAttributeInstance(
					EntityAttributes.GENERIC_MAX_ABSORPTION);
			if (absorptionCap != null) {
				absorptionCap.addTemporaryModifier(new EntityAttributeModifier(
						externalCapId, external, EntityAttributeModifier.Operation.ADD_VALUE));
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
			EntityAttributeInstance absorptionCap = player.getAttributeInstance(
					EntityAttributes.GENERIC_MAX_ABSORPTION);
			if (absorptionCap != null) {
				absorptionCap.removeModifier(Identifier.of(
						SummyEnchantment.MOD_ID, "devcheck_external_absorption"));
			}
			player.equipStack(EquipmentSlot.CHEST, ItemStack.EMPTY);
			config.enableLifeShield = oldLifeShield;
		}
	}

	/** 使用真实铁砧菜单和原版命令验证相同的配对规则。 */
	private static void checkEnchantmentEntryPoints(ServerPlayerEntity player) {
		var registry = player.getServerWorld().getRegistryManager().get(RegistryKeys.ENCHANTMENT);
		var infinity = registry.getEntry(Enchantments.INFINITY).orElseThrow();
		var mending = registry.getEntry(Enchantments.MENDING).orElseThrow();
		var protection = registry.getEntry(Enchantments.PROTECTION).orElseThrow();
		var sharpness = registry.getEntry(Enchantments.SHARPNESS).orElseThrow();
		var smite = registry.getEntry(Enchantments.SMITE).orElseThrow();
		var bane = registry.getEntry(Enchantments.BANE_OF_ARTHROPODS).orElseThrow();
		var sharpnessPlus = ModEnchantments.SHARPNESS_PLUS.entry();
		var endlessQuiver = ModEnchantments.ENDLESS_QUIVER.entry();
		var config = SummyEnchantmentConfig.get();
		boolean oldInfinityMending = config.enableInfinityMending;
		boolean oldSharpness = config.enableCustomSharpness;
		float oldSharpnessDamage = config.sharpnessDamagePerLevel;
		boolean oldProtection = config.enableProtectionLevel5;
		int oldProtectionMax = config.protectionMaxLevel;
		ItemStack oldWeapon = player.getMainHandStack();
		try {
			var anvil = new net.minecraft.screen.AnvilScreenHandler(1, player.getInventory(), net.minecraft.screen.ScreenHandlerContext.create(player.getServerWorld(), player.getBlockPos()));
			var mendingBook = net.minecraft.item.EnchantedBookItem.forEnchantment(
					new net.minecraft.enchantment.EnchantmentLevelEntry(mending, 1));
			for (boolean enabled : new boolean[] {false, true}) {
				config.enableInfinityMending = enabled;
				anvil.getSlot(0).setStack(enchanted(Items.BOW, infinity, 1));
				anvil.getSlot(1).setStack(mendingBook.copy());
				anvil.updateResult();
				boolean combined = !anvil.getSlot(2).getStack().isEmpty();
				check("铁砧无限与经验修补开关", combined == enabled, "enabled=" + enabled + " result=" + combined);

				ItemStack bow = enchanted(Items.BOW, mending, 1);
				player.setStackInHand(net.minecraft.util.Hand.MAIN_HAND, bow);
				checkEnchantCommand(player, enabled, "无限与经验修补");
				ItemStack blockedBow = enchanted(Items.BOW, mending, 1);
				blockedBow.addEnchantment(endlessQuiver, 1);
				player.setStackInHand(net.minecraft.util.Hand.MAIN_HAND, blockedBow);
				checkEnchantCommand(player, false, "保留无尽箭袋互斥");

				config.enableCustomSharpness = enabled;
				var sample = enchanted(Items.IRON_SWORD, sharpnessPlus, 3);
				for (float perLevel : new float[] {0.5F, 2.0F}) {
					config.sharpnessDamagePerLevel = perLevel;
					float bonus = net.minecraft.enchantment.EnchantmentHelper.getDamage(
							player.getServerWorld(), sample, player, player.getDamageSources().playerAttack(player), 1.0F) - 1.0F;
					float expected = enabled ? 3 * perLevel : 0.0F;
					check("锋利Plus 使用当前伤害配置", bonus == expected,
							"enabled=" + enabled + " perLevel=" + perLevel + " bonus=" + bonus);
				}
				check("锋利开关只放行原版锋利配对",
						net.minecraft.enchantment.Enchantment.canBeCombined(sharpnessPlus, sharpness) != enabled
								&& !net.minecraft.enchantment.Enchantment.canBeCombined(sharpnessPlus, smite)
								&& !net.minecraft.enchantment.Enchantment.canBeCombined(sharpnessPlus, bane),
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
			player.setStackInHand(net.minecraft.util.Hand.MAIN_HAND, oldWeapon);
			config.enableInfinityMending = oldInfinityMending;
			config.enableCustomSharpness = oldSharpness;
			config.sharpnessDamagePerLevel = oldSharpnessDamage;
			config.enableProtectionLevel5 = oldProtection;
			config.protectionMaxLevel = oldProtectionMax;
		}
	}

	private static void checkEnchantCommand(ServerPlayerEntity player, boolean expected, String label) {
		checkEnchantCommand(player, expected, "minecraft:infinity", label);
	}

	private static void checkEnchantCommand(ServerPlayerEntity player, boolean expected, String enchantmentId, String label) {
		boolean accepted;
		try {
			accepted = player.getServer().getCommandManager().getDispatcher()
					.execute("enchant @s " + enchantmentId + " 1", player.getCommandSource().withLevel(4).withSilent()) > 0;
		} catch (com.mojang.brigadier.exceptions.CommandSyntaxException expectedRejection) {
			accepted = false;
		}
		check("附魔命令：" + label, accepted == expected, "expected=" + expected + " actual=" + accepted);
	}

	private static void checkEnchantmentCompatibilityMatrix(ServerPlayerEntity player) {
		SummyEnchantmentConfig config = SummyEnchantmentConfig.get();
		boolean oldSharpness = config.enableCustomSharpness;
		boolean oldCrossbowCompat = config.enableCrossbowCompat;
		boolean oldInfinityMending = config.enableInfinityMending;
		Registry<Enchantment> registry = player.getServerWorld().getRegistryManager()
				.get(RegistryKeys.ENCHANTMENT);
		try {
			config.enableCustomSharpness = true;
			config.enableCrossbowCompat = true;
			config.enableInfinityMending = true;
			RegistryEntry<Enchantment> sharpness = registry.getEntry(Enchantments.SHARPNESS).orElseThrow();
			RegistryEntry<Enchantment> infinity = registry.getEntry(Enchantments.INFINITY).orElseThrow();
			RegistryEntry<Enchantment> mending = registry.getEntry(Enchantments.MENDING).orElseThrow();
			RegistryEntry<Enchantment> power = registry.getEntry(Enchantments.POWER).orElseThrow();
			RegistryEntry<Enchantment> piercing = registry.getEntry(Enchantments.PIERCING).orElseThrow();

			check("附魔互斥：锋利Plus与原版锋利",
					incompatible(sharpness, ModEnchantments.SHARPNESS_PLUS.entry())
							&& incompatible(ModEnchantments.SHARPNESS_PLUS.entry(), sharpness),
					"vanilla_to_custom=" + incompatible(sharpness, ModEnchantments.SHARPNESS_PLUS.entry())
							+ " custom_to_vanilla=" + incompatible(
									ModEnchantments.SHARPNESS_PLUS.entry(), sharpness));
			check("附魔互斥：自动熔炼与精准采集",
					incompatible(ModEnchantments.AUTO_SMELT.entry(),
							registry.getEntry(Enchantments.SILK_TOUCH).orElseThrow())
							&& incompatible(registry.getEntry(Enchantments.SILK_TOUCH).orElseThrow(),
									ModEnchantments.AUTO_SMELT.entry()),
					"auto_to_silk=" + incompatible(ModEnchantments.AUTO_SMELT.entry(),
							registry.getEntry(Enchantments.SILK_TOUCH).orElseThrow())
							+ " silk_to_auto=" + incompatible(registry.getEntry(Enchantments.SILK_TOUCH).orElseThrow(),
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
					power.value().isAcceptableItem(new ItemStack(Items.CROSSBOW))
							&& piercing.value().isAcceptableItem(new ItemStack(Items.BOW)),
					"crossbow_power=" + power.value().isAcceptableItem(new ItemStack(Items.CROSSBOW))
							+ " bow_piercing=" + piercing.value().isAcceptableItem(new ItemStack(Items.BOW)));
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
					Set<RegistryEntry<Enchantment>> candidates = new java.util.HashSet<>();
					for (EnchantmentLevelEntry entry : EnchantmentHelper.generateEnchantments(
							Random.create(0x5E5E5E5EL + draw), new ItemStack(item), 30,
							registry.streamEntries().map(found -> (RegistryEntry<Enchantment>) found))) {
						candidates.add(entry.enchantment);
					}
					if (candidates.contains(sharpness)) {
						forbiddenSelection = item + ":[vanilla_sharpness]";
						break;
					}
					if (containsPair(candidates, ModEnchantments.AUTO_SMELT.entry(),
							registry.getEntry(Enchantments.SILK_TOUCH).orElseThrow())) {
						forbiddenSelection = item + ":[auto_smelt,silk_touch]";
						break;
					}
					if (containsPair(candidates, ModEnchantments.ENDLESS_QUIVER.entry(), infinity)) {
						forbiddenSelection = item + ":[endless_quiver,infinity]";
						break;
					}
					if (containsPair(candidates, ModEnchantments.SKY_WISH.entry(),
							ModEnchantments.INSTINCTIVE_RELEASE.entry())) {
						forbiddenSelection = item + ":[sky_wish,instinctive_release]";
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

	private static void checkRangedCompatibility(ServerPlayerEntity player, Registry<Enchantment> registry) {
		var world = player.getServerWorld();
		var mode = player.interactionManager.getGameMode();
		var hand = net.minecraft.util.Hand.MAIN_HAND;
		var offhand = net.minecraft.util.Hand.OFF_HAND;
		ItemStack oldHand = player.getMainHandStack();
		ItemStack oldOffhand = player.getEquippedStack(EquipmentSlot.OFFHAND);
		var config = SummyEnchantmentConfig.get();
		float oldChance = config.phantomArrowChancePerLevel;
		boolean oldPhantom = config.enablePhantomArrow;
		boolean oldCompat = config.enableCrossbowCompat;
		var multishot = registry.getEntry(Enchantments.MULTISHOT).orElseThrow();
		var piercing = registry.getEntry(Enchantments.PIERCING).orElseThrow();
		var power = registry.getEntry(Enchantments.POWER).orElseThrow();
		var infinity = registry.getEntry(Enchantments.INFINITY).orElseThrow();
		var crossbow = (net.minecraft.item.CrossbowItem) Items.CROSSBOW;
		var probe = player.getBoundingBox().expand(3.0D);
		try {
			player.changeGameMode(net.minecraft.world.GameMode.SURVIVAL);
			config.enablePhantomArrow = true;
			config.phantomArrowChancePerLevel = 1.0F;
			for (boolean enabled : new boolean[] {true, false, true}) {
				config.enableCrossbowCompat = enabled;
				var anvil = new AnvilScreenHandler(1, player.getInventory(), net.minecraft.screen.ScreenHandlerContext.create(world, player.getBlockPos()));
				anvil.getSlot(0).setStack(new ItemStack(Items.CROSSBOW));
				anvil.getSlot(1).setStack(net.minecraft.item.EnchantedBookItem.forEnchantment(new EnchantmentLevelEntry(power, 1)));
				anvil.updateResult();
				check("弓弩互通：生存铁砧力量弩", anvil.getSlot(2).getStack().isEmpty() != enabled,
						"enabled=" + enabled);
				player.setStackInHand(hand, new ItemStack(Items.BOW));
				checkEnchantCommand(player, enabled, "minecraft:piercing", "弓弩互通穿透弓");

				world.getEntitiesByClass(PersistentProjectileEntity.class, probe, arrow -> arrow.getOwner() == player)
						.forEach(PersistentProjectileEntity::discard);
				player.setStackInHand(offhand, new ItemStack(Items.ARROW, 12));
				for (ItemStack weapon : List.of(new ItemStack(Items.BOW), enchanted(Items.BOW, multishot, 1),
						enchanted(Items.CROSSBOW, multishot, 1), enchanted(Items.BOW, piercing, 1),
						enchanted(Items.CROSSBOW, power, 1), enchanted(Items.BOW, power, 1),
						new ItemStack(Items.CROSSBOW), enchanted(Items.CROSSBOW, ModEnchantments.PHANTOM_ARROW, 1))) {
					player.setStackInHand(hand, weapon);
					if (weapon.isOf(Items.CROSSBOW)) {
						crossbow.onStoppedUsing(weapon, world, player, 0);
						crossbow.shootAll(world, player, hand, weapon, 3.15F, 0.0F, null);
					} else {
						weapon.getItem().onStoppedUsing(weapon, world, player, weapon.getMaxUseTime(player) - 15);
					}
					var arrows = world.getEntitiesByClass(PersistentProjectileEntity.class, probe, arrow -> arrow.getOwner() == player);
					boolean isCrossbow = weapon.isOf(Items.CROSSBOW);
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
					arrows.forEach(PersistentProjectileEntity::discard);
				}

				player.setStackInHand(offhand, ItemStack.EMPTY);
				ItemStack emptyCrossbow = enchanted(Items.CROSSBOW, infinity, 1);
				emptyCrossbow.addEnchantment(ModEnchantments.PHANTOM_ARROW.entry(), 1);
				player.setStackInHand(hand, emptyCrossbow);
				crossbow.use(world, player, hand);
				boolean started = player.isUsingItem();
				crossbow.onStoppedUsing(emptyCrossbow, world, player, 0);
				player.clearActiveItem();
				boolean charged = net.minecraft.item.CrossbowItem.isCharged(emptyCrossbow);
				check("弓弩互通：无箭时只在开启状态正常蓄力", started == enabled && charged == enabled,
						"enabled=" + enabled + " started=" + started + " charged=" + charged);
				crossbow.shootAll(world, player, hand, emptyCrossbow, 3.15F, 0.0F, null);
				var emptyAmmoArrows = world.getEntitiesByClass(PersistentProjectileEntity.class, probe, arrow -> arrow.getOwner() == player);
				check("弓弩互通：无箭旧幻影弩实际发射", emptyAmmoArrows.size() == (enabled ? 2 : 0),
						"enabled=" + enabled + " arrows=" + emptyAmmoArrows.size());
				emptyAmmoArrows.forEach(PersistentProjectileEntity::discard);
			}
		} finally {
			player.clearActiveItem();
			player.setStackInHand(hand, oldHand);
			player.setStackInHand(offhand, oldOffhand);
			player.changeGameMode(mode);
			config.phantomArrowChancePerLevel = oldChance;
			config.enablePhantomArrow = oldPhantom;
			config.enableCrossbowCompat = oldCompat;
		}
	}

	private static float measureArrowDamage(ServerWorld world, ServerPlayerEntity player, PersistentProjectileEntity arrow) {
		var target = EntityType.PIG.create(world);
		if (target == null) {
			throw new IllegalStateException("无法创建测伤目标");
		}
		// 将真实发射的箭和无甲目标放到固定距离，统一速度并取消暴击随机值。
		var pos = player.getBlockPos().up(18);
		target.refreshPositionAndAngles(pos.getX() + 2.5D, pos.getY(), pos.getZ() + 0.5D, 0.0F, 0.0F);
		target.setNoGravity(true);
		world.spawnEntity(target);
		try {
			arrow.setPosition(pos.getX() + 0.5D, pos.getY() + 0.45D, pos.getZ() + 0.5D);
			arrow.setNoGravity(true);
			arrow.setCritical(false);
			arrow.setVelocity(2.0D, 0.0D, 0.0D);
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

	private static boolean compatible(RegistryEntry<Enchantment> first, RegistryEntry<Enchantment> second) {
		return first != null && second != null
				&& EnchantmentHelper.isCompatible(List.of(first), second);
	}

	private static boolean incompatible(RegistryEntry<Enchantment> first, RegistryEntry<Enchantment> second) {
		return first != null && second != null && !compatible(first, second);
	}

	private static boolean containsPair(Set<RegistryEntry<Enchantment>> candidates,
			RegistryEntry<Enchantment> first, RegistryEntry<Enchantment> second) {
		return first != null && second != null
				&& candidates.contains(first) && candidates.contains(second);
	}

	private static void checkLifeMending(ServerPlayerEntity player) {
		RegistryEntry<Enchantment> apotheosis = external(player, "apotheosis", "life_mending");
		ItemStack chest = damaged(Items.IRON_CHESTPLATE, ModEnchantments.LIFE_MENDING, 3, 20);
		ItemStack boots = apotheosis == null
				? ItemStack.EMPTY
				: damaged(Items.IRON_BOOTS, apotheosis, 1, 20);
		player.getInventory().clear();
		player.equipStack(EquipmentSlot.CHEST, chest);
		player.equipStack(EquipmentSlot.FEET, boots);
		player.setAbsorptionAmount(0.0F);
		EnchantmentEffects.clearLifeShield(player);
		player.setHealth(10.0F);
		player.heal(4.0F);
		check("生命修补：SE 优先", Math.abs(player.getHealth() - 10.0F) < 0.01F,
				"health=" + player.getHealth());
		check("生命修补：SE 修到 12 点", chest.getDamage() == 8,
				"damage=" + chest.getDamage());
		if (!boots.isEmpty()) {
			check("生命修补：Apoth 被跳过", boots.getDamage() == 20,
					"damage=" + boots.getDamage());
			player.equipStack(EquipmentSlot.CHEST, new ItemStack(Items.IRON_CHESTPLATE));
			boots.setDamage(2);
			player.setHealth(10.0F);
			player.heal(4.0F);
			check("生命修补：SE 无目标后 Apoth 生效", boots.getDamage() == 0,
					"damage=" + boots.getDamage());
			check("生命修补：Apoth 保留剩余治疗", Math.abs(player.getHealth() - 12.0F) < 0.01F,
					"health=" + player.getHealth());
		}
		player.equipStack(EquipmentSlot.CHEST, ItemStack.EMPTY);
		player.equipStack(EquipmentSlot.FEET, ItemStack.EMPTY);
	}

	private static void checkDeathsBlessing(ServerPlayerEntity player) {
		RegistryEntry<Enchantment> majrusz = external(
				player, "majruszsenchantments", "death_wish");
		player.getInventory().clear();
		player.equipStack(EquipmentSlot.CHEST,
				enchanted(Items.IRON_CHESTPLATE, ModEnchantments.DEATHS_BLESSING, 1));
		if (majrusz != null) {
			player.setStackInHand(net.minecraft.util.Hand.MAIN_HAND,
					enchanted(Items.IRON_SWORD, majrusz, 1));
		}
		player.setHealth(10.0F);
		player.setAbsorptionAmount(0.0F);

		ZombieEntity target = spawnTarget(player, 100.0F, 100.0F);
		target.damage(player.getDamageSources().playerAttack(player), 10.0F);
		float outgoingLost = 100.0F - target.getHealth();
		check("死神祝福：造成侧只乘一层", Math.abs(outgoingLost - 15.0F) < 0.05F,
				"lost=" + outgoingLost + " Majrusz=" + (majrusz != null));
		target.discard();

		player.equipStack(EquipmentSlot.CHEST, ItemStack.EMPTY);
		player.setStackInHand(net.minecraft.util.Hand.MAIN_HAND, ItemStack.EMPTY);
		ZombieEntity victim = spawnTarget(player, 100.0F, 50.0F);
		victim.equipStack(EquipmentSlot.CHEST,
				enchanted(Items.IRON_CHESTPLATE, ModEnchantments.DEATHS_BLESSING, 1));
		if (majrusz != null) {
			victim.setStackInHand(net.minecraft.util.Hand.MAIN_HAND,
					enchanted(Items.IRON_SWORD, majrusz, 1));
		}
		victim.damage(player.getDamageSources().playerAttack(player), 10.0F);
		float incomingLost = 50.0F - victim.getHealth();
		check("死神祝福：受伤侧只乘一层", Math.abs(incomingLost - 9.5F) < 0.05F,
				"lost=" + incomingLost + " Majrusz=" + (majrusz != null));
		victim.discard();

		player.setHealth(player.getMaxHealth());
		player.setAbsorptionAmount(0.0F);
	}

	/** 只触发全部 KubeJS 只读事件；无 KubeJS 时核心桥自动短路。 */
	private static void checkKubeJSEvents(ServerPlayerEntity player) {
		ZombieEntity target = spawnTarget(player, 100.0F, 100.0F);
		ItemStack weapon = enchanted(Items.IRON_SWORD, ModEnchantments.SPELLBLADE, 1);
		SummyEnchantmentScriptHooks.fireLifeShieldChanged(player, "selftest", 2.0F, 3.0F, 20.0F);
		SummyEnchantmentScriptHooks.fireDeathEyeChanged(player, null, target, "reset", 2, 0);
		SummyEnchantmentScriptHooks.fireHiddenBladeConsumed(player, target, true, 20, 0.4F, 0.1F);
		SummyEnchantmentScriptHooks.fireMeleeSettled(
				"selftest", player, target, weapon, player.getDamageSources().playerAttack(player),
				10.0F, 12.0F, true, true, 1.0F, 2.0F, 0.5F, 0.25F, false, false, false);
		SummyEnchantmentScriptHooks.fireProjectileSettled(
				"selftest", player, target, target, weapon, player.getDamageSources().playerAttack(player),
				8.0F, 10.0F, true, false, 1.25F, 0.5F, 1.0F, false);
		SummyEnchantmentScriptHooks.fireElectricArcSettled(
				1L, 1, 2, 1, player, target, weapon, player.getDamageSources().playerAttack(player),
				12.0F, 9.6F, true, 0.5F, 1.0F);
		SummyEnchantmentScriptHooks.fireElectricArcFinished(1L, player, weapon, 1, 2, "no_target");
		log("KubeJS 事件桥已触发");
		target.discard();
	}

	private static ZombieEntity spawnTarget(ServerPlayerEntity player, float maxHealth, float health) {
		ServerWorld world = player.getServerWorld();
		ZombieEntity zombie = net.minecraft.entity.EntityType.ZOMBIE.create(world);
		if (zombie == null) {
			throw new IllegalStateException("无法创建测试僵尸");
		}
		zombie.setPosition(player.getX() + 3.0D, player.getY(), player.getZ());
		zombie.setAiDisabled(true);
		zombie.setPersistent();
		zombie.setInvulnerable(false);
		zombie.addCommandTag(TEST_TAG);
		zombie.getAttributeInstance(EntityAttributes.GENERIC_MAX_HEALTH).setBaseValue(maxHealth);
		zombie.getAttributeInstance(EntityAttributes.GENERIC_ARMOR).setBaseValue(0.0D);
		zombie.getAttributeInstance(EntityAttributes.GENERIC_ARMOR_TOUGHNESS).setBaseValue(0.0D);
		zombie.setHealth(health);
		zombie.setVelocity(Vec3d.ZERO);
		zombie.timeUntilRegen = 0;
		zombie.addStatusEffect(new StatusEffectInstance(
				StatusEffects.FIRE_RESISTANCE, 1200, 0, false, false, false));
		// 与 Forge 自检保持一致：SE 会跳过实体首次 tick，先模拟完成首 tick 再断言装备附魔。
		zombie.age = 1;
		world.spawnEntity(zombie);
		return zombie;
	}

	private static boolean areMutuallyIncompatible(EnchantmentRef first, EnchantmentRef second) {
		return first.entry() != null && second.entry() != null
				&& !compatible(first, second) && !compatible(second, first);
	}

	private static boolean compatible(EnchantmentRef first, EnchantmentRef second) {
		RegistryEntry<Enchantment> firstEntry = first.entry();
		RegistryEntry<Enchantment> secondEntry = second.entry();
		return firstEntry == null || secondEntry == null
				|| EnchantmentHelper.isCompatible(List.of(firstEntry), secondEntry);
	}

	private static ItemStack enchanted(Item item, EnchantmentRef enchantment, int level) {
		return enchanted(item, enchantment.entry(), level);
	}

	private static ItemStack enchanted(Item item, RegistryEntry<Enchantment> enchantment, int level) {
		ItemStack stack = new ItemStack(item);
		if (enchantment != null) {
			stack.addEnchantment(enchantment, level);
		}
		return stack;
	}

	private static ItemStack damaged(
			Item item, EnchantmentRef enchantment, int level, int damage) {
		return damaged(item, enchantment.entry(), level, damage);
	}

	private static ItemStack damaged(
			Item item, RegistryEntry<Enchantment> enchantment, int level, int damage) {
		ItemStack stack = enchanted(item, enchantment, level);
		stack.setDamage(Math.min(damage, stack.getMaxDamage() - 1));
		return stack;
	}

	private static RegistryEntry<Enchantment> external(
			ServerPlayerEntity player, String namespace, String path) {
		Registry<Enchantment> registry = player.getServerWorld().getRegistryManager()
				.get(RegistryKeys.ENCHANTMENT);
		RegistryKey<Enchantment> key = RegistryKey.of(
				RegistryKeys.ENCHANTMENT, Identifier.of(namespace, path));
		return registry.getEntry(key).orElse(null);
	}

	private static boolean isLoaded(String modId) {
		return FabricLoader.getInstance().isModLoaded(modId);
	}

	private static void check(String label, boolean ok, String detail) {
		checks++;
		if (!ok) {
			FAILURES.add(label + "：" + detail);
		}
		log((ok ? "OK  " : "FAIL") + " " + label + "：" + detail);
	}

	private static void finish(String reason) {
		if (finished) {
			return;
		}
		finished = true;
		log("===== " + reason + "：检查 " + checks + " 项，失败 " + FAILURES.size() + " 项 =====");
		for (String failure : FAILURES) {
			log("FAILED：" + failure);
		}
		MinecraftClient.getInstance().execute(() -> MinecraftClient.getInstance().stop());
	}

	private static void log(String message) {
		SummyEnchantment.LOGGER.info("[SE-DEVCHECK] {}", message);
	}
}
