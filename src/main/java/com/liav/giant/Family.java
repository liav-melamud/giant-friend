package com.liav.giant;

import java.util.ArrayList;
import java.util.List;

import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** Her little sister (walking lessons, your pocket, homework, mischief) and new things: phone, hat, medals, secret box. */
final class Family {
	private Family() {}

	private static final String ITEM = "giantfriend_item";

	private static boolean has(String t, String... words) { return Adventures.has(t, words); }

	static void register() {
		UseItemCallback.EVENT.register((player, level, hand) -> {
			if (level.isClientSide() || !(player instanceof ServerPlayer p)) return InteractionResult.PASS;
			String kind = kind(p.getItemInHand(hand));
			if (kind.isEmpty() || hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
			GiantEntity g = p.level().getEntities(GiantFriendMod.GIANT, x -> !x.isSister() && !x.entityTags().contains(Extras.TWIN_TAG))
					.stream().findFirst().orElse(null);
			if (g == null) p.sendOverlayMessage(Component.literal("📵 אין תשובה... היא רחוקה מדי"));
			else if (kind.equals("phone")) {
				g.setBoss(p);
				g.dropFromSky();
			} else if (kind.equals("hat")) {
				g.setBoss(p);
				MorePowers.chat(g, p, " תעופי איתי ");
			}
			return InteractionResult.SUCCESS;
		});
	}

	private static String kind(ItemStack s) {
		CustomData d = s.get(DataComponents.CUSTOM_DATA);
		return d == null ? "" : d.copyTag().getStringOr(ITEM, "");
	}

	private static ItemStack item(Item item, String kind, String name) {
		ItemStack s = new ItemStack(item);
		CompoundTag tag = new CompoundTag();
		tag.putString(ITEM, kind);
		s.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
		s.set(DataComponents.CUSTOM_NAME, Component.literal(name));
		return s;
	}

	private static void give(ServerPlayer p, ItemStack s) {
		if (!p.getInventory().add(s)) p.spawnAtLocation(p.level(), s);
	}

	static boolean chat(GiantEntity g, ServerPlayer p, String t) {
		if (has(t, "ללכת את האחות", "את האחות ללכת", "teach the sister to walk")) withSister(g, p, new Walking());
		else if (has(t, "אחות לכיס", "אחות בכיס", "sister in my pocket")) withSister(g, p, new Pocket());
		else if (has(t, "תצאי מהכיס", "out of the pocket") && Activity.of(p) instanceof Pocket) Activity.stop(p);
		else if (has(t, "שיעורי בית", "homework")) withSister(g, p, new Homework());
		else if (has(t, "שטויות", "mischief")) withSister(g, p, new Mischief());
		else if (has(t, "טלפון קסם", "תני לי טלפון", "magic phone", "give me a phone")) {
			give(p, item(Items.CLOCK, "phone", "📱 הטלפון של הענקית"));
			g.say("📱 הנה טלפון! קליק ימני ואני מגיעה מכל מקום");
		} else if (has(t, "כובע מעוף", "כובע שגורם", "כובע קסם", "flying hat")) {
			give(p, item(Items.LEATHER_HELMET, "hat", "🎩 כובע מעוף"));
			g.say("🎩 הכובע המעופף! קליק ימני כשהוא ביד ואני עפה איתך");
		} else if (has(t, "מדליות", "medals")) medals(g, p);
		else if (has(t, "תיבת סוד", "תיבת הסוד", "secret box")) {
			p.openMenu(new SimpleMenuProvider((id, inventory, player) -> ChestMenu.threeRows(id, inventory, p.getEnderChestInventory()),
					Component.literal("🤫 תיבת הסוד שלנו")));
			g.say("🤫 תיבת הסוד שלנו... רק אתה יכול לפתוח אותה (היא נשמרת גם בתיבת אנדר)");
		} else return false;
		return true;
	}

	private static void medals(GiantEntity g, ServerPlayer p) {
		Progress f = g.friend(p);
		List<Progress.Achievement> earned = Progress.ALL.stream().filter(a -> f.achievements.contains(a.id())).toList();
		if (earned.isEmpty()) {
			g.say("🏅 עוד אין לך מדליות. תעשה משימות ומשחקים ותקבל!");
			return;
		}
		var inv = p.getInventory();
		for (int i = 0; i < inv.getContainerSize(); i++) if (kind(inv.getItem(i)).equals("medal")) inv.setItem(i, ItemStack.EMPTY);
		for (var a : earned) give(p, item(Items.GOLD_NUGGET, "medal", "🏅 " + a.name()));
		g.say("🏅 הנה " + earned.size() + " מדליות על מה שהשגת! (יש " + Progress.ALL.size() + " בסך הכל)");
	}

	// =============== the little sister ===============

	private abstract static class WithSister extends Activity {
		GiantEntity sister;

		boolean sisterGone() { return sister.isRemoved() || sister.level() != l; }
	}

	private static void withSister(GiantEntity g, ServerPlayer p, WithSister a) {
		GiantEntity s = p.level().getEntities(GiantFriendMod.GIANT, e -> e.isSister() && !e.entityTags().contains(Extras.TWIN_TAG) && e.distanceTo(p) < 100)
				.stream().findFirst().orElse(null);
		if (s == null) {
			g.say("אין פה אחות קטנה 🩵 קודם תכתוב \"תקראי לאחות קטנה\"");
			return;
		}
		a.sister = s;
		Activity.start(g, p, a);
	}

	private static final class Walking extends WithSister {
		private static final int STEPS = 5;
		private int steps;
		private Vec3 spot;

		@Override
		String begin() {
			seconds = 120;
			sister.setNoAi(true);
			next();
			g.say("👣 בוא נלמד אותה ללכת! תעמוד ליד האור הקטן, והיא תבוא אליך צעד צעד");
			return null;
		}

		/** The next place for you to stand: a few blocks further from her. */
		private void next() {
			double a = (steps % 2 == 0 ? 0.5 : -0.5);
			Vec3 d = new Vec3(ahead.getStepX(), 0, ahead.getStepZ()).yRot((float) a);
			spot = sister.position().add(d.scale(6));
		}

		@Override
		boolean tick() {
			if (sisterGone()) return true;
			if (ticks % 10 == 0) l.sendParticles(ParticleTypes.END_ROD, spot.x, p.getY() + 0.5, spot.z, 8, 0.2, 0.5, 0.2, 0.01);
			boolean waiting = Math.hypot(p.getX() - spot.x, p.getZ() - spot.z) < 2.5;
			if (!waiting) return false;
			Vec3 to = spot.subtract(sister.position()).multiply(1, 0, 1);
			if (to.length() > 2.5) {
				// wobbly little steps
				Vec3 step = to.normalize().scale(0.08);
				double wobble = Math.sin(ticks * 0.4) * 0.05;
				float yaw = (float) Math.toDegrees(Math.atan2(-step.x, step.z));
				sister.snapTo(sister.getX() + step.x + wobble, sister.getY(), sister.getZ() + step.z - wobble, yaw, 0);
				sister.yBodyRot = sister.yHeadRot = yaw;
				return false;
			}
			steps++;
			sound(SoundEvents.PLAYER_LEVELUP, 1.6f);
			l.sendParticles(ParticleTypes.HEART, sister.getX(), sister.getY() + sister.getBbHeight(), sister.getZ(), 8, 0.6, 0.4, 0.6, 0);
			if (steps >= STEPS) {
				g.say("🎉 היא הולכת!!! האחות הקטנה למדה ללכת! 👣💕");
				g.progressEvent(p, "לימדנו את האחות ללכת", 12, "sister");
				return true;
			}
			line("👣 " + steps + "/" + STEPS);
			next();
			return false;
		}

		@Override
		void end() { sister.setNoAi(false); }
	}

	private static final class Pocket extends WithSister {
		@Override
		String begin() {
			seconds = 90;
			range = 1000;
			sister.setNoAi(true);
			sister.setInvisible(true);
			sister.setCustomNameVisible(false);
			sister.setSilent(true);
			g.say("🤭 היא מתחבאת בכיס שלך! תראה לבבות. כותבים \"תצאי מהכיס\"");
			return null;
		}

		@Override
		boolean tick() {
			if (sisterGone()) return true;
			sister.noPhysics = true;
			sister.snapTo(p.getX(), p.getY(), p.getZ(), p.getYRot(), 0);
			if (ticks % 30 == 0) l.sendParticles(ParticleTypes.HEART, p.getX(), p.getY() + 1, p.getZ(), 2, 0.3, 0.1, 0.3, 0);
			if (ticks % 200 == 100) line("🩵 מהכיס: " + new String[] {"חם פה!", "אתה הולך מהר!", "יש פה עוגייה?"}[ticks / 200 % 3]);
			return false;
		}

		@Override
		void end() {
			sister.noPhysics = false;
			sister.setInvisible(false);
			sister.setCustomNameVisible(true);
			sister.setSilent(false);
			sister.setNoAi(false);
			sister.snapTo(p.getX() + 2, p.getY(), p.getZ() + 2, p.getYRot(), 0);
			l.sendParticles(ParticleTypes.POOF, sister.getX(), sister.getY() + 1, sister.getZ(), 30, 0.5, 0.8, 0.5, 0.02);
		}
	}

	private static final class Homework extends WithSister {
		private static final int QUESTIONS = 5;
		private int done, answer;

		@Override
		String begin() {
			seconds = 180;
			ask("📚 שיעורי בית! תעזור לאחות הקטנה. כותבים בצ'אט רק את המספר. ");
			return null;
		}

		private void ask(String before) {
			var r = g.getRandom();
			int a = 2 + r.nextInt(9), b = 1 + r.nextInt(8);
			boolean plus = r.nextBoolean() || b > a;
			answer = plus ? a + b : a - b;
			sister.say(before + "כמה זה " + a + (plus ? " ועוד " : " פחות ") + b + "?");
		}

		@Override
		boolean said(String t) {
			String n = t.trim();
			if (!n.matches("\\d{1,3}")) return false;
			if (Integer.parseInt(n) != answer) {
				sister.say("🤔 לא בדיוק... ננסה שוב?");
				return true;
			}
			done++;
			sound(SoundEvents.PLAYER_LEVELUP, 1.4f);
			if (done < QUESTIONS) ask("✅ נכון! (" + done + "/" + QUESTIONS + ") ");
			return true;
		}

		@Override
		boolean tick() {
			if (done < QUESTIONS) return sisterGone();
			sister.say("🌟 סיימנו את כל שיעורי הבית!! תודה! 💕");
			give(new ItemStack(Items.EMERALD, 5));
			g.progressEvent(p, "עזרנו לאחות בשיעורי בית", 10, "sister");
			return true;
		}
	}

	private static final class Mischief extends WithSister {
		private final List<BlockPos> mess = new ArrayList<>();
		private int made;

		@Override
		String begin() {
			seconds = 90;
			Block[] stuff = {Blocks.CARPET.red(), Blocks.CARPET.yellow(), Blocks.CARPET.blue(), Blocks.FLOWER_POT, Blocks.CAKE, Blocks.PUMPKIN};
			var r = g.getRandom();
			for (int tries = 0; tries < 200 && mess.size() < 10; tries++) {
				BlockPos b = at(r.nextInt(13) - 6, r.nextInt(13) - 6, 0);
				if (!mess.contains(b) && l.getBlockState(b.below()).isSolid() && l.getBlockState(b).canBeReplaced() && put(b, stuff[r.nextInt(stuff.length)]))
					mess.add(b.immutable());
			}
			made = mess.size();
			if (made == 0) return "אין פה מקום לעשות בלגן 😅";
			sister.say("😜 היהי! עשיתי בלגן!!");
			g.say("🙈 אוי לא, תראה מה היא עשתה! תשבור את " + made + " הדברים כדי לסדר");
			return null;
		}

		@Override
		boolean breakable(BlockPos pos) { return mess.contains(pos); }

		@Override
		boolean tick() {
			if (ticks % 5 != 0) return false;
			mess.removeIf(b -> l.getBlockState(b).isAir());
			if (!mess.isEmpty()) {
				line("🧹 נשארו " + mess.size());
				return sisterGone();
			}
			g.say("✨ הכל נקי ומסודר! כל הכבוד");
			sister.say("🥺 סליחה... לא אעשה שוב (אולי)");
			give(new ItemStack(Items.COOKIE, 8));
			g.progressEvent(p, "סידרנו את הבלגן של האחות", 8, "sister");
			return true;
		}

		@Override
		void end() { before.clear(); mess.forEach(b -> l.setBlock(b, Blocks.AIR.defaultBlockState(), 2)); }
	}
}
