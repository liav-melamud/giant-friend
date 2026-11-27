package com.liav.giant;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.mojang.datafixers.util.Pair;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.levelgen.structure.BuiltinStructures;
import net.minecraft.world.level.levelgen.structure.Structure;

/** Finds places for "take me to ...": villages, temples, biomes, coordinates, players, home. */
final class Places {
	private Places() {}

	record Found(BlockPos pos, String name) {}

	/** Not found = null; when the text names no place at all, {@link #NONE}. */
	static final Found NONE = new Found(BlockPos.ZERO, "");

	private record S(String name, String[] words, List<ResourceKey<Structure>> keys) {}
	private record B(String name, String[] words, List<ResourceKey<Biome>> keys) {}

	@SafeVarargs
	private static <T> List<T> l(T... a) { return List.of(a); }
	private static String[] w(String... a) { return a; }

	// specific names first ("מקדש מדבר" before the desert biome)
	private static final List<S> STRUCTS = List.of(
			new S("מקדש המדבר", w("מקדש מדבר", "מקדש במדבר", "פירמידה", "desert temple", "pyramid"), l(BuiltinStructures.DESERT_PYRAMID)),
			new S("מקדש הג'ונגל", w("מקדש ג'ונגל", "מקדש בג'ונגל", "jungle temple"), l(BuiltinStructures.JUNGLE_TEMPLE)),
			new S("מקדש הים", w("מקדש ים", "מקדש מים", "מונומנט", "monument"), l(BuiltinStructures.OCEAN_MONUMENT)),
			new S("הכפר", w("כפר", "וילג'", "וילאג'", "וילג", "ווילג", "village"),
					l(BuiltinStructures.VILLAGE_PLAINS, BuiltinStructures.VILLAGE_DESERT, BuiltinStructures.VILLAGE_SAVANNA,
							BuiltinStructures.VILLAGE_SNOWY, BuiltinStructures.VILLAGE_TAIGA)),
			new S("מאחז הפילג'רים", w("מאחז", "פילג'ר", "פילגר", "outpost", "pillager"), l(BuiltinStructures.PILLAGER_OUTPOST)),
			new S("האחוזה", w("אחוזה", "מנשן", "mansion"), l(BuiltinStructures.WOODLAND_MANSION)),
			new S("האיגלו", w("איגלו", "igloo"), l(BuiltinStructures.IGLOO)),
			new S("בית המכשפה", w("בית מכשפה", "בקתת מכשפה", "witch hut", "swamp hut"), l(BuiltinStructures.SWAMP_HUT)),
			new S("הסטרונגהולד", w("סטרונגהולד", "סטרונג", "פורטל אנד", "פורטל לאנד", "פורטל לסוף", "stronghold", "end portal"), l(BuiltinStructures.STRONGHOLD)),
			new S("הספינה הטרופה", w("ספינה", "שיפרק", "shipwreck"), l(BuiltinStructures.SHIPWRECK, BuiltinStructures.SHIPWRECK_BEACHED)),
			new S("האוצר", w("אוצר", "treasure"), l(BuiltinStructures.BURIED_TREASURE)),
			new S("העיר העתיקה", w("עיר עתיקה", "אנשנט", "וורדן", "ורדן", "ancient city"), l(BuiltinStructures.ANCIENT_CITY)),
			new S("תאי הניסוי", w("תאי ניסוי", "טריאל", "trial"), l(BuiltinStructures.TRIAL_CHAMBERS)),
			new S("המכרה", w("מכרה", "mineshaft"), l(BuiltinStructures.MINESHAFT, BuiltinStructures.MINESHAFT_MESA)),
			new S("הפורטל ההרוס", w("פורטל הרוס", "פורטל שבור", "ruined portal"),
					l(BuiltinStructures.RUINED_PORTAL_STANDARD, BuiltinStructures.RUINED_PORTAL_DESERT, BuiltinStructures.RUINED_PORTAL_JUNGLE,
							BuiltinStructures.RUINED_PORTAL_SWAMP, BuiltinStructures.RUINED_PORTAL_MOUNTAIN, BuiltinStructures.RUINED_PORTAL_OCEAN,
							BuiltinStructures.RUINED_PORTAL_NETHER)),
			new S("החורבות", w("חורבות", "trail ruins", "ruins"), l(BuiltinStructures.TRAIL_RUINS)),
			new S("המחנה הנטוש", w("מחנה", "camp"),
					l(BuiltinStructures.ABANDONED_CAMP_FOREST, BuiltinStructures.ABANDONED_CAMP_TAIGA, BuiltinStructures.ABANDONED_CAMP_SAVANNA,
							BuiltinStructures.ABANDONED_CAMP_MEADOW, BuiltinStructures.ABANDONED_CAMP_CHERRY_GROVE, BuiltinStructures.ABANDONED_CAMP_SWAMP,
							BuiltinStructures.ABANDONED_CAMP_BIRCH_FOREST, BuiltinStructures.ABANDONED_CAMP_SNOWY_TAIGA)),
			new S("מבצר הנת'ר", w("מבצר", "fortress"), l(BuiltinStructures.FORTRESS)),
			new S("הבסטיון", w("בסטיון", "באסטיון", "bastion"), l(BuiltinStructures.BASTION_REMNANT)),
			new S("עיר הסוף", w("עיר הסוף", "עיר האנד", "end city"), l(BuiltinStructures.END_CITY)));

	private static final List<B> BIOMES = List.of(
			new B("יער הדובדבן", w("דובדבן", "סאקורה", "cherry"), l(Biomes.CHERRY_GROVE)),
			new B("הגן החיוור", w("גן חיוור", "pale garden"), l(Biomes.PALE_GARDEN)),
			new B("שדות הפטריות", w("פטריות", "פטריה", "mushroom"), l(Biomes.MUSHROOM_FIELDS)),
			new B("המערות השופעות", w("מערות שופעות", "מערה ירוקה", "lush"), l(Biomes.LUSH_CAVES)),
			new B("קוצי הקרח", w("קוצי קרח", "ice spikes"), l(Biomes.ICE_SPIKES)),
			new B("המדבר", w("מדבר", "desert"), l(Biomes.DESERT)),
			new B("הג'ונגל", w("ג'ונגל", "גונגל", "jungle"), l(Biomes.JUNGLE, Biomes.BAMBOO_JUNGLE, Biomes.SPARSE_JUNGLE)),
			new B("הביצה", w("ביצה", "swamp"), l(Biomes.SWAMP, Biomes.MANGROVE_SWAMP)),
			new B("השלג", w("שלג", "קרח", "snow"), l(Biomes.SNOWY_PLAINS, Biomes.SNOWY_TAIGA, Biomes.ICE_SPIKES)),
			new B("הסוואנה", w("סוואנה", "savanna"), l(Biomes.SAVANNA, Biomes.SAVANNA_PLATEAU)),
			new B("הבדלנדס", w("בדלנדס", "מסה", "קניון", "badlands", "mesa"), l(Biomes.BADLANDS, Biomes.ERODED_BADLANDS, Biomes.WOODED_BADLANDS)),
			new B("ההרים", w("הרים", "הר ", "פסגה", "mountain", "peak"), l(Biomes.JAGGED_PEAKS, Biomes.FROZEN_PEAKS, Biomes.STONY_PEAKS)),
			new B("האחו", w("אחו", "meadow"), l(Biomes.MEADOW)),
			new B("הטייגה", w("טייגה", "taiga"), l(Biomes.TAIGA, Biomes.OLD_GROWTH_PINE_TAIGA, Biomes.OLD_GROWTH_SPRUCE_TAIGA)),
			new B("החוף", w("חוף", "beach"), l(Biomes.BEACH)),
			new B("הנהר", w("נהר", "river"), l(Biomes.RIVER)),
			new B("הים", w("ים", "אוקיינוס", "אוקינוס", "ocean", "sea"), l(Biomes.OCEAN, Biomes.WARM_OCEAN, Biomes.LUKEWARM_OCEAN, Biomes.DEEP_OCEAN)),
			new B("היער", w("יער", "forest"), l(Biomes.FOREST, Biomes.BIRCH_FOREST, Biomes.FLOWER_FOREST, Biomes.DARK_FOREST)),
			new B("המישור", w("מישור", "plains"), l(Biomes.PLAINS, Biomes.SUNFLOWER_PLAINS)));

	private static final Pattern COORDS = Pattern.compile("(-?\\d+)\\s*[, ]\\s*(?:(-?\\d+)\\s*[, ]\\s*)?(-?\\d+)");

	/** Where does the text want to go? */
	static Found find(String t, ServerPlayer player, GiantEntity g) {
		return find(t, (ServerLevel) player.level(), player.blockPosition(), player, g);
	}

	static Found find(String t, ServerLevel level, BlockPos from, ServerPlayer player, GiantEntity g) {

		if (has(t, "הביתה", "לבית", "home")) return g.home() == null ? null : new Found(g.home(), "הבית");

		for (ServerPlayer other : level.getServer().getPlayerList().getPlayers()) {
			String name = other.getName().getString().toLowerCase();
			if (other != player && t.contains(name) && other.level() == level) return new Found(other.blockPosition(), name);
		}

		Matcher m = COORDS.matcher(t);
		if (m.find()) {
			int x = Integer.parseInt(m.group(1)), z = Integer.parseInt(m.group(3));
			return new Found(new BlockPos(x, 0, z), "(" + x + ", " + z + ")");
		}

		var structures = level.registryAccess().lookupOrThrow(Registries.STRUCTURE);
		for (S s : STRUCTS) {
			if (!has(t, s.words())) continue;
			List<Holder<Structure>> hs = new ArrayList<>();
			for (var k : s.keys()) structures.get(k).ifPresent(hs::add);
			return structure(level, HolderSet.direct(hs), from, s.name());
		}
		for (B b : BIOMES) {
			if (!has(t, b.words())) continue;
			return biome(level, h -> b.keys().stream().anyMatch(h::is), from, b.name());
		}
		// English ids: "take me to cherry_grove" / "go to minecraft:ancient_city"
		var biomes = level.registryAccess().lookupOrThrow(Registries.BIOME);
		for (String word : t.trim().split("\\s+")) {
			Identifier id = Identifier.tryParse(word);
			if (id == null || !word.matches("[a-z0-9_:]{3,}")) continue;
			var st = structures.get(ResourceKey.create(Registries.STRUCTURE, id));
			if (st.isPresent()) return structure(level, HolderSet.direct(st.get()), from, word);
			if (biomes.get(ResourceKey.create(Registries.BIOME, id)).isPresent()) {
				ResourceKey<Biome> key = ResourceKey.create(Registries.BIOME, id);
				return biome(level, h -> h.is(key), from, word);
			}
		}
		return NONE;
	}

	private static Found structure(ServerLevel level, HolderSet<Structure> set, BlockPos from, String name) {
		Pair<BlockPos, Holder<Structure>> r = level.getChunkSource().getGenerator().findNearestMapStructure(level, set, from, 100, false);
		return r == null ? null : new Found(r.getFirst(), name);
	}

	private static Found biome(ServerLevel level, java.util.function.Predicate<Holder<Biome>> pred, BlockPos from, String name) {
		var r = level.findClosestBiome3d(pred, from, 6400, 32, 64);
		return r == null ? null : new Found(r.getFirst(), name);
	}

	/** Word match at the start of a word (Hebrew prefixes ל ה ב ו מ allowed), so "ים" doesn't match "הידיים". */
	private static boolean has(String t, String... words) {
		for (String w : words) {
			int i = -1;
			while ((i = t.indexOf(w, i + 1)) >= 0) if (startsWord(t, i)) return true;
		}
		return false;
	}

	private static boolean startsWord(String t, int i) {
		if (i == 0 || !Character.isLetterOrDigit(t.charAt(i - 1))) return true;
		if ("להבומ".indexOf(t.charAt(i - 1)) < 0) return false;
		if (i == 1 || !Character.isLetterOrDigit(t.charAt(i - 2))) return true;
		// two prefixes, like "ולים" / "להים"
		return "להבומ".indexOf(t.charAt(i - 2)) >= 0 && (i == 2 || !Character.isLetterOrDigit(t.charAt(i - 3)));
	}
}
