package com.liav.giant;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * What changes when sizes change: a big you jumps higher and reaches further, a size-100 you
 * breaks things by walking, and standing under her feet gets you squashed (never to death).
 */
final class BigAndSmall {
	private BigAndSmall() {}

	private static final Identifier BOOST = Identifier.fromNamespaceAndPath(GiantFriendMod.MOD_ID, "size_boost");
	static final double SMASH_SIZE = 99.5;
	private static final int PAMPER_TICKS = 20 * 60 * 5;
	private static final Identifier LOST_HEARTS = Identifier.fromNamespaceAndPath(GiantFriendMod.MOD_ID, "lost_hearts");

	private static final Map<UUID, Vec3> lastPos = new HashMap<>();
	private static final Map<UUID, Long> pampered = new HashMap<>();
	/** Maximum health that is still missing, given back a heart at a time after the 5 minutes. */
	private static final Map<UUID, Double> missing = new HashMap<>();

	static void tick(MinecraftServer server) {
		long now = server.overworld().getGameTime();
		for (ServerPlayer p : server.getPlayerList().getPlayers()) {
			if (!p.isAlive()) {
				pampered.remove(p.getUUID()); // died anyway (the void...) - the new you starts with all the hearts
				missing.remove(p.getUUID());
				continue;
			}
			if (now % 40 == 0) giveHeartsBack(p);
			if (p.isSpectator()) continue;
			double scale = p.getScale();
			if (now % 10 == 0) boosts(p, scale);
			if (now % 4 == 0) smash(p, scale);
			if (now % 20 == 0) {
				squash(p, now);
				pamper(p, now);
			}
		}
	}

	// ---------- the bigger you are, the higher you jump (about as many blocks as your size) ----------

	private static void boosts(ServerPlayer p, double scale) {
		double jump = 0, fall = 0, reach = 0, blockReach = 0;
		if (scale > 1.01) {
			double height = 1.25 + (scale - 1); // size 10 = about 10 blocks, size 100 = about 100
			jump = jumpSpeed(height) - 0.42;
			fall = height + 4;                  // and landing doesn't hurt
			reach = (scale - 1) * 2;            // so you can still point at her and click
			blockReach = (scale - 1) * 3;       // the ground is far below - still easy to break and place
		}
		set(p, Attributes.JUMP_STRENGTH, jump);
		set(p, Attributes.SAFE_FALL_DISTANCE, fall);
		set(p, Attributes.ENTITY_INTERACTION_RANGE, reach);
		set(p, Attributes.BLOCK_INTERACTION_RANGE, blockReach);
	}

	/** The jump speed that reaches this height with Minecraft's gravity. */
	static double jumpSpeed(double height) {
		double low = 0.42, high = 20;
		for (int i = 0; i < 40; i++) {
			double mid = (low + high) / 2, y = 0;
			for (double v = mid; v > 0; v = (v - 0.08) * 0.98) y += v;
			if (y < height) low = mid; else high = mid;
		}
		return low;
	}

	private static void set(ServerPlayer p, Holder<Attribute> attribute, double add) {
		var a = p.getAttribute(attribute);
		if (a == null) return;
		var old = a.getModifier(BOOST);
		if (add <= 0) {
			if (old != null) a.removeModifier(BOOST);
		} else if (old == null || Math.abs(old.amount() - add) > 1e-6) {
			a.addOrUpdateTransientModifier(new AttributeModifier(BOOST, add, AttributeModifier.Operation.ADD_VALUE));
		}
	}

	// ---------- the bigger you are, the more blocks come out with one hit ----------

	/** The side of the square you break: 1 block, then 2x2, 3x3... up to 6x6 at size 100. */
	static int breakWidth(double scale) {
		return scale >= SMASH_SIZE ? 6 : scale >= 50 ? 5 : scale >= 25 ? 4 : scale >= 10 ? 3 : scale >= 3 ? 2 : 1;
	}

	/** Which side of the block each player is hitting (the square lies flat on that side). */
	private static final Map<UUID, Direction> hitSide = new HashMap<>();
	private static boolean breakingSquare;

	static void registerBigBreak() {
		PlayerBlockBreakEvents.BEFORE.register((level, player, pos, state, blockEntity) -> {
			if (!breakingSquare && player instanceof ServerPlayer p && breakWidth(p.getScale()) > 1) {
				HitResult hit = p.pick(p.blockInteractionRange() + 2, 1f, false);
				hitSide.put(p.getUUID(), hit instanceof BlockHitResult b && b.getBlockPos().equals(pos) ? b.getDirection() : Direction.UP);
			}
			return true;
		});
		PlayerBlockBreakEvents.AFTER.register((level, player, pos, state, blockEntity) -> {
			if (breakingSquare || !(player instanceof ServerPlayer p)) return;
			Direction side = hitSide.remove(p.getUUID());
			// sneaking = just one block, for careful work
			if (side == null || p.isShiftKeyDown()) return;
			breakSquare(p, pos.immutable(), side.getAxis(), breakWidth(p.getScale()));
		});
	}

	private static void breakSquare(ServerPlayer p, BlockPos middle, Direction.Axis axis, int width) {
		ServerLevel level = p.level();
		int from = -(width - 1) / 2;
		breakingSquare = true;
		try {
			for (int a = from; a < from + width; a++)
				for (int b = from; b < from + width; b++) {
					BlockPos pos = axis == Direction.Axis.Y ? middle.offset(a, 0, b)
							: axis == Direction.Axis.X ? middle.offset(0, a, b) : middle.offset(a, b, 0);
					if (pos.equals(middle)) continue;
					BlockState st = level.getBlockState(pos);
					float hard = st.getDestroySpeed(level, pos);
					// never bedrock / obsidian / water, chests and other things that hold your stuff
					if (st.isAir() || hard < 0 || hard >= 50 || st.hasBlockEntity() || GardenLock.protects(p, pos)) continue;
					p.gameMode.destroyBlock(pos); // drops and tool wear like a normal break
				}
		} finally {
			breakingSquare = false;
		}
	}

	// ---------- size 100: things break when you just walk into them ----------

	private static void smash(ServerPlayer p, double scale) {
		if (scale < SMASH_SIZE || p.isPassenger() || p.getAbilities().flying || p.entityTags().contains(BodyTrip.INSIDE)) {
			lastPos.remove(p.getUUID());
			return;
		}
		Vec3 now = p.position(), before = lastPos.put(p.getUUID(), now);
		if (before == null) return;
		double moved = Math.hypot(now.x - before.x, now.z - before.z);
		if (moved < 0.2 || moved > 12) return; // standing still, or teleported
		ServerLevel level = p.level();
		BlockPos feet = BlockPos.containing(now.x, now.y + 0.01, now.z);
		int broken = 0;
		// only what's at your feet and above - the ground you walk on stays
		for (BlockPos pos : BlockPos.betweenClosed(feet.offset(-5, 0, -5), feet.offset(5, 12, 5))) {
			BlockState st = level.getBlockState(pos);
			if (st.isAir()) continue;
			float hard = st.getDestroySpeed(level, pos);
			// not bedrock / obsidian / water, and never chests and other things that hold your stuff
			if (hard < 0 || hard >= 50 || st.hasBlockEntity() || GardenLock.protects(p, pos)) continue;
			level.setBlock(pos, Blocks.AIR.defaultBlockState(), 2);
			broken++;
		}
		if (broken > 0) {
			level.sendParticles(ParticleTypes.POOF, now.x, now.y + 2, now.z, 25, 3, 2, 3, 0.05);
			level.playSound(null, now.x, now.y, now.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.PLAYERS, 0.7f, 0.6f);
		}
	}

	/** Your hearts are still missing after a squash. */
	static boolean weak(ServerPlayer p) {
		return pampered.containsKey(p.getUUID()) || missing.containsKey(p.getUUID());
	}

	/** You asked her for endless hearts - then nothing can squash you either. */
	private static boolean endless(ServerPlayer p) {
		MobEffectInstance r = p.getEffect(MobEffects.RESISTANCE);
		return r != null && r.isInfiniteDuration() && r.getAmplifier() >= 4;
	}

	// ---------- under her feet: squashed! down to half a heart, never lower ----------

	private static void squash(ServerPlayer p, long now) {
		if (p.isCreative() || p.isPassenger() || endless(p) || pampered.containsKey(p.getUUID()) || p.entityTags().contains(BodyTrip.INSIDE)) return;
		for (GiantEntity g : p.level().getEntitiesOfClass(GiantEntity.class, p.getBoundingBox().inflate(40))) {
			if (g.bossPlayer() != p || !g.canSquash() || g.ratioTo(p) < 5 || g.isStandingOnTop(p, 0.3)) continue;
			double up = p.getY() - g.getY();
			if (Math.hypot(p.getX() - g.getX(), p.getZ() - g.getZ()) > g.getBbWidth() / 2 || up < -3 || up > Math.max(2, g.getBbHeight() * 0.08))
				continue;
			if (p.getHealth() > 1) {
				p.setHealth(Math.max(1, p.getHealth() - 2)); // one heart each second
				p.connection.send(new net.minecraft.network.protocol.game.ClientboundHurtAnimationPacket(p));
				p.level().playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.PLAYER_HURT, SoundSource.PLAYERS, 1f, 1f);
			}
			if (p.getHealth() <= 1) {
				g.say("אתה לא עושה כלום בלעדיי! 🥺 מעכשיו אני עושה בשבילך הכל");
				pampered.put(p.getUUID(), now + PAMPER_TICKS);
				takeHearts(p);
				g.orderHold(); // out from under her feet, into her hand
			}
			return;
		}
	}

	// ---------- all the hearts are gone: only half a heart, for 5 minutes ----------

	private static void takeHearts(ServerPlayer p) {
		var max = p.getAttribute(Attributes.MAX_HEALTH);
		if (max == null) return;
		max.removeModifier(LOST_HEARTS);
		missing.put(p.getUUID(), max.getValue() - 1);
		p.setAbsorptionAmount(0);
		applyLost(p, max.getValue() - 1);
		p.setHealth(1);
	}

	private static void applyLost(ServerPlayer p, double lost) {
		var max = p.getAttribute(Attributes.MAX_HEALTH);
		if (max == null) return;
		if (lost <= 0) max.removeModifier(LOST_HEARTS);
		else max.addOrUpdateTransientModifier(new AttributeModifier(LOST_HEARTS, -lost, AttributeModifier.Operation.ADD_VALUE));
	}

	/** Runs every 2 seconds. While pampered nothing comes back; afterwards one heart each time. */
	private static void giveHeartsBack(ServerPlayer p) {
		Double lost = missing.get(p.getUUID());
		if (lost == null) return;
		if (pampered.containsKey(p.getUUID())) {
			var max = p.getAttribute(Attributes.MAX_HEALTH);
			if (max != null && max.getModifier(LOST_HEARTS) == null) applyLost(p, lost); // you left and came back
			return;
		}
		double back = Math.min(2, lost);
		lost -= back;
		applyLost(p, lost);
		p.setHealth((float) Math.min(p.getMaxHealth(), p.getHealth() + back));
		if (lost <= 0) missing.remove(p.getUUID());
		else missing.put(p.getUUID(), lost);
	}

	// ---------- she does everything for you for 5 minutes ----------

	private static void pamper(ServerPlayer p, long now) {
		Long until = pampered.get(p.getUUID());
		if (until == null) return;
		GiantEntity g = GiantEntity.findNearest(p, 200);
		if (now >= until || now < until - PAMPER_TICKS) {
			pampered.remove(p.getUUID());
			if (g != null) g.say("טוב, עכשיו אתה יכול לבד 😊 אבל תיזהר מהרגליים שלי!");
			return;
		}
		// food and protection - all for free (the hearts stay gone until the 5 minutes are over)
		p.setAbsorptionAmount(0);
		effect(p, MobEffects.RESISTANCE, 4);
		effect(p, MobEffects.FIRE_RESISTANCE, 0);
		effect(p, MobEffects.WATER_BREATHING, 0);
		effect(p, MobEffects.SLOW_FALLING, 0);
		p.getFoodData().setFoodLevel(20);
		p.getFoodData().setSaturation(10);
		ServerLevel level = p.level();
		// she fights for you...
		if (g != null)
			for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(24),
					e -> e.isAlive() && e instanceof Enemy && !(e instanceof GiantEntity)))
				e.hurtServer(level, g.damageSources().mobAttack(g), 100f);
		// ...and collects things for you
		for (ItemEntity item : level.getEntitiesOfClass(ItemEntity.class, p.getBoundingBox().inflate(12), ItemEntity::isAlive))
			item.teleportTo(p.getX(), p.getY(), p.getZ());
	}

	private static void effect(ServerPlayer p, Holder<MobEffect> effect, int level) {
		p.addEffect(new MobEffectInstance(effect, 20 * 4, level, false, false, true));
	}
}
