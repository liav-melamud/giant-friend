package com.liav.giant;

import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.sheep.Sheep;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.projectile.throwableitemprojectile.Snowball;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/**
 * The little sister actually plays with you - together with the baby animals from her kindergarten.
 * Games that take time are "acts" (dance, ring, tag, hide & seek, copy-me, snowballs, singing, riding, guarding...);
 * quick things (flowers, fireworks, a picnic, a joke, a riddle, magic...) happen right away.
 */
final class SisterPlay {
	static final String KID = "giantfriend_kid";

	enum Act { FOLLOW, DANCE, RING, TAG_RUN, TAG_CHASE, HUG, HIDE, SEEK, MIMIC, SNOW, SING, RIDE, GUARD }

	private final GiantEntity s;
	Act act = Act.FOLLOW;
	private int ticks, idle, snowHits;
	private String riddleAnswer;
	private int riddleTicks;
	private long lastGift = -100000;

	SisterPlay(GiantEntity s) { this.s = s; }

	// ================= baby animals =================

	private static final Object[][] KIDS = {
			{EntityTypes.SHEEP, "🐑 כבשונת"}, {EntityTypes.PIG, "🐷 חזרזיר"}, {EntityTypes.CHICKEN, "🐥 אפרוח"},
			{EntityTypes.RABBIT, "🐰 ארנבון"}, {EntityTypes.CAT, "🐱 חתלתולה"}, {EntityTypes.WOLF, "🐶 גורון"}};
	private static final Object[][] MORE_KIDS = {
			{EntityTypes.PANDA, "🐼 פנדה קטנה"}, {EntityTypes.GOAT, "🐐 גדי"},
			{EntityTypes.COW, "🐮 עגלה"}, {EntityTypes.LLAMA, "🦙 לאמה קטנה"}, {EntityTypes.ARMADILLO, "🦔 ארמדילו"},
			{EntityTypes.TURTLE, "🐢 צבצב"}};

	static void spawnKids(ServerLevel l, BlockPos c) {
		for (int i = 0; i < KIDS.length; i++) spawnKid(l, c, KIDS[i], i * Math.PI * 2 / KIDS.length);
	}

	@SuppressWarnings("unchecked")
	private static void spawnKid(ServerLevel l, BlockPos c, Object[] kind, double a) {
		AgeableMob m = ((EntityType<? extends AgeableMob>) kind[0]).create(l, EntitySpawnReason.TRIGGERED);
		if (m == null) return;
		m.snapTo(c.getX() + 0.5 + Math.cos(a) * 4, c.getY() + 1, c.getZ() + 0.5 + Math.sin(a) * 4);
		m.setBaby(true);
		m.setAge(-24000);
		if (m instanceof Sheep sh) sh.setColor(DyeColor.PINK);
		// wild kittens and puppies would hunt the bunny and the chick - tame ones don't
		if (m instanceof net.minecraft.world.entity.TamableAnimal ta && l.getNearestPlayer(m, 64) instanceof ServerPlayer owner) ta.tame(owner);
		m.setCustomName(Component.literal((String) kind[1]));
		m.setPersistenceRequired();
		m.setPermanentlyInvulnerable(true); // never hurt by builds, lava games or each other
		m.addTag(KID);
		l.addFreshEntity(m);
	}

	private List<AgeableMob> kids(ServerLevel l) {
		return l.getEntitiesOfClass(AgeableMob.class, s.getBoundingBox().inflate(48), e -> e.isAlive() && e.entityTags().contains(KID));
	}

	// ================= starting games =================

	void start(Act a) {
		if (act == Act.RIDE && a != Act.RIDE) s.ejectPassengers();
		if (act == Act.HIDE || act == Act.SEEK) s.setInvisible(false);
		act = a;
		idle = 0;
		switch (a) {
			case DANCE -> { ticks = 240; s.say("💃 בוא נרקוד! כולם רוקדים איתך! 🎶"); }
			case RING -> { ticks = 260; s.say("🌀 מעגל! כולנו מסתובבים סביבך 🎶"); }
			case TAG_RUN -> { ticks = 600; s.say("🏃‍♀️ תופסת! נסה לתפוס אותי - תרביץ לי קלות 😆"); }
			case TAG_CHASE -> { ticks = 600; s.say("😆 תפסת אותי! עכשיו אני תופסת... רוץ!!!"); }
			case HUG -> { ticks = 80; s.say("🤗 בוא לחיבוק!"); }
			case HIDE -> {
				ticks = 200;
				puff();
				s.setInvisible(true);
				s.say("🫥 פוף! נעלמתי... איפה אני? 👻");
			}
			case SEEK -> {
				ticks = 1200;
				if (s.bossPlayer() != null) hideSomewhere(s.bossPlayer());
				s.say("🙈 מחבואים! סופרת עד 10... תמצא אותי! (אני אגיד לך חם או קר)");
			}
			case MIMIC -> { ticks = 400; s.say("🪞 עכשיו אני עושה בדיוק כמוך! תקפוץ, תתכופף, תסתובב 😄"); }
			case SNOW -> {
				ticks = 700;
				snowHits = 0;
				ServerPlayer p = s.bossPlayer();
				if (p != null) give(p, new ItemStack(Items.SNOWBALL, 16));
				s.say("❄️ מלחמת כדורי שלג! קיבלת 16 כדורים - תפגע בי 5 פעמים כדי לנצח!");
			}
			case SING -> { ticks = 240; s.say("🎤 שיר בשבילך!"); }
			case RIDE -> {
				ticks = 500;
				s.grab(GiantEntity.ON_SHOULDER);
				s.say("🐴 עלית לי על הכתפיים! יאללה דהרה! (שיפט כדי לרדת)");
			}
			case GUARD -> { ticks = 1200; s.say("🛡️ אני שומרת עליך! אף מפלצת לא תתקרב 💪"); }
			case FOLLOW -> ticks = 0;
		}
	}

	/** You hit her: in tag that means "caught!", in snowball war it's a hit, in hide & seek you found her. */
	void hitBy(ServerPlayer p) {
		switch (act) {
			case TAG_RUN -> start(Act.TAG_CHASE);
			case TAG_CHASE, GUARD, RIDE -> {}
			case SNOW -> {
				snowHits++;
				if (snowHits >= 5) { s.say("❄️ אוי! 5 פגיעות - ניצחת אותי! 🏆"); hearts((ServerLevel) s.level(), p); start(Act.FOLLOW); }
				else s.say(new String[] {"אאוץ' קר! 🥶", "פגעת! ❄️", "עוד אחד?! 😆", "לא הוגן! 😝"}[snowHits % 4] + " (" + snowHits + "/5)");
			}
			case SEEK, HIDE -> found(p);
			default -> { s.say("איי! 😝 אה, אתה רוצה לשחק תופסת?"); start(Act.TAG_RUN); }
		}
	}

	private void found(ServerPlayer p) {
		s.setInvisible(false);
		s.say("🙈 מצאת אותי!!! אתה בלש אמיתי 🕵️");
		hearts((ServerLevel) s.level(), p);
		start(Act.FOLLOW);
	}

	// ================= quick things =================

	/** Chat commands to the sister. Returns true if it understood. */
	boolean command(ServerLevel l, ServerPlayer p, String t) {
		if (has(t, "תעצרי", "די", "מספיק", "stop")) { s.say("בסדר 🩵"); start(Act.FOLLOW); }
		else if (has(t, "תרקדי", "לרקוד", "ריקוד", "נרקוד", "dance")) start(Act.DANCE);
		else if (has(t, "תופסת", "tag")) start(Act.TAG_RUN);
		else if (has(t, "מעגל", "תסתובבו", "ring")) start(Act.RING);
		else if (has(t, "חיבוק", "תחבקי", "hug")) start(Act.HUG);
		else if (has(t, "תיעלמי", "היעלמות", "להיעלם", "בלתי נראית", "תעלמי")) start(Act.HIDE);
		else if (has(t, "מחבואים", "hide")) start(Act.SEEK);
		else if (has(t, "תחקי", "חיקוי", "כמוני", "copy")) start(Act.MIMIC);
		else if (has(t, "כדורי שלג", "שלג", "snow")) start(Act.SNOW);
		else if (has(t, "תשירי", "שיר", "sing")) start(Act.SING);
		else if (has(t, "תסחבי", "לרכוב", "על הגב", "על הכתפיים", "ride")) start(Act.RIDE);
		else if (has(t, "תשמרי", "תגני", "שומרת", "guard")) start(Act.GUARD);
		else if (has(t, "תקפצי", "קפיצה", "טרמפולינה", "jump")) superJump(l, p);
		else if (has(t, "בועות", "bubbles")) bubbles(l, p);
		else if (has(t, "פרחים", "תשתלי", "flowers")) flowers(l, p);
		else if (has(t, "זיקוקים", "fireworks")) fireworks(l, p);
		else if (has(t, "פיקניק", "picnic")) picnic(l, p);
		else if (has(t, "עוד חיות", "חיות", "animals")) moreKids(l, p);
		else if (has(t, "קסם", "magic")) magic(l, p);
		else if (has(t, "תגדלי", "גדולה יותר", "bigger")) resize(1.5);
		else if (has(t, "תקטני", "תתכווצי", "smaller")) resize(1 / 1.5);
		else if (has(t, "בגדים", "תחליפי", "תלבשי", "clothes")) outfit();
		else if (has(t, "בדיחה", "תצחיקי", "joke")) joke();
		else if (has(t, "חידה", "riddle")) riddle();
		else if (has(t, "מתנה", "gift")) gift(l, p);
		else if (has(t, "ארמון חול", "טירת חול", "sandcastle")) sandcastle(l, p);
		else if (has(t, "לגן", "הביתה")) goToGarden(l, p);
		else return false;
		return true;
	}

	/** If she asked a riddle, maybe this is the answer. */
	boolean answer(ServerPlayer p, String t) {
		if (riddleAnswer == null || !has(t, riddleAnswer)) return false;
		s.say("✅ נכון!!! התשובה היא " + riddleAnswer + "! אתה גאון 🧠🏆");
		hearts((ServerLevel) s.level(), p);
		riddleAnswer = null;
		return true;
	}

	private static boolean has(String t, String... w) { return Conversation.has(t, w); }

	private void superJump(ServerLevel l, ServerPlayer p) {
		p.addEffect(new MobEffectInstance(MobEffects.JUMP_BOOST, 20 * 30, 3));
		p.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 20 * 30, 0));
		s.doJump();
		for (AgeableMob k : kids(l)) k.getJumpControl().jump();
		l.sendParticles(ParticleTypes.CLOUD, p.getX(), p.getY(), p.getZ(), 20, 0.6, 0.1, 0.6, 0.05);
		s.say("🦘 בוינג בוינג! עכשיו גם אתה קופץ סופר גבוה (30 שניות)");
	}

	private void bubbles(ServerLevel l, ServerPlayer p) {
		for (int i = 0; i < 6; i++) l.sendParticles(ParticleTypes.BUBBLE_POP, p.getX(), p.getY() + 0.5 + i * 0.5, p.getZ(), 30, 2, 0.6, 2, 0.02);
		l.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.BUBBLE_COLUMN_UPWARDS_INSIDE, SoundSource.NEUTRAL, 1f, 1.4f);
		s.say("🫧 בועות סבון! תנסה לפוצץ את כולן! 😄");
	}

	private void flowers(ServerLevel l, ServerPlayer p) {
		Block[] fl = {Blocks.POPPY, Blocks.DANDELION, Blocks.CORNFLOWER, Blocks.ALLIUM, Blocks.OXEYE_DAISY, Blocks.BLUE_ORCHID};
		int n = 0;
		for (int dx = -5; dx <= 5; dx++)
			for (int dz = -5; dz <= 5; dz++) {
				if (dx * dx + dz * dz > 25 || s.getRandom().nextInt(3) != 0) continue;
				int x = p.getBlockX() + dx, z = p.getBlockZ() + dz;
				BlockPos at = new BlockPos(x, Builder.ground(l, x, z), z);
				if (!l.getBlockState(at).isAir() || !l.getBlockState(at.below()).is(Blocks.GRASS_BLOCK)) continue;
				l.setBlock(at, fl[s.getRandom().nextInt(fl.length)].defaultBlockState(), 3);
				n++;
			}
		l.sendParticles(ParticleTypes.HAPPY_VILLAGER, p.getX(), p.getY() + 0.5, p.getZ(), 30, 3, 0.3, 3, 0);
		s.say(n > 0 ? "🌸 שתלתי לך " + n + " פרחים מסביב! 🌼" : "🌸 אין פה דשא... פרחים גדלים רק על דשא 🌱");
	}

	private void fireworks(ServerLevel l, ServerPlayer p) {
		for (int i = 0; i < 6; i++) s.extras.fireworkAt(l, new Vec3(p.getX() + s.getRandom().nextInt(13) - 6, p.getY() + 1, p.getZ() + s.getRandom().nextInt(13) - 6));
		s.say("🎆 זיקוקים בשבילך! וואו!!! ✨");
	}

	private void picnic(ServerLevel l, ServerPlayer p) {
		BlockPos c = Builder.ahead(l, p.position(), p.getLookAngle(), 3);
		Block[] cloth = {Blocks.WOOL.red(), Blocks.WOOL.white()};
		for (int dx = -1; dx <= 1; dx++)
			for (int dz = -1; dz <= 1; dz++) {
				BlockPos b = c.offset(dx, 0, dz);
				if (l.getBlockState(b).isAir() || l.getBlockState(b).canBeReplaced()) l.setBlock(b, cloth[(dx + dz) & 1].defaultBlockState(), 3);
			}
		if (l.getBlockState(c.above()).isAir()) l.setBlock(c.above(), Blocks.CAKE.defaultBlockState(), 3);
		give(p, new ItemStack(Items.COOKIE, 4));
		give(p, new ItemStack(Items.APPLE, 2));
		give(p, new ItemStack(Items.BREAD, 2));
		s.say("🧺 פיקניק! יש עוגה, עוגיות, תפוחים ולחם. בתיאבון! 😋");
	}

	private void moreKids(ServerLevel l, ServerPlayer p) {
		BlockPos c = Builder.ahead(l, p.position(), p.getLookAngle(), 4);
		StringBuilder names = new StringBuilder();
		for (int i = 0; i < 3; i++) {
			Object[] k = MORE_KIDS[s.getRandom().nextInt(MORE_KIDS.length)];
			spawnKid(l, c, k, i * 2.1);
			names.append(k[1]).append(i < 2 ? ", " : "");
		}
		s.say("🐾 הבאתי עוד חברים קטנים: " + names + "!");
	}

	private void magic(ServerLevel l, ServerPlayer p) {
		p.addEffect(new MobEffectInstance(MobEffects.GLOWING, 20 * 20, 0));
		p.addEffect(new MobEffectInstance(MobEffects.LEVITATION, 30, 1));
		p.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 20 * 10, 0));
		DyeColor[] colors = DyeColor.values();
		for (AgeableMob k : kids(l)) if (k instanceof Sheep sh) sh.setColor(colors[s.getRandom().nextInt(colors.length)]);
		l.sendParticles(ParticleTypes.TOTEM_OF_UNDYING, p.getX(), p.getY() + 1, p.getZ(), 80, 0.8, 1, 0.8, 0.4);
		l.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.PLAYER_LEVELUP, SoundSource.NEUTRAL, 0.8f, 2f);
		s.say("🪄 אברה-קדברה! אתה זוהר ומרחף, והכבשונת החליפה צבע! ✨");
	}

	private void resize(double f) {
		double n = Math.max(0.5, Math.min(12, s.size() * f));
		s.setSize(n);
		s.say(f > 1 ? "🍄 גדלתי! עכשיו אני בגודל " + String.format("%.1f", n) : "🐜 קטנתי! עכשיו אני בגודל " + String.format("%.1f", n));
	}

	private void outfit() {
		int o = (s.outfit() + 1) % 9;
		s.setOutfit(o);
		puff();
		s.say("👗 " + new String[] {"בגדים רגילים", "פיג'מה 🌙", "שמלה 💜", "שריון ⚔️", "נסיכה 👑", "חתולה 🐱", "פיה 🧚", "גיבורת-על 🦸", "נינג'ה 🥷"}[o] + " - יפה לי? 😊");
	}

	private static final String[] JOKES = {
			"למה הדג לא משחק כדורגל? כי הוא מפחד מהרשת! 🐟😂",
			"מה אמר הקיר לקיר השני? ניפגש בפינה! 😂",
			"למה הפרה עלתה לירח? לראות את שביל החלב! 🐄🌌",
			"מה עושה עגבנייה כשהיא מתביישת? מאדימה! 🍅😂",
			"למה האנדרמן אף פעם לא מפסיד במחבואים? כי הוא משתגר! 😂",
			"מה אמר העיפרון למחק? בזכותך אני תמיד מתחיל מחדש! ✏️😄",
			"למה הקריפר לא בא למסיבה? הוא פחד להתפוצץ מצחוק! 💥😂",
			"מה אמרה הכבשה לחברה שלה? מֶה נשמע? 🐑😂"};

	private void joke() { s.say("😂 " + JOKES[s.getRandom().nextInt(JOKES.length)]); }

	private static final String[][] RIDDLES = {
			{"יש לו ידיים ואין לו אצבעות, יש לו פנים ואין לו עיניים. מה זה?", "שעון"},
			{"מה נהיה רטוב כשהוא מייבש?", "מגבת"},
			{"יש לו מקשים אבל הוא לא פותח שום דלת. מה זה?", "פסנתר"},
			{"מלא חורים ועדיין מחזיק מים. מה זה?", "ספוג"},
			{"הולך ולא זז, בא ולא מגיע אף פעם. מה זה?", "מחר"},
			{"ירוק, שקט, ומתפוצץ במיינקראפט. מי זה?", "קריפר"}};

	private void riddle() {
		String[] r = RIDDLES[s.getRandom().nextInt(RIDDLES.length)];
		riddleAnswer = r[1];
		riddleTicks = 20 * 30;
		s.say("🤔 חידה: " + r[0] + " (תכתוב בצ'אט את התשובה!)");
	}

	private void gift(ServerLevel l, ServerPlayer p) {
		long now = l.getGameTime();
		if (now - lastGift < 20 * 60 * 3) { s.say("🎁 כבר נתתי לך מתנה! עוד קצת... ⏳"); return; }
		lastGift = now;
		ItemStack[] gifts = {new ItemStack(Items.DIAMOND, 3), new ItemStack(Items.GOLDEN_APPLE), new ItemStack(Items.EMERALD, 5),
				new ItemStack(Items.CAKE), new ItemStack(Items.NAME_TAG), new ItemStack(Items.SPYGLASS), new ItemStack(Items.MUSIC_DISC_CAT)};
		ItemStack g = gifts[s.getRandom().nextInt(gifts.length)];
		String name = g.getHoverName().getString();
		give(p, g);
		hearts(l, p);
		s.say("🎁 מתנה בשבילך: " + name + "! 🩵");
	}

	private void sandcastle(ServerLevel l, ServerPlayer p) {
		BlockPos c = Builder.ahead(l, p.position(), p.getLookAngle(), 5);
		for (int dx = -2; dx <= 2; dx++)
			for (int dz = -2; dz <= 2; dz++) {
				boolean corner = Math.abs(dx) == 2 && Math.abs(dz) == 2, edge = Math.abs(dx) == 2 || Math.abs(dz) == 2;
				put(l, c.offset(dx, 0, dz), Blocks.SAND);
				if (edge) put(l, c.offset(dx, 1, dz), (dx + dz & 1) == 0 ? Blocks.SANDSTONE : Blocks.AIR);
				if (corner) { put(l, c.offset(dx, 1, dz), Blocks.SANDSTONE); put(l, c.offset(dx, 2, dz), Blocks.CUT_SANDSTONE); }
			}
		put(l, c.above(), Blocks.SANDSTONE);
		put(l, c.above(2), Blocks.CUT_SANDSTONE);
		l.sendParticles(ParticleTypes.POOF, c.getX() + 0.5, c.getY() + 1, c.getZ() + 0.5, 30, 2, 1, 2, 0.02);
		s.say("🏰 בניתי לך ארמון חול! 🏖️");
	}

	private static void put(ServerLevel l, BlockPos b, Block bl) {
		if (l.getBlockState(b).isAir() || l.getBlockState(b).canBeReplaced() || bl == Blocks.SAND && !l.getBlockState(b).hasBlockEntity())
			l.setBlock(b, bl.defaultBlockState(), 3);
	}

	private void goToGarden(ServerLevel l, ServerPlayer p) {
		if (s.garden == null) { s.say("🏫 עוד אין לנו גן... תכתוב \"תבני גן ילדים\""); return; }
		BlockPos g = s.garden;
		puff();
		s.teleportTo(g.getX() + 0.5, g.getY() + 1, g.getZ() + 0.5);
		for (AgeableMob k : kids(l)) k.teleportTo(g.getX() + 0.5 + s.getRandom().nextInt(9) - 4, g.getY() + 1, g.getZ() + 0.5 + s.getRandom().nextInt(7) - 3);
		s.say("🏫 חזרנו לגן! בוא אלינו (\"תשגרי אותי לגן\")");
		start(Act.FOLLOW);
		idle = -600; // stay there a bit
	}

	/** Teleports you into her kindergarten. */
	void sendToGarden(ServerPlayer p) {
		if (s.garden == null) { s.say("🏫 עוד אין לנו גן... תכתוב \"תבני גן ילדים\""); return; }
		p.stopRiding();
		p.teleportTo(s.garden.getX() + 0.5, s.garden.getY() + 1, s.garden.getZ() + 3.5);
		s.say("✨ שוגרת לגן הילדים! 🏫");
	}

	// ================= every tick =================

	void tick(ServerLevel l, ServerPlayer p) {
		if (p.entityTags().contains(BodyTrip.INSIDE)) { s.getNavigation().stop(); return; } // you are inside her big sister
		List<AgeableMob> kids = kids(l);
		if (s.tickCount % 200 == 0) for (AgeableMob k : kids) if (k.getAge() > -3000 && !k.entityTags().contains(Ideas.GROWN)) k.setAge(-24000); // stay babies
		if (riddleAnswer != null && --riddleTicks <= 0) { s.say("⏰ נגמר הזמן! התשובה: " + riddleAnswer + " 😄"); riddleAnswer = null; }
		double d = s.distanceTo(p);
		if (d > 60 && act != Act.SEEK) { s.teleportToBoss(); return; }
		switch (act) {
			case FOLLOW -> {
				if (idle < 0) { idle++; break; } // waiting in the garden
				if (d > 6) s.walkTo(p.position(), 1.0);
				else s.lookAtBoss();
				for (AgeableMob k : kids) if (k.distanceTo(p) > 14) k.getNavigation().moveTo(p, 1.0);
				if (++idle > 600) {
					Act[] fun = {Act.DANCE, Act.RING, Act.TAG_RUN, Act.HUG, Act.SING, Act.SEEK, Act.MIMIC, Act.HIDE};
					start(fun[s.getRandom().nextInt(fun.length)]);
				}
			}
			case DANCE -> {
				spin(s, 24);
				if (d > 4) s.walkTo(p.position(), 1.1);
				if (ticks % 10 == 0) s.hitAnimation();
				if (ticks % 30 == 0) s.doJump();
				for (int i = 0; i < kids.size(); i++) {
					AgeableMob k = kids.get(i);
					spin(k, 30);
					if (k.distanceTo(p) > 5) k.getNavigation().moveTo(p, 1.2);
					if ((ticks + i * 5) % 20 == 0) k.getJumpControl().jump();
				}
				music(l, p);
			}
			case RING -> {
				double base = ticks * 0.06;
				List<Mob> all = new java.util.ArrayList<>(kids);
				all.add(0, s);
				for (int i = 0; i < all.size(); i++) {
					Mob m = all.get(i);
					double r = m == s ? 3 + s.getBbWidth() / 2 : 4;
					double a = base + i * Math.PI * 2 / all.size();
					m.getNavigation().moveTo(p.getX() + Math.cos(a) * r, p.getY(), p.getZ() + Math.sin(a) * r, 1.3);
					if ((ticks + i * 7) % 25 == 0) m.getJumpControl().jump();
				}
				music(l, p);
			}
			case TAG_RUN -> {
				Vec3 away = s.position().subtract(p.position()).multiply(1, 0, 1);
				if (away.lengthSqr() < 1e-3) away = new Vec3(1, 0, 0);
				away = away.normalize();
				if (d < 14) s.walkTo(s.position().add(away.scale(8)), 1.35);
				if (ticks % 100 == 0) s.say(new String[] {"נה נה נה! 😜", "לא תתפוס אותי! 🏃‍♀️", "אני מהירה! 💨"}[s.getRandom().nextInt(3)]);
				for (AgeableMob k : kids) if (k.distanceTo(p) < 4) k.getNavigation().moveTo(k.getX() + (k.getX() - p.getX()) * 2, k.getY(), k.getZ() + (k.getZ() - p.getZ()) * 2, 1.3);
				if (ticks == 1) s.say("😜 לא תפסת אותי! אני האלופה!");
			}
			case TAG_CHASE -> {
				s.walkTo(p.position(), 1.3);
				for (AgeableMob k : kids) k.getNavigation().moveTo(p, 1.2);
				if (d < s.getBbWidth() / 2 + 1.6) {
					s.hitAnimation();
					s.say("🙌 תפסתי אותך!!! עוד סיבוב? (תרביץ לי קלות)");
					hearts(l, p);
					start(Act.FOLLOW);
					return;
				}
				if (ticks == 1) s.say("😮‍💨 אוף, אתה מהיר מדי! ניצחת!");
			}
			case HUG -> {
				s.walkTo(p.position(), 1.1);
				for (AgeableMob k : kids) k.getNavigation().moveTo(p, 1.1);
				if (d < s.getBbWidth() / 2 + 2) {
					hearts(l, p);
					ItemStack gift = new ItemStack(s.getRandom().nextBoolean() ? Items.COOKIE : Items.POPPY);
					give(p, gift);
					s.say(gift.is(Items.COOKIE) ? "🤗 חיבוק! הבאתי לך עוגייה 🍪" : "🤗 חיבוק! הבאתי לך פרח 🌹");
					start(Act.FOLLOW);
					return;
				}
			}
			case HIDE -> {
				// invisible: sneaks around you, then "boo!" behind you
				if (ticks % 40 == 0) s.walkTo(p.position().add(s.getRandom().nextInt(9) - 4, 0, s.getRandom().nextInt(9) - 4), 1.0);
				if (ticks == 1) {
					Vec3 back = p.getLookAngle().multiply(1, 0, 1).normalize().scale(-(s.getBbWidth() / 2 + 1.5));
					s.teleportTo(p.getX() + back.x, p.getY(), p.getZ() + back.z);
					s.setInvisible(false);
					puff();
					l.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.GHAST_SCREAM, SoundSource.NEUTRAL, 0.4f, 2f);
					s.say("👻 בו!!! הבהלתי אותך? 😆 תסתכל מאחוריך!");
				}
			}
			case SEEK -> {
				s.getNavigation().stop();
				if (d < s.getBbWidth() / 2 + 2.5) { found(p); return; }
				if (ticks % 200 == 0) s.say(d < 8 ? "🔥 חם חם! ממש קרוב!" : d < 16 ? "🌤️ פושר... מתקרב!" : "🥶 קר! רחוק!");
				if (ticks == 1) { s.say("🙋‍♀️ הנה אני! לא מצאת... אני מנצחת! 😜"); s.teleportToBoss(); }
			}
			case MIMIC -> {
				Vec3 front = p.getLookAngle().multiply(1, 0, 1);
				front = front.lengthSqr() < 1e-4 ? new Vec3(0, 0, 1) : front.normalize();
				Vec3 spot = p.position().add(front.scale(s.getBbWidth() / 2 + 3));
				if (s.position().distanceTo(spot) > 1.5) s.walkTo(spot, 1.2);
				float yaw = p.getYRot() + 180; // faces you, like a mirror
				s.setYRot(yaw);
				s.yBodyRot = s.yHeadRot = yaw;
				s.setShiftKeyDown(p.isShiftKeyDown());
				if (!p.onGround() && p.getDeltaMovement().y > 0.1 && s.onGround()) s.doJump();
				if (ticks == 1) { s.setShiftKeyDown(false); s.say("🪞 היה כיף לחקות אותך! 😄"); }
			}
			case SNOW -> {
				if (d > 10) s.walkTo(p.position(), 1.1);
				else s.lookAtBoss();
				if (ticks % 30 == 0) throwSnowball(l, p);
				if (ticks == 1) s.say("❄️ נגמר הזמן! פגעת בי " + snowHits + " פעמים. בפעם הבאה! ⛄");
			}
			case SING -> {
				if (d > 5) s.walkTo(p.position(), 1.0);
				spin(s, 6);
				String[] song = {"🎵 לה לה לה, אני האחות הקטנה", "🎵 קופצת ורוקדת כל היום", "🎵 עם כבשונת ועם חזרזיר", "🎵 ואיתך הכי כיף בעולם! 🩵"};
				if (ticks % 60 == 0) s.say(song[(240 - ticks) / 60 % song.length]);
				music(l, p);
			}
			case RIDE -> {
				if (!s.hasPassenger(p)) { s.say("ירדת! 😄 היה כיף לסחוב אותך"); start(Act.FOLLOW); return; }
				if (ticks % 60 == 0) {
					double a = s.getRandom().nextDouble() * Math.PI * 2;
					s.walkTo(s.position().add(Math.cos(a) * 12, 0, Math.sin(a) * 12), 1.4);
				}
				if (ticks % 25 == 0) s.doJump();
				if (ticks == 1) s.say("😮‍💨 פפפ, התעייפתי! תרד בבקשה 🩵");
			}
			case GUARD -> {
				Monster m = l.getEntitiesOfClass(Monster.class, p.getBoundingBox().inflate(16), Monster::isAlive).stream()
						.min(java.util.Comparator.comparingDouble(x -> x.distanceToSqr(p))).orElse(null);
				if (m == null) {
					if (d > 5) s.walkTo(p.position(), 1.0);
					else s.lookAtBoss();
				} else {
					s.walkTo(m.position(), 1.3);
					s.getLookControl().setLookAt(m);
					if (s.distanceTo(m) < s.getBbWidth() / 2 + 2.5 && ticks % 10 == 0) {
						s.hitAnimation();
						m.hurtServer(l, s.damageSources().mobAttack(s), 20f);
						if (!m.isAlive()) s.say(new String[] {"💪 לך מפה, מפלצת!", "🛡️ אף אחד לא נוגע בחבר שלי!", "😤 בום! עוד אחת!"}[s.getRandom().nextInt(3)]);
					}
				}
				if (ticks == 1) s.say("🛡️ סיימתי לשמור. היית בטוח איתי! 🩵");
			}
		}
		if (act != Act.FOLLOW && --ticks <= 0) {
			if (act == Act.DANCE || act == Act.RING || act == Act.SING) s.say("פפפ! איזה כיף היה! 🩵");
			start(Act.FOLLOW);
		}
	}

	private void hideSomewhere(ServerPlayer p) {
		ServerLevel l = (ServerLevel) s.level();
		puff();
		BlockPos in = GardenLock.spotInside(p, s.getRandom());
		for (int tryN = 0; in != null && tryN < 20; tryN++, in = GardenLock.spotInside(p, s.getRandom())) {
			if (in.distSqr(p.blockPosition()) < 64 || !l.getBlockState(in).isAir()) continue;
			s.teleportTo(in.getX() + 0.5, in.getY(), in.getZ() + 0.5);
			return;
		}
		if (in != null) return;
		for (int tryN = 0; tryN < 10; tryN++) {
			double a = s.getRandom().nextDouble() * Math.PI * 2, r = 12 + s.getRandom().nextInt(14);
			int x = (int) Math.floor(p.getX() + Math.cos(a) * r), z = (int) Math.floor(p.getZ() + Math.sin(a) * r);
			int y = Builder.ground(l, x, z);
			if (Math.abs(y - p.getY()) > 8 || !l.getFluidState(new BlockPos(x, y - 1, z)).isEmpty()) continue;
			s.teleportTo(x + 0.5, y, z + 0.5);
			return;
		}
	}

	private void throwSnowball(ServerLevel l, ServerPlayer p) {
		ItemStack ball = new ItemStack(Items.SNOWBALL);
		Snowball sb = new Snowball(l, s, ball);
		double dx = p.getX() - sb.getX(), dz = p.getZ() - sb.getZ(), dy = p.getEyeY() - 0.4 - sb.getY();
		sb.shoot(dx, dy + Math.sqrt(dx * dx + dz * dz) * 0.15, dz, 1.3f, 4f);
		l.addFreshEntity(sb);
		s.hitAnimation();
	}

	private void puff() {
		if (s.level() instanceof ServerLevel l)
			l.sendParticles(ParticleTypes.POOF, s.getX(), s.getY() + s.getBbHeight() / 2, s.getZ(), 40, s.getBbWidth() / 2, s.getBbHeight() / 3, s.getBbWidth() / 2, 0.05);
	}

	private static void give(ServerPlayer p, ItemStack it) {
		if (!p.getInventory().add(it)) p.spawnAtLocation((ServerLevel) p.level(), it);
	}

	private static void spin(Mob m, float step) {
		float yaw = m.getYRot() + step;
		m.setYRot(yaw);
		m.yBodyRot = m.yHeadRot = yaw;
	}

	private static final float[] TUNE = {1.0f, 1.26f, 1.5f, 1.26f, 1.0f, 1.5f, 2.0f, 1.5f};

	private void music(ServerLevel l, ServerPlayer p) {
		if (ticks % 8 != 0) return;
		l.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.NOTE_BLOCK_CHIME.value(), SoundSource.NEUTRAL, 0.8f, TUNE[(ticks / 8) % TUNE.length]);
		l.sendParticles(ParticleTypes.NOTE, p.getX(), p.getY() + 2.2, p.getZ(), 3, 1.5, 0.5, 1.5, 1);
	}

	private static void hearts(ServerLevel l, ServerPlayer p) {
		l.sendParticles(ParticleTypes.HEART, p.getX(), p.getY() + 1.5, p.getZ(), 10, 0.8, 0.6, 0.8, 0.1);
		l.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.PLAYER_LEVELUP, SoundSource.NEUTRAL, 0.6f, 1.6f);
	}
}
