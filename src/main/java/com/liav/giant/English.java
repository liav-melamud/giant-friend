package com.liav.giant;

import java.util.Locale;

/** English chat commands: turned into the Hebrew command she knows. (She still answers in Hebrew.) */
final class English {
	// the more specific phrase must come before the shorter one
	private static final String[][] WORDS = {
			{"let me out", "תני לי לצאת"}, {"get me out", "תוציאי אותי"}, {"pick me up", "תרימי אותי"}, {"put me down", "תורידי אותי"},
			{"follow me", "בואי אחריי"}, {"stop", "תעצרי"}, {"stay", "תישארי פה"}, {"come here", "בואי אליי"}, {"fight", "תילחמי בשבילי"},
			{"dance", "תרקדי"}, {"jump", "תקפצי"}, {"sing", "תשירי"}, {"go to sleep", "לכי לישון"},
			{"take me to a village", "תיקחי אותי לכפר"}, {"take me home", "תיקחי אותי הביתה"},
			{"amusement park", "תבני לונה פארק"}, {"theme park", "תבני לונה פארק"}, {"roller coaster", "תבני רכבת הרים"},
			{"ferris wheel", "תבני גלגל ענק"}, {"carousel", "תבני קרוסלה"}, {"park blocks", "תני לי את בלוקי הפארק"},
			{"small kindergarten", "תבני גן ילדים קטן"}, {"kindergarten", "תבני גן ילדים"}, {"castle", "תבני לי טירה"},
			{"tree house", "תבני לי בית עץ"}, {"hospital", "תבני בית חולים"}, {"submarine", "תבני צוללת"}, {"candy land", "ארץ הממתקים"},
			{"dinosaurs", "מכונת זמן לדינוזאורים"}, {"future", "מכונת זמן לעתיד"}, {"sky castle", "מבצר בעננים"}, {"undo", "תבטלי"},
			{"sister is sick", "אחות את חולה"}, {"you are sick", "את חולה"}, {"play doctor", "את חולה"},
			{"call your sister", "תקראי לאחות קטנה"}, {"sister dance", "אחות תרקדי"}, {"sister tag", "אחות תופסת"},
			{"sister hide", "אחות מחבואים"}, {"sister hug", "אחות חיבוק"}, {"sister joke", "אחות בדיחה"}, {"sister gift", "אחות מתנה"},
			{"sister birthday", "יום הולדת לאחות"}, {"feed the animals", "להאכיל את החיות"}, {"animal school", "בית ספר לחיות"},
			{"egg hunt", "ביצי הפתעה"}, {"talent show", "תחרות כישרונות"}, {"king of the hill", "מלך ההר"},
			{"giant dog", "כלב ענק"}, {"write me a poem", "תכתבי לי שיר"}, {"enter your dream", "בוא ניכנס לתוך החלום"}, {"wake up", "תתעוררי"},
			{"mood weather", "מזג אוויר של רגשות"}, {"bowling", "באולינג"}, {"soccer", "כדורגל"}, {"football", "כדורגל"},
			{"shooting range", "מטווח"}, {"floor is lava", "הרצפה היא לבה"}, {"teleport me to you", "תשגרי אותי אלייך"},
			{"fast ride", "מהירות רכבת מהירה"}, {"slow ride", "מהירות רכבת איטית"}, {"turbo ride", "מהירות רכבת טורבו"}, {"normal ride", "מהירות רכבת רגילה"},
			{"manual", "ספר הוראות"}, {"yes", "כן"}, {"no", "לא"}};

	static String translate(String raw) {
		for (int i = 0; i < raw.length(); i++) if (Character.UnicodeScript.of(raw.charAt(i)) == Character.UnicodeScript.HEBREW) return raw;
		String t = " " + raw.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9']+", " ").trim() + " ";
		for (String[] w : WORDS) {
			// "yes"/"no"/"stop" only when that is the whole message; longer phrases anywhere in it
			boolean whole = w[0].equals("yes") || w[0].equals("no") || w[0].equals("stop") || w[0].equals("stay") || w[0].equals("future");
			if (whole ? t.equals(" " + w[0] + " ") : t.contains(" " + w[0] + " ")) return w[1];
		}
		return raw;
	}
}
