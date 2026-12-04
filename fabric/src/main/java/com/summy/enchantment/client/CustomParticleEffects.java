package com.summy.enchantment.client;

import com.mojang.brigadier.StringReader;
import net.minecraft.util.Language;
import net.minecraft.client.resource.language.I18n;
import com.summy.enchantment.config.CustomParticle;
import com.summy.enchantment.config.SummyEnchantmentConfig;
import com.summy.enchantment.config.SummyEnchantmentConfig.Option;
import com.summy.enchantment.network.CustomParticleSync;
import com.summy.enchantment.mixin.ParticleFactoryInvoker;
import com.summy.enchantment.mixin.ParticleSpriteAccessor;
import com.summy.enchantment.network.ParticlePreferences;
import com.summy.enchantment.particle.ArrowParticleCarrier;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.MinecraftClient;
import net.minecraft.command.CommandRegistryAccess;
import net.minecraft.command.argument.ParticleEffectArgumentType;
import net.minecraft.particle.ParticleEffect;
import net.minecraft.client.texture.MissingSprite;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.registry.Registries;
import net.minecraft.registry.DynamicRegistryManager;
import net.minecraft.resource.featuretoggle.FeatureFlags;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;

/** 客户端使用原版语法解析粒子，缓存解析结果并在生成失败时回退。 */
public final class CustomParticleEffects {
	private record Parsed(ParticleEffect particle, String error) {}
	private record Pending(CustomParticleSync.Arrow arrow, long expires) {}
	private static final int MAX_PARSED = 128;
	private static final int MAX_PENDING = 1024;
	private static final Map<CustomParticle, Parsed> PARSED = new LinkedHashMap<>();
	private static final Map<Integer, Pending> PENDING = new LinkedHashMap<>();
	private static Object currentWorld;
	private static Language currentLanguage;
	private static long ticks;
	private static long fallbacks;

	private CustomParticleEffects() {}

	public static void initialize() {
		CustomParticleSync.setClientHandlers(CustomParticleEffects::receiveArrow, CustomParticleEffects::spawnBurst);
		ClientPlayNetworking.registerGlobalReceiver(CustomParticleSync.ARROW, (client, handler, buffer, sender) -> {
			var payload = CustomParticleSync.Arrow.read(buffer);
			client.execute(() -> CustomParticleSync.receiveArrow(payload));
		});
		ClientPlayNetworking.registerGlobalReceiver(CustomParticleSync.BURST, (client, handler, buffer, sender) -> {
			var payload = CustomParticleSync.Burst.read(buffer);
			client.execute(() -> CustomParticleSync.receiveBurst(payload));
		});
	}

	public static void clear() {
		PARSED.clear();
		PENDING.clear();
		currentWorld = null;
		currentLanguage = null;
		ticks = 0;
		fallbacks = 0;
	}

	private static void checkWorld() {
		Object world = MinecraftClient.getInstance().world;
		if (world != currentWorld) {
			PARSED.clear();
			PENDING.clear();
			currentWorld = world;
		}
		// 资源重载会替换语言实例，重新解析后提示才能跟随当前语言。
		Language language = Language.getInstance();
		if (language != currentLanguage) {
			PARSED.clear();
			currentLanguage = language;
		}
	}

	public static List<String> ids() {
		return Registries.PARTICLE_TYPE.getIds().stream().map(Object::toString).sorted().toList();
	}

	public static String validationError(CustomParticle description) {
		return parsed(description).error();
	}

	public static ParticleEffect resolve(CustomParticle description) {
		return parsed(description).particle();
	}

	public static long fallbackCount() { return fallbacks; }

	private static Parsed parsed(CustomParticle description) {
		checkWorld();
		if (description == null || description.isEmpty()) return new Parsed(null, I18n.translate("text.summy_enchantment.config.custom_error_empty"));
		var client = MinecraftClient.getInstance();
		Parsed cached = PARSED.get(description);
		if (cached != null) return cached;
		Parsed result;
		try {
			String command = description.id() + (description.parameters().isEmpty() ? "" : " ") + description.parameters();
			StringReader reader = new StringReader(command);
			var registries = client.world == null
					? DynamicRegistryManager.of(Registries.REGISTRIES) : client.world.getRegistryManager();
			var features = client.world == null
					? FeatureFlags.DEFAULT_ENABLED_FEATURES : client.world.getEnabledFeatures();
			var context = CommandRegistryAccess.of(registries, features);
			ParticleEffect effect = ParticleEffectArgumentType.particleEffect(context).parse(reader);
			reader.skipWhitespace();
			result = reader.canRead() ? new Parsed(null, I18n.translate("text.summy_enchantment.config.custom_error_trailing")) : new Parsed(effect, null);
		} catch (Exception exception) {
			result = new Parsed(null, I18n.translate("text.summy_enchantment.config.custom_error_parse", exception.getMessage()));
		}
		if (PARSED.size() >= MAX_PARSED) PARSED.remove(PARSED.keySet().iterator().next());
		PARSED.put(description, result);
		return result;
	}

	public static void tick() {
		checkWorld();
		++ticks;
		PENDING.values().removeIf(pending -> pending.expires() < ticks || applyArrow(pending.arrow()));
	}

	private static void receiveArrow(CustomParticleSync.Arrow arrow) {
		checkWorld();
		if (applyArrow(arrow)) return;
		if (PENDING.size() >= MAX_PENDING) PENDING.remove(PENDING.keySet().iterator().next());
		PENDING.put(arrow.entityId(), new Pending(arrow, ticks + 200));
	}

	private static boolean applyArrow(CustomParticleSync.Arrow arrow) {
		var world = MinecraftClient.getInstance().world;
		if (world == null) return false;
		var entity = world.getEntityById(arrow.entityId());
		if (entity == null || !entity.getUuid().equals(arrow.uuid())) return false;
		if (entity instanceof ArrowParticleCarrier carrier) carrier.summyEnchantment$setCustomParticle(arrow.particle());
		return true;
	}

	public static void sendPreference() {
		SummyEnchantmentConfig config = SummyEnchantmentConfig.get();
		int[] styles = {config.arrowParticle, config.meleeParticle, config.meleeSweepParticle, config.surpriseParticle, config.deathParticle};
		Option[] options = {Option.ARROW_PARTICLE, Option.MELEE_PARTICLE, Option.MELEE_SWEEP_PARTICLE, Option.SURPRISE_PARTICLE, Option.DEATH_PARTICLE};
		int mask = 0;
		List<CustomParticle> particles = new ArrayList<>();
		for (int i = 0; i < styles.length; ++i) {
			if (styles[i] == 13) mask |= 1 << i;
			particles.add(config.customParticle(options[i]));
		}
		var payload = new CustomParticleSync.Preferences(new ParticlePreferences.CustomPreference(mask, particles));
		if (ClientPlayNetworking.canSend(CustomParticleSync.PREFERENCES)) {
			var buffer = PacketByteBufs.create();
			CustomParticleSync.Preferences.write(payload, buffer);
			ClientPlayNetworking.send(CustomParticleSync.PREFERENCES, buffer);
		}
	}

	public static void spawnBurst(CustomParticleSync.Burst burst) {
		var world = MinecraftClient.getInstance().world;
		if (world == null) return;
		ParticleEffect effect = resolve(burst.particle());
		if (effect == null) {
			effect = fallback(burst.fallback());
			++fallbacks;
		}
		if (burst.count() == 0) {
			spawn(effect, burst.x(), burst.y(), burst.z(), burst.spreadX() * burst.speed(),
					burst.spreadY() * burst.speed(), burst.spreadZ() * burst.speed(), burst.fallback());
			return;
		}
		for (int i = 0; i < Math.min(4096, Math.max(0, burst.count())); ++i) {
			double x = burst.x() + world.random.nextGaussian() * burst.spreadX();
			double y = burst.y() + world.random.nextGaussian() * burst.spreadY();
			double z = burst.z() + world.random.nextGaussian() * burst.spreadZ();
			spawn(effect, x, y, z, world.random.nextGaussian() * burst.speed(),
					world.random.nextGaussian() * burst.speed(), world.random.nextGaussian() * burst.speed(), burst.fallback());
		}
	}

	private static ParticleEffect fallback(int channel) {
		return switch (channel) {
			case 1 -> ParticleTypes.SWEEP_ATTACK;
			case 2 -> ParticleTypes.FLAME;
			case 3 -> ParticleTypes.FIREWORK;
			default -> ParticleTypes.CRIT;
		};
	}

	public static void spawn(ParticleEffect effect, double x, double y, double z, double vx, double vy, double vz, int channel) {
		var engine = MinecraftClient.getInstance().particleManager;
		try {
			var particle = ((ParticleFactoryInvoker) engine).summyEnchantment$createUnqueuedParticle(effect, x, y, z, vx, vy, vz);
			// 图集在缺图时仍可返回粒子实例，只把贴图可用的实例加入渲染队列。
			var sprite = particle instanceof ParticleSpriteAccessor textured ? textured.summyEnchantment$getSprite() : null;
			if (particle != null && (sprite == null || !sprite.getContents().getId().equals(MissingSprite.getMissingSpriteId()))) {
				engine.addParticle(particle);
				return;
			}
		} catch (RuntimeException exception) {
			// 粒子工厂缺失或执行失败时，回退到当前通道的默认粒子。
		}
		++fallbacks;
		engine.addParticle(fallback(channel), x, y, z, vx, vy, vz);
	}
}
