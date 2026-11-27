package com.liav.giant;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * Lots of extra fun for the giant: games (race, tag, trivia, treasure hunt, boss fight), magic (potions,
 * stop time, moon trip, mirror twin), pets, her little sister, birthday party, karaoke, selfie, fishing,
 * sneezing, bubbles - and her moods.
 */
final class Extras {
	static final String FROZEN_TAG = "giantfriend_frozen", FLY_TAG = "giantfriend_fly", TWIN_TAG = "giantfriend_twin";
	private final GiantEntity g;

	Extras(GiantEntity g) { this.g = g; }

	private ServerPlayer p() { return g.bossPlayer(); }
	private void say(String s) { g.say(s); }

	// ---------- rewards ----------

	void reward(ServerPlayer p, String what, int xp, String counter, ItemStack... prizes) {
		g.more.tournamentWin(p);
		for (ItemStack s : prizes) if (!p.getInventory().add(s.copy())) p.spawnAtLocation((ServerLevel) p.level(), s.copy());
		g.progressEvent(p, what, xp, counter);
	}

	// =============== GAMES (for you and your friends) ===============

	/** Everyone near the player who started the game plays. */
	private final List<UUID> players = new ArrayList<>();

	private void gather(ServerPlayer starter) {
		players.clear();
		players.add(starter.getUUID());
		for (ServerPlayer o : l().getEntitiesOfClass(ServerPlayer.class, starter.getBoundingBox().inflate(40)))
			if (!players.contains(o.getUUID())) players.add(o.getUUID());
	}

	private List<ServerPlayer> playing() {
		List<ServerPlayer> out = new ArrayList<>();
		for (UUID u : players) if (l().getPlayerByUUID(u) instanceof ServerPlayer sp && sp.isAlive()) out.add(sp);
		return out;
	}

	private void titleAll(String big, String small) { for (ServerPlayer sp : playing()) Progress.title(sp, big, small); }

	private static String name(ServerPlayer p) { return p.getName().getString(); }

	// ---- race ----
	private BlockPos raceGoal;
	private BlockState raceGoalWas;
	private long raceStart;

	boolean startRace(ServerLevel l) {
		ServerPlayer p = p();
		if (p == null) return false;
		raceGoal = Builder.ahead(l, p.position(), p.getLookAngle(), 40);
		raceGoalWas = l.getBlockState(raceGoal);
		g.tempBlocks.put(raceGoal.immutable(), raceGoalWas);
		l.setBlock(raceGoal, Blocks.GOLD_BLOCK.defaultBlockState(), 3);
		raceStart = l.getGameTime();
		gather(p);
		g.setModeRace();
		Vec3 side = p.getLookAngle().multiply(1, 0, 1).normalize();
		g.teleportTo(p.getX() - side.z * (g.getBbWidth() + 2), p.getY(), p.getZ() + side.x * (g.getBbWidth() + 2));
		return true;
	}

	void tickRace(ServerLevel l) {
		ServerPlayer p = p();
		if (p == null || raceGoal == null) { endRace(l); return; }
		long t = l.getGameTime() - raceStart;
		if (t == 0) titleAll("🏁 3", "רוצו אל הבלוק של הזהב!");
		if (t == 20) titleAll("🏁 2", "");
		if (t == 40) titleAll("🏁 1", "");
		if (t == 60) titleAll("🏁 רוצו!!!", "");
		Vec3 goal = Vec3.atBottomCenterOf(raceGoal);
		l.sendParticles(ParticleTypes.END_ROD, goal.x, goal.y + 1 + (t % 40) / 4.0, goal.z, 2, 0.1, 0.1, 0.1, 0.01);
		if (t < 60) { g.getNavigation().stop(); return; }
		g.walkToward(goal, 0.75);
		ServerPlayer winner = null;
		for (ServerPlayer sp : playing())
			if (sp.position().multiply(1, 0, 1).distanceTo(goal.multiply(1, 0, 1)) < 2.5) { winner = sp; break; }
		double her = g.position().multiply(1, 0, 1).distanceTo(goal.multiply(1, 0, 1));
		if (winner != null) {
			titleAll("🏆 " + name(winner) + " ניצח!", "3 יהלומים למנצח");
			say("וואו!!! 🏆 " + name(winner) + " ניצח במירוץ!");
			reward(winner, "ניצחת במירוץ", 10, "raceWins", new ItemStack(Items.DIAMOND, 3));
			endRace(l);
		} else if (her < Math.max(2.5, g.getBbWidth() / 2 + 1)) {
			titleAll("😎 הענקית ניצחה", "עוד פעם?");
			say("😎 ניצחתי!!! צעדים של ענקית 😂 עוד פעם? (\"מירוץ\")");
			endRace(l);
		} else if (t > 20 * 90) {
			say("נמאס לי לרוץ 😅 תיקו!");
			endRace(l);
		}
	}

	private void endRace(ServerLevel l) {
		if (raceGoal != null && l.getBlockState(raceGoal).is(Blocks.GOLD_BLOCK)) l.setBlock(raceGoal, raceGoalWas, 3);
		if (raceGoal != null) g.tempBlocks.remove(raceGoal);
		raceGoal = null;
		g.setModeFollow();
	}

	// ---- tag (catch me!) ----
	private long tagUntil;
	private Vec3 fleeTo;

	void startTag(ServerLevel l) {
		if (p() != null) gather(p());
		tagUntil = l.getGameTime() + 20 * 60;
		fleeTo = null;
		g.setModeTag();
	}

	void tickTag(ServerLevel l) {
		ServerPlayer p = p();
		if (p == null) { g.setModeFollow(); return; }
		long left = tagUntil - l.getGameTime();
		for (ServerPlayer sp : playing()) sp.sendOverlayMessage(Component.literal("🎯 תפוס אותה! (תרביץ לה) - " + Math.max(0, left / 20) + " שניות"));
		ServerPlayer near = nearestPlaying();
		if (near != null) p = near;
		if (left <= 0) {
			say("😜 לא תפסת אותי! אני הכי מהירה! עוד פעם? (\"תופסת\")");
			g.setModeFollow();
			return;
		}
		if (fleeTo == null || g.position().distanceTo(fleeTo) < 3 || l.getGameTime() % 40 == 0) {
			Vec3 away = g.position().subtract(p.position()).multiply(1, 0, 1);
			if (away.lengthSqr() < 0.01) away = new Vec3(1, 0, 0);
			double ang = Math.atan2(away.z, away.x) + (g.getRandom().nextDouble() - 0.5) * 1.4;
			double d = 10 + g.getBbWidth() * 2;
			fleeTo = g.position().add(Math.cos(ang) * d, 0, Math.sin(ang) * d);
		}
		g.walkToward(fleeTo, 1.1);
	}

	boolean tagActive() { return g.isTagMode(); }

	private ServerPlayer nearestPlaying() {
		ServerPlayer best = null;
		for (ServerPlayer sp : playing()) if (best == null || sp.distanceToSqr(g) < best.distanceToSqr(g)) best = sp;
		return best;
	}

	void tagged(ServerPlayer p) {
		if (p == null) return;
		titleAll("🎯 " + name(p) + " תפס אותה!", "3 אמרלדים");
		say("אוף!!! " + name(p) + " תפס אותי 😆");
		reward(p, "תפסת את הענקית בתופסת", 10, "tagWins", new ItemStack(Items.EMERALD, 3));
		g.setModeFollow();
	}

	// ---- trivia ----
	private static final String[][] TRIVIA = {
			{"כמה בלוקים של אובסידיאן צריך לפחות לפורטל לנת'ר?", "10", "14", "8", "12", "1"},
			{"ממה הקריפרים מפחדים?", "מחתולים", "מכלבים", "מתרנגולות", "מפרות", "1"},
			{"איזה מכוש צריך לפחות כדי לחצוב יהלומים?", "עץ", "אבן", "ברזל", "זהב", "3"},
			{"איפה גר הדרקון?", "בנת'ר", "באנד", "בעולם הרגיל", "מתחת למים", "2"},
			{"כמה לבבות יש לשחקן מלא?", "5", "10", "20", "8", "2"},
			{"איזו חיה נותנת צמר?", "פרה", "חזיר", "כבשה", "תרנגולת", "3"},
			{"מה האנדרמן הכי לא אוהב?", "מים", "אש", "לילה", "עוגיות", "1"},
			{"איזו מפלצת יורה חצים?", "זומבי", "שלד", "קריפר", "עכביש", "2"},
			{"באיזה צבע השיער שלי? 💗", "ירוק", "כחול", "ורוד", "שחור", "3"},
			{"כמה בלוקים גובה יש לי בגודל רגיל?", "2", "10", "20", "100", "3"},
			{"מה צריך כדי לאלף זאב?", "עצם", "דג", "גזר", "עוגייה", "1"},
			{"מה מקבלים כשמבשלים חול בתנור?", "לבנה", "זכוכית", "אבן", "בטון", "2"},
	};
	private int triviaQ = -1, triviaCount;
	private final java.util.Set<UUID> triviaWrong = new java.util.HashSet<>();

	void askTrivia() {
		ServerPlayer p = p();
		if (p == null) return;
		int q;
		do q = g.getRandom().nextInt(TRIVIA.length); while (q == triviaQ && TRIVIA.length > 1);
		triviaQ = q;
		triviaWrong.clear();
		gather(p);
		String[] t = TRIVIA[q];
		MutableComponent line = Component.literal("❓ " + t[0] + "  ").withStyle(ChatFormatting.YELLOW);
		for (int i = 1; i <= 4; i++) {
			int n = i;
			line.append(Component.literal(" [" + n + ") " + t[i] + "] ").withStyle(s -> s.withColor(ChatFormatting.AQUA)
					.withClickEvent(new ClickEvent.RunCommand("/giant answer " + n))
					.withHoverEvent(new HoverEvent.ShowText(Component.literal("לחץ כדי לענות")))));
		}
		say("🧠 טריוויה! (לחץ על תשובה, או תכתוב את המספר) - מי שעונה נכון ראשון מנצח");
		for (ServerPlayer sp : playing()) sp.sendSystemMessage(line);
	}

	boolean triviaOpen() { return triviaQ >= 0; }

	void answer(int n, ServerPlayer p) {
		if (triviaQ < 0 || p == null || triviaWrong.contains(p.getUUID())) return;
		String[] t = TRIVIA[triviaQ];
		int right = Integer.parseInt(t[5]);
		if (n == right) {
			triviaQ = -1;
			say("✅ " + name(p) + " צדק!!! 🎉 " + t[right] + "!");
			reward(p, "ענית נכון בטריוויה", 3, "triviaRight", new ItemStack(Items.GOLD_INGOT, 1));
		} else {
			triviaWrong.add(p.getUUID());
			if (triviaWrong.size() < playing().size()) { say("❌ " + name(p) + " - לא נכון 😅 מישהו אחר?"); return; }
			triviaQ = -1;
			say("❌ לא... התשובה היא " + t[right] + " 😅");
		}
		if (++triviaCount % 5 != 0) askTrivia(); // next question (a break every 5)
		else say("נעשה הפסקה מטריוויה 😄 (\"טריוויה\" כדי להמשיך)");
	}

	// ---- she is "it": she chases everyone ----
	private final java.util.Set<UUID> caught = new java.util.HashSet<>();
	private long gameUntil;

	void startChase(ServerLevel l) {
		if (p() == null) return;
		gather(p());
		caught.clear();
		gameUntil = l.getGameTime() + 20 * 90;
		g.setModeGame(GiantEntity.Mode.CHASE);
		titleAll("😈 הענקית תופסת!", "ברחו! 90 שניות");
	}

	void tickChase(ServerLevel l) {
		long left = gameUntil - l.getGameTime();
		ServerPlayer target = null;
		for (ServerPlayer sp : playing()) {
			if (caught.contains(sp.getUUID())) continue;
			sp.sendOverlayMessage(Component.literal("🏃 ברח מהענקית! " + Math.max(0, left / 20) + " שניות"));
			if (target == null || sp.distanceToSqr(g) < target.distanceToSqr(g)) target = sp;
		}
		if (target == null) {
			say("😈 תפסתי את כולם!!! אני האלופה 😎");
			g.setModeFollow();
			return;
		}
		if (left <= 0) {
			List<String> safe = new ArrayList<>();
			for (ServerPlayer sp : playing())
				if (!caught.contains(sp.getUUID())) {
					safe.add(name(sp));
					reward(sp, "ברחת מהענקית בתופסת", 8, "tagWins", new ItemStack(Items.EMERALD, 3));
				}
			titleAll("🏆 הזמן נגמר!", "ניצלו: " + String.join(", ", safe));
			say("⏰ נגמר הזמן! לא תפסתי את: " + String.join(", ", safe) + " 🏆");
			g.setModeFollow();
			return;
		}
		g.walkToward(target.position(), 0.9);
		if (target.distanceTo(g) < g.getBbWidth() / 2 + 1.8) {
			caught.add(target.getUUID());
			Progress.title(target, "😱 נתפסת!", "הענקית תפסה אותך");
			say("👋 תפסתי את " + name(target) + "!");
		}
	}

	// ---- snowball war: everyone against the giant ----
	private final java.util.Map<UUID, Integer> hits = new java.util.HashMap<>();

	private final java.util.Map<UUID, Integer> team = new java.util.HashMap<>();

	void startSnowballs(ServerLevel l) { startSnowballs(l, false); }

	/** teams = split everyone into red and blue; the team with more hits on her wins. */
	void startSnowballs(ServerLevel l, boolean teams) {
		if (p() == null) return;
		gather(p());
		hits.clear();
		team.clear();
		if (teams) {
			int i = 0;
			for (ServerPlayer sp : playing()) {
				int tm = i++ % 2;
				team.put(sp.getUUID(), tm);
				Progress.title(sp, tm == 0 ? "🔴 קבוצה אדומה" : "🔵 קבוצה כחולה", "תפגעו בענקית יותר מהקבוצה השנייה!");
			}
		}
		gameUntil = l.getGameTime() + 20 * 60;
		for (ServerPlayer sp : playing()) {
			ItemStack balls = new ItemStack(Items.SNOWBALL, 64);
			if (!sp.getInventory().add(balls)) sp.spawnAtLocation(l, balls);
		}
		g.setModeGame(GiantEntity.Mode.SNOWBALL);
		titleAll("❄️ מלחמת כדורי שלג!", "תזרקו עליה כדורי שלג - דקה אחת");
	}

	/** One of your snowballs hit her. */
	void snowballHit(ServerPlayer p) {
		int n = hits.merge(p.getUUID(), 1, Integer::sum);
		p.sendOverlayMessage(Component.literal("❄️ פגעת! " + n + " פגיעות"));
	}

	void tickSnowballs(ServerLevel l) {
		long left = gameUntil - l.getGameTime();
		List<ServerPlayer> ps = playing();
		if ((left <= 0 || ps.isEmpty()) && !team.isEmpty()) {
			int[] sum = new int[2];
			for (ServerPlayer sp : ps) sum[team.getOrDefault(sp.getUUID(), 0)] += hits.getOrDefault(sp.getUUID(), 0);
			int win = sum[0] == sum[1] ? -1 : sum[0] > sum[1] ? 0 : 1;
			say("❄️ 🔴 " + sum[0] + " : " + sum[1] + " 🔵 " + (win < 0 ? "- תיקו!" : win == 0 ? "- הקבוצה האדומה ניצחה! 🏆" : "- הקבוצה הכחולה ניצחה! 🏆"));
			for (ServerPlayer sp : ps)
				if (win >= 0 && team.getOrDefault(sp.getUUID(), 0) == win) reward(sp, "הקבוצה שלך ניצחה במלחמת שלג", 10, "snowWins", new ItemStack(Items.DIAMOND, 2));
			team.clear();
			g.setModeFollow();
			return;
		}
		if (left <= 0 || ps.isEmpty()) {
			ServerPlayer best = null;
			StringBuilder sb = new StringBuilder("❄️ התוצאות: ");
			for (ServerPlayer sp : ps) {
				int n = hits.getOrDefault(sp.getUUID(), 0);
				sb.append(name(sp)).append(" ").append(n).append(" · ");
				if (best == null || n > hits.getOrDefault(best.getUUID(), 0)) best = sp;
			}
			say(sb.toString());
			if (best != null && hits.getOrDefault(best.getUUID(), 0) > 0) {
				titleAll("🏆 " + name(best) + " ניצח!", "הכי הרבה פגיעות");
				reward(best, "ניצחת במלחמת כדורי שלג", 10, "snowWins", new ItemStack(Items.DIAMOND, 3));
			}
			g.setModeFollow();
			return;
		}
		ServerPlayer target = ps.get(g.getRandom().nextInt(ps.size()));
		g.getLookControl().setLookAt(target);
		if (target.distanceTo(g) > 14) g.walkToward(target.position(), 0.8);
		if (l.getGameTime() % 12 == 0) {
			var ball = new net.minecraft.world.entity.projectile.throwableitemprojectile.Snowball(l, g, new ItemStack(Items.SNOWBALL));
			Vec3 from = g.getEyePosition().add(g.getLookAngle().scale(g.getBbWidth() / 2 + 0.5));
			ball.setPos(from.x, from.y, from.z);
			Vec3 to = target.getEyePosition().subtract(from);
			ball.shoot(to.x, to.y + to.length() * 0.12, to.z, 1.6f, 4f);
			l.addFreshEntity(ball);
			g.swingNow();
		}
		for (ServerPlayer sp : ps) sp.sendOverlayMessage(Component.literal("❄️ " + Math.max(0, left / 20) + " שניות | הפגיעות שלך: " + hits.getOrDefault(sp.getUUID(), 0)));
	}

	// ---- she seeks: you all hide, she looks for you ----
	private final java.util.Set<UUID> found = new java.util.HashSet<>();
	private long seekStart;

	void startSeek(ServerLevel l) {
		if (p() == null) return;
		gather(p());
		found.clear();
		seekStart = l.getGameTime();
		g.setModeGame(GiantEntity.Mode.SEEK);
		titleAll("🙈 תתחבאו!", "יש לכם 30 שניות");
	}

	void tickSeek(ServerLevel l) {
		long t = l.getGameTime() - seekStart;
		if (t < 600) {
			g.getNavigation().stop();
			if (t % 100 == 0) say("🙈 " + (30 - t / 20) + "... (אני לא מציצה!)");
			return;
		}
		if (t == 600) say("👀 מוכנים או לא - אני באה!!!");
		ServerPlayer target = null;
		for (ServerPlayer sp : playing())
			if (!found.contains(sp.getUUID()) && (target == null || sp.distanceToSqr(g) < target.distanceToSqr(g))) target = sp;
		if (target == null || t > 20 * 210) {
			List<ServerPlayer> ps = playing();
			ServerPlayer last = null;
			for (ServerPlayer sp : ps) if (!found.contains(sp.getUUID())) last = sp;
			if (last != null) {
				say("🏆 לא מצאתי את " + name(last) + " - אתה המתחבא הכי טוב!");
				reward(last, "התחבאת הכי טוב מהענקית", 10, "hideWins", new ItemStack(Items.EMERALD, 4));
			} else say("😎 מצאתי את כולם! אני הכי טובה במחבואים");
			g.setModeFollow();
			return;
		}
		// she walks slowly toward the nearest one she hasn't found yet
		g.walkToward(target.position(), 0.55);
		if (target.distanceTo(g) < g.getBbWidth() / 2 + 2.5) {
			found.add(target.getUUID());
			Progress.title(target, "👀 מצאה אותך!", "");
			say("👀 מצאתי את " + name(target) + "!!! 😆");
		}
	}

	// ---- treasure hunt ----
	private BlockPos treasure;

	boolean hideTreasure(ServerLevel l) {
		ServerPlayer p = p();
		if (p == null) return false;
		treasure = Builder.treasure(l, p.blockPosition(), g.getRandom());
		return treasure != null;
	}

	String treasureHint() {
		ServerPlayer p = p();
		if (treasure == null || p == null) return null;
		double dx = treasure.getX() + 0.5 - p.getX(), dz = treasure.getZ() + 0.5 - p.getZ();
		int d = (int) Math.sqrt(dx * dx + dz * dz);
		String[] dirs = {"מזרחה ➡️", "דרום-מזרח ↘️", "דרומה ⬇️", "דרום-מערב ↙️", "מערבה ⬅️", "צפון-מערב ↖️", "צפונה ⬆️", "צפון-מזרח ↗️"};
		int i = (int) Math.round(Math.atan2(dz, dx) / (Math.PI / 4));
		return "🗺️ האוצר " + dirs[Math.floorMod(i, 8)] + ", בערך " + d + " בלוקים (" + (d < 10 ? "🔥 רותח!" : d < 25 ? "🔥 חם" : d < 50 ? "🌤️ פושר" : "🥶 קר") + ")";
	}

	void tickTreasure(ServerLevel l) {
		ServerPlayer p = p();
		if (treasure == null || p == null || l.getGameTime() % 10 != 0) return;
		if (p.blockPosition().distSqr(treasure) < 9) {
			Progress.title(p, "🏴‍☠️ מצאת את האוצר!", "תפתח את התיבה");
			say("🎉 מצאת את האוצר!!! הכל שלך 💎");
			reward(p, "מצאת אוצר שהענקית החביאה", 15, "treasures");
			treasure = null;
		} else if (l.getGameTime() % 600 == 0) {
			say(treasureHint());
		}
	}

	// ---- boss fight together ----
	private UUID bossMob;
	private long bossSince;

	boolean spawnBoss(ServerLevel l) {
		ServerPlayer p = p();
		if (p == null) return false;
		var z = EntityTypes.ZOMBIE.create(l, EntitySpawnReason.TRIGGERED);
		if (z == null) return false;
		BlockPos at = Builder.ahead(l, p.position(), p.getLookAngle(), 14);
		z.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
		z.getAttribute(Attributes.SCALE).setBaseValue(3);
		z.getAttribute(Attributes.MAX_HEALTH).setBaseValue(160);
		z.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(6);
		z.setHealth(160);
		z.setCustomName(Component.literal("👑 מלך הזומבים").withStyle(ChatFormatting.DARK_RED, ChatFormatting.BOLD));
		z.setCustomNameVisible(true);
		z.setPersistenceRequired();
		z.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.GOLDEN_HELMET));
		z.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
		z.addEffect(new MobEffectInstance(MobEffects.GLOWING, 20 * 600, 0));
		z.setTarget(p);
		l.addFreshEntity(z);
		l.sendParticles(ParticleTypes.EXPLOSION_EMITTER, z.getX(), z.getY() + 1, z.getZ(), 1, 0, 0, 0, 0);
		bossMob = z.getUUID();
		bossSince = l.getGameTime();
		g.orderFight(e -> e.getUUID().equals(bossMob));
		return true;
	}

	void tickBoss(ServerLevel l) {
		if (bossMob == null || l.getGameTime() % 10 != 0) return;
		Entity e = l.getEntity(bossMob);
		ServerPlayer p = p();
		if (e == null || !e.isAlive()) {
			bossMob = null;
			if (p != null) {
				Progress.title(p, "🐉 ניצחנו את הבוס!", "צוות מנצח 💪");
				say("🎉🎉 ניצחנו ביחד את מלך הזומבים!!! אנחנו הצוות הכי טוב!");
				reward(p, "ניצחתם ביחד את מלך הזומבים", 20, "bossKills", new ItemStack(Items.DIAMOND, 5), new ItemStack(Items.GOLDEN_APPLE, 2));
			}
		} else if (l.getGameTime() - bossSince > 20 * 300) {
			e.discard();
			bossMob = null;
			say("הבוס ברח 😤 פחדן!");
		}
	}

	// =============== MAGIC ===============

	private long flyUntil;

	String potion(String kind) {
		ServerPlayer p = p();
		if (p == null) return "";
		int t = 20 * 60;
		l().sendParticles(ParticleTypes.WITCH, p.getX(), p.getY() + 1, p.getZ(), 40, 0.5, 0.8, 0.5, 0.05);
		return switch (kind) {
			case "invisible" -> { p.addEffect(new MobEffectInstance(MobEffects.INVISIBILITY, t, 0)); yield "🫥 שיקוי היעלמות! אף אחד לא רואה אותך לדקה"; }
			case "fly" -> {
				p.getAbilities().mayfly = true;
				p.onUpdateAbilities();
				p.addTag(FLY_TAG); // if you leave while flying, it's taken away when you come back
				flyUntil = l().getGameTime() + t;
				yield "🕊️ שיקוי תעופה! לחץ רווח פעמיים ותעוף - לדקה אחת";
			}
			case "water" -> {
				p.addEffect(new MobEffectInstance(MobEffects.WATER_BREATHING, t * 3, 0));
				p.addEffect(new MobEffectInstance(MobEffects.DOLPHINS_GRACE, t * 3, 0));
				p.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, t * 3, 0));
				yield "🐠 שיקוי דג! אפשר לנשום ולשחות מהר מתחת למים";
			}
			case "speed" -> { p.addEffect(new MobEffectInstance(MobEffects.SPEED, t, 3)); p.addEffect(new MobEffectInstance(MobEffects.JUMP_BOOST, t, 2)); yield "⚡ שיקוי מהירות! רוץ!"; }
			case "giant" -> { GiantEntity.setPlayerSize(p, 3); yield "🍄 שיקוי ענק! עכשיו אתה בגודל 3"; }
			case "tiny" -> { GiantEntity.setPlayerSize(p, 0.25); yield "🐜 שיקוי הקטנה! עכשיו אתה קטנטן"; }
			default -> potion(new String[] {"invisible", "fly", "water", "speed"}[g.getRandom().nextInt(4)]);
		};
	}

	private void tickFlying(ServerLevel l) {
		ServerPlayer p = p();
		if (flyUntil == 0 || p == null || l.getGameTime() < flyUntil) return;
		flyUntil = 0;
		p.removeTag(FLY_TAG);
		if (!p.isCreative() && !p.isSpectator()) {
			p.getAbilities().mayfly = false;
			p.getAbilities().flying = false;
			p.onUpdateAbilities();
			p.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 20 * 20, 0));
			say("🕊️ השיקוי נגמר - אתה מרחף למטה לאט");
		}
	}

	private final List<Mob> frozen = new ArrayList<>();
	private long frozenUntil;

	int stopTime(ServerLevel l) {
		ServerPlayer p = p();
		if (p == null) return 0;
		unfreeze();
		for (Mob m : l.getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(48), m -> m != g && !m.isNoAi() && !(m instanceof GiantEntity))) {
			m.setNoAi(true);
			m.addTag(FROZEN_TAG); // if the world closes now, they get unfrozen when they load again
			m.setDeltaMovement(Vec3.ZERO);
			frozen.add(m);
		}
		frozenUntil = l.getGameTime() + 20 * 10;
		Progress.title(p, "⏸️ הזמן עצר!", "כל המפלצות קפאו ל-10 שניות");
		l.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.BELL_BLOCK, SoundSource.PLAYERS, 2f, 0.5f);
		return frozen.size();
	}

	private void unfreeze() {
		for (Mob m : frozen) if (m.isAlive()) { m.setNoAi(false); m.removeTag(FROZEN_TAG); }
		frozen.clear();
	}

	private void tickFrozen(ServerLevel l) {
		if (!frozen.isEmpty() && l.getGameTime() > frozenUntil) {
			unfreeze();
			say("▶️ הזמן ממשיך!");
		}
	}

	void moonTrip() {
		ServerPlayer p = p();
		if (p == null) return;
		g.weather("time set midnight");
		int top = l().getMaxY() - 2;
		int ticks = (int) Math.max(20, top - p.getY());
		p.addEffect(new MobEffectInstance(MobEffects.LEVITATION, ticks, 19, false, false));
		p.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, ticks + 20 * 180, 0, false, false));
		p.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, 20 * 240, 0, false, false));
		Progress.title(p, "🌙 טיסה לירח!", "תסתכל על הכוכבים ✨");
	}

	// ---- mirror twin ----
	private UUID twin;
	private Vec3 mirrorA, mirrorN;
	private long twinUntil;

	boolean mirror(ServerLevel l) {
		ServerPlayer p = p();
		if (p == null) return false;
		removeTwin(l);
		var m = EntityTypes.MANNEQUIN.create(l, EntitySpawnReason.TRIGGERED);
		if (m == null) return false;
		m.setComponent(DataComponents.PROFILE, net.minecraft.world.item.component.ResolvableProfile.createResolved(p.getGameProfile()));
		mirrorN = p.getLookAngle().multiply(1, 0, 1).normalize();
		mirrorA = p.position().add(mirrorN.scale(2.5));
		Vec3 pos = mirrored(p.position());
		m.snapTo(pos.x, pos.y, pos.z, p.getYRot() + 180, 0);
		l.addFreshEntity(m);
		l.sendParticles(ParticleTypes.END_ROD, pos.x, pos.y + 1, pos.z, 40, 0.4, 0.8, 0.4, 0.05);
		m.addTag(TWIN_TAG); // removed automatically if it's still around after the world reloads
		twin = m.getUUID();
		twinUntil = l.getGameTime() + 20 * 60;
		return true;
	}

	private Vec3 mirrored(Vec3 v) {
		double d = v.subtract(mirrorA).dot(mirrorN);
		return v.subtract(mirrorN.scale(2 * d));
	}

	private void tickTwin(ServerLevel l) {
		if (twin == null) return;
		Entity m = l.getEntity(twin);
		ServerPlayer p = p();
		if (m == null || p == null || l.getGameTime() > twinUntil) { removeTwin(l); return; }
		Vec3 pos = mirrored(p.position());
		Vec3 look = p.getLookAngle();
		Vec3 ml = look.subtract(mirrorN.scale(2 * look.dot(mirrorN)));
		float yaw = (float) (Math.atan2(-ml.x, ml.z) * 180 / Math.PI);
		m.snapTo(pos.x, pos.y, pos.z, yaw, p.getXRot());
		m.setYHeadRot(yaw);
		m.setPose(p.getPose());
	}

	private void removeTwin(ServerLevel l) {
		if (twin == null) return;
		Entity m = l.getEntity(twin);
		if (m != null) {
			l.sendParticles(ParticleTypes.POOF, m.getX(), m.getY() + 1, m.getZ(), 30, 0.3, 0.6, 0.3, 0.02);
			m.discard();
		}
		twin = null;
	}

	// =============== FUN ===============

	void sneeze(ServerLevel l) {
		g.swingNow();
		l.playSound(null, g.getX(), g.getEyeY(), g.getZ(), SoundEvents.PANDA_SNEEZE, SoundSource.NEUTRAL, 5f, 0.4f);
		l.sendParticles(ParticleTypes.SNEEZE, g.getX(), g.getEyeY(), g.getZ(), 120, g.getBbWidth() / 2, 1, g.getBbWidth() / 2, 0.4);
		double r = Math.max(10, g.getBbWidth() * 3);
		for (LivingEntity e : l.getEntitiesOfClass(LivingEntity.class, g.getBoundingBox().inflate(r), e -> e != g && e.isAlive())) {
			Vec3 push = e.position().subtract(g.position()).multiply(1, 0, 1).normalize().scale(e instanceof ServerPlayer ? 0.8 : 2.2);
			e.setDeltaMovement(push.x, e instanceof ServerPlayer ? 0.5 : 1.0, push.z);
			e.needsSync = true;
			if (e instanceof ServerPlayer sp) sp.connection.send(new net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket(sp));
		}
	}

	void bubbles() {
		ServerPlayer p = p();
		if (p == null) return;
		for (int i = 0; i < 6; i++)
			l().sendParticles(ParticleTypes.BUBBLE_POP, p.getX(), p.getY() + 0.5 + i * 0.4, p.getZ(), 25, 1.5, 0.6, 1.5, 0.02);
		p.addEffect(new MobEffectInstance(MobEffects.LEVITATION, 50, 0, false, false));
		p.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 20 * 10, 0, false, false));
	}

	String fish() {
		ServerPlayer p = p();
		if (p == null) return "";
		Item[] fish = {Items.COD, Items.SALMON, Items.TROPICAL_FISH, Items.PUFFERFISH};
		Item[] treasure = {Items.NAME_TAG, Items.SADDLE, Items.NAUTILUS_SHELL, Items.BOW, Items.DIAMOND, Items.ENCHANTED_GOLDEN_APPLE};
		List<ItemStack> got = new ArrayList<>();
		for (int i = 0; i < 3; i++) got.add(new ItemStack(fish[g.getRandom().nextInt(fish.length)]));
		got.add(new ItemStack(treasure[g.getRandom().nextInt(treasure.length)]));
		StringBuilder sb = new StringBuilder();
		for (ItemStack s : got) {
			if (!p.getInventory().add(s.copy())) p.spawnAtLocation(l(), s.copy());
			sb.append(s.getHoverName().getString()).append(", ");
		}
		g.swingNow();
		l().sendParticles(ParticleTypes.SPLASH, g.getX(), g.getY() + 1, g.getZ(), 60, 1.5, 0.3, 1.5, 0.1);
		return "🎣 שמתי יד בים ושלפתי: " + sb.substring(0, sb.length() - 2) + "!";
	}

	void birthday(ServerLevel l) {
		ServerPlayer p = p();
		if (p == null) return;
		BlockPos cake = Builder.ahead(l, p.position(), p.getLookAngle(), 2);
		if (l.getBlockState(cake).isAir()) l.setBlock(cake, Blocks.CAKE.defaultBlockState(), 3);
		g.fireworksShow();
		Progress.title(p, "🎂 יום הולדת שמח!!! 🎂", "מהענקית באהבה 💕");
		reward(p, "חגגנו לך יום הולדת", 15, "birthdays", new ItemStack(Items.CAKE), new ItemStack(Items.DIAMOND, 5),
				new ItemStack(Items.FIREWORK_ROCKET, 32), new ItemStack(Items.COOKIE, 16));
		g.orderDance(20 * 26);
	}

	// ---- karaoke: song + the words on your screen ----
	private int karaokeSong;
	private long karaokeStart = -1;
	private static final String[][] KARAOKE = {
			{"אני ענקית גדולה, ואתה קטן קטן", "אני אחזיק אותך ביד, ונטייל בכל מקום", "לה לה לה! אתה החבר שלי", "אני הכי אוהבת רק אותך בעולם 💕"},
			{"תן לי עוגייה, תן לי עוגייה", "אני אתן לך חיבוק ענק ענק ענק", "פרח אדום ותפוח, ועוד עוגייה אחת", "ואם לא תביא לי... אני אשב עליך! 😤"},
			{"לילה טוב חבר קטן, הכוכבים נדלקים", "אני שומרת עליך עד שהבוקר יגיע", "תעצום עיניים, אני פה לידך", "ענקית שאוהבת אותך לתמיד 🌙"}};
	private static final int[] KARAOKE_LEN = {26, 24, 36};

	void karaoke(int song) {
		karaokeSong = song;
		karaokeStart = l().getGameTime();
	}

	private void tickKaraoke(ServerLevel l) {
		ServerPlayer p = p();
		if (karaokeStart < 0 || p == null) return;
		long t = l.getGameTime() - karaokeStart;
		String[] lines = KARAOKE[karaokeSong - 1];
		int len = KARAOKE_LEN[karaokeSong - 1] * 20, step = (len - 40) / lines.length;
		for (int i = 0; i < lines.length; i++)
			if (t == 40 + (long) i * step) {
				p.connection.send(new net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket(5, step - 10, 5));
				p.connection.send(new net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket(Component.literal("🎤 " + lines[i]).withStyle(ChatFormatting.LIGHT_PURPLE)));
				p.connection.send(new net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket(Component.literal("🎶")));
			}
		if (t > len) karaokeStart = -1;
	}

	// ---- pets ----
	String pet(ServerLevel l, String kind) {
		ServerPlayer p = p();
		if (p == null) return "";
		BlockPos at = Builder.ahead(l, p.position(), p.getLookAngle(), 3);
		switch (kind) {
			case "cat", "bigcat" -> {
				var c = EntityTypes.CAT.create(l, EntitySpawnReason.TRIGGERED);
				if (c == null) return "";
				c.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
				c.tame(p);
				if (kind.equals("bigcat")) {
					c.getAttribute(Attributes.SCALE).setBaseValue(4);
					c.setCustomName(Component.literal("😺 מיצי של הענקית").withStyle(ChatFormatting.LIGHT_PURPLE));
				} else c.setCustomName(Component.literal("😺 חתלתול"));
				l.addFreshEntity(c);
				return kind.equals("bigcat") ? "😺 הנה מיצי - החתול הענק שלי! הוא שלך גם" : "😺 אילפתי לך חתול!";
			}
			case "wolf" -> {
				var w = EntityTypes.WOLF.create(l, EntitySpawnReason.TRIGGERED);
				if (w == null) return "";
				w.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
				w.tame(p);
				w.setCustomName(Component.literal("🐺 שומר"));
				l.addFreshEntity(w);
				return "🐺 אילפתי לך זאב! הוא ישמור עליך";
			}
			case "parrot" -> {
				var b = EntityTypes.PARROT.create(l, EntitySpawnReason.TRIGGERED);
				if (b == null) return "";
				b.snapTo(at.getX() + 0.5, at.getY() + 1, at.getZ() + 0.5);
				b.tame(p);
				l.addFreshEntity(b);
				return "🦜 אילפתי לך תוכי! (תתכופף לידו והוא יעלה לך על הכתף)";
			}
			case "horse" -> {
				var h = EntityTypes.HORSE.create(l, EntitySpawnReason.TRIGGERED);
				if (h == null) return "";
				h.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
				h.tameWithName(p);
				h.setItemSlot(EquipmentSlot.SADDLE, new ItemStack(Items.SADDLE));
				h.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0.38);
				h.getAttribute(Attributes.JUMP_STRENGTH).setBaseValue(1.0);
				h.setCustomName(Component.literal("🐴 ברק"));
				l.addFreshEntity(h);
				return "🐴 אילפתי לך סוס הכי מהיר בעולם - קוראים לו ברק! תעלה עליו";
			}
			case "dragon" -> {
				var gh = EntityTypes.HAPPY_GHAST.create(l, EntitySpawnReason.TRIGGERED);
				if (gh == null) return "";
				gh.snapTo(at.getX() + 0.5, at.getY() + 1, at.getZ() + 0.5);
				gh.setItemSlot(EquipmentSlot.BODY, new ItemStack(Items.HARNESS.pink()));
				gh.setCustomName(Component.literal("🐉 ענן-דרקון ורוד"));
				l.addFreshEntity(gh);
				return "🐉 הנה ענן-דרקון מעופף! קליק ימני עליו כדי לעלות ולעוף 😍";
			}
			default -> { return ""; }
		}
	}

	// ---- selfie: she poses with you, and your game takes a picture ----
	void selfie() {
		ServerPlayer p = p();
		if (p == null) return;
		Vec3 back = p.getLookAngle().multiply(1, 0, 1).normalize().scale(-(2 + g.getBbWidth() / 2));
		g.teleportTo(p.getX() + back.x, p.getY(), p.getZ() + back.z);
		g.setYRot(p.getYRot());
		g.swingNow();
	}

	// ---------- tick ----------

	private ServerLevel l() { return (ServerLevel) g.level(); }

	void tick(ServerLevel l) {
		tickTreasure(l);
		tickBoss(l);
		tickFlying(l);
		tickFrozen(l);
		tickTwin(l);
		tickKaraoke(l);
	}

	void cleanup(ServerLevel l) {
		unfreeze();
		removeTwin(l);
		if (raceGoal != null) endRace(l);
	}

	/** One random firework at a spot (used by the volcano). */
	void fireworkAt(ServerLevel level, Vec3 at) {
		var r = g.getRandom();
		int[] colors = {0xFF5F1F, 0xFFD21F, 0xFF2F2F, 0xFFFFFF};
		ItemStack rocket = new ItemStack(Items.FIREWORK_ROCKET);
		rocket.set(DataComponents.FIREWORKS, new net.minecraft.world.item.component.Fireworks(1 + r.nextInt(2),
				List.of(new net.minecraft.world.item.component.FireworkExplosion(net.minecraft.world.item.component.FireworkExplosion.Shape.LARGE_BALL,
						it.unimi.dsi.fastutil.ints.IntList.of(colors[r.nextInt(colors.length)]), it.unimi.dsi.fastutil.ints.IntList.of(0xFF8800), true, true))));
		level.addFreshEntity(new net.minecraft.world.entity.projectile.FireworkRocketEntity(level, at.x, at.y, at.z, rocket));
	}
}
