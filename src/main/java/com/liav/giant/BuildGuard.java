package com.liav.giant;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** Before a big build she looks whether somebody already built something there, and asks first. */
final class BuildGuard {
	private record Pending(String text, long until) {}

	private static final Map<UUID, Pending> PENDING = new HashMap<>();

	private static final String[] MADE_BY_PEOPLE = {"planks", "door", "_bed", "wool", "concrete", "glass", "stairs", "slab", "fence",
			"brick", "torch", "lantern", "chest", "furnace", "crafting", "ladder", "rail", "sign", "carpet", "quartz", "giantfriend:"};

	private static boolean build(String t) {
		boolean verb = Conversation.has(t, "תבני", "לבנות", "תעשי לי", "תכיני לי", "תיצרי", "build", "make me");
		return verb && !Conversation.has(t, "אוכל", "ארוחה", "בועות")
				|| Conversation.has(t, "ארץ הממתקים", "מכונת זמן", "מבצר בעננים", "תחרות כישרונות", "מלך ההר", "יום הולדת לאחות");
	}

	/** Returns the text to run now, or null if she asked a question first (or you said no). */
	static String check(ServerPlayer p, String raw, String t) {
		Pending pend = PENDING.remove(p.getUUID());
		ServerLevel l = (ServerLevel) p.level();
		if (pend != null && l.getGameTime() < pend.until()) {
			if (Conversation.has(t, "כן", "yes", "בסדר")) return pend.text();
			if (Conversation.no(t, "לבנות", "תבני", "build")) {
				say(p, "בסדר, לא בונה פה 👍 לך למקום פנוי ותבקש שוב");
				return null;
			}
		}
		if (!build(t) || GardenLock.locked(p)) return raw;
		int found = count(l, p, Conversation.has(t, "לונה פארק", "פארק שעשועים", "רכבת") ? 80 : 45);
		if (found < 6) return raw;
		PENDING.put(p.getUUID(), new Pending(raw, l.getGameTime() + 20 * 60));
		say(p, "⚠️ רגע! יש כבר דברים בנויים פה (" + (found >= 200 ? "המון" : found) + " בלוקים). לבנות בכל זאת? (כן / לא)");
		return null;
	}

	private static int count(ServerLevel l, ServerPlayer p, int length) {
		Vec3 f = p.getLookAngle().multiply(1, 0, 1);
		f = f.lengthSqr() < 1e-4 ? new Vec3(0, 0, 1) : f.normalize();
		Vec3 r = new Vec3(-f.z, 0, f.x);
		int n = 0, side = length > 45 ? 26 : 18;
		BlockPos.MutableBlockPos b = new BlockPos.MutableBlockPos();
		for (int d = 5; d <= length && n < 200; d++)
			for (int s = -side; s <= side; s++)
				for (int y = -1; y <= 12; y++) {
					b.set(p.getX() + f.x * d + r.x * s, p.getY() + y, p.getZ() + f.z * d + r.z * s);
					BlockState state = l.getBlockState(b);
					if (!state.isAir() && madeByPeople(state)) n++;
				}
		return n;
	}

	private static boolean madeByPeople(BlockState s) {
		String id = BuiltInRegistries.BLOCK.getKey(s.getBlock()).toString();
		for (String m : MADE_BY_PEOPLE) if (id.contains(m)) return true;
		return false;
	}

	private static void say(ServerPlayer p, String line) {
		p.sendSystemMessage(net.minecraft.network.chat.Component.literal("§d<ענקית> §f" + line));
	}
}
