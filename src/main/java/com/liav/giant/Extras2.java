package com.liav.giant;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/**
 * Round 2 of fun: bowling, floor-is-lava, musical statues, shooting range, maze, "guess what I am",
 * tournament, teams, Simon says ("the giant says"), jealousy, daily gift, letters, dreams, cooking,
 * the End and Nether adventures, and daily quests.
 */
final class Extras2 {
	static final String TARGET_TAG = "giantfriend_target";
	private final GiantEntity g;

	Extras2(GiantEntity g) { this.g = g; }

	private ServerPlayer p() { return g.bossPlayer(); }
	private ServerLevel l() { return (ServerLevel) g.level(); }
	private void say(String s) { g.say(s); }
	private static String name(ServerPlayer p) { return p.getName().getString(); }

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

	private void reward(ServerPlayer p, String what, int xp, String counter, ItemStack... prizes) { g.extras.reward(p, what, xp, counter, prizes); }

	// which mini game is running (when g is in MINIGAME mode)
	enum Game { NONE, BOWLING, LAVA, STATUES, RANGE, MAZE, SIMON, FOOTBALL }
	Game game = Game.NONE;
	private long t0;

	private void begin(Game gm) {
		game = gm;
		t0 = l().getGameTime();
		g.setModeGame(GiantEntity.Mode.MINIGAME);
	}

	private void end() {
		game = Game.NONE;
		g.setModeFollow();
	}

	void tickGame(ServerLevel l) {
		long t = l.getGameTime() - t0;
		switch (game) {
			case BOWLING -> tickBowling(l, t);
			case LAVA -> tickLava(l, t);
			case STATUES -> tickStatues(l, t);
			case RANGE -> tickRange(l, t);
			case MAZE -> tickMaze(l, t);
			case SIMON -> tickSimon(l, t);
			case FOOTBALL -> tickFootball(l, t);
			default -> end();
		}
	}

	// =============== bowling ===============
	private final List<Mob> pins = new ArrayList<>();
	private final Map<Mob, Vec3> pinStart = new HashMap<>();
	private Vec3 lane, laneDir;
	private int herScore;

	boolean bowling() {
		ServerPlayer p = p();
		if (p == null) return false;
		gather(p);
		laneDir = p.getLookAngle().multiply(1, 0, 1).normalize();
		lane = g.position();
		g.teleportTo(p.getX() - laneDir.z * 4, p.getY(), p.getZ() + laneDir.x * 4);
		lane = g.position();
		setPins();
		begin(Game.BOWLING);
		return true;
	}

	private void setPins() {
		clearPins();
		Vec3 side = new Vec3(-laneDir.z, 0, laneDir.x);
		int k = 0;
		for (int row = 0; row < 4; row++)
			for (int i = 0; i <= row; i++) {
				var z = EntityTypes.ZOMBIE.create(l(), EntitySpawnReason.TRIGGERED);
				if (z == null) continue;
				Vec3 at = lane.add(laneDir.scale(22 + row * 1.6)).add(side.scale((i - row / 2.0) * 1.6));
				int y = Builder.ground(l(), (int) Math.floor(at.x), (int) Math.floor(at.z));
				z.snapTo(at.x, y, at.z);
				z.setNoAi(true);
				z.setBaby(true);
				z.setPermanentlyInvulnerable(true);
				z.setCustomName(Component.literal("🎳"));
				z.addTag(TARGET_TAG);
				l().addFreshEntity(z);
				z.addTag(Extras.TWIN_TAG); // removed if the world closes in the middle
				pins.add(z);
				pinStart.put(z, z.position());
				k++;
			}
	}

	private int knocked() {
		int n = 0;
		for (Mob m : pins) if (!m.isAlive() || m.position().distanceTo(pinStart.get(m)) > 1.2) n++;
		return n;
	}

	private void knock(Vec3 from, double r) {
		for (Mob m : pins)
			if (m.isAlive() && m.position().distanceTo(from) < r) {
				Vec3 push = m.position().subtract(from).multiply(1, 0, 1).normalize().add(laneDir).normalize().scale(1.4);
				m.setNoAi(false);
				m.setDeltaMovement(push.x, 0.6, push.z);
				m.needsSync = true;
			}
	}

	private void tickBowling(ServerLevel l, long t) {
		ServerPlayer p = p();
		if (p == null) { clearPins(); end(); return; }
		if (t == 0) say("🎳 באולינג! קודם אני מגלגלת... ואז תורך - תרוץ לתוך הפינים!");
		if (t >= 40 && t < 40 + 30) { // she charges down the lane
			Vec3 to = lane.add(laneDir.scale(1.0 * (t - 40)));
			g.setPos(to.x, Builder.ground(l, (int) Math.floor(to.x), (int) Math.floor(to.z)), to.z);
			knock(g.position(), g.getBbWidth() / 2 + 1.5);
			l.sendParticles(ParticleTypes.CLOUD, g.getX(), g.getY() + 0.3, g.getZ(), 6, 1, 0.1, 1, 0.02);
		}
		if (t == 100) {
			herScore = knocked();
			titleAll(herScore >= 10 ? "🎳 סטרייק!!!" : "🎳 " + herScore + " פינים", "הענקית");
			say(herScore >= 10 ? "סטרייק!!! 😎🎳" : "הפלתי " + herScore + " פינים! עכשיו תורך - יש לך 15 שניות לרוץ לתוך הפינים 🏃");
			g.teleportTo(lane.x, lane.y, lane.z);
			setPins();
		}
		if (t > 100 && t < 400) for (ServerPlayer sp : playing()) knock(sp.position(), 1.4);
		if (t == 400) {
			int you = knocked();
			titleAll("🎳 " + you + " פינים!", you > herScore ? "ניצחת! 🏆" : you == herScore ? "תיקו" : "הענקית ניצחה");
			if (you > herScore) reward(p, "ניצחת את הענקית בבאולינג", 10, "bowlWins", new ItemStack(Items.DIAMOND, 2));
			else say(you == herScore ? "תיקו! 🤝" : "😎 ניצחתי בבאולינג!");
			clearPins();
			end();
		}
	}

	private void clearPins() {
		for (Mob m : pins) m.discard();
		pins.clear();
		pinStart.clear();
	}

	// =============== the floor is lava ===============
	private List<BlockPos> floor = new ArrayList<>();
	private final Set<UUID> outPlayers = new HashSet<>();
	private int floorY;

	boolean lavaFloor() {
		ServerPlayer p = p();
		if (p == null) return false;
		gather(p);
		outPlayers.clear();
		BlockPos c = p.blockPosition().above(12);
		floorY = c.getY();
		for (int dx = -5; dx <= 5; dx++) for (int dz = -5; dz <= 5; dz++) g.tempBlocks.put(c.offset(dx, 0, dz), l().getBlockState(c.offset(dx, 0, dz)));
		floor = Builder.lavaFloor(l(), c);
		int i = 0;
		for (ServerPlayer sp : playing()) {
			sp.teleportTo(c.getX() + 0.5 + (i % 3) * 2 - 2, floorY + 1, c.getZ() + 0.5 + (i / 3) * 2 - 2);
			sp.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 20 * 90, 0, false, false));
			i++;
		}
		java.util.Collections.shuffle(floor);
		begin(Game.LAVA);
		titleAll("🔥 הרצפה היא לבה!", "הבלוקים נעלמים... אל תיפלו!");
		return true;
	}

	private void tickLava(ServerLevel l, long t) {
		if (t > 60 && t % 12 == 0 && !floor.isEmpty()) {
			BlockPos b = floor.remove(0);
			l.sendParticles(ParticleTypes.FLAME, b.getX() + 0.5, b.getY() + 1, b.getZ() + 0.5, 8, 0.3, 0.1, 0.3, 0.01);
			l.setBlock(b, g.tempBlocks.getOrDefault(b, Blocks.AIR.defaultBlockState()), 3);
		}
		List<ServerPlayer> in = new ArrayList<>();
		for (ServerPlayer sp : playing()) {
			if (outPlayers.contains(sp.getUUID())) continue;
			if (sp.getY() < floorY - 1.5) {
				outPlayers.add(sp.getUUID());
				Progress.title(sp, "🔥 נפלת ללבה!", "(בכאילו 😄)");
				say("🔥 " + name(sp) + " נפל!");
			} else in.add(sp);
		}
		boolean multi = playing().size() > 1;
		if ((multi && in.size() <= 1) || in.isEmpty() || floor.isEmpty() || t > 20 * 120) {
			for (ServerPlayer w : in) {
				Progress.title(w, "🏆 ניצחת!", "אתה מלך הלבה");
				reward(w, "ניצחת ב'הרצפה היא לבה'", 10, "lavaWins", new ItemStack(Items.DIAMOND, 2));
			}
			if (in.isEmpty()) say("כולם נפלו! 😆 עוד סיבוב?");
			for (BlockPos b : new ArrayList<>(g.tempBlocks.keySet()))
				if (b.getY() == floorY) { l.setBlock(b, g.tempBlocks.remove(b), 3); }
			floor.clear();
			end();
		}
	}

	// =============== musical statues ===============
	private boolean frozenPhase;
	private long phaseEnd;
	private int round;
	private final Map<UUID, Vec3> statuePos = new HashMap<>();

	boolean statues() {
		ServerPlayer p = p();
		if (p == null) return false;
		gather(p);
		outPlayers.clear();
		round = 0;
		frozenPhase = false;
		phaseEnd = l().getGameTime() + 80 + g.getRandom().nextInt(80);
		begin(Game.STATUES);
		titleAll("🎵 פסלים מוזיקליים!", "רקדו כשיש מוזיקה - קפאו כשהיא נעצרת!");
		return true;
	}

	private void tickStatues(ServerLevel l, long t) {
		long now = l.getGameTime();
		if (!frozenPhase) {
			if (now % 5 == 0) {
				float pitch = 0.5f + g.getRandom().nextFloat() * 1.5f;
				l.playSound(null, g.getX(), g.getEyeY(), g.getZ(), SoundEvents.NOTE_BLOCK_HARP.value(), SoundSource.RECORDS, 3f, pitch);
				l.sendParticles(ParticleTypes.NOTE, g.getX(), g.getEyeY() + 1, g.getZ(), 1, 1, 0.5, 1, 1);
			}
			if (now % 20 == 0) g.doJump();
			if (now >= phaseEnd) {
				frozenPhase = true;
				phaseEnd = now + 70;
				statuePos.clear();
				titleAll("🛑 קפאו!!!", "אל תזוזו...");
			}
		} else {
			if (now == phaseEnd - 60) for (ServerPlayer sp : playing()) statuePos.put(sp.getUUID(), sp.position());
			if (now > phaseEnd - 60)
				for (ServerPlayer sp : playing()) {
					if (outPlayers.contains(sp.getUUID())) continue;
					Vec3 was = statuePos.get(sp.getUUID());
					if (was != null && sp.position().multiply(1, 0, 1).distanceTo(was.multiply(1, 0, 1)) > 0.35) {
						outPlayers.add(sp.getUUID());
						Progress.title(sp, "😆 זזת!", "יצאת מהמשחק");
						say("👀 ראיתי את " + name(sp) + " זז! יצאת 😆");
					}
				}
			if (now >= phaseEnd) {
				round++;
				List<ServerPlayer> in = new ArrayList<>();
				for (ServerPlayer sp : playing()) if (!outPlayers.contains(sp.getUUID())) in.add(sp);
				boolean multi = playing().size() > 1;
				if (round >= 5 || in.isEmpty() || (multi && in.size() <= 1)) {
					for (ServerPlayer w : in) {
						Progress.title(w, "🏆 ניצחת!", "פסל מושלם");
						reward(w, "ניצחת בפסלים מוזיקליים", 8, "statueWins", new ItemStack(Items.EMERALD, 3));
					}
					if (in.isEmpty()) say("כולם זזו! 😂");
					end();
					return;
				}
				frozenPhase = false;
				phaseEnd = now + 60 + g.getRandom().nextInt(100);
				titleAll("🎶 רוקדים!", "סיבוב " + (round + 1));
			}
		}
	}

	// =============== shooting range ===============
	private final Map<UUID, Integer> score = new HashMap<>();
	private final List<UUID> targets = new ArrayList<>();

	boolean range() {
		ServerPlayer p = p();
		if (p == null) return false;
		gather(p);
		score.clear();
		for (ServerPlayer sp : playing()) {
			ItemStack bow = new ItemStack(Items.BOW);
			g.enchanted(bow, net.minecraft.world.item.enchantment.Enchantments.INFINITY, 1, null, 0);
			if (!sp.getInventory().add(bow)) sp.spawnAtLocation(l(), bow);
			if (!sp.getInventory().add(new ItemStack(Items.ARROW))) sp.spawnAtLocation(l(), new ItemStack(Items.ARROW));
		}
		for (int i = 0; i < 6; i++) spawnTarget(p);
		begin(Game.RANGE);
		titleAll("🏹 מטווח!", "פגעו במטרות המעופפות - דקה אחת");
		return true;
	}

	private void spawnTarget(ServerPlayer p) {
		var s = EntityTypes.SLIME.create(l(), EntitySpawnReason.TRIGGERED);
		if (s == null) return;
		Vec3 look = p.getLookAngle().multiply(1, 0, 1).normalize(), side = new Vec3(-look.z, 0, look.x);
		Vec3 at = p.position().add(look.scale(12 + g.getRandom().nextDouble() * 14)).add(side.scale((g.getRandom().nextDouble() - 0.5) * 20));
		s.setSize(1, true);
		s.snapTo(at.x, p.getY() + 2 + g.getRandom().nextDouble() * 6, at.z);
		s.setNoAi(true);
		s.setNoGravity(true);
		s.addEffect(new MobEffectInstance(MobEffects.GLOWING, 20 * 120, 0));
		s.addTag(TARGET_TAG);
		l().addFreshEntity(s);
		s.addTag(Extras.TWIN_TAG);
		targets.add(s.getUUID());
	}

	/** A target (or pin) died - who shot it gets a point. */
	void targetKilled(LivingEntity e, ServerPlayer by) {
		if (game != Game.RANGE || !targets.remove(e.getUUID())) return;
		int n = score.merge(by.getUUID(), 1, Integer::sum);
		by.sendOverlayMessage(Component.literal("🎯 פגיעה! " + n));
		spawnTarget(by);
	}

	private void tickRange(ServerLevel l, long t) {
		long left = 20 * 60 - t;
		for (ServerPlayer sp : playing()) sp.sendOverlayMessage(Component.literal("🏹 " + Math.max(0, left / 20) + " שניות | פגיעות: " + score.getOrDefault(sp.getUUID(), 0)));
		if (left > 0) return;
		for (UUID u : targets) { Entity e = l.getEntity(u); if (e != null) e.discard(); }
		targets.clear();
		ServerPlayer best = null;
		StringBuilder sb = new StringBuilder("🏹 התוצאות: ");
		for (ServerPlayer sp : playing()) {
			int n = score.getOrDefault(sp.getUUID(), 0);
			sb.append(name(sp)).append(" ").append(n).append(" · ");
			if (best == null || n > score.getOrDefault(best.getUUID(), 0)) best = sp;
		}
		say(sb.toString());
		if (best != null && score.getOrDefault(best.getUUID(), 0) > 0) {
			titleAll("🏆 " + name(best) + " - צלף!", "");
			reward(best, "ניצחת במטווח", 10, "rangeWins", new ItemStack(Items.DIAMOND, 2));
		}
		end();
	}

	// =============== maze ===============
	private BlockPos mazeGoal;

	boolean maze() {
		ServerPlayer p = p();
		if (p == null) return false;
		gather(p);
		BlockPos c = Builder.ahead(l(), p.position(), p.getLookAngle(), 26);
		Builder.record();
		BlockPos entrance = Builder.maze(l(), c, g.getRandom());
		History.push((ServerLevel) g.level(), Builder.stopRecord());
		int N = 10, mx = N % 2 == 1 ? N : N - 1, S = 2 * N + 1;
		mazeGoal = c.offset(-S + mx * 2, 1, -S + mx * 2);
		for (ServerPlayer sp : playing()) sp.teleportTo(entrance.getX() + 0.5, entrance.getY(), entrance.getZ() + 0.5);
		begin(Game.MAZE);
		titleAll("🧩 מבוך!", "מצאו את התיבה באמצע");
		return true;
	}

	private void tickMaze(ServerLevel l, long t) {
		for (ServerPlayer sp : playing())
			if (sp.blockPosition().distSqr(mazeGoal) < 6) {
				titleAll("🏆 " + name(sp) + " יצא מהמבוך!", "");
				reward(sp, "פתרת את המבוך", 12, "mazeWins");
				say("🎉 " + name(sp) + " מצא את האמצע! התיבה שלך 💎 (\"תבטלי\" יעלים את המבוך)");
				end();
				return;
			}
		if (t > 20 * 300) { say("נגמר הזמן במבוך 😅 (\"תבטלי\" יעלים אותו)"); end(); }
	}

	// =============== Simon says ("the giant says") ===============
	private String simonAct;
	private boolean simonReal;
	private final Map<UUID, Double> startY = new HashMap<>();
	private final Map<UUID, boolean[]> did = new HashMap<>();
	private long roundStart;

	boolean simon() {
		ServerPlayer p = p();
		if (p == null) return false;
		gather(p);
		outPlayers.clear();
		round = 0;
		begin(Game.SIMON);
		titleAll("🗣️ הענקית אומרת!", "עשו רק מה ש\"הענקית אומרת\"");
		nextSimon();
		return true;
	}

	private static final String[][] ACTS = {{"jump", "קפצו!"}, {"crouch", "התכופפו!"}, {"up", "תסתכלו לשמיים!"}};

	private void nextSimon() {
		String[] a = ACTS[g.getRandom().nextInt(ACTS.length)];
		simonAct = a[0];
		simonReal = g.getRandom().nextFloat() < 0.7f;
		roundStart = l().getGameTime();
		startY.clear();
		did.clear();
		for (ServerPlayer sp : playing()) { startY.put(sp.getUUID(), sp.getY()); did.put(sp.getUUID(), new boolean[1]); }
		String line = (simonReal ? "הענקית אומרת: " : "") + a[1];
		titleAll(line, "");
		say("🗣️ " + line);
	}

	private void tickSimon(ServerLevel l, long t) {
		long since = l.getGameTime() - roundStart;
		for (ServerPlayer sp : playing()) {
			boolean[] d = did.get(sp.getUUID());
			if (d == null) continue;
			switch (simonAct) {
				case "jump" -> { if (sp.getY() > startY.getOrDefault(sp.getUUID(), sp.getY()) + 0.4) d[0] = true; }
				case "crouch" -> { if (sp.isShiftKeyDown() || sp.isCrouching()) d[0] = true; }
				default -> { if (sp.getXRot() < -50) d[0] = true; }
			}
		}
		if (since < 70) return;
		for (ServerPlayer sp : playing()) {
			if (outPlayers.contains(sp.getUUID())) continue;
			boolean d = did.getOrDefault(sp.getUUID(), new boolean[1])[0];
			if (d != simonReal) {
				outPlayers.add(sp.getUUID());
				Progress.title(sp, "😆 טעית!", simonReal ? "לא עשית את זה" : "אני לא אמרתי \"הענקית אומרת\"!");
				say("😆 " + name(sp) + " יצא!");
			}
		}
		round++;
		List<ServerPlayer> in = new ArrayList<>();
		for (ServerPlayer sp : playing()) if (!outPlayers.contains(sp.getUUID())) in.add(sp);
		if (round >= 8 || in.isEmpty() || (playing().size() > 1 && in.size() <= 1)) {
			for (ServerPlayer w : in) {
				Progress.title(w, "🏆 ניצחת!", "אתה מקשיב הכי טוב");
				reward(w, "ניצחת ב'הענקית אומרת'", 8, "simonWins", new ItemStack(Items.EMERALD, 3));
			}
			if (in.isEmpty()) say("כולם יצאו! 😂 עוד פעם?");
			end();
			return;
		}
		nextSimon();
	}

	// =============== football: she's the goalkeeper ===============
	private BlockPos field;
	private UUID ball;
	private int goals;

	boolean football() {
		ServerPlayer p = p();
		if (p == null) return false;
		gather(p);
		Builder.record();
		field = Builder.stadium(l(), Builder.ahead(l(), p.position(), p.getLookAngle(), 20));
		History.push((ServerLevel) g.level(), Builder.stopRecord());
		goals = 0;
		newBall();
		for (ServerPlayer sp : playing()) sp.teleportTo(field.getX() - 6.5, field.getY() + 1, field.getZ() + 0.5);
		begin(Game.FOOTBALL);
		titleAll("⚽ כדורגל!", "תבעטו (תרביצו) בכדור לשער שלה - 2 דקות");
		return true;
	}

	private void newBall() {
		Entity old = ball == null ? null : l().getEntity(ball);
		if (old != null) old.discard();
		var s = EntityTypes.SLIME.create(l(), EntitySpawnReason.TRIGGERED);
		if (s == null) return;
		s.setSize(2, true);
		s.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH).setBaseValue(1000);
		s.setHealth(1000);
		s.snapTo(field.getX() + 0.5, field.getY() + 1, field.getZ() + 0.5);
		s.setNoAi(true);
		s.setCustomName(Component.literal("⚽"));
		l().addFreshEntity(s);
		s.addTag(Extras.TWIN_TAG);
		ball = s.getUUID();
	}

	private void tickFootball(ServerLevel l, long t) {
		Entity b = ball == null ? null : l.getEntity(ball);
		if (b instanceof LivingEntity lb) lb.setHealth(1000);
		long left = 20 * 120 - t;
		for (ServerPlayer sp : playing()) sp.sendOverlayMessage(Component.literal("⚽ גולים: " + goals + " | " + Math.max(0, left / 20) + " שניות"));
		if (b == null) { newBall(); return; }
		double bx = b.getX() - field.getX(), bz = b.getZ() - field.getZ();
		// the goalkeeper slides along her goal line after the ball
		double gz = Math.max(-3, Math.min(3, bz));
		g.setPos(field.getX() + 16.5, field.getY() + 1, field.getZ() + gz);
		g.getLookControl().setLookAt(b);
		if (b.distanceTo(g) < g.getBbWidth() / 2 + 1.5) {
			b.setDeltaMovement(-1.2, 0.5, (g.getRandom().nextDouble() - 0.5));
			b.needsSync = true;
			g.swingNow();
			if (t % 40 == 0) say("🧤 הצלה!!!");
		}
		if (bx > 17.3 && Math.abs(bz) <= 3.5) {
			goals++;
			titleAll("⚽ גול!!!", "גולים: " + goals);
			l.sendParticles(ParticleTypes.TOTEM_OF_UNDYING, b.getX(), b.getY() + 1, b.getZ(), 60, 1, 1, 1, 0.3);
			say("😭 גול! הבקעת לי!");
			newBall();
		} else if (Math.abs(bx) > 19 || Math.abs(bz) > 12) newBall();
		if (left <= 0) {
			if (goals > 0) {
				ServerPlayer p = p();
				titleAll("⚽ " + goals + " גולים!", "כל הכבוד!");
				if (p != null) reward(p, "הבקעת " + goals + " גולים לענקית", 5 + goals * 3, "goals", new ItemStack(Items.DIAMOND, Math.min(5, goals)));
			} else say("😎 שוערת אלופה - לא נכנס אף גול!");
			Entity old = l.getEntity(ball);
			if (old != null) old.discard();
			ball = null;
			end();
		}
	}

	// =============== volcano eruption + space launch ===============
	BlockPos crater;
	private int eruptLeft;

	void erupt() { eruptLeft = 40; }

	private void tickErupt(ServerLevel l) {
		if (eruptLeft <= 0 || crater == null || l.getGameTime() % 4 != 0) return;
		eruptLeft--;
		l.sendParticles(ParticleTypes.LAVA, crater.getX() + 0.5, crater.getY() + 1, crater.getZ() + 0.5, 20, 1, 0.5, 1, 0.5);
		l.sendParticles(ParticleTypes.CAMPFIRE_SIGNAL_SMOKE, crater.getX() + 0.5, crater.getY() + 2, crater.getZ() + 0.5, 6, 0.5, 1, 0.5, 0.05);
		l.sendParticles(ParticleTypes.BUBBLE_POP, crater.getX() + 0.5, crater.getY() + 3, crater.getZ() + 0.5, 20, 2, 2, 2, 0.1);
		if (eruptLeft % 3 == 0) g.extras.fireworkAt(l, Vec3.atCenterOf(crater).add(0, 1, 0));
		if (eruptLeft % 10 == 0) l.playSound(null, crater.getX(), crater.getY(), crater.getZ(), SoundEvents.GENERIC_EXPLODE.value(), SoundSource.BLOCKS, 3f, 0.5f);
	}

	private long launchAt = -1;
	private BlockPos planetTop;

	void launch() {
		ServerPlayer p = p();
		if (p == null) return;
		int y = Math.min(l().getMaxY() - 12, (int) p.getY() + 140);
		Builder.record();
		planetTop = Builder.planet(l(), new BlockPos(p.getBlockX() + 30, y, p.getBlockZ()));
		Builder.stopRecord();
		launchAt = l().getGameTime();
	}

	private void tickLaunch(ServerLevel l) {
		ServerPlayer p = p();
		if (launchAt < 0 || p == null) return;
		long t = l.getGameTime() - launchAt;
		if (t == 0) Progress.title(p, "🚀 3", "מתכוננים לשיגור...");
		if (t == 20) Progress.title(p, "🚀 2", "");
		if (t == 40) Progress.title(p, "🚀 1", "");
		if (t == 60) {
			Progress.title(p, "🚀 שיגור!!!", "");
			p.addEffect(new MobEffectInstance(MobEffects.LEVITATION, 70, 30, false, false));
			l.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.FIREWORK_ROCKET_LAUNCH, SoundSource.PLAYERS, 3f, 0.5f);
		}
		if (t > 60 && t < 130) l.sendParticles(ParticleTypes.FLAME, p.getX(), p.getY() - 0.5, p.getZ(), 10, 0.2, 0.1, 0.2, 0.05);
		if (t == 130) {
			p.teleportTo(planetTop.getX() + 0.5, planetTop.getY(), planetTop.getZ() + 0.5);
			p.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 20 * 180, 0, false, false));
			Progress.title(p, "🪐 נחתת על כוכב לכת!", "ברוך הבא לחלל ✨");
			g.weather("time set midnight");
			launchAt = -1;
		}
	}

	// =============== guess what I am ===============
	private static final String[][] GUESS = {
			{"אני ירוק, אין לי ידיים, ואני עושה סססס... בום! מי אני?", "קריפר", "creeper"},
			{"אני שחור וגבוה, אני שונא מים ואני גונב בלוקים. מי אני?", "אנדרמן", "enderman"},
			{"אני לבן, נותן צמר, ועושה מההה. מי אני?", "כבשה", "sheep"},
			{"אני בלוק כחול ונוצץ שכולם רוצים. מה אני?", "יהלום", "diamond"},
			{"אני ענן מעופף ובוכה בנת'ר ויורה כדורי אש. מי אני?", "גאסט", "ghast"},
			{"אני ורודה, אומרת אוינק ואוהבת גזר. מי אני?", "חזיר", "pig"},
			{"אני בלוק שחור-סגול שצריך כדי לבנות פורטל. מה אני?", "אובסידיאן", "obsidian"},
			{"אני ענקית, ורודה, ואוהבת עוגיות. מי אני?", "ענקית", "giant"},
			{"אני הבוס הכי גדול באנד, יש לי כנפיים שחורות. מי אני?", "דרקון", "dragon"},
			{"אני בלוק אדום שמתפוצץ כשמדליקים אותי. מה אני?", "tnt", "טי אן טי"},
	};
	private int guessQ = -1;

	void startGuess() {
		ServerPlayer p = p();
		if (p == null) return;
		gather(p);
		int q;
		do q = g.getRandom().nextInt(GUESS.length); while (q == guessQ);
		guessQ = q;
		say("🤔 נחש מה אני! " + GUESS[q][0] + " (\"רמז\" / \"אני מוותר\")");
	}

	boolean guessOpen() { return guessQ >= 0; }

	/** Your guess. Returns true if this message was about the guessing game. */
	boolean guess(ServerPlayer p, String t) {
		if (guessQ < 0) return false;
		String[] q = GUESS[guessQ];
		if (Conversation.has(t, "מוותר", "אני מוותר", "give up")) {
			say("זה היה: " + q[1] + "! 😄");
			guessQ = -1;
			return true;
		}
		if (Conversation.has(t, "רמז", "hint")) {
			say("💡 רמז: זה מתחיל ב-\"" + q[1].charAt(0) + "\" ויש בזה " + q[1].length() + " אותיות");
			return true;
		}
		for (int i = 1; i < q.length; i++)
			if (t.contains(q[i])) {
				say("🎉 נכון!!! " + name(p) + " ניחש - זה " + q[1] + "!");
				reward(p, "ניחשת מה הענקית חשבה", 4, "guessRight", new ItemStack(Items.GOLD_INGOT, 2));
				guessQ = -1;
				return true;
			}
		if (t.trim().split("\\s+").length <= 2) {
			say("❌ לא... נסה שוב! 🤔");
			return true;
		}
		return false;
	}

	// =============== tournament (several games in a row) ===============
	private int tourStage = -1;
	private long tourNext;
	final Map<UUID, Integer> tourPoints = new HashMap<>();

	void startTournament() {
		ServerPlayer p = p();
		if (p == null) return;
		gather(p);
		tourPoints.clear();
		tourStage = 0;
		tourNext = l().getGameTime() + 60;
		titleAll("🏆 טורניר!", "4 משחקים - מי שמנצח הכי הרבה זוכה");
		say("🏆 טורניר! מירוץ ← טריוויה ← פסלים מוזיקליים ← מלחמת כדורי שלג. כל ניצחון = נקודה!");
	}

	void tournamentWin(ServerPlayer p) {
		if (tourStage >= 0) tourPoints.merge(p.getUUID(), 1, Integer::sum);
	}

	private void tickTournament(ServerLevel l) {
		if (tourStage < 0 || !g.isFollowing() || l.getGameTime() < tourNext) return;
		ServerPlayer p = p();
		if (p == null) { tourStage = -1; return; }
		switch (tourStage) {
			case 0 -> { g.extras.startRace(l); say("🏁 משחק 1: מירוץ!"); }
			case 1 -> { g.extras.askTrivia(); say("🧠 משחק 2: טריוויה!"); tourNext = l.getGameTime() + 20 * 45; }
			case 2 -> { statues(); say("🎵 משחק 3: פסלים מוזיקליים!"); }
			case 3 -> { g.extras.startSnowballs(l); say("❄️ משחק אחרון: מלחמת כדורי שלג!"); }
			default -> {
				ServerPlayer best = null;
				StringBuilder sb = new StringBuilder("🏆 סוף הטורניר! ");
				for (ServerPlayer sp : playing()) {
					int n = tourPoints.getOrDefault(sp.getUUID(), 0);
					sb.append(name(sp)).append(": ").append(n).append(" · ");
					if (best == null || n > tourPoints.getOrDefault(best.getUUID(), 0)) best = sp;
				}
				say(sb.toString());
				if (best != null) {
					titleAll("👑 " + name(best) + " אלוף הטורניר!", "");
					reward(best, "זכית בטורניר של הענקית", 25, "tournaments", new ItemStack(Items.DIAMOND, 8), new ItemStack(Items.TOTEM_OF_UNDYING));
				}
				tourStage = -1;
				return;
			}
		}
		tourStage++;
		if (tourStage != 2) tourNext = Math.max(tourNext, l.getGameTime() + 100);
	}

	// =============== jealous ===============
	private long lastJealous;

	private void tickJealous(ServerLevel l) {
		if (l.getGameTime() % 600 != 0 || l.getGameTime() - lastJealous < 20 * 60 * 6) return;
		List<ServerPlayer> all = l.getEntitiesOfClass(ServerPlayer.class, g.getBoundingBox().inflate(120));
		for (ServerPlayer a : all)
			for (ServerPlayer b : all)
				if (a != b && a.distanceTo(b) < 6 && a.distanceTo(g) > 25 && b.distanceTo(g) > 25 && g.isFollowing()) {
					lastJealous = l.getGameTime();
					say("😤 " + name(a) + " ו" + name(b) + " משחקים בלעדיי!!! גם אני רוצה 🥺");
					g.teleportToBoss();
					return;
				}
	}

	// =============== her: daily gift, letters, dreams, cooking ===============
	private static final Item[] DAILY = {Items.DIAMOND, Items.CAKE, Items.EMERALD, Items.GOLDEN_APPLE, Items.NAME_TAG, Items.COOKIE, Items.EXPERIENCE_BOTTLE};

	/** Called when she greets you: a little present once a day. */
	void dailyGift(ServerPlayer p, Progress f) {
		long day = g.day();
		if (f.lastGiftDay == day) return;
		f.lastGiftDay = day;
		Item it = DAILY[g.getRandom().nextInt(DAILY.length)];
		ItemStack s = new ItemStack(it, it == Items.COOKIE ? 8 : it == Items.EXPERIENCE_BOTTLE ? 5 : 1);
		if (!p.getInventory().add(s.copy())) p.spawnAtLocation(l(), s.copy());
		say("🎁 מתנה יומית בשבילך: " + s.getHoverName().getString() + "! 💕");
		if (day % 3 == 0) letter(p);
	}

	private static final String[] LETTERS = {
			"%s היקר,\nאתה החבר הכי קטן והכי גדול שלי. כשאתה לא פה, אני סופרת עננים ומחכה.\nאוהבת, הענקית 💕",
			"%s!\nאתמול חלמתי שהיינו שנינו ענקים ושיחקנו כדורגל עם הירח 😄\nתבוא מחר?\nהענקית",
			"לחבר שלי %s,\nמצאתי פרח הכי יפה בעולם ושמרתי לך אותו בלב (כי ביד הוא נמעך 😅).\nשלך, הענקית 🌸",
			"%s,\nסוד: אני קצת מפחדת מעכבישים. אבל כשאתה איתי אני אמיצה!\nהענקית 🕷️💪",
			"שלום %s!\nהכנתי לך רשימה של דברים שאני אוהבת: 1. אתה 2. עוגיות 3. שוב אתה.\nהענקית 🍪",
	};

	void letter(ServerPlayer p) {
		String text = String.format(LETTERS[g.getRandom().nextInt(LETTERS.length)], name(p));
		ItemStack b = Progress.book("💌 מכתב מהענקית", List.of(text), text);
		if (!p.getInventory().add(b)) p.spawnAtLocation(l(), b);
		say("💌 כתבתי לך מכתב! תפתח אותו 🥰");
	}

	private static final String[] DREAMS = {
			"💭 חלמתי שכל העולם עשוי מעוגיות... ואכלתי הר שלם 🍪",
			"💭 בחלום היית ענק ואני הייתי קטנה, וסחבת אותי לירח 🌙",
			"💭 חלמתי שזומבי ביקש ממני חיבוק... ונתתי לו! 🧟💕",
			"💭 חלמתי שעפתי עם הדרקון מעל ים של יהלומים 🐉💎",
			"💭 בחלום ניצחתי אותך באבן-נייר-ומספריים 100 פעם 😆",
	};
	private long napUntil = -1;
	private BlockPos napBed;

	void nap() {
		BlockPos head = g.blockPosition().offset(2, 0, 0), foot = head.north();
		g.tempBlocks.put(head, l().getBlockState(head));
		g.tempBlocks.put(foot, l().getBlockState(foot));
		var bed = Blocks.BED.pink().defaultBlockState().setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING, net.minecraft.core.Direction.SOUTH);
		l().setBlock(foot, bed.setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.BED_PART, net.minecraft.world.level.block.state.properties.BedPart.FOOT), 3);
		l().setBlock(head, bed.setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.BED_PART, net.minecraft.world.level.block.state.properties.BedPart.HEAD), 3);
		g.setModeGame(GiantEntity.Mode.IDLE);
		g.startSleeping(head);
		napBed = head;
		napUntil = l().getGameTime() + 20 * 60;
	}

	boolean napping() { return napUntil > 0; }

	void wake() {
		if (napUntil < 0) return;
		napUntil = -1;
		g.stopSleeping();
		if (napBed != null) {
			for (BlockPos b : List.of(napBed, napBed.north())) {
				var was = g.tempBlocks.remove(b);
				l().setBlock(b, was != null ? was : Blocks.AIR.defaultBlockState(), 3);
			}
			napBed = null;
		}
		g.setModeFollow();
	}

	/** A dream every few seconds while she sleeps (also in her house). */
	void dream(ServerLevel l) {
		if (l.getGameTime() % 160 != 80) return;
		say(DREAMS[g.getRandom().nextInt(DREAMS.length)]);
		l.sendParticles(ParticleTypes.BUBBLE_POP, g.getX(), g.getY() + g.getBbHeight(), g.getZ(), 30, 1, 1, 1, 0.02);
	}

	private long cookUntil = -1;

	void cook() { cookUntil = l().getGameTime() + 80; }

	private void tickCook(ServerLevel l) {
		if (cookUntil < 0) return;
		ServerPlayer p = p();
		if (l.getGameTime() % 6 == 0) {
			l.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, g.getX(), g.getY() + g.getBbHeight() * 0.6, g.getZ(), 2, 0.4, 0.2, 0.4, 0.01);
			l.playSound(null, g.getX(), g.getY(), g.getZ(), SoundEvents.SMOKER_SMOKE, SoundSource.BLOCKS, 1f, 1f);
			g.swingNow();
		}
		if (l.getGameTime() >= cookUntil) {
			cookUntil = -1;
			if (p == null) return;
			for (ItemStack s : List.of(new ItemStack(Items.CAKE), new ItemStack(Items.PUMPKIN_PIE, 4), new ItemStack(Items.COOKIE, 12),
					new ItemStack(Items.GOLDEN_CARROT, 8), new ItemStack(Items.RABBIT_STEW, 2)))
				if (!p.getInventory().add(s.copy())) p.spawnAtLocation(l, s.copy());
			say("🍳 הארוחה מוכנה!!! עוגה, פאי, עוגיות, גזר זהב ותבשיל - בתיאבון! 😋");
		}
	}

	// =============== adventures ===============
	boolean endTrip;

	/** When you arrive at the stronghold on an End trip: she fills the eyes and opens the portal. */
	void arrived(ServerLevel l) {
		if (!endTrip) return;
		endTrip = false;
		ServerPlayer p = p();
		if (Builder.openEndPortal(l, g.blockPosition())) say("🌌 מצאתי את הפורטל ושמתי בו את כל העיניים! קפוץ פנימה - ואני באה אחריך 🐉");
		else say("🔍 הפורטל עמוק מתחת לאדמה... תחפור למטה, וכשתמצא אותו תכתוב \"תפתחי את הפורטל\"");
	}

	void openPortalHere() {
		ServerPlayer p = p();
		if (p == null) return;
		say(Builder.openEndPortal(l(), p.blockPosition()) ? "🌌 פתחתי את הפורטל לאנד! קפוץ פנימה 🐉" : "לא מצאתי פה פורטל של האנד 🤷‍♀️ (צריך להיות ממש ליד)");
	}

	// =============== daily quests ===============
	enum Quest { FLOWERS, ZOMBIES, COBBLE, GIFTS, WOOD }

	private static final Set<Item> FLOWERS = Set.of(Items.POPPY, Items.DANDELION, Items.BLUE_ORCHID, Items.ALLIUM, Items.AZURE_BLUET,
			Items.RED_TULIP, Items.ORANGE_TULIP, Items.WHITE_TULIP, Items.PINK_TULIP, Items.OXEYE_DAISY, Items.CORNFLOWER,
			Items.LILY_OF_THE_VALLEY, Items.SUNFLOWER, Items.LILAC, Items.ROSE_BUSH, Items.PEONY);

	String quest(ServerPlayer p) {
		Progress f = g.friend(p);
		long day = g.day();
		if (f.questDay != day) {
			f.questDay = day;
			f.quest = Quest.values()[g.getRandom().nextInt(Quest.values().length)].name();
			f.questProgress = 0;
			f.questDone = false;
		}
		if (f.questDone) return "✅ כבר סיימת את המשימה של היום! מחר תהיה חדשה 😄";
		return "📜 המשימה של היום: " + switch (Quest.valueOf(f.quest)) {
			case FLOWERS -> "תביא לי 5 פרחים (תחזיק אותם ותכתוב \"סיימתי\")";
			case ZOMBIES -> "תנצח 5 זומבים (" + f.questProgress + "/5)";
			case COBBLE -> "תביא 32 אבן-חצץ (תכתוב \"סיימתי\" כשהן אצלך)";
			case GIFTS -> "תיתן לי 3 מתנות (" + f.questProgress + "/3)";
			case WOOD -> "תביא 16 בולי עץ (תכתוב \"סיימתי\" כשהם אצלך)";
		};
	}

	/** "I'm done!" - checks the quest. */
	String questCheck(ServerPlayer p) {
		Progress f = g.friend(p);
		if (f.quest == null || f.questDay != g.day()) return quest(p);
		if (f.questDone) return "✅ כבר סיימת היום!";
		boolean ok = switch (Quest.valueOf(f.quest)) {
			case FLOWERS -> take(p, s -> FLOWERS.contains(s.getItem()), 5);
			case COBBLE -> take(p, s -> s.is(Items.COBBLESTONE), 32);
			case WOOD -> take(p, s -> s.is(net.minecraft.tags.ItemTags.LOGS), 16);
			case ZOMBIES -> f.questProgress >= 5;
			case GIFTS -> f.questProgress >= 3;
		};
		if (!ok) return "עוד לא... " + quest(p);
		f.questDone = true;
		reward(p, "סיימת את המשימה היומית", 15, "quests", new ItemStack(Items.DIAMOND, 3), new ItemStack(Items.EXPERIENCE_BOTTLE, 8));
		return "🎉 המשימה הושלמה!!! קיבלת 3 יהלומים ובקבוקי ניסיון";
	}

	private boolean take(ServerPlayer p, java.util.function.Predicate<ItemStack> what, int need) {
		int have = 0;
		var inv = p.getInventory();
		for (int i = 0; i < inv.getContainerSize(); i++) if (what.test(inv.getItem(i))) have += inv.getItem(i).getCount();
		if (have < need) return false;
		int left = need;
		for (int i = 0; i < inv.getContainerSize() && left > 0; i++) {
			ItemStack s = inv.getItem(i);
			if (!what.test(s)) continue;
			int n = Math.min(left, s.getCount());
			s.shrink(n);
			left -= n;
		}
		return true;
	}

	/** Something counted for a quest (a zombie you beat, a gift you gave). */
	void questCount(ServerPlayer p, Quest q) {
		Progress f = g.friend(p);
		if (f.questDay != g.day() || f.questDone || f.quest == null || !f.quest.equals(q.name())) return;
		f.questProgress++;
		int need = q == Quest.ZOMBIES ? 5 : 3;
		p.sendOverlayMessage(Component.literal("📜 משימה: " + f.questProgress + "/" + need));
		if (f.questProgress >= need) say("📜 " + name(p) + " - המשימה הושלמה! תכתוב \"סיימתי\" כדי לקבל את הפרס 🎁");
	}

	// ---------- tick ----------

	void tick(ServerLevel l) {
		tickCook(l);
		tickErupt(l);
		tickLaunch(l);
		tickTournament(l);
		tickJealous(l);
		if (napUntil > 0) {
			dream(l);
			if (l.getGameTime() > napUntil) { wake(); say("🥱 בוקר טוב! ישנתי כל כך טוב 😊"); }
		}
	}

	void cleanup() {
		clearPins();
		if (ball != null) { Entity b = l().getEntity(ball); if (b != null) b.discard(); ball = null; }
		for (UUID u : targets) { Entity e = l().getEntity(u); if (e != null) e.discard(); }
		targets.clear();
		wake();
	}
}
