package com.summy.enchantment.combat;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.EnderDragonPart;
import net.minecraft.world.damagesource.DamageSource;

import java.util.function.BooleanSupplier;

/** SE 额外攻击的受伤冷却处理。 */
public final class ExtraHit {
	private static final ThreadLocal<DragonHit> PENDING_PART = new ThreadLocal<>();
	private static final ThreadLocal<DragonHit> PENDING_PARENT = new ThreadLocal<>();

	private ExtraHit() {
	}

	public static LivingEntity livingTarget(Entity target) {
		if (target instanceof EnderDragonPart part) {
			return part.parentMob;
		}
		return target instanceof LivingEntity living ? living : null;
	}

	public static boolean land(Entity target, DamageSource source, float amount) {
		DragonHit dragonHit = forDragonPart(target, source, true);
		if (dragonHit != null) {
			dragonHit.run(() -> target.hurt(source, amount));
			return dragonHit.landed();
		}
		if (target instanceof LivingEntity living) {
			living.invulnerableTime = 0;
		}
		return target.hurt(source, amount);
	}

	public static DragonHit forDragonPart(Entity target, DamageSource source, boolean bypassCooldown) {
		return target instanceof EnderDragonPart part ? new DragonHit(part, source, bypassCooldown) : null;
	}

	public static DragonHit claimPart(EnderDragonPart part, DamageSource source) {
		DragonHit hit = PENDING_PART.get();
		if (hit != null && hit.part == part && hit.source == source) {
			PENDING_PART.remove();
			return hit;
		}
		return null;
	}

	public static DragonHit claimParent(LivingEntity target, DamageSource source) {
		if (!(target instanceof EnderDragon)) {
			return null;
		}
		DragonHit hit = PENDING_PARENT.get();
		if (hit != null && hit.part.parentMob == target && hit.source == source) {
			PENDING_PARENT.remove();
			return hit;
		}
		return null;
	}

	public static final class DragonHit {
		private final EnderDragonPart part;
		private final DamageSource source;
		private final boolean bypassCooldown;
		private boolean landed;
		private boolean lostHealth;

		private DragonHit(EnderDragonPart part, DamageSource source, boolean bypassCooldown) {
			this.part = part;
			this.source = source;
			this.bypassCooldown = bypassCooldown;
		}

		public boolean run(BooleanSupplier damage) {
			return runScoped(PENDING_PART, damage);
		}

		public boolean runParent(BooleanSupplier damage) {
			return runScoped(PENDING_PARENT, damage);
		}

		private boolean runScoped(ThreadLocal<DragonHit> pending, BooleanSupplier damage) {
			DragonHit previous = pending.get();
			pending.set(this);
			try {
				return damage.getAsBoolean();
			} finally {
				if (previous == null) {
					pending.remove();
				} else {
					pending.set(previous);
				}
			}
		}

		public boolean bypassesCooldown() {
			return this.bypassCooldown;
		}

		public boolean landed() {
			return this.landed;
		}

		public boolean lostHealth() {
			return this.lostHealth;
		}

		/** 父龙在其原版伤害结算中实际失去生命或吸收，才算这段附击落地。 */
		public void measureDamage(Runnable damage) {
			EnderDragon dragon = this.part.parentMob;
			float health = dragon.getHealth();
			float absorption = dragon.getAbsorptionAmount();
			damage.run();
			this.lostHealth = dragon.getHealth() < health;
			this.landed = this.lostHealth || dragon.getAbsorptionAmount() < absorption;
		}
	}
}
