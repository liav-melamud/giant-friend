package com.liav.giant.test;

import com.liav.giant.client.GiantMenuScreen;
import com.liav.giant.client.GiantVoice;

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.CameraType;

/** Plays through the main things and takes screenshots (in run/screenshots) so they can be checked by eye. */
public class GiantScreenshotTest implements FabricClientGameTest {
	private ClientGameTestContext ctx;
	private TestSingleplayerContext world;

	private void cmd(String c) { world.getServer().runCommand(c); ctx.waitTicks(5); }

	private void chat(String text) {
		ctx.runOnClient(mc -> mc.player.connection.sendChat(text));
		ctx.waitTicks(30);
	}

	private void camera(CameraType t) { ctx.runOnClient(mc -> mc.options.setCameraType(t)); ctx.waitTicks(3); }

	private void shot(String name) {
		try {
			world.getConnection().waitForChunksRender();
		} catch (AssertionError slow) {
			ctx.waitTicks(60); // chunks are slow to draw - take the picture anyway
		}
		ctx.waitTicks(10);
		ctx.takeScreenshot(name);
	}

	/** F1 hides the game's HUD for clean pictures. */
	private void hud(boolean show) {
		boolean hidden = ctx.computeOnClient(mc -> mc.gui.hud.isHidden());
		if (hidden == show) {
			net.minecraft.client.KeyMapping f1 = ctx.computeOnClient(mc -> mc.options.keyToggleGui);
			ctx.getInput().pressKey(f1);
			ctx.waitTicks(2);
		}
	}

	private void look(String tpArgs) { cmd("execute as @p at @e[type=giantfriend:giant,limit=1] run tp @s " + tpArgs); ctx.waitTicks(10); }

	@Override
	public void runTest(ClientGameTestContext context) {
		ctx = context;
		GiantVoice.muted = true;
		try (TestSingleplayerContext sp = ctx.worldBuilder().create()) {
			world = sp;
			sp.getConnection().waitForChunksRender();
			cmd("time set 1000");
			cmd("weather clear");
			cmd("gamerule advance_time false");
			cmd("gamerule spawn_mobs false");
			cmd("gamemode creative @p");
			cmd("execute as @p at @s run tp @s ~ ~ ~ 0 -12");
			cmd("execute at @p run summon giantfriend:giant ~ ~ ~22");
			ctx.waitTicks(60);
			hud(false);
			ctx.runOnClient(mc -> mc.options.renderDistance().set(10));
			look("~ ~4 ~-42 0 -10");
			shot("01_giant");

			chat("תלבשי נסיכה");
			shot("02_princess");
			chat("תלבשי שמלה");
			shot("02b_dress");
			chat("תלבשי בגדים רגילים");

			hud(true);
			ctx.setScreen(GiantMenuScreen::new);
			ctx.waitTicks(15);
			ctx.takeScreenshot("03_menu");
			ctx.setScreen(() -> null);
			hud(false);

			chat("תרימי אותי");
			ctx.waitTicks(30);
			camera(CameraType.THIRD_PERSON_BACK);
			shot("04_held_in_her_hand");
			camera(CameraType.FIRST_PERSON);
			shot("04b_view_from_her_hand");
			chat("תורידי אותי");
			ctx.waitTicks(20);

			chat("בגודל שלי");
			chat("אני ארים אותך");
			ctx.waitTicks(20);
			camera(CameraType.THIRD_PERSON_FRONT);
			shot("05_she_is_on_my_hand");
			camera(CameraType.FIRST_PERSON);
			chat("אני אוריד אותך");

			chat("תהיי פיה");
			ctx.waitTicks(40);
			camera(CameraType.THIRD_PERSON_FRONT);
			shot("06_fairy");
			camera(CameraType.FIRST_PERSON);
			chat("תנחתי");

			chat("בגודל רגיל");
			chat("בוא נתחלף");
			ctx.waitTicks(20);
			camera(CameraType.THIRD_PERSON_FRONT);
			shot("07_swapped");
			camera(CameraType.FIRST_PERSON);
			chat("נחזור לרגיל");
			ctx.waitTicks(20);

			chat("הכי גדולה");
			ctx.waitTicks(40);
			look("~ ~10 ~-170 0 -32");
			shot("08_size_100");
			chat("בגודל רגיל");
			ctx.waitTicks(20);

			look("~ ~ ~-10 0 0");
			chat("תבני לי טירה");
			ctx.waitTicks(20);
			cmd("execute as @p at @s run tp @s ~ ~25 ~-8 0 40");
			shot("09_castle");

			cmd("execute as @p at @s run tp @s ~60 ~-20 ~ 0 0");
			chat("תבני לי לונה פארק");
			ctx.waitTicks(20);
			cmd("execute as @p at @s run tp @s ~ ~14 ~-4 0 30");
			shot("10_amusement_park");

			cmd("execute as @p at @s run tp @s ~60 ~-14 ~ 0 0");
			chat("תבני לי קשת בענן");
			ctx.waitTicks(20);
			cmd("execute as @p at @s run tp @s ~-12 ~6 ~-6 -40 -5");
			shot("11_rainbow");

			cmd("execute as @p at @s run tp @s ~80 ~ ~ 0 0");
			chat("תשתגרי אליי");
			ctx.waitTicks(20);
			cmd("giant house build");
			ctx.waitTicks(20);
			look("~-6 ~14 ~14 160 40");
			shot("12_her_house");
			cmd("giant house restore");

			chat("גודל 15");
			cmd("time set 18000");
			chat("זיקוקים");
			ctx.waitTicks(50);
			look("~ ~2 ~-40 0 -25");
			shot("13_fireworks");
		}
	}
}
