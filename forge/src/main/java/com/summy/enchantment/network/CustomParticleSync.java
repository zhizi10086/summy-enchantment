package com.summy.enchantment.network;

import com.summy.enchantment.SummyEnchantment;
import com.summy.enchantment.config.CustomParticle;
import com.summy.enchantment.config.ArrowParticleStyle;
import com.summy.enchantment.particle.ArrowParticleCarrier;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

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

	public static void registerPayloadHandlers(RegisterPayloadHandlersEvent event) {
		var registrar = event.registrar("1").optional();
		registrar.playToServer(Preferences.TYPE, Preferences.CODEC, (payload, context) -> {
			if (context.player() instanceof ServerPlayer player) ParticlePreferences.setCustom(player.getUUID(), payload.preference());
		});
		registrar.playToClient(Arrow.TYPE, Arrow.CODEC, (payload, context) -> arrowReceiver.accept(payload));
		registrar.playToClient(Burst.TYPE, Burst.CODEC, (payload, context) -> burstReceiver.accept(payload));
	}
	public static void registerServer() { NeoForge.EVENT_BUS.addListener(CustomParticleSync::onStartTracking); }
	private static void onStartTracking(PlayerEvent.StartTracking event) {
		if (event.getEntity() instanceof ServerPlayer player && event.getTarget() instanceof AbstractArrow arrow) {
			sendArrow(player, arrow);
		}
	}
	private static boolean supports(ServerPlayer player) { return player.connection.hasChannel(Burst.TYPE); }
	private static void send(ServerPlayer player, Arrow payload) { PacketDistributor.sendToPlayer(player, payload); }
	private static void send(ServerPlayer player, Burst payload) { PacketDistributor.sendToPlayer(player, payload); }

	public static void receiveArrow(Arrow payload) { arrowReceiver.accept(payload); }
	public static void receiveBurst(Burst payload) { burstReceiver.accept(payload); }

	public static void sendArrow(ServerPlayer viewer, AbstractArrow arrow) {
		if (arrow instanceof ArrowParticleCarrier carrier && supports(viewer)
				&& carrier.summyEnchantment$getParticleStyle() == ArrowParticleStyle.CUSTOM.index()) {
			send(viewer, new Arrow(arrow.getId(), arrow.getUUID(), carrier.summyEnchantment$getCustomParticle()));
		}
	}

	public static void broadcastArrow(AbstractArrow arrow) {
		if (arrow.level() instanceof net.minecraft.server.level.ServerLevel level) {
			for (ServerPlayer player : level.players()) {
				sendArrow(player, arrow);
			}
		}
	}

	public static boolean sendBurst(ServerPlayer viewer, CustomParticle particle, int fallback,
			double x, double y, double z, int count, double spreadX, double spreadY, double spreadZ, double speed) {
		if (!supports(viewer)) return false;
		send(viewer, new Burst(particle, fallback, x, y, z, count, spreadX, spreadY, spreadZ, speed));
		return true;
	}

	public record Preferences(ParticlePreferences.CustomPreference preference) implements CustomPacketPayload {
		public static final Type<Preferences> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(SummyEnchantment.MOD_ID, "custom_particle_preferences"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Preferences> CODEC = StreamCodec.of((buffer, value) -> write(value, buffer), Preferences::read);
		@Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
		public static void write(Preferences value, RegistryFriendlyByteBuf buffer) {
			buffer.writeVarInt(value.preference().mask());
			for (CustomParticle particle : value.preference().particles()) {
				writeParticle(buffer, particle);
			}
		}
		public static Preferences read(RegistryFriendlyByteBuf buffer) {
			int mask = buffer.readVarInt();
			List<CustomParticle> particles = List.of(
					readParticle(buffer), readParticle(buffer), readParticle(buffer),
					readParticle(buffer), readParticle(buffer));
			return new Preferences(new ParticlePreferences.CustomPreference(mask, particles));
		}
	}

	public record Arrow(int entityId, UUID uuid, CustomParticle particle) implements CustomPacketPayload {
		public static final Type<Arrow> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(SummyEnchantment.MOD_ID, "custom_particle_arrow"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Arrow> CODEC = StreamCodec.of((buffer, value) -> write(value, buffer), Arrow::read);
		@Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
		public static void write(Arrow value, RegistryFriendlyByteBuf buffer) {
			buffer.writeVarInt(value.entityId());
			buffer.writeUUID(value.uuid());
			writeParticle(buffer, value.particle());
		}
		public static Arrow read(RegistryFriendlyByteBuf buffer) {
			int entityId = buffer.readVarInt();
			UUID uuid = buffer.readUUID();
			CustomParticle particle = readParticle(buffer);
			return new Arrow(entityId, uuid, particle);
		}
	}

	public record Burst(CustomParticle particle, int fallback, double x, double y, double z,
			int count, double spreadX, double spreadY, double spreadZ, double speed) implements CustomPacketPayload {
		public static final Type<Burst> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(SummyEnchantment.MOD_ID, "custom_particle_burst"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Burst> CODEC = StreamCodec.of((buffer, value) -> write(value, buffer), Burst::read);
		@Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
		public static void write(Burst value, RegistryFriendlyByteBuf buffer) {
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
		public static Burst read(RegistryFriendlyByteBuf buffer) {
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

	private static void writeParticle(RegistryFriendlyByteBuf buffer, CustomParticle particle) {
		buffer.writeUtf(particle.id(), CustomParticle.MAX_ID_LENGTH);
		buffer.writeUtf(particle.parameters(), CustomParticle.MAX_PARAMETERS_LENGTH);
	}

	private static CustomParticle readParticle(RegistryFriendlyByteBuf buffer) {
		String id = buffer.readUtf(CustomParticle.MAX_ID_LENGTH);
		String parameters = buffer.readUtf(CustomParticle.MAX_PARAMETERS_LENGTH);
		return new CustomParticle(id, parameters);
	}
}
