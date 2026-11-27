package com.liav.giant.client;

import com.liav.giant.GiantEntity;
import com.liav.giant.GiantFriendMod;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.core.ClientAsset;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.world.entity.player.PlayerSkin;

/** "Swap roles" with skins: you wear her skin, she wears yours. */
public final class SkinSwap {
	private SkinSwap() {}

	static volatile boolean active;            // a nearby giant has swapped skins with you
	private static boolean bypass;              // asking for your REAL skin
	private static final ClientAsset.Texture GIANT = new ClientAsset.ResourceTexture(
			Identifier.fromNamespaceAndPath(GiantFriendMod.MOD_ID, "entity/giant"),
			Identifier.fromNamespaceAndPath(GiantFriendMod.MOD_ID, "textures/entity/giant.png"));

	/** Called every client tick. */
	static void update(Minecraft mc) {
		boolean a = false;
		if (mc.player != null && mc.level != null)
			for (GiantEntity g : mc.level.getEntitiesOfClass(GiantEntity.class, mc.player.getBoundingBox().inflate(160)))
				if (g.skinsSwapped()) { a = true; break; }
		active = a;
	}

	/** Used by the mixin: your skin while swapped, or null to keep the normal one. */
	public static PlayerSkin skinFor(AbstractClientPlayer p, PlayerSkin normal) {
		if (!active || bypass || normal == null || p != Minecraft.getInstance().player) return null;
		return new PlayerSkin(GIANT, normal.cape(), normal.elytra(), PlayerModelType.SLIM, normal.secure());
	}

	/** Your real skin (for drawing the giant as you). */
	static Identifier realSkinTexture() {
		var p = Minecraft.getInstance().player;
		if (p == null) return null;
		bypass = true;
		try {
			return p.getSkin().body().texturePath();
		} finally {
			bypass = false;
		}
	}
}
