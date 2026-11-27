package com.liav.giant;

import java.util.concurrent.ThreadLocalRandom;

/**
 * While she keeps you in the cage you MUST play with her: riddles, guess-the-number, rock-paper-scissors
 * and "say something nice". After enough games she gets tired and falls asleep - your only chance to escape.
 */
final class CageGames {
	enum Kind { RIDDLE, GUESS, RPS, NICE }

	static final int START_NEEDED = 3, MAX_NEEDED = 6;
	static final int ANSWER_TICKS = 45 * 20, PAUSE_TICKS = 8 * 20;

	Kind kind;            // null = no game right now
	String answer;        // riddle answer shown when you're wrong
	String[] accepted;    // riddle answers that count as right
	int secret, tries;    // guess-the-number
	long askedAt, nextGameAt;
	int played, needed = START_NEEDED;
	private int lastRiddle = -1;

	private static final String[][] RIDDLES = {
			{"איזו מפלצת ירוקה עושה סססס... ואז בום? 💥", "קריפר", "קריפר", "creeper"},
			{"איזה בלוק מתפוצץ כשמדליקים אותו? 🧨", "TNT", "tnt", "טי אן טי", "דינמיט"},
			{"איזו חיה במיינקראפט נותנת חלב? 🥛", "פרה", "פרה", "פרות", "cow"},
			{"מה לבן ונופל מהשמיים בחורף? ❄️", "שלג", "שלג", "snow"},
			{"כמה רגליים יש לעכביש? 🕷️", "8", "8", "שמונה"},
			{"מה אני הכי אוהבת לאכול? 🤔", "עוגיות", "עוגי", "cookie"},
			{"מה צריך לבנות כדי להגיע לנת'ר? 🔥", "פורטל", "פורטל", "portal", "שער"},
			{"למי יש ידיים אבל אין אצבעות, והוא מראה מה השעה? ⏰", "שעון", "שעון", "clock"},
			{"איזה מפלצת לבנה עשויה מעצמות ויורה חצים? 🏹", "שלד", "שלד", "skeleton"},
			{"מה גדל על עצים, אדום, ואפשר לאכול אותו? 🍎", "תפוח", "תפוח", "apple"},
			{"מי הכי גבוהה בעולם המשחק הזה? 😏", "אני! הענקית!", "ענקית", "את", "giant", "אותך"},
			{"מה צריך כדי לחצוב יהלומים? ⛏️", "מכוש ברזל (או יותר טוב)", "מכוש", "pickaxe", "ברזל"},
	};

	/** Starts a new game and returns her line. */
	String start(long now) {
		ThreadLocalRandom r = ThreadLocalRandom.current();
		kind = Kind.values()[r.nextInt(Kind.values().length)];
		askedAt = now;
		tries = 0;
		return switch (kind) {
			case RIDDLE -> {
				int i;
				do i = r.nextInt(RIDDLES.length); while (i == lastRiddle);
				lastRiddle = i;
				String[] q = RIDDLES[i];
				answer = q[1];
				accepted = java.util.Arrays.copyOfRange(q, 2, q.length);
				yield "🎲 משחק! חידה: " + q[0];
			}
			case GUESS -> {
				secret = 1 + r.nextInt(10);
				yield "🎲 משחק! חשבתי על מספר מ-1 עד 10. נחש! (יש לך 3 ניסיונות)";
			}
			case RPS -> "🎲 משחק! אבן, נייר או מספריים? ✊✋✌️ תכתוב מה אתה בוחר!";
			case NICE -> "🎲 משחק! תגיד לי משהו יפה עליי 🥺💕";
		};
	}

	/** Your chat while a game is on. Returns her answer, or null if it wasn't an answer. Sets kind=null when the game is over. */
	String answer(String t, long now) {
		if (kind == null) return null;
		ThreadLocalRandom r = ThreadLocalRandom.current();
		switch (kind) {
			case RIDDLE -> {
				for (String a : accepted)
					if (t.contains(a)) return won(now, "נכון!!! 🎉 אתה כל כך חכם!");
				return won(now, "לא! 😜 התשובה היא: " + answer + ". אבל שיחקת יפה!");
			}
			case GUESS -> {
				java.util.regex.Matcher m = java.util.regex.Pattern.compile("(\\d+)").matcher(t);
				int g = m.find() ? Integer.parseInt(m.group(1)) : numberWord(t);
				if (g <= 0) return "תכתוב מספר מ-1 עד 10! 🔢";
				tries++;
				if (g == secret) return won(now, "כן!!! זה " + secret + "! 🎉 ניחשת!");
				if (tries >= 3) return won(now, "אוף, נגמרו הניסיונות 😜 זה היה " + secret + "!");
				return (g < secret ? "יותר גבוה! ⬆️" : "יותר נמוך! ⬇️") + " (עוד " + (3 - tries) + " ניסיונות)";
			}
			case RPS -> {
				int you = Conversation.has(t, "אבן", "rock") ? 0 : Conversation.has(t, "נייר", "paper") ? 1
						: Conversation.has(t, "מספריים", "scissors") ? 2 : -1;
				if (you < 0) return "אבן, נייר או מספריים? ✊✋✌️";
				int me = r.nextInt(3);
				String[] n = {"אבן ✊", "נייר ✋", "מספריים ✌️"};
				String res = you == me ? "תיקו! 😮" : (you - me + 3) % 3 == 1 ? "ניצחת! 😭 טוב, כל הכבוד" : "ניצחתי!!! 😎";
				return won(now, "אני בחרתי " + n[me] + " - " + res);
			}
			case NICE -> {
				if (t.trim().split("\\s+").length < 2 && t.trim().length() < 4) return "רק זה? 🥺 תגיד עוד משהו יפה!";
				return won(now, "אוווו 🥰🥰 אתה הכי מתוק בעולם!");
			}
		}
		return null;
	}

	private String won(long now, String line) {
		kind = null;
		played++;
		nextGameAt = now + PAUSE_TICKS;
		String progress = played >= needed ? " ... 🥱 אני כל כך עייפה..." : " (שיחקנו " + played + " מתוך " + needed + ")";
		return line + progress;
	}

	/** You didn't play: she gets cross and you need one more game. */
	String refused(long now) {
		kind = null;
		needed = Math.min(MAX_NEEDED, needed + 1);
		nextGameAt = now + PAUSE_TICKS / 2;
		return "😤 אתה חייב לשחק איתי! עכשיו עונש: עוד משחק אחד. (צריך " + needed + " משחקים)";
	}

	boolean tired() { return played >= needed; }

	void reset() {
		kind = null;
		played = 0;
		needed = START_NEEDED;
	}

	private static int numberWord(String t) {
		String[] w = {"אחת", "שתיים", "שלוש", "ארבע", "חמש", "שש", "שבע", "שמונה", "תשע", "עשר"};
		for (int i = w.length - 1; i >= 0; i--) if (Conversation.has(t, w[i])) return i + 1;
		return -1;
	}
}
