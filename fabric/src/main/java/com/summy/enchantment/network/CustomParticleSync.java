package com.summy.enchantment.network;

import com.summy.enchantment.SummyEnchantment;
import com.summy.enchantment.config.CustomParticle;
import com.summy.enchantment.config.ArrowParticleStyle;
import com.summy.enchantment.particle.ArrowParticleCarrier;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.EntityTrackingEvents;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.entity.projectile.PersistentProjectileEntity;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.util.Identifier;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.packet.CustomPayload;

/** 独立可选的自定义粒子通道，服务端只转发描述文本。 */
public final class CustomParticleSync {
	private static Consumer<Arrow> arrowReceiver = payload -> {};
	private static Consumer<Burst> burstReceiver = payload -> {};

	private CustomParticleSync() {}

	public static void setClientHandlers(Consumer<Arrow> arrows, Consumer<Burst> bursts) {
		arrowReceiver = arrows;
		burstReceiver = bursts;
	}

	public static int legacyStyle(int style, int fallback) {
		return style == ArrowParticleStyle.CUSTOM.index() ? fallback : style;
	}

	public static void registerPayloads() {
		PayloadTypeRegistry.playC2S().register(Preferences.ID, Preferences.CODEC);
		PayloadTypeRegistry.playS2C().register(Arrow.ID, Arrow.CODEC);
		PayloadTypeRegistry.playS2C().register(Burst.ID, Burst.CODEC);
	}
	public static void registerServer() {
		ServerPlayNetworking.registerGlobalReceiver(Preferences.ID, (payload, context) ->
				ParticlePreferences.setCustom(context.player().getUuid(), payload.preference()));
		EntityTrackingEvents.START_TRACKING.register((entity, player) -> {
			if (entity instanceof PersistentProjectileEntity arrow) {
				sendArrow(player, arrow);
			}
		});
	}
	private static boolean supports(ServerPlayerEntity player) { return ServerPlayNetworking.canSend(player, Burst.ID); }
	private static void send(ServerPlayerEntity player, Arrow payload) { ServerPlayNetworking.send(player, payload); }
	private static void send(ServerPlayerEntity player, Burst payload) { ServerPlayNetworking.send(player, payload); }

	public static void receiveArrow(Arrow payload) { arrowReceiver.accept(payload); }
	public static void receiveBurst(Burst payload) { burstReceiver.accept(payload); }

	public static void sendArrow(ServerPlayerEntity viewer, PersistentProjectileEntity arrow) {
		if (arrow instanceof ArrowParticleCarrier carrier && supports(viewer)
				&& carrier.summyEnchantment$getParticleStyle() == ArrowParticleStyle.CUSTOM.index()) {
			send(viewer, new Arrow(arrow.getId(), arrow.getUuid(), carrier.summyEnchantment$getCustomParticle()));
		}
	}

	public static void broadcastArrow(PersistentProjectileEntity arrow) {
		if (!arrow.getWorld().isClient) {
			for (ServerPlayerEntity player : PlayerLookup.tracking(arrow)) {
				sendArrow(player, arrow);
			}
		}
	}

	public static boolean sendBurst(ServerPlayerEntity viewer, CustomParticle particle, int fallback,
			double x, double y, double z, int count, double spreadX, double spreadY, double spreadZ, double speed) {
		if (!supports(viewer)) return false;
		send(viewer, new Burst(particle, fallback, x, y, z, count, spreadX, spreadY, spreadZ, speed));
		return true;
	}

	public record Preferences(ParticlePreferences.CustomPreference preference) implements CustomPayload {
		public static final Id<Preferences> ID = new Id<>(Identifier.of(SummyEnchantment.MOD_ID, "custom_particle_preferences"));
		public static final PacketCodec<RegistryByteBuf, Preferences> CODEC = PacketCodec.of(Preferences::write, Preferences::read);
		@Override public Id<? extends CustomPayload> getId() { return ID; }
		public static void write(Preferences value, RegistryByteBuf buffer) {
			buffer.writeVarInt(value.preference().mask());
			for (CustomParticle particle : value.preference().particles()) {
				writeParticle(buffer, particle);
			}
		}
		public static Preferences read(RegistryByteBuf buffer) {
			int mask = buffer.readVarInt();
			List<CustomParticle> particles = List.of(
					readParticle(buffer), readParticle(buffer), readParticle(buffer),
					readParticle(buffer), readParticle(buffer));
			return new Preferences(new ParticlePreferences.CustomPreference(mask, particles));
		}
	}

	public record Arrow(int entityId, UUID uuid, CustomParticle particle) implements CustomPayload {
		public static final Id<Arrow> ID = new Id<>(Identifier.of(SummyEnchantment.MOD_ID, "custom_particle_arrow"));
		public static final PacketCodec<RegistryByteBuf, Arrow> CODEC = PacketCodec.of(Arrow::write, Arrow::read);
		@Override public Id<? extends CustomPayload> getId() { return ID; }
		public static void write(Arrow value, RegistryByteBuf buffer) {
			buffer.writeVarInt(value.entityId());
			buffer.writeUuid(value.uuid());
			writeParticle(buffer, value.particle());
		}
		public static Arrow read(RegistryByteBuf buffer) {
			int entityId = buffer.readVarInt();
			UUID uuid = buffer.readUuid();
			CustomParticle particle = readParticle(buffer);
			return new Arrow(entityId, uuid, particle);
		}
	}

	public record Burst(CustomParticle particle, int fallback, double x, double y, double z,
			int count, double spreadX, double spreadY, double spreadZ, double speed) implements CustomPayload {
		public static final Id<Burst> ID = new Id<>(Identifier.of(SummyEnchantment.MOD_ID, "custom_particle_burst"));
		public static final PacketCodec<RegistryByteBuf, Burst> CODEC = PacketCodec.of(Burst::write, Burst::read);
		@Override public Id<? extends CustomPayload> getId() { return ID; }
		public static void write(Burst value, RegistryByteBuf buffer) {
			writeParticle(buffer, value.particle());
			buffer.writeVarInt(value.fallback());
			buffer.writeDouble(value.x());
			buffer.writeDouble(value.y());
			buffer.writeDouble(value.z());
			buffer.writeVarInt(value.count());
			buffer.writeDouble(value.spreadX());
			buffer.writeDouble(value.spreadY());
			buffer.writeDouble(value.spreadZ());
			buffer.writeDouble(value.speed());
		}
		public static Burst read(RegistryByteBuf buffer) {
			CustomParticle particle = readParticle(buffer);
			int fallback = buffer.readVarInt();
			double x = buffer.readDouble();
			double y = buffer.readDouble();
			double z = buffer.readDouble();
			int count = buffer.readVarInt();
			double spreadX = buffer.readDouble();
			double spreadY = buffer.readDouble();
			double spreadZ = buffer.readDouble();
			double speed = buffer.readDouble();
			return new Burst(particle, fallback, x, y, z, count, spreadX, spreadY, spreadZ, speed);
		}
	}

	private static void writeParticle(RegistryByteBuf buffer, CustomParticle particle) {
		buffer.writeString(particle.id(), CustomParticle.MAX_ID_LENGTH);
		buffer.writeString(particle.parameters(), CustomParticle.MAX_PARAMETERS_LENGTH);
	}

	private static CustomParticle readParticle(RegistryByteBuf buffer) {
		String id = buffer.readString(CustomParticle.MAX_ID_LENGTH);
		String parameters = buffer.readString(CustomParticle.MAX_PARAMETERS_LENGTH);
		return new CustomParticle(id, parameters);
	}
}
