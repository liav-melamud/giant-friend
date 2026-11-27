package com.liav.giant;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.Filterable;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.WrittenBookContent;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/**
 * Everything she remembers about the two of you: friendship level, achievements, a diary,
 * the places you visited, the day you met, and her mood.
 */
final class Progress {
	int xp;
	String name = "";
	long lastGiftDay = -1, questDay = -1;
	String quest;
	int questProgress;
	boolean questDone;
	long firstDay = -1;
	String lastMemory = "";
	final Map<String, Integer> counters = new LinkedHashMap<>();
	final Set<String> achievements = new LinkedHashSet<>();
	final List<String> diary = new ArrayList<>();
	final List<String> places = new ArrayList<>();

	enum Mood { HAPPY, TIRED, HUNGRY, BORED, SILLY }
	Mood mood = Mood.HAPPY;
	long moodUntil;

	// ---------- friendship level ----------

	static int levelOf(int xp) { return (int) Math.floor(Math.sqrt(xp / 10.0)) + 1; }
	int level() { return levelOf(xp); }
	int xpForNext() { int l = level(); return l * l * 10 - xp; }

	/** Adds friendship points. Returns the new level if it went up, else 0. */
	int addXp(int n) {
		int before = level();
		xp += n;
		return level() > before ? level() : 0;
	}

	// ---------- achievements ----------

	record Achievement(String id, String name, String counter, int need) {}

	static final List<Achievement> ALL = List.of(
			new Achievement("escape1", "🏃 בורח מקצועי - ברחת מהכלוב", "escapes", 1),
			new Achievement("escape5", "🦸 מלך הבריחות - ברחת 5 פעמים", "escapes", 5),
			new Achievement("arena1", "⚔️ אלוף הזירה - ניצחת אותה בזירה", "arenaWins", 1),
			new Achievement("gifts10", "🎁 נדיב - נתת לה 10 מתנות", "gifts", 10),
			new Achievement("travel5", "🗺️ מטייל - טיילתם ל-5 מקומות", "travels", 5),
			new Achievement("hide3", "🙈 בלש - מצאת אותה 3 פעמים במחבואים", "hideFound", 3),
			new Achievement("race1", "🏁 מהיר כמו הרוח - ניצחת במירוץ", "raceWins", 1),
			new Achievement("tag1", "🎯 תפסת אותה!", "tagWins", 1),
			new Achievement("trivia5", "🧠 גאון - 5 תשובות נכונות בטריוויה", "triviaRight", 5),
			new Achievement("boss1", "🐉 מנצח בוסים - ניצחתם בוס ביחד", "bossKills", 1),
			new Achievement("treasure1", "🏴‍☠️ צייד אוצרות - מצאת אוצר", "treasures", 1),
			new Achievement("build5", "🏗️ אדריכל - היא בנתה לך 5 דברים", "builds", 5),
			new Achievement("birthday", "🎂 חגגתם יום הולדת", "birthdays", 1),
			new Achievement("level5", "⭐ חברים טובים - רמת חברות 5", "level", 5),
			new Achievement("level10", "💖 החברים הכי טובים - רמת חברות 10", "level", 10));

	/** Counts something you did; returns the achievements you just earned. */
	List<Achievement> count(String counter, int add) {
		counters.merge(counter, add, Integer::sum);
		return check();
	}

	List<Achievement> check() {
		counters.put("level", level());
		List<Achievement> got = new ArrayList<>();
		for (Achievement a : ALL)
			if (!achievements.contains(a.id()) && counters.getOrDefault(a.counter(), 0) >= a.need()) {
				achievements.add(a.id());
				got.add(a);
			}
		return got;
	}

	String achievementList() {
		StringBuilder sb = new StringBuilder("🏆 ההישגים שלך (" + achievements.size() + "/" + ALL.size() + "): ");
		for (Achievement a : ALL) sb.append(achievements.contains(a.id()) ? "✅ " : "⬜ ").append(a.name()).append("  ");
		return sb.toString();
	}

	// ---------- diary + places ----------

	void remember(long day, String what) {
		lastMemory = what;
		diary.add("יום " + day + ": " + what);
		while (diary.size() > 60) diary.remove(0);
	}

	void visited(String place, int x, int z) {
		String s = place + " (" + x + ", " + z + ")";
		places.remove(s);
		places.add(s);
		while (places.size() > 40) places.remove(0);
	}

	static ItemStack book(String title, List<String> lines, String empty) {
		List<Filterable<Component>> pages = new ArrayList<>();
		StringBuilder page = new StringBuilder();
		int n = 0;
		for (String line : lines) {
			page.append("• ").append(line).append("\n");
			if (++n % 5 == 0) {
				pages.add(Filterable.passThrough(Component.literal(page.toString())));
				page.setLength(0);
			}
		}
		if (page.length() > 0 || pages.isEmpty()) pages.add(Filterable.passThrough(Component.literal(page.length() > 0 ? page.toString() : empty)));
		ItemStack b = new ItemStack(Items.WRITTEN_BOOK);
		b.set(net.minecraft.core.component.DataComponents.WRITTEN_BOOK_CONTENT,
				new WrittenBookContent(Filterable.passThrough(title), "הענקית", 0, pages, true));
		return b;
	}

	// ---------- moods ----------

	String moodName() {
		return switch (mood) {
			case HAPPY -> "שמחה 😄";
			case TIRED -> "עייפה 🥱";
			case HUNGRY -> "רעבה 🤤";
			case BORED -> "משועממת 😑";
			case SILLY -> "מצחיקה 🤪";
		};
	}

	static void title(ServerPlayer p, String big, String small) {
		p.connection.send(new ClientboundSetTitlesAnimationPacket(5, 50, 10));
		p.connection.send(new ClientboundSetSubtitleTextPacket(Component.literal(small)));
		p.connection.send(new ClientboundSetTitleTextPacket(Component.literal(big).withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD)));
	}

	// ---------- saving ----------

	void save(ValueOutput out) {
		out.putInt("Xp", xp);
		out.putString("Name", name);
		out.putLong("GiftDay", lastGiftDay);
		out.putLong("QuestDay", questDay);
		out.putString("Quest", quest == null ? "" : quest);
		out.putInt("QuestProgress", questProgress);
		out.putBoolean("QuestDone", questDone);
		out.putLong("FirstDay", firstDay);
		out.putString("LastMemory", lastMemory);
		StringBuilder c = new StringBuilder();
		counters.forEach((k, v) -> c.append(k).append('=').append(v).append(';'));
		out.putString("Counters", c.toString());
		out.putString("Achievements", String.join(";", achievements));
		out.putString("Diary", String.join("\n", diary));
		out.putString("Places", String.join("\n", places));
	}

	void load(ValueInput in) {
		xp = in.getIntOr("Xp", 0);
		name = in.getStringOr("Name", "");
		lastGiftDay = in.getLongOr("GiftDay", -1);
		questDay = in.getLongOr("QuestDay", -1);
		quest = in.getStringOr("Quest", "");
		if (quest.isEmpty()) quest = null;
		questProgress = in.getIntOr("QuestProgress", 0);
		questDone = in.getBooleanOr("QuestDone", false);
		firstDay = in.getLongOr("FirstDay", -1);
		lastMemory = in.getStringOr("LastMemory", "");
		for (String kv : in.getStringOr("Counters", "").split(";")) {
			int i = kv.indexOf('=');
			if (i > 0) try { counters.put(kv.substring(0, i), Integer.parseInt(kv.substring(i + 1))); } catch (NumberFormatException ignored) {}
		}
		for (String a : in.getStringOr("Achievements", "").split(";")) if (!a.isBlank()) achievements.add(a);
		for (String d : in.getStringOr("Diary", "").split("\n")) if (!d.isBlank()) diary.add(d);
		for (String p : in.getStringOr("Places", "").split("\n")) if (!p.isBlank()) places.add(p);
	}
}
