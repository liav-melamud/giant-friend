package com.liav.giant;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;

/**
 * A HUGE player (bigger than 16) would make Minecraft check hundreds of thousands of blocks inside
 * their body every tick - the whole game freezes. The mixins use this to skip or shrink those checks.
 */
public final class Huge {
	private Huge() {}

	public static boolean player(Entity e) {
		// right after shrinking, the body is still the huge one for a moment - check its real width too
		return e instanceof Player p && (p.getScale() > GiantEntity.TITAN || p.getBoundingBox().getXsize() > 0.6 * GiantEntity.TITAN);
	}
}
