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
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.projectile.throwableitemprojectile.Snowball;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * Games with her: red light green light, dodgeball, jump rope, fishing contest, swimming race,
 * memory, basketball and a block puzzle. Anything a game builds goes back the way it was when it ends.
 */
public final class MiniGames {
	private MiniGames() {}

	private static final String ITEM = "giantfriend_game";

	private abstract static class Game {
		ServerPlayer p;
		GiantEntity g;
		ServerLevel l;
		Vec3 start;
		Direction ahead, right;
		int ticks;
		/** What was there before the game built on it. */
		final Map<BlockPos, BlockState> before = new LinkedHashMap<>();

		/** Return true when the game is over (after saying who won). */
		abstract boolean tick();

		/** A block in front of the start: f forward, r to the right, y up (0 = where your feet are). */
		BlockPos at(int f, int r, int y) {
			return BlockPos.containing(start).relative(ahead, f).relative(right, r).above(y);
		}

		/** Nothing that holds things (chests...) and not the locked garden, in this box. */
		boolean free(int f0, int f1, int r0, int r1, int y0, int y1) {
			for (int f = f0; f <= f1; f++)
				for (int r = r0; r <= r1; r++)
					for (int y = y0; y <= y1; y++) {
						BlockPos pos = at(f, r, y);
						if (l.getBlockState(pos).hasBlockEntity() || GardenLock.protects(p, pos)) return false;
					}
			return true;
		}

		void put(BlockPos pos, Block block) { put(pos, block.defaultBlockState()); }

		void put(BlockPos pos, BlockState state) {
			before.putIfAbsent(pos.immutable(), l.getBlockState(pos));
			l.setBlock(pos, state, 2);
		}

		void title(String big, String small) { Progress.title(p, big, small); }

		void note(float pitch) {
			l.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.NOTE_BLOCK_BELL.value(), SoundSource.PLAYERS, 1f, pitch);
		}

		void win(String line) {
			title("🏆 ניצחת!", "כל הכבוד!");
			g.say("🎉 " + line + " ניצחת!! 🏆");
			give(p, new ItemStack(Items.DIAMOND, 3));
			g.progressEvent(p, "שיחקנו ביחד וניצחת", 8, "games");
		}

		void lose(String line) {
			title("😜 ניצחתי!", "ננסה שוב?");
			g.say(line);
		}

		void cleanUp() {
			List<BlockPos> back = new ArrayList<>(before.keySet());
			for (int i = back.size() - 1; i >= 0; i--) l.setBlock(back.get(i), before.get(back.get(i)), 2);
			before.clear();
			var inv = p.getInventory();
			for (int i = 0; i < inv.getContainerSize(); i++) if (isGameItem(inv.getItem(i))) inv.setItem(i, ItemStack.EMPTY);
		}
	}

	private static final Map<UUID, Game> games = new HashMap<>();

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(MiniGames::tick);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			games.values().forEach(Game::cleanUp);
			games.clear();
		});
		// the game's own blocks can't be broken (they disappear by themselves)
		PlayerBlockBreakEvents.BEFORE.register((level, player, pos, state, blockEntity) ->
				games.values().stream().noneMatch(m -> m.before.containsKey(pos) && !(m instanceof Puzzle z && z.isYours(pos))));
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
			if (hand != InteractionHand.MAIN_HAND || level.isClientSide() || !(player instanceof ServerPlayer sp)) return InteractionResult.PASS;
			if (games.get(sp.getUUID()) instanceof Memory m && m.press(hit.getBlockPos())) return InteractionResult.SUCCESS;
			return InteractionResult.PASS;
		});
	}

	// ---------- chat ----------

	/** Returns true if the message started one of these games. */
	static boolean chat(GiantEntity g, ServerPlayer p, String text) {
		String t = text.replace(",", " ").replaceAll("\\s+", " ");
		if (has(t, "תעצרי את המשחק", "עצרי משחק", "stop game", "stop the game")) {
			stop(p);
			return false; // the older games stop on this too
		}
		Game game = has(t, "אדום ירוק", "אור אדום", "red light") ? new RedLight()
				: has(t, "מחניים", "dodgeball", "dodge ball") ? new Dodgeball()
				: has(t, "קפיצה בחבל", "לקפוץ בחבל", "דלגית", "jump rope") ? new JumpRope()
				: has(t, "תחרות דיג", "fishing contest") ? new Fishing()
				: has(t, "מירוץ שחייה", "תחרות שחייה", "swim race", "swimming race") ? new SwimRace()
				: has(t, "משחק זיכרון", "memory game") ? new Memory()
				: has(t, "כדורסל", "קליעה לסל", "basketball") ? new Basketball()
				: has(t, "פאזל", "puzzle") ? new Puzzle() : null;
		if (game == null) return false;
		stop(p);
		game.p = p;
		game.g = g;
		game.l = p.level();
		game.start = p.position();
		game.ahead = p.getDirection();
		game.right = game.ahead.getClockWise();
		p.stopRiding();
		g.orderStay();
		String problem = begin(game);
		if (problem != null) {
			game.cleanUp();
			g.say(problem);
		} else games.put(p.getUUID(), game);
		return true;
	}

	private static String begin(Game game) {
		if (game instanceof RedLight r) return r.begin();
		if (game instanceof Dodgeball d) return d.begin();
		if (game instanceof JumpRope j) return j.begin();
		if (game instanceof Fishing f) return f.begin();
		if (game instanceof SwimRace s) return s.begin();
		if (game instanceof Memory m) return m.begin();
		if (game instanceof Basketball b) return b.begin();
		return ((Puzzle) game).begin();
	}

	private static void stop(ServerPlayer p) {
		Game old = games.remove(p.getUUID());
		if (old != null) old.cleanUp();
	}

	private static void tick(MinecraftServer server) {
		for (UUID id : new ArrayList<>(games.keySet())) {
			Game game = games.get(id);
			ServerPlayer now = server.getPlayerList().getPlayer(id);
			game.ticks++;
			boolean gone = now != game.p || !game.p.isAlive() || game.p.level() != game.l || game.g.isRemoved()
					|| game.p.position().distanceTo(game.start) > 80 || game.ticks > 20 * 180;
			if (gone || game.tick()) {
				game.cleanUp();
				games.remove(id);
			}
		}
	}

	private static boolean has(String t, String... words) {
		for (String w : words) if (t.contains(w)) return true;
		return false;
	}

	private static void give(ServerPlayer p, ItemStack s) {
		if (!p.getInventory().add(s)) p.spawnAtLocation(p.level(), s);
	}

	/** An item that belongs to the game and is taken back when it ends. */
	private static ItemStack gameItem(Item item, int count, String name) {
		ItemStack s = new ItemStack(item, count);
		CompoundTag tag = new CompoundTag();
		tag.putBoolean(ITEM, true);
		s.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
		s.set(DataComponents.CUSTOM_NAME, Component.literal(name));
		return s;
	}

	private static boolean isGameItem(ItemStack s) {
		CustomData d = s.get(DataComponents.CUSTOM_DATA);
		return d != null && d.copyTag().contains(ITEM);
	}

	private static void standAt(GiantEntity g, Vec3 where, Vec3 lookAt) {
		float yaw = (float) Math.toDegrees(Math.atan2(-(lookAt.x - where.x), lookAt.z - where.z));
		g.getNavigation().stop();
		g.snapTo(where.x, where.y, where.z, yaw, 0);
		g.setYBodyRot(yaw);
		g.setYHeadRot(yaw);
	}

	// ---------- red light, green light ----------

	private static final class RedLight extends Game {
		private static final int FAR = 40;
		private boolean red;
		private int change = 60;
		private Vec3 last;

		String begin() {
			standAt(g, Vec3.atBottomCenterOf(at(FAR, 0, 0)), start);
			g.say("🚦 אדום ירוק! כש\"ירוק\" - רוץ אליי. כש\"אדום\" - לא לזוז! מי שזז חוזר להתחלה");
			title("🚦 מוכן?", "תגיע אליי");
			return null;
		}

		boolean tick() {
			if (--change <= 0) {
				red = !red;
				change = red ? 40 + p.getRandom().nextInt(30) : 30 + p.getRandom().nextInt(50);
				title(red ? "🔴 אדום!" : "🟢 ירוק!", red ? "לא לזוז!" : "רוץ!");
				note(red ? 0.6f : 1.6f);
				last = null;
			}
			// half a second to stop after "red"
			if (red && change < 40 + 30 - 12) {
				if (last != null && Math.hypot(p.getX() - last.x, p.getZ() - last.z) > 0.12) {
					p.teleportTo(start.x, start.y, start.z);
					title("👀 זזת!", "חזרה להתחלה");
					note(0.5f);
					last = null;
					return false;
				}
				last = p.position();
			}
			if (Math.hypot(p.getX() - g.getX(), p.getZ() - g.getZ()) < g.getBbWidth() / 2 + 5) {
				win("הגעת אליי!");
				return true;
			}
			return false;
		}
	}

	// ---------- dodgeball ----------

	private static final class Dodgeball extends Game {
		private static final int BALLS = 15;
		private int thrown, lives = 3;
		private final List<Snowball> flying = new ArrayList<>();

		String begin() {
			standAt(g, Vec3.atBottomCenterOf(at(18, 0, 0)), start);
			g.say("🤾 מחניים! אני זורקת " + BALLS + " כדורים - תתחמק! יש לך 3 חיים");
			return null;
		}

		boolean tick() {
			if (ticks > 40 && ticks % 30 == 0 && thrown < BALLS) {
				thrown++;
				Vec3 from = g.position().add(0, Math.min(5, g.getBbHeight() * 0.3), 0)
						.add(start.subtract(g.position()).multiply(1, 0, 1).normalize().scale(g.getBbWidth() / 2 + 1));
				Vec3 to = p.position().add(0, p.getBbHeight() / 2, 0).subtract(from);
				Snowball ball = new Snowball(l, from.x, from.y, from.z, new ItemStack(Items.SLIME_BALL));
				double time = Math.max(8, to.length() / 0.9);
				ball.setDeltaMovement(to.x / time, to.y / time + 0.015 * time, to.z / time);
				l.addFreshEntity(ball);
				flying.add(ball);
				g.swingNow();
			}
			for (Snowball ball : new ArrayList<>(flying)) {
				// the ball breaks when it hits you, so look at the line it is about to fly
				Vec3 a = ball.position(), b = a.add(ball.getDeltaMovement());
				boolean hit = p.getBoundingBox().inflate(0.3).clip(a, b).isPresent() || p.getBoundingBox().inflate(0.3).contains(a);
				if (hit) {
					ball.discard();
					lives--;
					note(0.5f);
					title("💥 נפגעת!", "נשארו " + lives + " חיים");
				}
				if (hit || ball.isRemoved()) flying.remove(ball);
			}
			if (lives <= 0) {
				lose("חחח תפסתי אותך 3 פעמים! 😜 ננסה שוב? \"מחניים\"");
				return true;
			}
			if (thrown >= BALLS && flying.isEmpty()) {
				win("התחמקת מכל הכדורים!");
				return true;
			}
			return false;
		}
	}

	// ---------- jump rope ----------

	private static final class JumpRope extends Game {
		private static final int GOAL = 15;
		private double turn = 0.5; // 0..1, the rope is at your feet when it reaches 1
		private int jumps;

		String begin() {
			standAt(g, Vec3.atBottomCenterOf(at(g.getBbWidth() > 6 ? 14 : 9, 0, 0)), start);
			g.say("🪢 קפיצה בחבל! קפוץ כשהחבל מגיע לרגליים שלך (כשאתה שומע \"טינג\"). צריך " + GOAL + " קפיצות");
			return null;
		}

		boolean tick() {
			if (ticks < 60) return false;
			double period = Math.max(18, 34 - jumps); // faster and faster
			turn += 1 / period;
			double angle = turn * Math.PI * 2;
			for (int r = -3; r <= 3; r++) {
				Vec3 side = Vec3.atLowerCornerOf(right.getUnitVec3i()).scale(r * 0.5);
				double bend = 1 - (r * r) / 12.0;
				Vec3 at = start.add(side).add(Vec3.atLowerCornerOf(ahead.getUnitVec3i()).scale(Math.sin(angle) * 1.6 * bend))
						.add(0, 1.3 - Math.cos(angle) * 1.2 * bend, 0);
				l.sendParticles(p, ParticleTypes.END_ROD, true, true, at.x, at.y, at.z, 1, 0, 0, 0, 0);
			}
			if (turn < 1) return false;
			turn = 0;
			if (Math.hypot(p.getX() - start.x, p.getZ() - start.z) > 2.5) {
				lose("יצאת מהחבל! 😄 עשית " + jumps + " קפיצות");
				return true;
			}
			if (p.getY() - start.y < 0.25) {
				lose("אוי, נתקעת בחבל! 😜 עשית " + jumps + " קפיצות");
				return true;
			}
			jumps++;
			note(1.8f);
			p.sendOverlayMessage(Component.literal("🪢 " + jumps + "/" + GOAL));
			if (jumps >= GOAL) {
				win(GOAL + " קפיצות!");
				return true;
			}
			return false;
		}
	}

	// ---------- fishing contest ----------

	private static final class Fishing extends Game {
		private int base, mine, hers;

		private int fishNow() {
			int n = 0;
			var inv = p.getInventory();
			for (int i = 0; i < inv.getContainerSize(); i++) {
				ItemStack s = inv.getItem(i);
				if (s.is(Items.COD) || s.is(Items.SALMON) || s.is(Items.PUFFERFISH) || s.is(Items.TROPICAL_FISH)) n += s.getCount();
			}
			return n;
		}

		String begin() {
			base = fishNow();
			give(p, new ItemStack(Items.FISHING_ROD));
			g.say("🎣 תחרות דיג! 2 דקות - תמצא מים ותדוג. אני דגה לידך 😎 (קיבלת חכה)");
			return null;
		}

		boolean tick() {
			if (ticks % 20 != 0) return false;
			mine = Math.max(mine, fishNow() - base);
			if (ticks % 500 == 0) {
				hers++;
				g.say("🐟 תפסתי דג! יש לי " + hers);
			}
			int left = (20 * 120 - ticks) / 20;
			p.sendOverlayMessage(Component.literal("🎣 אתה " + mine + " : " + hers + " היא  (" + Math.max(0, left) + ")"));
			if (left > 0) return false;
			if (mine > hers) win("דגת " + mine + " ואני " + hers + "!");
			else lose("נגמר הזמן! אתה " + mine + " ואני " + hers + " 🐟");
			return true;
		}
	}

	// ---------- swimming race ----------

	private static final class SwimRace extends Game {
		private static final int LENGTH = 24;
		private int herTime;

		String begin() {
			if (!free(1, LENGTH + 3, -4, 4, -3, 1)) return "אין פה מקום לבריכה 😅 תעמוד במקום פנוי ותכתוב שוב";
			// two lanes: yours in front of you, hers next to it
			for (int f = 1; f <= LENGTH + 2; f++)
				for (int r = -2; r <= 4; r++) {
					boolean wall = r == -2 || r == 2 || r == 4 || f == 1 || f == LENGTH + 2;
					put(at(f, r, -3), Blocks.SMOOTH_QUARTZ);
					for (int y = -2; y <= -1; y++) put(at(f, r, y), wall ? Blocks.SMOOTH_QUARTZ : Blocks.WATER);
				}
			for (int r = -1; r <= 1; r++) put(at(LENGTH + 1, r, -1), Blocks.GOLD_BLOCK);
			standAt(g, Vec3.atBottomCenterOf(at(0, 8, 0)), Vec3.atBottomCenterOf(at(LENGTH, 8, 0)));
			herTime = 20 * (9 + p.getRandom().nextInt(6)) + 60;
			g.say("🏊 מירוץ שחייה! אחרי 3 שניות תקפוץ למים ותשחה עד הזהב. אני במסלול ליד!");
			return null;
		}

		boolean tick() {
			if (ticks == 20) title("3", "");
			if (ticks == 40) title("2", "");
			if (ticks == 60) title("🏊 קדימה!", "שחה עד הזהב");
			if (ticks < 60) return false;
			// her bubbles show how far she got
			double done = Math.min(1, (ticks - 60) / (double) (herTime - 60));
			Vec3 her = Vec3.atCenterOf(at(2, 3, -1)).add(Vec3.atLowerCornerOf(ahead.getUnitVec3i()).scale(done * (LENGTH - 2)));
			l.sendParticles(ParticleTypes.SPLASH, her.x, her.y + 0.6, her.z, 20, 0.4, 0.1, 0.4, 0.1);
			l.sendParticles(ParticleTypes.HEART, her.x, her.y + 1.2, her.z, ticks % 10 == 0 ? 1 : 0, 0, 0, 0, 0);
			Vec3 rel = p.position().subtract(start);
			double forward = rel.x * ahead.getStepX() + rel.z * ahead.getStepZ();
			if (forward >= LENGTH - 0.5 && p.isInWater()) {
				win("הגעת ראשון לזהב!");
				return true;
			}
			if (ticks >= herTime) {
				lose("הגעתי ראשונה! 🏊‍♀️ ננסה שוב? \"מירוץ שחייה\"");
				return true;
			}
			return false;
		}
	}

	// ---------- memory ----------

	private static final class Memory extends Game {
		private static final Block[] COLORS = {Blocks.WOOL.red(), Blocks.WOOL.blue(), Blocks.WOOL.lime(), Blocks.WOOL.yellow()};
		private final BlockPos[] pads = new BlockPos[4];
		private final List<Integer> order = new ArrayList<>();
		private int step, showing, lit = -1, litTicks, wait = 60;
		private boolean yourTurn, failed;

		String begin() {
			if (!free(3, 4, -4, 4, 0, 1)) return "אין פה מקום 😅 תעמוד במקום פנוי ותכתוב שוב";
			for (int i = 0; i < 4; i++) {
				pads[i] = at(3, i * 2 - 3, 0);
				put(pads[i], COLORS[i]);
			}
			standAt(g, Vec3.atBottomCenterOf(at(14, 0, 0)), start);
			order.add(p.getRandom().nextInt(4));
			g.say("🧠 משחק זיכרון! תסתכל אילו בלוקים נדלקים, ואז תלחץ עליהם קליק ימני באותו סדר. צריך 6 סיבובים");
			return null;
		}

		private void light(int i) {
			unlight();
			lit = i;
			litTicks = 12;
			put(pads[i], Blocks.GLOWSTONE);
			note(0.7f + i * 0.35f);
		}

		private void unlight() {
			if (lit >= 0) put(pads[lit], COLORS[lit]);
			lit = -1;
		}

		boolean press(BlockPos pos) {
			for (int i = 0; i < 4; i++) {
				if (!pads[i].equals(pos)) continue;
				if (!yourTurn) return true;
				light(i);
				if (order.get(step) != i) failed = true;
				else if (++step == order.size()) {
					yourTurn = false;
					step = 0;
					showing = 0;
					wait = 40;
					order.add(p.getRandom().nextInt(4));
				}
				return true;
			}
			return false;
		}

		boolean tick() {
			if (lit >= 0 && --litTicks <= 0) unlight();
			if (failed) {
				lose("לא נכון! 😜 הגעת לסיבוב " + order.size());
				return true;
			}
			if (order.size() > 6) {
				win("איזה זיכרון!");
				return true;
			}
			if (yourTurn || --wait > 0) return false;
			if (showing < order.size()) {
				light(order.get(showing++));
				wait = 20;
			} else {
				yourTurn = true;
				step = 0;
				title("👉 תורך!", "סיבוב " + order.size());
			}
			return false;
		}
	}

	// ---------- basketball ----------

	private static final class Basketball extends Game {
		private static final int GOAL = 3;
		private BlockPos hole;
		private int score;
		private final Map<Integer, Double> heights = new HashMap<>();

		String begin() {
			if (!free(5, 10, -2, 2, 0, 6)) return "אין פה מקום לסל 😅 תעמוד במקום פנוי ותכתוב שוב";
			hole = at(7, 0, 3);
			for (int f = -1; f <= 1; f++)
				for (int r = -1; r <= 1; r++)
					if (f != 0 || r != 0) put(at(7 + f, r, 3), Blocks.WOOL.orange());
			for (int y = 0; y <= 4; y++) put(at(9, 0, y), Blocks.IRON_BARS);
			put(at(9, 0, 5), Blocks.WOOL.white());
			put(at(9, -1, 5), Blocks.WOOL.white());
			put(at(9, 1, 5), Blocks.WOOL.white());
			give(p, gameItem(Items.SNOWBALL, 16, "🏀 כדורסל"));
			standAt(g, Vec3.atBottomCenterOf(at(14, 6, 0)), start);
			g.say("🏀 קליעה לסל! יש לך 16 כדורים - תקלע " + GOAL + " פעמים דרך הטבעת הכתומה");
			return null;
		}

		boolean tick() {
			Vec3 c = Vec3.atCenterOf(hole);
			for (Snowball ball : l.getEntitiesOfClass(Snowball.class, new net.minecraft.world.phys.AABB(hole).inflate(2, 3, 2))) {
				if (ball.getOwner() != p) continue;
				double now = ball.getY() - c.y;
				Double was = heights.put(ball.getId(), now);
				boolean inside = Math.abs(ball.getX() - c.x) < 0.75 && Math.abs(ball.getZ() - c.z) < 0.75;
				if (inside && was != null && was > 0 && now <= 0.4) {
					ball.discard();
					score++;
					note(1.9f);
					l.sendParticles(ParticleTypes.TOTEM_OF_UNDYING, c.x, c.y, c.z, 30, 0.5, 0.5, 0.5, 0.3);
					title("🏀 סל!!", score + "/" + GOAL);
				}
			}
			if (score >= GOAL) {
				win(GOAL + " סלים!");
				return true;
			}
			var inv = p.getInventory();
			boolean left = false;
			for (int i = 0; i < inv.getContainerSize(); i++) left |= isGameItem(inv.getItem(i));
			if (!left && l.getEntitiesOfClass(Snowball.class, p.getBoundingBox().inflate(30), b -> b.getOwner() == p).isEmpty()) {
				lose("נגמרו הכדורים! קלעת " + score + " 🏀");
				return true;
			}
			return false;
		}
	}

	// ---------- block puzzle ----------

	private static final class Puzzle extends Game {
		private static final Block[] COLORS = {Blocks.WOOL.red(), Blocks.WOOL.blue(), Blocks.WOOL.yellow()};
		private final int[] picture = new int[9];

		/** The nine places where you put your own blocks. */
		private BlockPos yours(int i) { return at(3 + i / 3, 1 + i % 3, 0); }

		boolean isYours(BlockPos pos) {
			for (int i = 0; i < 9; i++) if (yours(i).equals(pos)) return true;
			return false;
		}

		String begin() {
			if (!free(3, 5, -3, 3, -1, 0)) return "אין פה מקום לפאזל 😅 תעמוד במקום פנוי ותכתוב שוב";
			for (int i = 0; i < 9; i++) {
				picture[i] = p.getRandom().nextInt(3);
				put(at(3 + i / 3, -3 + i % 3, -1), COLORS[picture[i]]); // the picture, in the floor on the left
				put(at(3 + i / 3, -3 + i % 3, 0), Blocks.AIR);
				put(at(3 + i / 3, 1 + i % 3, -1), Blocks.SMOOTH_QUARTZ);   // your white board on the right
				put(yours(i), Blocks.AIR);
			}
			give(p, gameItem(Items.WOOL.red(), 9, "🧩 אדום"));
			give(p, gameItem(Items.WOOL.blue(), 9, "🧩 כחול"));
			give(p, gameItem(Items.WOOL.yellow(), 9, "🧩 צהוב"));
			standAt(g, Vec3.atBottomCenterOf(at(14, 0, 0)), start);
			g.say("🧩 פאזל! תעתיק את הציור מהרצפה בצד שמאל אל הריבוע הלבן בצד ימין. יש לך 3 דקות");
			return null;
		}

		boolean tick() {
			if (ticks % 10 != 0) return false;
			int right = 0;
			for (int i = 0; i < 9; i++) if (l.getBlockState(yours(i)).is(COLORS[picture[i]])) right++;
			p.sendOverlayMessage(Component.literal("🧩 " + right + "/9"));
			if (right == 9) {
				win("הפאזל מושלם!");
				return true;
			}
			if (ticks >= 20 * 180 - 10) {
				lose("נגמר הזמן! 🧩 היו לך " + right + " מתוך 9");
				return true;
			}
			return false;
		}
	}
}
