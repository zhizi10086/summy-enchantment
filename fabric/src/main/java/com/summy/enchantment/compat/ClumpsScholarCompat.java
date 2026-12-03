package com.summy.enchantment.compat;

import com.mojang.logging.LogUtils;
import com.summy.enchantment.combat.EnchantmentEffects;
import net.minecraft.entity.player.PlayerEntity;
import net.fabricmc.loader.api.FabricLoader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;

import java.util.ArrayList;
import java.util.List;

public final class ClumpsScholarCompat {
	private static final String PICKUP_MIXIN = "com.blamejared.clumps.mixin.MixinExperienceOrb";
	private static final String PLAYER = runtimeClass("net.minecraft.class_1657");
	private static final String SERVER_PLAYER = runtimeClass("net.minecraft.class_3222");

	private static String runtimeClass(String intermediaryName) {
		return FabricLoader.getInstance().getMappingResolver()
				.mapClassName("intermediary", intermediaryName).replace('.', '/');
	}

	private ClumpsScholarCompat() {}

	static void patchPickup(ClassNode target) {
		if (!FabricLoader.getInstance().isModLoaded("clumps")) return;
		List<MethodInsnNode> grants = new ArrayList<>();
		for (var method : target.methods) {
			// Mixin 会重命名注入处理器。用其归属与签名定位，避免依赖生成的名称前缀。
			if (!method.name.endsWith("$playerTouch")
					|| !method.desc.equals("(L" + PLAYER + ";Lorg/spongepowered/asm/mixin/injection/callback/CallbackInfo;)V")
					|| !(isClumpsHandler(method.visibleAnnotations) || isClumpsHandler(method.invisibleAnnotations))) continue;
			for (var instruction : method.instructions) {
				if (instruction instanceof MethodInsnNode call && call.getOpcode() == Opcodes.INVOKEVIRTUAL
						&& (call.owner.equals(PLAYER) || call.owner.equals(SERVER_PLAYER)) && call.desc.equals("(I)V")
						&& (call.name.equals("addExperience") || call.name.equals("method_7255"))) {
					grants.add(call);
				}
			}
		}
		if (grants.size() != 1) {
			LogUtils.getLogger().warn("[Summy Enchantment] 跳过 Clumps 经验学者兼容：经验发放位置匹配数为 {}", grants.size());
			return;
		}
		var grant = grants.get(0);
		// 只包住修补后的最终经验发放，不改变 Clumps 的合并、修补或其他来源。
		grant.setOpcode(Opcodes.INVOKESTATIC);
		grant.owner = "com/summy/enchantment/compat/ClumpsScholarCompat";
		grant.name = "grantExperience";
		grant.desc = "(L" + PLAYER + ";I)V";
	}

	private static boolean isClumpsHandler(List<AnnotationNode> annotations) {
		if (annotations == null) return false;
		for (var note : annotations) {
			if (!note.desc.equals("Lorg/spongepowered/asm/mixin/transformer/meta/MixinMerged;") || note.values == null) continue;
			for (int i = 0; i < note.values.size(); i += 2) {
				if ("mixin".equals(note.values.get(i))) return PICKUP_MIXIN.equals(note.values.get(i + 1));
			}
		}
		return false;
	}

	public static void grantExperience(PlayerEntity player, int amount) {
		player.addExperience(EnchantmentEffects.scholarBonus(player, amount));
	}
}
