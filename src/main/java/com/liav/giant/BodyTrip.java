package com.liav.giant;

import java.util.ArrayList;
import java.util.List;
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
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/**
 * Doctor game: she gets sick, you shrink and go INSIDE her body (mouth, throat, lungs, heart, tummy, brain),
 * walk to the sick place and break all the green germs - while you hear her talking from outside.
 * The "body" is built high up in the sky above you and removed when you come out.
 */
final class BodyTrip {
	static final String INSIDE = "giantfriend_inside";
	static final String[] ROOMS = {"הפה 👄", "הגרון", "הריאות 🫁", "הלב 💓", "הבטן", "המוח 🧠"};
	private static final int ROOM = 16, N = 6;

	record Illness(String name, int room, String start, String[] outside, String cured) {}

	static final Illness[] ILLNESSES = {
			new Illness("כאב גרון", 1, "אחח... כואב לי הגרון! 🤒 יש לי שם חיידקים...",
					new String[] {"קשה לי לבלוע... 😣", "הגרון שלי מגרד! תמהר!", "כשאני מדברת זה כואב... 🤐"}, "הגרון כבר לא כואב! אני יכולה לשיר שוב! 🎵"),
			new Illness("שיעול", 2, "אחי-אחי! 😷 אני משתעלת כל הזמן... יש חיידקים בריאות!",
					new String[] {"אחי! אחי! 😷 סליחה אם זה מרעיד אותך!", "קשה לי לנשום עמוק...", "תחזיק חזק, אני עוד מעט משתעלת!"}, "אני נושמת עמוק! ששש... איזה כיף 🌬️"),
			new Illness("לב עייף", 3, "הלב שלי עייף... 💔 חיידקים מאטים אותו!",
					new String[] {"בום... בום... הלב שלי לאט 💔", "אני מרגישה חלשה...", "רק אתה יכול להציל את הלב שלי! 🩵"}, "בום-בום-בום! הלב שלי חזק שוב! 💖"),
			new Illness("כאב בטן", 4, "אוי, כואבת לי הבטן! 🤢 אכלתי יותר מדי עוגיות...",
					new String[] {"גררר... הבטן שלי מקרקרת! 😖", "לא אוכלת יותר 100 עוגיות ביום, מבטיחה!", "אוי אוי הבטן..."}, "הבטן כבר לא כואבת! עכשיו אני רעבה 😋"),
			new Illness("כאב ראש", 5, "כואב לי הראש! 🤕 יש חיידקים במוח שעושים לי רעש...",
					new String[] {"יש לי בום-בום בראש... 🤕", "אני לא מצליחה לחשוב...", "שששש... לאט בבקשה, הראש כואב"}, "הראש כבר לא כואב! אני חושבת צלול 🧠✨")};

	private static final String[] ROOM_LINES = {
			"חחח זה מדגדג לי בפה! 😆 רק אל תנגוס לי בשן!",
			"אחח... אני מרגישה אותך בגרון! 😮",
			"ששש... אני נושמת עמוק, תחזיק חזק! 🌬️",
			"בום-בום... אתה שומע את הלב שלי? 💓",
			"גררר... זאת הבטן שלי מקרקרת! 😅",
			"אתה במוח שלי?! עכשיו אתה יודע מה אני חושבת... (חושבת עליך! 🩵)"};

	private final GiantEntity g;
	private final UUID who;
	private final BlockPos base;
	private final Vec3 origin;
	private final double oldScale;
	final int illness;
	private final List<BlockPos> germs = new ArrayList<>();
	private int ticks, lastRoom = -1, cureTimer, total;
	private UUID boss;
	private boolean bossDone;
	private int syringe = 3;
	static final String STETHO = "🩺 סטטוסקופ", SYRINGE = "💉 מזרק תרופה", PLASTER = "🩹 פלסטר";

	private BodyTrip(GiantEntity g, UUID who, BlockPos base, Vec3 origin, double oldScale, int illness) {
		this.g = g; this.who = who; this.base = base; this.origin = origin; this.oldScale = oldScale; this.illness = illness;
	}

	// ================= start =================

	static void start(GiantEntity g, ServerPlayer p, int ill) {
		ServerLevel l = (ServerLevel) p.level();
		if (ill < 0) ill = g.getRandom().nextInt(ILLNESSES.length);
		Illness il = ILLNESSES[ill];
		BlockPos base = new BlockPos(p.getBlockX() - ROOM * 2, l.getMaxY() - 12, p.getBlockZ());
		BodyTrip t = new BodyTrip(g, p.getUUID(), base, p.position(), p.getAttribute(Attributes.SCALE).getBaseValue(), ill);
		t.build(l);
		t.placeGerms(l);
		giveTool(p, Items.LEAD, STETHO);
		giveTool(p, Items.STICK, SYRINGE);
		giveTool(p, Items.PAPER, PLASTER);
		g.trip = t;
		g.getNavigation().stop();
		g.ejectPassengers();
		g.say("🤒 " + il.start());
		g.say("🔬 אני מקטינה אותך לגודל של חיידק ומכניסה אותך לגוף שלי... תעבור חדר-חדר עד " + ROOMS[il.room()]
				+ " ותשבור את כל החיידקים הירוקים! 🦠");
		g.say("🩺 קיבלת מכשירים (קליק ימני): סטטוסקופ = איפה החיידקים · מזרק = הורג חיידקים קרובים (3 פעמים) · פלסטר = מרפא אותך. ובסוף... מלך החיידקים 👑");
		p.stopRiding();
		p.getAttribute(Attributes.SCALE).setBaseValue(0.5);
		p.addTag(INSIDE);
		p.teleportTo(base.getX() + 5.5, base.getY() + 1, base.getZ() + 0.5);
		p.resetFallDistance();
		Progress.title(p, "🦠 נכנסת לגוף של הענקית!", "החיידקים נמצאים " + in(ROOMS[il.room()]) + "  (\"תוציאי אותי\" כדי לצאת)");
	}

	// ================= the body =================

	private int x0(int room) { return base.getX() + room * ROOM; }

	private void build(ServerLevel l) {
		Block[][] look = { // walls, floor
				{Blocks.WOOL.pink(), Blocks.WOOL.red()},
				{Blocks.CONCRETE.pink(), Blocks.WOOL.pink()},
				{Blocks.WOOL.pink(), Blocks.WOOL.white()},
				{Blocks.WOOL.red(), Blocks.CONCRETE.red()},
				{Blocks.CONCRETE.orange(), Blocks.CONCRETE.lime()},
				{Blocks.CONCRETE.pink(), Blocks.WOOL.pink()}};
		int y0 = base.getY(), z = base.getZ();
		for (int r = 0; r < N; r++) {
			int x = x0(r);
			Block wall = look[r][0], floor = look[r][1];
			if (g.isSister()) { // her little sister is blue-ish inside
				wall = r % 2 == 0 ? Blocks.WOOL.lightBlue() : Blocks.CONCRETE.lightBlue();
				floor = r % 2 == 0 ? Blocks.WOOL.white() : Blocks.WOOL.cyan();
			}
			for (int dx = 0; dx <= 10; dx++)
				for (int dz = -5; dz <= 5; dz++)
					for (int dy = 0; dy <= 7; dy++) {
						boolean shell = dx == 0 || dx == 10 || Math.abs(dz) == 5 || dy == 0 || dy == 7;
						Block b = !shell ? Blocks.AIR : dy == 0 ? floor : wall;
						if (dy == 7 && (dx == 5 && dz == 0 || (dx == 2 || dx == 8) && Math.abs(dz) == 3)) b = Blocks.GLOWSTONE;
						set(l, x + dx, y0 + dy, z + dz, b);
					}
			// doorways to the next / previous room
			for (int dz = -1; dz <= 1; dz++)
				for (int dy = 1; dy <= 3; dy++) {
					if (r < N - 1) set(l, x + 10, y0 + dy, z + dz, Blocks.AIR);
					if (r > 0) set(l, x, y0 + dy, z + dz, Blocks.AIR);
				}
			decorate(l, r, x, y0, z);
			// tunnel to the next room
			if (r < N - 1)
				for (int dx = 11; dx <= 15; dx++)
					for (int dz = -2; dz <= 2; dz++)
						for (int dy = 0; dy <= 4; dy++) {
							boolean shell = Math.abs(dz) == 2 || dy == 0 || dy == 4;
							set(l, x + dx, y0 + dy, z + dz, !shell ? Blocks.AIR : dy == 4 && dx == 13 && dz == 0 ? Blocks.SHROOMLIGHT : Blocks.WOOL.pink());
						}
		}
	}

	private static void decorate(ServerLevel l, int r, int x, int y, int z) {
		switch (r) {
			case 0 -> { // teeth and a tongue
				for (int dx = 1; dx <= 9; dx += 2) {
					set(l, x + dx, y + 6, z - 4, Blocks.QUARTZ_BLOCK);
					set(l, x + dx, y + 6, z + 4, Blocks.QUARTZ_BLOCK);
					set(l, x + dx, y + 1, z - 4, Blocks.QUARTZ_BLOCK);
					set(l, x + dx, y + 1, z + 4, Blocks.QUARTZ_BLOCK);
				}
			}
			case 1 -> { // throat rings
				for (int dx = 2; dx <= 8; dx += 3)
					for (int dz = -4; dz <= 4; dz++) set(l, x + dx, y + 6, z + dz, Blocks.WOOL.red());
			}
			case 2 -> { // fluffy air clouds
				for (int[] c : new int[][] {{3, 5, -2}, {7, 4, 2}, {5, 6, 0}})
					for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++)
						if (Math.abs(dx) + Math.abs(dz) < 2) set(l, x + c[0] + dx, y + c[1], z + c[2] + dz, Blocks.WOOL.white());
			}
			case 3 -> { // the heart itself
				for (int dy = 1; dy <= 3; dy++) set(l, x + 5, y + dy, z + 3, Blocks.REDSTONE_BLOCK);
				for (int dy = 1; dy <= 3; dy++) set(l, x + 5, y + dy, z - 3, Blocks.REDSTONE_BLOCK);
			}
			case 4 -> { // tummy juice puddles
				for (int dx = 2; dx <= 8; dx += 3) set(l, x + dx, y, z + 3, Blocks.STAINED_GLASS.lime());
			}
			case 5 -> { // brain wrinkles
				for (int dx = 1; dx <= 9; dx++) {
					set(l, x + dx, y + 6, z + ((dx % 4) - 2), Blocks.WOOL.magenta());
					set(l, x + dx, y + 3 + dx % 3, z - 4, Blocks.WOOL.magenta());
					set(l, x + dx, y + 3 + (dx + 1) % 3, z + 4, Blocks.WOOL.magenta());
				}
			}
			default -> {}
		}
	}

	private static void set(ServerLevel l, int x, int y, int z, Block b) {
		l.setBlock(new BlockPos(x, y, z), b.defaultBlockState(), 2);
	}

	private void placeGerms(ServerLevel l) {
		int r = ILLNESSES[illness].room(), x = x0(r), y = base.getY(), z = base.getZ();
		var rnd = g.getRandom();
		for (int tryN = 0; germs.size() < (g.isSister() ? 6 : 10) && tryN < 200; tryN++) {
			int dx = 1 + rnd.nextInt(9), dy = 1 + rnd.nextInt(5), dz = -4 + rnd.nextInt(9);
			boolean onWall = Math.abs(dz) == 4 || dy == 1 || dy == 6 || (dx == 1 || dx == 9) && Math.abs(dz) > 1;
			if (!onWall || Math.abs(dz) <= 1 && dy <= 3 && (dx <= 2 || dx >= 8)) continue; // keep the doors free
			BlockPos b = new BlockPos(x + dx, y + dy, z + dz);
			if (!l.getBlockState(b).isAir() || germs.contains(b)) continue;
			l.setBlock(b, Blocks.SLIME_BLOCK.defaultBlockState(), 2);
			germs.add(b);
		}
		total = germs.size();
	}

	private void clear(ServerLevel l) {
		for (BlockPos b : BlockPos.betweenClosed(base.offset(0, 0, -5), base.offset(ROOM * N, 7, 5)))
			if (!l.getBlockState(b).isAir()) l.setBlock(b, Blocks.AIR.defaultBlockState(), 2);
	}

	// ================= every tick =================

	void tick(ServerLevel l) {
		ServerPlayer p = l.getServer().getPlayerList().getPlayer(who);
		if (p == null || p.level() != l) return; // wait for you to come back
		if (!p.isAlive()) { finish(l, false); return; }
		ticks++;
		g.getNavigation().stop();
		Illness il = ILLNESSES[illness];
		// fell out somehow? back into the mouth
		if (p.getY() < base.getY() - 3 || Math.abs(p.getZ() - base.getZ()) > 8) {
			p.teleportTo(base.getX() + 5.5, base.getY() + 1, base.getZ() + 0.5);
			p.resetFallDistance();
		}
		int room = (int) Math.floor((p.getX() - base.getX()) / ROOM);
		if (room != lastRoom && room >= 0 && room < N) {
			lastRoom = room;
			p.sendSystemMessage(Component.literal("📍 אתה " + in(ROOMS[room])).withStyle(ChatFormatting.YELLOW), true);
			if (cureTimer == 0) g.say(ROOM_LINES[room]);
		}
		// what you hear from inside
		if (room == 3 && ticks % 20 == 0) l.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.WARDEN_HEARTBEAT, SoundSource.NEUTRAL, 1f, 1f);
		if (room == 4 && ticks % 90 == 0) l.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.NOTE_BLOCK_BASS.value(), SoundSource.NEUTRAL, 1f, 0.5f);
		if (room == 2 && ticks % 80 == 0) l.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.PLAYER_BREATH, SoundSource.NEUTRAL, 1f, 0.6f);
		if (cureTimer == 0 && ticks % 400 == 200) {
			String[] o = il.outside();
			g.say(o[g.getRandom().nextInt(o.length)] + (room != il.room() ? " (החיידקים " + in(ROOMS[il.room()]) + ")" : ""));
		}
		// germs
		if (ticks % 10 == 0 && cureTimer == 0) {
			int before = germs.size();
			germs.removeIf(b -> !l.getBlockState(b).is(Blocks.SLIME_BLOCK));
			if (germs.size() < before) {
				l.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.SLIME_SQUISH_SMALL, SoundSource.NEUTRAL, 1f, 1.2f);
				p.sendSystemMessage(Component.literal("🦠 נשארו " + germs.size() + " מתוך " + total + " חיידקים").withStyle(ChatFormatting.GREEN), true);
				if (!germs.isEmpty() && g.getRandom().nextInt(3) == 0) g.say(new String[] {"אוי, זה כבר עוזר! 😮‍💨", "עוד קצת! 💪", "אני מרגישה יותר טוב! 🩵"}[g.getRandom().nextInt(3)]);
			}
			for (BlockPos b : germs) l.sendParticles(ParticleTypes.ITEM_SLIME, b.getX() + 0.5, b.getY() + 0.5, b.getZ() + 0.5, 2, 0.4, 0.4, 0.4, 0);
			if (germs.isEmpty() && !bossDone && boss == null) spawnKing(l);
			if (germs.isEmpty() && bossDone) {
				cureTimer = 80;
				g.say("🩺 " + il.cured());
				g.say("עכשיו אני מוציאה אותך... אפ... אפ... 🤧");
				Progress.title(p, "🩺 ריפאת אותה!", "אתה הרופא הכי טוב בעולם");
			}
		}
		if (boss != null && !bossDone) tickKing(l, p);
		if (cureTimer > 0 && --cureTimer == 0) finish(l, true);
	}

	/** Brings you back out (cured = you won). */
	void finish(ServerLevel l, boolean cured) {
		ServerPlayer p = l.getServer().getPlayerList().getPlayer(who);
		clear(l);
		g.trip = null;
		if (boss != null) { var b = l.getEntity(boss); if (b != null) b.discard(); }
		if (p != null) {
			takeTools(p);
			p.removeTag(INSIDE);
			p.getAttribute(Attributes.SCALE).setBaseValue(oldScale);
			p.stopRiding();
			Vec3 look = g.getLookAngle().multiply(1, 0, 1);
			look = look.lengthSqr() < 1e-4 ? new Vec3(0, 0, 1) : look.normalize();
			double off = g.getBbWidth() / 2 + 2, x = g.getX() + look.x * off, z = g.getZ() + look.z * off;
			if (p.level() == l) p.teleportTo(x, Builder.ground(l, (int) Math.floor(x), (int) Math.floor(z)), z);
			p.resetFallDistance();
			p.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 20 * 5, 0));
		}
		if (cured) {
			l.sendParticles(ParticleTypes.SNEEZE, g.getX(), g.getEyeY(), g.getZ(), 80, g.getBbWidth() / 2, 0.5, g.getBbWidth() / 2, 0.3);
			l.playSound(null, g.getX(), g.getY(), g.getZ(), SoundEvents.WOLF_SHAKE, SoundSource.NEUTRAL, 2f, 0.6f);
			g.say("אפצ'י!!! 🤧 ... פפפ, אני בריאה! תודה דוקטור! 🩺💖 אתה הרופא הכי טוב בעולם");
			if (p != null) {
				l.sendParticles(ParticleTypes.HEART, p.getX(), p.getY() + 1.5, p.getZ(), 15, 0.8, 0.6, 0.8, 0.1);
				ItemStack gift = new ItemStack(Items.GOLDEN_APPLE);
				if (!p.getInventory().add(gift)) p.spawnAtLocation(l, gift);
				g.progressEvent(p, "ריפאת אותה מ" + ILLNESSES[illness].name() + " - נכנסת לגוף שלה!", 15, "heals");
			}
		} else g.say("בסדר, הוצאתי אותך 🩵 אני עדיין קצת חולה... 🤒 (תכתוב \"את חולה\" כדי לנסות שוב)");
	}

	/** "in the ..." in Hebrew: ב + the room without its ה. */
	static String in(String room) { return "ב" + (room.startsWith("ה") ? room.substring(1) : room); }

	boolean isFor(ServerPlayer p) { return p.getUUID().equals(who); }

	/** She is gone but you are still up there: put you back on the ground. */
	static void rescue(ServerPlayer p) {
		ServerLevel l = (ServerLevel) p.level();
		takeTools(p);
		p.removeTag(INSIDE);
		p.getAttribute(Attributes.SCALE).setBaseValue(1.0);
		p.teleportTo(p.getX(), Builder.ground(l, p.getBlockX(), p.getBlockZ()), p.getZ());
		p.resetFallDistance();
		p.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 20 * 5, 0));
		p.sendSystemMessage(Component.literal("🩵 יצאת מהגוף שלה וחזרת לגודל רגיל"));
	}

	// ================= tools =================

	private static void giveTool(ServerPlayer p, net.minecraft.world.item.Item item, String name) {
		ItemStack it = new ItemStack(item);
		it.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, Component.literal(name));
		if (!p.getInventory().add(it)) p.spawnAtLocation((ServerLevel) p.level(), it);
	}

	private static boolean isTool(ItemStack it) {
		String n = it.getHoverName().getString();
		return n.equals(STETHO) || n.equals(SYRINGE) || n.equals(PLASTER);
	}

	private static void takeTools(ServerPlayer p) {
		var inv = p.getInventory();
		for (int i = 0; i < inv.getContainerSize(); i++) if (isTool(inv.getItem(i))) inv.setItem(i, ItemStack.EMPTY);
	}

	/** Right click with a doctor tool. Returns true if it was one. */
	boolean useTool(ServerPlayer p, ItemStack held) {
		if (!isTool(held)) return false;
		ServerLevel l = (ServerLevel) p.level();
		String n = held.getHoverName().getString();
		if (n.equals(STETHO)) {
			l.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.WARDEN_HEARTBEAT, SoundSource.PLAYERS, 1.5f, 1f);
			BlockPos near = germs.stream().min(java.util.Comparator.comparingDouble(b -> b.distSqr(p.blockPosition()))).orElse(null);
			String msg;
			if (near != null) {
				int dx = near.getX() - p.getBlockX();
				msg = "🩺 בום-בום... " + germs.size() + " חיידקים. הקרוב: " + (int) Math.sqrt(near.distSqr(p.blockPosition())) + " בלוקים "
						+ (dx > 2 ? "קדימה (לחדר הבא) ➡" : dx < -2 ? "אחורה ⬅" : near.getY() > p.getBlockY() + 1 ? "למעלה ⬆" : "ממש לידך!");
				l.sendParticles(ParticleTypes.END_ROD, near.getX() + 0.5, near.getY() + 0.5, near.getZ() + 0.5, 20, 0.2, 0.2, 0.2, 0.05);
			} else msg = bossDone ? "🩺 הלב שלה דופק מצוין!" : "🩺 רק מלך החיידקים נשאר! 👑";
			p.sendSystemMessage(Component.literal(msg).withStyle(ChatFormatting.AQUA));
		} else if (n.equals(SYRINGE)) {
			if (syringe <= 0) { p.sendSystemMessage(Component.literal("💉 המזרק ריק!")); return true; }
			syringe--;
			int killed = 0;
			for (BlockPos b : germs)
				if (b.distSqr(p.blockPosition()) <= 36 && l.getBlockState(b).is(Blocks.SLIME_BLOCK)) { l.setBlock(b, Blocks.AIR.defaultBlockState(), 3); killed++; }
			l.sendParticles(ParticleTypes.CLOUD, p.getX(), p.getY() + 1, p.getZ(), 40, 2, 1, 2, 0.05);
			g.say(killed > 0 ? "💉 אוי! זה דוקר קצת... אבל " + killed + " חיידקים נעלמו! (" + syringe + " נשארו)" : "💉 אין חיידקים קרובים... (" + syringe + " נשארו)");
		} else {
			p.heal(20);
			p.addEffect(new MobEffectInstance(MobEffects.JUMP_BOOST, 20 * 20, 1));
			l.sendParticles(ParticleTypes.HEART, p.getX(), p.getY() + 1, p.getZ(), 8, 0.4, 0.4, 0.4, 0.1);
			p.sendSystemMessage(Component.literal("🩹 פלסטר! אתה בריא וקופץ גבוה"));
		}
		return true;
	}

	// ================= the germ king =================

	private void spawnKing(ServerLevel l) {
		int r = ILLNESSES[illness].room();
		var king = net.minecraft.world.entity.EntityTypes.SHEEP.create(l, net.minecraft.world.entity.EntitySpawnReason.TRIGGERED);
		if (king == null) { bossDone = true; return; }
		king.snapTo(x0(r) + 5.5, base.getY() + 1, base.getZ() + 0.5);
		king.setColor(net.minecraft.world.item.DyeColor.LIME);
		king.getAttribute(Attributes.SCALE).setBaseValue(2.2);
		king.getAttribute(Attributes.MAX_HEALTH).setBaseValue(30);
		king.setHealth(30);
		king.setCustomName(Component.literal("👑 מלך החיידקים 🦠"));
		king.setCustomNameVisible(true);
		king.setPersistenceRequired();
		l.addFreshEntity(king);
		king.addTag(Extras.TWIN_TAG);
		boss = king.getUUID();
		g.say("😱 זה מלך החיידקים!!! תנצח אותו (תרביץ לו) " + in(ROOMS[r]) + "! 👑🦠");
		l.playSound(null, king.getX(), king.getY(), king.getZ(), SoundEvents.SLIME_BLOCK_BREAK, SoundSource.HOSTILE, 2f, 0.5f);
	}

	private void tickKing(ServerLevel l, ServerPlayer p) {
		var e = l.getEntity(boss);
		if (!(e instanceof net.minecraft.world.entity.LivingEntity k) || !k.isAlive()) {
			if (e == null && ticks % 100 != 0) return; // not loaded yet
			bossDone = true;
			boss = null;
			g.say("💥 ניצחת את מלך החיידקים!!! 🏆");
			return;
		}
		if (ticks % 40 == 0) {
			Vec3 to = p.position().subtract(k.position()).multiply(1, 0, 1);
			if (to.lengthSqr() > 0.1) {
				to = to.normalize().scale(0.5);
				k.setDeltaMovement(to.x, 0.5, to.z);
				k.needsSync = true;
			}
			if (k.distanceTo(p) < 2.5) {
				p.setDeltaMovement(p.getDeltaMovement().add((p.getX() - k.getX()) * 0.3, 0.4, (p.getZ() - k.getZ()) * 0.3));
				p.connection.send(new net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket(p));
			}
		}
		l.sendParticles(ParticleTypes.ITEM_SLIME, k.getX(), k.getY() + 1.5, k.getZ(), 3, 0.6, 0.6, 0.6, 0);
	}

	// ================= saving =================

	String save() {
		StringBuilder sb = new StringBuilder();
		sb.append(who).append(';').append(base.asLong()).append(';').append(origin.x).append(',').append(origin.y).append(',').append(origin.z)
				.append(';').append(oldScale).append(';').append(illness).append(';').append(total).append(';');
		for (BlockPos b : germs) sb.append(b.asLong()).append(',');
		sb.append(';').append(bossDone).append(';').append(boss == null ? "" : boss.toString());
		return sb.toString();
	}

	static BodyTrip load(GiantEntity g, String s) {
		try {
			String[] a = s.split(";", -1);
			String[] o = a[2].split(",");
			BodyTrip t = new BodyTrip(g, UUID.fromString(a[0]), BlockPos.of(Long.parseLong(a[1])),
					new Vec3(Double.parseDouble(o[0]), Double.parseDouble(o[1]), Double.parseDouble(o[2])), Double.parseDouble(a[3]), Integer.parseInt(a[4]));
			t.total = Integer.parseInt(a[5]);
			for (String b : a[6].split(",")) if (!b.isBlank()) t.germs.add(BlockPos.of(Long.parseLong(b)));
			if (a.length > 8) { t.bossDone = Boolean.parseBoolean(a[7]); if (!a[8].isBlank()) t.boss = UUID.fromString(a[8]); }
			return t;
		} catch (RuntimeException e) {
			return null;
		}
	}
}
