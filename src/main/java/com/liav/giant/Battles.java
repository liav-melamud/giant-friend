package com.liav.giant;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.projectile.throwableitemprojectile.Snowball;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/**
 * Fights you do together with her: robot invasion, ice and lava bosses, sea monster, giant battle,
 * defending the castle in waves, water balloons, a giant shield, being thrown at monsters and a giant sword.
 * Nothing here breaks or burns blocks.
 */
public final class Battles {
	private Battles() {}

	static final String TAG = "giantfriend_battle";

	private enum Kind { ROBOTS, ICE, LAVA, SEA, GIANT, CASTLE }

	private static final class Fight {
		final Kind kind;
		final GiantEntity g;
		final List<UUID> mobs = new ArrayList<>();
		final Vec3 center;
		int wave, ticks;

		Fight(Kind kind, GiantEntity g, Vec3 center) {
			this.kind = kind;
			this.g = g;
			this.center = center;
		}
	}

	private static final Map<UUID, Fight> fights = new HashMap<>();

	private record Balloons(GiantEntity g, int[] ticks, int[] hits, List<UUID> counted) {}
	private static final Map<UUID, Balloons> balloons = new HashMap<>();

	private record Shield(Vec3 center, int[] ticks) {}
	private static final Map<UUID, Shield> shields = new HashMap<>();

	/** You are flying at a monster along an arc. */
	private record Flight(Vec3 from, Vec3 to, int length, int[] age) {}
	private static final Map<UUID, Flight> thrown = new HashMap<>();

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(Battles::tick);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			for (ServerPlayer p : server.getPlayerList().getPlayers()) clear(p);
			fights.clear();
			balloons.clear();
			shields.clear();
			thrown.clear();
		});
	}

	static boolean ongoing(GiantEntity g) {
		return fights.values().stream().anyMatch(f -> f.g == g);
	}

	// ---------- chat ----------

	/** Returns true if the message was about one of the fights. */
	static boolean chat(GiantEntity g, ServerPlayer p, String t) {
		if (has(t, "עצרי קרב", "עצרי את הקרב", "תפסיקי קרב", "תפסיקי את הקרב", "די לקרב", "stop battle")) {
			clear(p);
			g.orderFollow();
			g.say("עצרתי את הקרב 🏳️");
			return true;
		}
		Kind kind = has(t, "פלישת רובוטים", "רובוטים", "robot") ? Kind.ROBOTS
				: has(t, "בוס קרח", "ice boss") ? Kind.ICE
				: has(t, "בוס לבה", "lava boss") ? Kind.LAVA
				: has(t, "מפלצת ים", "מפלצת הים", "sea monster") ? Kind.SEA
				: has(t, "קרב ענקים", "בוס ענק", "giant battle") ? Kind.GIANT
				: has(t, "להגן על הטירה", "הגנה על הטירה", "תגני על הטירה", "גלי זומבים", "zombie waves") ? Kind.CASTLE : null;
		if (kind != null) {
			start(g, p, kind);
			return true;
		}
		if (has(t, "בלוני מים", "קרב מים", "water balloon")) {
			balloons.put(p.getUUID(), new Balloons(g, new int[] {20 * 60}, new int[2], new ArrayList<>()));
			ItemStack ammo = new ItemStack(Items.SNOWBALL, 16);
			ammo.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, Component.literal("🎈 בלון מים"));
			for (int i = 0; i < 4; i++) give(p, ammo.copy());
			g.orderStay();
			g.say("🎈💦 קרב בלוני מים! דקה אחת - תזרוק עליי בלונים, ואני עליך! 😆");
			return true;
		}
		if (has(t, "מגן ענק", "giant shield")) {
			shields.put(p.getUUID(), new Shield(p.position(), new int[] {20 * 120}));
			g.swingNow();
			g.say("🛡️✨ שמתי מגן ענק! אף מפלצת לא נכנסת לעיגול, לשתי דקות");
			return true;
		}
		if (has(t, "תזרקי אותי עליהם", "תזרקי אותי על המפלצ", "throw me at")) {
			throwAt(g, p);
			return true;
		}
		if (has(t, "חרב ענקית", "giant sword")) {
			if (has(t, "תשימי", "תניחי", "בלי", "תורידי", "put away")) {
				g.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
				g.say("שמתי את החרב בצד 🙂");
			} else {
				g.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.NETHERITE_SWORD));
				g.swingNow();
				g.say("⚔️ תראה איזו חרב ענקית! עכשיו אף אחד לא יתעסק איתנו (\"תשימי את החרב הענקית בצד\")");
			}
			return true;
		}
		return false;
	}

	private static boolean has(String t, String... words) {
		for (String w : words) if (t.contains(w)) return true;
		return false;
	}

	private static void give(ServerPlayer p, ItemStack s) {
		if (!p.getInventory().add(s)) p.spawnAtLocation(p.level(), s);
	}

	// ---------- the fights ----------

	private static void start(GiantEntity g, ServerPlayer p, Kind kind) {
		ServerLevel l = p.level();
		if (l.getDifficulty() == Difficulty.PEACEFUL) {
			g.say("העולם על Peaceful 🕊️ אין מפלצות. תשנה את רמת הקושי ונילחם!");
			return;
		}
		clear(p);
		Vec3 look = p.getLookAngle().multiply(1, 0, 1);
		look = look.lengthSqr() < 1e-4 ? new Vec3(0, 0, 1) : look.normalize();
		Fight f = new Fight(kind, g, p.position().add(look.scale(18)));
		fights.put(p.getUUID(), f);
		nextWave(p, f);
		g.say(switch (kind) {
			case ROBOTS -> "🤖 פלישת רובוטים!!! 3 גלים - קדימה, ביחד! ⚔️";
			case ICE -> "🧊 בוס הקרח הגיע!!! זהירות, הוא מקפיא! ⚔️";
			case LAVA -> "🌋 בוס הלבה הגיע!!! נתתי לך הגנה מאש 🔥";
			case SEA -> "🌊 מפלצת הים עלתה!!! קדימה! 🔱";
			case GIANT -> "👹 קרב ענקים!!! הוא ענק כמוני - אני צריכה אותך! 💪";
			case CASTLE -> "🏰 הזומבים תוקפים את הטירה! 4 גלים - תגן איתי! 🛡️";
		});
		g.orderFight(e -> e.entityTags().contains(TAG));
	}

	private static int waves(Kind k) { return k == Kind.ROBOTS ? 3 : k == Kind.CASTLE ? 4 : 1; }

	private static void nextWave(ServerPlayer p, Fight f) {
		ServerLevel l = p.level();
		f.wave++;
		switch (f.kind) {
			case ROBOTS -> {
				for (int i = 0; i < 2 + f.wave * 2; i++) {
					Mob m = spawn(p, f, EntityTypes.ZOMBIE, "🤖 רובוט", 1.2, 40, 3);
					if (m == null) continue;
					wear(m, Items.IRON_BLOCK, Items.IRON_CHESTPLATE, Items.IRON_LEGGINGS, Items.IRON_BOOTS);
				}
			}
			case ICE -> {
				Mob m = spawn(p, f, EntityTypes.STRAY, "🧊 בוס הקרח", 4, 700, 6);
				if (m != null) wear(m, Items.PACKED_ICE, Items.DIAMOND_CHESTPLATE, null, null);
				if (m != null) m.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.BOW));
			}
			case LAVA -> {
				Mob m = spawn(p, f, EntityTypes.HUSK, "🌋 בוס הלבה", 4, 700, 8);
				if (m != null) wear(m, Items.MAGMA_BLOCK, Items.GOLDEN_CHESTPLATE, null, null);
				if (m != null) m.addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE, 20 * 600, 0));
				p.addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE, 20 * 360, 0));
			}
			case SEA -> {
				Mob m = spawn(p, f, EntityTypes.DROWNED, "🌊 מפלצת הים", 5, 900, 8);
				if (m != null) wear(m, Items.PRISMARINE, null, null, null);
				if (m != null) m.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.TRIDENT));
			}
			case GIANT -> {
				Mob m = spawn(p, f, EntityTypes.ZOMBIE, "👹 הענק הרע", 10, 1024, 12);
				if (m != null) wear(m, Items.CARVED_PUMPKIN, Items.NETHERITE_CHESTPLATE, Items.NETHERITE_LEGGINGS, Items.NETHERITE_BOOTS);
			}
			case CASTLE -> {
				for (int i = 0; i < 3 + f.wave * 2; i++) {
					Mob m = spawn(p, f, EntityTypes.ZOMBIE, "🧟 תוקף", f.wave == 4 && i == 0 ? 3 : 1, f.wave == 4 && i == 0 ? 120 : 20, 3);
					if (m != null) wear(m, Items.LEATHER_HELMET, null, null, null);
				}
			}
		}
		if (waves(f.kind) > 1) Progress.title(p, "גל " + f.wave + "/" + waves(f.kind), "⚔️");
	}

	private static Mob spawn(ServerPlayer p, Fight f, EntityType<? extends Mob> type, String name, double scale, double health, double damage) {
		ServerLevel l = p.level();
		Mob m = type.create(l, EntitySpawnReason.TRIGGERED);
		if (m == null) return null;
		var r = p.getRandom();
		double x = f.center.x + r.nextInt(13) - 6, z = f.center.z + r.nextInt(13) - 6;
		int top = l.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, BlockPos.containing(x, 0, z).getX(), BlockPos.containing(x, 0, z).getZ());
		double y = Math.abs(top - f.center.y) < 12 ? top : f.center.y; // not on the roof of a cave
		m.snapTo(x, y, z);
		m.getAttribute(Attributes.SCALE).setBaseValue(scale);
		m.getAttribute(Attributes.MAX_HEALTH).setBaseValue(health);
		m.setHealth((float) health);
		var a = m.getAttribute(Attributes.ATTACK_DAMAGE);
		if (a != null) a.setBaseValue(damage);
		m.setCustomName(Component.literal(name).withStyle(ChatFormatting.RED, ChatFormatting.BOLD));
		m.setCustomNameVisible(scale >= 2);
		m.setPersistenceRequired();
		var steady = m.getAttribute(Attributes.KNOCKBACK_RESISTANCE);
		if (steady != null) steady.setBaseValue(1);
		m.setTarget(p);
		l.addFreshEntity(m);
		m.addTag(TAG);
		m.addTag(Extras.TWIN_TAG); // removed if the world closes in the middle
		l.sendParticles(ParticleTypes.POOF, x, y + 1, z, 20, 0.5, 1, 0.5, 0.05);
		f.mobs.add(m.getUUID());
		return m;
	}

	private static void wear(Mob m, net.minecraft.world.item.Item head, net.minecraft.world.item.Item chest,
			net.minecraft.world.item.Item legs, net.minecraft.world.item.Item feet) {
		EquipmentSlot[] slots = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
		net.minecraft.world.item.Item[] items = {head, chest, legs, feet};
		for (EquipmentSlot s : EquipmentSlot.values()) if (s != EquipmentSlot.BODY && s != EquipmentSlot.SADDLE) m.setDropChance(s, 0);
		for (int i = 0; i < 4; i++) if (items[i] != null) m.setItemSlot(slots[i], new ItemStack(items[i]));
	}

	private static void clear(ServerPlayer p) {
		Fight f = fights.remove(p.getUUID());
		if (f != null)
			for (UUID id : f.mobs) {
				Entity e = p.level().getEntity(id);
				if (e != null) e.discard();
			}
		balloons.remove(p.getUUID());
		shields.remove(p.getUUID());
	}

	private static void tickFight(ServerPlayer p, Fight f) {
		ServerLevel l = p.level();
		f.ticks++;
		if (!p.isAlive()) {
			clear(p);
			f.g.say("אוי לא! 😭 ננצח אותם בפעם הבאה");
			return;
		}
		if (f.ticks % 10 != 0) return;
		List<LivingEntity> alive = new ArrayList<>();
		for (UUID id : f.mobs) if (l.getEntity(id) instanceof LivingEntity e && e.isAlive()) alive.add(e);
		if (alive.isEmpty()) {
			if (f.wave < waves(f.kind)) {
				nextWave(p, f);
				f.g.orderFight(e -> e.entityTags().contains(TAG));
				return;
			}
			fights.remove(p.getUUID());
			Progress.title(p, "🏆 ניצחנו!", "צוות מנצח 💪");
			f.g.say("🎉🎉 ניצחנו ביחד!!! אנחנו הצוות הכי טוב!");
			give(p, new ItemStack(Items.DIAMOND, 5));
			give(p, new ItemStack(Items.GOLDEN_APPLE, 2));
			f.g.progressEvent(p, "ניצחנו ביחד בקרב", 20, "bossKills");
			f.g.orderFollow();
			return;
		}
		if (f.ticks > 20 * 360) {
			clear(p);
			f.g.say("הם ברחו 😤 פחדנים!");
			f.g.orderFollow();
			return;
		}
		for (LivingEntity e : alive) {
			if (e.distanceTo(p) > 40) e.teleportTo(f.center.x, p.getY(), f.center.z); // ran or flew off - bring it back
			if (e instanceof Mob m && (m.getTarget() == null || !m.getTarget().isAlive())) m.setTarget(p);
			double h = e.getBbHeight() / 2;
			if (f.kind == Kind.ICE) {
				l.sendParticles(ParticleTypes.SNOWFLAKE, e.getX(), e.getY() + h, e.getZ(), 20, 1.5, h, 1.5, 0.02);
				if (p.distanceTo(e) < 10) p.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 40, 1));
			} else if (f.kind == Kind.LAVA) {
				l.sendParticles(ParticleTypes.FLAME, e.getX(), e.getY() + h, e.getZ(), 25, 1.2, h, 1.2, 0.02);
				l.sendParticles(ParticleTypes.LAVA, e.getX(), e.getY() + 0.3, e.getZ(), 4, 1, 0.1, 1, 0);
			} else if (f.kind == Kind.SEA) {
				l.sendParticles(ParticleTypes.SPLASH, e.getX(), e.getY() + h, e.getZ(), 40, 2, h, 2, 0.1);
			}
		}
	}

	// ---------- water balloons ----------

	private static boolean tickBalloons(ServerPlayer p, Balloons b) {
		ServerLevel l = p.level();
		GiantEntity g = b.g();
		int left = --b.ticks()[0];
		for (Snowball s : l.getEntitiesOfClass(Snowball.class, g.getBoundingBox().inflate(1.5))) {
			if (s.getOwner() != p || b.counted().contains(s.getUUID())) continue;
			b.counted().add(s.getUUID());
			b.hits()[0]++;
			l.sendParticles(ParticleTypes.SPLASH, s.getX(), s.getY(), s.getZ(), 80, 0.6, 0.6, 0.6, 0.2);
			s.discard();
		}
		if (left % 80 == 0 && left > 0 && g.distanceTo(p) < 64) {
			g.swingNow();
			if (p.getRandom().nextBoolean()) {
				b.hits()[1]++;
				l.sendParticles(ParticleTypes.SPLASH, p.getX(), p.getY() + 1.5, p.getZ(), 120, 0.5, 0.8, 0.5, 0.2);
				l.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.GENERIC_SPLASH, SoundSource.PLAYERS, 1.5f, 1.2f);
				p.sendOverlayMessage(Component.literal("💦 נרטבת!  אתה " + b.hits()[0] + " : " + b.hits()[1] + " היא"));
			}
		}
		if (left > 0 && g.isAlive()) return false;
		g.say("🎈 נגמר! אתה פגעת " + b.hits()[0] + " פעמים ואני " + b.hits()[1] + (b.hits()[0] > b.hits()[1] ? " - ניצחת!! 🏆" : " - ניצחתי! 😜"));
		return true;
	}

	// ---------- the giant shield ----------

	private static boolean tickShield(ServerPlayer p, Shield s) {
		ServerLevel l = p.level();
		int left = --s.ticks()[0];
		double r = 14;
		if (left % 10 == 0) {
			for (int i = 0; i < 48; i++) {
				double a = i * Math.PI / 24;
				for (int y = 0; y <= 4; y += 2)
					l.sendParticles(ParticleTypes.END_ROD, s.center().x + Math.cos(a) * r, s.center().y + y, s.center().z + Math.sin(a) * r, 1, 0, 0, 0, 0);
			}
		}
		if (left % 4 == 0)
			for (LivingEntity e : l.getEntitiesOfClass(LivingEntity.class,
					new net.minecraft.world.phys.AABB(s.center(), s.center()).inflate(r + 1, 10, r + 1), x -> x.isAlive() && x instanceof Enemy)) {
				Vec3 away = e.position().subtract(s.center()).multiply(1, 0, 1);
				if (away.length() > r) continue;
				away = away.lengthSqr() < 0.01 ? new Vec3(1, 0, 0) : away.normalize();
				e.setDeltaMovement(away.x * 1.2, 0.4, away.z * 1.2);
				e.needsSync = true;
			}
		if (left > 0) return false;
		p.sendOverlayMessage(Component.literal("🛡 המגן נגמר"));
		return true;
	}

	// ---------- she throws you at them ----------

	private static void throwAt(GiantEntity g, ServerPlayer p) {
		ServerLevel l = p.level();
		Mob target = l.getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(48), e -> e.isAlive() && e instanceof Enemy)
				.stream().min(java.util.Comparator.comparingDouble(e -> e.distanceToSqr(p))).orElse(null);
		if (target == null) {
			g.say("אין פה מפלצות לזרוק אותך עליהן 🤷‍♀️");
			return;
		}
		p.stopRiding();
		int length = (int) Math.max(12, Math.min(50, p.distanceTo(target) / 1.1));
		p.addEffect(new MobEffectInstance(MobEffects.RESISTANCE, 20 * 6, 4));
		g.swingNow();
		thrown.put(p.getUUID(), new Flight(p.position(), target.position(), length, new int[1]));
		g.say("אחת, שתיים, שלוש... 🚀 עוף עליהם!!");
	}

	private static boolean tickThrown(ServerPlayer p, Flight f) {
		int age = ++f.age()[0];
		p.resetFallDistance();
		if (age <= f.length() && p.isAlive()) {
			double s = age / (double) f.length();
			Vec3 next = f.from().lerp(f.to(), s).add(0, 6 * Math.sin(Math.PI * s), 0);
			p.setDeltaMovement(next.subtract(p.position()));
			p.connection.send(new net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket(p));
			return false;
		}
		p.setDeltaMovement(Vec3.ZERO);
		p.connection.send(new net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket(p));
		ServerLevel l = p.level();
		p.resetFallDistance();
		l.sendParticles(ParticleTypes.EXPLOSION, p.getX(), p.getY() + 0.5, p.getZ(), 6, 2, 0.5, 2, 0);
		l.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.GENERIC_EXPLODE.value(), SoundSource.PLAYERS, 1.5f, 1f);
		for (Mob m : l.getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(6), e -> e instanceof Enemy && e.isAlive())) {
			m.hurtServer(l, l.damageSources().playerAttack(p), 30f);
			Vec3 away = m.position().subtract(p.position()).multiply(1, 0, 1).normalize();
			m.setDeltaMovement(away.x, 0.8, away.z);
			m.needsSync = true;
		}
		return true;
	}

	// ---------- every tick ----------

	private static void tick(MinecraftServer server) {
		for (ServerPlayer p : server.getPlayerList().getPlayers()) {
			UUID id = p.getUUID();
			Fight f = fights.get(id);
			if (f != null) tickFight(p, f);
			Balloons b = balloons.get(id);
			if (b != null && tickBalloons(p, b)) balloons.remove(id);
			Shield s = shields.get(id);
			if (s != null && tickShield(p, s)) shields.remove(id);
			Flight flight = thrown.get(id);
			if (flight != null && tickThrown(p, flight)) thrown.remove(id);
		}
	}
}
