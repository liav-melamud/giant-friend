package com.liav.giant;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.mojang.math.Transformation;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/**
 * Rides you really sit in: a cart that flies along a path (roller coaster with hills and a loop, ferris wheel,
 * carousel). While riding, jump when you pass a star to catch it. The path depends only on the station block
 * and the way it faces, so rides keep working after closing the world.
 */
final class Rides {
	enum Type { COASTER, FERRIS, CAROUSEL }

	/** forward, right, up - relative to the station block. */
	private static final double[][] COASTER = {
			{0, 0, 1}, {6, 0, 1}, {14, 0, 9}, {22, 0, 17}, {27, 0, 17}, {33, 0, 6}, {38, 1, 2},
			{44, 2, 3}, {47, 3, 8}, {43, 4, 12}, {39, 5, 8}, {43, 6, 3}, {50, 7, 2},
			{58, 9, 4}, {64, 14, 9}, {60, 21, 12}, {50, 24, 10}, {40, 24, 5}, {30, 24, 4}, {20, 24, 9},
			{10, 22, 5}, {1, 18, 8}, {-8, 12, 6}, {-11, 5, 3}, {-7, 0, 1}};

	private static List<Vec3> local(Type t) {
		List<Vec3> out = new ArrayList<>();
		switch (t) {
			case COASTER -> {
				int n = COASTER.length;
				for (int i = 0; i < n; i++) {
					double[] p0 = COASTER[(i + n - 1) % n], p1 = COASTER[i], p2 = COASTER[(i + 1) % n], p3 = COASTER[(i + 2) % n];
					for (int k = 0; k < 12; k++) {
						double u = k / 12.0;
						double[] v = new double[3];
						for (int d = 0; d < 3; d++)
							v[d] = 0.5 * (2 * p1[d] + (p2[d] - p0[d]) * u + (2 * p0[d] - 5 * p1[d] + 4 * p2[d] - p3[d]) * u * u
									+ (3 * p1[d] - p0[d] - 3 * p2[d] + p3[d]) * u * u * u);
						out.add(new Vec3(v[0], v[1], Math.max(1, v[2])));
					}
				}
			}
			case FERRIS -> {
				for (int a = 0; a < 360; a += 3) out.add(new Vec3(Math.sin(Math.toRadians(a)) * 10, 0, 12 - Math.cos(Math.toRadians(a)) * 10));
			}
			case CAROUSEL -> {
				for (int a = 0; a < 360; a += 4) {
					double r = Math.toRadians(a);
					out.add(new Vec3(4 - Math.cos(r) * 4, Math.sin(r) * 4, 1.5 + 0.5 * Math.sin(r * 5)));
				}
			}
		}
		return out;
	}

	/** x = forward, y = right, z = up  ->  world. */
	static List<Vec3> path(BlockPos o, Direction f, Type t) {
		Direction r = f.getClockWise();
		List<Vec3> out = new ArrayList<>();
		for (Vec3 v : local(t))
			out.add(new Vec3(o.getX() + 0.5 + f.getStepX() * v.x + r.getStepX() * v.y, o.getY() + v.z,
					o.getZ() + 0.5 + f.getStepZ() * v.x + r.getStepZ() * v.y));
		return out;
	}

	// =============================== building ===============================

	private static boolean built(ServerLevel l, BlockPos o, Direction f, Type t) {
		List<Vec3> p = path(o, f, t);
		return l.getBlockState(BlockPos.containing(p.get(p.size() / 2).add(0, -1, 0))).is(ParkBlocks.TRACK);
	}

	/** The station block, the track and the scenery. */
	static void build(ServerLevel l, BlockPos o, Direction f, Type t) {
		Block station = t == Type.COASTER ? ParkBlocks.COASTER : t == Type.FERRIS ? ParkBlocks.FERRIS : ParkBlocks.CAROUSEL;
		List<Vec3> path = path(o, f, t);
		Set<BlockPos> track = new HashSet<>(), air = new HashSet<>();
		List<Vec3> fine = new ArrayList<>(); // close points, so the track has no holes on slopes
		for (int i = 0; i < path.size(); i++)
			for (int k = 0; k < 4; k++) fine.add(path.get(i).lerp(path.get((i + 1) % path.size()), k / 4.0));
		for (Vec3 v : fine) {
			BlockPos b = BlockPos.containing(v);
			track.add(b.below());
			for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) for (int dy = 0; dy <= 2; dy++) air.add(b.offset(dx, dy, dz));
		}
		air.removeAll(track);
		for (BlockPos b : air) if (!l.getBlockState(b).isAir() && !b.equals(o)) Builder.set(l, b, Blocks.AIR);
		for (BlockPos b : track) if (!b.equals(o)) Builder.set(l, b, ParkBlocks.TRACK);
		Direction r = f.getClockWise();
		Block[] rainbow = {Blocks.CONCRETE.red(), Blocks.CONCRETE.orange(), Blocks.CONCRETE.yellow(), Blocks.CONCRETE.lime(), Blocks.CONCRETE.lightBlue(), Blocks.CONCRETE.purple()};
		if (t == Type.COASTER) {
			// poles under the track
			for (int i = 0; i < path.size(); i += 10) {
				BlockPos top = BlockPos.containing(path.get(i)).below(2);
				for (int y = top.getY(); y > o.getY() - 12; y--) {
					BlockPos b = new BlockPos(top.getX(), y, top.getZ());
					if (air.contains(b) || track.contains(b) || b.equals(o) || !l.getBlockState(b).isAir()) break;
					Builder.set(l, b, Blocks.CONCRETE.white());
				}
			}
			// rainbow arches over the track and a glowing tunnel
			for (int i = 24; i < path.size(); i += 36) arch(l, path, i, rainbow[(i / 36) % rainbow.length], track, 3);
			for (int i = 17 * 12; i < 19 * 12; i++) arch(l, path, i, i % 6 == 0 ? Blocks.PEARLESCENT_FROGLIGHT : Blocks.STAINED_GLASS.magenta(), track, 2);
		} else if (t == Type.FERRIS) {
			BlockPos hub = o.relative(r, 2).above(12);
			for (int a = 0; a < 360; a += 3) {
				double rad = Math.toRadians(a);
				Builder.set(l, hub.relative(f, (int) Math.round(Math.sin(rad) * 10)).above((int) Math.round(-Math.cos(rad) * 10)), rainbow[(a / 60) % rainbow.length]);
				if (a % 45 == 0)
					for (int k = 1; k < 10; k++)
						Builder.set(l, hub.relative(f, (int) Math.round(Math.sin(rad) * k)).above((int) Math.round(-Math.cos(rad) * k)), Blocks.IRON_BARS);
			}
			Builder.set(l, hub, Blocks.SEA_LANTERN);
			for (int y = 1; y <= 12; y++) Builder.set(l, hub.below(y).relative(r, 1), Blocks.IRON_BLOCK);
			Builder.set(l, hub.relative(r, 1), Blocks.IRON_BLOCK);
		} else {
			BlockPos mid = o.relative(f, 4);
			for (int y = 0; y <= 5; y++) Builder.set(l, mid.above(y), Blocks.GOLD_BLOCK);
			for (int dx = -6; dx <= 6; dx++)
				for (int dz = -6; dz <= 6; dz++) {
					int d2 = dx * dx + dz * dz;
					if (d2 <= 36) Builder.set(l, mid.offset(dx, 6, dz), (Math.abs(dx) + Math.abs(dz)) % 2 == 0 ? Blocks.WOOL.red() : Blocks.WOOL.white());
					if (d2 <= 4) Builder.set(l, mid.offset(dx, 7, dz), Blocks.WOOL.pink());
				}
			Builder.set(l, mid.above(8), Blocks.SHROOMLIGHT);
		}
		Builder.set(l, o, station.defaultBlockState().setValue(ParkBlocks.Clickable.FACING, f));
	}

	private static void arch(ServerLevel l, List<Vec3> path, int i, Block b, Set<BlockPos> track, int half) {
		if (i >= path.size() - 1) return;
		Vec3 v = path.get(i), dir = path.get(i + 1).subtract(v);
		boolean alongX = Math.abs(dir.x) > Math.abs(dir.z);
		for (int s = -half; s <= half; s++)
			for (int y = -1; y <= 3; y++) {
				if (Math.abs(s) != half && y != 3) continue;
				BlockPos at = BlockPos.containing(v).offset(alongX ? 0 : s, y, alongX ? s : 0);
				boolean onPath = false;
				for (Vec3 q : path) if (q.distanceToSqr(Vec3.atCenterOf(at)) < 2.2) { onPath = true; break; }
				if (!onPath && !track.contains(at)) Builder.set(l, at, b);
			}
	}

	// =============================== riding ===============================

	private static final class Ride {
		UUID seat;
		ServerLevel level;
		BlockPos station;
		Type type;
		List<Vec3> path;
		double at, top;
		int lap, laps, ticks, stars, total, topIndex;
		double factor = 1, side;
		boolean custom;
		final List<Integer> starsAt = new ArrayList<>();
		final Set<Integer> taken = new HashSet<>();
		boolean jumpHeld;
	}

	private static final int START = 60;
	private static final Map<UUID, Ride> RIDES = new HashMap<>();

	private static final Map<UUID, Double> SPEEDS = new HashMap<>();

	static void speed(ServerPlayer p, double factor) { SPEEDS.put(p.getUUID(), factor); }

	/**
	 * Your own coaster: the track blocks you laid, starting next to the station. Follows them straight on when
	 * it can; if the end doesn't come back to the station, the cart rides there and back.
	 */
	static List<Vec3> trace(ServerLevel l, BlockPos station) {
		BlockPos here = null;
		for (var d : Direction.Plane.HORIZONTAL)
			for (int dy = -1; dy <= 1 && here == null; dy++)
				if (l.getBlockState(station.relative(d).above(dy)).is(ParkBlocks.TRACK)) here = station.relative(d).above(dy);
		List<BlockPos> way = new ArrayList<>();
		Set<BlockPos> seen = new HashSet<>();
		Vec3 dir = here == null ? Vec3.ZERO : Vec3.atLowerCornerOf(here.subtract(station));
		while (here != null && way.size() < 600) {
			way.add(here);
			seen.add(here);
			BlockPos next = null;
			double best = -1e9;
			for (int dx = -1; dx <= 1; dx++)
				for (int dy = -1; dy <= 1; dy++)
					for (int dz = -1; dz <= 1; dz++) {
						BlockPos n = here.offset(dx, dy, dz);
						if (seen.contains(n) || !l.getBlockState(n).is(ParkBlocks.TRACK)) continue;
						Vec3 step = new Vec3(dx, dy, dz);
						double score = step.normalize().dot(dir.lengthSqr() > 0 ? dir.normalize() : step.normalize()) * 2 - step.length();
						if (score > best) { best = score; next = n; }
					}
			if (next != null) dir = Vec3.atLowerCornerOf(next.subtract(here));
			here = next;
		}
		List<Vec3> out = new ArrayList<>();
		for (BlockPos b : way) out.add(Vec3.atBottomCenterOf(b).add(0, 1, 0));
		if (way.size() >= 3 && way.get(way.size() - 1).distSqr(station) > 6)
			for (int i = way.size() - 2; i > 0; i--) out.add(out.get(i));
		return out;
	}

	static void board(ServerLevel l, ServerPlayer p, BlockPos station, Direction f, Type t) {
		if (RIDES.containsKey(p.getUUID()) || GardenLock.locked(p) || p.entityTags().contains(BodyTrip.INSIDE)) return;
		List<Vec3> own = List.of();
		if (!built(l, station, f, t)) {
			if (t == Type.COASTER) own = trace(l, station); // track you laid yourself
			if (own.size() < 4) build(l, station, f, t);   // a lonely station builds its ride
		}
		Ride r = new Ride();
		r.level = l;
		r.station = station;
		r.type = t;
		r.custom = own.size() >= 4;
		r.path = r.custom ? own : path(station, f, t);
		r.factor = SPEEDS.getOrDefault(p.getUUID(), 1.0);
		// a friend who is already waiting on this station: ride next to them and leave together
		for (Ride other : RIDES.values())
			if (other.level == l && other.station.equals(station) && other.ticks < START) {
				r.side += 1.4;
				r.factor = other.factor;
				r.ticks = other.ticks;
			}
		r.laps = t == Type.COASTER ? 1 : t == Type.FERRIS ? 2 : 5;
		r.top = r.path.stream().mapToDouble(v -> v.y).max().orElse(0);
		for (int i = 0; i < r.path.size(); i++) if (r.path.get(i).y >= r.top - 0.3) { r.topIndex = i; break; }
		int n = t == Type.COASTER ? 10 : 4;
		n = Math.min(n, r.path.size() / 2);
		for (int i = 1; i <= n; i++) r.starsAt.add(i * r.path.size() / (n + 1));
		r.total = n * r.laps;

		var seat = EntityTypes.BLOCK_DISPLAY.create(l, EntitySpawnReason.TRIGGERED);
		if (seat == null) return;
		CompoundTag tag = new CompoundTag();
		tag.putInt("teleport_duration", 2);
		seat.load(TagValueInput.create(ProblemReporter.DISCARDING, l.registryAccess(), tag));
		seat.setBlockState(ParkBlocks.CART.defaultBlockState());
		seat.setTransformation(new Transformation(new Vector3f(-0.55f, -0.6f, -0.55f), null, new Vector3f(1.1f, 1.1f, 1.1f), null));
		Vec3 s = r.path.get(0);
		seat.snapTo(s.x, s.y, s.z, f.toYRot(), 0);
		l.addFreshEntity(seat);
		seat.addTag(Extras.TWIN_TAG); // never left behind after closing the world
		r.seat = seat.getUUID();
		p.stopRiding();
		p.teleportTo(s.x, s.y, s.z);
		p.startRiding(seat, true, true);
		RIDES.put(p.getUUID(), r);
		Progress.title(p, t == Type.COASTER ? "🎢 רכבת הרים!" : t == Type.FERRIS ? "🎡 גלגל ענק" : "🎠 קרוסלה", "יוצאים בעוד 3 שניות! רווח ליד כוכב = לתפוס ⭐");
	}

	static void tick(MinecraftServer server) {
		for (Iterator<Map.Entry<UUID, Ride>> it = RIDES.entrySet().iterator(); it.hasNext();) {
			var e = it.next();
			Ride r = e.getValue();
			ServerPlayer p = server.getPlayerList().getPlayer(e.getKey());
			var seat = r.level.getEntity(r.seat);
			if (p == null || seat == null || !p.isAlive() || p.level() != r.level || p.getVehicle() != seat) {
				if (seat != null) seat.discard();
				if (p != null && p.level() == r.level) land(p, r, false);
				it.remove();
				continue;
			}
			if (drive(p, r, (Display.BlockDisplay) seat)) {
				p.stopRiding();
				seat.discard();
				land(p, r, true);
				it.remove();
			}
		}
	}

	/** One tick of the ride. Returns true when it is over. */
	private static boolean drive(ServerPlayer p, Ride r, Display.BlockDisplay seat) {
		r.ticks++;
		int n = r.path.size();
		int i = (int) r.at % n;
		Vec3 here = r.path.get(i);
		double speed = switch (r.type) {
			case COASTER -> r.custom ? (r.path.get((i + 1) % n).y > here.y ? 0.3 : Math.min(1.0, 0.4 + (r.top - here.y) * 0.08))
					: i < r.topIndex ? 0.35 : i > n - 30 ? 0.35 : Math.min(1.35, 0.35 + Math.sqrt(Math.max(0, r.top - here.y)) * 0.25);
			case FERRIS -> 0.18;
			case CAROUSEL -> 0.3;
		};
		// move that many blocks along the path
		double left = r.ticks < START ? 0 : speed * r.factor;
		while (left > 0) {
			int a = (int) r.at % n;
			double len = Math.max(0.01, r.path.get(a).distanceTo(r.path.get((a + 1) % n)));
			double rest = (1 - (r.at - Math.floor(r.at))) * len;
			if (left < rest) { r.at += left / len; left = 0; }
			else { r.at = Math.floor(r.at) + 1; left -= rest; }
			int idx = (int) r.at % n;
			if (r.starsAt.contains(idx)) r.taken.remove(-idx - 1);
			if (r.at >= (r.lap + 1) * n) { r.lap++; r.taken.clear(); }
		}
		if (r.lap >= r.laps) return true;
		int a = (int) r.at % n;
		double u = r.at - Math.floor(r.at);
		Vec3 from = r.path.get(a), to = r.path.get((a + 1) % n), pos = from.lerp(to, u), dir = to.subtract(from);
		Vec3 aside = new Vec3(-dir.z, 0, dir.x);
		if (r.side != 0 && aside.lengthSqr() > 1e-4) {
			Vec3 at = pos.add(aside.normalize().scale(r.side));
			seat.setPos(at.x, at.y, at.z);
		} else seat.setPos(pos.x, pos.y, pos.z);
		if (r.type != Type.FERRIS && dir.horizontalDistanceSqr() > 1e-4) seat.setYRot((float) Math.toDegrees(Math.atan2(-dir.x, dir.z)));
		if (r.type == Type.COASTER) seat.setXRot((float) Math.max(-60, Math.min(60, -Math.toDegrees(Math.atan2(dir.y, dir.horizontalDistance())))));

		ServerLevel l = r.level;
		// stars
		boolean jump = p.getLastClientInput().jump(), pressed = jump && !r.jumpHeld;
		r.jumpHeld = jump;
		for (int s : r.starsAt) {
			if (r.taken.contains(s)) continue;
			Vec3 star = r.path.get(s).add(0, 2.2, 0);
			if (r.ticks % 4 == 0) l.sendParticles(ParticleTypes.END_ROD, star.x, star.y, star.z, 4, 0.15, 0.15, 0.15, 0.01);
			if (pressed && pos.distanceToSqr(r.path.get(s)) < 16) {
				r.taken.add(s);
				r.stars++;
				l.playSound(null, pos.x, pos.y, pos.z, SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.PLAYERS, 1f, 1.4f);
				l.sendParticles(ParticleTypes.TOTEM_OF_UNDYING, star.x, star.y, star.z, 15, 0.2, 0.2, 0.2, 0.3);
			}
		}
		p.sendOverlayMessage(Component.literal("⭐ " + r.stars + "/" + r.total + "   (רווח = לתפוס כוכב, Shift = לרדת)"));
		if (r.type == Type.COASTER) {
			if (r.ticks % 12 == 0) l.playSound(null, pos.x, pos.y, pos.z, SoundEvents.NOTE_BLOCK_HAT.value(), SoundSource.PLAYERS, 0.8f, (float) (0.6 + speed));
			if (a == r.topIndex + 6 && r.ticks % 5 == 0) Progress.title(p, "😱 אאאאאא!!!", "");
			if (speed > 0.9 && r.ticks % 2 == 0) l.sendParticles(ParticleTypes.CLOUD, pos.x, pos.y, pos.z, 2, 0.2, 0.1, 0.2, 0);
		} else if (r.type == Type.CAROUSEL && r.ticks % 8 == 0) {
			float[] tune = {1.0f, 1.26f, 1.5f, 1.26f, 1.12f, 1.33f, 1.68f, 1.5f};
			l.playSound(null, pos.x, pos.y, pos.z, SoundEvents.NOTE_BLOCK_PLING.value(), SoundSource.PLAYERS, 0.6f, tune[(r.ticks / 8) % tune.length]);
		} else if (r.type == Type.FERRIS && a == n / 2 && r.ticks % 20 == 0) Progress.title(p, "🌅 אתה בפסגה!", "תסתכל איזה נוף");
		return false;
	}

	private static void land(ServerPlayer p, Ride r, boolean finished) {
		p.teleportTo(r.station.getX() + 0.5, r.station.getY() + 1, r.station.getZ() + 0.5);
		p.resetFallDistance();
		p.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 20 * 4, 0));
		if (!finished) return;
		Progress.title(p, "⭐ תפסת " + r.stars + " מתוך " + r.total, r.stars == r.total ? "מושלם!!! 🏆" : "לחץ על התחנה לעוד סיבוב");
		if (r.stars > 0) {
			ItemStack prize = r.stars == r.total ? new ItemStack(Items.DIAMOND, 3) : new ItemStack(Items.EMERALD, Math.max(1, r.stars / 2));
			if (!p.getInventory().add(prize)) p.spawnAtLocation(r.level, prize);
		}
		r.level.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.8f, 1.2f);
	}

	static void stopAll(MinecraftServer server) {
		for (var e : RIDES.entrySet()) {
			var seat = e.getValue().level.getEntity(e.getValue().seat);
			ServerPlayer p = server.getPlayerList().getPlayer(e.getKey());
			if (p != null) { p.stopRiding(); land(p, e.getValue(), false); }
			if (seat != null) seat.discard();
		}
		RIDES.clear();
	}
}
