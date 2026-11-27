package com.liav.giant;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;

/** Chat words for the extra things (builds, games, magic, fun, pets, outfits, progress). */
final class ExtraCommands {
	private ExtraCommands() {}

	private static boolean has(String t, String... w) { return Conversation.has(t, w); }

	/** TRUE = done (a favor), FALSE = done (free), null = not one of these. */
	static Boolean handle(GiantEntity g, ServerPlayer p, String t) {
		ServerLevel l = (ServerLevel) p.level();
		Extras x = g.extras;
		Boolean idea = g.ideas.handle(p, t);
		if (idea != null) return idea;
		Boolean doc = doctor(g, p, l, t);
		if (doc != null) return doc;
		Boolean sis = sister(g, p, l, t);
		if (sis != null) return sis;
		String tr = t.trim();

		Extras2 m = g.more;
		// ---- guess-what-I-am answers ----
		if (m.guessOpen() && m.guess(p, t)) return false;

		// ---- trivia answers ----
		if (x.triviaOpen() && tr.matches("[1-4]")) {
			x.answer(Integer.parseInt(tr), p);
			return false;
		}

		// ---- her: outfits, level, achievements, diary, travel book, memory, mood ----
		if (has(t, "תלבשי", "תחליפי בגדים", "בגדים", "outfit", "wear")) {
			int o = has(t, "פיג'מה", "פיגמה", "pajama") ? 1 : has(t, "שמלה", "dress") ? 2 : has(t, "שריון", "נת'רייט", "נתרייט", "armor") ? 3
					: has(t, "נסיכה", "כתר", "princess") ? 4 : has(t, "רגיל", "רגילים", "normal") ? 0 : -1;
			if (o < 0) { g.say("מה ללבוש? 👗 פיג'מה · שמלה · שריון נת'רייט · נסיכה · רגיל"); return false; }
			g.setOutfit(o);
			g.say(new String[] {"חזרתי לבגדים הרגילים שלי 😊", "פיג'מה! 🌙 נוח לי כל כך", "שמלה סגולה! 💜 אני יפה?", "שריון נת'רייט! 🛡️ אני לוחמת!", "👑 אני נסיכה!!!"}[o]);
			return false;
		}
		if (has(t, "רמה", "רמת חברות", "level", "xp")) {
			Progress f = g.friend(p);
			g.say("⭐ " + f.name + ": רמת חברות " + f.level() + " (עוד " + f.xpForNext() + " נקודות לרמה הבאה). משחקים, מתנות ונצחונות נותנים נקודות 💕");
			return false;
		}
		if (has(t, "הישגים", "הישג", "achievements")) {
			g.say(g.friend(p).name + " - " + g.friend(p).achievementList());
			return false;
		}
		if (has(t, "טבלה", "מי מוביל", "החברים שלך", "מי החבר הכי טוב", "leaderboard")) {
			g.say(g.leaderboard());
			return false;
		}
		if (has(t, "יומן", "diary")) {
			give(p, Progress.book("היומן של הענקית", g.progress.diary, "עוד לא כתבתי כלום... בוא נשחק! 💕"));
			g.say("📖 הנה היומן שלי! כתבתי בו את כל מה שעשינו ביחד 💕");
			return false;
		}
		if (has(t, "ספר מסעות", "מפת מסעות", "מפה של המקומות", "המקומות שביקרנו", "travel book")) {
			give(p, Progress.book("ספר המסעות", g.progress.places, "עוד לא טיילנו... (\"תיקחי אותי לכפר\")"));
			g.say("🗺️ הנה ספר המסעות - כל המקומות שהיינו בהם, עם הקואורדינטות!");
			return false;
		}
		if (has(t, "מה את זוכרת", "את זוכרת", "do you remember")) {
			String mem = g.friend(p).lastMemory;
			g.say(mem.isEmpty() ? "עוד אין לנו זיכרונות... בוא נעשה! 😄" : "💭 אני זוכרת ש" + mem + " 💕 (כל השאר ביומן - \"יומן\")");
			return false;
		}
		if (has(t, "מצב רוח", "מה את מרגישה", "איך את מרגישה", "mood")) {
			g.say("אני " + g.progress.moodName());
			return false;
		}

		// ---- undo the last build ----
		if (has(t, "תבטלי", "בטלי את הבנייה", "תהרסי את מה שבנית", "תמחקי את הבנייה", "undo")) {
			int left = History.undo(l);
			g.say(left < 0 ? "אין מה לבטל 🤷‍♀️" : "↩️ ביטלתי! הכל חזר למה שהיה" + (left > 0 ? " (אפשר לבטל עוד " + left + ")" : ""));
			return false;
		}

		// ---- builds (gifts that stay) - only when you ask her to BUILD, so "is there a train?" doesn't build one ----
		boolean build = has(t, "תבני", "לבנות", "תעשי לי", "תכיני לי", "build", "make me");
		Builder.record();
		Boolean b = build ? builds(g, p, l, t) : null;
		var rec = Builder.stopRecord();
		if (b != null) {
			History.push((ServerLevel) g.level(), rec);
			return b;
		}
		return games(g, p, l, t, x);
	}

	private static Boolean builds(GiantEntity g, ServerPlayer p, ServerLevel l, String t) {
		boolean build = true;
		if (has(t, "לונה פארק", "לונה-פארק", "פארק שעשועים", "גלגל ענק", "amusement")) {
			Builder.amusementPark(l, Builder.ahead(l, p.position(), p.getLookAngle(), 20));
			return built(g, p, "🎡 לונה פארק! גלגל ענק, קרוסלה, טרמפולינה (קפוץ עליה!) ומגלשת מים 😆", "בנתה לונה פארק");
		}
		if (has(t, "בית ספר", "כיתה", "school")) {
			Builder.school(l, Builder.ahead(l, p.position(), p.getLookAngle(), 12));
			return built(g, p, "🏫 בית הספר של הענקית! תגיד \"שיעור\" ואני המורה 👩‍🏫", "בנתה בית ספר");
		}
		if (has(t, "הר געש", "וולקנו", "volcano")) {
			g.more.crater = Builder.volcano(l, Builder.ahead(l, p.position(), p.getLookAngle(), 24));
			return built(g, p, "🌋 הר געש! (בלי לבה אמיתית 😉) תגיד \"התפרצות\" 💥", "בנתה הר געש");
		}
		if (has(t, "חללית", "spaceship", "rocket ship")) {
			Builder.spaceship(l, Builder.ahead(l, p.position(), p.getLookAngle(), 8));
			return built(g, p, "🚀 חללית! תגיד \"שיגור לחלל\" ואני אשגר אותך לכוכב לכת 🪐", "בנתה חללית");
		}
		if (has(t, "בית עץ", "בית על עץ", "tree house", "treehouse")) {
			Builder.treeHouse(l, Builder.ahead(l, p.position(), p.getLookAngle(), 8));
			return built(g, p, "🌳 בניתי לך בית עץ! יש סולם למעלה ומגלשת קרח למטה 😆", "בנתה לך בית עץ");
		}
		if (has(t, "טירה", "ארמון", "ממלכה", "castle")) {
			Builder.castle(l, Builder.ahead(l, p.position(), p.getLookAngle(), 16));
			return built(g, p, "🏰 הנה הטירה הורודה שלנו! עם מגדלים, מזרקה, גינה וחדר בשבילך 👑", "בנתה טירה ורודה");
		}
		if (has(t, "אי פרטי", "אי", "island")) {
			Builder.island(l, Builder.ahead(l, p.position(), p.getLookAngle(), 14));
			return built(g, p, "🏝️ אי פרטי רק בשבילנו! עם עצים, חוף ובקתה", "בנתה אי פרטי");
		}
		if (has(t, "קשת בענן", "גשר קשת", "גשר צבעוני", "rainbow")) {
			Builder.rainbow(l, p.position(), p.getLookAngle());
			return built(g, p, "🌈 גשר קשת בענן! תלך עליו עד הצד השני", "בנתה גשר קשת בענן");
		}
		if (has(t, "רכבת הרים", "רכבת", "roller coaster", "coaster")) {
			BlockPos start = Builder.coaster(l, Builder.ahead(l, p.position(), p.getLookAngle(), 16));
			var cart = EntityTypes.MINECART.create(l, EntitySpawnReason.TRIGGERED);
			if (cart != null) {
				cart.snapTo(start.getX() + 0.5, start.getY() + 0.1, start.getZ() + 0.5);
				l.addFreshEntity(cart);
			}
			return built(g, p, "🎢 רכבת הרים! תעלה בסולם לקרון ותיסע - יש מאיצים בדרך 😆", "בנתה רכבת הרים");
		}
		if ((has(t, "פורטל לנת'ר", "פורטל לנתר", "nether portal") || (has(t, "פורטל", "portal") && build))
				&& !has(t, "הרוס", "שבור", "אנד", "end", "ruined")) {
			Builder.portal(l, Builder.ahead(l, p.position(), p.getLookAngle(), 5), p.getDirection());
			return built(g, p, "🔥 פורטל לנת'ר! תיכנס ואני אשמור עליך שם (תגיד \"תשמרי עליי\")", "בנתה פורטל לנת'ר");
		}
		{
			String shape = has(t, "לב", "heart") ? "heart" : has(t, "כוכב", "star") ? "star" : has(t, "סמיילי", "פרצוף", "חיוך", "smile") ? "smile"
					: has(t, "ציור של בית", "בית קטן", "house") ? "house" : null;
			if (shape != null && Builder.picture(l, p.position(), p.getLookAngle(), shape))
				return built(g, p, "🎨 ציירתי לך מבלוקים! תסתכל קדימה 😄", "ציירה לך תמונה מבלוקים");
		}
		return null;
	}

	private static Boolean games(GiantEntity g, ServerPlayer p, ServerLevel l, String t, Extras x) {
		Extras2 m = g.more;
		// ---- her ----
		if (has(t, "תציירי אותי", "ציור שלי", "portrait")) {
			Builder.record();
			Builder.portrait(l, p.position(), p.getLookAngle());
			History.push((ServerLevel) g.level(), Builder.stopRecord());
			g.say("🎨 ציירתי אותך! תסתכל קדימה 😄 (קצת מרובע, אבל זה סגנון 😅)");
			return false;
		}
		if (has(t, "תכיני לי ארוחה", "תבשלי", "ארוחה", "לבשל", "cook")) {
			m.cook();
			g.say("🍳 מבשלת לך משהו טעים... רגע אחד! 👩‍🍳");
			return true;
		}
		if (has(t, "מכתב", "letter")) {
			m.letter(p);
			return false;
		}
		if (has(t, "לכי לישון", "תישני", "תנמנמי", "nap")) {
			m.nap();
			g.say("😴 לילה טוב... אני אחלום עליך 💕 (תכתוב לי משהו כדי להעיר אותי)");
			return false;
		}
		if (has(t, "טלפון", "תבואי מהר", "call you", "phone")) {
			g.dropFromSky();
			return false;
		}
		// ---- world things ----
		if (has(t, "התפרצות", "תתפרץ", "erupt")) {
			if (m.crater == null) { g.say("קודם צריך הר געש! 🌋 (\"תבני לי הר געש\")"); return false; }
			m.erupt();
			g.say("🌋💥 ההר מתפרץ!!! (רק זיקוקים ובועות 😉)");
			return false;
		}
		if (has(t, "שיגור לחלל", "לחלל", "space")) {
			m.launch();
			g.say("🚀 מתכוננים לשיגור לחלל! תחזיק חזק!");
			return true;
		}
		if (has(t, "שיעור", "lesson")) {
			g.say("👩‍🏫 שלום תלמידים! היום יש מבחן קטן - מי שעונה נכון מקבל פרס ✏️");
			x.askTrivia();
			return false;
		}
		// ---- new games ----
		if (has(t, "באולינג", "bowling")) { m.bowling(); return false; }
		if (has(t, "הרצפה היא לבה", "רצפה לבה", "לבה", "floor is lava")) { m.lavaFloor(); return false; }
		if (has(t, "פסלים", "פסלים מוזיקליים", "statues")) { m.statues(); return false; }
		if (has(t, "מטווח", "קשתות", "shooting")) { m.range(); return false; }
		if (has(t, "מבוך", "maze")) { m.maze(); return false; }
		if (has(t, "כדורגל", "football", "soccer")) { m.football(); return false; }
		if (has(t, "נחש מה אני", "תנחשי", "תחשבי על משהו", "guess")) { m.startGuess(); return false; }
		if (has(t, "הענקית אומרת", "שמעון אומר", "simon")) { m.simon(); return false; }
		if (has(t, "טורניר", "tournament")) { m.startTournament(); return false; }
		if (has(t, "צוותים", "קבוצות", "teams")) {
			x.startSnowballs(l, true);
			g.say("🔴🔵 צוותים! חילקתי אתכם לאדומים וכחולים - מלחמת כדורי שלג: איזו קבוצה פוגעת בי יותר?");
			return false;
		}
		// ---- adventures ----
		if (has(t, "מסע לאנד", "לאנד", "לדרקון", "the end", "ender dragon")) {
			if (l.dimension() == net.minecraft.world.level.Level.END) { g.say("אנחנו כבר באנד! 🐉 אני נלחמת בדרקון"); g.orderFight(e -> e instanceof net.minecraft.world.entity.boss.enderdragon.EnderDragon); return false; }
			Places.Found f = Places.find(" סטרונגהולד ", p, g);
			if (f == null || f == Places.NONE) { g.say("לא מצאתי סטרונגהולד קרוב 😕 (צריך להיות בעולם הרגיל)"); return false; }
			m.endTrip = true;
			g.orderTravel(f.pos(), "הסטרונגהולד");
			g.say("🐉 מסע לאנד! לוקחת אותך לסטרונגהולד, אפתח את הפורטל, ונלחם ביחד בדרקון!");
			return true;
		}
		if (has(t, "תפתחי את הפורטל", "פתחי את הפורטל", "open the portal")) { m.openPortalHere(); return false; }
		if (has(t, "פשיטה", "מבצר בנת'ר", "מבצר הנת'ר", "fortress raid")) {
			if (l.dimension() != net.minecraft.world.level.Level.NETHER) { g.say("צריך קודם להיות בנת'ר 🔥 (\"תבני לי פורטל לנת'ר\" וקפוץ פנימה - אני באה איתך)"); return false; }
			Places.Found f = Places.find(" מבצר ", p, g);
			if (f == null || f == Places.NONE) { g.say("לא מצאתי מבצר קרוב 😕"); return false; }
			p.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.FIRE_RESISTANCE, 20 * 600, 0));
			g.orderTravel(f.pos(), "מבצר הנת'ר");
			g.say("🏰🔥 פשיטה על מבצר! נתתי לך עמידות לאש לעשר דקות, ואני שומרת עליך מהבלייזים 💪");
			return true;
		}
		// ---- daily quests ----
		if (has(t, "משימה", "משימות", "quest")) { g.say(m.quest(p)); return false; }
		if (has(t, "סיימתי", "בדקי משימה", "done")) { g.say(m.questCheck(p)); return false; }

		// ---- games ----
		if (has(t, "מירוץ", "תחרות ריצה", "race")) {
			if (x.startRace(l)) g.say("🏁 מירוץ! מי שמגיע ראשון לבלוק הזהב מנצח! מוכן?");
			return false;
		}
		if (has(t, "את תופסת", "תתפסי אותנו", "תתפסי אותי", "את רודפת", "chase")) {
			x.startChase(l);
			g.say("😈 אני התופסת! ברחו ממני - יש לכם 90 שניות!");
			return false;
		}
		if (has(t, "כדורי שלג", "מלחמת שלג", "snowball")) {
			x.startSnowballs(l);
			g.say("❄️ מלחמת כדורי שלג! קיבלתם 64 כדורים - כל פגיעה בי שווה נקודה. גם אני זורקת! 😆");
			return false;
		}
		if (has(t, "תחפשי אותנו", "תחפשי אותי", "את מחפשת", "you seek")) {
			x.startSeek(l);
			g.say("🙈 אני סופרת עד 30 - כולם להתחבא!");
			return false;
		}
		if (has(t, "תופסת", "תפסי אותי", "catch me", "tag")) {
			x.startTag(l);
			g.say("🎯 תופסת! אני בורחת - תנסה לתפוס אותי (תרביץ לי) תוך דקה! 😆");
			return false;
		}
		if (has(t, "טריוויה", "חידון", "שאלות", "trivia", "quiz")) {
			x.askTrivia();
			return false;
		}
		if (has(t, "ציד אוצר", "תחביאי אוצר", "treasure hunt")) {
			if (x.hideTreasure(l)) g.say("🏴‍☠️ החבאתי אוצר! " + x.treasureHint() + " (תגיד \"רמז\" בכל רגע)");
			else g.say("לא מצאתי איפה להחביא 🤷‍♀️");
			return false;
		}
		if (has(t, "רמז", "hint")) {
			String h = x.treasureHint();
			if (h != null) { g.say(h); return false; }
		}
		if (has(t, "בוס", "קרב בוס", "מלך הזומבים", "boss")) {
			if (x.spawnBoss(l)) g.say("👑 מלך הזומבים הגיע!!! בוא נילחם בו ביחד! ⚔️ (אני אתקוף, ואתה תעזור)");
			return true;
		}

		// ---- magic ----
		if (has(t, "שיקוי", "potion")) {
			String kind = has(t, "היעלמות", "שקוף", "בלתי נראה", "invisible") ? "invisible" : has(t, "תעופה", "לעוף", "fly") ? "fly"
					: has(t, "מים", "דג", "לנשום", "water") ? "water" : has(t, "מהירות", "מהיר", "speed") ? "speed"
					: has(t, "ענק", "להגדיל", "big") ? "giant" : has(t, "קטן", "להקטין", "small") ? "tiny" : "random";
			g.say("🧪 בועבועבוע... " + x.potion(kind));
			return true;
		}
		if (has(t, "תעצרי את הזמן", "עצירת זמן", "לעצור את הזמן", "stop time", "freeze")) {
			int n = x.stopTime(l);
			g.say("⏸️ עצרתי את הזמן! " + n + " יצורים קפאו ל-10 שניות ⏳");
			return true;
		}
		if (has(t, "ירח", "לירח", "moon")) {
			x.moonTrip();
			g.say("🌙 טיסה לירח! הופס - עכשיו לילה ואתה עולה עד הכוכבים ✨ (תרחף למטה לאט)");
			return true;
		}
		if (has(t, "מראה", "תאום", "שכפול", "עותק שלי", "mirror", "clone")) {
			if (x.mirror(l)) g.say("🪞 הנה מראה קסומה! יש תאום שעושה כל מה שאתה עושה 😮 (לדקה)");
			return true;
		}

		// ---- fun ----
		if (has(t, "תתעטשי", "עיטוש", "אפצי", "sneeze")) {
			x.sneeze(l);
			g.say("א... א... אפצ'יייייי!!! 🤧💨");
			return false;
		}
		if (has(t, "בועות", "בועה", "bubbles")) {
			x.bubbles();
			g.say("🫧 בועות! אתה מרחף בתוך בועה 😄");
			return false;
		}
		if (has(t, "תדוגי", "דייג", "לדוג", "דגים", "fishing", "fish")) {
			g.say(x.fish());
			return true;
		}
		if (has(t, "יום הולדת", "יומולדת", "birthday")) {
			x.birthday(l);
			g.say("🎂🎉 יום הולדת שמח!!! הנה עוגה, מתנות וזיקוקים - ואני שרה לך! 💕 [song:1]");
			return false;
		}
		if (has(t, "קריוקי", "karaoke")) {
			int n = has(t, "ערש", "לילה") ? 3 : has(t, "עוגי") ? 2 : 1;
			x.karaoke(n);
			g.orderDance(20 * 25);
			g.say("🎤 קריוקי! המילים מופיעות על המסך - תשיר איתי (V לפתוח מיקרופון) [song:" + n + "]");
			return false;
		}
		if (has(t, "סלפי", "תמונה", "תצלמי", "selfie", "photo")) {
			x.selfie();
			g.say("📸 צ'יז!!! 😁 (התמונה נשמרת בתיקיית screenshots) [selfie:1]");
			return false;
		}
		String pet = has(t, "חתול ענק", "חתול שלך", "מיצי") ? "bigcat" : has(t, "חתול", "חתלתול", "cat") ? "cat"
				: has(t, "זאב", "כלב", "wolf", "dog") ? "wolf" : has(t, "תוכי", "parrot") ? "parrot" : has(t, "סוס", "horse") ? "horse"
				: has(t, "דרקון", "dragon") ? "dragon" : null;
		if (pet != null && has(t, "תאלפי", "לאלף", "חיית מחמד", "תביאי לי", "אני רוצה", "pet", "tame", "give me")) {
			g.say(x.pet(l, pet));
			return true;
		}
		return null;
	}

	private static boolean built(GiantEntity g, ServerPlayer p, String line, String diary) {
		g.swingNow();
		g.say(line);
		g.progressEvent(p, "הענקית " + diary, 8, "builds");
		return true;
	}

	private static void give(ServerPlayer p, net.minecraft.world.item.ItemStack s) {
		if (!p.getInventory().add(s)) p.spawnAtLocation((ServerLevel) p.level(), s);
	}

	/** Teleporting to her, the little sister, and her kindergarten. */
	private static Boolean sister(GiantEntity g, ServerPlayer p, ServerLevel l, String t) {
		if (has(t, "שגרי אותי אלייך", "תשגרי אותי אלייך", "תשגרי אותי אליך", "שגרי אותי אליך", "אני רוצה להגיע אלייך", "tp me", "teleport me")) {
			GiantFriendMod.tpTo(p, false);
			return false;
		}
		if (has(t, "שגרי אותי לאחות", "תשגרי אותי לאחות", "אני רוצה להגיע לאחות")) {
			GiantFriendMod.tpTo(p, true);
			return false;
		}
		GiantEntity s = l.getEntities(GiantFriendMod.GIANT, e -> e.isSister() && e.distanceTo(p) < 200).stream().findFirst().orElse(null);
		if (s != null && s.play == null) s.play = new SisterPlay(s);
		if (s != null && s.play.answer(p, t)) return false; // the answer to her riddle
		if (s != null && has(t, "לגן") && has(t, "שגרי", "תשגרי", "שלחי", "תשלחי")) { s.play.sendToGarden(p); return false; }
		boolean garden = has(t, "גן ילדים", "גן לאחות", "kindergarten");
		if (!garden && !has(t, "אחות", "sister")) return null;
		if (s != null && !garden) {
			if (!s.play.command(l, p, t)) {
				if (s.distanceTo(p) > 12) s.teleportToBoss();
				s.say("🩵 אני כאן! מה נשחק? (תלחץ G ← לשונית אחות, יש שם הכל)");
				s.play.start(SisterPlay.Act.HUG);
			}
			return false;
		}
		// the big sister quickly builds a kindergarten, and the little one comes with baby animals
		BlockPos c = Builder.ahead(l, p.position(), p.getLookAngle(), 16);
		Builder.record();
		Builder.kindergarten(l, c);
		History.push((ServerLevel) g.level(), Builder.stopRecord());
		if (l.getEntitiesOfClass(net.minecraft.world.entity.AgeableMob.class, p.getBoundingBox().inflate(64), e -> e.entityTags().contains(SisterPlay.KID)).size() < 6)
			SisterPlay.spawnKids(l, c);
		if (s == null) {
			s = GiantFriendMod.GIANT.create(l, EntitySpawnReason.TRIGGERED);
			if (s != null) {
				s.makeSister();
				l.addFreshEntity(s);
			}
		}
		if (s != null) {
			s.snapTo(c.getX() + 0.5, c.getY() + 1, c.getZ() + 0.5);
			s.play = new SisterPlay(s);
			s.garden = c;
			s.say("🩵 יש! גן ילדים! בוא נשחק - אני והחיות הקטנות רוצים לרקוד איתך! 💃");
		}
		g.swingNow();
		g.say("🏫 בניתי מהר גן ילדים בשביל האחות הקטנה! יש מגלשה, נדנדות, ארגז חול, טרמפולינה ובית בובות 💕");
		g.progressEvent(p, "הענקית בנתה גן ילדים לאחות הקטנה", 8, "builds");
		return false;
	}

	/** Doctor game: she gets sick and you go inside her body to fix it. */
	static Boolean doctor(GiantEntity g, ServerPlayer p, ServerLevel l, String t) {
		if (g.trip != null) {
			if (has(t, "תוציאי אותי", "תוציאי", "אני רוצה לצאת", "להוציא אותי", "get me out")) g.trip.finish(l, false);
			else g.say("אני לא יכולה עכשיו - אתה בתוך הגוף שלי! 😅 תשבור את החיידקים הירוקים "
					+ BodyTrip.in(BodyTrip.ROOMS[BodyTrip.ILLNESSES[g.trip.illness].room()]) + " (או \"תוציאי אותי\")");
			return false;
		}
		if (!has(t, "את חולה", "תהיי חולה", "מחלה", "משחק רופא", "רופא", "דוקטור", "להיכנס לגוף", "לגוף שלך", "sick", "doctor")) return null;
		if (!g.isSister() && has(t, "אחות", "sister")) { // her little sister is the sick one
			GiantEntity s = l.getEntities(GiantFriendMod.GIANT, e -> e.isSister() && e.distanceTo(p) < 200).stream().findFirst().orElse(null);
			if (s == null) { g.say("אין פה אחות קטנה... תכתוב \"תקראי לאחות קטנה\""); return false; }
			s.setBoss(p);
			g = s;
			if (g.trip != null) return false;
		}
		int ill = has(t, "גרון") ? 0 : has(t, "שיעול", "משתעלת", "ריאות") ? 1 : has(t, "לב") ? 2 : has(t, "בטן") ? 3 : has(t, "ראש", "מוח") ? 4 : -1;
		BodyTrip.start(g, p, ill);
		return false;
	}
}
