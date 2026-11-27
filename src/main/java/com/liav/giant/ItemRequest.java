package com.liav.giant;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;

/**
 * Understands requests for gear with enchantments, e.g.
 * "שריון נדרייט עם הגנה 255 וחרב עם חדות 255 בלי הגנה".
 * The text is cut into one piece per item; each piece's enchantments go on that item.
 * "בלי X" / "לא X" / "without X" removes X from that item.
 */
final class ItemRequest {
	private ItemRequest() {}

	/** What she hands over, plus a short Hebrew description of it. */
	record Result(List<ItemStack> items, List<String> said) {
		boolean isEmpty() { return items.isEmpty(); }
	}

	private enum Gear {
		ARMOR("שריון", new String[] {"שריון", "שיריון", "armor", "armour", "סט "}),
		HELMET("קסדה", new String[] {"קסדה", "קסדת", "כובע", "helmet"}),
		CHEST("שריון חזה", new String[] {"שריון חזה", "שיריון חזה", "חולצה", "chestplate"}),
		LEGS("מכנסיים", new String[] {"מכנס", "leggings", "pants"}),
		BOOTS("מגפיים", new String[] {"מגפ", "נעל", "boots"}),
		SWORD("חרב", new String[] {"חרב", "sword"}),
		PICKAXE("מכוש", new String[] {"מכוש", "מכוש", "פיקקס", "פיקאקס", "pickaxe", "pick "}),
		AXE("גרזן", new String[] {"גרזן", " axe"}),
		SHOVEL("את חפירה", new String[] {"את חפירה", "אתחפירה", "שובל", "shovel"}),
		BOW("קשת", new String[] {"קשת", " bow"}),
		CROSSBOW("קשת מוצלבת", new String[] {"קשת מוצלבת", "קרוסבו", "crossbow"}),
		TRIDENT("קלשון", new String[] {"קלשון", "טריידנט", "trident"}),
		MACE("פטיש", new String[] {"פטיש", "מייס", "mace"}),
		ELYTRA("כנפיים", new String[] {"אליטר", "כנפיים", "elytra"});

		final String he;
		final String[] words;

		Gear(String he, String[] words) {
			this.he = he;
			this.words = words;
		}
	}

	private record Ench(ResourceKey<Enchantment> key, String he, String... words) {}

	// Longer names first so "הגנה מאש" wins over "הגנה".
	private static final List<Ench> ENCHANTS = List.of(
			new Ench(Enchantments.FIRE_PROTECTION, "הגנה מאש", "הגנה מאש", "הגנה מפני אש", "fire protection"),
			new Ench(Enchantments.BLAST_PROTECTION, "הגנה מפיצוצים", "הגנה מפיצוצ", "הגנה מפני פיצוצ", "blast protection"),
			new Ench(Enchantments.PROJECTILE_PROTECTION, "הגנה מחצים", "הגנה מחצים", "הגנה מפני חצים", "projectile protection"),
			new Ench(Enchantments.PROTECTION, "הגנה", "הגנה", "הגנת", "protection", "prot"),
			new Ench(Enchantments.SHARPNESS, "חדות", "חדות", "חודות", "חד ", "sharpness", "sharp"),
			new Ench(Enchantments.UNBREAKING, "בלתי שביר", "בלתי שביר", "לא נשבר", "עמידות", "unbreaking"),
			new Ench(Enchantments.MENDING, "תיקון", "תיקון עצמי", "תיקון", "מנדינג", "mending"),
			new Ench(Enchantments.EFFICIENCY, "יעילות", "יעילות", "מהירות חציבה", "efficiency"),
			new Ench(Enchantments.FORTUNE, "מזל", "מזל", "fortune"),
			new Ench(Enchantments.LOOTING, "שלל", "שלל", "ביזה", "looting"),
			new Ench(Enchantments.FIRE_ASPECT, "היבט אש", "היבט אש", "אש", "fire aspect", "fire"),
			new Ench(Enchantments.KNOCKBACK, "הדיפה", "הדיפה", "knockback"),
			new Ench(Enchantments.SWEEPING_EDGE, "טאטוא", "טאטוא", "להב סוחף", "sweeping"),
			new Ench(Enchantments.SMITE, "נגד אל-מתים", "נגד זומבים", "smite"),
			new Ench(Enchantments.SILK_TOUCH, "מגע משי", "מגע משי", "silk touch", "silk"),
			new Ench(Enchantments.FEATHER_FALLING, "נפילת נוצה", "נפילת נוצה", "נפילה", "feather falling", "feather"),
			new Ench(Enchantments.THORNS, "קוצים", "קוצים", "thorns"),
			new Ench(Enchantments.RESPIRATION, "נשימה", "נשימה", "respiration"),
			new Ench(Enchantments.DEPTH_STRIDER, "הליכה במים", "הליכה במים", "depth strider"),
			new Ench(Enchantments.SOUL_SPEED, "מהירות נשמה", "מהירות נשמה", "soul speed"),
			new Ench(Enchantments.SWIFT_SNEAK, "התגנבות מהירה", "התגנבות", "swift sneak"),
			new Ench(Enchantments.POWER, "כוח", "כוח", "עוצמה", "power"),
			new Ench(Enchantments.PUNCH, "אגרוף", "אגרוף", "punch"),
			new Ench(Enchantments.FLAME, "להבה", "להבה", "flame"),
			new Ench(Enchantments.INFINITY, "אינסוף", "אינסוף", "infinity"),
			new Ench(Enchantments.MULTISHOT, "ירייה מרובה", "ירייה מרובה", "multishot"),
			new Ench(Enchantments.QUICK_CHARGE, "טעינה מהירה", "טעינה מהירה", "quick charge"),
			new Ench(Enchantments.PIERCING, "חדירה", "חדירה", "piercing"),
			new Ench(Enchantments.LOYALTY, "נאמנות", "נאמנות", "loyalty"),
			new Ench(Enchantments.CHANNELING, "ברק", "ברק", "channeling"),
			new Ench(Enchantments.RIPTIDE, "סחף", "סחף", "riptide"),
			new Ench(Enchantments.IMPALING, "שיפוד", "שיפוד", "impaling"),
			new Ench(Enchantments.DENSITY, "צפיפות", "צפיפות", "density"),
			new Ench(Enchantments.BREACH, "פריצה", "פריצה", "breach"),
			new Ench(Enchantments.WIND_BURST, "פרץ רוח", "פרץ רוח", "wind burst"),
			new Ench(Enchantments.AQUA_AFFINITY, "עבודה במים", "עבודה במים", "aqua affinity"));

	private static final Pattern LEVEL_AFTER = Pattern.compile("^\\s*(?:-|:|=|ברמה|רמה|level|lvl|lv)?\\s*(\\d+)");
	private static final Pattern NEGATION_BEFORE = Pattern.compile("(?:^|[\\s,])(?:בלי|ללא|לא|בלא|without|no|not)\\s+(?:עם\\s+)?$");
	private static final String PREFIX_LETTERS = "והבלמש";

	private record Hit(int start, int end, Object what) {}

	/** Gear requests with enchantments. Empty result when the text names no gear. */
	static Result parse(String t, GiantEntity g) {
		List<Hit> gear = findAll(t, gearWords(), false);
		List<ItemStack> items = new ArrayList<>();
		List<String> said = new ArrayList<>();
		if (gear.isEmpty()) return new Result(items, said);

		// enchantments written before the first item apply to every item
		Map<ResourceKey<Enchantment>, Integer> shared = enchantsIn(t.substring(0, gear.get(0).start()), g);

		for (int i = 0; i < gear.size(); i++) {
			Hit h = gear.get(i);
			int end = i + 1 < gear.size() ? gear.get(i + 1).start() : t.length();
			String piece = t.substring(h.end(), end);
			Map<ResourceKey<Enchantment>, Integer> ench = new LinkedHashMap<>(shared);
			Map<ResourceKey<Enchantment>, Integer> own = enchantsIn(piece, g);
			own.forEach((k, v) -> { if (v < 0) ench.remove(k); else ench.put(k, v); });
			ench.values().removeIf(v -> v < 0);

			Gear kind = (Gear) h.what();
			boolean diamond = piece.contains("יהלו") || piece.contains("diamond");
			for (Item item : itemsOf(kind, diamond)) {
				ItemStack stack;
				if (ench.isEmpty() && !diamond) {
					// nothing special asked: her own netherite from the bag, or a ready-made one
					stack = g.takeFromBag(st -> st.is(item));
					if (stack.isEmpty()) stack = defaultEnchanted(g, item);
				} else {
					stack = new ItemStack(item);
					var lookup = g.level().registryAccess().lookupOrThrow(Registries.ENCHANTMENT);
					for (var e : ench.entrySet()) stack.enchant(lookup.getOrThrow(e.getKey()), Math.min(e.getValue(), 255));
				}
				items.add(stack);
			}
			if (kind == Gear.ELYTRA) items.add(new ItemStack(Items.FIREWORK_ROCKET, 64));
			if (kind == Gear.BOW || kind == Gear.CROSSBOW) items.add(new ItemStack(Items.ARROW, ench.containsKey(Enchantments.INFINITY) ? 1 : 64));
			if (kind == Gear.MACE) items.add(new ItemStack(Items.WIND_CHARGE, 64));
			said.add(describe(kind, diamond, ench));
		}
		return new Result(items, said);
	}

	private static String describe(Gear kind, boolean diamond, Map<ResourceKey<Enchantment>, Integer> ench) {
		StringBuilder sb = new StringBuilder(kind.he);
		if (kind.ordinal() <= Gear.SHOVEL.ordinal()) sb.append(diamond ? " יהלום" : " נת'רייט");
		if (!ench.isEmpty()) {
			sb.append(" (");
			int n = 0;
			for (var e : ench.entrySet()) {
				if (n++ > 0) sb.append(", ");
				sb.append(heName(e.getKey())).append(' ').append(Math.min(e.getValue(), 255));
			}
			sb.append(')');
		}
		return sb.toString();
	}

	private static String heName(ResourceKey<Enchantment> key) {
		for (Ench e : ENCHANTS) if (e.key() == key) return e.he();
		return key.identifier().getPath();
	}

	/** Enchantments in a piece of text. Level -1 means "without it". No number = the normal max level. */
	private static Map<ResourceKey<Enchantment>, Integer> enchantsIn(String piece, GiantEntity g) {
		Map<String, Object> words = new LinkedHashMap<>();
		for (Ench e : ENCHANTS) for (String w : e.words()) words.putIfAbsent(w, e);
		Map<ResourceKey<Enchantment>, Integer> out = new LinkedHashMap<>();
		var lookup = g.level().registryAccess().lookupOrThrow(Registries.ENCHANTMENT);
		for (Hit h : findAll(piece, words, true)) {
			Ench e = (Ench) h.what();
			String before = piece.substring(0, h.start());
			if (NEGATION_BEFORE.matcher(before).find()) {
				out.put(e.key(), -1); // "בלי X" always wins
				continue;
			}
			if (out.getOrDefault(e.key(), 0) < 0) continue;
			Matcher m = LEVEL_AFTER.matcher(piece.substring(h.end()));
			int level;
			if (m.find()) {
				level = (int) Math.min(255, Long.parseLong(m.group(1).length() > 6 ? "999999" : m.group(1)));
			} else {
				Holder<Enchantment> holder = lookup.getOrThrow(e.key());
				level = holder.value().getMaxLevel();
			}
			out.put(e.key(), Math.max(1, level));
		}
		return out;
	}

	private static Map<String, Object> gearWords() {
		Map<String, Object> m = new LinkedHashMap<>();
		for (Gear gear : Gear.values()) for (String w : gear.words) m.put(w, gear);
		return m;
	}

	/** All keyword matches, longest first, no overlaps, sorted by position. */
	private static List<Hit> findAll(String text, Map<String, Object> words, boolean wordStart) {
		List<Hit> all = new ArrayList<>();
		for (var w : words.entrySet()) {
			String key = w.getKey();
			int from = 0, i;
			while ((i = text.indexOf(key, from)) >= 0) {
				from = i + 1;
				if (wordStart && !startsWord(text, i)) continue;
				all.add(new Hit(i, i + key.length(), w.getValue()));
			}
		}
		all.sort((a, b) -> (b.end() - b.start()) - (a.end() - a.start()));
		List<Hit> kept = new ArrayList<>();
		for (Hit h : all) {
			boolean overlaps = false;
			for (Hit k : kept) if (h.start() < k.end() && k.start() < h.end()) { overlaps = true; break; }
			if (!overlaps) kept.add(h);
		}
		kept.sort((a, b) -> a.start() - b.start());
		return kept;
	}

	/** True when position i starts a word, allowing one Hebrew prefix letter (ו, ה, ב, ל, מ, ש). */
	private static boolean startsWord(String t, int i) {
		if (i == 0 || !Character.isLetterOrDigit(t.charAt(i - 1))) return true;
		return PREFIX_LETTERS.indexOf(t.charAt(i - 1)) >= 0 && (i == 1 || !Character.isLetterOrDigit(t.charAt(i - 2)));
	}

	private static List<Item> itemsOf(Gear kind, boolean diamond) {
		return switch (kind) {
			case ARMOR -> diamond
					? List.of(Items.DIAMOND_HELMET, Items.DIAMOND_CHESTPLATE, Items.DIAMOND_LEGGINGS, Items.DIAMOND_BOOTS)
					: List.of(Items.NETHERITE_HELMET, Items.NETHERITE_CHESTPLATE, Items.NETHERITE_LEGGINGS, Items.NETHERITE_BOOTS);
			case HELMET -> List.of(diamond ? Items.DIAMOND_HELMET : Items.NETHERITE_HELMET);
			case CHEST -> List.of(diamond ? Items.DIAMOND_CHESTPLATE : Items.NETHERITE_CHESTPLATE);
			case LEGS -> List.of(diamond ? Items.DIAMOND_LEGGINGS : Items.NETHERITE_LEGGINGS);
			case BOOTS -> List.of(diamond ? Items.DIAMOND_BOOTS : Items.NETHERITE_BOOTS);
			case SWORD -> List.of(diamond ? Items.DIAMOND_SWORD : Items.NETHERITE_SWORD);
			case PICKAXE -> List.of(diamond ? Items.DIAMOND_PICKAXE : Items.NETHERITE_PICKAXE);
			case AXE -> List.of(diamond ? Items.DIAMOND_AXE : Items.NETHERITE_AXE);
			case SHOVEL -> List.of(diamond ? Items.DIAMOND_SHOVEL : Items.NETHERITE_SHOVEL);
			case BOW -> List.of(Items.BOW);
			case CROSSBOW -> List.of(Items.CROSSBOW);
			case TRIDENT -> List.of(Items.TRIDENT);
			case MACE -> List.of(Items.MACE);
			case ELYTRA -> List.of(Items.ELYTRA);
		};
	}

	/** What she brings when you don't name enchantments. */
	private static ItemStack defaultEnchanted(GiantEntity g, Item item) {
		ItemStack s = new ItemStack(item);
		if (item == Items.BOW) return g.enchanted(s, Enchantments.POWER, 20, Enchantments.INFINITY, 1);
		if (item == Items.CROSSBOW) return g.enchanted(s, Enchantments.QUICK_CHARGE, 5, Enchantments.MULTISHOT, 1);
		if (item == Items.MACE) return g.enchanted(s, Enchantments.DENSITY, 10, Enchantments.BREACH, 4);
		if (item == Items.TRIDENT) return g.enchanted(s, Enchantments.LOYALTY, 3, Enchantments.IMPALING, 10);
		if (item == Items.ELYTRA) return g.enchanted(s, Enchantments.UNBREAKING, 10, Enchantments.MENDING, 1);
		if (item == Items.NETHERITE_SWORD) return g.enchanted(s, Enchantments.SHARPNESS, 20, Enchantments.LOOTING, 10);
		if (item == Items.NETHERITE_PICKAXE || item == Items.NETHERITE_SHOVEL || item == Items.NETHERITE_AXE)
			return g.enchanted(s, Enchantments.EFFICIENCY, 10, Enchantments.UNBREAKING, 10);
		return g.enchanted(s, Enchantments.PROTECTION, 10, Enchantments.UNBREAKING, 10);
	}
}
