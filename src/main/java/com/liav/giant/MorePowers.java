package com.liav.giant;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** More powers: hers (wings, tunnel, ice, copies, vanishing, the moon, a dragon) and yours when you are giant. */
final class MorePowers {
	private MorePowers() {}

	private static boolean has(String t, String... words) { return Adventures.has(t, words); }

	static boolean chat(GiantEntity g, ServerPlayer p, String t) {
		boolean sister = t.contains("אחות") || t.contains("sister");
		// ---------- hers ----------
		if (has(t, "תעופי עם כנפיים", "תעופי איתי", "fly with wings", "fly with me")) Activity.start(g, p, new Wings());
		else if (has(t, "תחפרי מנהרה", "מנהרה בלייזר", "dig a tunnel")) tunnel(g, p);
		else if (has(t, "תקפיאי את האגם", "תקפיאי אגם", "להקפיא אגם", "freeze the lake")) Activity.start(g, p, new Ice());
		else if (has(t, "תשכפלי את עצמך", "שכפלי את עצמך", "clone yourself")) Activity.start(g, p, new Copies());
		else if (!sister && has(t, "תיעלמי ותופיעי", "תיעלמי", "disappear")) Activity.start(g, p, new Vanish());
		else if (has(t, "תזיזי את הירח", "להזיז את הירח", "move the moon")) {
			g.weather("time add 24000"); // a new night: the moon changes shape
			g.weather("time set midnight");
			g.say("🌙👆 הזזתי את הירח! תסתכל למעלה - הוא שינה צורה");
		} else if (has(t, "תרכבי על דרקון", "לרכוב על דרקון", "ride a dragon")) Activity.start(g, p, new Dragon());
		// ---------- yours, when you are big ----------
		else if (has(t, "קוטף ענן", "לקטוף ענן", "grab a cloud")) giantOnly(g, p, () -> Activity.start(g, p, new Cloud()));
		else if (has(t, "יד כגשר", "אני עושה גשר", "hand bridge")) giantOnly(g, p, () -> Activity.start(g, p, new Bridge()));
		else if (has(t, "מוריד את הסירה", "להוריד את הסירה", "put the boat down")) g.say("אין לך סירה ביד 🤷‍♀️");
		else if (has(t, "מרים סירה", "להרים סירה", "lift a boat")) giantOnly(g, p, () -> Activity.start(g, p, new HeldBoat()));
		else if (has(t, "ישן על ההר", "לישון על ההר", "sleep on the mountain")) giantOnly(g, p, () -> Activity.start(g, p, new Sleep()));
		else if (has(t, "טביעת רגל", "footprint lake")) giantOnly(g, p, () -> footprint(g, p));
		else return false;
		return true;
	}

	private static void giantOnly(GiantEntity g, ServerPlayer p, Runnable r) {
		if (p.getScale() < 3) g.say("בשביל זה צריך להיות ענק 💪 תכתוב \"תגדילי אותי\"");
		else r.run();
	}

	// =============== hers ===============

	private static final class Wings extends Activity {
		private Vec3 centre;

		@Override
		String begin() {
			seconds = 40;
			range = 120;
			centre = g.position();
			g.orderHold();
			g.setHovering(true);
			g.say("🪽 תחזיק חזק! אנחנו עפים!");
			return null;
		}

		@Override
		boolean tick() {
			double t = ticks / (20.0 * 35);
			double up = 22 * Math.max(0, Math.min(1, Math.min(t * 4, (1 - t) * 4)));
			double a = t * Math.PI * 2;
			g.setHovering(true);
			g.setPos(centre.x + Math.sin(a) * 16, centre.y + up, centre.z + (1 - Math.cos(a)) * 16);
			g.setYRot((float) Math.toDegrees(-a) + 90);
			if (ticks % 3 == 0) {
				double h = g.getBbHeight(), flap = Math.sin(ticks * 0.3) * 0.2;
				for (int side : new int[] {-1, 1})
					for (int i = 1; i <= 8; i++) {
						double yaw = Math.toRadians(g.yBodyRot);
						l.sendParticles(ParticleTypes.END_ROD, g.getX() + Math.cos(yaw) * side * i * h * 0.07,
								g.getY() + h * (0.6 + i * (0.03 + flap * 0.1)), g.getZ() + Math.sin(yaw) * side * i * h * 0.07, 1, 0, 0, 0, 0);
					}
			}
			return t >= 1;
		}

		@Override
		void end() {
			g.setHovering(false);
			g.orderPutDown();
			p.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 20 * 15, 0));
			g.say("🪽 נחתנו! איזו טיסה!");
		}
	}

	private static void tunnel(GiantEntity g, ServerPlayer p) {
		ServerLevel l = p.level();
		Direction fwd = p.getDirection(), side = fwd.getClockWise();
		BlockPos from = p.blockPosition().relative(fwd, 2);
		Builder.record();
		int n = 0;
		for (int f = 0; f < 24; f++) {
			for (int s = -1; s <= 1; s++)
				for (int y = 0; y < 3; y++) {
					BlockPos b = from.relative(fwd, f).relative(side, s).above(y);
					BlockState st = l.getBlockState(b);
					if (st.isAir() || !st.getFluidState().isEmpty() || st.getDestroySpeed(l, b) < 0 || st.is(Blocks.OBSIDIAN)
							|| st.hasBlockEntity() || GardenLock.protects(p, b)) continue;
					Builder.set(l, b, Blocks.AIR.defaultBlockState());
					n++;
				}
			BlockPos under = from.relative(fwd, f).below();
			if (f % 6 == 3 && l.getBlockState(under).isSolid() && l.getBlockState(under.above()).isAir()) Builder.set(l, under.above(), Blocks.TORCH.defaultBlockState());
			l.sendParticles(ParticleTypes.FLAME, from.getX() + 0.5 + fwd.getStepX() * f, from.getY() + 1.5, from.getZ() + 0.5 + fwd.getStepZ() * f, 3, 0.2, 0.2, 0.2, 0.01);
		}
		History.push(l, Builder.stopRecord());
		g.swingNow();
		g.say(n == 0 ? "אין פה מה לחפור 🤷‍♀️ תסתכל על קיר או גבעה" : "🔴 זזזאפ! חפרתי מנהרה (\"תבטלי\" מחזיר)");
	}

	private static final class Ice extends Activity {
		@Override
		String begin() {
			seconds = 90;
			range = 70;
			BlockPos c = p.blockPosition();
			for (BlockPos b : BlockPos.betweenClosed(c.offset(-18, -5, -18), c.offset(18, 3, 18)))
				if (l.getBlockState(b).is(Blocks.WATER) && l.getBlockState(b.above()).isAir()) put(b.immutable(), Blocks.PACKED_ICE);
			if (before.isEmpty()) return "אין פה אגם או מים להקפיא 💧";
			p.addEffect(new MobEffectInstance(MobEffects.SPEED, 20 * 90, 2));
			g.say("❄️ פוווו... הקפאתי את המים! החלקה על הקרח! ⛸️");
			return null;
		}

		@Override
		boolean tick() { return false; }

		@Override
		void end() {
			p.removeEffect(MobEffects.SPEED);
			g.say("💧 הקרח נמס");
		}
	}

	private static final class Copies extends Activity {
		private final List<GiantEntity> copies = new ArrayList<>();

		@Override
		String begin() {
			seconds = 25;
			for (int i = 0; i < 3; i++) {
				double a = Math.PI * 2 * (i + 1) / 4;
				GiantEntity c = spawn(GiantFriendMod.GIANT, g.position().add(Math.cos(a) * 8, 0, Math.sin(a) * 8));
				if (c == null) continue;
				c.setNoAi(true);
				c.setSize(g.size());
				c.setOutfit(i == 0 ? 2 : i == 1 ? 4 : 1);
				c.setCustomName(net.minecraft.network.chat.Component.literal("ענקית " + (i + 2)));
				copies.add(c);
				l.sendParticles(ParticleTypes.POOF, c.getX(), c.getY() + 4, c.getZ(), 60, 2, 3, 2, 0.05);
			}
			g.say("👯 עכשיו יש ארבע ממני!! מי האמיתית? 😆 (קליק ימני על זאת שאתה חושב)");
			return copies.isEmpty() ? "לא הצלחתי להשתכפל 😅" : null;
		}

		@Override
		boolean useEntity(Entity e) {
			if (e == g) g.say("✅ כן!! זאת אני האמיתית! איך ידעת? 💕");
			else if (copies.contains(e)) {
				g.say("❌ לא אני! אני כאן 😜");
				l.sendParticles(ParticleTypes.POOF, e.getX(), e.getY() + 4, e.getZ(), 60, 2, 3, 2, 0.05);
				copies.remove(e);
				e.discard();
			} else return false;
			return true;
		}

		@Override
		boolean tick() {
			for (GiantEntity c : copies) {
				float yaw = (float) Math.toDegrees(Math.atan2(c.getX() - p.getX(), p.getZ() - c.getZ()));
				c.setYRot(yaw);
				c.yBodyRot = c.yHeadRot = yaw;
				if (ticks % 30 == 0) c.swingNow();
			}
			return false;
		}
	}

	private static final class Vanish extends Activity {
		@Override
		String begin() {
			seconds = 12;
			g.say("✨ פוף! נעלמתי...");
			l.sendParticles(ParticleTypes.POOF, g.getX(), g.getY() + g.getBbHeight() / 2, g.getZ(), 120, 2, 3, 2, 0.05);
			g.setInvisible(true);
			return null;
		}

		@Override
		boolean tick() {
			if (ticks < 20 * 5) return false;
			Vec3 look = p.getLookAngle().multiply(1, 0, 1).normalize();
			Vec3 to = p.position().add(look.scale(g.getBbWidth() / 2 + 3));
			g.snapTo(to.x, p.getY(), to.z, p.getYRot() + 180, 0);
			return true;
		}

		@Override
		void end() {
			g.setInvisible(false);
			l.sendParticles(ParticleTypes.POOF, g.getX(), g.getY() + g.getBbHeight() / 2, g.getZ(), 120, 2, 3, 2, 0.05);
			g.say("🙌 בּוּ!! הופעתי 😄");
		}
	}

	private static final class Dragon extends Activity {
		private EnderDragon dragon;
		private double sizeBefore;
		private Vec3 centre;

		@Override
		String begin() {
			seconds = 40;
			range = 150;
			centre = start.add(0, 18, 0);
			dragon = spawn(EntityTypes.ENDER_DRAGON, centre);
			if (dragon == null) return "הדרקון לא בא 😕";
			dragon.setNoAi(true);
			dragon.setPermanentlyInvulnerable(true);
			dragon.setSilent(true);
			sizeBefore = g.size();
			g.setSize(3);
			g.say("🐉 הדרקון שלי!! תראה אותי רוכבת!");
			return null;
		}

		@Override
		boolean tick() {
			double a = ticks / 100.0 * Math.PI;
			double x = centre.x + Math.sin(a) * 22, y = centre.y + Math.sin(a * 2) * 4, z = centre.z + Math.cos(a) * 22;
			float yaw = (float) Math.toDegrees(-a) + 90; // a dragon's nose is behind its yaw
			dragon.snapTo(x, y, z, yaw, 0);
			g.setHovering(true);
			g.setPos(x, y + 2.5, z);
			if (ticks % 80 == 1) g.say(new String[] {"וואוווו! 😆", "יותר מהר!! 🐉", "אני רואה את כל העולם!"}[ticks / 80 % 3]);
			return ticks >= 20 * 35;
		}

		@Override
		void end() {
			g.setHovering(false);
			g.setSize(sizeBefore);
			g.snapTo(start.x + 8, start.y, start.z, 0, 0);
			g.say("🐉 איזו רכיבה! ביי דרקון 👋");
		}
	}

	// =============== yours ===============

	private static final class Cloud extends Activity {
		private Vec3 at, speed;

		@Override
		String begin() {
			seconds = 12;
			range = 200;
			at = p.getEyePosition().add(p.getLookAngle().scale(p.getScale()));
			speed = p.getLookAngle().scale(0.9);
			line("☁️ תפסת ענן... וזרקת!");
			return null;
		}

		@Override
		boolean tick() {
			if (ticks < 120) at = at.add(speed);
			l.sendParticles(ParticleTypes.CLOUD, at.x, at.y, at.z, 40, 1.6, 0.6, 1.6, 0.01);
			// it stops where it hits something and rains there
			if (ticks < 120 && !l.getBlockState(BlockPos.containing(at)).isAir()) ticks = 120;
			if (ticks >= 120) {
				l.sendParticles(ParticleTypes.RAIN, at.x, at.y - 1, at.z, 60, 2.5, 1, 2.5, 0);
				l.sendParticles(ParticleTypes.SPLASH, at.x, at.y - 2, at.z, 40, 2.5, 0.5, 2.5, 0.1);
				BlockPos c = BlockPos.containing(at);
				if (ticks % 10 == 0)
					for (BlockPos b : BlockPos.betweenClosed(c.offset(-3, -4, -3), c.offset(3, 2, 3)))
						if (l.getBlockState(b).is(Blocks.FIRE)) l.removeBlock(b.immutable(), false);
			}
			return ticks >= 200;
		}
	}

	private static final class Bridge extends Activity {
		@Override
		String begin() {
			seconds = 60;
			BlockPos from = p.blockPosition().below();
			for (int f = 1; f <= 30; f++)
				for (int s = -1; s <= 1; s++) put(from.relative(ahead, f).relative(right, s), Blocks.CONCRETE.pink());
			if (before.isEmpty()) return "אין פה מעל מה לעשות גשר 🌉 תעמוד מול נהר או בור";
			g.say("🌉✋ שמת את היד כגשר! אפשר לעבור (דקה)");
			return null;
		}

		@Override
		boolean tick() { return false; }
	}

	/** The boat (with whoever is in it) rides along in your hand. */
	private static final class HeldBoat extends Activity {
		private Entity boat;

		@Override
		String begin() {
			seconds = 60;
			range = 2000;
			var boats = l.getEntitiesOfClass(net.minecraft.world.entity.vehicle.boat.AbstractBoat.class, p.getBoundingBox().inflate(24),
					e -> e.getVehicle() == null);
			if (!boats.isEmpty()) boat = boats.get(0);
			else {
				// no boat around: here is one, with a passenger (both disappear afterwards)
				boat = spawn(EntityTypes.OAK_BOAT, start);
				Entity friend = spawn(EntityTypes.PIG, start);
				if (boat == null) return "לא מצאתי סירה 😕";
				if (friend != null) friend.startRiding(boat, true, true);
			}
			boat.setNoGravity(true);
			g.say("⛵💪 הרמת סירה עם כל מי שבתוכה! (\"אני מוריד את הסירה\")");
			return null;
		}

		@Override
		boolean tick() {
			if (boat.isRemoved()) return true;
			double s = p.getScale(), yaw = Math.toRadians(p.getYRot());
			Vec3 fwd = new Vec3(-Math.sin(yaw), 0, Math.cos(yaw)), side = new Vec3(-fwd.z, 0, fwd.x);
			Vec3 at = p.position().add(fwd.scale(0.55 * s)).add(side.scale(0.3 * s)).add(0, 1.0 * s, 0);
			boat.setDeltaMovement(Vec3.ZERO);
			boat.snapTo(at.x, at.y, at.z, p.getYRot(), 0);
			return false;
		}

		@Override
		boolean said(String t) {
			if (!has(t, "מוריד את הסירה", "להוריד את הסירה", "put the boat down")) return false;
			Activity.stop(p);
			g.say("⛵ הנחת את הסירה בעדינות");
			return true;
		}

		@Override
		void end() {
			if (boat == null || boat.isRemoved()) return;
			Vec3 front = p.position().add(p.getLookAngle().multiply(1, 0, 1).normalize().scale(p.getBbWidth() / 2 + 2));
			boat.setNoGravity(false);
			boat.snapTo(front.x, p.getY() + 0.5, front.z, p.getYRot(), 0);
		}
	}

	private static final class Sleep extends Activity {
		@Override
		String begin() {
			seconds = 15;
			g.weather("time set night");
			p.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, 20 * 9, 0));
			p.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 20 * 9, 6));
			g.say("🏔️😴 ההר הוא הכרית שלך... לילה טוב ענק קטן");
			return null;
		}

		@Override
		boolean tick() {
			if (ticks % 20 == 0) {
				line("💤 " + "Z".repeat(1 + ticks / 20 % 4));
				l.sendParticles(ParticleTypes.CLOUD, p.getX(), p.getEyeY() + 1, p.getZ(), 6, 0.3, 0.3, 0.3, 0.01);
			}
			return ticks >= 20 * 9;
		}

		@Override
		void end() {
			g.weather("time set day");
			p.setHealth(p.getMaxHealth());
			g.say("☀️ בוקר טוב! ישנת על הר שלם 😄 כל הלבבות חזרו");
		}
	}

	private static void footprint(GiantEntity g, ServerPlayer p) {
		ServerLevel l = p.level();
		Direction fwd = p.getDirection(), side = fwd.getClockWise();
		int k = (int) Math.max(2, Math.min(4, p.getScale() / 8));
		BlockPos c = p.blockPosition().below().relative(fwd, (int) (p.getBbWidth() / 2) + 3 + 3 * k);
		Builder.record();
		int n = 0;
		// a sole, a gap, and five toes
		for (int f = -4 * k; f <= 6 * k; f++)
			for (int s = -3 * k; s <= 3 * k; s++) {
				double fx = (double) f / k, sx = (double) s / k;
				boolean sole = fx * fx / 14 + sx * sx / 6.5 <= 1;
				boolean toe = false;
				for (int i = -2; i <= 2; i++) toe |= Math.hypot(fx - (5.2 - Math.abs(i) * 0.35), sx - i * 1.2) < 0.65;
				if (!sole && !toe) continue;
				BlockPos top = c.relative(fwd, f).relative(side, s);
				BlockState st = l.getBlockState(top);
				if (!st.isSolid() || st.hasBlockEntity() || st.getDestroySpeed(l, top) < 0 || GardenLock.protects(p, top)
						|| !l.getBlockState(top.above()).canBeReplaced() || !l.getBlockState(top.below()).isSolid()) continue;
				Builder.set(l, top.above(), Blocks.AIR.defaultBlockState());
				Builder.set(l, top, Blocks.WATER.defaultBlockState());
				n++;
			}
		History.push(l, Builder.stopRecord());
		l.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.GENERIC_SPLASH, SoundSource.PLAYERS, 1f, 0.6f);
		g.say(n == 0 ? "פה אי אפשר להשאיר טביעה 🦶 תעמוד מול אדמה שטוחה" : "🦶💧 הטביעה שלך נהייתה אגם! (\"תבטלי\" מחזיר)");
	}
}
