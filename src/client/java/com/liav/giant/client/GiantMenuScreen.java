package com.liav.giant.client;

import java.util.List;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * The giant's menu (press G): every order as a button. A button just writes the order in the chat for you,
 * so it works exactly like typing it.
 */
public class GiantMenuScreen extends Screen {
	private record Tab(String name, List<String[]> buttons) {}

	// {button label, chat text}
	private static final List<Tab> TABS = List.of(
			new Tab("⭐ רגיל", List.of(
					b("👣 בואי אחריי", "תעקבי אחריי"), b("✋ עצרי", "עצרי"), b("🌀 תשתגרי אליי", "תשתגרי אליי"),
					b("📞 טלפון (מכל מקום)", "טלפון"), b("🛡️ תשמרי עליי", "תשמרי עליי"), b("🤲 תרימי אותי", "תרימי אותי"),
					b("🤗 תחבקי אותי", "תחבקי אותי"), b("🦜 על הכתף שלך", "תשימי אותי על הכתף"), b("🧍 על הראש שלך", "תעלי אותי על הראש"),
					b("🎮 אני שולט בך", "אני רוצה לשלוט בך"), b("⬇️ תורידי אותי", "תורידי אותי"), b("🩹 תרפאי אותי", "תרפאי אותי"),
					b("🆘 אני תקוע", "הצילו אני תקוע"), b("⚔️ תהרגי מפלצות", "תהרגי מפלצות"), b("🎁 חרב חדות 255", "תביאי לי חרב עם חדות 255"),
					b("🛡️ שריון הגנה 255", "תביאי לי שריון עם הגנה 255"), b("💎 64 יהלומים", "תביאי לי 64 יהלומים"), b("❓ עזרה", "עזרה"))),
			new Tab("📏 גודל", List.of(
					b("🔼 היא: תגדלי", "תגדלי"), b("🔽 היא: תקטני", "תקטני"), b("🧑 היא: בגודל שלי", "בגודל שלי"),
					b("👩 היא: רגילה (10)", "בגודל רגיל"), b("🏔️ היא: הכי גדולה (100)", "הכי גדולה"), b("🐭 היא: 0.1", "גודל 0.1"),
					b("⬆️ אני: תגדילי אותי", "תגדילי אותי"), b("⬇️ אני: תקטיני אותי", "תקטיני אותי"), b("🙂 אני: גודל רגיל", "תחזירי אותי לגודל רגיל"),
					b("⬆️ אני: גודל 10", "תעשי אותי בגודל 10"), b("⬆️ אני: גודל 50", "תעשי אותי בגודל 50"), b("⬇️ אני: גודל 0.1", "תעשי אותי בגודל 0.1"))),
			new Tab("🔄 החלפה", List.of(
					b("🔄 נתחלף (גם סקינים)", "בוא נתחלף"), b("🔄 נתחלף בלי סקינים", "בוא נתחלף בלי סקינים"), b("↩️ נחזור לרגיל", "נחזור לרגיל"),
					b("🤲 אני ארים אותך", "אני ארים אותך"), b("⬇️ אני אוריד אותך", "אני אוריד אותך"), b("🚀 אני אזרוק אותך", "אני אזרוק אותך"),
					b("🧗 תטפסי על הראש שלי", "תטפסי על הראש שלי"), b("🦜 על הכתף שלי", "על הכתף שלי"), b("👖 לכיס שלי", "אכניס אותך לכיס"))),
			new Tab("🐭 קטנה", List.of(
					b("🧚 תהיי פיה", "תהיי פיה"), b("🛬 תנחתי", "תנחתי"), b("🙈 מחבואים", "מחבואים"),
					b("🔥 איפה את? (חם/קר)", "איפה את"), b("🤭 לדגדג", "אני אדגדג אותך"), b("🌀 לסובב", "אני אסובב אותך"),
					b("🍪 להאכיל", "אני אאכיל אותך"), b("🤲 להרים אותה", "אני ארים אותך"), b("🚀 לזרוק אותה", "אני אזרוק אותך"))),
			new Tab("🏔️ ענקית", List.of(
					b("☁️ לעננים", "תרימי אותי לעננים"), b("🚀 שגרי אותי כמו טיל", "תשגרי אותי כמו טיל"), b("💥 טילים על מפלצות", "תירי טילים על המפלצות"),
					b("⚡ ברקים על מפלצות", "ברקים על המפלצות"), b("🦖 תשאגי", "תשאגי"), b("🦶 רעידת אדמה", "רעידת אדמה"),
					b("🎆 זיקוקים", "זיקוקים"), b("💪 כוחות על לי", "תני לי כוחות על"), b("🍪 גשם עוגיות", "גשם של עוגיות"),
					b("💎 גשם יהלומים", "גשם של יהלומים"), b("☁️ ענן לשבת", "תעשי לי ענן לשבת"), b("☀️ שמש", "תעשי שמש"),
					b("🌧️ גשם", "תעשי גשם"), b("⛈️ סערה", "סערה"), b("🌙 לילה", "תעשי לילה"), b("💪 כל היכולות", "יכולות"))),
			new Tab("🎮 משחקים", List.of(
					b("🏁 מירוץ", "מירוץ"), b("🎯 תופסת", "תופסת"), b("🧠 טריוויה", "טריוויה"),
					b("🤔 נחש מה אני", "נחש מה אני"), b("🏴‍☠️ ציד אוצר", "ציד אוצר"), b("🗺️ רמז", "רמז"),
					b("🎳 באולינג", "באולינג"), b("🔥 הרצפה היא לבה", "הרצפה היא לבה"), b("🎵 פסלים מוזיקליים", "פסלים מוזיקליים"),
					b("🏹 מטווח", "מטווח"), b("🧩 מבוך", "מבוך"), b("⚽ כדורגל", "כדורגל"),
					b("👑 קרב בוס", "קרב בוס"), b("⚔️ תילחמי בי", "תילחמי בי"), b("🙈 מחבואים", "מחבואים"), b("🎲 משעמם לי", "משעמם"))),
			new Tab("👫 חברים", List.of(
					b("🏆 טורניר", "טורניר"), b("🔴🔵 צוותים", "צוותים"), b("🗣️ הענקית אומרת", "הענקית אומרת"),
					b("😈 היא התופסת", "את תופסת"), b("❄️ מלחמת כדורי שלג", "מלחמת כדורי שלג"), b("🙈 היא מחפשת אותנו", "תחפשי אותנו"),
					b("🥇 טבלת חברים", "טבלה"), b("⭐ הרמה שלי", "רמת חברות"), b("🏆 ההישגים שלי", "הישגים"))),
			new Tab("🏗️ בנייה", List.of(
					b("🌳 בית עץ", "תבני לי בית עץ"), b("🏰 טירה", "תבני לי טירה"), b("🏝️ אי פרטי", "תבני לי אי פרטי"),
					b("🎡 לונה פארק", "תבני לי לונה פארק"), b("🏫 בית ספר", "תבני לי בית ספר"), b("🌋 הר געש", "תבני לי הר געש"),
					b("🚀 חללית", "תבני לי חללית"), b("🌈 קשת בענן", "תבני לי קשת בענן"), b("🎢 רכבת הרים", "תבני לי רכבת הרים"),
					b("🔥 פורטל לנת'ר", "תבני לי פורטל לנת'ר"), b("❤️ לב", "תבני לי לב"), b("⭐ כוכב", "תבני לי כוכב"),
					b("😊 סמיילי", "תבני לי סמיילי"), b("🎨 תציירי אותי", "תציירי אותי"), b("↩️ תבטלי בנייה", "תבטלי"), 
					b("🎡 גלגל ענק", "תבני גלגל ענק"), b("🎠 קרוסלה", "תבני קרוסלה"), b("🧱 בלוקי הפארק", "תני לי את בלוקי הפארק"), b("🐢 מתקנים לאט", "מהירות רכבת איטית"),
					b("🎢 מהירות רגילה", "מהירות רכבת רגילה"), b("💨 מתקנים מהר", "מהירות רכבת מהירה"), b("🚀 טורבו", "מהירות רכבת טורבו"))),
			new Tab("🌍 הרפתקאות", List.of(
					b("🐉 מסע לאנד ולדרקון", "מסע לאנד"), b("🌌 תפתחי את הפורטל", "תפתחי את הפורטל"), b("🏰 פשיטה על מבצר בנת'ר", "פשיטה על מבצר"),
					b("🚀 שיגור לחלל", "שיגור לחלל"), b("🌋 התפרצות", "התפרצות"), b("👩‍🏫 שיעור", "שיעור"),
					b("📜 המשימה היומית", "משימה"), b("✅ סיימתי משימה", "סיימתי"), b("🏘️ לכפר", "תיקחי אותי לכפר"),
					b("🏜️ למדבר", "תיקחי אותי למדבר"), b("🌊 לים", "תיקחי אותי לים"), b("🌸 ליער דובדבן", "תיקחי אותי ליער דובדבן"),
					b("🏛️ לעיר עתיקה", "תיקחי אותי לעיר עתיקה"), b("🏠 זה הבית", "זה הבית"), b("🏠 הביתה", "תיקחי אותי הביתה"))),
			new Tab("🧙 קסמים", List.of(
					b("🫥 שיקוי היעלמות", "שיקוי היעלמות"), b("🕊️ שיקוי תעופה", "שיקוי תעופה"), b("🐠 שיקוי מים", "שיקוי מים"),
					b("⚡ שיקוי מהירות", "שיקוי מהירות"), b("🍄 שיקוי ענק", "שיקוי ענק"), b("🐜 שיקוי הקטנה", "שיקוי קטן"),
					b("⏸️ לעצור את הזמן", "תעצרי את הזמן"), b("🌙 טיסה לירח", "טיסה לירח"), b("🪞 מראה קסומה", "מראה קסומה"))),
			new Tab("🎉 כיף", List.of(
					b("🎂 יום הולדת", "יום הולדת שלי"), b("🎤 קריוקי", "קריוקי"), b("🎵 תשירי", "תשירי"),
					b("💃 תרקדי", "תרקדי"), b("🦘 תקפצי", "תקפצי"), b("🚀 תזרקי אותי", "תזרקי אותי"),
					b("📸 סלפי", "סלפי"), b("🤧 תתעטשי", "תתעטשי"), b("🫧 בועות", "בועות"),
					b("🎣 תדוגי לי", "תדוגי לי דגים"), b("🍳 תכיני לי ארוחה", "תכיני לי ארוחה"), b("😴 לכי לישון", "לכי לישון"),
					b("😺 חתול", "תאלפי לי חתול"), b("🐺 זאב", "תאלפי לי זאב"), b("🦜 תוכי", "תאלפי לי תוכי"),
					b("🐴 סוס מהיר", "תאלפי לי סוס"), b("🐉 ענן-דרקון", "תאלפי לי דרקון"), b("😸 החתול הענק שלה", "תביאי לי את החתול ענק שלך"))),
			new Tab("🩵 אחות", List.of(
					b("🩵 תקראי לאחות", "תקראי לאחות קטנה"), b("🔒 גן ילדים ענק", "תבני גן ילדים"), b("✨ לגן הילדים", "אחות תשגרי אותי לגן"), b("🌷 גן קטן", "תבני גן ילדים קטן"), b("🚪 לצאת מהגן", "תני לי לצאת"),
					b("💃 לרקוד", "אחות תרקדי"), b("🌀 מעגל", "אחות מעגל"), b("🏃 תופסת", "אחות תופסת"),
					b("🙈 מחבואים", "אחות מחבואים"), b("🫥 תיעלמי", "אחות תיעלמי"), b("🪞 תחקי אותי", "אחות תחקי אותי"),
					b("❄️ כדורי שלג", "אחות כדורי שלג"), b("🐴 תסחבי אותי", "אחות תסחבי אותי"), b("🛡️ תשמרי עליי", "אחות תשמרי עליי"),
					b("🤗 חיבוק", "אחות חיבוק"), b("⏹️ תעצרי", "אחות תעצרי"),
					b("✨ להשתגר לענקית", "תשגרי אותי אלייך"), b("✨ להשתגר לאחות", "תשגרי אותי לאחות"))),
			new Tab("🩵 אחות 2", List.of(
					b("🎤 תשירי", "אחות תשירי"), b("🦘 קפיצה גבוהה", "אחות תקפצי"), b("🫧 בועות", "אחות בועות"),
					b("🌸 פרחים", "אחות פרחים"), b("🎆 זיקוקים", "אחות זיקוקים"), b("🧺 פיקניק", "אחות פיקניק"),
					b("🐾 עוד חיות", "אחות עוד חיות"), b("🪄 קסם", "אחות קסם"), b("🏰 ארמון חול", "אחות ארמון חול"),
					b("🍄 תגדלי", "אחות תגדלי"), b("🐜 תקטני", "אחות תקטני"), b("👗 בגדים", "אחות תחליפי בגדים"),
					b("😂 בדיחה", "אחות בדיחה"), b("🤔 חידה", "אחות חידה"), b("🎁 מתנה", "אחות מתנה"),
					b("🏫 תחזרי לגן", "אחות לגן"))),
			new Tab("🎈 אחות 3", List.of(
					b("🎂 יום הולדת לאחות", "יום הולדת לאחות"), b("🍎 בית ספר לחיות", "בית ספר לחיות"), b("🪑 תשבו", "תשבו"),
					b("🦘 תקפצו", "תקפצו"), b("🌀 תסתובבו", "תסתובבו"), b("🐾 תבואו", "תבואו"),
					b("🔔 סוף שיעור", "סוף שיעור"), b("🥕 להאכיל את החיות", "להאכיל את החיות"), b("🐱 חתולה", "אחות תתחפשי לחתולה"),
					b("🧚 פיה", "אחות תתחפשי לפיה"), b("🦸 גיבורת-על", "אחות תתחפשי לגיבורה"), b("🥷 נינג'ה", "אחות תתחפשי לנינג'ה"),
					b("🌋 לבה עם כולם", "אחות רצפה זה לבה"), b("🥚 ביצי הפתעה", "ביצי הפתעה"), b("🎭 תחרות כישרונות", "תחרות כישרונות"),
					b("⛰️ מלך ההר", "מלך ההר"))),
			new Tab("🌟 עולמות", List.of(
					b("🤿 צוללת", "תבני צוללת"), b("🍭 ארץ הממתקים", "ארץ הממתקים"), b("🦕 דינוזאורים", "מכונת זמן לדינוזאורים"),
					b("🚀 העתיד", "מכונת זמן לעתיד"), b("🏰 מבצר בעננים", "מבצר בעננים"), b("💭 לתוך החלום", "בוא ניכנס לתוך החלום"),
					b("🥱 תתעוררי", "תתעוררי"), b("🐕 כלב ענק", "כלב ענק"), b("📝 שיר עליי", "תכתבי לי שיר"),
					b("🌈 מזג אוויר רגשי", "מזג אוויר של רגשות"), b("↩️ תבטלי בנייה", "תבטלי"), b("⏹️ תעצרי משחק", "תעצרי את המשחק"))),
			new Tab("🩺 רופא", List.of(
					b("🤒 מחלה (הפתעה)", "את חולה"), b("😣 כאב גרון", "את חולה כאב גרון"), b("😷 שיעול", "את חולה שיעול"),
					b("💔 לב עייף", "את חולה בלב"), b("🤢 כאב בטן", "את חולה כאב בטן"), b("🤕 כאב ראש", "את חולה כאב ראש"),
					b("🚪 תוציאי אותי", "תוציאי אותי"),
					b("🩵 האחות חולה", "אחות את חולה"), b("🏥 בית חולים", "תבני בית חולים"))),
			new Tab("💕 היא", List.of(
					b("👗 רגיל", "תלבשי בגדים רגילים"), b("🌙 פיג'מה", "תלבשי פיג'מה"), b("💜 שמלה", "תלבשי שמלה"),
					b("🛡️ שריון נת'רייט", "תלבשי שריון"), b("👑 נסיכה", "תלבשי נסיכה"), b("💌 מכתב", "מכתב"),
					b("📖 היומן שלה", "יומן"), b("🗺️ ספר מסעות", "ספר מסעות"), b("💭 מה את זוכרת?", "מה את זוכרת"),
					b("😊 מצב רוח", "מצב רוח"), b("🎤 תחליפי קול", "תחליפי קול"), b("🎒 מה בתיק?", "מה יש לך בתיק"),
					b("❤️ חיים 1000", "חיים 1000"), b("✅ כן", "כן"), b("❌ לא", "לא"))),
			new Tab("⚙️ הגדרות", List.of()));

	/** The game's font has no "emoji style" marks (U+FE0F) - they would show as empty boxes. */
	private static String[] b(String label, String chat) { return new String[] {label.replace("\uFE0F", "").replace("🆘", "‼"), chat}; }

	/** The big categories on the first screen, and which tabs each one holds. */
	private static final String[][] CATEGORIES = {
			{"🙋 הענקית", "רגיל", "היא", "גודל", "החלפה", "קטנה", "ענקית"},
			{"🩵 האחות", "אחות", "אחות 2", "אחות 3"},
			{"🏗️ בנייה ופארק", "בנייה", "עולמות"},
			{"🎮 משחקים", "משחקים", "חברים", "כיף"},
			{"🌟 הרפתקאות", "הרפתקאות", "קסמים", "רופא"},
			{"⚙️ הגדרות", "הגדרות"}};

	private static int category = -1; // -1 = the first screen
	private static int tab;
	private static boolean editing;
	private static final java.util.List<String> favorites = loadFavorites();

	public GiantMenuScreen() {
		super(Component.literal("התפריט של הענקית"));
	}

	private static java.nio.file.Path favoritesFile() {
		return net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir().resolve("giantfriend_favorites.txt");
	}

	private static java.util.List<String> loadFavorites() {
		try {
			return new java.util.ArrayList<>(java.nio.file.Files.readAllLines(favoritesFile()));
		} catch (java.io.IOException e) {
			return new java.util.ArrayList<>();
		}
	}

	private static void toggleFavorite(String chat) {
		if (!favorites.remove(chat) && favorites.size() < 16) favorites.add(chat);
		try {
			java.nio.file.Files.write(favoritesFile(), favorites);
		} catch (java.io.IOException ignored) {
			// the favourites just won't be remembered
		}
	}

	/** The part of a tab name after its emoji. */
	private static String plain(String name) { return name.substring(name.indexOf(' ') + 1); }

	private static int tabNamed(String plain) {
		for (int i = 0; i < TABS.size(); i++) if (plain(TABS.get(i).name()).equals(plain)) return i;
		return 0;
	}

	private void button(String label, int x, int y, int w, int h, Runnable r) {
		addRenderableWidget(Button.builder(Component.literal(label.replace("\uFE0F", "")), btn -> r.run()).bounds(x, y, w, h).build());
	}

	private void open(int cat) {
		category = cat;
		if (cat >= 0) tab = tabNamed(CATEGORIES[cat][1]);
		rebuildWidgets();
	}

	@Override
	protected void init() {
		if (category < 0) {
			home();
			return;
		}
		String[] c = CATEGORIES[category];
		int subs = c.length - 1, w = Math.min(90, (width - 80) / subs), x = (width - (w * subs + 62)) / 2;
		button("🏠 ראשי", x, 28, 60, 20, () -> open(-1));
		for (int i = 0; i < subs; i++) {
			int idx = tabNamed(c[i + 1]);
			button((idx == tab ? "▶ " : "") + TABS.get(idx).name(), x + 62 + i * w, 28, w - 2, 20, () -> {
				tab = idx;
				rebuildWidgets();
			});
		}
		if (c[1].equals("הגדרות")) {
			settings();
			return;
		}
		grid(TABS.get(tab).buttons(), 56);
	}

	private void home() {
		int w = Math.min(130, (width - 40) / 3), x = (width - (w * 3 + 8)) / 2;
		for (int i = 0; i < CATEGORIES.length; i++) {
			int idx = i;
			button(CATEGORIES[i][0], x + (i % 3) * (w + 4), 30 + (i / 3) * 28, w, 24, () -> open(idx));
		}
		button("📖 ספר הוראות", x, 90, w, 20, () -> send("ספר הוראות"));
		button(editing ? "✅ סיימתי לבחור" : "⭐ לבחור מועדפים", x + (w + 4) * 2, 90, w, 20, () -> {
			editing = !editing;
			rebuildWidgets();
		});
		java.util.List<String[]> mine = new java.util.ArrayList<>();
		for (String chat : favorites)
			for (Tab t : TABS) {
				var found = t.buttons().stream().filter(it -> it[1].equals(chat)).findFirst();
				if (found.isPresent()) {
					mine.add(found.get());
					break;
				}
			}
		grid(mine, 122);
	}

	private void grid(java.util.List<String[]> items, int y0) {
		// fit everything on the screen: more columns and smaller buttons when there are many
		int cols = items.size() > 12 ? 4 : 3, gap = 3, bh = 20;
		int rows = (items.size() + cols - 1) / cols;
		while (bh > 13 && y0 + rows * (bh + gap) + 30 > height) bh--;
		int bw = Math.min(150, (width - 30) / cols);
		int x0 = (width - (bw * cols + gap * (cols - 1))) / 2;
		for (int i = 0; i < items.size(); i++) {
			String[] it = items.get(i);
			String label = editing && favorites.contains(it[1]) ? "★ " + it[0] : it[0];
			button(label, x0 + (i % cols) * (bw + gap), y0 + (i / cols) * (bh + gap), bw, bh, () -> {
				if (editing) {
					toggleFavorite(it[1]);
					rebuildWidgets();
				} else send(it[1]);
			});
		}
		button("סגור", width / 2 - 50, Math.min(height - 22, y0 + rows * (bh + gap) + 6), 100, 20, this::onClose);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partial) {
		super.extractRenderState(g, mouseX, mouseY, partial);
		String title = editing ? "⭐ לוחצים על כפתור (בכל קטגוריה) כדי להוסיף או להוריד ממועדפים" : "🩷 התפריט של הענקית (G) 🩷";
		g.text(font, title, (width - font.width(title)) / 2, 12, 0xFFFF88CC);
	}

	/** The settings tab: switches that stay saved. */
	private void settings() {
		int w = 300, x = (width - w) / 2, y = 70;
		addRenderableWidget(Button.builder(Component.literal(smartLabel()), btn -> {
			GiantVoice.setSmartMic(!GiantVoice.smartMic);
			btn.setMessage(Component.literal(smartLabel()));
		}).bounds(x, y, w, 20).build());
		addRenderableWidget(Button.builder(Component.literal("סגור"), btn -> onClose()).bounds(width / 2 - 50, y + 60, 100, 20).build());
	}

	private static String smartLabel() {
		return GiantVoice.smartMic ? "🎙️ מיקרופון חכם: דלוק ✅ (שולח רק משפטים עם \"ענקית\")" : "🎙️ מיקרופון חכם: כבוי ⬜ (V שולח כל מה שאומרים)";
	}

	private void send(String chat) {
		Minecraft mc = Minecraft.getInstance();
		onClose();
		if (mc.player != null) mc.player.connection.sendChat(chat);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
