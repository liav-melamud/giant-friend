package com.liav.giant;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.Filterable;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.WrittenBookContent;

/** The instructions book: what you can do with her and how (also for friends who are new). */
final class Manual {
	private static final String[] PAGES = {
			"💕 איך משחקים\n\nG = תפריט\nT = צ'אט\n/giant = לקרוא לה\n/tpa = להגיע אליה\n\nכותבים לה מה לעשות!",
			"🙋 הענקית\n\nתרימי אותי\nבואי אחריי\nתילחמי בשבילי\nתביאי לי יהלומים\nתגדלי / תקטני\nבוא נתחלף",
			"🩵 האחות\n\nתקראי לאחות קטנה\nאחות תרקדי\nאחות מחבואים\nאחות כדורי שלג\nאחות חידה\n\nעוד בתפריט G",
			"🏫 גן ילדים\n\nתבני גן ילדים\n(אסור לצאת!)\n\nיוצאים: כשהאחות ישנה, או תני לי לצאת 3 פעמים",
			"🎢 לונה פארק\n\nתבני לונה פארק\nקליק ימני על תחנה\nרווח = כוכב\nShift = לרדת\n\nמהירות רכבת מהירה",
			"🛤️ מסלול משלך\n\nמניחים תחנת רכבת, מניחים לידה מסילות בשורה, ולוחצים על התחנה.",
			"🩺 רופא\n\nאת חולה\n\nנכנסים לגוף, שוברים חיידקים, מנצחים את המלך.",
			"🌟 הרפתקאות\n\nתבני צוללת\nארץ הממתקים\nמכונת זמן\nמבצר בעננים\nביצי הפתעה\nמלך ההר",
			"↩️ טעויות\n\nתבטלי = מבטל בנייה (עד 8)\n\n/giant remove = לשלוח אותה ולהשתחרר",
			"🌍 English\n\nfollow me, pick me up, amusement park, kindergarten, undo, play doctor, manual"};

	static void give(ServerPlayer p) {
		List<Filterable<Component>> pages = new ArrayList<>();
		for (String s : PAGES) pages.add(Filterable.passThrough(Component.literal(s.replace("️", ""))));
		ItemStack book = new ItemStack(Items.WRITTEN_BOOK);
		book.set(DataComponents.WRITTEN_BOOK_CONTENT, new WrittenBookContent(Filterable.passThrough("ספר ההוראות"), "הענקית", 0, pages, true));
		if (!p.getInventory().add(book)) p.spawnAtLocation((ServerLevel) p.level(), book);
		p.sendSystemMessage(Component.literal("§d<ענקית> §f📖 הנה ספר ההוראות! תפתח אותו בקליק ימני"));
	}
}
