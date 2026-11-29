package com.liav.giant;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.MapItem;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.saveddata.maps.MapDecorationTypes;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import net.minecraft.world.phys.Vec3;

/**
 * Events and the rest: snow holiday, costume carnival, building contest, her giant friend, guarding her when
 * she is small, she is a boat, restaurant, giant footprints, bedtime tent and a treasure map.
 */
final class Events {
	private Events() {}

	private static boolean has(String t, String... words) { return Adventures.has(t, words); }

	static boolean chat(GiantEntity g, ServerPlayer p, String t) {
		if (has(t, "חג שלג", "snow holiday", "snow festival")) Activity.start(g, p, new SnowDay());
		else if (has(t, "קרנבל", "carnival")) Activity.start(g, p, new Carnival());
		else if (has(t, "תחרות בנייה", "building contest")) Activity.start(g, p, new Contest());
		else if (has(t, "חברה ענקית", "החברה שלך תבוא", "giant friend visit", "invite your friend")) Activity.start(g, p, new Visit());
		else if (has(t, "תהיי קטנה ואני אשמור", "אני שומר עליך", "אשמור עליך", "i will guard you", "guard you")) Activity.start(g, p, new Guard());
		else if (has(t, "תהיי סירה", "be a boat")) Activity.start(g, p, new Boat());
		else if (has(t, "משחק מסעדה", "מסעדה", "restaurant")) Activity.start(g, p, new Restaurant());
		else if (has(t, "עקבות ענק", "עקבות ענקיות", "giant footprints")) Activity.start(g, p, new Footprints());
		else if (has(t, "זמן שינה", "תבני אוהל", "bedtime")) Activity.start(g, p, new Bedtime());
		else if (has(t, "מפת אוצר", "מפה לאוצר", "treasure map")) treasureMap(g, p);
		else return false;
		return true;
	}

	private static final class SnowDay extends Activity {
		@Override
		String begin() {
			seconds = 90;
			BlockPos c = p.blockPosition();
			for (int x = -14; x <= 14; x++)
				for (int z = -14; z <= 14; z++) {
					if (x * x + z * z > 196) continue;
					for (int y = 3; y >= -3; y--) {
						BlockPos b = c.offset(x, y, z);
						if (l.getBlockState(b).isAir() && l.getBlockState(b.below()).isSolidRender()) {
							put(b, Blocks.SNOW);
							break;
						}
					}
				}
			for (int i = 0; i < 4; i++) spawn(EntityTypes.SNOW_GOLEM, Vec3.atBottomCenterOf(at(i < 2 ? 6 : -6, i % 2 == 0 ? 6 : -6, 0)));
			give(new ItemStack(Items.SNOWBALL, 16));
			give(new ItemStack(Items.COOKIE, 8));
			g.say("🎄❄️ חג שלג!! אנשי שלג, כדורים ועוגיות! [song:1]");
			return null;
		}

		@Override
		boolean tick() {
			if (ticks % 5 == 0) l.sendParticles(ParticleTypes.SNOWFLAKE, start.x, start.y + 8, start.z, 60, 10, 2, 10, 0.02);
			return false;
		}

		@Override
		void end() {
			g.say("❄️ החג נגמר, השלג נמס");
			g.progressEvent(p, "חגגנו חג שלג", 8, "events");
		}
	}

	private static final class Carnival extends Activity {
		private static final Item[] HATS = {Items.CARVED_PUMPKIN, Items.CREEPER_HEAD, Items.GOLDEN_HELMET, Items.ZOMBIE_HEAD,
				Items.PIGLIN_HEAD, Items.TURTLE_HELMET, Items.DRAGON_HEAD};
		private byte outfitBefore;
		private final List<ArmorStand> dancers = new ArrayList<>();

		@Override
		String begin() {
			seconds = 45;
			outfitBefore = g.outfit();
			for (int i = 0; i < 8; i++) {
				double a = i * Math.PI / 4;
				ArmorStand s = spawn(EntityTypes.ARMOR_STAND, start.add(Math.cos(a) * 5, 0, Math.sin(a) * 5));
				if (s == null) continue;
				s.setItemSlot(EquipmentSlot.HEAD, new ItemStack(HATS[i % HATS.length]));
				s.setItemSlot(EquipmentSlot.CHEST, new ItemStack(i % 2 == 0 ? Items.GOLDEN_CHESTPLATE : Items.DIAMOND_CHESTPLATE));
				s.setShowArms(true);
				s.setPermanentlyInvulnerable(true);
				dancers.add(s);
			}
			g.orderDance(20 * 40);
			g.fireworksShow();
			g.say("🎭🎉 קרנבל תחפושות!! כולם רוקדים! [song:1]");
			return null;
		}

		@Override
		boolean tick() {
			for (int i = 0; i < dancers.size(); i++) {
				ArmorStand s = dancers.get(i);
				s.setYRot(s.getYRot() + (i % 2 == 0 ? 9 : -9));
				if (ticks % 20 == i * 2 && s.onGround()) s.setDeltaMovement(0, 0.35, 0);
			}
			if (ticks % 40 == 0) g.setOutfit(new int[] {2, 4, 1, 3}[ticks / 40 % 4]);
			if (ticks % 200 == 0) g.fireworksShow();
			l.sendParticles(ParticleTypes.NOTE, start.x, start.y + 3, start.z, 1, 4, 1, 4, 1);
			return ticks >= 20 * 40;
		}

		@Override
		void end() {
			g.setOutfit(outfitBefore);
			g.say("🎭 הקרנבל נגמר! איזו תחפושת הכי אהבת?");
			g.progressEvent(p, "עשינו קרנבל תחפושות", 8, "events");
		}
	}

	private static final class Contest extends Activity {
		private static final int SIZE = 7;
		private final List<BlockPos> hers = new ArrayList<>();
		private final List<BlockPos> yours = new ArrayList<>();
		private int placed;

		@Override
		String begin() {
			seconds = 100;
			// your white plot on the left, her pink one on the right
			for (int f = 2; f < 2 + SIZE; f++)
				for (int s = 0; s < SIZE; s++) {
					BlockPos mine = at(f, -SIZE - 1 + s, -1), theirs = at(f, 2 + s, -1);
					floor(mine, Blocks.CONCRETE.white());
					floor(theirs, Blocks.CONCRETE.pink());
					for (int y = 1; y <= 6; y++) if (l.getBlockState(mine.above(y)).canBeReplaced()) yours.add(mine.above(y).immutable());
				}
			// her tower: a house, layer by layer
			for (int y = 1; y <= 5; y++)
				for (int f = 3; f <= 6; f++)
					for (int s = 3; s <= 6; s++) {
						boolean edge = f == 3 || f == 6 || s == 3 || s == 6;
						if (edge && y <= 3 || y == 4 || y == 5 && !edge) hers.add(at(f, s, y - 1).immutable());
					}
			give(new ItemStack(Items.OAK_PLANKS, 64));
			give(new ItemStack(Items.BRICKS, 64));
			give(new ItemStack(Items.GLASS, 32));
			g.say("🏗️ תחרות בנייה! אתה בונה על הלבן, אני על הורוד. יש לנו דקה וחצי. נראה מי ישים יותר!");
			return null;
		}

		private void floor(BlockPos pos, Block block) {
			var old = l.getBlockState(pos);
			if (old.hasBlockEntity() || GardenLock.protects(p, pos) || old.getDestroySpeed(l, pos) < 0) return;
			before.putIfAbsent(pos.immutable(), old);
			l.setBlock(pos, block.defaultBlockState(), 2);
		}

		@Override
		boolean tick() {
			if (ticks % 18 == 0 && placed < hers.size()) {
				BlockPos b = hers.get(placed++);
				put(b, b.getY() >= at(0, 0, 3).getY() ? Blocks.BRICKS : Blocks.OAK_PLANKS);
				g.swingNow();
			}
			if (ticks % 20 == 0) line("⏱️ " + (90 - ticks / 20) + "  🧱 אתה " + count() + " : " + placed + " היא");
			if (ticks < 20 * 90) return false;
			int mine = count();
			if (mine > placed) {
				g.say("🏆 ניצחת! " + mine + " בלוקים נגד " + placed + " שלי. בנית מדהים!");
				give(new ItemStack(Items.DIAMOND, 3));
			} else g.say("😄 ניצחתי הפעם: " + placed + " נגד " + mine + ". אבל שלך יפה!");
			g.progressEvent(p, "עשינו תחרות בנייה", 8, "events");
			return true;
		}

		private int count() { return (int) yours.stream().filter(b -> !l.getBlockState(b).canBeReplaced()).count(); }

		@Override
		void end() {
			// what you built on the white plot goes away too, so the ground is as before
			for (BlockPos b : yours) if (!l.getBlockState(b).isAir() && !l.getBlockState(b).hasBlockEntity()) l.removeBlock(b, false);
		}
	}

	private static final class Visit extends Activity {
		private GiantEntity friend;

		@Override
		String begin() {
			seconds = 60;
			friend = spawn(GiantFriendMod.GIANT, g.position().add(right.getStepX() * 12, 0, right.getStepZ() * 12));
			if (friend == null) return "היא לא יכלה לבוא היום 😢";
			friend.setNoAi(true);
			friend.setSize(g.size());
			friend.setOutfit(4);
			friend.setCustomName(Component.literal("מיקה - חברה ענקית"));
			g.orderDance(20 * 50);
			g.say("👭 תכיר את מיקה, החברה הענקית שלי!");
			return null;
		}

		@Override
		boolean tick() {
			float yaw = (float) Math.toDegrees(Math.atan2(friend.getX() - p.getX(), p.getZ() - friend.getZ()));
			friend.setYRot(yaw + (float) Math.sin(ticks * 0.2) * 40);
			friend.yBodyRot = friend.yHeadRot = friend.getYRot();
			if (ticks % 25 == 0) friend.swingNow();
			String[] talk = {"היי! שמעתי עליך המון 😄", "היא אומרת שאתה החבר הכי טוב שלה 💕", "בוא נרקוד שלושתנו!", "הבאתי לך מתנה!", "ביי! אבוא שוב 👋"};
			if (ticks % 200 == 60) {
				int i = ticks / 200;
				if (i < talk.length) {
					p.sendSystemMessage(Component.literal("§d<מיקה> §f" + talk[i]));
					if (i == 3) give(new ItemStack(Items.GOLDEN_APPLE, 3));
				}
			}
			return ticks >= 20 * 50;
		}

		@Override
		void end() {
			l.sendParticles(ParticleTypes.POOF, friend.getX(), friend.getY() + 4, friend.getZ(), 80, 2, 3, 2, 0.05);
			g.progressEvent(p, "חברה ענקית באה לבקר", 8, "events");
		}
	}

	private static final class Guard extends Activity {
		private static final int WAVES = 3, HEARTS = 10;
		private double sizeBefore;
		private int wave, hurt;
		private boolean won;

		@Override
		String begin() {
			seconds = 200;
			if (l.getDifficulty() == Difficulty.PEACEFUL) return "בעולם שליו אין זומבים 😊 תחליף רמת קושי ואז ננסה";
			sizeBefore = g.size();
			g.setSize(1);
			g.weather("time set night");
			give(new ItemStack(Items.IRON_SWORD));
			g.say("🥺 עכשיו אני קטנה... תשמור עליי מהזומבים! (" + WAVES + " גלים)");
			return null;
		}

		@Override
		boolean tick() {
			spawned.removeIf(e -> !e.isAlive());
			if (spawned.isEmpty() && ticks % 40 == 0) {
				if (wave >= WAVES) {
					won = true;
					return true;
				}
				wave++;
				for (int i = 0; i < 2 + wave; i++) {
					double a = g.getRandom().nextDouble() * Math.PI * 2;
					double x = g.getX() + Math.cos(a) * 13, z = g.getZ() + Math.sin(a) * 13;
					Zombie z1 = spawn(EntityTypes.ZOMBIE, new Vec3(x, Builder.ground(l, (int) Math.floor(x), (int) Math.floor(z)), z));
					if (z1 != null) z1.setBaby(false);
				}
				g.say("😨 גל " + wave + "!");
			}
			for (Entity e : spawned) {
				if (!(e instanceof Zombie z)) continue;
				if (ticks % 20 == 0 && z.getTarget() != p) z.getNavigation().moveTo(g, 1.0);
				if (ticks % 30 == 0 && z.distanceTo(g) < 2.5) {
					hurt++;
					l.sendParticles(ParticleTypes.DAMAGE_INDICATOR, g.getX(), g.getY() + 1.5, g.getZ(), 5, 0.3, 0.3, 0.3, 0.1);
					line("💔 הלבבות שלה: " + (HEARTS - hurt) + "/" + HEARTS);
				}
			}
			return hurt >= HEARTS;
		}

		@Override
		void end() {
			g.setSize(sizeBefore);
			g.weather("time set day");
			if (won) {
				g.say("🏆 שמרת עליי!!! אתה הגיבור שלי 💕");
				give(new ItemStack(Items.DIAMOND, 5));
				g.progressEvent(p, "שמרת עליי כשהייתי קטנה", 15, "events");
			} else if (hurt >= HEARTS) g.say("😅 אוי... חזרתי לגדול ופוף, הזומבים ברחו. ננסה שוב?");
		}
	}

	private static final class Boat extends Activity {
		@Override
		String begin() {
			seconds = 90;
			range = 2000;
			BlockPos water = null, c = p.blockPosition();
			for (BlockPos b : BlockPos.betweenClosed(c.offset(-16, -5, -16), c.offset(16, 2, 16)))
				if (l.getBlockState(b).is(Blocks.WATER) && l.getBlockState(b.above()).isAir() && (water == null || b.distSqr(c) < water.distSqr(c)))
					water = b.immutable();
			if (water == null) return "אין פה מים לשוט בהם 🌊 תעמוד ליד ים או אגם";
			g.snapTo(water.getX() + 0.5, water.getY() + 1, water.getZ() + 0.5, p.getYRot(), 0);
			g.orderHold(GiantEntity.ON_SHOULDER);
			g.setHovering(true);
			g.say("⛵ אני הסירה שלך! תסתכל לאן לשוט (Shift לרדת)");
			return null;
		}

		@Override
		boolean tick() {
			if (ticks > 20 && p.getVehicle() != g) return true;
			Vec3 look = Vec3.directionFromRotation(0, p.getYRot()).scale(0.3);
			double x = g.getX() + look.x, z = g.getZ() + look.z;
			double y = g.getY();
			// sail only over water: she stops at the shore
			BlockPos next = BlockPos.containing(x + look.x * 6, y - 0.5, z + look.z * 6);
			boolean sail = l.getBlockState(next).is(Blocks.WATER) || l.getBlockState(next.below()).is(Blocks.WATER);
			g.setHovering(true);
			g.setPos(sail ? x : g.getX(), y, sail ? z : g.getZ());
			g.setYRot(p.getYRot());
			g.yBodyRot = g.yHeadRot = p.getYRot();
			if (sail && ticks % 3 == 0) l.sendParticles(ParticleTypes.SPLASH, g.getX(), y, g.getZ(), 25, 1.5, 0.1, 1.5, 0.1);
			return false;
		}

		@Override
		void end() {
			g.setHovering(false);
			g.orderPutDown();
			g.say("⛵ הגענו לחוף!");
		}
	}

	private static final class Restaurant extends Activity {
		private static final Item[] MENU = {Items.BREAD, Items.COOKIE, Items.APPLE, Items.BAKED_POTATO, Items.COOKED_BEEF, Items.PUMPKIN_PIE};
		private static final String[] NAMES = {"לחם", "עוגייה", "תפוח", "תפוח אדמה אפוי", "סטייק", "פאי דלעת"};
		private static final int ORDERS = 5;
		private int want = -1, served, missed, left;

		@Override
		String begin() {
			seconds = 180;
			for (Item food : MENU) give(new ItemStack(food, 3));
			g.say("🍽️ משחק מסעדה! אני מזמינה, ואתה מגיש: תחזיק את האוכל ותעשה עליי קליק ימני. " + ORDERS + " מנות!");
			order();
			return null;
		}

		private void order() {
			want = g.getRandom().nextInt(MENU.length);
			left = 20 * 15;
			g.say("🙋‍♀️ אפשר בבקשה " + NAMES[want] + "?");
		}

		@Override
		boolean useEntity(Entity e) {
			if (e != g) return false;
			ItemStack held = p.getMainHandItem();
			if (!held.is(MENU[want])) {
				line("היא הזמינה " + NAMES[want] + " 🍽️");
				return true;
			}
			held.shrink(1);
			served++;
			g.swingNow();
			sound(SoundEvents.PLAYER_BURP, 1.2f);
			g.say("😋 טעים!!");
			if (served + missed < ORDERS) order();
			else want = -1;
			return true;
		}

		@Override
		boolean tick() {
			if (want >= 0 && ticks % 20 == 0) line("🍽️ " + NAMES[want] + "  ⏱️ " + left / 20);
			if (want >= 0 && --left <= 0) {
				missed++;
				g.say("😤 לקח יותר מדי זמן!");
				if (served + missed < ORDERS) order();
				else want = -1;
			}
			if (want >= 0) return false;
			g.say("⭐".repeat(Math.max(1, served)) + " הגשת " + served + " מתוך " + ORDERS + " מנות!");
			if (served == ORDERS) give(new ItemStack(Items.EMERALD, 8));
			g.progressEvent(p, "שיחקנו מסעדה", 8, "games");
			return true;
		}
	}

	private static final class Footprints extends Activity {
		private Vec3 last;
		private int side = 1, found;

		@Override
		String begin() {
			seconds = 120;
			range = 120;
			last = g.position();
			g.orderFollow();
			g.say("👣 תלך ואני אחריך... תסתכל על העקבות שלי, לפעמים יש בהן אוצר!");
			return null;
		}

		@Override
		boolean tick() {
			if (ticks % 5 != 0 || g.position().distanceTo(last) < 4) return false;
			Vec3 dir = g.position().subtract(last).multiply(1, 0, 1).normalize();
			last = g.position();
			side = -side;
			Vec3 at = g.position().add(new Vec3(-dir.z, 0, dir.x).scale(side * 1.5));
			BlockPos under = BlockPos.containing(at.x, g.getY() - 0.5, at.z);
			for (int x = 0; x < 2; x++)
				for (int f = 0; f < 3; f++) {
					BlockPos b = under.offset((int) Math.round(dir.x * f - dir.z * x), 0, (int) Math.round(dir.z * f + dir.x * x));
					var s = l.getBlockState(b);
					if ((s.is(Blocks.GRASS_BLOCK) || s.is(Blocks.DIRT) || s.is(Blocks.SAND) || s.is(Blocks.SNOW_BLOCK)) && !GardenLock.protects(p, b)) {
						before.putIfAbsent(b.immutable(), s);
						l.setBlock(b, Blocks.COARSE_DIRT.defaultBlockState(), 2);
					}
				}
			if (g.getRandom().nextInt(4) == 0) {
				Item[] treasure = {Items.DIAMOND, Items.EMERALD, Items.GOLD_INGOT, Items.COOKIE, Items.IRON_INGOT};
				p.spawnAtLocation(l, new ItemStack(treasure[g.getRandom().nextInt(treasure.length)]));
				l.sendParticles(ParticleTypes.TOTEM_OF_UNDYING, at.x, g.getY() + 0.5, at.z, 15, 0.4, 0.2, 0.4, 0.1);
				line("✨ אוצר בעקבה!");
				found++;
			}
			return false;
		}

		@Override
		void end() {
			g.orderStay();
			g.say("👣 מצאנו " + found + " אוצרות בעקבות!");
		}
	}

	private static final class Bedtime extends Activity {
		private static final String[] STORY = {
				"📖 פעם הייתה ענקית שלא הצליחה להירדם...",
				"📖 היא ספרה כבשים, אבל הן היו קטנות מדי ולא ראתה אותן",
				"📖 אז החבר הקטן שלה ספר בשבילה: אחת... שתיים...",
				"📖 ועד שהגיע לשלוש, שניהם כבר ישנו. לילה טוב 🌙"};

		@Override
		String begin() {
			seconds = 70;
			// a tent over you, open on the side you face
			for (int f = -2; f <= 2; f++)
				for (int s = -3; s <= 3; s++) {
					int y = 3 - Math.abs(s);
					put(at(f, s, y), s % 2 == 0 ? Blocks.WOOL.white() : Blocks.WOOL.lightBlue());
					if (f == -2) for (int under = 0; under < y; under++) put(at(f, s, under), Blocks.WOOL.lightBlue());
				}
			put(at(-1, 1, 0), Blocks.LANTERN);
			for (int f = -1; f <= 0; f++) put(at(f, -1, 0), Blocks.CARPET.red());
			g.weather("time set night");
			g.setOutfit(1);
			g.say("⛺ בניתי לך אוהל. תתכסה... יש לי סיפור 🌙 [song:3]");
			return null;
		}

		@Override
		boolean tick() {
			int i = ticks / 200 - 1;
			if (ticks % 200 == 0 && i >= 0 && i < STORY.length) g.say(STORY[i]);
			return ticks >= 20 * 55;
		}

		@Override
		void end() {
			g.weather("time set day");
			g.setOutfit(0);
			p.setHealth(p.getMaxHealth());
			g.say("☀️ בוקר טוב! ישנת מצוין");
		}
	}

	private static void treasureMap(GiantEntity g, ServerPlayer p) {
		ServerLevel l = p.level();
		BlockPos chest = Builder.treasure(l, p.blockPosition(), g.getRandom());
		if (chest == null) {
			g.say("לא מצאתי איפה להחביא אוצר 🤷‍♀️");
			return;
		}
		ItemStack map = MapItem.create(l, chest.getX(), chest.getZ(), (byte) 1, true, true);
		MapItem.renderBiomePreviewMap(l, map);
		MapItemSavedData.addTargetDecoration(map, chest, "+", MapDecorationTypes.RED_X);
		map.set(DataComponents.CUSTOM_NAME, Component.literal("🗺️ מפת האוצר"));
		if (!p.getInventory().add(map)) p.spawnAtLocation(l, map);
		g.say("🗺️ החבאתי תיבת אוצר ועשיתי לך מפה! תלך לאיקס האדום ❌ (בערך " + (int) Math.sqrt(chest.distSqr(p.blockPosition())) + " בלוקים)");
	}
}
