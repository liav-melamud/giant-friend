package com.liav.giant;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.LevelResource;

/** The last builds she made, so "תבטלי" can undo several of them - also after closing the world. */
final class History {
	private static final int KEEP = 8;

	private record Build(String dim, Map<BlockPos, BlockState> before) {}

	private static final List<Build> builds = new ArrayList<>();
	private static Path loadedFrom;

	private static Path file(MinecraftServer s) { return s.getWorldPath(LevelResource.ROOT).resolve("giantfriend_undo.nbt"); }

	private static String dim(ServerLevel l) { return l.dimension().identifier().toString(); }

	static void push(ServerLevel l, Map<BlockPos, BlockState> before) {
		if (before == null || before.isEmpty()) return;
		load(l);
		builds.add(new Build(dim(l), before));
		while (builds.size() > KEEP) builds.remove(0);
		save(l);
	}

	/** Undoes the newest build in this dimension. Returns how many are left, or -1 if there was nothing. */
	static int undo(ServerLevel l) {
		load(l);
		for (int i = builds.size() - 1; i >= 0; i--) {
			Build b = builds.get(i);
			if (!b.dim().equals(dim(l))) continue;
			Builder.undo(l, b.before());
			builds.remove(i);
			save(l);
			return (int) builds.stream().filter(x -> x.dim().equals(dim(l))).count();
		}
		return -1;
	}

	static void forget() {
		builds.clear();
		loadedFrom = null;
	}

	private static void save(ServerLevel l) {
		ListTag all = new ListTag();
		for (Build b : builds) {
			ListTag blocks = new ListTag();
			for (var e : b.before().entrySet()) {
				CompoundTag t = new CompoundTag();
				t.putLong("p", e.getKey().asLong());
				t.put("s", NbtUtils.writeBlockState(e.getValue()));
				blocks.add(t);
			}
			CompoundTag t = new CompoundTag();
			t.putString("dim", b.dim());
			t.put("blocks", blocks);
			all.add(t);
		}
		CompoundTag root = new CompoundTag();
		root.put("builds", all);
		try {
			NbtIo.writeCompressed(root, file(l.getServer()));
		} catch (java.io.IOException e) {
			GiantFriendMod.LOGGER.warn("could not save the undo history", e);
		}
	}

	private static void load(ServerLevel l) {
		Path f = file(l.getServer());
		if (f.equals(loadedFrom)) return;
		builds.clear();
		loadedFrom = f;
		if (!Files.exists(f)) return;
		try {
			var lookup = l.registryAccess().lookupOrThrow(Registries.BLOCK);
			ListTag all = NbtIo.readCompressed(f, NbtAccounter.unlimitedHeap()).getListOrEmpty("builds");
			for (int i = 0; i < all.size(); i++) {
				CompoundTag t = all.getCompoundOrEmpty(i);
				ListTag blocks = t.getListOrEmpty("blocks");
				Map<BlockPos, BlockState> before = new LinkedHashMap<>();
				for (int k = 0; k < blocks.size(); k++) {
					CompoundTag b = blocks.getCompoundOrEmpty(k);
					before.put(BlockPos.of(b.getLongOr("p", 0)), NbtUtils.readBlockState(lookup, b.getCompoundOrEmpty("s")));
				}
				builds.add(new Build(t.getStringOr("dim", ""), before));
			}
		} catch (java.io.IOException e) {
			GiantFriendMod.LOGGER.warn("could not read the undo history", e);
		}
	}
}
