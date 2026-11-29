package com.liav.giant;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

/**
 * Turns chat text (Hebrew or English) into orders for the giant.
 * It looks for key words, so you can write naturally:
 * "ענקית תרימי אותי", "תביאי לי 64 יהלומים", "תהרגי את הזומבים", "חיים 1000".
 */
public final class ChatBrain {
	private ChatBrain() {}

	private static final Pattern NUMBER = Pattern.compile("(\\d+)");

	public static void onChat(ServerPlayer player, String raw) { onChat(player, raw, false); }

	/** viaBrain = this text came from her AI brain's translation, so don't ask the brain again. */
	public static void onChat(ServerPlayer player, String raw, boolean viaBrain) {
		GiantEntity.chatTurn++;
		raw = English.translate(raw);
		String first = " " + raw.toLowerCase(Locale.ROOT) + " ";
		if (has(first, "ספר הוראות", "הוראות", "איך משחקים")) {
			Manual.give(player);
			return;
		}
		raw = BuildGuard.check(player, raw, first); // asks before building over things
		if (raw == null) return;
		String t = " " + raw.toLowerCase(Locale.ROOT).replace("׳", "'").replace("’", "'") + " ";
		boolean calledHer = has(t, "ענקית", "ענק", "giant");

		if (player.entityTags().contains(BodyTrip.INSIDE)) { // you are inside her body, high above her
			var lvl = (net.minecraft.server.level.ServerLevel) player.level();
			GiantEntity host = lvl.getEntities(GiantFriendMod.GIANT, x -> x.trip != null && x.trip.isFor(player)).stream().findFirst().orElse(null);
			if (host != null) ExtraCommands.doctor(host, player, lvl, t);
			else BodyTrip.rescue(player);
			return;
		}
		if (GardenLock.locked(player) && GardenLock.wantsOut(t)) {
			GardenLock.ask(player);
			return;
		}
		GiantEntity g = GiantEntity.findNearest(player, 160);
		if (g == null && has(t, "טלפון", "תבואי מהר", "phone", "call")) {
			// a phone call reaches her anywhere she is (in this world)
			g = ((net.minecraft.server.level.ServerLevel) player.level()).getEntities(GiantFriendMod.GIANT, x -> !x.isSister()).stream().findFirst().orElse(null);
			if (g != null) { g.setBoss(player); g.dropFromSky(); return; }
		}
		if (g == null) {
			if (calledHer || has(t, "תופיעי", "spawn")) {
				g = GiantEntity.spawnNear(player);
				g.say("הנה אני! 👋 מה בא לך שאעשה? (תלחץ G לתפריט עם כל הכפתורים)");
			}
			return;
		}
		g.setBoss(player);
		if (g.more.napping()) {
			g.more.wake();
			g.say("😴... מה? אה! התעוררתי 🥱");
		}

		// --- her feelings come first ---
		// "no" counts only when it answers her question, not when "לא" is part of another sentence
		boolean no = g.owed() != null && g.owed().isWish() ? Conversation.no(t, g.owed().name()) : Conversation.no(t);
		boolean yes = !no && !has(t, " לא ", " no ", " never ")
				&& has(t, " כן", "בסדר", "מסכים", "מסכימה", "סליחה", "אוהב", " yes", " ok", "okay", "sorry", "i love");
		if (g.isKeepingYou()) {
			g.cageChat(t);
			return;
		}
		if (g.love() != GiantEntity.Love.OK) {
			if (yes && !no) g.forgive();
			else if (no) g.startKidnap();
			else g.say(g.love() == GiantEntity.Love.SITTING ? "לא אקום עד שתגיד שאתה מסכים! 😤" : "קודם תענה לי - כן או לא? 🥺");
			return;
		}
		// --- she asked to cuddle / carry you as payment ---
		if (g.owed() != null && g.owed().isWish()) {
			if (g.busyWithWish()) {
				if (has(t, "תוריד", "הוריד", "שחרר", "put me down", "let me go", "drop me", "די", "עזבי")) {
					g.say("עוד רגע קטן! 🥺 הבטחת לי");
					return;
				}
			} else if (yes && !no) {
				g.agreed();
				g.startWish();
				return;
			} else if (no) {
				g.refused();
				return;
			}
		}
		// --- she asked you something a moment ago? this may be the answer ---
		if (Conversation.answerPending(g, t)) {
			g.played();
			return;
		}
		if (has(t, "מה את רוצה", "מה מגיע לך", "what do you want")) {
			g.say(g.owed() == null ? "שום דבר, רק שתשחק איתי 😊" : "אני מחכה ל" + g.owed().name());
			return;
		}

		g.played(); // talking to her counts as playing with her
		if (dispatch(g, player, t, raw, viaBrain)) {
			g.askForPayment();
		}
	}

	/** Pays-first check: she won't do a new favor until you give what you promised. */
	private static boolean unpaid(GiantEntity g) {
		if (g.owed() == null) return false;
		if (g.busyWithWish()) {
			g.say("קודם תן לי לסיים לשחק איתך 🥰");
			return true;
		}
		if (g.owed().isWish()) {
			g.say("קודם אני רוצה " + g.owed().name() + " כמו שהבטחת! תכתוב כן 💕 (או תן לי אוכל או פרח)");
			return true;
		}
		g.say("קודם תביא לי " + g.owed().name() + " שהבטחת (או כל אוכל או פרח)! קליק ימני עליי עם זה ביד 🎁");
		return true;
	}

	/** Runs the order. Returns true if it was a favor she should get paid for. */
	private static boolean dispatch(GiantEntity g, ServerPlayer player, String t, String raw, boolean viaBrain) {
		// --- put me down ---
		if (has(t, "תוריד", "הוריד", "תורידי", "שחרר", "put me down", "let me go", "drop me")) {
			g.orderPutDown();
			g.say("בסדר, הורדתי אותך 🙂");
			return false;
		}
		if (Battles.chat(g, player, t)) return false;
		if (MiniGames.chat(g, player, t)) return false;
		if (LifeTogether.chat(g, player, t)) return false;
		if (Activity.chat(player, t)) return false;
		if (Adventures.chat(g, player, t)) return false;
		if (MorePowers.chat(g, player, t)) return false;
		if (Family.chat(g, player, t)) return false;
		if (Events.chat(g, player, t)) return false;
		if (BigPowers.chat(g, player, t)) return false; // your own powers
		// --- YOU want endless hearts ---
		if (has(t, "אינסוף", "אין סוף", "אין-סוף", "infinite", "endless") && has(t, "חיים", "לבבות", "health", "hearts", "life", "lives")) {
			boolean cancel = t.matches(".*(בלי|בטלי|תבטלי|תפסיקי|stop|cancel)\\s+(את\\s+)?ה?(אינסוף|אין.סוף|infinite|endless).*");
			if (cancel) {
				player.removeEffect(MobEffects.RESISTANCE);
				player.removeEffect(MobEffects.REGENERATION);
				g.say("ביטלתי, עכשיו יש לך חיים רגילים 🙂");
				return false;
			}
			if (has(t, "אני רוצה", " לי ", "i want", "give me") && !has(t, " לך ", "תהיי")) {
				if (BigAndSmall.weak(player)) {
					g.say("עוד לא! 🥺 קודם הלבבות שלך צריכים לחזור");
					return false;
				}
				player.addEffect(new MobEffectInstance(MobEffects.RESISTANCE, MobEffectInstance.INFINITE_DURATION, 4));
				player.addEffect(new MobEffectInstance(MobEffects.REGENERATION, MobEffectInstance.INFINITE_DURATION, 4));
				player.setHealth(player.getMaxHealth());
				g.say("♾️❤️ יש לך אין סוף חיים! כלום לא יכול לפגוע בך (\"תבטלי אין סוף חיים\" כדי להפסיק)");
				return true;
			}
		}
		// --- help! I'm stuck ---
		if (has(t, "תקוע", "תקועה", "נתקעתי", "הצילו", "הצילי", "תצילי", "להציל", "stuck", "help me", "save me", "rescue")) {
			g.rescue();
			g.say("אני פה! 🦸‍♀️ שלפתי אותך החוצה, עכשיו אתה בטוח 💕");
			return false;
		}
		// --- what can you do? ---
		if (t.trim().equals("help") || t.trim().equals("?") || has(t, "עזרה", "פקודות", "מה את יודעת", "מה את יכולה", "commands")) {
			g.say("🩷 תלחץ G לתפריט עם כפתורים! מה שאני יודעת: תרימי אותי · תחבקי אותי · תעלי אותי על הראש · אני רוצה לשלוט בך · תיקחי אותי לכפר / למדבר / לים · "
					+ "תשמרי עליי · תהרגי זומבים · תחצבי · תביאי לי חרב עם חדות 255 · תזרקי אותי · תרקדי · תקפצי · חיים 1000 · בואי · עצרי · "
					+ "הצילו אני תקוע · זה הבית / תיקחי אותי הביתה");
			return false;
		}
		// --- I'm bored, let's do something ---
		if (has(t, "משעמם", "מה נעשה", "שנעשה משהו", "נעשה משהו", "בוא נשחק", "בואי נשחק", "תציעי", "רוצה לשחק", "bored", "let's play", "lets play")) {
			String[] ideas = {
					"בוא נלך לכפר! תגיד \"תיקחי אותי לכפר\" 🏘️",
					"רוצה לשלוט בי? תגיד \"אני רוצה לשלוט בך\" ותרוץ איתי לאן שבא לך 🎮",
					"בוא אזרוק אותך לשמיים! תגיד \"תזרקי אותי\" 🚀",
					"בוא נעשה קרב! תגיד \"תילחמי בי\" ⚔️",
					"תעלה לי על הראש ותטייל שם למעלה: \"תסחבי אותי על הראש\" 🥰",
					"בוא נחפש עיר עתיקה! \"תיקחי אותי לעיר עתיקה\" 🏛️",
					"אני ארקוד לך! \"תרקדי\" 💃",
			};
			g.say("כן!! 🥳 " + ideas[(int) (Math.random() * ideas.length)]);
			return false;
		}
		// --- here, take this! (works even when she's too big to click on) ---
		if (has(t, "קחי", "תקחי", "הנה לך", "בשבילך", "take this", "for you") && !has(t, "אותי")) {
			if (!g.takeGiftFrom(player)) g.say("אין לך ביד משהו שאני אוהבת 🥺 (אוכל או פרח) - תחזיק אותו ביד ותכתוב \"קחי\"");
			return false;
		}
		// --- all the extra things: builds, games, magic, fun, pets, outfits, level, diary... ---
		Boolean extra = ExtraCommands.handle(g, player, t);
		if (extra != null) return extra;
		// --- what can you do when you're huge? ---
		if (has(t, "יכולות", "כוחות", "מה את יכולה לעשות", "powers", "abilities") && !has(t, "תני לי", "כוחות על")) {
			g.say((g.isHugeFor(player) ? "💪 עכשיו כשאני ענקית ענקית אני יכולה: " : "💪 כשאני ענקית ענקית (גודל 12 ומעלה) אני יכולה: ") + POWERS);
			return false;
		}
		// --- swap roles: you become the giant, she becomes small (with or without swapping looks) ---
		if (has(t, "נחזור לרגיל", "נחזור לעצמנו", "תחזרי לעצמך", "בטלי את ההחלפה", "unswap") && g.swapped()) {
			g.unswap(player);
			g.say("✨ חזרנו לעצמנו! אני שוב הענקית 💪");
			return false;
		}
		if (has(t, "נתחלף", "להתחלף", "תתחלפי", "מתחלפים", "החלפת תפקידים", "נחליף תפקידים", "swap")) {
			if (g.swapped()) {
				g.unswap(player);
				g.say("✨ חזרנו לעצמנו! אני שוב הענקית 💪");
				return false;
			}
			boolean skins = !has(t, "בלי סקין", "בלי להחליף סקין", "בלי סקינים", "בלי להחליף את הסקין", "רק גודל", "רק את הגודל", "without skin", "no skin");
			g.swapRoles(player, skins);
			g.say(skins ? "🔄 התחלפנו!! עכשיו אתה הענקית - ואני נראית כמוך 😆 (\"נחזור לרגיל\" כדי לחזור)"
					: "🔄 התחלפנו בגודל! עכשיו אתה הענק ואני הקטנה 😆 (\"נחזור לרגיל\" כדי לחזור)");
			return false;
		}
		// "make me size 5" / "change my size to 0.5"
		java.util.regex.Matcher mySize = java.util.regex.Pattern.compile(
				"(?:הגודל שלי ל|הגודל שלי|אותי בגודל|אותי לגודל|my size)\\s*-?\\s*(\\d+(?:\\.\\d+)?)").matcher(t);
		if (mySize.find()) {
			GiantEntity.setPlayerSize(player, Double.parseDouble(mySize.group(1)));
			g.say("✨ עכשיו אתה בגודל " + mySize.group(1) + "!");
			sizeNote(g);
			return false;
		}
		// --- YOUR size ---
		if (has(t, "תחזירי אותי לגודל", "אני רוצה לחזור לגודל", "תחזירי אותי לגודל רגיל", "make me normal")) {
			GiantEntity.setPlayerSize(player, 1);
			g.say("✨ פוף! חזרת לגודל הרגיל שלך");
			sizeNote(g);
			return false;
		}
		if (has(t, "תגדילי אותי", "תעשי אותי גדול", "make me bigger")) {
			var a = player.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.SCALE);
			GiantEntity.setPlayerSize(player, (a == null ? 1 : a.getBaseValue()) * 2);
			g.say("📈 גדלת! 😄");
			sizeNote(g);
			return false;
		}
		if (has(t, "תקטיני אותי", "תעשי אותי קטן", "make me smaller")) {
			var a = player.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.SCALE);
			GiantEntity.setPlayerSize(player, (a == null ? 1 : a.getBaseValue()) / 2);
			g.say("📉 קטנת! עכשיו אני עוד יותר ענקית לידך 😆");
			sizeNote(g);
			return false;
		}
		// --- roles swapped: YOU carry HER (only when she's small) ---
		if (has(t, "אני אוריד אותך", "אוריד אותך", "תרדי ממני", "רדי ממני", "put you down")) {
			if (g.carriedBy(player)) g.putDownBy(player);
			else g.say("אבל אני לא עלייך 😄");
			return false;
		}
		if (has(t, "אני אזרוק אותך", "אזרוק אותך", "לזרוק אותך", "throw you")) {
			if (g.carriedBy(player)) g.thrownBy(player);
			else if (g.isSmallFor(player)) { g.pickedUpBy(player); g.thrownBy(player); }
			else g.say("חחח אני גדולה מדי לזרוק אותי! 😂 תקטין אותי קודם");
			return false;
		}
		if (has(t, "אני ארים אותך", "ארים אותך", "אני אחזיק אותך", "אחזיק אותך", "אני אסחוב אותך", "אסחוב אותך", "אני אחבק אותך",
				"תעלי עליי", "תעלי עלי", "בואי לידיים שלי", "pick you up", "carry you")) {
			if (g.isSmallFor(player)) g.pickedUpBy(player);
			else g.say("חחח אני גדולה מדי בשבילך! 😂 תגיד \"בגודל שלי\" או \"תקטני\", ואז תוכל להרים אותי");
			return false;
		}
		if (has(t, "אדגדג", "לדגדג", "דגדוג", "tickle")) {
			g.tickled();
			return false;
		}
		if (has(t, "אסובב אותך", "לסובב אותך", "סחרחרה", "spin you")) {
			g.spunBy();
			return false;
		}
		if (has(t, "אאכיל אותך", "להאכיל אותך", "אתן לך לאכול", "feed you")) {
			g.fedBy();
			return false;
		}
		if (has(t, "לכיס", "בכיס", "pocket")) {
			g.intoPocket(player);
			return false;
		}
		if (has(t, "תהיי פיה", "פיה", "תעופי סביבי", "תעופי לידי", "fairy")) {
			if (!g.isSmallFor(player)) { g.say("פיות הן קטנטנות! 🧚‍♀️ תגיד \"תקטני\" או \"בגודל שלי\" קודם"); return false; }
			g.becomeFairy();
			g.say("🧚‍♀️✨ טינג! אני פיה קטנה ואני עפה סביבך! (\"בואי\" או \"תנחתי\" כדי לנחות)");
			return false;
		}
		if (has(t, "תנחתי", "נחיתה", "land")) {
			g.orderFollow();
			g.say("נחתתי! 🛬");
			return false;
		}
		if (has(t, "מחבואים", "תתחבאי", "להתחבא", "hide and seek", "hide")) {
			if (g.ratioTo(player) > 3) { g.say("אני גדולה מדי להתחבא 😂 רואים אותי מכל מקום! תקטין אותי קודם"); return false; }
			if (g.hide()) g.say("🙈 אחת... שתיים... שלוש... התחבאתי! תחפש אותי! (תכתוב \"איפה את\" ואגיד לך חם או קר)");
			else g.say("לא מצאתי איפה להתחבא 🤷‍♀️");
			return false;
		}
		if (g.hiding() && has(t, "איפה את", "איפה", "where", "רמז")) {
			g.say(g.hotCold());
			return false;
		}
		if (has(t, "על הראש שלי", "תטפסי עליי", "תטפסי עלי", "תטפסי על", "on my head")) {
			if (!g.isSmallFor(player)) { g.say("אני גדולה מדי לשבת לך על הראש 😂 תקטין אותי קודם"); return false; }
			g.climbOnto(player, (byte) 1);
			g.say("🧗‍♀️ טיפסתי לך על הראש! איזה נוף מפה 😄");
			return false;
		}
		if (has(t, "על הכתף שלי", "on my shoulder")) {
			if (!g.isSmallFor(player)) { g.say("אני גדולה מדי לכתף שלך 😂 תקטין אותי קודם"); return false; }
			g.climbOnto(player, (byte) 2);
			g.say("🦜 ישבתי לך על הכתף, כמו תוכי! 😆");
			return false;
		}
		// she's too small to lift YOU
		if (g.isSmallFor(player) && has(t, "תרימי אותי", "תחזיקי אותי", "תסחבי אותי", "תחבקי אותי", "על הראש", "על הכתף", "תקחי אותי על", "pick me", "carry me", "hold me")) {
			g.say("אני קטנה מדי להרים אותך! 😅 אבל אתה יכול להרים אותי: \"אני ארים אותך\" (או קליק ימני עליי)");
			return false;
		}
		// --- super powers when she's HUGE ---
		boolean giveWords = has(t, "תביאי", "תני לי", "give");
		// item rain + a cloud to sit on (big only)
		boolean rain = has(t, "גשם של", "גשם עוגיות", "גשם יהלומים", "גשם פרחים", "גשם זהב", "גשם אוכל", "rain of", "cookie rain");
		boolean cloud = has(t, "ענן לשבת", "תעשי לי ענן", "תבני לי ענן", "לשבת על ענן", "cloud seat");
		if (rain || cloud) {
			var ys = player.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.SCALE);
			if (!g.isHugeFor(player) && !(ys != null && ys.getValue() >= 12)) {
				g.say("בשביל זה אני צריכה להיות ענקית ענקית! 💪 תגיד \"הכי גדולה\"");
				return false;
			}
			if (cloud) {
				g.cloudSeat();
				g.say("☁️ הנה ענן רך רק בשבילך! שב ותסתכל על כל העולם 😍 (הוא יימס בעוד 2 דקות, ואז תרחף למטה)");
			} else {
				var item = has(t, "יהלומ", "diamond") ? net.minecraft.world.item.Items.DIAMOND
						: has(t, "פרח", "flower") ? net.minecraft.world.item.Items.POPPY
						: has(t, "זהב", "gold") ? net.minecraft.world.item.Items.GOLD_INGOT
						: has(t, "תפוח", "apple") ? net.minecraft.world.item.Items.GOLDEN_APPLE : net.minecraft.world.item.Items.COOKIE;
				g.itemRain(item);
				g.say("🌧️ אני סוחטת ענן... ויורד גשם של " + new net.minecraft.world.item.ItemStack(item).getHoverName().getString() + "! 😆");
			}
			return true;
		}
		String power = has(t, "רעידת אדמה", "תרקעי", "תדרכי חזק", "stomp", "earthquake") ? "stomp"
				: has(t, "תעשי שמש", "שמש", "תפזרי את העננים", "תפזרי עננים", "תעשי יום", "sunshine") ? "sun"
				: has(t, "טיל", "משגר", "תפציצי", "missile", "rocket") && has(t, "מפלצ", "זומבי", "שלד", "קריפר", "עליהם", "אויב", "monster", "mob") ? "missiles"
				: has(t, "טיל", "משגר", "תשגרי אותי", "rocket", "launch me") ? "rocket"
				: has(t, "לעננים", "לענן", "עד השמיים", "לשמיים", "clouds", "sky") && !has(t, "תזרקי", "תעיפי") ? "clouds"
				: has(t, "תשאגי", "שאגה", "תצעקי", "צעקה", "תפחידי", "roar") ? "roar"
				: has(t, "ברקים", "ברק", "lightning") && !giveWords ? "lightning"
				: has(t, "זיקוקים", "זיקוק", "מופע", "fireworks") && !giveWords ? "fireworks"
				: has(t, "סערה", "רעמים", "storm", "thunder") ? "storm"
				: has(t, "תעשי גשם", "גשם", "rain") ? "rain"
				: has(t, "תעשי לילה", "make it night") ? "night"
				: has(t, "תני לי כוחות", "כוחות על", "תחזקי אותי", "תני לי כוח", "superpowers", "super powers") ? "powers" : null;
		if (power != null) {
			var yourScale = player.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.SCALE);
			boolean youAreHuge = yourScale != null && yourScale.getValue() >= 12;
			if (!g.isHugeFor(player) && !youAreHuge) {
				g.say("בשביל זה אני צריכה להיות ענקית ענקית לידך (פי 12 ממך)! 💪 תגיד \"הכי גדולה\" - או שתקטין את עצמך 😉");
				return false;
			}
			// the sky and the weather need a giant that is huge in the whole world, not only next to a tiny you
			boolean sky = power.equals("sun") || power.equals("rain") || power.equals("storm") || power.equals("night");
			if (sky && !g.isWorldHuge() && !youAreHuge) {
				g.say("אני ענקית רק בשבילך 🐜😄 - בשביל לשנות את מזג האוויר אני צריכה להיות ענקית באמת (גודל 12 ומעלה)");
				return false;
			}
			if (unpaid(g)) return false;
			switch (power) {
				case "clouds" -> { g.cloudLift(); g.say("☁️ הופהההה! עד העננים! תסתכל איזה נוף 😍 אחר כך תרחף למטה לאט 🪶"); }
				case "rocket" -> { g.rocketBoss(); g.say("🚀 3... 2... 1... שיגור!!! 💥 אל תדאג, תנחת רך 🪶"); }
				case "missiles" -> {
					int n = g.fireMissiles();
					g.say(n == 0 ? "אין פה מפלצות לירות עליהן 🤷‍♀️" : "🚀🚀🚀 יורה " + n + " טילים על המפלצות! 💥");
				}
				case "stomp" -> {
					int n = g.stomp();
					g.say("🦶💥 בום!!! רעידת אדמה! " + (n == 0 ? "" : n + " מפלצות עפו לשמיים 😎"));
				}
				case "sun" -> g.sunshine();
				case "roar" -> {
					int n = g.roar();
					g.say("🦖 ראאאאאאאאר!!! " + (n == 0 ? "אף מפלצת לא העזה להתקרב 😎" : n + " מפלצות בורחות בבהלה! 😱"));
				}
				case "lightning" -> {
					int n = g.lightning();
					g.say(n == 0 ? "⚡ אין פה מפלצות לברקים 🤷‍♀️" : "⚡⚡⚡ ברקים על " + n + " מפלצות! (בלי שריפות 😉)");
				}
				case "fireworks" -> { g.fireworksShow(); g.say("🎆🎇 מופע זיקוקים בשבילך! תסתכל למעלה! 🎆"); }
				case "storm" -> { g.weather("weather thunder"); g.say("⛈️ בום! עשיתי סערה עם הידיים! ⚡"); }
				case "rain" -> { g.weather("weather rain"); g.say("🌧️ סחטתי ענן - עכשיו יורד גשם!"); }
				case "night" -> { g.weather("time set night"); g.say("🌙 כיסיתי את השמש עם היד - עכשיו לילה! ✨"); }
				case "powers" -> { g.superPowers(); g.say("💪✨ נתתי לך כוחות על לשתי דקות: כוח, מהירות, קפיצה, הגנה, ריפוי וראייה בחושך!"); }
				default -> {}
			}
			if (power.equals("sun")) g.say("☀️ פיזרתי את העננים בידיים! עכשיו יום ושמש 😎");
			return true;
		}
		// --- remember home ---
		if (has(t, "זה הבית", "פה הבית", "כאן הבית", "זה הבסיס", "set home", "this is home")) {
			g.setHome(player.blockPosition());
			g.say("זכרתי! 🏠 כשתגיד \"תיקחי אותי הביתה\" אני אחזיר אותך לפה");
			return false;
		}
		// --- keep going to where we were going ---
		if (g.hasTravel() && has(t, "תמשיכי", "להמשיך", "continue", "keep going")) {
			if (unpaid(g)) return false;
			g.resumeTravel();
			g.say("ממשיכות! 🚶‍♀️");
			return false;
		}
		// --- take me somewhere: village, temple, desert, coordinates, a friend, home ---
		if (has(t, "תקחי אותי", "קחי אותי", "תיקחי אותי", "לקחת אותי", "תביאי אותי", "להביא אותי", "תעבירי אותי", "תסיעי אותי",
				"בואי נלך", "בוא נלך", "תלכי ל", "לכי ל", "ללכת ל", "נלך ל", "תמצאי", "למצוא", "איפה",
				"take me", "bring me to", "go to", "find", "where")) {
			Places.Found place = Places.find(t, player, g);
			if (place != Places.NONE) {
				if (place == null) {
					g.say(has(t, "הביתה", "לבית", "home")
							? "עוד לא אמרת לי איפה הבית 🏠 תעמוד שם ותכתוב \"זה הבית\""
							: "חיפשתי ולא מצאתי כזה קרוב לפה 😕 אולי בעולם אחר (נת'ר / אנד)?");
					return false;
				}
				if (unpaid(g)) return false;
				int dist = (int) Math.sqrt(player.blockPosition().distSqr(place.pos().atY(player.getBlockY())));
				g.orderTravel(place.pos(), place.name());
				g.say("יאללה! עלית לי על הכתף, הולכת ל" + place.name() + " - " + dist + " בלוקים 🚶‍♀️ (\"עצרי\" כדי לעצור)");
				return true;
			}
		}
		// --- you drive her ---
		if (has(t, "לשלוט", "תשלוט", "אשלוט", "שליטה", "לנהוג", "אנהג", "לרכב", "ארכב", "תני לי ללכת איתך", "ride", "control", "drive", "steer")) {
			if (unpaid(g)) return false;
			g.orderRide();
			g.say("עלית לי על הראש ואתה שולט בי! 🎮 W A S D ללכת, רווח לקפוץ, Shift לרדת. אני מרביצה למפלצות שבדרך 💪");
			return true;
		}
		// --- throw me up ---
		if (has(t, "תזרקי אותי", "לזרוק אותי", "זרקי אותי", "תעיפי אותי", "throw me", "launch me")) {
			if (unpaid(g)) return false;
			g.throwBoss();
			g.say("וווווווווי! 🚀 אל תדאג, תרחף לאט למטה 🪶");
			return true;
		}
		// --- change her voice ---
		if (has(t, "קול", "voice")) {
			String[][] names = {{"נועה", "noa"}, {"מאיה", "maya"}, {"תמר", "tamar"}, {"שירה", "shira"}, {"יעל", "yael"},
					{"לילי", "lily"}, {"שרה", "sara"}, {"אמה", "emma"}, {"noa", "noa"}, {"maya", "maya"}, {"tamar", "tamar"},
					{"shira", "shira"}, {"yael", "yael"}, {"lily", "lily"}, {"sara", "sara"}, {"emma", "emma"}};
			for (String[] n : names)
				if (t.contains(n[0])) {
					g.say("ככה אני נשמעת עכשיו! 🎤 זה הקול של " + n[0] + " [voice:" + n[1] + "]");
					return false;
				}
			if (has(t, "תחליפי", "להחליף", "קול אחר", "קול חדש", "change", "another")) {
				g.say("ככה אני נשמעת עכשיו! 🎤 אהבת? אם לא, תגיד שוב \"תחליפי קול\" [voice:next]");
				return false;
			}
		}
		// --- sing ---
		if (has(t, "תשירי", "שירי", "לשיר", "שיר", "sing", "song")) {
			int n = has(t, "ערש", "לילה", "לישון", "lullaby") ? 3 : has(t, "עוגי", "cookie") ? 2
					: has(t, "ענקית", "חבר") ? 1 : 1 + (int) (Math.random() * 3);
			String[][] songs = {
					{"🎵 \"הענקית והחבר\" 🎵", "🎵 אני ענקית גדולה, ואתה קטן קטן", "🎵 אני אחזיק אותך ביד, ונטייל בכל מקום",
							"🎵 לה לה לה! אתה החבר שלי", "🎵 אני הכי אוהבת רק אותך בעולם 💕"},
					{"🎵 \"שיר העוגיות\" 🎵", "🎵 תן לי עוגייה, תן לי עוגייה", "🎵 אני אתן לך חיבוק ענק ענק ענק",
							"🎵 פרח אדום ותפוח, ועוד עוגייה אחת", "🎵 ואם לא תביא לי... אני אשב עליך! 😤"},
					{"🎵 \"לילה טוב חבר קטן\" 🎵", "🎵 לילה טוב חבר קטן, הכוכבים נדלקים", "🎵 אני שומרת עליך עד שהבוקר יגיע",
							"🎵 תעצום עיניים, אני פה לידך", "🎵 ענקית שאוהבת אותך לתמיד 🌙"},
			};
			int[] seconds = {26, 24, 36};
			String[] song = songs[n - 1];
			g.orderDance(seconds[n - 1] * 20);
			g.say(song[0] + " [song:" + n + "]");
			for (int i = 1; i < song.length; i++) g.say(song[i]);
			return false;
		}
		// --- dance / jump ---
		if (has(t, "תרקדי", "לרקוד", "רקדי", "ריקוד", "dance")) {
			g.orderDance();
			g.say("🎶 צפו בי רוקדת! 💃");
			return false;
		}
		if (has(t, "תקפצי", "לקפוץ", "קפצי", "jump")) {
			g.doJump();
			g.say("הופ! 🦘");
			return false;
		}
		// --- protect me ---
		if (has(t, "תגני עלי", "תשמרי עלי", "תשמרי עליי", "תגני עליי", "protect me", "guard me", "defend me")) {
			g.orderFollow();
			g.say("אני שומרת עליך! 🛡️ כל מפלצת שתתקרב אליך - אני מטפלת בה");
			return false;
		}
		// --- stand on her head (you can walk around up there) ---
		if (has(t, "על הראש", "לראש שלך", "לעמוד עליי", "לעמוד עלייך", "ללכת עלי", "ללכת עליי", "תעלי אותי", "להעלות אותי", "לעלות עלי",
				"on your head", "stand on you", "walk on you", "climb")) {
			if (unpaid(g)) return false;
			boolean walk = has(t, "תסחב", "לסחוב", "תלכי", "ללכת איתי", "טיול", "carry", "walk with");
			g.putOnHead(walk);
			g.say(walk ? "עלית על הראש שלי! 🥰 אני הולכת לאן שאתה מסתכל, ואתה יכול להסתובב שם למעלה. (\"עצרי\" כדי לעצור)"
					: "הופה, על הראש שלי! 😄 אתה יכול ללכת שם למעלה. תקפוץ למטה מתי שתרצה - אני אדאג שתנחת רך 🪶");
			return true;
		}
		// --- hug ---
		if (has(t, "תחבק", "לחבק", "חבקי", "חיבוק", "hug", "cuddle")) {
			if (unpaid(g)) return false;
			g.orderHold(GiantEntity.HUGGED);
			g.say("בוא אליי! 🤗 (\"תורידי אותי\" כדי לרדת)");
			return true;
		}
		// --- shoulder ---
		boolean shoulder = has(t, "כתף", "כתפ", "shoulder");
		// --- carry (pick up + walk where you look) ---
		if (has(t, "תסחב", "לסחוב", "סחב", "carry", "תטיילי איתי", "טיול")) {
			if (unpaid(g)) return false;
			g.orderCarry(shoulder ? GiantEntity.ON_SHOULDER : GiantEntity.IN_HAND);
			g.say("עלית! אני הולכת לאן שאתה מסתכל. תכתוב \"עצרי\" כדי לעצור 🚶‍♀️");
			return true;
		}
		// --- pick up / hold ---
		if (shoulder || has(t, "תרים", "להרים", "הרימ", "תרימ", "תקחי אותי", "קחי אותי", "תיקחי אותי", "על הידיים", "ביד שלך",
				"למעלה", "pick me", "pick up", "lift", "hold me", "תחזיק", "להחזיק")) {
			if (unpaid(g)) return false;
			g.orderHold(shoulder ? GiantEntity.ON_SHOULDER : GiantEntity.IN_HAND);
			g.say(shoulder ? "הופה, על הכתף שלי! 🥰" : "הופה! אתה ביד שלי 🤲 (\"תורידי אותי\" כדי לרדת)");
			return true;
		}
		// --- fight me ---
		if (has(t, "תילחמי בי", "תלחמי בי", "תילחם בי", "תלחם בי", "להילחם בי", "להלחם בי", "fight me", "תתקפי אותי", "attack me")) {
			if (unpaid(g)) return false;
			g.orderFightMe();
			g.say("אוקיי, קרב! ⚔️ אם תנצח אותי - תקבל את כל הנת'רייט שלי. (\"עצרי\" כדי להפסיק)");
			return true;
		}
		// --- find ores and bring them ---
		if (has(t, "תמצא", "תמצאי", "למצוא", "find")) {
			Item ore = oreFor(t);
			if (ore != null) {
				if (unpaid(g)) return false;
				int n = number(t, 64);
				give(player, new ItemStack(ore, Math.min(n, 64 * 9)));
				g.say("חפרתי עמוק ומצאתי לך " + n + " ✨");
				return true;
			}
		}
		// --- mine where you look ---
		if (has(t, "תחצב", "לחצוב", "חצוב", "תחפר", "לחפור", "חפרי", "mine", "dig")) {
			if (unpaid(g)) return false;
			HitResult hit = player.pick(200, 1f, false);
			if (hit instanceof BlockHitResult bh && hit.getType() == HitResult.Type.BLOCK) {
				int r = Math.min(Math.max(number(t, 4), 2), 10);
				g.orderMineAt(bh.getBlockPos(), r);
				g.say("הולכת לחצוב איפה שאתה מסתכל! ⛏️");
			} else {
				g.say("תסתכל על המקום שבו אתה רוצה שאחצוב ואז תכתוב לי שוב 👀");
				return false;
			}
			return true;
		}
		// --- kill / fight mobs ---
		if (has(t, "תהרג", "להרוג", "הרוג", "תהרוג", "תילחמ", "תלחמ", "להילחם", "להלחם", "תתקפ", "לתקוף", "תנצח", "לנצח", "kill", "fight", "attack")) {
			if (unpaid(g)) return false;
			Predicate<LivingEntity> filter = mobFilter(t);
			g.orderFight(filter);
			g.say("יוצאת לקרב! 💥");
			return true;
		}
		// --- give / bring stuff ---
		if (has(t, "תביא", "להביא", "הביא", "תני", "תן ", "לתת", "give", "bring", "i want", "אני רוצה")) {
			if (unpaid(g)) return false;
			ItemRequest.Result gear = ItemRequest.parse(t, g);
			if (!gear.isEmpty()) {
				for (ItemStack s : gear.items()) give(player, s);
				g.say("הבאתי לך: " + String.join(" + ", gear.said()) + " 🎁");
				return true;
			}
			List<ItemStack> items = itemsFor(t, g);
			if (items.isEmpty()) {
				Places.Found place = Places.find(t, player, g);
				if (place != null && place != Places.NONE) {
					g.orderTravel(place.pos(), place.name());
					g.say("יאללה! עלית לי על הכתף, הולכת ל" + place.name() + " 🚶‍♀️");
					return true;
				}
				g.say("מה להביא לך? נסה: יהלומים, נת'רייט, חרב, תפוחי זהב, טוטם, אליטרה, TNT...");
				return false;
			} else {
				for (ItemStack s : items) give(player, s);
				g.say("הבאתי לך! 🎁");
			}
			return true;
		}
		// --- heal ME (you got hurt) ---
		if (has(t, "תרפאי אותי", "תרפאי לי", "נפצעתי", "נפצתי", "נפצאתי", "נפצעטי", "פצעתי", "נפגעתי", "פצוע", "כואב לי", "אני מת", "אני גוסס",
				"חסרים לי לבבות", "אין לי לבבות", "heal me", "i'm hurt", "im hurt")) {
			g.healBoss();
			g.say("🩹 נשיקה על הפצע! 💋 עכשיו אתה בריא לגמרי וגם שבע 💕");
			return false;
		}
		// --- health ---
		if (has(t, "חיים", "לבבות", "health", "hp")) {
			if (unpaid(g)) return false;
			if (has(t, "אינסוף", "אין סוף", "בלתי מנוצחת", "infinite", "god")) {
				g.setPermanentlyInvulnerable(true);
				g.say("עכשיו אני בלתי מנוצחת! ♾️");
			} else {
				Matcher m = NUMBER.matcher(t);
				if (m.find()) {
					g.setPermanentlyInvulnerable(false);
					g.setMaxHealth(Double.parseDouble(m.group(1)));
					g.say("עכשיו יש לי " + (int) g.getMaxHealth() + " חיים ❤️");
				} else {
					g.say("יש לי " + (int) g.getHealth() + "/" + (int) g.getMaxHealth() + " חיים ❤️");
					return false;
				}
			}
			return true;
		}
		if (has(t, "תחלימי", "תרפאי", "heal")) {
			if (unpaid(g)) return false;
			g.setHealth(g.getMaxHealth());
			g.say("אני כמו חדשה! 💖");
			return true;
		}
		// --- stop / stay ---
		if (has(t, "עצרי", "עצור", "תעצר", "חכי", "תחכי", "stop", "stay", "wait")) {
			g.orderStay();
			g.say("עצרתי ✋");
			return false;
		}
		// --- teleport to me ---
		if (has(t, "תשתגרי", "שתגרי", "תשגרי", "להשתגר", "השתגרי", "תופיעי לידי", "teleport", " tp ")) {
			g.orderFollow();
			g.teleportToBoss();
			g.say("🌀 פוף! הנה אני 😄");
			return false;
		}
		// --- size ---
		if (has(t, "בגודל שלי", "בגודל כמוני", "כמוני", "באותו גודל", "בגודל רגיל של אדם", "same size", "my size")) {
			g.setSize(1);
			g.say("עכשיו אני בגודל שלך! 😄 בוא נשחק כמו שני חברים רגילים");
			sizeNote(g);
			return false;
		}
		if (has(t, "הכי גדולה", "ענקית ענקית", "הכי גבוהה", "biggest")) {
			g.setSize(GiantEntity.MAX_SIZE);
			g.say("אני ענקקקקקקקקית!!! 🏔️☁️ (גודל 100 - הראש שלי למעלה מהעננים!)");
			sizeNote(g);
			return false;
		}
		if (has(t, "בגודל רגיל", "תחזרי לגודל", "הגודל הרגיל", "normal size")) {
			g.setSize(GiantEntity.SCALE);
			g.say("חזרתי לגודל הרגיל שלי! 💪");
			return false;
		}
		java.util.regex.Matcher sizeNum = java.util.regex.Pattern.compile("(?:גודל|בגודל|size)\\s*(\\d+(?:\\.\\d+)?)").matcher(t);
		if (sizeNum.find()) {
			g.setSize(Double.parseDouble(sizeNum.group(1)));
			g.say("עכשיו אני בגודל " + sizeNum.group(1) + " ✨");
			sizeNote(g);
			return false;
		}
		if (has(t, "תגדלי", "לגדול", "גדלי", "תהיי גדולה", "יותר גדולה", "bigger", "grow")) {
			g.setSize(g.size() * (g.size() >= 16 ? 2 : 1.5));
			g.say("גדלתי! 📈 עכשיו אני בגודל " + Math.round(g.size() * 10) / 10.0);
			sizeNote(g);
			return false;
		}
		if (has(t, "תקטני", "לקטון", "קטני", "תהיי קטנה", "יותר קטנה", "smaller", "shrink")) {
			g.setSize(g.size() / 1.5);
			g.say("קטנתי! 📉 עכשיו אני בגודל " + Math.round(g.size() * 10) / 10.0);
			sizeNote(g);
			return false;
		}
		// --- follow (and if she's stuck or far, she teleports) ---
		if (has(t, "בואי", "בוא ", "תעקב", "אחרי", "come", "follow")) {
			g.orderFollow();
			if (g.distanceTo(player) > 20) {
				g.teleportToBoss();
				g.say("🌀 השתגרתי אלייך! מעכשיו אני הולכת אחריך 👣");
			} else {
				g.say("באה! 👣");
			}
			return false;
		}
		// --- what's in your bag ---
		if (has(t, "מה יש לך", "תיק", "אינבנטורי", "inventory", "bag")) {
			StringBuilder sb = new StringBuilder("בתיק שלי יש: ");
			int count = 0;
			for (ItemStack s : g.bag().getItems()) {
				if (s.isEmpty()) continue;
				if (count++ > 0) sb.append(", ");
				sb.append(s.getHoverName().getString());
			}
			g.say(count == 0 ? "התיק שלי ריק 😅" : sb.toString());
			return false;
		}
		if (has(t, "שלום", "היי", "הי ", "hello", "hi ")) {
			g.say("היי " + player.getName().getString() + "! 😄");
			return false;
		}
		// not an order - she still answers, every time
		if (!Conversation.reply(g, player, t, raw)) {
			if (viaBrain || !Brain.installed()) Conversation.notUnderstood(g, raw);
			else askBrain(g, player, raw);
		}
		return false;
	}

	/** She didn't know the words - her AI brain translates them into one of her commands (or a friendly answer). */
	private static void askBrain(GiantEntity g, ServerPlayer player, String raw) {
		var server = player.level().getServer();
		Brain.ask(raw, answer -> server.execute(() -> {
			if (g.isRemoved() || player.hasDisconnected()) return;
			if (answer != null && !answer.command().isBlank()) onChat(player, answer.command(), true);
			else if (answer != null && !answer.reply().isBlank()) g.say(answer.reply());
			else Conversation.notUnderstood(g, raw);
		}));
	}

	static final String POWERS = "☁️ \"תרימי אותי לעננים\" · 🚀 \"תשגרי אותי כמו טיל\" · 💥 \"תירי טילים על המפלצות\" · "
			+ "⚡ \"ברקים על המפלצות\" · 🦖 \"תשאגי\" · 🦶 \"רעידת אדמה\" · 🎆 \"זיקוקים\" · 💪 \"תני לי כוחות על\" · "
			+ "☀️ \"תעשי שמש\" · 🌧️ \"תעשי גשם\" · ⛈️ \"סערה\" · 🌙 \"תעשי לילה\" · 🍪 \"גשם של עוגיות / יהלומים / פרחים\" · "
			+ "☁️ \"תעשי לי ענן לשבת\"";

	/** Tells you what you can do at her new size. */
	private static void sizeNote(GiantEntity g) {
		if (g.isHuge()) g.say("💪 בגודל הזה יש לי כוחות מיוחדים: " + POWERS);
		else if (g.isSmall()) g.say("🔄 עכשיו אני קטנה! אתה יכול: להרים אותי (\"אני ארים אותך\" / קליק ימני) · לזרוק · לדגדג · לסובב · "
				+ "\"תטפסי על הראש שלי\" · \"על הכתף שלי\" · 🧚‍♀️ \"תהיי פיה\" · 🙈 \"מחבואים\" · ואני קטנה מדי לשמור עליך בכלוב 😅");
	}

	// ---------- helpers ----------

	private static boolean has(String text, String... words) {
		for (String w : words) if (text.contains(w)) return true;
		return false;
	}

	private static int number(String t, int def) {
		Matcher m = NUMBER.matcher(t);
		return m.find() ? Math.max(1, Integer.parseInt(m.group(1))) : def;
	}

	private static void give(ServerPlayer p, ItemStack stack) {
		while (!stack.isEmpty()) {
			ItemStack part = stack.split(stack.getMaxStackSize());
			if (!p.getInventory().add(part)) p.spawnAtLocation(p.level(), part);
		}
	}

	private static Item oreFor(String t) {
		if (has(t, "יהלומ", "diamond")) return Items.DIAMOND;
		if (has(t, "נת'רייט", "נתרייט", "נטרייט", "נדרייט", "נדר'ייט", "נתרית", "נדרית", "netherite")) return Items.NETHERITE_INGOT;
		if (has(t, "אמרלד", "אזמרגד", "emerald")) return Items.EMERALD;
		if (has(t, "זהב", "gold")) return Items.GOLD_INGOT;
		if (has(t, "ברזל", "iron")) return Items.IRON_INGOT;
		if (has(t, "פחם", "coal")) return Items.COAL;
		if (has(t, "רדסטון", "redstone")) return Items.REDSTONE;
		if (has(t, "לאפיס", "lapis")) return Items.LAPIS_LAZULI;
		if (has(t, "נחושת", "copper")) return Items.COPPER_INGOT;
		return null;
	}

	/** Which mobs to fight. No name = every hostile mob. */
	private static Predicate<LivingEntity> mobFilter(String t) {
		Map<String, EntityType<?>> names = new LinkedHashMap<>();
		names.put("זומבי", EntityTypes.ZOMBIE);
		names.put("שלד", EntityTypes.SKELETON);
		names.put("קריפר", EntityTypes.CREEPER);
		names.put("עכביש", EntityTypes.SPIDER);
		names.put("אנדרמן", EntityTypes.ENDERMAN);
		names.put("מכשפ", EntityTypes.WITCH);
		names.put("דרקון", EntityTypes.ENDER_DRAGON);
		names.put("וית'ר", EntityTypes.WITHER);
		names.put("ויתר", EntityTypes.WITHER);
		names.put("פילג'ר", EntityTypes.PILLAGER);
		names.put("סליים", EntityTypes.SLIME);
		names.put("וורדן", EntityTypes.WARDEN);
		names.put("ורדן", EntityTypes.WARDEN);
		names.put("פנטום", EntityTypes.PHANTOM);
		names.put("בלייז", EntityTypes.BLAZE);
		names.put("גאסט", EntityTypes.GHAST);
		names.put("פיגלין", EntityTypes.PIGLIN);
		names.put("פרה", EntityTypes.COW);
		names.put("פרות", EntityTypes.COW);
		names.put("חזיר", EntityTypes.PIG);
		names.put("כבש", EntityTypes.SHEEP);
		names.put("תרנגול", EntityTypes.CHICKEN);
		names.put("גולם", EntityTypes.IRON_GOLEM);
		List<EntityType<?>> wanted = new ArrayList<>();
		names.forEach((k, v) -> { if (t.contains(k)) wanted.add(v); });
		// English names, e.g. "kill zombie", "kill cave_spider"
		for (String w : t.trim().split("\\s+")) {
			String id = w.endsWith("s") ? w.substring(0, w.length() - 1) : w;
			for (String cand : new String[] {w, id}) {
				Identifier rl = Identifier.tryParse(cand);
				if (rl != null) BuiltInRegistries.ENTITY_TYPE.getOptional(rl).ifPresent(wanted::add);
			}
		}
		wanted.remove(EntityTypes.PLAYER);
		if (wanted.isEmpty()) return e -> e instanceof Enemy;
		return e -> wanted.contains(e.getType());
	}

	/** Cheat items she can bring you. Netherite gear comes out of her own bag. */
	private static List<ItemStack> itemsFor(String t, GiantEntity g) {
		List<ItemStack> out = new ArrayList<>();
		int n = number(t, -1);

		// her netherite (from her bag)
		if (has(t, "הכל", "everything", "כל הנ")) {
			ItemStack s;
			while (!(s = g.takeFromBag(st -> true)).isEmpty()) out.add(s);
			if (!out.isEmpty()) return out;
		}
		if (has(t, "בלוק נ", "netherite block")) { add(out, Items.NETHERITE_BLOCK, n, 64); return out; }
		if (has(t, "נת'רייט", "נתרייט", "נטרייט", "נדרייט", "נדר'ייט", "נתרית", "נדרית", "netherite", "מטיל", "ingot")) {
			add(out, Items.NETHERITE_INGOT, n, 64);
			return out;
		}

		// cheat stuff
		if (has(t, "בלוק יהלומ", "diamond block")) add(out, Items.DIAMOND_BLOCK, n, 64);
		else if (has(t, "יהלומ", "diamond")) add(out, Items.DIAMOND, n, 64);
		if (has(t, "תפוח", "תפוחי", "apple")) add(out, Items.ENCHANTED_GOLDEN_APPLE, n, 64);
		else if (has(t, "זהב", "gold")) add(out, Items.GOLD_INGOT, n, 64);
		if (has(t, "טוטם", "totem")) add(out, Items.TOTEM_OF_UNDYING, n, 5);
		if (has(t, "אליטר", "כנפיים", "elytra")) {
			add(out, Items.ELYTRA, 1, 1);
			add(out, Items.FIREWORK_ROCKET, 64, 64);
		} else if (has(t, "רקט", "זיקוק", "rocket", "firework")) add(out, Items.FIREWORK_ROCKET, n, 64);
		if (has(t, "tnt", "טי אן טי", "דינמיט")) add(out, Items.TNT, n, 64);
		if (has(t, "אוכל", "סטייק", "food", "steak")) add(out, Items.COOKED_BEEF, n, 64);
		if (has(t, "ברזל", "iron")) add(out, Items.IRON_INGOT, n, 64);
		if (has(t, "אמרלד", "אזמרגד", "emerald")) add(out, Items.EMERALD, n, 64);
		if (has(t, "פנינ", "פרל", "pearl")) add(out, Items.ENDER_PEARL, n, 16);
		if (has(t, "כוכב", "nether star")) add(out, Items.NETHER_STAR, n, 1);
		if (has(t, "ביצת דרקון", "dragon egg")) add(out, Items.DRAGON_EGG, 1, 1);
		if (has(t, "קלשון", "טריידנט", "trident")) add(out, Items.TRIDENT, 1, 1);
		if (has(t, "פטיש", "מייס", "mace")) {
			out.add(g.enchanted(new ItemStack(Items.MACE), Enchantments.DENSITY, 10, Enchantments.BREACH, 4));
			add(out, Items.WIND_CHARGE, 64, 64);
		}
		if (has(t, "קשת", "bow")) {
			out.add(g.enchanted(new ItemStack(Items.BOW), Enchantments.POWER, 20, Enchantments.INFINITY, 1));
			add(out, Items.ARROW, 1, 1);
		}
		if (!out.isEmpty()) return out;

		// any item by its English id, e.g. "give me beacon" / "תביאי לי diamond_block"
		for (String w : t.trim().split("\\s+")) {
			Identifier rl = Identifier.tryParse(w);
			if (rl == null) continue;
			BuiltInRegistries.ITEM.getOptional(rl).ifPresent(item -> {
				if (item != Items.AIR) add(out, item, n, item.getDefaultMaxStackSize());
			});
		}
		return out;
	}

	private static void add(List<ItemStack> out, Item item, int n, int def) {
		out.add(new ItemStack(item, n > 0 ? Math.min(n, 64 * 36) : def));
	}
}
