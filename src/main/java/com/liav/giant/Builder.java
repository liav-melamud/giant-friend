package com.liav.giant;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.RailShape;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/**
 * Things the giant builds for you - and these stay (they're gifts!): a tree house with a slide, a pink castle,
 * a little island, a rainbow bridge, a roller coaster, a portal to the Nether, and pictures made of blocks.
 */
final class Builder {
	private Builder() {}

	/** While building, every block it changes is remembered (so "undo" can put them back). */
	private static java.util.LinkedHashMap<BlockPos, BlockState> recording;

	static void record() { recording = new java.util.LinkedHashMap<>(); }

	static java.util.LinkedHashMap<BlockPos, BlockState> stopRecord() {
		var r = recording;
		recording = null;
		return r;
	}

	/** Undo: puts every block back the way it was before the build. */
	static void undo(ServerLevel l, java.util.Map<BlockPos, BlockState> before) {
		for (var e : before.entrySet()) {
			if (l.getBlockEntity(e.getKey()) instanceof net.minecraft.world.Container c) c.clearContent();
			l.setBlock(e.getKey(), e.getValue(), Block.UPDATE_ALL);
		}
	}

	static void set(ServerLevel l, BlockPos p, BlockState s) {
		if (l.getBlockState(p).is(Blocks.BEDROCK)) return;
		if (l.getBlockEntity(p) != null && (recording == null || !recording.containsKey(p))) return; // never break YOUR chests
		if (recording != null) recording.putIfAbsent(p.immutable(), l.getBlockState(p));
		l.setBlock(p, s, Block.UPDATE_ALL);
	}

	static void set(ServerLevel l, BlockPos p, Block b) { set(l, p, b.defaultBlockState()); }

	static int ground(ServerLevel l, int x, int z) {
		return l.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
	}

	/** A spot `dist` blocks in front of the player, on the ground. */
	static BlockPos ahead(ServerLevel l, Vec3 pos, Vec3 look, double dist) {
		Vec3 d = look.multiply(1, 0, 1).normalize();
		int x = (int) Math.floor(pos.x + d.x * dist), z = (int) Math.floor(pos.z + d.z * dist);
		return new BlockPos(x, ground(l, x, z), z);
	}

	static void clear(ServerLevel l, BlockPos from, BlockPos to) {
		for (BlockPos p : BlockPos.betweenClosed(from, to)) if (!l.getBlockState(p).isAir()) set(l, p.immutable(), Blocks.AIR);
	}

	private static void tree(ServerLevel l, BlockPos base, int h) {
		for (int y = 0; y < h; y++) set(l, base.above(y), Blocks.OAK_LOG);
		BlockPos top = base.above(h);
		for (int dx = -2; dx <= 2; dx++)
			for (int dy = -2; dy <= 1; dy++)
				for (int dz = -2; dz <= 2; dz++)
					if (dx * dx + dy * dy + dz * dz <= 6 && l.getBlockState(top.offset(dx, dy, dz)).isAir())
						set(l, top.offset(dx, dy, dz), Blocks.OAK_LEAVES.defaultBlockState().setValue(BlockStateProperties.PERSISTENT, true));
	}

	// ---------- tree house ----------
	static void treeHouse(ServerLevel l, BlockPos b) {
		int H = 10;
		for (int y = 0; y < H; y++)
			for (int dx = 0; dx <= 1; dx++)
				for (int dz = 0; dz <= 1; dz++) set(l, b.offset(dx, y, dz), Blocks.OAK_LOG);
		// ladder up the trunk
		for (int y = 0; y < H; y++)
			set(l, b.offset(-1, y, 0), Blocks.LADDER.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.WEST));
		BlockPos f = b.above(H);
		for (int dx = -3; dx <= 4; dx++)
			for (int dz = -3; dz <= 4; dz++) {
				set(l, f.offset(dx, 0, dz), Blocks.OAK_PLANKS);
				boolean edge = dx == -3 || dx == 4 || dz == -3 || dz == 4;
				if (edge && !(dx == -3 && dz == 0)) set(l, f.offset(dx, 1, dz), Blocks.OAK_FENCE);
			}
		// a small cabin with a window and a door hole
		for (int dx = 0; dx <= 3; dx++)
			for (int dz = 0; dz <= 3; dz++)
				for (int dy = 1; dy <= 3; dy++) {
					boolean wall = dx == 0 || dx == 3 || dz == 0 || dz == 3;
					boolean door = dx == 0 && dz == 1 && dy <= 2, window = dz == 3 && dx == 1 && dy == 2;
					set(l, f.offset(dx, dy, dz), wall && !door ? (window ? Blocks.GLASS.defaultBlockState() : Blocks.CONCRETE.pink().defaultBlockState()) : Blocks.AIR.defaultBlockState());
				}
		for (int dx = -1; dx <= 4; dx++) for (int dz = -1; dz <= 4; dz++) set(l, f.offset(dx, 4, dz), Blocks.WOOL.red());
		set(l, f.offset(2, 1, 2), Blocks.CHEST.defaultBlockState());
		set(l, f.offset(1, 3, 1), Blocks.LANTERN.defaultBlockState().setValue(BlockStateProperties.HANGING, true));
		// leaves on top
		for (int dx = -3; dx <= 4; dx++)
			for (int dz = -3; dz <= 4; dz++)
				if ((dx + dz) % 3 == 0) set(l, f.offset(dx, 5, dz), Blocks.OAK_LEAVES.defaultBlockState().setValue(BlockStateProperties.PERSISTENT, true));
		// the slide: slippery ice going down from the platform
		for (int i = 0; i <= H; i++) {
			BlockPos s = f.offset(5 + i, -i, 1);
			set(l, s, Blocks.PACKED_ICE);
			set(l, s.offset(0, 0, 1), Blocks.PACKED_ICE);
			set(l, s.above(), Blocks.AIR);
			set(l, s.offset(0, 1, 1), Blocks.AIR);
		}
	}

	// ---------- castle ----------
	static void castle(ServerLevel l, BlockPos c) {
		int R = 10, W = 8, T = 14;
		clear(l, c.offset(-R, 1, -R), c.offset(R, T + 2, R));
		for (int dx = -R; dx <= R; dx++)
			for (int dz = -R; dz <= R; dz++) {
				set(l, c.offset(dx, 0, dz), Math.abs(dx) < R && Math.abs(dz) < R ? Blocks.GRASS_BLOCK : Blocks.STONE_BRICKS);
				boolean wall = Math.abs(dx) == R || Math.abs(dz) == R;
				if (!wall) continue;
				boolean gate = dz == R && Math.abs(dx) <= 1;
				for (int y = 1; y <= W; y++) if (!(gate && y <= 4)) set(l, c.offset(dx, y, dz), Blocks.CONCRETE.pink());
				if (((dx + dz) & 1) == 0) set(l, c.offset(dx, W + 1, dz), Blocks.CONCRETE.white()); // battlements
			}
		// 4 towers
		for (int sx : new int[] {-R, R})
			for (int sz : new int[] {-R, R})
				for (int dx = -2; dx <= 2; dx++)
					for (int dz = -2; dz <= 2; dz++)
						for (int y = 1; y <= T; y++) {
							boolean shell = Math.abs(dx) == 2 || Math.abs(dz) == 2;
							if (shell) set(l, c.offset(sx + dx, y, sz + dz), y == T ? Blocks.CONCRETE.magenta() : Blocks.CONCRETE.white());
						}
		// fountain in the middle
		for (int dx = -2; dx <= 2; dx++)
			for (int dz = -2; dz <= 2; dz++) {
				boolean rim = Math.abs(dx) == 2 || Math.abs(dz) == 2;
				set(l, c.offset(dx, 1, dz), rim ? Blocks.QUARTZ_BLOCK : Blocks.WATER);
			}
		set(l, c.offset(0, 2, 0), Blocks.QUARTZ_BLOCK);
		set(l, c.offset(0, 3, 0), Blocks.WATER);
		// garden: flowers
		Block[] flowers = {Blocks.POPPY, Blocks.DANDELION, Blocks.ALLIUM, Blocks.CORNFLOWER, Blocks.PINK_TULIP, Blocks.OXEYE_DAISY};
		int k = 0;
		for (int dx = -R + 1; dx < R; dx += 2)
			for (int dz = -R + 1; dz < R; dz += 3)
				if (Math.abs(dx) > 3 || Math.abs(dz) > 3) set(l, c.offset(dx, 1, dz), flowers[k++ % flowers.length]);
		// your room in the corner: bed + chest
		BlockState bed = Blocks.BED.pink().defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH);
		set(l, c.offset(-R + 3, 1, -R + 2), bed.setValue(BlockStateProperties.BED_PART, net.minecraft.world.level.block.state.properties.BedPart.HEAD));
		set(l, c.offset(-R + 3, 1, -R + 3), bed.setValue(BlockStateProperties.BED_PART, net.minecraft.world.level.block.state.properties.BedPart.FOOT));
		set(l, c.offset(-R + 5, 1, -R + 2), Blocks.CHEST.defaultBlockState());
	}

	// ---------- island ----------
	static void island(ServerLevel l, BlockPos at) {
		int y = l.getSeaLevel();
		BlockPos c = new BlockPos(at.getX(), Math.max(y, ground(l, at.getX(), at.getZ()) - 1), at.getZ());
		for (int dx = -9; dx <= 9; dx++)
			for (int dz = -9; dz <= 9; dz++) {
				int d2 = dx * dx + dz * dz;
				if (d2 > 81) continue;
				for (int dy = -3; dy <= 0; dy++) set(l, c.offset(dx, dy, dz), d2 < 25 && dy == 0 ? Blocks.GRASS_BLOCK : Blocks.SAND);
				for (int dy = 1; dy <= 6; dy++) if (!l.getBlockState(c.offset(dx, dy, dz)).isAir()) set(l, c.offset(dx, dy, dz), Blocks.AIR);
			}
		tree(l, c.offset(-2, 1, -2), 5);
		tree(l, c.offset(3, 1, 3), 4);
		// little hut
		for (int dx = 2; dx <= 5; dx++)
			for (int dz = -5; dz <= -2; dz++)
				for (int dy = 1; dy <= 3; dy++) {
					boolean wall = dx == 2 || dx == 5 || dz == -5 || dz == -2;
					boolean door = dx == 2 && dz == -3 && dy <= 2;
					set(l, c.offset(dx, dy, dz), wall && !door ? Blocks.BIRCH_PLANKS : Blocks.AIR);
				}
		for (int dx = 1; dx <= 6; dx++) for (int dz = -6; dz <= -1; dz++) set(l, c.offset(dx, 4, dz), Blocks.WOOL.yellow());
		set(l, c.offset(4, 1, -4), Blocks.CHEST.defaultBlockState());
	}

	// ---------- rainbow bridge ----------
	static void rainbow(ServerLevel l, Vec3 start, Vec3 look) {
		Block[] colors = {Blocks.WOOL.red(), Blocks.WOOL.orange(), Blocks.WOOL.yellow(), Blocks.WOOL.lime(), Blocks.WOOL.lightBlue(), Blocks.WOOL.blue(), Blocks.WOOL.purple()};
		Vec3 d = look.multiply(1, 0, 1).normalize(), side = new Vec3(-d.z, 0, d.x);
		int L = 40, peak = 14;
		int y0 = (int) Math.floor(start.y) - 1;
		for (int i = 0; i <= L; i++) {
			double t = i / (double) L;
			int y = y0 + (int) Math.round(4 * peak * t * (1 - t));
			for (int w = 0; w < colors.length; w++) {
				double s = w - 3;
				int x = (int) Math.floor(start.x + d.x * (i + 2) + side.x * s), z = (int) Math.floor(start.z + d.z * (i + 2) + side.z * s);
				set(l, new BlockPos(x, y, z), colors[w]);
			}
		}
	}

	// ---------- roller coaster (a loop of rails on poles, with boosters) ----------
	static BlockPos coaster(ServerLevel l, BlockPos c) {
		int W = 24, D = 12, Y = 3;
		BlockPos o = c.offset(-W / 2, Y, -D / 2);
		for (int x = 0; x <= W; x++)
			for (int z = 0; z <= D; z++) {
				boolean onTrack = x == 0 || x == W || z == 0 || z == D;
				if (!onTrack) continue;
				BlockPos p = o.offset(x, 0, z);
				set(l, p.above(), Blocks.AIR);
				set(l, p.above(2), Blocks.AIR);
				boolean corner = (x == 0 || x == W) && (z == 0 || z == D);
				RailShape shape;
				if (corner) {
					shape = x == 0 && z == 0 ? RailShape.SOUTH_EAST : x == W && z == 0 ? RailShape.SOUTH_WEST
							: x == 0 ? RailShape.NORTH_EAST : RailShape.NORTH_WEST;
				} else shape = (x == 0 || x == W) ? RailShape.NORTH_SOUTH : RailShape.EAST_WEST;
				boolean boost = !corner && (x + z) % 4 == 0;
				set(l, p.below(), boost ? Blocks.REDSTONE_BLOCK : Blocks.CONCRETE.pink());
				for (int y = ground(l, p.getX(), p.getZ()); y < p.getY() - 1; y++) set(l, new BlockPos(p.getX(), y, p.getZ()), Blocks.OAK_FENCE);
				if (boost) set(l, p, Blocks.POWERED_RAIL.defaultBlockState().setValue(BlockStateProperties.RAIL_SHAPE_STRAIGHT, shape).setValue(BlockStateProperties.POWERED, true));
				else set(l, p, Blocks.RAIL.defaultBlockState().setValue(BlockStateProperties.RAIL_SHAPE, shape));
			}
		// stairs up to the start
		for (int i = 0; i < Y; i++) set(l, o.offset(-1 - (Y - 1 - i), i - Y + 1, 1), Blocks.OAK_PLANKS);
		return o.offset(0, 0, 1); // where the cart goes
	}

	// ---------- nether portal ----------
	static void portal(ServerLevel l, BlockPos b, Direction facing) {
		boolean alongX = facing.getAxis() == Direction.Axis.Z; // portal plane faces the player
		for (int i = -1; i <= 2; i++)
			for (int y = 0; y <= 4; y++) {
				BlockPos p = alongX ? b.offset(i, y, 0) : b.offset(0, y, i);
				boolean frame = i == -1 || i == 2 || y == 0 || y == 4;
				if (frame) set(l, p, Blocks.OBSIDIAN);
				else set(l, p, Blocks.NETHER_PORTAL.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_AXIS, alongX ? Direction.Axis.X : Direction.Axis.Z));
			}
	}

	// ---------- pictures made of blocks ----------
	private static final String[] HEART = {
			"..##...##..", ".####.####.", "###########", "###########", ".#########.", "..#######..", "...#####...", "....###....", ".....#....."};
	private static final String[] STAR = {
			".....#.....", ".....#.....", "....###....", "###########", ".#########.", "..#######..", "..###.###..", ".###...###.", "##.......##"};
	private static final String[] SMILE = {
			"..#######..", ".#.......#.", "#..##.##..#", "#..##.##..#", "#.........#", "#.#.....#.#", "#..#####..#", ".#.......#.", "..#######.."};
	private static final String[] HOUSE = {
			".....#.....", "....###....", "...#####...", "..#######..", ".#########.", "..#.....#..", "..#.##..#..", "..#.##..#..", "..#######.."};

	static boolean picture(ServerLevel l, Vec3 pos, Vec3 look, String kind) {
		String[] img = switch (kind) {
			case "heart" -> HEART;
			case "star" -> STAR;
			case "smile" -> SMILE;
			case "house" -> HOUSE;
			default -> null;
		};
		if (img == null) return false;
		Block color = switch (kind) {
			case "heart" -> Blocks.CONCRETE.red();
			case "star" -> Blocks.GOLD_BLOCK;
			case "smile" -> Blocks.CONCRETE.yellow();
			default -> Blocks.CONCRETE.pink();
		};
		Vec3 d = look.multiply(1, 0, 1).normalize(), side = new Vec3(-d.z, 0, d.x);
		int bx = (int) Math.floor(pos.x + d.x * 8), bz = (int) Math.floor(pos.z + d.z * 8);
		int by = ground(l, bx, bz);
		for (int row = 0; row < img.length; row++)
			for (int col = 0; col < img[row].length(); col++) {
				if (img[row].charAt(col) != '#') continue;
				double s = col - img[row].length() / 2.0;
				BlockPos p = new BlockPos((int) Math.floor(bx + side.x * s), by + img.length - row, (int) Math.floor(bz + side.z * s));
				set(l, p, color);
			}
		return true;
	}

	/** A treasure chest full of goodies, somewhere out there. */
	static BlockPos treasure(ServerLevel l, BlockPos near, net.minecraft.util.RandomSource r) {
		for (int i = 0; i < 30; i++) {
			double a = r.nextDouble() * Math.PI * 2, d = 40 + r.nextDouble() * 40;
			int x = (int) (near.getX() + Math.cos(a) * d), z = (int) (near.getZ() + Math.sin(a) * d);
			int y = ground(l, x, z);
			BlockPos p = new BlockPos(x, y, z);
			if (!l.getBlockState(p.below()).getFluidState().isEmpty()) continue;
			set(l, p, Blocks.CHEST.defaultBlockState());
			if (l.getBlockEntity(p) instanceof net.minecraft.world.Container box) {
				net.minecraft.world.item.Item[] loot = {net.minecraft.world.item.Items.DIAMOND, net.minecraft.world.item.Items.EMERALD,
						net.minecraft.world.item.Items.GOLDEN_APPLE, net.minecraft.world.item.Items.ENCHANTED_GOLDEN_APPLE,
						net.minecraft.world.item.Items.GOLD_INGOT, net.minecraft.world.item.Items.COOKIE, net.minecraft.world.item.Items.NAME_TAG,
						net.minecraft.world.item.Items.TOTEM_OF_UNDYING};
				for (int s = 0; s < 8; s++) box.setItem(s * 3, new net.minecraft.world.item.ItemStack(loot[s], 1 + r.nextInt(s < 2 ? 8 : 3)));
			}
			set(l, p.above(), Blocks.TORCH.defaultBlockState());
			return p;
		}
		return null;
	}

	// ======================= more builds =======================

	private static final Block[] RAINBOW = {Blocks.CONCRETE.red(), Blocks.CONCRETE.orange(), Blocks.CONCRETE.yellow(), Blocks.CONCRETE.lime(),
			Blocks.CONCRETE.lightBlue(), Blocks.CONCRETE.blue(), Blocks.CONCRETE.purple(), Blocks.CONCRETE.pink()};

	/** Amusement park: big wheel, carousel, trampoline, water slide. */
	static void amusementPark(ServerLevel l, BlockPos c) {
		clear(l, c.offset(-16, 1, -10), c.offset(16, 22, 10));
		for (int dx = -16; dx <= 16; dx++) for (int dz = -10; dz <= 10; dz++) set(l, c.offset(dx, 0, dz), ((dx + dz) & 1) == 0 ? Blocks.SMOOTH_STONE : Blocks.CONCRETE.white());
		// big wheel (in the x-y plane)
		BlockPos w = c.offset(-8, 11, -6);
		for (int a = 0; a < 360; a += 4) {
			double r = Math.toRadians(a);
			set(l, w.offset((int) Math.round(Math.cos(r) * 9), (int) Math.round(Math.sin(r) * 9), 0), RAINBOW[(a / 45) % RAINBOW.length]);
		}
		for (int a = 0; a < 360; a += 45)
			for (int k = 1; k < 9; k++) {
				double r = Math.toRadians(a);
				set(l, w.offset((int) Math.round(Math.cos(r) * k), (int) Math.round(Math.sin(r) * k), 0), Blocks.IRON_BARS);
			}
		for (int y = -10; y <= 0; y++) { set(l, w.offset(-2, y, 0), Blocks.IRON_BLOCK); set(l, w.offset(2, y, 0), Blocks.IRON_BLOCK); }
		// carousel
		BlockPos k = c.offset(8, 1, -4);
		for (int a = 0; a < 360; a += 10) {
			double r = Math.toRadians(a);
			set(l, k.offset((int) Math.round(Math.cos(r) * 5), 0, (int) Math.round(Math.sin(r) * 5)), Blocks.OAK_FENCE);
			set(l, k.offset((int) Math.round(Math.cos(r) * 5), 4, (int) Math.round(Math.sin(r) * 5)), RAINBOW[(a / 45) % RAINBOW.length]);
		}
		for (int y = 0; y <= 5; y++) set(l, k.above(y), Blocks.GOLD_BLOCK);
		for (int dx = -4; dx <= 4; dx++) for (int dz = -4; dz <= 4; dz++) if (dx * dx + dz * dz <= 16) set(l, k.offset(dx, 5, dz), Blocks.WOOL.pink());
		// trampoline
		for (int dx = -2; dx <= 2; dx++) for (int dz = 4; dz <= 8; dz++) set(l, c.offset(dx - 8, 0, dz), Blocks.SLIME_BLOCK);
		// water slide: stairs of blue glass with water running down
		for (int i = 0; i < 10; i++) {
			BlockPos sp = c.offset(6 + i, 10 - i, 6);
			set(l, sp, Blocks.STAINED_GLASS.lightBlue());
			set(l, sp.above(), Blocks.WATER);
			set(l, sp.offset(0, 0, -1), Blocks.STAINED_GLASS.lightBlue());
			set(l, sp.offset(0, 1, -1), Blocks.STAINED_GLASS.lightBlue());
			set(l, sp.offset(0, 0, 1), Blocks.STAINED_GLASS.lightBlue());
			set(l, sp.offset(0, 1, 1), Blocks.STAINED_GLASS.lightBlue());
		}
		for (int y = 0; y <= 10; y++) set(l, c.offset(5, y, 6), Blocks.LADDER.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.WEST));
		for (int y = 0; y <= 10; y++) set(l, c.offset(6, y, 6), y == 10 ? Blocks.STAINED_GLASS.lightBlue().defaultBlockState() : Blocks.QUARTZ_BLOCK.defaultBlockState());
	}

	/** A kindergarten for her little sister: a fenced colorful yard with a slide, swings, sandbox, trampoline,
	 * a little pink playhouse and a cake table. c = the middle of the yard (on the ground). */
	static void kindergarten(ServerLevel l, BlockPos c) {
		clear(l, c.offset(-12, 1, -9), c.offset(12, 8, 9));
		Block[] floor = {Blocks.WOOL.pink(), Blocks.WOOL.lightBlue(), Blocks.WOOL.yellow(), Blocks.WOOL.lime()};
		for (int dx = -12; dx <= 12; dx++)
			for (int dz = -9; dz <= 9; dz++) {
				set(l, c.offset(dx, 0, dz), floor[((dx + 12) / 3 + (dz + 9) / 3) % floor.length]);
				boolean edge = Math.abs(dx) == 12 || Math.abs(dz) == 9, gate = dz == 9 && Math.abs(dx) <= 1;
				if (edge && !gate) set(l, c.offset(dx, 1, dz), Blocks.SPRUCE_FENCE);
			}
		// sandbox
		for (int dx = -10; dx <= -6; dx++)
			for (int dz = -7; dz <= -3; dz++) {
				boolean rim = dx == -10 || dx == -6 || dz == -7 || dz == -3;
				set(l, c.offset(dx, 0, dz), Blocks.SAND);
				if (rim) set(l, c.offset(dx, 1, dz), Blocks.OAK_SLAB);
			}
		// slide: ladder up, quartz slope down
		for (int y = 1; y <= 4; y++) {
			set(l, c.offset(7, y, -6), Blocks.QUARTZ_BLOCK);
			set(l, c.offset(6, y, -6), Blocks.LADDER.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.WEST));
		}
		for (int i = 0; i < 4; i++) {
			BlockPos sp = c.offset(8 + i, 4 - i, -6);
			set(l, sp, Blocks.QUARTZ_STAIRS.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.WEST));
			set(l, sp.offset(0, 1, -1), Blocks.STAINED_GLASS.pink());
			set(l, sp.offset(0, 1, 1), Blocks.STAINED_GLASS.pink());
		}
		// swings
		for (int y = 1; y <= 5; y++) { set(l, c.offset(-4, y, 5), Blocks.OAK_FENCE); set(l, c.offset(4, y, 5), Blocks.OAK_FENCE); }
		for (int dx = -3; dx <= 3; dx++) set(l, c.offset(dx, 5, 5), Blocks.OAK_PLANKS);
		for (int sx : new int[] {-2, 2}) {
			set(l, c.offset(sx, 4, 5), Blocks.IRON_CHAIN);
			set(l, c.offset(sx, 3, 5), Blocks.IRON_CHAIN);
			set(l, c.offset(sx, 2, 5), Blocks.OAK_SLAB);
		}
		// trampoline
		for (int dx = 2; dx <= 4; dx++) for (int dz = -2; dz <= 0; dz++) set(l, c.offset(dx, 0, dz), Blocks.SLIME_BLOCK);
		// little pink playhouse with a door and windows
		for (int dx = -11; dx <= -7; dx++)
			for (int dz = 2; dz <= 6; dz++)
				for (int y = 1; y <= 4; y++) {
					boolean wall = dx == -11 || dx == -7 || dz == 2 || dz == 6;
					if (y == 4) set(l, c.offset(dx, y, dz), Blocks.WOOL.lightBlue());
					else if (wall) {
						boolean door = dx == -7 && dz == 4 && y <= 2, window = y == 2 && (dz == 2 || dz == 6) && dx == -9;
						set(l, c.offset(dx, y, dz), door ? Blocks.AIR : window ? Blocks.GLASS : Blocks.WOOL.pink());
					}
				}
		// cake table
		set(l, c.offset(0, 1, -2), Blocks.OAK_PLANKS);
		set(l, c.offset(0, 2, -2), Blocks.CAKE);
	}

	/** A classroom with a blackboard, desks and the teacher's (big) desk. */
	static void school(ServerLevel l, BlockPos c) {
		clear(l, c.offset(-7, 1, -6), c.offset(7, 7, 6));
		for (int dx = -7; dx <= 7; dx++)
			for (int dz = -6; dz <= 6; dz++) {
				set(l, c.offset(dx, 0, dz), Blocks.OAK_PLANKS);
				set(l, c.offset(dx, 6, dz), Blocks.CONCRETE.white());
				boolean wall = Math.abs(dx) == 7 || Math.abs(dz) == 6;
				if (!wall) continue;
				for (int y = 1; y <= 5; y++) {
					boolean door = dz == 6 && dx == 0 && y <= 2, window = Math.abs(dx) == 7 && y >= 2 && y <= 3 && Math.abs(dz) % 3 == 1;
					set(l, c.offset(dx, y, dz), door ? Blocks.AIR : window ? Blocks.GLASS : Blocks.CONCRETE.yellow());
				}
			}
		for (int dx = -4; dx <= 4; dx++) for (int y = 2; y <= 4; y++) set(l, c.offset(dx, y, -5), Blocks.CONCRETE.black()); // blackboard
		for (int dx = -5; dx <= 5; dx += 2) for (int dz = -1; dz <= 4; dz += 2) {
			set(l, c.offset(dx, 1, dz), Blocks.OAK_FENCE);
			set(l, c.offset(dx, 2, dz), Blocks.OAK_PRESSURE_PLATE);
		}
		for (int dx = -2; dx <= 2; dx++) set(l, c.offset(dx, 1, -3), Blocks.BOOKSHELF);
		set(l, c.offset(-6, 1, 5), Blocks.CHEST.defaultBlockState());
		set(l, c.offset(0, 5, 0), Blocks.LANTERN.defaultBlockState().setValue(BlockStateProperties.HANGING, true));
	}

	/** A volcano (no real lava!). Returns the crater. */
	static BlockPos volcano(ServerLevel l, BlockPos c) {
		int H = 16;
		for (int y = 0; y <= H; y++) {
			int r = (int) Math.round(12 * (1 - y / (double) (H + 3)));
			for (int dx = -r; dx <= r; dx++)
				for (int dz = -r; dz <= r; dz++) {
					int d2 = dx * dx + dz * dz;
					if (d2 > r * r) continue;
					boolean crater = y >= H - 3 && d2 < 4;
					set(l, c.offset(dx, y, dz), crater ? (y == H - 3 ? Blocks.MAGMA_BLOCK : Blocks.AIR)
							: (d2 > (r - 1) * (r - 1) && (dx + y) % 3 == 0) ? Blocks.TERRACOTTA : y > H - 5 ? Blocks.BASALT : Blocks.STONE);
				}
		}
		return c.above(H - 2);
	}

	/** A football field: grass, white lines, two goals. Returns the centre. */
	static BlockPos stadium(ServerLevel l, BlockPos c) {
		clear(l, c.offset(-17, 1, -11), c.offset(17, 6, 11));
		for (int dx = -17; dx <= 17; dx++)
			for (int dz = -11; dz <= 11; dz++) {
				boolean line = Math.abs(dx) == 17 || Math.abs(dz) == 11 || dx == 0 || (dx * dx + dz * dz >= 9 && dx * dx + dz * dz <= 12);
				set(l, c.offset(dx, 0, dz), line ? Blocks.CONCRETE.white() : ((dx / 3) & 1) == 0 ? Blocks.GRASS_BLOCK : Blocks.MOSS_BLOCK);
			}
		for (int side : new int[] {-1, 1}) { // goals at x = +-17, 7 wide, 4 high
			for (int dz = -3; dz <= 3; dz++) set(l, c.offset(side * 18, 4, dz), Blocks.CONCRETE.white());
			for (int y = 1; y <= 4; y++) { set(l, c.offset(side * 18, y, -4), Blocks.CONCRETE.white()); set(l, c.offset(side * 18, y, 4), Blocks.CONCRETE.white()); }
			for (int dz = -3; dz <= 3; dz++) for (int y = 1; y <= 3; y++) set(l, c.offset(side * 19, y, dz), Blocks.WOOL.white());
		}
		return c;
	}

	/** A rocket ship (and a launch pad). Returns the cockpit. */
	static BlockPos spaceship(ServerLevel l, BlockPos c) {
		for (int y = 0; y <= 18; y++) {
			int r = y < 14 ? 2 : y < 17 ? 1 : 0;
			for (int dx = -r; dx <= r; dx++)
				for (int dz = -r; dz <= r; dz++) {
					boolean shell = Math.abs(dx) == r || Math.abs(dz) == r || r == 0;
					Block b = y >= 14 ? Blocks.CONCRETE.red() : y % 5 == 2 && shell && (dx == 0 || dz == 0) ? Blocks.GLASS : Blocks.CONCRETE.white();
					set(l, c.offset(dx, y, dz), shell ? b : Blocks.AIR);
				}
		}
		for (int[] f : new int[][] {{3, 0}, {-3, 0}, {0, 3}, {0, -3}}) for (int y = 0; y <= 3; y++) set(l, c.offset(f[0], y, f[1]), Blocks.CONCRETE.red());
		set(l, c.offset(0, 0, 2), Blocks.AIR);
		set(l, c.offset(0, 1, 2), Blocks.AIR); // door
		for (int y = 0; y <= 10; y++) set(l, c.offset(0, y, 0), Blocks.LADDER.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.SOUTH));
		return c.above(11);
	}

	/** A colourful planet up in the sky. Returns a spot on top of it. */
	static BlockPos planet(ServerLevel l, BlockPos c) {
		int R = 7;
		for (int dx = -R; dx <= R; dx++)
			for (int dy = -R; dy <= R; dy++)
				for (int dz = -R; dz <= R; dz++) {
					int d2 = dx * dx + dy * dy + dz * dz;
					if (d2 > R * R) continue;
					set(l, c.offset(dx, dy, dz), d2 > (R - 1) * (R - 1) ? RAINBOW[Math.floorMod(dx + dy * 2 + dz, RAINBOW.length)] : Blocks.CONCRETE.purple());
				}
		return c.above(R + 1);
	}

	/** A maze of leaf hedges with a gold block (and a chest) in the middle. Returns the entrance. */
	static BlockPos maze(ServerLevel l, BlockPos c, net.minecraft.util.RandomSource r) {
		int N = 10, S = 2 * N + 1; // cells
		boolean[][] open = new boolean[S][S];
		java.util.ArrayDeque<int[]> stack = new java.util.ArrayDeque<>();
		open[1][1] = true;
		stack.push(new int[] {1, 1});
		int[][] dirs = {{2, 0}, {-2, 0}, {0, 2}, {0, -2}};
		while (!stack.isEmpty()) {
			int[] cur = stack.peek();
			java.util.List<int[]> next = new java.util.ArrayList<>();
			for (int[] d : dirs) {
				int nx = cur[0] + d[0], nz = cur[1] + d[1];
				if (nx > 0 && nz > 0 && nx < S - 1 && nz < S - 1 && !open[nx][nz]) next.add(new int[] {nx, nz, d[0] / 2, d[1] / 2});
			}
			if (next.isEmpty()) { stack.pop(); continue; }
			int[] n = next.get(r.nextInt(next.size()));
			open[cur[0] + n[2]][cur[1] + n[3]] = true;
			open[n[0]][n[1]] = true;
			stack.push(new int[] {n[0], n[1]});
		}
		open[0][1] = true; // entrance
		BlockPos o = c.offset(-S, 0, -S);
		BlockState hedge = Blocks.OAK_LEAVES.defaultBlockState().setValue(BlockStateProperties.PERSISTENT, true);
		for (int x = 0; x < S; x++)
			for (int z = 0; z < S; z++)
				for (int dx = 0; dx < 2; dx++)
					for (int dz = 0; dz < 2; dz++) {
						BlockPos p = o.offset(x * 2 + dx, 0, z * 2 + dz);
						set(l, p, Blocks.GRASS_BLOCK);
						for (int y = 1; y <= 3; y++) set(l, p.above(y), open[x][z] ? Blocks.AIR.defaultBlockState() : hedge);
					}
		BlockPos mid = o.offset(N * 2 + (N % 2 == 0 ? 2 : 0), 0, N * 2 + (N % 2 == 0 ? 2 : 0));
		// make sure the middle is a reachable open cell
		int mx = N % 2 == 1 ? N : N - 1;
		BlockPos goal = o.offset(mx * 2, 1, mx * 2);
		set(l, goal, Blocks.CHEST.defaultBlockState());
		if (l.getBlockEntity(goal) instanceof net.minecraft.world.Container box) {
			box.setItem(13, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIAMOND, 5));
			box.setItem(4, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.CAKE));
		}
		set(l, goal.below(), Blocks.GOLD_BLOCK);
		return o.offset(0, 1, 2);
	}

	/** A floating square of coloured wool for "the floor is lava". Returns the blocks (to remove later). */
	static java.util.List<BlockPos> lavaFloor(ServerLevel l, BlockPos c) {
		java.util.List<BlockPos> out = new java.util.ArrayList<>();
		for (int dx = -5; dx <= 5; dx++)
			for (int dz = -5; dz <= 5; dz++) {
				BlockPos p = c.offset(dx, 0, dz);
				set(l, p, RAINBOW[Math.floorMod(dx * 3 + dz, RAINBOW.length)]);
				out.add(p);
			}
		return out;
	}

	/** A pixel portrait (8x8 face) in wool, standing in front of you. */
	static void portrait(ServerLevel l, Vec3 pos, Vec3 look) {
		String[] face = {"HHHHHHHH", "HHHHHHHH", "SSSSSSSS", "SWESSEWS", "SSSNNSSS", "SSMMMMSS", "SSSSSSSS", "SSSSSSSS"};
		Vec3 d = look.multiply(1, 0, 1).normalize(), side = new Vec3(-d.z, 0, d.x);
		int bx = (int) Math.floor(pos.x + d.x * 7), bz = (int) Math.floor(pos.z + d.z * 7);
		int by = ground(l, bx, bz);
		for (int row = 0; row < 8; row++)
			for (int col = 0; col < 8; col++) {
				Block b = switch (face[row].charAt(col)) {
					case 'H' -> Blocks.WOOL.brown();
					case 'W' -> Blocks.WOOL.white();
					case 'E' -> Blocks.WOOL.blue();
					case 'N' -> Blocks.TERRACOTTA;
					case 'M' -> Blocks.WOOL.red();
					default -> Blocks.WOOL.orange();
				};
				for (int sx = 0; sx < 2; sx++)
					for (int sy = 0; sy < 2; sy++) {
						double s = col * 2 + sx - 8;
						set(l, new BlockPos((int) Math.floor(bx + side.x * s), by + 16 - (row * 2 + sy), (int) Math.floor(bz + side.z * s)), b);
					}
			}
	}

	/** Fills the eyes of an end portal frame near `near` and opens the portal. Returns true if found. */
	static boolean openEndPortal(ServerLevel l, BlockPos near) {
		java.util.List<BlockPos> frames = new java.util.ArrayList<>();
		for (BlockPos p : BlockPos.betweenClosed(near.offset(-40, -30, -40), near.offset(40, 20, 40)))
			if (l.getBlockState(p).is(Blocks.END_PORTAL_FRAME)) frames.add(p.immutable());
		if (frames.size() < 8) return false;
		int sx = 0, sz = 0, y = frames.get(0).getY();
		for (BlockPos f : frames) {
			l.setBlock(f, l.getBlockState(f).setValue(BlockStateProperties.EYE, true), Block.UPDATE_ALL);
			sx += f.getX();
			sz += f.getZ();
		}
		int cx = Math.round(sx / (float) frames.size()), cz = Math.round(sz / (float) frames.size());
		for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) l.setBlock(new BlockPos(cx + dx, y, cz + dz), Blocks.END_PORTAL.defaultBlockState(), Block.UPDATE_ALL);
		return true;
	}
}
