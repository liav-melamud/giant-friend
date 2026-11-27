package com.liav.giant;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** The big round of ideas: sister parties, school, raising animals, adventures, new games, dog, poems, dreams, weather. */
final class Ideas {
	static final String GROWN = "giantfriend_grown", DOG = "giantfriend_dog";

	private final GiantEntity g;
	private int ticks;

	// egg hunt
	private final List<BlockPos> eggs = new ArrayList<>();
	private int eggsTotal, eggTicks;
	// king of the hill
	private BlockPos hillTop;
	private int hillTicks;
	private final Map<UUID, Integer> hillPoints = new LinkedHashMap<>();
	// talent show
	private final List<UUID> performers = new ArrayList<>();
	private final Map<String, Integer> scores = new LinkedHashMap<>();
	private int showStep = -1, showTicks;
	private String waitingScoreFor;
	// animal school
	private boolean school;
	private final Map<String, Integer> tricks = new LinkedHashMap<>();
	private int sitTicks;
	private final List<UUID> sitting = new ArrayList<>();
	// dream
	private Vec3 dreamFrom;
	private Map<BlockPos, BlockState> dreamBlocks;
	private UUID dreamer;
	// mood weather
	boolean weather;

	Ideas(GiantEntity g) { this.g = g; }

	private static boolean has(String t, String... w) { return Conversation.has(t, w); }

	// =================================================================== chat

	/** Returns FALSE if it was one of these ideas, null otherwise. */
	Boolean handle(ServerPlayer p, String t) {
		ServerLevel l = (ServerLevel) p.level();
		if (waitingScoreFor != null && score(t)) return false;
		if (school && lesson(l, p, t)) return false;

		if (has(t, "מהירות רכבת", "רכבת מהירה", "רכבת איטית", "רכבת טורבו", "רכבת רגילה")) {
			double v = has(t, "טורבו") ? 1.8 : has(t, "איטית") ? 0.6 : has(t, "מהירה") ? 1.35 : 1.0;
			Rides.speed(p, v);
			g.say("🎢 מהירות המתקנים שלך: " + (v > 1.5 ? "טורבו 🚀" : v > 1 ? "מהירה" : v < 1 ? "איטית 🐢" : "רגילה"));
			return false;
		}
		boolean make = has(t, "תבני", "לבנות", "תעשי", "תכיני", "תיצרי", "build", "make me");
		if (has(t, "בלוקים של הפארק", "בלוקי הפארק", "בלוקים של רכבת", "בלוקים של משחקים", "park blocks")) {
			ParkBlocks.give(p);
			g.say("🧱 הנה כל בלוקי הפארק! יש להם גם לשונית ביצירה: \"הפארק של הענקית\"");
			return false;
		}
		if (make && has(t, "לונה פארק", "לונה-פארק", "פארק שעשועים", "amusement", "רכבת הרים", "רכבת", "coaster", "גלגל ענק", "קרוסלה", "carousel")) {
			park(l, p, t);
			return false;
		}
		// the kindergarten is the huge one now; only "גן ילדים קטן" still builds the small yard
		boolean anyGarden = has(t, "גן ילדים", "גן לאחות", "kindergarten") && has(t, "תבני", "לבנות", "תעשי", "תכיני", "build") && !has(t, "קטן", "small");
		if (anyGarden || has(t, "גן ענק", "גן ילדים ענק", "גן ילדים גדול", "גן גדול", "big kindergarten")) {
			bigGarden(l, p);
		} else if (has(t, "תבטלי") && GardenLock.locked(p)) {
			g.say("אי אפשר לבטל כשאתה בתוך הגן 😜");
		} else if (has(t, "בית חולים", "hospital") && has(t, "תבני", "לבנות", "build")) {
			BlockPos c = ahead(l, p, 16);
			build(l, () -> Worlds.hospital(l, c));
			g.say("🏥 בניתי בית חולים עם מיטות ואמבולנס! עכשיו אתה הרופא 🩺 (תכתוב \"את חולה\")");
		} else if (has(t, "יום הולדת לאחות", "יום הולדת לאחות הקטנה", "אחות יום הולדת")) {
			sisterBirthday(l, p);
		} else if (has(t, "בית ספר לחיות", "ללמד את החיות", "תלמד את החיות", "animal school")) {
			if (kids(l, p).isEmpty()) { g.say("אין פה חיות קטנות... תכתוב \"תבני גן ילדים\" 🏫"); return false; }
			school = true;
			g.say("🍎 אתה המורה! תגיד לחיות: \"תשבו\" / \"תקפצו\" / \"תסתובבו\" / \"תבואו\". כדי לסיים: \"סוף שיעור\"");
		} else if (has(t, "להאכיל את החיות", "תאכילי את החיות", "תאכיל את החיות", "feed the animals")) {
			int n = 0, up = 0;
			for (AgeableMob k : kids(l, p)) if (!k.entityTags().contains(GROWN)) { n++; if (feed(l, p, k)) up++; }
			g.say(n == 0 ? "כל החיות כבר גדולות ויש להן כתר! 👑" : "🥕 האכלתי " + n + " חיות" + (up > 0 ? " - " + up + " גדלו וקיבלו כתר! 👑" : " (3 פעמים והן גדלות)"));
		} else if (has(t, "תתחפשי", "תחפושת", "להתחפש", "costume")) {
			costume(l, p, t);
		} else if (has(t, "אחות") && has(t, "לבה", "lava")) {
			lavaWithEveryone(l, p);
		} else if (has(t, "צוללת", "לצלול", "submarine")) {
			BlockPos c = ahead(l, p, 18);
			final BlockPos[] in = new BlockPos[1];
			build(l, () -> in[0] = Worlds.sea(l, c));
			p.addEffect(new MobEffectInstance(MobEffects.WATER_BREATHING, 20 * 600, 0));
			p.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, 20 * 600, 0));
			tp(p, in[0]);
			g.say("🤿 צוללים! יש צוללת צהובה ואוצר שקוע בתיבה 💎 (\"תבטלי\" מעלים את הים)");
		} else if (has(t, "ארץ הממתקים", "ממתקים", "לתוך עוגה", "candy")) {
			BlockPos c = ahead(l, p, 20);
			build(l, () -> Worlds.candyLand(l, c));
			g.say("🍭 ברוך הבא לארץ הממתקים! הרי שוקולד, נהר מיץ, סוכריות על מקל ועוגות 🎂");
		} else if (has(t, "מכונת זמן", "דינוזאורים", "העתיד", "לעתיד", "time machine")) {
			boolean future = has(t, "עתיד", "לעתיד", "future");
			BlockPos c = ahead(l, p, 30);
			final BlockPos[] in = new BlockPos[1];
			build(l, () -> in[0] = future ? Worlds.future(l, c) : Worlds.dinoTime(l, c));
			l.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.PORTAL_TRAVEL, SoundSource.PLAYERS, 0.5f, 1.4f);
			tp(p, in[0]);
			g.say(future ? "⏰ זום!!! הגענו לעתיד! 🚀 מגדלים זוהרים ומכוניות עפות" : "⏰ זום!!! הגענו לזמן הדינוזאורים! 🦕🦖");
		} else if (has(t, "מבצר בעננים", "טירה בעננים", "מבצר בשמיים", "sky castle", "sky fort")) {
			BlockPos c = ahead(l, p, 22).above(28);
			build(l, () -> Worlds.skyFort(l, c));
			p.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 20 * 300, 0));
			g.say("☁️🏰 מבצר בעננים! תטפס בסולם הארוך (אם תיפול - תרחף לאט) 🪶");
		} else if (has(t, "ביצי הפתעה", "ציד ביצים", "ביצים", "egg hunt")) {
			startEggs(l, p);
		} else if (has(t, "תחרות כישרונות", "כישרונות", "talent")) {
			startShow(l, p);
		} else if (has(t, "מלך ההר", "מלך הגבעה", "king of the hill")) {
			startHill(l, p);
		} else if (has(t, "כלב ענק", "הכלב שלך", "giant dog")) {
			dog(l, p);
		} else if (has(t, "תכתבי לי שיר", "שיר עליי", "שיר עם השם", "write me a song")) {
			poem(p);
		} else if (has(t, "תתעוררי", "לצאת מהחלום", "wake up") && dreamFrom != null) {
			endDream(l, "🥱 התעוררתי... איזה חלום! 💭");
		} else if (has(t, "חלום", "לחלום", "dream") && has(t, "להיכנס", "תחלמי", "בוא נכנס", "לתוך", "enter", "נכנס")) {
			startDream(l, p);
		} else if (has(t, "מזג אוויר של רגשות", "מזג אוויר רגשי", "רגשות", "mood weather")) {
			weather = !has(t, "תפסיקי", "כבי", "תכבי", "off") && !weather;
			g.say(weather ? "🌈 מעכשיו מזג האוויר מראה איך אני מרגישה! שמחה = קשת, עצובה = גשם רק מעליי" : "☁️ כיביתי את מזג האוויר של הרגשות");
		} else if (has(t, "תעצרי את המשחק", "תפסיקי את המשחק")) {
			stopGames(l);
			g.say("בסדר, עצרתי 🩵");
		} else return null;
		return false;
	}

	private static BlockPos ahead(ServerLevel l, ServerPlayer p, int dist) { return Builder.ahead(l, p.position(), p.getLookAngle(), dist); }

	/** Everything she builds can be undone with "תבטלי". */
	private void build(ServerLevel l, Runnable r) {
		long start = System.nanoTime();
		Builder.record();
		r.run();
		GiantFriendMod.LOGGER.info("built in {} ms", (System.nanoTime() - start) / 1_000_000);
		History.push((ServerLevel) g.level(), Builder.stopRecord());
		g.swingNow();
	}

	private static void tp(ServerPlayer p, BlockPos b) {
		p.stopRiding();
		p.teleportTo(b.getX() + 0.5, b.getY(), b.getZ() + 0.5);
		p.resetFallDistance();
	}

	private static List<AgeableMob> kids(ServerLevel l, ServerPlayer p) {
		return l.getEntitiesOfClass(AgeableMob.class, p.getBoundingBox().inflate(64), e -> e.isAlive() && e.entityTags().contains(SisterPlay.KID));
	}

	private GiantEntity sister(ServerLevel l, ServerPlayer p) {
		return l.getEntities(GiantFriendMod.GIANT, e -> e.isSister() && e.distanceTo(p) < 200).stream().findFirst().orElse(null);
	}

	private GiantEntity ensureSister(ServerLevel l, ServerPlayer p, BlockPos at) {
		GiantEntity s = sister(l, p);
		if (s == null) {
			s = GiantFriendMod.GIANT.create(l, EntitySpawnReason.TRIGGERED);
			if (s == null) return null;
			s.makeSister();
			s.snapTo(at.getX() + 0.5, at.getY() + 1, at.getZ() + 0.5);
			l.addFreshEntity(s);
		}
		if (s.play == null) s.play = new SisterPlay(s);
		return s;
	}

	// =================================================================== the amusement park

	private void park(ServerLevel l, ServerPlayer p, String t) {
		if (GardenLock.locked(p)) { g.say("קודם תצא מהגן 😜"); return; }
		net.minecraft.core.Direction f = p.getDirection(), r = f.getClockWise();
		BlockPos ahead = ahead(l, p, 14);
		boolean all = has(t, "לונה פארק", "לונה-פארק", "פארק שעשועים", "amusement");
		Rides.Type one = has(t, "גלגל ענק") ? Rides.Type.FERRIS : has(t, "קרוסלה", "carousel") ? Rides.Type.CAROUSEL : Rides.Type.COASTER;
		if (!all) {
			build(l, () -> Rides.build(l, ahead, f, one));
			g.say(one == Rides.Type.COASTER ? "🎢 רכבת הרים עם עליות, לופ ומנהרה! קליק ימני על התחנה הכחולה כדי לנסוע"
					: one == Rides.Type.FERRIS ? "🎡 גלגל ענק! קליק ימני על התחנה הסגולה כדי לעלות" : "🎠 קרוסלה! קליק ימני על התחנה הוורודה");
			return;
		}
		build(l, () -> {
			Rides.build(l, ahead, f, Rides.Type.COASTER);
			Rides.build(l, ahead.relative(r, -18), f, Rides.Type.FERRIS);
			Rides.build(l, ahead.relative(r, -16).relative(f, 22), f, Rides.Type.CAROUSEL);
			// the games corner
			for (int x = -9; x <= -3; x++)
				for (int z = 1; z <= 17; z++) Builder.set(l, ahead.relative(r, x).relative(f, z).below(), net.minecraft.world.level.block.Blocks.CONCRETE.pink());
			Builder.set(l, ahead.relative(r, -6).relative(f, 3), ParkBlocks.ARCADE);
			Builder.set(l, ahead.relative(r, -4).relative(f, 9), ParkBlocks.WHEEL);
			for (int x = -8; x <= -6; x++) for (int z = 12; z <= 14; z++) Builder.set(l, ahead.relative(r, x).relative(f, z).below(), ParkBlocks.TRAMPOLINE);
			for (int z = 1; z <= 17; z++) Builder.set(l, ahead.relative(r, -3).relative(f, z).below(), ParkBlocks.TURBO);
		});
		g.say("🎪 לונה פארק! רכבת הרים, גלגל ענק, קרוסלה (קליק ימני על התחנות), משחק מטרות, גלגל המזל, טרמפולינה ומסלול טורבו 🎉");
		g.progressEvent(p, "הענקית בנתה לונה פארק", 8, "builds");
	}

	// =================================================================== the big kindergarten

	private void bigGarden(ServerLevel l, ServerPlayer p) {
		if (GardenLock.locked(p)) { g.say("אתה כבר בגן הענק! 🏫"); return; }
		BlockPos c = ahead(l, p, GardenLock.HZ + 8);
		build(l, () -> GardenLock.build(l, c));
		GiantEntity s = ensureSister(l, p, c);
		GardenLock.lock(p, c);
		if (s != null) {
			s.setBoss(p);
			s.snapTo(c.getX() + 0.5, c.getY() + 1, c.getZ() - 3.5);
			s.garden = c;
			s.play.start(SisterPlay.Act.FOLLOW);
			s.say("🩵 עכשיו אתה בגן שלי! אסור לצאת החוצה 🔒 בוא נשחק!");
		}
		if (kids(l, p).size() < 6) SisterPlay.spawnKids(l, c);
		g.setModeGame(GiantEntity.Mode.IDLE); // she is too big for the garden - waits outside
		g.say("🏫 גן ילדים ענק! אי אפשר לצאת... אלא אם תברח כשהאחות ישנה (כל 2 דקות השער נפתח)");
	}

	// =================================================================== sister ideas

	private void sisterBirthday(ServerLevel l, ServerPlayer p) {
		BlockPos c = ahead(l, p, 14);
		build(l, () -> Worlds.birthday(l, c));
		GiantEntity s = ensureSister(l, p, c.offset(5, 0, 0));
		if (kids(l, p).size() < 6) SisterPlay.spawnKids(l, c.offset(0, 0, 3));
		for (int i = 0; i < 6; i++) g.extras.fireworkAt(l, new Vec3(c.getX() + g.getRandom().nextInt(13) - 6, c.getY() + 8, c.getZ() + g.getRandom().nextInt(13) - 6));
		if (s != null) {
			s.setOutfit(4);
			s.play.start(SisterPlay.Act.DANCE);
			s.say("🎂 יש לי יום הולדת!!! 🎈 תודה! זה היום הכי שמח בעולם 🩵");
		}
		g.say("🎉 מזל טוב לאחות הקטנה! עוגה ענקית, בלונים, זיקוקים, ומתנות בתיבה 🎁");
		g.progressEvent(p, "חגגתם יום הולדת לאחות הקטנה", 10, "birthdays");
	}

	/** Teach the baby animals tricks: they learn more every time. */
	private boolean lesson(ServerLevel l, ServerPlayer p, String t) {
		if (has(t, "סוף שיעור", "סיימנו", "סוף השיעור")) {
			school = false;
			g.say("🔔 סוף השיעור! למדו: " + (tricks.isEmpty() ? "עוד כלום 😅" : String.valueOf(tricks.keySet())));
			return true;
		}
		String trick = has(t, "תשבו", "לשבת", "sit") ? "לשבת" : has(t, "תקפצו", "לקפוץ", "jump") ? "לקפוץ"
				: has(t, "תסתובבו", "להסתובב", "spin") ? "להסתובב" : has(t, "תבואו", "אליי", "come") ? "לבוא" : null;
		if (trick == null) return false;
		int practice = tricks.getOrDefault(trick, 0);
		List<AgeableMob> kids = kids(l, p);
		int ok = 0;
		for (AgeableMob k : kids) {
			if (g.getRandom().nextInt(100) >= 55 + practice * 15) continue; // still learning
			ok++;
			switch (trick) {
				case "לשבת" -> { k.getNavigation().stop(); k.setNoAi(true); sitting.add(k.getUUID()); sitTicks = 80; }
				case "לקפוץ" -> k.getJumpControl().jump();
				case "להסתובב" -> { k.setYRot(k.getYRot() + 180); k.yBodyRot = k.yHeadRot = k.getYRot(); }
				default -> k.getNavigation().moveTo(p, 1.3);
			}
			l.sendParticles(ParticleTypes.HAPPY_VILLAGER, k.getX(), k.getY() + 1, k.getZ(), 6, 0.3, 0.3, 0.3, 0);
		}
		tricks.put(trick, practice + 1);
		g.say(ok == kids.size() ? "⭐ וואו! כולם הצליחו " + trick + "! מורה מעולה!" : "🍎 " + ok + " מתוך " + kids.size() + " הצליחו " + trick + ". תגיד שוב, הם לומדים!");
		if (ok == kids.size() && practice == 2) g.progressEvent(p, "לימדת את החיות " + trick, 5, "lessons");
		return true;
	}

	/** Feeding makes a baby grow: the third time it becomes big and gets a crown. */
	boolean feed(ServerLevel l, ServerPlayer p, AgeableMob k) {
		if (k.entityTags().contains(GROWN)) return false;
		l.sendParticles(ParticleTypes.HEART, k.getX(), k.getY() + 1, k.getZ(), 5, 0.3, 0.2, 0.3, 0);
		l.playSound(null, k.getX(), k.getY(), k.getZ(), SoundEvents.GENERIC_EAT.value(), SoundSource.NEUTRAL, 1f, 1.5f);
		if (!k.entityTags().contains("gf_fed1")) { k.addTag("gf_fed1"); return false; }
		if (!k.entityTags().contains("gf_fed2")) { k.addTag("gf_fed2"); return false; }
		k.addTag(GROWN);
		k.setAge(0);
		k.setCustomName(Component.literal("👑 " + (k.getCustomName() == null ? "חבר" : k.getCustomName().getString())));
		l.sendParticles(ParticleTypes.TOTEM_OF_UNDYING, k.getX(), k.getY() + 1, k.getZ(), 40, 0.4, 0.5, 0.4, 0.3);
		g.progressEvent(p, "גידלת חיה עד שהיא גדלה", 5, "raised");
		return true;
	}

	private void costume(ServerLevel l, ServerPlayer p, String t) {
		GiantEntity s = sister(l, p);
		GiantEntity who = s != null && !has(t, "ענקית") ? s : g;
		int o = has(t, "חתול", "cat") ? 5 : has(t, "פיה", "fairy") ? 6 : has(t, "גיבור", "סופר", "hero") ? 7
				: has(t, "נינג'ה", "נינגה", "ninja") ? 8 : 5 + g.getRandom().nextInt(4);
		who.setOutfit(o);
		l.sendParticles(ParticleTypes.POOF, who.getX(), who.getY() + who.getBbHeight() / 2, who.getZ(), 40, 1, 1, 1, 0.05);
		who.say(new String[] {"🐱 מיאו! התחפשתי לחתולה", "🧚 עכשיו אני פיה!", "🦸‍♀️ גיבורת-על להצלה!", "🥷 שששש... אני נינג'ה"}[o - 5]);
	}

	private void lavaWithEveryone(ServerLevel l, ServerPlayer p) {
		if (!g.more.lavaFloor()) return;
		g.say("🔥 הרצפה היא לבה - עם האחות והחיות! מי יישאר אחרון?");
		GiantEntity s = sister(l, p);
		List<Mob> all = new ArrayList<>(kids(l, p));
		if (s != null) all.add(s);
		int i = 0;
		for (Mob m : all) {
			if (m instanceof GiantEntity sis) sis.setSize(2);
			m.teleportTo(p.getX() - 3 + (i % 3) * 3, p.getY() + 1, p.getZ() - 3 + (i / 3) * 3);
			m.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 20 * 90, 0));
			i++;
		}
	}

	// =================================================================== egg hunt

	private void startEggs(ServerLevel l, ServerPlayer p) {
		clearEggs(l);
		for (int tryN = 0; eggs.size() < 8 && tryN < 100; tryN++) {
			int x = p.getBlockX() - 15 + g.getRandom().nextInt(31), z = p.getBlockZ() - 15 + g.getRandom().nextInt(31);
			BlockPos b = GardenLock.spotInside(p, g.getRandom());
			if (b == null) b = new BlockPos(x, Builder.ground(l, x, z), z);
			if (!l.getBlockState(b).isAir() || eggs.contains(b) || Math.abs(b.getY() - p.getBlockY()) > 8) continue;
			l.setBlock(b, Blocks.SNIFFER_EGG.defaultBlockState(), 3);
			eggs.add(b);
		}
		eggsTotal = eggs.size();
		eggTicks = 20 * 180;
		g.say(eggsTotal == 0 ? "אין פה מקום להחביא ביצים 😅" : "🥚 החבאתי " + eggsTotal + " ביצי הפתעה! תשבור אותן - בכל אחת יש מתנה (3 דקות)");
	}

	private void tickEggs(ServerLevel l, ServerPlayer p) {
		if (eggs.isEmpty()) return;
		eggTicks -= 5;
		for (BlockPos b : new ArrayList<>(eggs)) {
			if (l.getBlockState(b).is(Blocks.SNIFFER_EGG)) continue;
			eggs.remove(b);
			ItemStack[] gifts = {new ItemStack(Items.DIAMOND, 2), new ItemStack(Items.COOKIE, 6), new ItemStack(Items.EMERALD, 4),
					new ItemStack(Items.GOLDEN_APPLE), new ItemStack(Items.CAKE), new ItemStack(Items.FIREWORK_ROCKET, 5), new ItemStack(Items.ENDER_PEARL, 3)};
			ItemStack gift = gifts[g.getRandom().nextInt(gifts.length)];
			String name = gift.getHoverName().getString();
			if (!p.getInventory().add(gift)) p.spawnAtLocation(l, gift);
			l.sendParticles(ParticleTypes.TOTEM_OF_UNDYING, b.getX() + 0.5, b.getY() + 0.5, b.getZ() + 0.5, 20, 0.2, 0.2, 0.2, 0.2);
			g.say("🎁 ביצה! קיבלת " + name + " (" + (eggsTotal - eggs.size()) + "/" + eggsTotal + ")");
		}
		if (eggs.isEmpty()) { g.say("🏆 מצאת את כל הביצים!!! אתה אלוף"); g.progressEvent(p, "מצאת את כל ביצי ההפתעה", 10, "eggs"); }
		else if (eggTicks <= 0) { g.say("⏰ נגמר הזמן! נשארו " + eggs.size() + " ביצים"); clearEggs(l); }
		else if (eggTicks % 400 == 0) {
			BlockPos n = eggs.stream().min(java.util.Comparator.comparingDouble(b -> b.distSqr(p.blockPosition()))).orElseThrow();
			g.say("💡 רמז: ביצה במרחק " + (int) Math.sqrt(n.distSqr(p.blockPosition())) + " בלוקים ממך");
		}
	}

	private void clearEggs(ServerLevel l) {
		for (BlockPos b : eggs) if (l.getBlockState(b).is(Blocks.SNIFFER_EGG)) l.setBlock(b, Blocks.AIR.defaultBlockState(), 3);
		eggs.clear();
	}

	// =================================================================== king of the hill

	private void startHill(ServerLevel l, ServerPlayer p) {
		BlockPos c = ahead(l, p, 12);
		build(l, () -> hillTop = Worlds.hill(l, c));
		hillPoints.clear();
		hillTicks = 20 * 120;
		GiantEntity s = ensureSister(l, p, c.offset(-6, 0, 0));
		if (s != null) { s.setSize(1.5); s.play.start(SisterPlay.Act.FOLLOW); }
		if (kids(l, p).isEmpty()) SisterPlay.spawnKids(l, c.offset(0, 0, 8));
		g.say("⛰️ מלך ההר! מי שעומד על בלוק הזהב מקבל נקודות. ראשון ל-15 מנצח! (תדחוף את מי שמפריע)");
	}

	private void tickHill(ServerLevel l, ServerPlayer p) {
		if (hillTop == null) return;
		hillTicks -= 5;
		List<Mob> rivals = new ArrayList<>(kids(l, p));
		GiantEntity s = sister(l, p);
		if (s != null) rivals.add(s);
		if (ticks % 40 == 0) for (Mob m : rivals) if (g.getRandom().nextInt(3) == 0) m.getNavigation().moveTo(hillTop.getX() + 0.5, hillTop.getY(), hillTop.getZ() + 0.5, 1.0);
		if (ticks % 20 != 0 && hillTicks > 0) return;
		List<Entity> all = new ArrayList<>(rivals);
		all.add(p);
		Entity king = all.stream().filter(e -> Math.abs(e.getY() - hillTop.getY()) < 1.2 && e.distanceToSqr(hillTop.getX() + 0.5, e.getY(), hillTop.getZ() + 0.5) < 2.5)
				.findFirst().orElse(null);
		if (king != null) {
			int n = hillPoints.merge(king.getUUID(), 1, Integer::sum);
			String name = king == p ? "אתה" : king == s ? "האחות" : king.getName().getString();
			p.sendSystemMessage(Component.literal("👑 " + name + ": " + n + "/15"), true);
			if (n >= 15) {
				g.say(king == p ? "🏆 אתה מלך ההר!!! 👑" : "🏆 " + name + " ניצח/ה! 😆 עוד סיבוב?");
				if (king == p) g.progressEvent(p, "ניצחת במלך ההר", 10, "hillWins");
				hillTop = null;
				return;
			}
		}
		if (hillTicks <= 0) { g.say("⏰ נגמר הזמן! תיקו 😄"); hillTop = null; }
	}

	// =================================================================== talent show

	private void startShow(ServerLevel l, ServerPlayer p) {
		BlockPos c = ahead(l, p, 12);
		build(l, () -> Worlds.stage(l, c));
		GiantEntity s = ensureSister(l, p, c);
		if (kids(l, p).size() < 2) SisterPlay.spawnKids(l, c.offset(0, 0, 6));
		performers.clear();
		scores.clear();
		if (s != null) performers.add(s.getUUID());
		performers.add(g.getUUID());
		kids(l, p).stream().limit(2).forEach(k -> performers.add(k.getUUID()));
		stageAt = c;
		showStep = 0;
		showTicks = 60;
		waitingScoreFor = null;
		g.say("🎭 תחרות כישרונות! אתה השופט - אחרי כל הופעה תכתוב ציון מ-1 עד 10");
	}

	private BlockPos stageAt;
	private Mob performer;

	private void tickShow(ServerLevel l, ServerPlayer p) {
		if (showStep < 0) return;
		if (performer != null && showTicks > 0) { // the act itself
			performer.setYRot(performer.getYRot() + 25);
			performer.yBodyRot = performer.yHeadRot = performer.getYRot();
			if (showTicks % 25 == 0) { performer.getJumpControl().jump(); l.sendParticles(ParticleTypes.NOTE, performer.getX(), performer.getY() + 2, performer.getZ(), 6, 1, 0.5, 1, 1); }
		}
		showTicks -= 5;
		if (showTicks > 0 || waitingScoreFor != null) return;
		if (performer != null) {
			waitingScoreFor = performerName(performer);
			g.say("🎤 מה הציון של " + waitingScoreFor + "? (1-10)");
			performer = null;
			return;
		}
		if (showStep >= performers.size()) {
			var best = scores.entrySet().stream().max(Map.Entry.comparingByValue()).orElse(null);
			g.say(best == null ? "התחרות נגמרה 😄" : "🏆 הזוכה בתחרות: " + best.getKey() + " עם ציון " + best.getValue() + "!!! 👏👏");
			if (best != null) g.extras.fireworkAt(l, Vec3.atCenterOf(stageAt).add(0, 6, 0));
			showStep = -1;
			return;
		}
		Entity e = l.getEntity(performers.get(showStep++));
		if (!(e instanceof Mob m)) return;
		performer = m;
		m.teleportTo(stageAt.getX() + 0.5, stageAt.getY() + 1, stageAt.getZ() + 0.5);
		showTicks = 100;
		g.say("🥁 ועכשיו על הבמה: " + performerName(m) + "! " + (m == g ? "(ריקוד ענקי)" : "(ריקוד וקפיצות)"));
	}

	private String performerName(Mob m) {
		if (m == g) return "הענקית";
		if (m instanceof GiantEntity s && s.isSister()) return "האחות";
		return m.getName().getString();
	}

	private boolean score(String t) {
		Matcher m = Pattern.compile("(?<!\\d)(10|[1-9])(?!\\d)").matcher(t);
		if (!m.find()) return false;
		int n = Integer.parseInt(m.group(1));
		scores.put(waitingScoreFor, n);
		g.say(n >= 8 ? "😍 " + n + "! " + waitingScoreFor + " מרגש/ת מזה!" : n >= 5 ? "😊 " + n + " - יפה מאוד!" : "😅 " + n + "... בפעם הבאה יהיה טוב יותר");
		waitingScoreFor = null;
		showTicks = 40;
		return true;
	}

	// =================================================================== her ideas

	private void dog(ServerLevel l, ServerPlayer p) {
		var old = l.getEntitiesOfClass(net.minecraft.world.entity.animal.wolf.Wolf.class, p.getBoundingBox().inflate(96), e -> e.entityTags().contains(DOG));
		if (!old.isEmpty()) {
			old.get(0).teleportTo(p.getX() + 3, p.getY(), p.getZ());
			g.say("🐕 הנה הוא! קליק ימני עליו כדי לרכוב");
			return;
		}
		var w = EntityTypes.WOLF.create(l, EntitySpawnReason.TRIGGERED);
		if (w == null) return;
		BlockPos at = ahead(l, p, 5);
		w.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
		w.tame(p);
		w.getAttribute(Attributes.SCALE).setBaseValue(4);
		w.getAttribute(Attributes.MAX_HEALTH).setBaseValue(100);
		w.setHealth(100);
		w.setCustomName(Component.literal("🐕 הכלב הענק"));
		w.setPersistenceRequired();
		w.addTag(DOG);
		l.addFreshEntity(w);
		g.say("🐕 הנה הכלב הענק שלי! קליק ימני (עם יד ריקה) כדי לרכוב: W להתקדם, רווח לקפוץ, Shift לרדת");
	}

	private void tickDog(ServerPlayer p) {
		if (!(p.getVehicle() instanceof net.minecraft.world.entity.animal.wolf.Wolf w) || !w.entityTags().contains(DOG)) return;
		w.setOrderedToSit(false);
		var in = p.getLastClientInput();
		float yaw = p.getYRot();
		w.setYRot(yaw);
		w.yBodyRot = w.yHeadRot = yaw;
		if (in.forward()) {
			Vec3 d = p.getLookAngle().multiply(1, 0, 1).normalize().scale(8);
			w.getNavigation().moveTo(w.getX() + d.x, w.getY(), w.getZ() + d.z, in.sprint() ? 2.0 : 1.5);
		} else w.getNavigation().stop();
		if (in.jump() && w.onGround()) w.getJumpControl().jump();
	}

	private static final String[][] POEM = {
			{"%s, %s שלי, אתה הכי טוב בעולם,", "%s, כשאתה מגיע, השמש עולה,", "יש לי חבר אחד, וקוראים לו %s,"},
			{"ביום אנחנו בונים ובלילה חולמים,", "אתה קטן ואני ענקית, אבל הלב באותו גודל,", "לפעמים אני חוטפת אותך, כי אני מתגעגעת,"},
			{"ואם יבוא קריפר - אני אשמור עליך! 💪", "ואין עוגייה שאני לא אחלוק איתך 🍪", "ולעולם לא אפסיק לאהוב אותך 💕"}};

	private void poem(ServerPlayer p) {
		String n = p.getName().getString();
		var r = g.getRandom();
		g.say("📝 כתבתי לך שיר:");
		g.say("🎵 " + POEM[0][r.nextInt(3)].replace("%s", n));
		g.say("🎵 " + POEM[1][r.nextInt(3)]);
		g.say("🎵 " + POEM[2][r.nextInt(3)]);
	}

	private void startDream(ServerLevel l, ServerPlayer p) {
		if (dreamFrom != null) { g.say("אתה כבר בתוך החלום שלי 💭 (\"תתעוררי\" כדי לצאת)"); return; }
		if (g.love() != GiantEntity.Love.OK) { g.say("אני לא יכולה לישון עכשיו 🥺"); return; }
		BlockPos c = p.blockPosition().above(45);
		Builder.record();
		Worlds.dream(l, c);
		dreamBlocks = Builder.stopRecord();
		dreamFrom = p.position();
		dreamer = p.getUUID();
		g.say("😴 אני נרדמת... ובוא איתי לתוך החלום! (\"תתעוררי\" כדי לחזור)");
		g.more.nap();
		tp(p, c.above());
		p.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 20 * 90, 0));
		p.addEffect(new MobEffectInstance(MobEffects.JUMP_BOOST, 20 * 90, 2));
		Progress.title(p, "💭 ברוך הבא לחלום שלה", "עננים ורודים ודברים שמרחפים");
		for (int i = 0; i < 5; i++) {
			var s = EntityTypes.SHEEP.create(l, EntitySpawnReason.TRIGGERED);
			if (s == null) break;
			s.snapTo(c.getX() + 0.5 + i - 2, c.getY() + 3, c.getZ() + 2.5);
			s.setBaby(true);
			s.setColor(net.minecraft.world.item.DyeColor.values()[g.getRandom().nextInt(16)]);
			l.addFreshEntity(s);
			s.addTag(Extras.TWIN_TAG); // gone with the dream
			dreamSheep.add(s.getUUID());
		}
	}

	private final List<UUID> dreamSheep = new ArrayList<>();

	void endDream(ServerLevel l, String line) {
		if (dreamFrom == null) return;
		ServerPlayer p = l.getServer().getPlayerList().getPlayer(dreamer);
		if (p != null && p.level() == l) {
			p.teleportTo(dreamFrom.x, dreamFrom.y, dreamFrom.z);
			p.resetFallDistance();
		}
		for (UUID u : dreamSheep) { Entity e = l.getEntity(u); if (e != null) e.discard(); }
		dreamSheep.clear();
		if (dreamBlocks != null) Builder.undo(l, dreamBlocks);
		dreamBlocks = null;
		dreamFrom = null;
		g.more.wake();
		g.say(line);
	}

	private void tickDream(ServerLevel l) {
		if (dreamFrom == null) return;
		ServerPlayer p = l.getServer().getPlayerList().getPlayer(dreamer);
		if (p == null) return;
		if (!g.more.napping()) endDream(l, "🥱 התעוררתי! החלום נגמר 💭");
		else if (p.getY() < dreamFrom.y + 20) endDream(l, "😲 נפלת מהחלום!... התעוררתי 💭");
		else if (ticks % 20 == 0) l.sendParticles(ParticleTypes.CHERRY_LEAVES, p.getX(), p.getY() + 5, p.getZ(), 20, 6, 2, 6, 0);
	}

	/** Rainbow over her when happy, a little rain cloud only over her when sad. */
	private void tickWeather(ServerLevel l) {
		if (!weather || ticks % 5 != 0) return;
		boolean sad = g.love() != GiantEntity.Love.OK || g.progress.mood == Progress.Mood.TIRED || g.progress.mood == Progress.Mood.BORED || g.progress.mood == Progress.Mood.HUNGRY;
		double top = g.getY() + g.getBbHeight() + 2, w = Math.max(1, g.getBbWidth());
		if (sad) {
			l.sendParticles(ParticleTypes.CLOUD, g.getX(), top + 1, g.getZ(), 12, w, 0.3, w, 0);
			l.sendParticles(ParticleTypes.FALLING_WATER, g.getX(), top, g.getZ(), 15, w * 0.8, 0.1, w * 0.8, 0);
		} else {
			int[] colors = {0xFF3030, 0xFF9020, 0xFFE020, 0x40E040, 0x30A0FF, 0x9040FF};
			double yaw = Math.toRadians(g.yBodyRot);
			for (int i = 0; i < colors.length; i++)
				for (int a = 0; a <= 180; a += 15) {
					double r = w * 1.5 + i * 0.25, x = Math.cos(Math.toRadians(a)) * r;
					l.sendParticles(new DustParticleOptions(colors[i], 1.5f), g.getX() + Math.cos(yaw) * x, top - 2 + Math.sin(Math.toRadians(a)) * r,
							g.getZ() + Math.sin(yaw) * x, 1, 0, 0, 0, 0);
				}
		}
	}

	// =================================================================== tick

	void tick(ServerLevel l) {
		ticks += 1;
		ServerPlayer p = g.bossPlayer();
		tickDream(l);
		tickWeather(l);
		if (p == null) return;
		tickDog(p);
		if (sitTicks > 0 && --sitTicks == 0) stopSitting(l);
		if (ticks % 5 == 0) {
			tickEggs(l, p);
			tickHill(l, p);
			tickShow(l, p);
		}
	}

	private void stopSitting(ServerLevel l) {
		for (UUID u : sitting) if (l.getEntity(u) instanceof Mob m) m.setNoAi(false);
		sitting.clear();
	}

	void stopGames(ServerLevel l) {
		clearEggs(l);
		hillTop = null;
		showStep = -1;
		performer = null;
		waitingScoreFor = null;
		school = false;
		stopSitting(l);
		endDream(l, "🥱 התעוררתי!");
	}

	/** Right-clicking a baby animal with food feeds it. */
	static InteractionResult useOnAnimal(net.minecraft.world.entity.player.Player player, net.minecraft.world.level.Level level, InteractionHand hand, Entity e) {
		if (hand != InteractionHand.MAIN_HAND || level.isClientSide() || !(player instanceof ServerPlayer p) || !(level instanceof ServerLevel l)) return InteractionResult.PASS;
		ItemStack held = p.getItemInHand(hand);
		if (e.entityTags().contains(DOG) && held.isEmpty()) {
			p.startRiding(e, true, true);
			return InteractionResult.SUCCESS;
		}
		if (!(e instanceof AgeableMob k) || !e.entityTags().contains(SisterPlay.KID) || e.entityTags().contains(GROWN)
				|| !held.has(net.minecraft.core.component.DataComponents.FOOD)) return InteractionResult.PASS;
		GiantEntity g = l.getEntities(GiantFriendMod.GIANT, x -> !x.isSister()).stream().findFirst().orElse(null);
		if (g == null) return InteractionResult.PASS;
		if (g.ideas.feed(l, p, k)) g.say("👑 " + k.getName().getString() + " גדל וקיבל כתר!!!");
		held.shrink(1);
		return InteractionResult.SUCCESS;
	}
}
