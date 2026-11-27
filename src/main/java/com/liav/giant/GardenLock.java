package com.liav.giant;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

/**
 * The huge kindergarten you are not allowed to leave: step outside and you are teleported back in.
 * The way out: the little sister naps every 2 minutes and the gate opens for 10 seconds - run!
 * (Safety: asking 3 times also lets you out, and so does /giant remove.)
 * The lock is a tag on the player ("gfgarden;x;y;z;dimension"), so it survives closing the world.
 */
final class GardenLock {
	static final int HX = 20, HZ = 15, HEIGHT = 9;
	private static final String TAG = "gfgarden;";
	static final int CYCLE = 20 * 120, OPEN = 20 * 10;
	private static final java.util.Map<java.util.UUID, Integer> time = new java.util.HashMap<>(), asks = new java.util.HashMap<>();

	private static String tagOf(ServerPlayer p) {
		for (String t : p.entityTags()) if (t.startsWith(TAG)) return t;
		return null;
	}

	static boolean locked(ServerPlayer p) { return tagOf(p) != null; }

	private static BlockPos center(String tag) {
		String[] a = tag.split(";");
		return new BlockPos(Integer.parseInt(a[1]), Integer.parseInt(a[2]), Integer.parseInt(a[3]));
	}

	private static String dim(ServerLevel l) { return l.dimension().identifier().toString(); }

	private static boolean inside(BlockPos c, double x, double y, double z) {
		return Math.abs(x - c.getX() - 0.5) < HX && Math.abs(z - c.getZ() - 0.5) < HZ && y > c.getY() - 3 && y < c.getY() + HEIGHT + 1;
	}

	static void lock(ServerPlayer p, BlockPos c) {
		release(p);
		p.addTag(TAG + c.getX() + ";" + c.getY() + ";" + c.getZ() + ";" + dim((ServerLevel) p.level()));
		time.put(p.getUUID(), 0);
		put(p, c);
	}

	static void release(ServerPlayer p) {
		String t = tagOf(p);
		if (t != null) p.removeTag(t);
		time.remove(p.getUUID());
		asks.remove(p.getUUID());
	}

	/** After dying you are a new player object - keep the lock. */
	static void copy(ServerPlayer from, ServerPlayer to) {
		String t = tagOf(from);
		if (t != null) to.addTag(t);
	}

	private static void put(ServerPlayer p, BlockPos c) {
		p.stopRiding();
		p.teleportTo(c.getX() + 0.5, c.getY() + 1, c.getZ() + 2.5);
		p.resetFallDistance();
	}

	/** A random spot on the floor inside your kindergarten (so hiding games stay in it), or null if you're not locked in. */
	static BlockPos spotInside(ServerPlayer p, net.minecraft.util.RandomSource r) {
		String t = tagOf(p);
		if (t == null) return null;
		return center(t).offset(r.nextInt(HX * 2 - 3) - HX + 2, 1, r.nextInt(HZ * 2 - 3) - HZ + 2);
	}

	/** You may not break the kindergarten while you are kept in it. */
	static boolean protects(ServerPlayer p, BlockPos b) {
		String t = tagOf(p);
		if (t == null) return false;
		BlockPos c = center(t);
		return Math.abs(b.getX() - c.getX()) <= HX && Math.abs(b.getZ() - c.getZ()) <= HZ && b.getY() >= c.getY() - 3 && b.getY() <= c.getY() + HEIGHT + 1;
	}

	static void say(ServerPlayer p, String line) {
		p.sendSystemMessage(Component.literal("§b<אחות קטנה> §f" + line));
	}

	/** "let me out" - she says no twice. */
	static void ask(ServerPlayer p) {
		if (!locked(p)) return;
		int n = asks.merge(p.getUUID(), 1, Integer::sum);
		if (n == 1) say(p, "לאאא! 🥺 אסור לצאת! תחכה שאני אירדם... או תבקש עוד");
		else if (n == 2) say(p, "בבקשה תישאר עוד קצת... 😢 (אם תבקש עוד פעם אחת - אסכים)");
		else {
			say(p, "טוווב... 😔 אתה יכול לצאת. תבוא שוב, כן? 🩵");
			gate((ServerLevel) p.level(), center(tagOf(p)), true);
			release(p);
		}
	}

	static boolean wantsOut(String t) {
		return Conversation.has(t, "תוציאי אותי", "תני לי לצאת", "אני רוצה לצאת", "לצאת מהגן", "תוציאו אותי", "let me out");
	}

	private static void gate(ServerLevel l, BlockPos c, boolean open) {
		for (int dx = -2; dx <= 2; dx++)
			for (int y = 1; y <= 4; y++)
				l.setBlock(c.offset(dx, y, HZ), (open ? Blocks.AIR : Blocks.IRON_BLOCK).defaultBlockState(), 3);
	}

	static void tick(MinecraftServer server) {
		for (ServerPlayer p : server.getPlayerList().getPlayers()) {
			String tag = tagOf(p);
			if (tag == null || !p.isAlive() || p.entityTags().contains(BodyTrip.INSIDE)) continue;
			ServerLevel l = (ServerLevel) p.level();
			if (!tag.endsWith(";" + dim(l))) continue;
			BlockPos c = center(tag);
			// the giant took you to her own house: that wins
			if (p.tickCount % 20 == 0 && !l.getEntities(GiantFriendMod.GIANT, x -> x.bossPlayer() == p && x.love() == GiantEntity.Love.KIDNAPPED).isEmpty()) {
				release(p);
				continue;
			}
			int t = time.merge(p.getUUID(), 1, Integer::sum) % CYCLE;
			boolean napping = t >= CYCLE - OPEN;
			if (t == CYCLE - OPEN) {
				gate(l, c, true);
				say(p, "🥱 אני... עייפה... 😴 זזזז (השער נפתח ל-10 שניות - רוץ!)");
			}
			if (t == 0) {
				gate(l, c, false);
				say(p, "🥱 התעוררתי! סגרתי את השער 🔒");
			}
			if (napping) p.sendOverlayMessage(Component.literal("🤫 היא ישנה - רוץ לשער! " + (CYCLE - t) / 20));
			if (!inside(c, p.getX(), p.getY(), p.getZ())) {
				if (napping && p.getZ() > c.getZ() + HZ - 1 && p.distanceToSqr(c.getX(), c.getY(), c.getZ() + HZ) < 144) {
					release(p);
					say(p, "😱 ברחת לי?!... טוב, ניצחת! 🏆");
				} else {
					put(p, c);
					say(p, "🚫 אסור לצאת החוצה! חזרה לגן 😤🩵");
				}
			}
		}
	}

	/** The huge kindergarten: the small yard in the middle, more toys around it, tall walls and a glass roof. */
	static void build(ServerLevel l, BlockPos c) {
		Builder.clear(l, c.offset(-HX, 1, -HZ), c.offset(HX, HEIGHT + 1, HZ));
		Block[] floor = {Blocks.WOOL.lime(), Blocks.WOOL.yellow(), Blocks.WOOL.lightBlue(), Blocks.WOOL.pink()};
		Block[] wall = {Blocks.CONCRETE.red(), Blocks.CONCRETE.orange(), Blocks.CONCRETE.yellow(), Blocks.CONCRETE.lime(), Blocks.CONCRETE.lightBlue(), Blocks.CONCRETE.purple()};
		for (int dx = -HX; dx <= HX; dx++)
			for (int dz = -HZ; dz <= HZ; dz++) {
				Builder.set(l, c.offset(dx, 0, dz), floor[Math.floorMod(Math.floorDiv(dx, 4) + Math.floorDiv(dz, 4), floor.length)]);
				boolean edge = Math.abs(dx) == HX || Math.abs(dz) == HZ;
				if (edge) for (int y = 1; y <= HEIGHT; y++) Builder.set(l, c.offset(dx, y, dz), y == 4 && Math.abs(dx + dz) % 5 == 0 ? Blocks.GLASS : wall[Math.floorMod(dx + dz, wall.length)]);
				Builder.set(l, c.offset(dx, HEIGHT + 1, dz), (dx % 6 == 0 && dz % 6 == 0) ? Blocks.SEA_LANTERN : Blocks.GLASS);
			}
		Builder.kindergarten(l, c);
		// the locked gate
		for (int dx = -2; dx <= 2; dx++) for (int y = 1; y <= 4; y++) Builder.set(l, c.offset(dx, y, HZ), Blocks.IRON_BLOCK);
		// more fun around the yard: trampolines, two playhouses, a rainbow arch and a ball pool
		for (int sx : new int[] {-17, 17}) {
			for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) Builder.set(l, c.offset(sx + dx, 0, dz), Blocks.SLIME_BLOCK);
			for (int dx = -2; dx <= 2; dx++)
				for (int dz = -12; dz <= -9; dz++)
					for (int y = 1; y <= 4; y++) {
						boolean w = Math.abs(dx) == 2 || dz == -12 || dz == -9, door = dz == -9 && dx == 0 && y <= 2;
						if (y == 4) Builder.set(l, c.offset(sx + dx, y, dz), Blocks.WOOL.red());
						else if (w && !door) Builder.set(l, c.offset(sx + dx, y, dz), sx < 0 ? Blocks.WOOL.pink() : Blocks.WOOL.lightBlue());
					}
		}
		for (int r = 0; r < wall.length; r++)
			for (int a = 0; a <= 180; a += 5) {
				double rad = Math.toRadians(a);
				Builder.set(l, c.offset((int) Math.round(Math.cos(rad) * (8 - r * 0.6)), 1 + (int) Math.round(Math.sin(rad) * (8 - r * 0.6)), -12), wall[r]);
			}
		for (int dx = 13; dx <= 18; dx++)
			for (int dz = 7; dz <= 12; dz++) {
				boolean rim = dx == 13 || dx == 18 || dz == 7 || dz == 12;
				Builder.set(l, c.offset(dx, 1, dz), rim ? Blocks.QUARTZ_BLOCK : wall[Math.floorMod(dx * 3 + dz, wall.length)]);
			}
		Builder.set(l, c.offset(-16, 1, 10), Blocks.CAKE);
		Builder.set(l, c.offset(-14, 1, 10), Blocks.CAKE);
	}
}
