package com.summy.enchantment.network;

import com.summy.enchantment.SummyEnchantment;
import com.summy.enchantment.config.CustomParticle;
import com.summy.enchantment.config.ArrowParticleStyle;
import com.summy.enchantment.particle.ArrowParticleCarrier;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.network.Connection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkHooks;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.player.PlayerEvent;

/** 独立可选的自定义粒子通道，服务端只转发描述文本。 */
public final class CustomParticleSync {
	private static final ResourceLocation CHANNEL_ID = new ResourceLocation(SummyEnchantment.MOD_ID, "custom_particles");
	private static final String PROTOCOL = "1";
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

	public static final SimpleChannel CHANNEL = NetworkRegistry.ChannelBuilder
			.named(CHANNEL_ID)
			.networkProtocolVersion(() -> PROTOCOL)
			.clientAcceptedVersions(NetworkRegistry.acceptMissingOr(PROTOCOL))
			.serverAcceptedVersions(NetworkRegistry.acceptMissingOr(PROTOCOL)).simpleChannel();

	public static void registerServer() {
		CHANNEL.messageBuilder(Preferences.class, 0, NetworkDirection.PLAY_TO_SERVER)
				.encoder(Preferences::write).decoder(Preferences::read).consumerMainThread((payload, context) -> {
					ServerPlayer player = context.get().getSender();
					if (player != null) ParticlePreferences.setCustom(player.getUUID(), payload.preference());
				}).add();
		CHANNEL.messageBuilder(Arrow.class, 1, NetworkDirection.PLAY_TO_CLIENT)
				.encoder(Arrow::write).decoder(Arrow::read)
				.consumerMainThread((payload, context) -> arrowReceiver.accept(payload)).add();
		CHANNEL.messageBuilder(Burst.class, 2, NetworkDirection.PLAY_TO_CLIENT)
				.encoder(Burst::write).decoder(Burst::read)
				.consumerMainThread((payload, context) -> burstReceiver.accept(payload)).add();
		MinecraftForge.EVENT_BUS.addListener(CustomParticleSync::onStartTracking);
	}
	private static void onStartTracking(PlayerEvent.StartTracking event) {
		if (event.getEntity() instanceof ServerPlayer player && event.getTarget() instanceof AbstractArrow arrow) {
			sendArrow(player, arrow);
		}
	}
	public static boolean sendPreference(Connection connection, Preferences preference) {
		if (!supports(connection)) return false;
		CHANNEL.sendToServer(preference);
		return true;
	}
	private static boolean supports(Connection connection) {
		// 单人世界两端共用同一份模组。远程连接只认可登录时声明的 Forge 协议。
		if (connection.isMemoryConnection()) return true;
		var handshake = NetworkHooks.getConnectionData(connection);
		return handshake != null && PROTOCOL.equals(handshake.getChannels().get(CHANNEL_ID));
	}
	private static void send(ServerPlayer player, Arrow payload) { CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), payload); }
	private static void send(ServerPlayer player, Burst payload) { CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), payload); }

	public static void receiveArrow(Arrow payload) { arrowReceiver.accept(payload); }
	public static void receiveBurst(Burst payload) { burstReceiver.accept(payload); }

	public static void sendArrow(ServerPlayer viewer, AbstractArrow arrow) {
		if (arrow instanceof ArrowParticleCarrier carrier && supports(viewer.connection.connection)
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
		if (!supports(viewer.connection.connection)) return false;
		send(viewer, new Burst(particle, fallback, x, y, z, count, spreadX, spreadY, spreadZ, speed));
		return true;
	}

	public record Preferences(ParticlePreferences.CustomPreference preference) {
		public static void write(Preferences value, FriendlyByteBuf buffer) {
			buffer.writeVarInt(value.preference().mask());
			for (CustomParticle particle : value.preference().particles()) {
				writeParticle(buffer, particle);
			}
		}
		public static Preferences read(FriendlyByteBuf buffer) {
			int mask = buffer.readVarInt();
			List<CustomParticle> particles = List.of(
					readParticle(buffer), readParticle(buffer), readParticle(buffer),
					readParticle(buffer), readParticle(buffer));
			return new Preferences(new ParticlePreferences.CustomPreference(mask, particles));
		}
	}

	public record Arrow(int entityId, UUID uuid, CustomParticle particle) {
		public static void write(Arrow value, FriendlyByteBuf buffer) {
			buffer.writeVarInt(value.entityId());
			buffer.writeUUID(value.uuid());
			writeParticle(buffer, value.particle());
		}
		public static Arrow read(FriendlyByteBuf buffer) {
			int entityId = buffer.readVarInt();
			UUID uuid = buffer.readUUID();
			CustomParticle particle = readParticle(buffer);
			return new Arrow(entityId, uuid, particle);
		}
	}

	public record Burst(CustomParticle particle, int fallback, double x, double y, double z,
			int count, double spreadX, double spreadY, double spreadZ, double speed) {
		public static void write(Burst value, FriendlyByteBuf buffer) {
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
		public static Burst read(FriendlyByteBuf buffer) {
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

	private static void writeParticle(FriendlyByteBuf buffer, CustomParticle particle) {
		buffer.writeUtf(particle.id(), CustomParticle.MAX_ID_LENGTH);
		buffer.writeUtf(particle.parameters(), CustomParticle.MAX_PARAMETERS_LENGTH);
	}

	private static CustomParticle readParticle(FriendlyByteBuf buffer) {
		String id = buffer.readUtf(CustomParticle.MAX_ID_LENGTH);
		String parameters = buffer.readUtf(CustomParticle.MAX_PARAMETERS_LENGTH);
		return new CustomParticle(id, parameters);
	}
}
