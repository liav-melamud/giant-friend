package com.liav.giant;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

import net.minecraft.server.level.ServerPlayer;

/**
 * Small talk: she answers EVERY message, even when it isn't an order.
 * She also remembers the last question she asked you, so "כן" / "לא" get a real answer.
 */
final class Conversation {
	private Conversation() {}

	/** The question she is waiting for you to answer. */
	enum Ask { NONE, PLAY_AGAIN, FEELING, COME_BACK }

	static boolean yes(String t) {
		return has(t, "כן", "בטח", "ברור", "בסדר", "אוקיי", "אוקי", "סבבה", "מסכים", "yes", "yeah", "ok", "okay", "sure");
	}

	/**
	 * Is the whole message a "no" to what she asked? "לא", "לא תודה", "לא רוצה לשחק" - yes.
	 * "אני רוצה חיים, לא בלוקים" - no, that "לא" is about something else.
	 * topic = more words that belong to her question.
	 */
	static boolean no(String t, String... topic) {
		Set<String> about = new HashSet<>(ABOUT_NO);
		for (String s : topic) about.addAll(words(s));
		List<String> w = words(t.replace("אין מצב", "לא"));
		w.removeIf(FILLER::contains);
		if (w.isEmpty() || !NO_WORDS.contains(w.get(0))) return false;
		return about.containsAll(w);
	}

	private static final Set<String> NO_WORDS = Set.of("לא", "no", "nope", "never", "ביטול");
	private static final Set<String> FILLER = Set.of("ענקית", "ענק", "giant", "אבל", "אז", "נו", "אני", "ממש", "עכשיו", "תודה", "וואלה", "אוף",
			"i", "thanks", "thank", "you", "now");
	private static final Set<String> ABOUT_NO = Set.of("לא", "no", "nope", "never", "ביטול", "רוצה", "בא", "לי", "מסכים", "מסכימה", "בסדר", "טוב",
			"מעוניין", "לשחק", "משחק", "איתך", "את", "זה", "בזה", "כזה", "יודע", "כרגע", "יותר", "בכלל", "סליחה", "אוהב", "אותך",
			"want", "to", "play", "it", "that", "dont", "do", "not", "way");

	private static List<String> words(String s) {
		List<String> out = new ArrayList<>();
		for (String w : s.split("[^\\p{L}\\p{N}']+")) if (!w.isEmpty()) out.add(w);
		return out;
	}

	/** Answers what she just asked. Returns false if this message isn't an answer to it. */
	static boolean answerPending(GiantEntity g, String t) {
		Conversation.Ask ask = g.ask();
		if (ask == Ask.NONE) return false;
		boolean y = yes(t) && !no(t), n = no(t);
		switch (ask) {
			case PLAY_AGAIN -> {
				if (y) {
					g.setAsk(Ask.NONE);
					g.say("יששש!! 🥳 " + idea());
					return true;
				}
				if (n) {
					g.setAsk(Ask.NONE);
					if (g.warnBeforeKidnap()) return true; // second "no" - she takes you again
					g.setAsk(Ask.PLAY_AGAIN);
					g.say(pick("לא?! 😤 תיזהר... עוד \"לא\" אחד ואני חוטפת אותך שוב! אז... תשחק איתי?",
							"לא??? 😭 אחרי כל מה שעשיתי בשבילך? עוד \"לא\" ואתה חוזר לכלוב! נו, תשחק איתי?"));
					return true;
				}
			}
			case FEELING -> {
				if (has(t, "רע", "עצוב", "לא טוב", "ככה ככה", "משעמם", "bad", "sad")) {
					g.setAsk(Ask.NONE);
					g.say("אוי 🥺 בוא אליי... תגיד \"תחבקי אותי\" ואני אתן לך חיבוק ענק 🤗");
					return true;
				}
				if (has(t, "טוב", "מצוין", "מעולה", "סבבה", "אחלה", "בסדר", "good", "great", "fine")) {
					g.setAsk(Ask.NONE);
					g.say("יאיי! 😄 אז בוא נעשה משהו כיף! " + idea());
					return true;
				}
			}
			case COME_BACK -> {
				if (y || has(t, "תחזרי", "חזרי", "בואי", "סליחה", "מתגעגע", "come back")) {
					g.setAsk(Ask.NONE);
					g.orderFollow();
					g.say("חזרתי!! 🏃‍♀️💕 ידעתי שתתגעגע");
					return true;
				}
				if (n) {
					g.setAsk(Ask.NONE);
					g.say("😢 טוב... אני אשב פה לבד. תקרא לי כשתרצה");
					return true;
				}
			}
			default -> {}
		}
		g.setAsk(Ask.NONE); // you talked about something else - forget the question
		return false;
	}

	/** Answers anything that wasn't an order. Returns false when she doesn't understand it (then her brain can try). */
	static boolean reply(GiantEntity g, ServerPlayer player, String t, String raw) {
		String name = player.getName().getString();
		if (has(t, "לכי", "תלכי", "לכי מפה", "תעופי", "עופי", "תסתלקי", "תעזבי אותי", "עזבי אותי", "אל תתקרבי", "go away", "leave me", "get lost")) {
			g.goAway();
			g.setAsk(Ask.COME_BACK);
			g.say(pick("😢 טוב... אני הולכת. אבל תקרא לי כשתתגעגע, כן?",
					"אתה מגרש אותי?! 😭 בסדר... אני הולכת לשבת שם לבד. תגיד \"בואי\" כשתרצה"));
			return true;
		}
		if (has(t, "טיפשה", "מטומטמת", "דבילית", "מכוערת", "שונא אותך", "שונאת", "רעה", "מפגרת", "סתומה", "stupid", "ugly", "hate you", "dumb")) {
			g.say(pick("😭 למה אתה אומר לי את זה? אני כל כך אוהבת אותך...",
					"זה לא יפה! 😤 תגיד סליחה... אחרת אני אשב עליך!",
					"איי, זה כואב לי בלב 💔 אני רק רוצה להיות החברה שלך"));
			return true;
		}
		if (has(t, "יפה", "חמודה", "מתוקה", "מגניבה", "הכי טובה", "מדהימה", "אהובה", "cute", "beautiful", "pretty", "cool", "awesome")) {
			g.say(pick("🥰 אוי, אתה גורם לי להסמיק!", "אתה יותר חמוד! 💕", "תודההה 😊 גם אתה הכי טוב בעולם"));
			return true;
		}
		if (has(t, "מה שלומך", "מה נשמע", "מה קורה", "מה המצב", "איך את", "how are you", "what's up", "whats up")) {
			g.setAsk(Ask.FEELING);
			g.say("אני " + g.progress.moodName() + " - ובעיקר שמחה שאתה פה! ואתה? איך אתה מרגיש?");
			return true;
		}
		if (has(t, "איך קוראים לך", "מה השם שלך", "מה שמך", "מי את", "what's your name", "who are you")) {
			g.say("אני הענקית! 💕 החברה הכי גדולה שלך בעולם (ממש, אני בגובה 20 בלוקים 😂)");
			return true;
		}
		if (has(t, "בת כמה", "כמה את בת", "how old")) {
			g.say("סוד! 🤫 אבל אני יודעת שאני גבוהה פי 10 ממך 😎");
			return true;
		}
		if (has(t, "מה את אוהבת", "מה את הכי אוהבת", "what do you like")) {
			g.say("אני אוהבת עוגיות 🍪, פרחים 🌹, לסחוב אותך 🤲... ואותך הכי הרבה 💕");
			return true;
		}
		if (has(t, "רעבה", "רעב", "אוכל", "hungry")) {
			g.say("קצת רעבה... 🤤 תביא לי עוגייה? (קליק ימני עליי עם אוכל ביד)");
			return true;
		}
		if (has(t, "עייפה", "עייף", "לישון", "לילה טוב", "good night", "sleep")) {
			g.say(pick("לילה טוב " + name + " 😴💤 חלומות על ענקיות!", "גם אני קצת עייפה... 🥱 אבל אני אשמור עליך בזמן שאתה ישן"));
			return true;
		}
		if (has(t, "ביי", "להתראות", "יאללה ביי", "bye", "see you", "cya")) {
			g.say(pick("ביי! 👋 תחזור מהר, אני אתגעגע 🥺", "להתראות! 💕 אל תשכח אותי!"));
			return true;
		}
		if (has(t, "בוקר טוב", "good morning")) {
			g.say("בוקר טוב! ☀️ מה עושים היום?");
			return true;
		}
		if (has(t, "חחח", "חח", "haha", "lol", "😂", "🤣")) {
			g.say(pick("חחחחח 😂", "למה אתה צוחק? 😜", "חחח אתה מצחיק 🤭"));
			return true;
		}
		if (has(t, "סליחה", "sorry")) {
			g.say("סלחתי 💕 אני לא יכולה לכעוס עליך הרבה זמן");
			return true;
		}
		if (has(t, "מה את עושה", "מה את עושה עכשיו", "what are you doing")) {
			g.say(switch (g.mode()) {
				case FIGHT, FIGHT_PLAYER -> "נלחמת! 💥";
				case MINE -> "חוצבת בשבילך ⛏️";
				case TRAVEL -> "לוקחת אותך למקום מגניב 🚶‍♀️";
				case HOLD, CARRY, WISH -> "מחזיקה אותך 🤲 הכי כיף לי";
				case RIDE -> "אתה שולט בי! 🎮";
				default -> "מסתכלת עליך 👀 ומחכה שנשחק";
			});
			return true;
		}
		if (has(t, "איפה את", "where are you")) {
			int d = (int) g.distanceTo(player);
			g.say(d < 25 ? "ממש פה לידך! 👋 תסתכל למעלה 😄" : "אני " + d + " בלוקים ממך! תגיד \"בואי\" ואני רצה אלייך 🏃‍♀️");
			return true;
		}
		if (has(t, "למה", "why")) {
			g.say(pick("ככה! 😜 כי אני ענקית", "כי אני אוהבת אותך 💕 זה למה", "שאלה טובה 🤔 אין לי מושג!"));
			return true;
		}
		if (has(t, "אוהב", "אוהבת", "love")) {
			g.say(pick("גם אני אוהבת אותך!! 💕💕", "אני אוהבת אותך הכי בעולם! 🥰"));
			return true;
		}
		if (has(t, "תודה", "thank")) {
			g.say(pick("בכיף! 🥰", "תמיד בשבילך 💕"));
			return true;
		}
		if (yes(t) && !no(t)) {
			g.say("יופי! 😄 " + idea());
			return true;
		}
		if (no(t)) {
			g.say("לא למה? 🤔 לא שאלתי אותך כלום עכשיו... תגיד לי מה לא, או תכתוב \"עצרי\"");
			return true;
		}
		return false;
	}

	/** When even her brain has no idea. */
	static void notUnderstood(GiantEntity g, String raw) {
		if (raw.trim().endsWith("?")) {
			g.say(pick("שאלה טובה! 🤔 אני רק ענקית, אני לא יודעת הכל 😅", "הממ... 🤔 אין לי מושג! אבל בוא נשחק במקום?"));
			return;
		}
		String quoted = raw.trim().length() > 30 ? raw.trim().substring(0, 30) + "..." : raw.trim();
		g.say(pick("\"" + quoted + "\"? 🤔 לא הבנתי... תכתוב \"עזרה\" ואני אגיד לך מה אני יודעת",
				"הממ, לא הבנתי מה זה \"" + quoted + "\" 😅 נסה: תרימי אותי · תיקחי אותי לכפר · אני רוצה לשלוט בך",
				"אני ענקית, לא חכמה כל כך 😂 לא הבנתי. כתוב \"עזרה\""));
	}


	static String idea() {
		return pick("רוצה שאקח אותך לכפר? תגיד \"תיקחי אותי לכפר\" 🏘️",
				"רוצה לשלוט בי? תגיד \"אני רוצה לשלוט בך\" 🎮",
				"בוא אזרוק אותך לשמיים! \"תזרקי אותי\" 🚀",
				"בוא נעשה קרב! \"תילחמי בי\" ⚔️",
				"תעלה לי על הראש: \"תסחבי אותי על הראש\" 🥰",
				"בוא נמצא עיר עתיקה! \"תיקחי אותי לעיר עתיקה\" 🏛️",
				"אני ארקוד לך! \"תרקדי\" 💃");
	}

	private static String pick(String... options) {
		return options[ThreadLocalRandom.current().nextInt(options.length)];
	}

	/** Matches a word at the start of a word (Hebrew prefixes ו ש ה ב ל מ כ allowed), so "לכי" doesn't match "הולכים". */
	static boolean has(String t, String... words) {
		for (String w : words) {
			int i = -1;
			while ((i = t.indexOf(w, i + 1)) >= 0) {
				boolean start = i == 0 || !Character.isLetterOrDigit(t.charAt(i - 1))
						|| ("ושהבלמכ".indexOf(t.charAt(i - 1)) >= 0 && (i == 1 || !Character.isLetterOrDigit(t.charAt(i - 2))));
				boolean end = i + w.length() >= t.length() || !Character.isLetterOrDigit(t.charAt(i + w.length()))
						|| w.length() >= 3 || !Character.isLetter(w.charAt(w.length() - 1));
				if (start && end) return true;
			}
		}
		return false;
	}
}
