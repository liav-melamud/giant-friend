package com.liav.giant;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.network.Filterable;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.WrittenBookContent;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * The giant's house where she keeps you when she "kidnaps" you. It grows with her size.
 * Inside: an iron-bar cage, a library (bookshelves + a chest of story books and toys), a games corner
 * (chessboard floor, note blocks, jukebox), her bed, and the battle arena - three buttons for
 * rock / paper / scissors. Every block it replaces is remembered; {@link #restore} puts the world back.
 */
final class Hideout {
	final BlockPos center; // floor level, middle of the house
	final int half, height;
	private final Map<Long, BlockState> original = new LinkedHashMap<>();
	private int cursor; // how far the building got
	private boolean built;

	private Hideout(BlockPos center, int half, int height) {
		this.center = center;
		this.half = half;
		this.height = height;
	}

	/** A house that fits her: about 2.4x her size wide, a bit taller than her. */
	static Hideout plan(ServerLevel level, BlockPos near, double giantSize) {
		int ground = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, near.getX(), near.getZ());
		int half = (int) Math.max(12, Math.min(32, Math.round(giantSize * 1.2)));
		int height = (int) Math.max(21, Math.min(64, Math.round(giantSize * 2.2) + 1));
		return new Hideout(new BlockPos(near.getX(), ground - 1, near.getZ()), half, height);
	}

	boolean built() { return built; }

	// ---- layout (offsets from the floor centre) ----

	private int cellX0() { return -half + 3; }
	private int cellX1() { return -half + 5; }
	private static final int CELL_Z0 = -1, CELL_Z1 = 1, CELL_TOP = 3;

	// arena: a red-and-white floor next to the cage, you stand at P, three buttons in front of you
	private int arenaX0() { return -half + 2; }
	private int arenaX1() { return -half + 12; }
	private static final int ARENA_Z0 = 3, ARENA_Z1 = 9;
	private int pillarX() { return -half + 6; }
	static final int[] BUTTON_Z = {4, 6, 8}; // rock, paper, scissors

	private static BlockState btn(Block b) {
		return b.defaultBlockState().setValue(BlockStateProperties.ATTACH_FACE, AttachFace.WALL)
				.setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.WEST);
	}

	/** What should be at this offset from the floor centre. */
	private BlockState wanted(int dx, int dy, int dz) {
		int H = half;
		boolean wall = Math.abs(dx) == H || Math.abs(dz) == H;
		boolean corner = Math.abs(dx) == H && Math.abs(dz) == H;
		boolean arena = dx >= arenaX0() && dx <= arenaX1() && dz >= ARENA_Z0 && dz <= ARENA_Z1;
		boolean chess = dx >= 2 && dx <= 9 && dz >= -H + 2 && dz <= -H + 9;
		if (dy == 0) {
			if (arena) {
				boolean border = dx == arenaX0() || dx == arenaX1() || dz == ARENA_Z0 || dz == ARENA_Z1;
				return (border ? Blocks.CONCRETE.red() : Blocks.CONCRETE.white()).defaultBlockState();
			}
			if (chess) return (((dx + dz) & 1) == 0 ? Blocks.CONCRETE.black() : Blocks.CONCRETE.white()).defaultBlockState();
			if (dx % 6 == 0 && dz % 6 == 0 && !inCage(dx, dz)) return Blocks.SEA_LANTERN.defaultBlockState(); // light
			if (Math.abs(dx) <= 7 && Math.abs(dz) <= 7) return Blocks.WOOL.pink().defaultBlockState();          // carpet
			return Blocks.OAK_PLANKS.defaultBlockState();
		}
		if (dy == height) return (dx % 6 == 0 && dz % 6 == 0) ? Blocks.SEA_LANTERN.defaultBlockState() : Blocks.CONCRETE.white().defaultBlockState();
		if (corner) return Blocks.CONCRETE.white().defaultBlockState();
		if (wall) {
			int along = Math.abs(dx) == H ? dz : dx;
			int winLo = Math.max(6, height / 4), winHi = Math.max(14, height * 2 / 3);
			boolean window = dy >= winLo && dy <= winHi && Math.floorMod(along, 8) >= 3 && Math.floorMod(along, 8) <= 6;
			return window ? Blocks.STAINED_GLASS.pink().defaultBlockState() : Blocks.CONCRETE.pink().defaultBlockState();
		}
		// the cage: bars on 3 sides and on top; the 4th side faces her - she is the door
		if (dx >= cellX0() - 1 && dx <= cellX1() + 1 && dz >= CELL_Z0 - 1 && dz <= CELL_Z1 + 1 && dy <= CELL_TOP + 1) {
			boolean roof = dy == CELL_TOP + 1;
			boolean side = dx == cellX0() - 1 || dz == CELL_Z0 - 1 || dz == CELL_Z1 + 1;
			if (roof || side) return Blocks.IRON_BARS.defaultBlockState();
			if (dy == CELL_TOP && dx == cellX0() && dz == 0)
				return Blocks.LANTERN.defaultBlockState().setValue(net.minecraft.world.level.block.LanternBlock.HANGING, true);
			return Blocks.AIR.defaultBlockState();
		}
		// arena: 3 pillars with a button each (rock = cobblestone, paper = white wool, scissors = iron)
		for (int i = 0; i < 3; i++) {
			if (dz != BUTTON_Z[i]) continue;
			if (dx == pillarX() && (dy == 1 || dy == 2))
				return (i == 0 ? Blocks.COBBLESTONE : i == 1 ? Blocks.WOOL.white() : Blocks.IRON_BLOCK).defaultBlockState();
			if (dx == pillarX() - 1 && dy == 2)
				return btn(i == 0 ? Blocks.STONE_BUTTON : i == 1 ? Blocks.BIRCH_BUTTON : Blocks.POLISHED_BLACKSTONE_BUTTON);
		}
		// library: bookshelves along the east wall
		if (dx == H - 1 && dz >= -H + 2 && dz <= -4 && dy <= 4) return Blocks.BOOKSHELF.defaultBlockState();
		// games corner: note blocks and a jukebox next to the chessboard
		if (dy == 1 && dz == -H + 1 && dx >= 2 && dx <= 5) return Blocks.NOTE_BLOCK.defaultBlockState();
		if (dy == 1 && dz == -H + 1 && dx == 6) return Blocks.JUKEBOX.defaultBlockState();
		// a little table with a crafting table
		if (dy == 1 && dx == H - 3 && dz == 2) return Blocks.CRAFTING_TABLE.defaultBlockState();
		return Blocks.AIR.defaultBlockState();
	}

	private boolean inCage(int dx, int dz) {
		return dx >= cellX0() - 1 && dx <= cellX1() + 1 && dz >= CELL_Z0 - 1 && dz <= CELL_Z1 + 1;
	}

	private int side() { return 2 * half + 1; }
	private int total() { return side() * side() * (height + 1); }

	/** Builds a few thousand blocks per tick. Returns true when the house is finished. */
	boolean buildStep(ServerLevel level, int perTick) {
		int side = side(), layer = side * side, total = total();
		for (int n = 0; n < perTick && cursor < total; n++, cursor++) {
			int dy = cursor / layer, rest = cursor % layer;
			int dx = rest / side - half, dz = rest % side - half;
			put(level, center.offset(dx, dy, dz), wanted(dx, dy, dz));
		}
		if (cursor >= total && !built) {
			built = true;
			furnish(level);
		}
		return built;
	}

	private BlockPos chestPos() { return center.offset(half - 2, 1, -2); }

	/** The chest in the library: story books, toys and snacks. */
	private void furnish(ServerLevel level) {
		BlockPos c = chestPos();
		put(level, c, Blocks.CHEST.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.WEST));
		if (level.getBlockEntity(c) instanceof Container box) {
			box.setItem(0, book("הענקית והחבר הקטן", List.of(
					"פעם, בעולם של קוביות, גרה ענקית ורודה. היא הייתה גבוהה כמו הר, אבל הלב שלה היה עוד יותר גדול.",
					"יום אחד היא מצאה חבר קטן. הוא היה קטן כמו האגודל שלה, אבל אמיץ כמו אריה!",
					"מאז הם עושים הכל ביחד: מטיילים, נלחמים במפלצות, ואוכלים הרבה עוגיות. סוף. 💕")));
			box.setItem(1, book("איך לברוח מהענקית", List.of(
					"סוד מספר 1: לשחק איתה. היא מתעייפת אחרי כמה משחקים...",
					"סוד מספר 2: לנצח אותה בזירה! אבן, נייר או מספריים - לחצו על הכפתור הנכון בזמן!",
					"סוד מספר 3: כשהיא קטנה - היא לא יכולה לעצור אתכם 😉")));
			box.setItem(2, book("חידות של הענקית", List.of(
					"מה גדול, ורוד, ואוהב עוגיות? ...אני! 😄",
					"מה הולך למעלה ולמטה ולא זז? מדרגות! 🪜",
					"מה יש לו שיניים אבל הוא לא נושך? מסרק! 🪮")));
			box.setItem(4, new ItemStack(Items.COOKIE, 16));
			box.setItem(5, new ItemStack(Items.CAKE, 1));
			box.setItem(6, new ItemStack(Items.FIREWORK_ROCKET, 16));
			box.setItem(7, new ItemStack(Items.SNOWBALL, 16));
			box.setItem(8, new ItemStack(Items.MUSIC_DISC_CAT, 1));
		}
	}

	private static ItemStack book(String title, List<String> pages) {
		ItemStack b = new ItemStack(Items.WRITTEN_BOOK);
		b.set(DataComponents.WRITTEN_BOOK_CONTENT, new WrittenBookContent(Filterable.passThrough(title), "הענקית", 0,
				pages.stream().map(p -> Filterable.passThrough((Component) Component.literal(p))).toList(), true));
		return b;
	}

	private void put(ServerLevel level, BlockPos p, BlockState st) {
		BlockState now = level.getBlockState(p);
		if (now == st || now.is(Blocks.BEDROCK) || level.getBlockEntity(p) != null) return; // never touch chests etc.
		original.putIfAbsent(p.asLong(), now);
		level.setBlock(p, st, Block.UPDATE_CLIENTS);
	}

	/** Puts back any cage bars you broke. */
	void repairCage(ServerLevel level) {
		for (int dx = cellX0() - 1; dx <= cellX1() + 1; dx++)
			for (int dz = CELL_Z0 - 1; dz <= CELL_Z1 + 1; dz++)
				for (int dy = 1; dy <= CELL_TOP + 1; dy++) {
					BlockState st = wanted(dx, dy, dz);
					BlockPos p = center.offset(dx, dy, dz);
					if (st.is(Blocks.IRON_BARS) && !level.getBlockState(p).is(Blocks.IRON_BARS)) put(level, p, st);
				}
	}

	/** Takes the house away and puts the world back like before. */
	void restore(ServerLevel level) {
		// empty her chest first, so nothing spills out
		if (original.containsKey(chestPos().asLong()) && level.getBlockEntity(chestPos()) instanceof Container box) box.clearContent();
		for (var e : original.entrySet()) level.setBlock(BlockPos.of(e.getKey()), e.getValue(), Block.UPDATE_CLIENTS);
		original.clear();
	}

	// ---- the arena ----

	/** Which button (0 rock, 1 paper, 2 scissors) is pressed right now, or -1. Un-presses it. */
	int pressedButton(ServerLevel level) {
		for (int i = 0; i < 3; i++) {
			BlockPos b = center.offset(pillarX() - 1, 2, BUTTON_Z[i]);
			BlockState st = level.getBlockState(b);
			if (st.hasProperty(BlockStateProperties.POWERED) && st.getValue(BlockStateProperties.POWERED)) {
				level.setBlock(b, st.setValue(BlockStateProperties.POWERED, false), Block.UPDATE_ALL);
				return i;
			}
		}
		return -1;
	}

	Vec3 arenaPlayerSpot() { return new Vec3(center.getX() + pillarX() - 2.5, center.getY() + 1, center.getZ() + 6.5); }

	Vec3 arenaGiantSpot(double halfWidth) {
		return new Vec3(center.getX() + pillarX() + 2 + halfWidth, center.getY() + 1, center.getZ() + 6.5);
	}

	AABB arena() {
		return new AABB(center.getX() + arenaX0(), center.getY() + 1, center.getZ() + ARENA_Z0,
				center.getX() + pillarX() - 1, center.getY() + 5, center.getZ() + ARENA_Z1 + 1);
	}

	// ---- sleeping: her bed, and the door that is open only while she sleeps ----

	/** Puts her big pink bed down (2 blocks - she lies along it) and returns the head position. */
	BlockPos placeBed(ServerLevel level) {
		BlockPos head = center.offset(5, 1, half - 3), foot = head.north();
		BlockState bed = Blocks.BED.pink().defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.SOUTH);
		put(level, foot, bed.setValue(BlockStateProperties.BED_PART, BedPart.FOOT));
		put(level, head, bed.setValue(BlockStateProperties.BED_PART, BedPart.HEAD));
		return head;
	}

	void setDoor(ServerLevel level, boolean open) {
		for (int dx = -half + 4; dx <= -half + 6; dx++)
			for (int dy = 1; dy <= 3; dy++)
				put(level, center.offset(dx, dy, -half), open ? Blocks.AIR.defaultBlockState() : wanted(dx, dy, -half));
	}

	/** How far (in blocks, along x or z) a spot is from the middle of the house. */
	double distanceFromMiddle(Vec3 p) {
		return Math.max(Math.abs(p.x - (center.getX() + 0.5)), Math.abs(p.z - (center.getZ() + 0.5)));
	}

	// ---- places ----

	Vec3 cellCenter() {
		return new Vec3(center.getX() + (cellX0() + cellX1()) / 2.0 + 0.5, center.getY() + 1, center.getZ() + 0.5);
	}

	AABB cell() {
		return new AABB(center.getX() + cellX0(), center.getY() + 1, center.getZ() + CELL_Z0,
				center.getX() + cellX1() + 1, center.getY() + CELL_TOP + 1, center.getZ() + CELL_Z1 + 1).inflate(0.4, 0.5, 0.4);
	}

	/** Where she stands: right in front of the open side of the cage. */
	Vec3 guardSpot(double halfWidth) {
		return new Vec3(center.getX() + cellX1() + 1 + halfWidth + 0.4, center.getY() + 1, center.getZ() + 0.5);
	}

	// ---- saving ----

	void save(ValueOutput out) {
		out.putLong("Center", center.asLong());
		out.putInt("Cursor", cursor);
		out.putInt("Half", half);
		out.putInt("Height", height);
		int[] pos = new int[original.size()], ids = new int[original.size()];
		int i = 0;
		for (var e : original.entrySet()) {
			BlockPos p = BlockPos.of(e.getKey());
			int dx = p.getX() - center.getX() + 64, dy = p.getY() - center.getY() + 64, dz = p.getZ() - center.getZ() + 64;
			pos[i] = (dx << 16) | (dy << 8) | dz;
			ids[i++] = Block.getId(e.getValue());
		}
		out.putIntArray("Pos", pos);
		out.putIntArray("Ids", ids);
	}

	static Hideout load(ValueInput in) {
		var c = in.getLong("Center");
		if (c.isEmpty()) return null;
		Hideout h = new Hideout(BlockPos.of(c.get()), in.getIntOr("Half", 12), in.getIntOr("Height", 21));
		h.cursor = in.getIntOr("Cursor", 0);
		h.built = h.cursor >= h.total();
		int[] pos = in.getIntArray("Pos").orElse(new int[0]), ids = in.getIntArray("Ids").orElse(new int[0]);
		for (int i = 0; i < Math.min(pos.length, ids.length); i++) {
			int dx = (pos[i] >> 16 & 0xFF) - 64, dy = (pos[i] >> 8 & 0xFF) - 64, dz = (pos[i] & 0xFF) - 64;
			h.original.put(h.center.offset(dx, dy, dz).asLong(), Block.stateById(ids[i]));
		}
		return h;
	}
}
