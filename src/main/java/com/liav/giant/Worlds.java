package com.liav.giant;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/** Little worlds she builds: hospital, party, sea with a submarine, candy land, time scenes, sky fort, dream, stage, hill. */
final class Worlds {
	private static final Block[] COLORS = {Blocks.CONCRETE.red(), Blocks.CONCRETE.orange(), Blocks.CONCRETE.yellow(),
			Blocks.CONCRETE.lime(), Blocks.CONCRETE.lightBlue(), Blocks.CONCRETE.purple(), Blocks.CONCRETE.pink()};

	private static void set(ServerLevel l, BlockPos p, Block b) { Builder.set(l, p, b); }

	private static void box(ServerLevel l, BlockPos c, int x1, int y1, int z1, int x2, int y2, int z2, Block b) {
		for (int x = x1; x <= x2; x++) for (int y = y1; y <= y2; y++) for (int z = z1; z <= z2; z++) set(l, c.offset(x, y, z), b);
	}

	private static void chest(ServerLevel l, BlockPos p, ItemStack... items) {
		set(l, p, Blocks.CHEST);
		if (l.getBlockEntity(p) instanceof Container c) for (int i = 0; i < items.length; i++) c.setItem(i * 2 + 1, items[i]);
	}

	static void hospital(ServerLevel l, BlockPos c) {
		Builder.clear(l, c.offset(-8, 1, -6), c.offset(16, 8, 6));
		box(l, c, -7, 0, -5, 7, 0, 5, Blocks.CONCRETE.lightGray());
		for (int x = -7; x <= 7; x++)
			for (int z = -5; z <= 5; z++) {
				set(l, c.offset(x, 6, z), Blocks.CONCRETE.white());
				boolean wall = Math.abs(x) == 7 || Math.abs(z) == 5;
				if (!wall) continue;
				for (int y = 1; y <= 5; y++) {
					boolean door = z == 5 && Math.abs(x) <= 1 && y <= 3, window = y >= 2 && y <= 3 && Math.abs(x) % 3 == 0 && Math.abs(z) == 5 && Math.abs(x) > 1;
					set(l, c.offset(x, y, z), door ? Blocks.AIR : window ? Blocks.GLASS : Blocks.CONCRETE.white());
				}
			}
		// red cross over the door
		box(l, c, -1, 7, 5, 1, 7, 5, Blocks.CONCRETE.red());
		box(l, c, 0, 6, 5, 0, 8, 5, Blocks.CONCRETE.red());
		// three beds
		var bed = Blocks.BED.white().defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH);
		for (int x = -5; x <= 5; x += 5) {
			Builder.set(l, c.offset(x, 1, -2), bed.setValue(BlockStateProperties.BED_PART, net.minecraft.world.level.block.state.properties.BedPart.FOOT));
			Builder.set(l, c.offset(x, 1, -3), bed.setValue(BlockStateProperties.BED_PART, net.minecraft.world.level.block.state.properties.BedPart.HEAD));
		}
		chest(l, c.offset(-6, 1, 4), new ItemStack(Items.GOLDEN_APPLE, 2), new ItemStack(Items.COOKIE, 8), new ItemStack(Items.PAPER, 4));
		set(l, c.offset(0, 5, 0), Blocks.SEA_LANTERN);
		// ambulance
		box(l, c, 10, 2, -2, 14, 4, 2, Blocks.CONCRETE.white());
		box(l, c, 15, 2, -2, 15, 3, 2, Blocks.CONCRETE.white());
		box(l, c, 15, 3, -1, 15, 3, 1, Blocks.STAINED_GLASS.lightBlue());
		box(l, c, 11, 3, 2, 13, 3, 2, Blocks.CONCRETE.red());
		box(l, c, 12, 2, 2, 12, 4, 2, Blocks.CONCRETE.red());
		set(l, c.offset(11, 5, 0), Blocks.CONCRETE.red());
		set(l, c.offset(13, 5, 0), Blocks.CONCRETE.blue());
		for (int x : new int[] {10, 14}) for (int z : new int[] {-2, 2}) set(l, c.offset(x, 1, z), Blocks.CONCRETE.black());
	}

	/** A giant birthday cake, balloons and a gift chest. */
	static void birthday(ServerLevel l, BlockPos c) {
		Builder.clear(l, c.offset(-9, 1, -9), c.offset(9, 10, 9));
		for (int tier = 0; tier < 3; tier++) {
			int r = 3 - tier;
			box(l, c, -r, 1 + tier * 2, -r, r, 1 + tier * 2, r, Blocks.CONCRETE.brown());
			box(l, c, -r, 2 + tier * 2, -r, r, 2 + tier * 2, r, tier == 1 ? Blocks.WOOL.pink() : Blocks.WOOL.white());
		}
		set(l, c.offset(0, 7, 0), Blocks.CAKE);
		for (int i = 0; i < 8; i++) {
			double a = i * Math.PI / 4;
			BlockPos b = c.offset((int) Math.round(Math.cos(a) * 7), 0, (int) Math.round(Math.sin(a) * 7));
			for (int y = 1; y <= 3; y++) set(l, b.above(y), Blocks.OAK_FENCE);
			box(l, b, 0, 4, 0, 0, 5, 0, COLORS[i % COLORS.length]);
		}
		chest(l, c.offset(0, 1, 6), new ItemStack(Items.DIAMOND, 5), new ItemStack(Items.COOKIE, 16), new ItemStack(Items.FIREWORK_ROCKET, 12), new ItemStack(Items.NAME_TAG, 2));
	}

	/** A glass "sea" with a yellow submarine and sunken treasure. Returns the spot inside the water near the sub. */
	static BlockPos sea(ServerLevel l, BlockPos c) {
		Builder.clear(l, c.offset(-10, 1, -8), c.offset(10, 12, 8));
		for (int x = -9; x <= 9; x++)
			for (int z = -7; z <= 7; z++) {
				set(l, c.offset(x, 0, z), Blocks.SAND);
				boolean wall = Math.abs(x) == 9 || Math.abs(z) == 7;
				for (int y = 1; y <= 9; y++) set(l, c.offset(x, y, z), wall ? Blocks.STAINED_GLASS.lightBlue() : Blocks.WATER);
			}
		for (int x : new int[] {-7, -4, 5, 7}) {
			set(l, c.offset(x, 0, 5), Blocks.SEA_LANTERN);
			set(l, c.offset(x, 1, -5), Blocks.PRISMARINE);
			set(l, c.offset(x, 2, -5), Blocks.PRISMARINE);
		}
		// submarine
		for (int x = -4; x <= 3; x++)
			for (int y = 4; y <= 6; y++)
				for (int z = -2; z <= 0; z++) {
					boolean window = y == 5 && z == 0 && x % 2 == 0;
					set(l, c.offset(x, y, z), window ? Blocks.GLASS : Blocks.CONCRETE.yellow());
				}
		set(l, c.offset(0, 7, -1), Blocks.CONCRETE.yellow());
		set(l, c.offset(0, 8, -1), Blocks.IRON_BLOCK);
		set(l, c.offset(-5, 5, -1), Blocks.IRON_BLOCK);
		chest(l, c.offset(6, 1, 2), new ItemStack(Items.GOLD_INGOT, 12), new ItemStack(Items.DIAMOND, 4), new ItemStack(Items.EMERALD, 8), new ItemStack(Items.HEART_OF_THE_SEA));
		set(l, c.offset(6, 1, 1), Blocks.GOLD_BLOCK);
		return c.offset(0, 4, -5);
	}

	static void candyLand(ServerLevel l, BlockPos c) {
		Builder.clear(l, c.offset(-16, 1, -12), c.offset(16, 14, 12));
		Block[] floor = {Blocks.WOOL.pink(), Blocks.WOOL.white()};
		for (int x = -15; x <= 15; x++)
			for (int z = -11; z <= 11; z++) set(l, c.offset(x, 0, z), z >= -1 && z <= 1 ? Blocks.STAINED_GLASS.orange() : floor[Math.floorMod(x / 3 + z / 3, 2)]);
		// chocolate mountains
		for (int[] m : new int[][] {{-10, -7, 5}, {9, -6, 6}, {11, 7, 4}})
			for (int y = 0; y < m[2]; y++) {
				int r = m[2] - 1 - y;
				box(l, c, m[0] - r, 1 + y, m[1] - r, m[0] + r, 1 + y, m[1] + r, y == m[2] - 1 ? Blocks.WOOL.white() : Blocks.CONCRETE.brown());
			}
		// lollipops
		for (int[] s : new int[][] {{-4, 7}, {2, 8}, {-13, 5}, {3, -7}}) {
			for (int y = 1; y <= 5; y++) set(l, c.offset(s[0], y, s[1]), Blocks.QUARTZ_BLOCK);
			for (int dx = -2; dx <= 2; dx++)
				for (int dy = -2; dy <= 2; dy++)
					if (dx * dx + dy * dy <= 5) set(l, c.offset(s[0] + dx, 8 + dy, s[1]), COLORS[Math.floorMod(Math.max(Math.abs(dx), Math.abs(dy)) * 3 + s[0], COLORS.length)]);
		}
		for (int x = -8; x <= 8; x += 4) set(l, c.offset(x, 1, 3), Blocks.CAKE);
		chest(l, c.offset(0, 1, -4), new ItemStack(Items.COOKIE, 32), new ItemStack(Items.SWEET_BERRIES, 16), new ItemStack(Items.PUMPKIN_PIE, 6), new ItemStack(Items.HONEY_BOTTLE, 4));
	}

	private static void dino(ServerLevel l, BlockPos c, Block skin) {
		for (int x : new int[] {-2, 2}) for (int z : new int[] {-1, 1}) box(l, c, x, 1, z, x, 3, z, skin);
		box(l, c, -3, 4, -1, 3, 6, 1, skin);
		box(l, c, 4, 6, 0, 5, 10, 0, skin);
		box(l, c, 4, 11, -1, 7, 12, 1, skin);
		set(l, c.offset(6, 12, 1), Blocks.CONCRETE.black());
		set(l, c.offset(6, 12, -1), Blocks.CONCRETE.black());
		for (int i = 0; i < 4; i++) set(l, c.offset(-4 - i, 5 - i, 0), skin);
		for (int x = -2; x <= 2; x += 2) set(l, c.offset(x, 7, 0), Blocks.CONCRETE.orange());
	}

	/** The time of the dinosaurs. Returns where you arrive. */
	static BlockPos dinoTime(ServerLevel l, BlockPos c) {
		Builder.clear(l, c.offset(-18, 1, -12), c.offset(18, 16, 12));
		for (int x = -17; x <= 17; x++) for (int z = -11; z <= 11; z++) set(l, c.offset(x, 0, z), Blocks.MOSS_BLOCK);
		dino(l, c.offset(-8, 0, -6), Blocks.CONCRETE.green());
		dino(l, c.offset(7, 0, 6), Blocks.CONCRETE.lime());
		for (int[] f : new int[][] {{-14, 4}, {-3, 8}, {12, -7}, {0, -9}, {15, 2}, {-12, -2}}) set(l, c.offset(f[0], 1, f[1]), Blocks.FERN);
		for (int y = 0; y < 7; y++) box(l, c, 12 - (6 - y) / 2, 1 + y, -9 - 0, 12 + (6 - y) / 2, 1 + y, -9, Blocks.CONCRETE.brown());
		set(l, c.offset(12, 8, -9), Blocks.SHROOMLIGHT);
		return c.offset(0, 1, 0);
	}

	/** A city of the future. Returns where you arrive. */
	static BlockPos future(ServerLevel l, BlockPos c) {
		Builder.clear(l, c.offset(-18, 1, -12), c.offset(18, 24, 12));
		for (int x = -17; x <= 17; x++) for (int z = -11; z <= 11; z++) set(l, c.offset(x, 0, z), (x % 5 == 0 || z % 5 == 0) ? Blocks.SEA_LANTERN : Blocks.CONCRETE.black());
		int[][] towers = {{-12, -7, 15}, {-4, -8, 21}, {6, -6, 17}, {13, 5, 20}, {-10, 7, 12}};
		Block[] glass = {Blocks.STAINED_GLASS.cyan(), Blocks.STAINED_GLASS.magenta(), Blocks.STAINED_GLASS.lime()};
		for (int i = 0; i < towers.length; i++) {
			int[] t = towers[i];
			for (int y = 1; y <= t[2]; y++) box(l, c, t[0] - 1, y, t[1] - 1, t[0] + 1, y, t[1] + 1, y % 4 == 0 ? Blocks.PEARLESCENT_FROGLIGHT : glass[i % 3]);
			set(l, c.offset(t[0], t[2] + 1, t[1]), Blocks.END_ROD);
		}
		for (int[] car : new int[][] {{-3, 9, 2}, {7, 12, 4}}) {
			box(l, c, car[0], car[1], car[2], car[0] + 3, car[1], car[2] + 1, Blocks.IRON_BLOCK);
			box(l, c, car[0] + 1, car[1] + 1, car[2], car[0] + 2, car[1] + 1, car[2] + 1, Blocks.STAINED_GLASS.lightBlue());
		}
		return c.offset(0, 1, 0);
	}

	private static void cloud(ServerLevel l, BlockPos c, int r, Block b) {
		for (int x = -r; x <= r; x++)
			for (int z = -r; z <= r; z++) {
				int d = x * x + z * z;
				if (d > r * r) continue;
				set(l, c.offset(x, 0, z), b);
				if (d < (r - 3) * (r - 3)) set(l, c.offset(x, -1, z), b);
			}
	}

	/** A castle on a cloud, with a long ladder from the ground. c = the cloud's middle. */
	static void skyFort(ServerLevel l, BlockPos c) {
		cloud(l, c, 12, Blocks.WOOL.white());
		for (int x = -6; x <= 6; x++)
			for (int z = -6; z <= 6; z++) {
				boolean wall = Math.abs(x) == 6 || Math.abs(z) == 6;
				if (!wall) continue;
				for (int y = 1; y <= 4; y++) {
					boolean door = z == 6 && Math.abs(x) <= 1 && y <= 3;
					set(l, c.offset(x, y, z), door ? Blocks.AIR : Blocks.QUARTZ_BLOCK);
				}
				if ((x + z) % 2 == 0) set(l, c.offset(x, 5, z), Blocks.QUARTZ_BLOCK);
			}
		for (int x : new int[] {-6, 6})
			for (int z : new int[] {-6, 6}) {
				for (int y = 1; y <= 9; y++) set(l, c.offset(x, y, z), Blocks.QUARTZ_BLOCK);
				set(l, c.offset(x, 10, z), Blocks.WOOL.pink());
				set(l, c.offset(x, 11, z), Blocks.END_ROD);
			}
		chest(l, c.offset(0, 1, -4), new ItemStack(Items.DIAMOND, 6), new ItemStack(Items.GOLDEN_APPLE, 3), new ItemStack(Items.FEATHER, 8));
		// ladder from the ground
		int x = c.getX(), z = c.getZ() + 13;
		int ground = Builder.ground(l, x, z);
		for (int y = ground; y <= c.getY(); y++) {
			set(l, new BlockPos(x, y, z), Blocks.OAK_PLANKS);
			Builder.set(l, new BlockPos(x, y, z + 1), Blocks.LADDER.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.SOUTH));
		}
		box(l, c, -1, 0, 11, 1, 0, 12, Blocks.OAK_PLANKS);
	}

	/** Her dream: pink clouds and floating silly things. */
	static void dream(ServerLevel l, BlockPos c) {
		cloud(l, c, 10, Blocks.WOOL.pink());
		cloud(l, c.offset(17, 2, 0), 5, Blocks.WOOL.lightBlue());
		cloud(l, c.offset(-17, 3, 4), 5, Blocks.WOOL.white());
		for (int x = 10; x <= 12; x++) set(l, c.offset(x, 1, 0), Blocks.WOOL.yellow());
		for (int x = -12; x <= -10; x++) set(l, c.offset(x, 1 + (-10 - x), 2), Blocks.WOOL.yellow());
		// floating cake, floating bed-sized cookie, a flying house of candy
		box(l, c, -2, 6, -7, 0, 6, -5, Blocks.CONCRETE.brown());
		set(l, c.offset(-1, 7, -6), Blocks.CAKE);
		box(l, c, 5, 8, 5, 7, 8, 7, Blocks.CONCRETE.orange());
		box(l, c, 5, 9, 5, 7, 10, 7, Blocks.STAINED_GLASS.magenta());
		box(l, c, 5, 11, 5, 7, 11, 7, Blocks.WOOL.red());
		for (int i = 0; i < 18; i++) {
			double a = i * Math.PI / 9;
			set(l, c.offset((int) Math.round(Math.cos(a) * 13), 6 + i % 4, (int) Math.round(Math.sin(a) * 13)), i % 2 == 0 ? Blocks.PEARLESCENT_FROGLIGHT : Blocks.OCHRE_FROGLIGHT);
		}
		chest(l, c.offset(0, 1, -3), new ItemStack(Items.AMETHYST_SHARD, 8), new ItemStack(Items.GLOWSTONE_DUST, 8), new ItemStack(Items.CAKE));
	}

	/** A small stage with a red curtain. */
	static void stage(ServerLevel l, BlockPos c) {
		Builder.clear(l, c.offset(-7, 1, -4), c.offset(7, 8, 4));
		box(l, c, -6, 0, -3, 6, 0, 3, Blocks.OAK_PLANKS);
		box(l, c, -6, 1, -3, 6, 6, -3, Blocks.WOOL.red());
		for (int x : new int[] {-6, 6}) { box(l, c, x, 1, 3, x, 5, 3, Blocks.OAK_FENCE); set(l, c.offset(x, 6, 3), Blocks.SEA_LANTERN); }
		for (int x = -6; x <= 6; x += 3) set(l, c.offset(x, 7, -3), Blocks.SHROOMLIGHT);
	}

	/** A colorful hill for King of the Hill. Returns the top spot. */
	static BlockPos hill(ServerLevel l, BlockPos c) {
		Builder.clear(l, c.offset(-6, 1, -6), c.offset(6, 8, 6));
		for (int i = 0; i < 5; i++) box(l, c, -5 + i, 1 + i, -5 + i, 5 - i, 1 + i, 5 - i, COLORS[i % COLORS.length]);
		set(l, c.offset(0, 5, 0), Blocks.GOLD_BLOCK);
		return c.offset(0, 6, 0);
	}
}
