package com.liav.giant;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * YOUR powers when you're big: roar, blow, clap, ground stomp, pick up mobs and throw them, uproot trees,
 * laser eyes, dig a pool, fly, a size wand, a meteor shower and treasure glasses.
 */
public final class BigPowers {
	private BigPowers() {}

	/** From this size on you count as big enough for the loud powers. */
	private static final double BIG = 3;
	private static final String WAND = "giantfriend_wand";

	private record Held(Mob mob, boolean hadNoAi, long since) {}

	private static final Map<UUID, Held> holding = new HashMap<>();
	private static final Map<UUID, Double> fallTop = new HashMap<>();
	private static final Map<UUID, Integer> meteors = new HashMap<>();
	private static final Map<UUID, Integer> glasses = new HashMap<>();
	private static final Map<UUID, List<Entity>> marks = new HashMap<>();

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(BigPowers::tick);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			holding.values().forEach(BigPowers::release);
			marks.values().forEach(l -> l.forEach(Entity::discard));
			holding.clear();
			marks.clear();
			meteors.clear();
			glasses.clear();
			fallTop.clear();
		});
		UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
			if (hand != InteractionHand.MAIN_HAND || level.isClientSide() || !(player instanceof ServerPlayer p)) return InteractionResult.PASS;
			return pickUp(p, entity) ? InteractionResult.SUCCESS : InteractionResult.PASS;
		});
		UseItemCallback.EVENT.register((player, level, hand) -> {
			ItemStack held = player.getItemInHand(hand);
			if (!isWand(held)) return InteractionResult.PASS;
			if (player instanceof ServerPlayer p) useWand(p);
			return InteractionResult.SUCCESS;
		});
	}

	// ---------- chat ----------

	/** Returns true if the message was one of your powers. */
	static boolean chat(GiantEntity g, ServerPlayer p, String t) {
		ServerLevel l = p.level();
		if (has(t, "הכוחות שלי", "my powers")) {
			g.say("💪 הכוחות שלך: \"אני שואג\" · \"אני נושף\" · \"מוחא כף\" · \"אני מקטין מפלצות\" · \"אני עוקר עץ\" · \"עיני לייזר\" · "
					+ "\"אני חופר בריכה\" · \"אני רוצה לעוף\" · \"שרביט\" · \"מטר כוכבים\" · \"משקפי אוצרות\" · "
					+ "וכשאתה גדול: קליק ימני על חיה עם יד ריקה מרים אותה, ו-Shift זורק");
			return true;
		}
		if (has(t, "אני שואג", "שאגה שלי", "i roar")) {
			if (tooSmall(g, p)) return true;
			sound(p, SoundEvents.RAVAGER_ROAR, 5f, 0.6f);
			int n = shove(p, 8 + p.getScale() * 3, 1.6, 0.6, false);
			g.say(n == 0 ? "🦖 איזו שאגה!!! 😲" : "🦖 איזו שאגה!!! " + n + " מפלצות עפו!");
			return true;
		}
		if (has(t, "אני נושף", "נשיפה", "i blow")) {
			if (tooSmall(g, p)) return true;
			sound(p, SoundEvents.ENDER_DRAGON_FLAP, 4f, 0.5f);
			Vec3 look = p.getLookAngle();
			for (int i = 1; i < 30; i++) {
				Vec3 at = p.getEyePosition().add(look.scale(i * Math.max(1, p.getScale() / 8)));
				l.sendParticles(ParticleTypes.CLOUD, at.x, at.y, at.z, 4, i * 0.1, i * 0.1, i * 0.1, 0.02);
			}
			int n = shove(p, 12 + p.getScale() * 3, 2.4, 0.5, true);
			g.say("💨 פוּוּוּוּ! " + (n == 0 ? "איזו רוח!" : n + " עפו ברוח!"));
			return true;
		}
		if (has(t, "מוחא כף", "מחיאת כף", "i clap")) {
			if (tooSmall(g, p)) return true;
			sound(p, SoundEvents.LIGHTNING_BOLT_THUNDER, 6f, 1.2f);
			int n = shove(p, 10 + p.getScale() * 3, 1.0, 0.9, false);
			g.say("👏 בּוּם! רעם!" + (n == 0 ? "" : " " + n + " מפלצות נבהלו ועפו!"));
			return true;
		}
		if (has(t, "מקטין מפלצות", "תקטין מפלצות", "להקטין מפלצות", "shrink monsters")) {
			int n = 0;
			for (Mob m : l.getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(32), e -> e instanceof Enemy && e.isAlive())) {
				var s = m.getAttribute(Attributes.SCALE);
				var a = m.getAttribute(Attributes.ATTACK_DAMAGE);
				if (s == null) continue;
				s.setBaseValue(0.25);
				if (a != null) a.setBaseValue(0.5);
				l.sendParticles(ParticleTypes.WITCH, m.getX(), m.getY() + 0.5, m.getZ(), 15, 0.3, 0.3, 0.3, 0);
				n++;
			}
			g.say(n == 0 ? "אין פה מפלצות להקטין 🤷‍♀️" : "🔬 " + n + " מפלצות נהיו זעירות! חחח 😂");
			return true;
		}
		if (has(t, "עוקר עץ", "תעקור עץ", "לעקור עץ", "uproot")) {
			int n = uproot(p);
			g.say(n == 0 ? "תסתכל על גזע של עץ ואז תכתוב שוב 🌳" : "🌳 וואו, עקרת עץ שלם! (" + n + " בולי עץ)");
			return true;
		}
		if (has(t, "לייזר", "laser")) {
			int n = laser(p);
			g.say(n < 0 ? "תסתכל על משהו קרוב יותר ואז תכתוב שוב 👀" : "🔴👀 זזזזאפ! עיני לייזר! (" + n + " בלוקים)");
			return true;
		}
		if (has(t, "חופר בריכה", "תחפור בריכה", "לחפור בריכה", "dig a pool")) {
			g.say(pool(p) ? "🏊 חפרת בריכה! קפוץ למים!" : "תסתכל על הרצפה במקום פנוי ואז תכתוב שוב 👀");
			return true;
		}
		if (has(t, "די לעוף", "תפסיק לעוף", "להפסיק לעוף", "stop flying")) {
			if (!p.isCreative() && !p.isSpectator()) {
				p.getAbilities().mayfly = false;
				p.getAbilities().flying = false;
				p.onUpdateAbilities();
				p.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.SLOW_FALLING, 20 * 15, 0));
			}
			g.say("נחתת 🛬");
			return true;
		}
		if (has(t, "אני רוצה לעוף", "תן לי לעוף", "תני לי לעוף", "i want to fly")) {
			p.getAbilities().mayfly = true;
			p.onUpdateAbilities();
			g.say("🕊️ אתה יכול לעוף! לוחצים רווח פעמיים (\"די לעוף\" כדי להפסיק)");
			return true;
		}
		if (has(t, "שרביט", "size wand")) {
			ItemStack wand = new ItemStack(Items.BLAZE_ROD);
			CompoundTag tag = new CompoundTag();
			tag.putBoolean(WAND, true);
			wand.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
			wand.set(DataComponents.CUSTOM_NAME, Component.literal("🪄 שרביט הגדלים"));
			wand.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
			if (!p.getInventory().add(wand)) p.spawnAtLocation(l, wand);
			g.say("🪄 הנה שרביט הגדלים! קליק ימני = אתה גדל, Shift + קליק ימני = אתה קטן");
			return true;
		}
		if (has(t, "מטר כוכבים", "גשם כוכבים", "meteor shower")) {
			meteors.put(p.getUUID(), 20 * 20);
			g.weather("time set midnight");
			g.weather("weather clear");
			g.say("🌠 תסתכל למעלה! מטר כוכבים! תבקש משאלה ✨");
			return true;
		}
		if (has(t, "משקפי אוצרות", "משקפיים", "treasure glasses")) {
			int n = glasses(p);
			g.say(n == 0 ? "🤓 הרכבת משקפיים... אין אוצרות קרוב לפה. תנסה עמוק יותר" : "🤓 משקפי אוצרות! אתה רואה " + n + " אוצרות זוהרים דרך הקירות, לחצי דקה ✨");
			return true;
		}
		return false;
	}

	private static boolean has(String t, String... words) {
		for (String w : words) if (t.contains(w)) return true;
		return false;
	}

	private static boolean tooSmall(GiantEntity g, ServerPlayer p) {
		if (p.getScale() >= BIG) return false;
		g.say("בשביל זה אתה צריך להיות גדול! 💪 תכתוב \"תעשי אותי בגודל 10\"");
		return true;
	}

	private static void sound(ServerPlayer p, net.minecraft.sounds.SoundEvent s, float volume, float pitch) {
		p.level().playSound(null, p.getX(), p.getY(), p.getZ(), s, SoundSource.PLAYERS, volume, pitch);
	}

	/** Pushes the monsters away from you. cone = only the ones in front of you. */
	private static int shove(ServerPlayer p, double range, double side, double up, boolean cone) {
		ServerLevel l = p.level();
		Vec3 look = p.getLookAngle().multiply(1, 0, 1).normalize();
		int n = 0;
		for (LivingEntity e : l.getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(range),
				e -> e.isAlive() && e instanceof Enemy)) {
			Vec3 away = e.position().subtract(p.position()).multiply(1, 0, 1);
			if (away.length() > range) continue;
			away = away.normalize();
			if (cone && away.dot(look) < 0.5) continue;
			e.setDeltaMovement(away.x * side, up, away.z * side);
			e.needsSync = true;
			l.sendParticles(ParticleTypes.POOF, e.getX(), e.getY() + 0.5, e.getZ(), 8, 0.3, 0.3, 0.3, 0.05);
			n++;
		}
		return n;
	}

	/** Blocks your powers may remove: not bedrock / obsidian / water, not chests, not the locked garden. */
	private static boolean breakable(ServerPlayer p, BlockPos pos) {
		BlockState st = p.level().getBlockState(pos);
		float hard = st.getDestroySpeed(p.level(), pos);
		return !st.isAir() && hard >= 0 && hard < 50 && !st.hasBlockEntity() && !GardenLock.protects(p, pos);
	}

	private static BlockHitResult lookingAt(ServerPlayer p, double range) {
		HitResult hit = p.pick(range, 1f, false);
		return hit instanceof BlockHitResult b && hit.getType() == HitResult.Type.BLOCK ? b : null;
	}

	/** The whole tree you look at: the connected logs, and the leaves around them. */
	private static int uproot(ServerPlayer p) {
		ServerLevel l = p.level();
		BlockHitResult hit = lookingAt(p, p.blockInteractionRange() + 20);
		if (hit == null || !l.getBlockState(hit.getBlockPos()).is(BlockTags.LOGS)) return 0;
		Set<BlockPos> logs = new HashSet<>();
		ArrayDeque<BlockPos> todo = new ArrayDeque<>(List.of(hit.getBlockPos()));
		while (!todo.isEmpty() && logs.size() < 200) {
			BlockPos at = todo.poll();
			if (!l.getBlockState(at).is(BlockTags.LOGS) || !breakable(p, at) || !logs.add(at)) continue;
			for (BlockPos n : BlockPos.betweenClosed(at.offset(-1, -1, -1), at.offset(1, 1, 1))) todo.add(n.immutable());
		}
		Set<BlockPos> leaves = new HashSet<>();
		for (BlockPos log : logs)
			for (BlockPos n : BlockPos.betweenClosed(log.offset(-3, -1, -3), log.offset(3, 3, 3)))
				if (l.getBlockState(n).is(BlockTags.LEAVES) && breakable(p, n)) leaves.add(n.immutable());
		// no leaves at all = somebody's wooden house, not a tree
		if (leaves.size() < 4) return 0;
		leaves.forEach(at -> l.destroyBlock(at, false));
		logs.forEach(at -> l.destroyBlock(at, true));
		sound(p, SoundEvents.GENERIC_EXPLODE.value(), 1f, 0.8f);
		return logs.size();
	}

	/** A tunnel from the block you look at, 3x3 and 12 deep. -1 = nothing to hit. */
	private static int laser(ServerPlayer p) {
		ServerLevel l = p.level();
		BlockHitResult hit = lookingAt(p, p.blockInteractionRange() + 40);
		if (hit == null) return -1;
		Vec3 eye = p.getEyePosition(), end = hit.getLocation(), dir = p.getLookAngle();
		double length = eye.distanceTo(end);
		for (double d = 2; d < length; d += Math.max(0.5, length / 80)) {
			Vec3 at = eye.add(dir.scale(d));
			l.sendParticles(ParticleTypes.FLAME, at.x, at.y - 0.3, at.z, 1, 0, 0, 0, 0);
		}
		int n = 0;
		for (int d = 0; d < 12; d++) {
			BlockPos mid = BlockPos.containing(end.add(dir.scale(d + 0.1)));
			for (BlockPos pos : BlockPos.betweenClosed(mid.offset(-1, -1, -1), mid.offset(1, 1, 1)))
				if (breakable(p, pos) && l.removeBlock(pos, false)) n++;
		}
		l.sendParticles(ParticleTypes.EXPLOSION, end.x, end.y, end.z, 3, 0.5, 0.5, 0.5, 0);
		sound(p, SoundEvents.BEACON_DEACTIVATE, 3f, 2f);
		return n;
	}

	/** A 7x7 pool, 2 deep, in the ground you look at. */
	private static boolean pool(ServerPlayer p) {
		ServerLevel l = p.level();
		BlockHitResult hit = lookingAt(p, p.blockInteractionRange() + 30);
		if (hit == null) return false;
		BlockPos top = hit.getBlockPos();
		if (Math.abs(top.getX() - p.getX()) < 5 && Math.abs(top.getZ() - p.getZ()) < 5) {
			Vec3 f = p.getLookAngle().multiply(1, 0, 1).normalize().scale(6);
			top = top.offset((int) Math.round(f.x), 0, (int) Math.round(f.z));
		}
		for (BlockPos pos : BlockPos.betweenClosed(top.offset(-4, -2, -4), top.offset(4, 2, 4)))
			if (l.getBlockState(pos).hasBlockEntity() || GardenLock.protects(p, pos)) return false;
		for (int x = -4; x <= 4; x++)
			for (int z = -4; z <= 4; z++) {
				boolean rim = Math.abs(x) == 4 || Math.abs(z) == 4;
				for (int y = -2; y <= 0; y++) {
					BlockState st = rim || y == -2 ? Blocks.SMOOTH_QUARTZ.defaultBlockState() : Blocks.WATER.defaultBlockState();
					l.setBlock(top.offset(x, y, z), st, 3);
				}
				if (!rim) for (int y = 1; y <= 2; y++) if (breakable(p, top.offset(x, y, z))) l.removeBlock(top.offset(x, y, z), false);
			}
		sound(p, SoundEvents.GENERIC_SPLASH, 2f, 0.7f);
		return true;
	}

	// ---------- pick up mobs and throw them ----------

	private static boolean pickUp(ServerPlayer p, Entity e) {
		if (!(e instanceof Mob m) || e instanceof GiantEntity || p.getScale() < BIG || !p.getMainHandItem().isEmpty()
				|| holding.containsKey(p.getUUID()) || m.getBbHeight() > p.getBbHeight() / 2 || p.isShiftKeyDown()
				|| m.isPassenger() || m.isVehicle() || holding.values().stream().anyMatch(h -> h.mob() == m)) return false;
		holding.put(p.getUUID(), new Held(m, m.isNoAi(), p.level().getGameTime()));
		m.setNoAi(true);
		m.setNoGravity(true);
		p.sendSystemMessage(Component.literal("✋ הרמת! Shift = לזרוק"));
		return true;
	}

	private static void release(Held h) {
		h.mob().setNoAi(h.hadNoAi());
		h.mob().setNoGravity(false);
	}

	private static void carry(ServerPlayer p, Held h) {
		Mob m = h.mob();
		if (!m.isAlive() || !p.isAlive() || m.level() != p.level()) {
			release(h);
			holding.remove(p.getUUID());
			return;
		}
		double s = p.getScale();
		Vec3 look = p.getLookAngle();
		Vec3 hand = p.getEyePosition().add(look.scale(1.5 + s * 0.5)).add(0, -0.15 * s - m.getBbHeight() / 2, 0);
		if (p.isShiftKeyDown() && p.level().getGameTime() - h.since() > 5) {
			holding.remove(p.getUUID());
			release(h);
			double power = Math.min(3.5, 1.2 + s * 0.15);
			m.setDeltaMovement(look.x * power, look.y * power + 0.5, look.z * power);
			m.needsSync = true;
			sound(p, SoundEvents.ENDER_DRAGON_FLAP, 2f, 1.5f);
			return;
		}
		m.fallDistance = 0;
		m.setDeltaMovement(Vec3.ZERO);
		m.teleportTo(hand.x, hand.y, hand.z);
	}

	// ---------- the wand ----------

	private static boolean isWand(ItemStack s) {
		CustomData d = s.get(DataComponents.CUSTOM_DATA);
		return d != null && d.copyTag().contains(WAND);
	}

	private static void useWand(ServerPlayer p) {
		var a = p.getAttribute(Attributes.SCALE);
		if (a == null) return;
		double size = p.isShiftKeyDown() ? a.getBaseValue() / 1.5 : a.getBaseValue() * 1.5;
		if (Math.abs(size - 1) < 0.2) size = 1;
		GiantEntity.setPlayerSize(p, size);
		p.level().sendParticles(ParticleTypes.END_ROD, p.getX(), p.getY() + 1, p.getZ(), 30, 0.5, 1, 0.5, 0.05);
		sound(p, SoundEvents.AMETHYST_BLOCK_CHIME, 2f, p.isShiftKeyDown() ? 0.7f : 1.4f);
		p.sendOverlayMessage(Component.literal("🪄 " + Math.round(a.getBaseValue() * 10) / 10.0));
	}

	// ---------- treasure glasses ----------

	private static int glasses(ServerPlayer p) {
		ServerLevel l = p.level();
		clearMarks(p.getUUID());
		List<Entity> made = new ArrayList<>();
		BlockPos c = p.blockPosition();
		for (BlockPos pos : BlockPos.betweenClosed(c.offset(-14, -14, -14), c.offset(14, 8, 14))) {
			if (made.size() >= 40) break;
			BlockState st = l.getBlockState(pos);
			String id = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(st.getBlock()).getPath();
			if (!id.endsWith("_ore") && !id.equals("ancient_debris") && !id.equals("chest")) continue;
			// a tiny glowing, invisible slime: its outline shows through walls
			var mark = net.minecraft.world.entity.EntityTypes.SLIME.create(l, net.minecraft.world.entity.EntitySpawnReason.TRIGGERED);
			if (mark == null) break;
			mark.setSize(1, false);
			mark.snapTo(pos.getX() + 0.5, pos.getY() + 0.25, pos.getZ() + 0.5);
			mark.setNoAi(true);
			mark.setNoGravity(true);
			mark.noPhysics = true;
			mark.setSilent(true);
			mark.setPermanentlyInvulnerable(true);
			mark.setInvisible(true);
			mark.setGlowingTag(true);
			mark.setPersistenceRequired();
			l.addFreshEntity(mark);
			mark.addTag(Extras.TWIN_TAG); // thrown away if the world is ever reloaded with it still there
			made.add(mark);
		}
		marks.put(p.getUUID(), made);
		glasses.put(p.getUUID(), 20 * 30);
		return made.size();
	}

	private static void clearMarks(UUID id) {
		List<Entity> old = marks.remove(id);
		if (old != null) old.forEach(Entity::discard);
		glasses.remove(id);
	}

	// ---------- every tick ----------

	private static void tick(MinecraftServer server) {
		for (UUID id : new ArrayList<>(glasses.keySet())) {
			int left = glasses.get(id) - 1;
			if (left <= 0) clearMarks(id);
			else glasses.put(id, left);
		}
		for (ServerPlayer p : server.getPlayerList().getPlayers()) {
			UUID id = p.getUUID();
			Held h = holding.get(id);
			if (h != null) carry(p, h);
			landing(p);
			Integer stars = meteors.get(id);
			if (stars != null) {
				if (stars <= 1) meteors.remove(id);
				else meteors.put(id, stars - 1);
				if (stars % 4 == 0) shootingStar(p);
			}
		}
	}

	/** A big you landing from a high jump shakes the ground. */
	private static void landing(ServerPlayer p) {
		UUID id = p.getUUID();
		if (p.getScale() < 8 || p.getAbilities().flying || p.isPassenger() || p.isInWater()) {
			fallTop.remove(id);
			return;
		}
		if (!p.onGround()) {
			fallTop.merge(id, p.getY(), Math::max);
			return;
		}
		Double top = fallTop.remove(id);
		if (top == null || top - p.getY() < 4) return;
		ServerLevel l = p.level();
		double r = 4 + p.getScale() / 2;
		for (int i = 0; i < 24; i++) {
			double a = i * Math.PI / 12;
			l.sendParticles(ParticleTypes.POOF, p.getX() + Math.cos(a) * r, p.getY() + 0.5, p.getZ() + Math.sin(a) * r, 6, 0.5, 0.2, 0.5, 0.05);
		}
		sound(p, SoundEvents.GENERIC_EXPLODE.value(), 2f, 0.5f);
		shove(p, r + 6, 1.4, 1.0, false);
	}

	private static void shootingStar(ServerPlayer p) {
		ServerLevel l = p.level();
		var r = p.getRandom();
		double x = p.getX() + r.nextInt(80) - 40, y = p.getEyeY() + 20 + r.nextInt(15), z = p.getZ() + r.nextInt(80) - 40;
		for (int i = 0; i < 14; i++)
			l.sendParticles(p, ParticleTypes.END_ROD, true, true, x + i * 0.8, y - i * 0.5, z, 1, 0, 0, 0, 0);
		if (r.nextInt(5) == 0) l.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.AMBIENT, 1f, 1.8f);
	}
}
