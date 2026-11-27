package com.liav.giant.client;

import com.liav.giant.GiantEntity;
import com.liav.giant.GiantFriendMod;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.minecraft.client.KeyMapping;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.resources.Identifier;

public class GiantFriendClient implements ClientModInitializer {
	private static KeyMapping talkKey;
	private static final java.util.regex.Pattern TAG = java.util.regex.Pattern.compile("\\[(song|voice|selfie):([a-z0-9]+)]");
	private static int selfieTick, selfieAt = -1;
	private static KeyMapping micKey;
	private static KeyMapping menuKey;
	private static boolean micWasDown;
	private static final boolean MENU_TEST = "1".equals(System.getenv("GIANT_MENU_TEST"));
	private static int testTicks;
	public static final net.minecraft.client.model.geom.ModelLayerLocation ROUND_LAYER =
			new net.minecraft.client.model.geom.ModelLayerLocation(Identifier.fromNamespaceAndPath(GiantFriendMod.MOD_ID, "giant"), "main");
	private static boolean wasDown;

	@Override
	public void onInitializeClient() {
		// load the player class now, so the skin-swap mixin is applied (and checked) at startup
		net.minecraft.client.player.AbstractClientPlayer.class.getName();
		net.fabricmc.fabric.api.client.rendering.v1.ModelLayerRegistry.registerModelLayer(ROUND_LAYER, RoundModel::create);
		EntityRendererRegistry.register(GiantFriendMod.GIANT, GiantRenderer::new);

		// When you ride and steer her, SPACE makes her jump (the vehicle is moved by your own client).
		var serverJump = GiantEntity.JUMP_KEY;
		GiantEntity.JUMP_KEY = p -> p.isLocalPlayer()
				? net.minecraft.client.Minecraft.getInstance().options.keyJump.isDown()
				: serverJump.test(p);

		// She reads her own chat lines out loud.
		// She reads her own chat lines out loud. Hidden tags in her lines: [song:N] = sing song N, [voice:X] = change voice.
		ClientReceiveMessageEvents.MODIFY_GAME.register((message, overlay) -> {
			if (overlay) return message;
			String s = message.getString();
			if (!s.startsWith("<ענקית> ")) return message;
			String text = s.substring("<ענקית> ".length());
			java.util.regex.Matcher m = TAG.matcher(text);
			Integer song = null;
			boolean selfie = false;
			while (m.find()) {
				if (m.group(1).equals("song")) song = Integer.parseInt(m.group(2));
				else if (m.group(1).equals("selfie")) selfie = true;
				else GiantVoice.setVoice(m.group(2));
			}
			String shown = TAG.matcher(text).replaceAll("").trim();
			if (selfie) selfieAt = selfieTick + 25; // take the picture in a moment (she's posing)
			if (song != null) GiantVoice.sing(song);
			else if (!shown.startsWith("🎵")) GiantVoice.speak(shown);
			if (shown.equals(text)) return message;
			return net.minecraft.network.chat.Component.literal("<ענקית> ").withStyle(net.minecraft.ChatFormatting.LIGHT_PURPLE)
					.append(net.minecraft.network.chat.Component.literal(shown).withStyle(net.minecraft.ChatFormatting.WHITE));
		});

		// Push-to-talk: hold H, speak, release.
		KeyMapping.Category cat = KeyMapping.Category.register(Identifier.fromNamespaceAndPath(GiantFriendMod.MOD_ID, "giant"));
		talkKey = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.giantfriend.talk", InputConstants.KEY_H, cat));
		micKey = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.giantfriend.openmic", InputConstants.KEY_V, cat));
		menuKey = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.giantfriend.menu", InputConstants.KEY_G, cat));
		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			boolean down = talkKey.isDown();
			if (down && !wasDown) GiantVoice.startListening();
			if (!down && wasDown) GiantVoice.stopListening();
			wasDown = down;
			// toggle once per press (holding V must not flip it on/off again and again)
			boolean micDown = micKey.isDown();
			if (micDown && !micWasDown) GiantVoice.toggleOpenMic();
			micWasDown = micDown;
			while (menuKey.consumeClick()) mc.setScreenAndShow(new GiantMenuScreen());
			if (MENU_TEST && ++testTicks == 200) { mc.setScreenAndShow(new GiantMenuScreen()); GiantVoiceLog.info("menu test: opened"); }
			if (MENU_TEST && testTicks == 300) GiantVoiceLog.info("menu test: still fine after 100 ticks");
			carryAlong(mc);
			SkinSwap.update(mc);
			selfieTick++;
			if (selfieAt >= 0 && selfieTick >= selfieAt) {
				selfieAt = -1;
				net.minecraft.client.Screenshot.grab(mc, true); // same as pressing F2 (saves to the screenshots folder)
			}
		});
	}

	/** When you stand on her head and she walks, you move with her instead of sliding off. */
	private static void carryAlong(net.minecraft.client.Minecraft mc) {
		var p = mc.player;
		if (p == null || mc.level == null || p.isPassenger()) return;
		for (GiantEntity g : mc.level.getEntitiesOfClass(GiantEntity.class, p.getBoundingBox().inflate(24))) {
			if (!g.isStandingOnTop(p, 0.3)) continue;
			double dx = g.getX() - g.xOld, dy = g.getY() - g.yOld, dz = g.getZ() - g.zOld;
			if (dx * dx + dy * dy + dz * dz > 1e-6 && dx * dx + dz * dz < 4) p.setPos(p.getX() + dx, p.getY() + Math.max(dy, 0), p.getZ() + dz);
			return;
		}
	}

	/** Her render state also knows how she is holding you, so her arms can do it. */
	public static class GiantRenderState extends HumanoidRenderState {
		public byte holdStyle = -1; // -1 = not holding anyone
		public Identifier skin;      // null = her own skin; set when you swapped skins
		public byte outfit;
	}

	/** Player model that lifts her arms when she holds you. */
	public static class GiantModel extends HumanoidModel<GiantRenderState> {
		public GiantModel(net.minecraft.client.model.geom.ModelPart root) { super(root); }

		@Override
		public void setupAnim(GiantRenderState st) {
			super.setupAnim(st);
			float half = (float) Math.PI / 2f;
			switch (st.holdStyle) {
				case GiantEntity.IN_HAND -> { // right arm straight forward, palm up for you to stand on
					rightArm.xRot = -half;
					rightArm.yRot = 0f;
					rightArm.zRot = 0f;
				}
				case GiantEntity.HUGGED -> { // both arms wrapped around you in front of her
					rightArm.xRot = -1.25f;
					rightArm.yRot = -0.55f;
					leftArm.xRot = -1.25f;
					leftArm.yRot = 0.55f;
					rightArm.zRot = leftArm.zRot = 0f;
				}
				case GiantEntity.ON_SHOULDER -> { // right hand up, holding you steady on her shoulder
					rightArm.xRot = -2.6f;
					rightArm.yRot = 0.3f;
					rightArm.zRot = 0f;
				}
				default -> {}
			}
		}
	}

	/** Draws the giant with the player model and her own skin (scale x10 comes from the SCALE attribute). */
	public static class GiantRenderer extends HumanoidMobRenderer<GiantEntity, GiantRenderState, GiantModel> {
		private static final Identifier SKIN = Identifier.fromNamespaceAndPath(GiantFriendMod.MOD_ID, "textures/entity/giant.png");
		private static final Identifier[] OUTFITS = {SKIN,
				Identifier.fromNamespaceAndPath(GiantFriendMod.MOD_ID, "textures/entity/giant_pajama.png"),
				Identifier.fromNamespaceAndPath(GiantFriendMod.MOD_ID, "textures/entity/giant_dress.png"),
				Identifier.fromNamespaceAndPath(GiantFriendMod.MOD_ID, "textures/entity/giant_netherite.png"),
				Identifier.fromNamespaceAndPath(GiantFriendMod.MOD_ID, "textures/entity/giant_princess.png"),
				Identifier.fromNamespaceAndPath(GiantFriendMod.MOD_ID, "textures/entity/giant_cat.png"),
				Identifier.fromNamespaceAndPath(GiantFriendMod.MOD_ID, "textures/entity/giant_fairy.png"),
				Identifier.fromNamespaceAndPath(GiantFriendMod.MOD_ID, "textures/entity/giant_hero.png"),
				Identifier.fromNamespaceAndPath(GiantFriendMod.MOD_ID, "textures/entity/giant_ninja.png")};

		public GiantRenderer(EntityRendererProvider.Context ctx) {
			super(ctx, new GiantModel(ctx.bakeLayer(ModelLayers.PLAYER_SLIM)), 0.5f);
		}

		@Override
		public GiantRenderState createRenderState() {
			return new GiantRenderState();
		}

		@Override
		public void extractRenderState(GiantEntity g, GiantRenderState st, float partial) {
			super.extractRenderState(g, st, partial);
			st.holdStyle = g.isVehicle() ? g.holdStyle() : -1;
			st.skin = g.skinsSwapped() ? SkinSwap.realSkinTexture() : null;
			st.outfit = g.outfit();
		}

		@Override
		public Identifier getTextureLocation(GiantRenderState state) {
			if (state.skin != null) return state.skin;
			return state.outfit > 0 && state.outfit < OUTFITS.length ? OUTFITS[state.outfit] : SKIN;
		}
	}
}
