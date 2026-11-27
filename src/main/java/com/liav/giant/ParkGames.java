package com.liav.giant;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;

/** The game blocks: the target game machine and the prize wheel. */
final class ParkGames {
	private static final class Targets {
		ServerLevel level;
		BlockPos machine, target;
		int ticks = 20 * 30, score, wait;
	}

	private static final class Spin {
		ServerLevel level;
		BlockPos wheel;
		int ticks;
	}

	private static final Map<UUID, Targets> TARGETS = new HashMap<>();
	private static final Map<UUID, Spin> SPINS = new HashMap<>();
	private static final Map<UUID, Long> LAST_SPIN = new HashMap<>();

	static void startTargets(ServerLevel l, ServerPlayer p, BlockPos machine) {
		if (TARGETS.containsKey(p.getUUID())) return;
		Targets t = new Targets();
		t.level = l;
		t.machine = machine;
		move(t);
		if (t.target == null) { p.sendSystemMessage(Component.literal("🎯 אין מקום פנוי ליד המכונה")); return; }
		TARGETS.put(p.getUUID(), t);
		Progress.title(p, "🎯 משחק המטרות!", "קליק ימני על כל מטרה - 30 שניות");
	}

	/** Puts the target somewhere else near the machine (only in empty air, so nothing is ever replaced). */
	private static void move(Targets t) {
		remove(t);
		var r = t.level.getRandom();
		for (int i = 0; i < 60; i++) {
			BlockPos b = t.machine.offset(r.nextInt(9) - 4, r.nextInt(3), r.nextInt(9) - 4);
			if (!t.level.getBlockState(b).isAir() || b.distSqr(t.machine) < 4) continue;
			t.level.setBlock(b, ParkBlocks.TARGET.defaultBlockState(), 3);
			t.target = b;
			t.wait = 20 * 4;
			return;
		}
	}

	private static void remove(Targets t) {
		if (t.target != null && t.level.getBlockState(t.target).is(ParkBlocks.TARGET)) t.level.setBlock(t.target, Blocks.AIR.defaultBlockState(), 3);
		t.target = null;
	}

	static void hit(ServerLevel l, ServerPlayer p, BlockPos pos) {
		Targets t = TARGETS.get(p.getUUID());
		if (t == null || !pos.equals(t.target)) return;
		t.score++;
		l.playSound(null, pos.getX(), pos.getY(), pos.getZ(), SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.BLOCKS, 1f, 1f + t.score * 0.05f);
		l.sendParticles(ParticleTypes.TOTEM_OF_UNDYING, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 20, 0.2, 0.2, 0.2, 0.3);
		move(t);
	}

	static void spin(ServerLevel l, ServerPlayer p, BlockPos wheel) {
		if (SPINS.containsKey(p.getUUID())) return;
		long wait = 20 * 60 - (l.getGameTime() - LAST_SPIN.getOrDefault(p.getUUID(), -100000L));
		if (wait > 0 && wait <= 20 * 60) { p.sendOverlayMessage(Component.literal("🎡 הגלגל נח... עוד " + (wait / 20) + " שניות")); return; }
		LAST_SPIN.put(p.getUUID(), l.getGameTime());
		Spin s = new Spin();
		s.level = l;
		s.wheel = wheel;
		SPINS.put(p.getUUID(), s);
	}

	private static final String[] NAMES = {"💎 יהלומים", "🍪 עוגיות", "🍎 תפוח זהב", "🎆 זיקוקים", "💚 אמרלדים", "🎂 עוגה", "😅 כלום הפעם"};

	private static ItemStack prize(int i) {
		return switch (i) {
			case 0 -> new ItemStack(Items.DIAMOND, 2);
			case 1 -> new ItemStack(Items.COOKIE, 12);
			case 2 -> new ItemStack(Items.GOLDEN_APPLE);
			case 3 -> new ItemStack(Items.FIREWORK_ROCKET, 8);
			case 4 -> new ItemStack(Items.EMERALD, 5);
			case 5 -> new ItemStack(Items.CAKE);
			default -> ItemStack.EMPTY;
		};
	}

	static void tick(MinecraftServer server) {
		for (Iterator<Map.Entry<UUID, Targets>> it = TARGETS.entrySet().iterator(); it.hasNext();) {
			var e = it.next();
			Targets t = e.getValue();
			ServerPlayer p = server.getPlayerList().getPlayer(e.getKey());
			if (p == null || --t.ticks <= 0) {
				remove(t);
				it.remove();
				if (p == null) continue;
				Progress.title(p, "🎯 " + t.score + " מטרות!", t.score >= 15 ? "אלוף!!! 🏆" : "עוד סיבוב?");
				if (t.score > 0) {
					ItemStack s = new ItemStack(t.score >= 15 ? Items.DIAMOND : Items.EMERALD, Math.max(1, t.score / 5));
					if (!p.getInventory().add(s)) p.spawnAtLocation(t.level, s);
				}
				continue;
			}
			if (--t.wait <= 0) move(t);
			p.sendOverlayMessage(Component.literal("🎯 " + t.score + "   ⏱ " + t.ticks / 20));
		}
		for (Iterator<Map.Entry<UUID, Spin>> it = SPINS.entrySet().iterator(); it.hasNext();) {
			var e = it.next();
			Spin s = e.getValue();
			ServerPlayer p = server.getPlayerList().getPlayer(e.getKey());
			if (p == null) { it.remove(); continue; }
			s.ticks++;
			if (s.ticks < 50 && s.ticks % 4 == 0) {
				p.sendOverlayMessage(Component.literal("🎡 " + NAMES[(s.ticks / 4) % NAMES.length]));
				s.level.playSound(null, s.wheel.getX(), s.wheel.getY(), s.wheel.getZ(), SoundEvents.NOTE_BLOCK_HAT.value(), SoundSource.BLOCKS, 1f, 1.5f);
			}
			if (s.ticks >= 50) {
				int i = s.level.getRandom().nextInt(NAMES.length);
				Progress.title(p, NAMES[i], i == NAMES.length - 1 ? "נסה שוב בעוד דקה" : "זכית! 🎉");
				ItemStack it2 = prize(i);
				if (!it2.isEmpty() && !p.getInventory().add(it2)) p.spawnAtLocation(s.level, it2);
				it.remove();
			}
		}
	}

	static void stopAll() {
		TARGETS.values().forEach(ParkGames::remove);
		TARGETS.clear();
		SPINS.clear();
		LAST_SPIN.clear();
	}
}
