package com.summy.enchantment.combat;

import net.minecraft.datafixer.DataFixTypes;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtList;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.world.PersistentState;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** 每个存档由主世界保存一份，所有维度使用同一游戏时钟。 */
final class SoulGraceState extends PersistentState {
	private static final String ID = "summy_enchantment_soul_grace";
	// 该版本原版读盘需要非空类型，命令存储的数据架构保留自定义 NBT。
	private static final Type<SoulGraceState> TYPE =
			new Type<>(SoulGraceState::new, SoulGraceState::load, DataFixTypes.SAVED_DATA_COMMAND_STORAGE);

	private record Timers(long cooldownUntil, long suppressionUntil) {
	}

	private final Map<UUID, Timers> timers = new HashMap<>();
	private long nextCleanup;

	static SoulGraceState get(ServerWorld overworld) {
		return overworld.getPersistentStateManager()
				.getOrCreate(TYPE, ID);
	}

	long remaining(UUID entity, long now) {
		Timers entry = timers.get(entity);
		return entry == null ? 0L : Math.max(0L, entry.cooldownUntil() - now);
	}

	boolean isSuppressed(UUID entity, long now) {
		Timers entry = timers.get(entity);
		return entry != null && now < entry.suppressionUntil();
	}

	void start(UUID entity, long now, long cooldownTicks) {
		if (now >= nextCleanup) {
			timers.values().removeIf(entry -> now >= entry.cooldownUntil() && now >= entry.suppressionUntil());
			nextCleanup = now + 1200L;
		}
		timers.put(entity, new Timers(now + cooldownTicks, now + 40L));
		markDirty();
	}

	void clear(UUID entity) {
		if (timers.remove(entity) != null) {
			markDirty();
		}
	}

	private static SoulGraceState load(NbtCompound tag, RegistryWrapper.WrapperLookup registries) {
		SoulGraceState result = new SoulGraceState();
		NbtList entries = tag.getList("timers", NbtElement.COMPOUND_TYPE);
		for (int i = 0; i < entries.size(); i++) {
			NbtCompound entry = entries.getCompound(i);
			if (entry.containsUuid("entity")) {
				result.timers.put(entry.getUuid("entity"),
						new Timers(entry.getLong("cooldown_until"), entry.getLong("suppression_until")));
			}
		}
		return result;
	}

	@Override
	public NbtCompound writeNbt(NbtCompound tag, RegistryWrapper.WrapperLookup registries) {
		NbtList entries = new NbtList();
		for (var entry : timers.entrySet()) {
			NbtCompound serialized = new NbtCompound();
			serialized.putUuid("entity", entry.getKey());
			serialized.putLong("cooldown_until", entry.getValue().cooldownUntil());
			serialized.putLong("suppression_until", entry.getValue().suppressionUntil());
			entries.add(serialized);
		}
		tag.put("timers", entries);
		return tag;
	}
}
