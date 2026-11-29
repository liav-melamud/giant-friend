package com.liav.giant;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * Something that goes on for a while (a ride, an event, a little game). One per player.
 * Whatever it builds or spawns is gone again when it ends.
 */
abstract class Activity {
	ServerPlayer p;
	GiantEntity g;
	ServerLevel l;
	Vec3 start;
	Direction ahead, right;
	int ticks;
	/** Seconds after which it ends by itself. */
	int seconds = 120;
	/** How far you may wander before it ends. */
	double range = 60;
	/** What was there before; put back at the end. */
	final Map<BlockPos, BlockState> before = new LinkedHashMap<>();
	/** Creatures made for it; thrown away at the end. */
	final List<Entity> spawned = new ArrayList<>();
	private boolean ended;

	/** Return a reason (to say) if it can't start now. */
	abstract String begin();

	/** Return true when it is over. */
	abstract boolean tick();

	/** Called once when it ends, before things are put back. */
	void end() {}

	boolean useBlock(BlockPos pos) { return false; }

	boolean useEntity(Entity e) { return false; }

	/** A chat message while this goes on; true if it was meant for it. */
	boolean said(String t) { return false; }

	/** Blocks of yours that you may break (the mess you have to tidy). */
	boolean breakable(BlockPos pos) { return false; }

	BlockPos at(int f, int r, int y) {
		return BlockPos.containing(start).relative(ahead, f).relative(right, r).above(y);
	}

	/** Only into air, plants and water, so nothing of yours is ever replaced. */
	boolean put(BlockPos pos, BlockState state) {
		BlockState old = l.getBlockState(pos);
		if (!before.containsKey(pos) && (!old.canBeReplaced() || GardenLock.protects(p, pos))) return false;
		before.putIfAbsent(pos.immutable(), old);
		l.setBlock(pos, state, 2);
		return true;
	}

	boolean put(BlockPos pos, Block block) { return put(pos, block.defaultBlockState()); }

	<T extends Entity> T spawn(EntityType<T> type, Vec3 at) {
		T e = type.create(l, EntitySpawnReason.TRIGGERED);
		if (e == null) return null;
		e.snapTo(at.x, at.y, at.z, 0, 0);
		l.addFreshEntity(e);
		e.addTag(Extras.TWIN_TAG); // only after adding: thrown away if the world is closed in the middle
		spawned.add(e);
		return e;
	}

	void sound(SoundEvent s, float pitch) {
		l.playSound(null, p.getX(), p.getY(), p.getZ(), s, SoundSource.PLAYERS, 1f, pitch);
	}

	void line(String s) { p.sendOverlayMessage(Component.literal(s)); }

	void give(ItemStack s) {
		if (!p.getInventory().add(s)) p.spawnAtLocation(l, s);
	}

	private void finish() {
		if (ended) return;
		ended = true;
		end();
		List<BlockPos> back = new ArrayList<>(before.keySet());
		for (int i = back.size() - 1; i >= 0; i--) l.setBlock(back.get(i), before.get(back.get(i)), 2);
		before.clear();
		spawned.forEach(Entity::discard);
		spawned.clear();
	}

	// ---------- the ones running now ----------

	private static final Map<UUID, Activity> running = new HashMap<>();

	static Activity of(ServerPlayer p) { return running.get(p.getUUID()); }

	static void start(GiantEntity g, ServerPlayer p, Activity a) {
		stop(p);
		a.p = p;
		a.g = g;
		a.l = p.level();
		a.start = p.position();
		a.ahead = p.getDirection();
		a.right = a.ahead.getClockWise();
		p.stopRiding();
		g.orderStay();
		String problem = a.begin();
		if (problem != null) {
			a.finish();
			g.say(problem);
		} else running.put(p.getUUID(), a);
	}

	static boolean stop(ServerPlayer p) {
		Activity old = running.remove(p.getUUID());
		if (old != null) old.finish();
		return old != null;
	}

	/** Stop words and whatever the running activity understands. */
	static boolean chat(ServerPlayer p, String t) {
		Activity a = of(p);
		if (a == null) return false;
		if (t.contains("תעצרי את הפעילות") || t.contains("תפסיקי את הפעילות") || t.contains("stop the activity")) {
			stop(p);
			a.g.say("בסדר, הפסקתי 🙂");
			return true;
		}
		return a.said(t);
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			for (UUID id : new ArrayList<>(running.keySet())) {
				Activity a = running.get(id);
				if (a == null) continue;
				ServerPlayer now = server.getPlayerList().getPlayer(id);
				a.ticks++;
				boolean gone = now != a.p || !a.p.isAlive() || a.p.level() != a.l || a.g.isRemoved()
						|| a.p.position().distanceTo(a.start) > a.range || a.ticks > 20 * a.seconds;
				if (gone || a.tick()) {
					a.finish();
					running.remove(id, a);
				}
			}
		});
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			running.values().forEach(Activity::finish);
			running.clear();
		});
		PlayerBlockBreakEvents.BEFORE.register((level, player, pos, state, blockEntity) ->
				running.values().stream().noneMatch(a -> a.before.containsKey(pos) && !a.breakable(pos)));
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
			if (hand != InteractionHand.MAIN_HAND || level.isClientSide() || !(player instanceof ServerPlayer sp)) return InteractionResult.PASS;
			Activity a = of(sp);
			return a != null && a.useBlock(hit.getBlockPos()) ? InteractionResult.SUCCESS : InteractionResult.PASS;
		});
		UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
			if (hand != InteractionHand.MAIN_HAND || level.isClientSide() || !(player instanceof ServerPlayer sp)) return InteractionResult.PASS;
			Activity a = of(sp);
			return a != null && a.useEntity(entity) ? InteractionResult.SUCCESS : InteractionResult.PASS;
		});
	}
}
