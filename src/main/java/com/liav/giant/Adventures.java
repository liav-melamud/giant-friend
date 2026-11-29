package com.liav.giant;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.Vec3;

/**
 * Places and adventures: an underwater city, the moon, a snow land, a crystal cave, a water park,
 * an upside-down house, a train between them and a hot air balloon. "תבטלי" removes a place.
 */
final class Adventures {
	private Adventures() {}

	private static final Map<UUID, Vec3> earth = new HashMap<>();

	static boolean chat(GiantEntity g, ServerPlayer p, String t) {
		ServerLevel l = p.level();
		if (has(t, "עיר מתחת למים", "עיר תת ימית", "underwater city")) underwater(g, p, l);
		else if (has(t, "חזרה מהירח", "back from the moon")) comeBack(g, p);
		else if (has(t, "טיול לירח", "trip to the moon")) moon(g, p, l);
		else if (has(t, "ארץ השלג", "ארץ שלג", "snow land", "snowland")) snowLand(g, p, l);
		else if (has(t, "מערת קריסטלים", "מערת הקריסטלים", "crystal cave")) crystalCave(g, p, l);
		else if (has(t, "פארק מים", "water park")) waterPark(g, p, l);
		else if (has(t, "בית הפוך", "עולם הפוך", "upside down")) upsideDown(g, p, l);
		else if (has(t, "ברכבת", "הרכבת של המקומות", "take the train")) train(g, p);
		else if (has(t, "כדור פורח", "hot air balloon")) Activity.start(g, p, new Balloon());
		else return false;
		return true;
	}

	static boolean has(String t, String... words) {
		for (String w : words) if (t.contains(w)) return true;
		return false;
	}

	/** Puts a block only into air, plants or water, and remembers it for "undo". */
	static void soft(ServerLevel l, BlockPos pos, BlockState s) {
		if (l.getBlockState(pos).canBeReplaced()) Builder.set(l, pos, s);
	}

	private static void soft(ServerLevel l, BlockPos pos, Block b) { soft(l, pos, b.defaultBlockState()); }

	/** The middle of a free spot in front of you, on the ground. */
	private static BlockPos site(ServerPlayer p, int dist) {
		return Builder.ahead(p.level(), p.position(), p.getLookAngle(), dist);
	}

	private static void built(GiantEntity g, ServerPlayer p, ServerLevel l, String name, BlockPos door, String line) {
		History.push(l, Builder.stopRecord());
		remember(p, name, door);
		g.swingNow();
		l.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 1f, 1f);
		g.say(line);
		g.progressEvent(p, "גילינו מקום חדש", 8, "builds");
	}

	// ---------- under the sea (a giant aquarium with houses) ----------

	private static void underwater(GiantEntity g, ServerPlayer p, ServerLevel l) {
		BlockPos c = site(p, 16);
		Builder.record();
		int R = 9, H = 9;
		for (int x = -R; x <= R; x++)
			for (int z = -R; z <= R; z++) {
				boolean wall = Math.abs(x) == R || Math.abs(z) == R;
				soft(l, c.offset(x, 0, z), (x * 7 + z * 3 & 15) == 0 ? Blocks.SEA_LANTERN : Blocks.SANDSTONE);
				for (int y = 1; y <= H; y++) soft(l, c.offset(x, y, z), wall ? Blocks.GLASS : Blocks.WATER);
			}
		// four little houses full of air, each with a door that keeps the water out
		for (int[] h : new int[][] {{-5, -5}, {5, -5}, {-5, 5}, {5, 5}}) {
			BlockPos o = c.offset(h[0], 1, h[1]);
			for (int x = -2; x <= 2; x++)
				for (int z = -2; z <= 2; z++)
					for (int y = 0; y <= 3; y++) {
						boolean shell = Math.abs(x) == 2 || Math.abs(z) == 2 || y == 3;
						Builder.set(l, o.offset(x, y, z), shell ? (y == 3 ? Blocks.PRISMARINE_BRICKS : Blocks.GLASS).defaultBlockState()
								: Blocks.AIR.defaultBlockState());
					}
			Direction face = h[1] < 0 ? Direction.SOUTH : Direction.NORTH;
			BlockPos door = o.relative(face, 2);
			BlockState d = Blocks.OAK_DOOR.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, face.getOpposite());
			l.setBlock(door, Blocks.AIR.defaultBlockState(), 2);
			Builder.set(l, door, d.setValue(BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.LOWER));
			Builder.set(l, door.above(), d.setValue(BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.UPPER));
			Builder.set(l, o, Blocks.CARPET.lightBlue().defaultBlockState());
		}
		for (int i = -3; i <= 3; i += 3) soft(l, c.offset(i, H, 0), Blocks.AIR);
		// a ladder up the front so you can jump in from the top
		Direction toYou = p.getDirection().getOpposite();
		for (int y = 0; y <= H; y++)
			soft(l, c.relative(toYou, R + 1).above(y), Blocks.LADDER.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, toYou));
		p.addEffect(new MobEffectInstance(MobEffects.WATER_BREATHING, 20 * 600, 0));
		p.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, 20 * 600, 0));
		for (int i = 0; i < 6; i++) {
			var fish = EntityTypes.TROPICAL_FISH.create(l, EntitySpawnReason.COMMAND);
			if (fish == null) continue;
			fish.snapTo(c.getX() + 0.5 + (i - 3), c.getY() + 7, c.getZ() + 0.5, 0, 0);
			fish.setPersistenceRequired();
			l.addFreshEntity(fish);
		}
		built(g, p, l, "העיר מתחת למים", c.relative(toYou, R + 2),
				"🌊🏙️ בניתי עיר מתחת למים! תטפס בסולם ותקפוץ מלמעלה. נתתי לך לנשום מתחת למים 🐠 (\"תבטלי\" מוחק)");
	}

	// ---------- the moon ----------

	private static void moon(GiantEntity g, ServerPlayer p, ServerLevel l) {
		// far to the side, so the moon never hangs over your house
		BlockPos c = new BlockPos(p.getBlockX() + 300, Math.min(l.getMaxY() - 20, p.getBlockY() + 130), p.getBlockZ());
		earth.putIfAbsent(p.getUUID(), p.position());
		Builder.record();
		int R = 14;
		for (int x = -R; x <= R; x++)
			for (int z = -R; z <= R; z++) {
				double d = Math.sqrt(x * x + z * z);
				if (d > R) continue;
				boolean crater = Math.hypot(x - 6, z - 5) < 3 || Math.hypot(x + 7, z - 2) < 2.5 || Math.hypot(x - 1, z + 8) < 3.5;
				int depth = (int) Math.round(Math.sqrt(R * R - d * d) / 3);
				for (int y = -depth; y <= (crater ? -1 : 0); y++) soft(l, c.offset(x, y, z), Blocks.END_STONE);
			}
		for (int y = 1; y <= 4; y++) soft(l, c.offset(0, y, 5), Blocks.OAK_FENCE);
		soft(l, c.offset(1, 4, 5), Blocks.WOOL.pink());
		soft(l, c.offset(2, 4, 5), Blocks.WOOL.pink());
		History.push(l, Builder.stopRecord());
		p.stopRiding();
		p.teleportTo(c.getX() + 0.5, c.getY() + 1, c.getZ() + 0.5);
		g.setBoss(p);
		g.snapTo(c.getX() + 0.5, c.getY() + 1, c.getZ() - 7.5, 0, 0); // she comes too
		g.weather("time set midnight");
		p.addEffect(new MobEffectInstance(MobEffects.JUMP_BOOST, 20 * 300, 2));
		p.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 20 * 300, 0));
		Progress.title(p, "🌙 הגעת לירח!", "קפוץ גבוה... הכל קל פה");
		g.say("🚀🌙 אנחנו על הירח! תקפוץ! כשרוצים לחזור כותבים \"חזרה מהירח\"");
		g.progressEvent(p, "טסנו לירח", 10, "travels");
	}

	private static void comeBack(GiantEntity g, ServerPlayer p) {
		Vec3 home = earth.remove(p.getUUID());
		if (home == null) {
			g.say("אתה לא על הירח 😄 תכתוב \"טיול לירח\"");
			return;
		}
		p.teleportTo(home.x, home.y, home.z);
		g.snapTo(home.x + 6, home.y, home.z + 6, g.getYRot(), 0);
		p.removeEffect(MobEffects.JUMP_BOOST);
		p.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 20 * 8, 0));
		g.weather("time set day");
		g.say("🌍 חזרנו הביתה!");
	}

	// ---------- snow land ----------

	private static void snowLand(GiantEntity g, ServerPlayer p, ServerLevel l) {
		BlockPos c = site(p, 16);
		Builder.record();
		Direction fwd = p.getDirection(), side = fwd.getClockWise();
		for (int x = -11; x <= 11; x++)
			for (int z = -11; z <= 11; z++)
				if (x * x + z * z <= 121) soft(l, c.offset(x, 0, z), Blocks.SNOW);
		// the tower: stairs of snow up the side, a blue ice slide down towards you
		for (int h = 1; h <= 8; h++)
			for (int w = -1; w <= 1; w++) {
				BlockPos step = c.relative(fwd, 8 - h).relative(side, 4 + w);
				for (int y = 0; y < h; y++) soft(l, step.above(y), Blocks.SNOW_BLOCK);
				BlockPos slide = c.relative(fwd, 8 - h).relative(side, w);
				for (int y = 0; y < h - 1; y++) soft(l, slide.above(y), Blocks.SNOW_BLOCK);
				soft(l, slide.above(h - 1), Blocks.BLUE_ICE);
			}
		for (int x = -1; x <= 4 + 1; x++)
			for (int z = 7; z <= 9; z++) {
				BlockPos top = c.relative(fwd, z).relative(side, x);
				for (int y = 0; y < 8; y++) soft(l, top.above(y), Blocks.PACKED_ICE);
			}
		// trees
		for (int[] tree : new int[][] {{-8, -2}, {-7, 6}, {9, -4}, {-3, -9}}) {
			BlockPos b = c.offset(tree[0], 0, tree[1]);
			for (int y = 0; y < 5; y++) Builder.set(l, b.above(y), Blocks.SPRUCE_LOG.defaultBlockState());
			for (int y = 2; y <= 6; y++) {
				int r = y >= 6 ? 0 : y % 2 == 0 ? 2 : 1;
				for (int x = -r; x <= r; x++)
					for (int z = -r; z <= r; z++)
						soft(l, b.offset(x, y, z), Blocks.SPRUCE_LEAVES.defaultBlockState().setValue(BlockStateProperties.PERSISTENT, true));
			}
		}
		for (int i = 0; i < 3; i++) {
			var man = EntityTypes.SNOW_GOLEM.create(l, EntitySpawnReason.COMMAND);
			if (man == null) continue;
			man.snapTo(c.getX() - 5.5 + i * 2, c.getY() + 0.2, c.getZ() - 4.5, 0, 0);
			man.setPersistenceRequired();
			l.addFreshEntity(man);
		}
		built(g, p, l, "ארץ השלג", c.relative(fwd, -12), "☃️❄️ ארץ השלג! עולים במדרגות בצד ומחליקים על הקרח הכחול! (\"תבטלי\" מוחק)");
	}

	// ---------- crystal cave ----------

	private static void crystalCave(GiantEntity g, ServerPlayer p, ServerLevel l) {
		BlockPos c = site(p, 14);
		Builder.record();
		Direction toYou = p.getDirection().getOpposite();
		int R = 9;
		for (int x = -R; x <= R; x++)
			for (int z = -R; z <= R; z++)
				for (int y = 0; y <= R; y++) {
					double d = Math.sqrt(x * x + y * y + z * z);
					if (d > R + 0.5 || d <= R - 0.7) continue;
					// the way in
					int toward = x * toYou.getStepX() + z * toYou.getStepZ(), across = x * toYou.getStepZ() - z * toYou.getStepX();
					if (toward > 0 && Math.abs(across) <= 1 && y <= 3 && y > 0) continue;
					int mix = Math.floorMod(x * 31 + y * 17 + z * 13, 11);
					soft(l, c.offset(x, y, z), mix == 0 ? Blocks.SEA_LANTERN : mix < 4 ? Blocks.AMETHYST_BLOCK : Blocks.CALCITE);
				}
		for (int x = -6; x <= 6; x++)
			for (int z = -6; z <= 6; z++) {
				soft(l, c.offset(x, 0, z), Math.floorMod(x + z, 3) == 0 ? Blocks.AMETHYST_BLOCK : Blocks.SMOOTH_BASALT);
				if (Math.floorMod(x * 5 + z * 9, 13) == 0 && (Math.abs(x) > 2 || Math.abs(z) > 2)) soft(l, c.offset(x, 1, z), Blocks.AMETHYST_CLUSTER);
			}
		soft(l, c.offset(0, 1, 0), Blocks.BEACON);
		built(g, p, l, "מערת הקריסטלים", c.relative(toYou, R + 2), "💎✨ מערת קריסטלים נוצצת! תיכנס... (\"תבטלי\" מוחק)");
	}

	// ---------- water park ----------

	private static void waterPark(GiantEntity g, ServerPlayer p, ServerLevel l) {
		BlockPos c = site(p, 18);
		Builder.record();
		Direction fwd = p.getDirection(), side = fwd.getClockWise();
		// the pool
		for (int f = -7; f <= 3; f++)
			for (int s = -6; s <= 6; s++) {
				BlockPos b = c.relative(fwd, f).relative(side, s);
				boolean wall = f == -7 || f == 3 || Math.abs(s) == 6;
				soft(l, b, Blocks.CONCRETE.lightBlue());
				soft(l, b.above(), wall ? Blocks.CONCRETE.white().defaultBlockState() : Blocks.WATER.defaultBlockState());
				soft(l, b.above(2), wall ? Blocks.CONCRETE.white().defaultBlockState() : Blocks.WATER.defaultBlockState());
			}
		// the tower with a ladder, and a chute that water runs down into the pool
		Block[] colors = {Blocks.CONCRETE.yellow(), Blocks.CONCRETE.pink(), Blocks.CONCRETE.lime()};
		for (int y = 0; y <= 9; y++)
			for (int f = 11; f <= 13; f++)
				for (int s = -1; s <= 1; s++) soft(l, c.relative(fwd, f).relative(side, s).above(y), colors[y % 3]);
		for (int y = 0; y <= 9; y++)
			soft(l, c.relative(fwd, 14).above(y), Blocks.LADDER.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, fwd));
		for (int i = 0; i <= 7; i++) {
			BlockPos floor = c.relative(fwd, 10 - i).above(9 - i);
			soft(l, floor, colors[i % 3]);
			soft(l, floor.relative(side), colors[i % 3]);
			soft(l, floor.relative(side, -1), colors[i % 3]);
			soft(l, floor.relative(side).above(), colors[i % 3]);
			soft(l, floor.relative(side, -1).above(), colors[i % 3]);
		}
		soft(l, c.relative(fwd, 10).above(10), Blocks.WATER);
		p.addEffect(new MobEffectInstance(MobEffects.WATER_BREATHING, 20 * 600, 0));
		built(g, p, l, "פארק המים", c.relative(fwd, 16), "💦🛝 פארק מים! עולים בסולם מאחורי המגדל וגולשים לבריכה! (\"תבטלי\" מוחק)");
	}

	// ---------- the upside-down house ----------

	private static void upsideDown(GiantEntity g, ServerPlayer p, ServerLevel l) {
		BlockPos c = site(p, 10).above(3);
		Builder.record();
		int R = 5, H = 7;
		for (int x = -R; x <= R; x++)
			for (int z = -R; z <= R; z++) {
				boolean edge = Math.abs(x) == R || Math.abs(z) == R;
				soft(l, c.offset(x, H, z), Blocks.OAK_PLANKS); // the "floor" is up here
				if (edge)
					for (int y = 1; y < H; y++) soft(l, c.offset(x, y, z), y >= 3 && y <= 4 && (x == 0 || z == 0) ? Blocks.GLASS : Blocks.CONCRETE.yellow());
				// and the pointed roof hangs underneath
				int roof = Math.max(Math.abs(x), Math.abs(z)) - R;
				if (edge || Math.abs(x) + Math.abs(z) > 2) soft(l, c.offset(x, roof, z), Blocks.CONCRETE.red());
			}
		// a table, chairs, a bed and a tree - all hanging from the ceiling
		soft(l, c.offset(0, H - 1, 0), Blocks.OAK_FENCE);
		soft(l, c.offset(0, H - 2, 0), Blocks.OAK_SLAB);
		for (int x : new int[] {-2, 2})
			soft(l, c.offset(x, H - 1, 0), Blocks.OAK_STAIRS.defaultBlockState().setValue(BlockStateProperties.HALF,
					net.minecraft.world.level.block.state.properties.Half.TOP));
		for (int x = 2; x <= 4; x++) soft(l, c.offset(x, H - 1, 3), x == 4 ? Blocks.WOOL.white() : Blocks.WOOL.red());
		for (int y = 1; y <= 3; y++) soft(l, c.offset(-3, H - y, -3), Blocks.OAK_LOG);
		for (int x = -4; x <= -2; x++)
			for (int z = -4; z <= -2; z++)
				soft(l, c.offset(x, H - 4, z), Blocks.OAK_LEAVES.defaultBlockState().setValue(BlockStateProperties.PERSISTENT, true));
		for (int x : new int[] {-4, 4}) soft(l, c.offset(x, H - 1, -x), Blocks.LANTERN.defaultBlockState().setValue(BlockStateProperties.HANGING, true));
		History.push(l, Builder.stopRecord());
		p.stopRiding();
		p.teleportTo(c.getX() + 0.5, c.getY() + 1, c.getZ() + 2.5);
		remember(p, "הבית ההפוך", c.above());
		p.addEffect(new MobEffectInstance(MobEffects.LEVITATION, 20 * 3, 1));
		p.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 20 * 30, 0));
		g.say("🙃 הבית ההפוך! הרהיטים על התקרה, ואתה מרחף אליהם 😆 (\"תבטלי\" מוחק)");
		g.progressEvent(p, "ביקרנו בבית ההפוך", 8, "builds");
	}

	// ---------- the train between the places ----------

	private static Path file(ServerPlayer p) {
		return p.level().getServer().getWorldPath(LevelResource.ROOT).resolve("giantfriend_places_" + p.getUUID() + ".txt");
	}

	private static List<String> places(ServerPlayer p) {
		try {
			return Files.exists(file(p)) ? new ArrayList<>(Files.readAllLines(file(p), StandardCharsets.UTF_8)) : new ArrayList<>();
		} catch (IOException e) {
			return new ArrayList<>();
		}
	}

	private static void remember(ServerPlayer p, String name, BlockPos pos) {
		List<String> all = places(p);
		all.removeIf(s -> s.startsWith(name + "|"));
		all.add(name + "|" + p.level().dimension().identifier() + "|" + pos.getX() + "|" + pos.getY() + "|" + pos.getZ());
		try {
			Files.write(file(p), all, StandardCharsets.UTF_8);
		} catch (IOException e) {
			GiantFriendMod.LOGGER.warn("Could not save the places: {}", e.toString());
		}
	}

	private static final Map<UUID, Integer> station = new HashMap<>();

	private static void train(GiantEntity g, ServerPlayer p) {
		String here = p.level().dimension().identifier().toString();
		List<String[]> stops = places(p).stream().map(s -> s.split("\\|")).filter(s -> s.length == 5 && s[1].equals(here)).toList();
		if (stops.isEmpty()) {
			g.say("לרכבת עוד אין תחנות 🚂 קודם נבנה מקום, למשל \"ארץ השלג\" או \"מערת קריסטלים\"");
			return;
		}
		int next = station.merge(p.getUUID(), 1, Integer::sum) - 1;
		String[] s = stops.get(next % stops.size());
		p.stopRiding();
		p.level().sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, p.getX(), p.getY() + 2, p.getZ(), 20, 0.5, 0.3, 0.5, 0.02);
		p.teleportTo(Integer.parseInt(s[2]) + 0.5, Integer.parseInt(s[3]) + 0.5, Integer.parseInt(s[4]) + 0.5);
		p.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 20 * 6, 0));
		p.level().playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.NOTE_BLOCK_FLUTE.value(), SoundSource.PLAYERS, 1f, 0.7f);
		g.setBoss(p);
		g.snapTo(p.getX() + 3, p.getY(), p.getZ() + 3, g.getYRot(), 0);
		Progress.title(p, "🚂 צ'ו צ'ו!", s[0]);
		g.say("🚂 תחנה: " + s[0] + "! (עוד פעם \"קחי אותי ברכבת\" לתחנה הבאה)");
	}

	// ---------- the hot air balloon ----------

	private static final class Balloon extends Activity {
		private ArmorStand basket;

		@Override
		String begin() {
			seconds = 70;
			range = 90;
			basket = spawn(EntityTypes.ARMOR_STAND, start);
			if (basket == null) return "הכדור הפורח לא עלה 😕";
			basket.setInvisible(true);
			basket.setNoGravity(true);
			p.startRiding(basket, true, true);
			g.say("🎈 עולים בכדור פורח! תסתכל למטה... (Shift לקפוץ)");
			return null;
		}

		@Override
		boolean tick() {
			if (p.getVehicle() != basket) return true;
			// up for a while, a big circle, and back down to where you started
			double t = ticks / (20.0 * 60);
			double up = 28 * Math.min(1, Math.min(t * 4, (1 - t) * 4));
			double a = t * Math.PI * 2;
			basket.setPos(start.x + Math.sin(a) * 18, start.y + Math.max(0, up), start.z + (1 - Math.cos(a)) * 18);
			if (ticks % 4 == 0) {
				int[] colors = {0xff3b30, 0xffd60a, 0x30a14e, 0x0a84ff, 0xff6fb5};
				for (int ring = 0; ring < 5; ring++) {
					double y = 4 + ring * 0.8, r = Math.sin((ring + 1) * Math.PI / 6) * 2.6;
					for (int i = 0; i < 14; i++) {
						double b = i * Math.PI / 7;
						l.sendParticles(new DustParticleOptions(colors[ring], 2f), basket.getX() + Math.cos(b) * r, basket.getY() + y,
								basket.getZ() + Math.sin(b) * r, 1, 0, 0, 0, 0);
					}
				}
			}
			return t >= 1;
		}

		@Override
		void end() {
			p.stopRiding();
			p.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 20 * 20, 0));
			g.say("🎈 נחתנו! איזה נוף היה 💕");
		}
	}
}
