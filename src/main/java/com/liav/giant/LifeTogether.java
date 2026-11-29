package com.liav.giant;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.Filterable;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.wolf.Wolf;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.WrittenBookContent;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.Merchant;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.Vec3;

/**
 * Life with her: baking a giant cake together, a garden, a puppy that grows up, a photo album,
 * a pajama party, her shop and birthday surprises.
 */
public final class LifeTogether {
	private LifeTogether() {}

	/** A puppy of yours; the number after it is how much it has grown. */
	private static final String PUPPY = "giantfriend_puppy_";
	private static final int GROWN = 5;

	// ---------- things that go on for a while (cake, party, presents) ----------

	private abstract static class Scene {
		ServerPlayer p;
		GiantEntity g;
		ServerLevel l;
		Vec3 start;
		Direction ahead, right;
		int ticks;
		/** What was there before; put back when the scene ends. */
		final Map<BlockPos, BlockState> before = new LinkedHashMap<>();

		/** Return true when it is over. */
		abstract boolean tick();

		/** A right click on a block; true if it was part of the scene. */
		boolean use(BlockPos pos) { return false; }

		BlockPos at(int f, int r, int y) {
			return BlockPos.containing(start).relative(ahead, f).relative(right, r).above(y);
		}

		/** Only builds into air and plants, so nothing of yours is ever replaced. */
		void put(BlockPos pos, BlockState state) {
			BlockState old = l.getBlockState(pos);
			if (!before.containsKey(pos) && (!old.canBeReplaced() || !old.getFluidState().isEmpty() || GardenLock.protects(p, pos))) return;
			before.putIfAbsent(pos.immutable(), old);
			l.setBlock(pos, state, 2);
		}

		void put(BlockPos pos, Block block) { put(pos, block.defaultBlockState()); }

		void sound(SoundEvent s, float pitch) {
			l.playSound(null, p.getX(), p.getY(), p.getZ(), s, SoundSource.PLAYERS, 1f, pitch);
		}

		void line(String s) { p.sendOverlayMessage(Component.literal(s)); }

		void cleanUp() {
			List<BlockPos> back = new ArrayList<>(before.keySet());
			for (int i = back.size() - 1; i >= 0; i--) l.setBlock(back.get(i), before.get(back.get(i)), 2);
			before.clear();
		}
	}

	private static final Map<UUID, Scene> scenes = new HashMap<>();
	private static final Map<UUID, Shop> shops = new HashMap<>();

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(LifeTogether::tick);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			scenes.values().forEach(Scene::cleanUp);
			scenes.clear();
			shops.clear();
		});
		PlayerBlockBreakEvents.BEFORE.register((level, player, pos, state, blockEntity) ->
				scenes.values().stream().noneMatch(s -> s.before.containsKey(pos)));
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
			if (hand != InteractionHand.MAIN_HAND || level.isClientSide() || !(player instanceof ServerPlayer sp)) return InteractionResult.PASS;
			Scene s = scenes.get(sp.getUUID());
			return s != null && s.use(hit.getBlockPos()) ? InteractionResult.SUCCESS : InteractionResult.PASS;
		});
		// feeding the puppy makes it grow
		UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
			if (hand != InteractionHand.MAIN_HAND || level.isClientSide() || !(player instanceof ServerPlayer sp)
					|| !(entity instanceof Wolf dog) || stage(dog) < 0) return InteractionResult.PASS;
			ItemStack food = sp.getMainHandItem();
			if (!isDogFood(food)) return InteractionResult.PASS;
			food.consume(1, sp);
			feed(sp, dog);
			return InteractionResult.SUCCESS;
		});
	}

	// ---------- chat ----------

	/** Returns true if the message was about one of these. */
	static boolean chat(GiantEntity g, ServerPlayer p, String text) {
		String t = text.replace(",", " ").replaceAll("\\s+", " ");
		if (has(t, "עוגה ענקית", "לאפות עוגה", "נאפה עוגה", "giant cake", "bake a cake")) start(g, p, new Cake());
		else if (has(t, "מסיבת פיג", "pajama party", "pyjama party", "sleepover")) start(g, p, new Party());
		else if (has(t, "סוף המסיבה", "נגמרה המסיבה", "בוקר טוב", "end the party") && scenes.get(p.getUUID()) instanceof Party party) party.over = true;
		else if (has(t, "הפתעות יום הולדת", "הפתעות ליום הולדת", "הפתעה ליום הולדת", "birthday surprise")) start(g, p, new Presents());
		else if (has(t, "תפתחי חנות", "החנות שלך", "פתחי חנות", "open a shop", "your shop")) openShop(g, p);
		else if (has(t, "תשקי", "להשקות", "water the garden")) water(g, p);
		else if (has(t, "קטיף", "תקטפי את הגינה", "harvest")) harvest(g, p);
		else if (has(t, "תשתלי גינה", "לגדל גינה", "נגדל גינה", "תעשי גינה", "plant a garden", "grow a garden")) garden(g, p);
		else if (has(t, "אלבום", "album")) album(g, p);
		else if (has(t, "תצלמי אותנו", "תמונה לאלבום", "picture for the album", "photo for the album")) photo(g, p);
		else if (has(t, "לאמץ גור", "תאמצי גור", "נאמץ גור", "אני רוצה גור", "adopt a puppy", "i want a puppy")) adopt(g, p);
		else if (has(t, "איפה הגור", "תקראי לגור", "where is the puppy", "call the puppy")) callPuppy(g, p);
		else return false;
		return true;
	}

	private static boolean has(String t, String... words) {
		for (String w : words) if (t.contains(w)) return true;
		return false;
	}

	private static void give(ServerPlayer p, ItemStack s) {
		if (!p.getInventory().add(s)) p.spawnAtLocation(p.level(), s);
	}

	private static void start(GiantEntity g, ServerPlayer p, Scene s) {
		Scene old = scenes.remove(p.getUUID());
		if (old != null) old.cleanUp();
		s.p = p;
		s.g = g;
		s.l = p.level();
		s.start = p.position();
		s.ahead = p.getDirection();
		s.right = s.ahead.getClockWise();
		p.stopRiding();
		g.orderStay();
		if (s instanceof Cake c) c.begin();
		else if (s instanceof Party party) party.begin();
		else ((Presents) s).begin();
		scenes.put(p.getUUID(), s);
	}

	private static void tick(MinecraftServer server) {
		for (UUID id : new ArrayList<>(scenes.keySet())) {
			Scene s = scenes.get(id);
			ServerPlayer now = server.getPlayerList().getPlayer(id);
			s.ticks++;
			boolean gone = now != s.p || !s.p.isAlive() || s.p.level() != s.l || s.g.isRemoved()
					|| s.p.position().distanceTo(s.start) > 60 || s.ticks > 20 * 300;
			if (gone || s.tick()) {
				s.cleanUp();
				scenes.remove(id);
			}
		}
	}

	// ========== the giant cake ==========

	private static final class Cake extends Scene {
		private static final Item[] NEEDS = {Items.WHEAT, Items.SUGAR, Items.EGG, Items.MILK_BUCKET};
		private static final String[] NAMES = {"קמח (חיטה)", "סוכר", "ביצה", "חלב"};
		private static final int STIRS = 6;
		private int step, stirs, oven;
		private BlockPos bowl;

		void begin() {
			bowl = at(3, 0, 0);
			// the bowl has to appear even in tall grass; anything solid there stays and the bowl goes on top
			for (int up = 0; up < 3 && !l.getBlockState(bowl).canBeReplaced(); up++) bowl = bowl.above();
			put(bowl, Blocks.CAULDRON);
			for (Item item : NEEDS) give(p, new ItemStack(item));
			g.say("🎂 בוא נאפה עוגה ענקית! נתתי לך מצרכים. תחזיק " + NAMES[0] + " ותעשה קליק ימני על הקערה 🥣");
		}

		@Override
		boolean use(BlockPos pos) {
			if (!pos.equals(bowl) || oven > 0) return pos.equals(bowl);
			if (step < NEEDS.length) {
				ItemStack held = p.getMainHandItem();
				if (!held.is(NEEDS[step])) {
					line("עכשיו צריך " + NAMES[step] + " 🥣");
					return true;
				}
				boolean bucket = held.is(Items.MILK_BUCKET);
				held.shrink(1);
				if (bucket) give(p, new ItemStack(Items.BUCKET));
				l.sendParticles(ParticleTypes.POOF, bowl.getX() + 0.5, bowl.getY() + 1, bowl.getZ() + 0.5, 12, 0.2, 0.2, 0.2, 0.02);
				sound(SoundEvents.NOTE_BLOCK_BELL.value(), 1f + step * 0.2f);
				step++;
				g.say(step < NEEDS.length ? "👍 עכשיו " + NAMES[step] + "!" : "מעולה! עכשיו לערבב: קליק ימני על הקערה " + STIRS + " פעמים 🥄");
			} else {
				stirs++;
				l.sendParticles(ParticleTypes.SPLASH, bowl.getX() + 0.5, bowl.getY() + 1.1, bowl.getZ() + 0.5, 15, 0.2, 0.1, 0.2, 0.05);
				sound(SoundEvents.BREWING_STAND_BREW, 1.4f);
				line("🥄 " + stirs + "/" + STIRS);
				if (stirs >= STIRS) {
					oven = 20 * 8;
					g.say("🔥 לתנור! עוד כמה שניות...");
				}
			}
			return true;
		}

		@Override
		boolean tick() {
			if (oven == 0) return false;
			if (oven % 5 == 0) {
				l.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, bowl.getX() + 0.5, bowl.getY() + 1, bowl.getZ() + 0.5, 3, 0.2, 0.1, 0.2, 0.01);
				g.swingNow();
			}
			if (--oven > 0) return false;
			cleanUp(); // the bowl goes away and the cake takes its place
			build();
			g.fireworksShow();
			g.say("🎂✨ תראה איזו עוגה!!! עשינו אותה ביחד! קליק ימני על הפרוסות למעלה כדי לאכול 😋");
			g.progressEvent(p, "אפינו ביחד עוגה ענקית", 15, "cakes");
			return true;
		}

		/** Three round floors of cake with icing, candles and slices you can eat. It stays; "תבטלי" removes it. */
		private void build() {
			Builder.record();
			BlockPos c = at(6, 0, 0);
			int y = 0;
			for (int radius : new int[] {3, 2, 1}) {
				for (int dy = 0; dy < 2; dy++, y++)
					for (int x = -radius; x <= radius; x++)
						for (int z = -radius; z <= radius; z++)
							if (x * x + z * z <= radius * radius + 1)
								cakeBlock(c.offset(x, y, z), dy == 1 ? Blocks.CONCRETE.pink() : Blocks.CONCRETE.white());
				// a ring to stand on top of this floor: slices of real cake and candles
				for (int x = -radius; x <= radius; x++) {
					cakeBlock(c.offset(x, y, 0), Math.abs(x) == radius ? Blocks.CAKE : null);
					cakeBlock(c.offset(0, y, x), Math.abs(x) == radius ? Blocks.CAKE : null);
				}
			}
			cakeBlock(c.above(y), Blocks.TORCH);
			History.push(l, Builder.stopRecord());
		}

		private void cakeBlock(BlockPos pos, Block block) {
			if (block == null || !l.getBlockState(pos).canBeReplaced() || GardenLock.protects(p, pos)) return;
			Builder.set(l, pos, block.defaultBlockState());
		}
	}

	// ========== pajama party ==========

	private static final class Party extends Scene {
		private static final String[] STORY = {
				"📖 היה היה פעם ילד קטן וענקית אחת...",
				"📖 הענקית פחדה מהחושך, והילד החזיק לה את האצבע הקטנה",
				"📖 ואז הם גילו שהכוכבים זה פשוט פנסים של חברים",
				"📖 ומאז אף אחד מהם כבר לא פחד. הסוף! 🌙"};
		boolean over;
		private boolean on;

		void begin() {
			on = true;
			g.weather("time set night");
			g.setOutfit(1);
			// a ring of carpets and lanterns, and a little pillow fort
			Block[] colors = {Blocks.CARPET.pink(), Blocks.CARPET.lightBlue(), Blocks.CARPET.yellow(), Blocks.CARPET.purple()};
			for (int f = -3; f <= 3; f++)
				for (int r = -3; r <= 3; r++) {
					if (Math.max(Math.abs(f), Math.abs(r)) == 3) {
						if (Math.abs(f) == 3 && Math.abs(r) == 3) put(at(f, r, 0), Blocks.JACK_O_LANTERN);
					} else if ((f != 0 || r != 0) && l.getBlockState(at(f, r, -1)).isSolid()) put(at(f, r, 0), colors[Math.floorMod(f + r * 2, colors.length)]);
				}
			put(at(2, -2, 0), Blocks.WOOL.white());
			put(at(2, -1, 0), Blocks.WOOL.pink());
			put(at(2, 2, 0), Blocks.CAKE);
			give(p, new ItemStack(Items.COOKIE, 8));
			ItemStack pillows = new ItemStack(Items.SNOWBALL, 16);
			pillows.set(DataComponents.CUSTOM_NAME, Component.literal("🛏️ כרית"));
			give(p, pillows);
			g.say("🌙 מסיבת פיג'מות!!! יש עוגיות, כריות למלחמת כריות, ואחר כך סיפור. תכתוב \"בוקר טוב\" כשתרצה לסיים 💤");
		}

		@Override
		boolean tick() {
			if (ticks % 40 == 0)
				l.sendParticles(ParticleTypes.NOTE, start.x, start.y + 2.5, start.z, 4, 2.5, 0.5, 2.5, 1);
			// pillow fight, then the story
			if (ticks % 60 == 0 && ticks < 20 * 40) {
				g.swingNow();
				l.sendParticles(ParticleTypes.CLOUD, p.getX(), p.getY() + 1.2, p.getZ(), 25, 0.4, 0.4, 0.4, 0.05);
				sound(SoundEvents.WOOL_HIT, 1f);
				line("🛏️ פוף! כרית!");
			}
			int story = (ticks - 20 * 45) / (20 * 12);
			if (ticks >= 20 * 45 && (ticks - 20 * 45) % (20 * 12) == 0 && story < STORY.length) g.say(STORY[story]);
			return over || ticks >= 20 * 105;
		}

		@Override
		void cleanUp() {
			if (on) {
				on = false;
				g.weather("time set day");
				g.setOutfit(0);
				var inv = p.getInventory();
				for (int i = 0; i < inv.getContainerSize(); i++)
					if (inv.getItem(i).is(Items.SNOWBALL) && inv.getItem(i).has(DataComponents.CUSTOM_NAME)) inv.setItem(i, ItemStack.EMPTY);
				g.say("☀️ בוקר טוב! זו הייתה המסיבה הכי כיפית 💕");
				g.progressEvent(p, "עשינו מסיבת פיג'מות", 10, "parties");
			}
			super.cleanUp();
		}
	}

	// ========== birthday surprises ==========

	private static final class Presents extends Scene {
		private final List<BlockPos> boxes = new ArrayList<>();
		private int opened, done = -1;

		void begin() {
			Block[] colors = {Blocks.WOOL.red(), Blocks.WOOL.blue(), Blocks.WOOL.yellow(), Blocks.WOOL.purple(), Blocks.WOOL.lime()};
			var random = g.getRandom();
			for (int tries = 0; tries < 300 && boxes.size() < colors.length; tries++) {
				BlockPos column = at(random.nextInt(21) - 10, random.nextInt(21) - 10, 0);
				for (int up = 4; up >= -4; up--) {
					BlockPos pos = column.above(up);
					if (!l.getBlockState(pos.below()).isSolid() || !l.getBlockState(pos).canBeReplaced() || pos.distSqr(at(0, 0, 0)) < 9
							|| boxes.contains(pos.below()) || boxes.contains(pos)) continue;
					put(pos, colors[boxes.size()]);
					if (before.containsKey(pos)) boxes.add(pos.immutable());
					break;
				}
			}
			g.say("🎁 יש לך " + boxes.size() + " מתנות מוחבאות מסביב! תמצא אותן ותעשה עליהן קליק ימני 🎉");
		}

		@Override
		boolean use(BlockPos pos) {
			if (!boxes.remove(pos)) return false;
			l.setBlock(pos, before.remove(pos), 2);
			Item[][] gifts = {{Items.DIAMOND}, {Items.COOKIE}, {Items.FIREWORK_ROCKET}, {Items.GOLDEN_APPLE}, {Items.EMERALD}};
			Item gift = gifts[opened % gifts.length][0];
			give(p, new ItemStack(gift, gift == Items.GOLDEN_APPLE ? 2 : 8));
			opened++;
			l.sendParticles(ParticleTypes.TOTEM_OF_UNDYING, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 40, 0.3, 0.3, 0.3, 0.3);
			sound(SoundEvents.PLAYER_LEVELUP, 1.4f);
			if (boxes.isEmpty()) done = ticks;
			else line("🎁 נשארו " + boxes.size());
			return true;
		}

		@Override
		boolean tick() {
			// a little sparkle over the presents so they can be found
			if (ticks % 20 == 0)
				for (BlockPos b : boxes)
					l.sendParticles(ParticleTypes.HAPPY_VILLAGER, b.getX() + 0.5, b.getY() + 1.3, b.getZ() + 0.5, 3, 0.2, 0.3, 0.2, 0);
			if (done < 0) return false;
			Progress.title(p, "🎂 מזל טוב!!!", "מצאת את כל המתנות 💕");
			g.fireworksShow();
			g.say("🎂🎉 מזל טוב!!! מצאת את כל המתנות! [song:1]");
			g.progressEvent(p, "מצאת את הפתעות יום ההולדת", 15, "birthdays");
			return true;
		}
	}

	// ========== her shop ==========

	private static final class Shop implements Merchant {
		private final MerchantOffers offers = new MerchantOffers();
		private final GiantEntity g;
		private Player customer;

		Shop(GiantEntity g) {
			this.g = g;
			// you sell her things for emeralds...
			buy(Items.DANDELION, 5);
			buy(Items.POPPY, 5);
			buy(Items.COBBLESTONE, 32);
			buy(Items.OAK_LOG, 8);
			buy(Items.WHEAT, 10);
			// ...and buy her things with them
			sell(1, Items.COOKIE, 8);
			sell(2, Items.CAKE, 1);
			sell(1, Items.FIREWORK_ROCKET, 8);
			sell(2, Items.NAME_TAG, 1);
			sell(3, Items.SADDLE, 1);
			sell(4, Items.GOLDEN_APPLE, 1);
			sell(8, Items.DIAMOND, 1);
			sell(20, Items.ELYTRA, 1);
		}

		private void buy(Item what, int count) {
			offers.add(new MerchantOffer(new ItemCost(what, count), new ItemStack(Items.EMERALD), 999, 0, 0f));
		}

		private void sell(int emeralds, Item what, int count) {
			offers.add(new MerchantOffer(new ItemCost(Items.EMERALD, emeralds), new ItemStack(what, count), 999, 0, 0f));
		}

		@Override public void setTradingPlayer(Player player) { customer = player; }
		@Override public Player getTradingPlayer() { return customer; }
		@Override public MerchantOffers getOffers() { return offers; }
		@Override public void overrideOffers(MerchantOffers o) {}

		@Override
		public void notifyTrade(MerchantOffer offer) {
			offer.increaseUses();
			g.swingNow();
		}

		@Override public void notifyTradeUpdated(ItemStack stack) {}
		@Override public int getVillagerXp() { return 0; }
		@Override public void overrideXp(int xp) {}
		@Override public boolean showProgressBar() { return false; }
		@Override public SoundEvent getNotifyTradeSound() { return SoundEvents.NOTE_BLOCK_BELL.value(); }
		@Override public boolean isClientSide() { return false; }
		@Override public boolean stillValid(Player player) { return player == customer && player.isAlive() && !g.isRemoved(); }
	}

	private static void openShop(GiantEntity g, ServerPlayer p) {
		Shop shop = new Shop(g);
		shops.put(p.getUUID(), shop);
		g.orderStay();
		// a first visit comes with a little pocket money
		if (p.getInventory().countItem(Items.EMERALD) == 0 && !p.entityTags().contains("giantfriend_pocket_money")) {
			p.addTag("giantfriend_pocket_money");
			give(p, new ItemStack(Items.EMERALD, 5));
			g.say("🛍️ ברוך הבא לחנות שלי! מתנה לקונה חדש: 5 אמרלדים 💚");
		} else g.say("🛍️ ברוך הבא לחנות שלי! אפשר לקנות, וגם למכור לי פרחים, עץ ואבנים 💚");
		shop.setTradingPlayer(p);
		shop.openTradingScreen(p, Component.literal("🛍️ החנות של הענקית"), 1);
	}

	// ========== the garden ==========

	private static void garden(GiantEntity g, ServerPlayer p) {
		ServerLevel l = p.level();
		Direction ahead = p.getDirection(), right = ahead.getClockWise();
		BlockPos centre = BlockPos.containing(p.position()).relative(ahead, 5).below();
		// only on open, flat enough ground, so no house gets dug up
		for (int f = -3; f <= 3; f++)
			for (int r = -3; r <= 3; r++) {
				BlockPos soil = centre.relative(ahead, f).relative(right, r);
				BlockState ground = l.getBlockState(soil);
				BlockState above = l.getBlockState(soil.above());
				if (!ground.isSolid() || ground.hasBlockEntity() || !above.canBeReplaced() || !above.getFluidState().isEmpty()
						|| GardenLock.protects(p, soil)) {
					g.say("אין פה מקום פנוי ושטוח לגינה 🌱 בוא נלך למקום פתוח ותבקש שוב");
					return;
				}
			}
		Builder.record();
		Block[] crops = {Blocks.WHEAT, Blocks.CARROTS, Blocks.POTATOES};
		Block[] flowers = {Blocks.POPPY, Blocks.DANDELION, Blocks.CORNFLOWER, Blocks.ALLIUM};
		for (int f = -3; f <= 3; f++)
			for (int r = -3; r <= 3; r++) {
				BlockPos soil = centre.relative(ahead, f).relative(right, r);
				boolean edge = Math.max(Math.abs(f), Math.abs(r)) == 3;
				if (f == 0 && r == 0) {
					Builder.set(l, soil, Blocks.WATER.defaultBlockState());
					Builder.set(l, soil.above(), Blocks.LILY_PAD.defaultBlockState());
				} else if (edge) {
					Builder.set(l, soil, Blocks.GRASS_BLOCK.defaultBlockState());
					Builder.set(l, soil.above(), flowers[Math.floorMod(f + r, flowers.length)].defaultBlockState());
				} else {
					Builder.set(l, soil, Blocks.FARMLAND.defaultBlockState());
					Builder.set(l, soil.above(), crops[Math.floorMod(f, crops.length)].defaultBlockState());
				}
			}
		History.push(l, Builder.stopRecord());
		g.swingNow();
		g.say("🌱 שתלתי לנו גינה! תכתוב \"תשקי את הגינה\" כדי שתגדל, ו\"קטיף\" כשהיא מוכנה 🥕");
		g.progressEvent(p, "שתלנו גינה", 8, "gardens");
	}

	private static List<BlockPos> crops(ServerPlayer p) {
		List<BlockPos> found = new ArrayList<>();
		BlockPos c = p.blockPosition();
		for (BlockPos pos : BlockPos.betweenClosed(c.offset(-14, -4, -14), c.offset(14, 4, 14)))
			if (p.level().getBlockState(pos).getBlock() instanceof CropBlock) found.add(pos.immutable());
		return found;
	}

	private static void water(GiantEntity g, ServerPlayer p) {
		ServerLevel l = p.level();
		int grew = 0;
		List<BlockPos> all = crops(p);
		for (BlockPos pos : all) {
			BlockState s = l.getBlockState(pos);
			CropBlock crop = (CropBlock) s.getBlock();
			l.sendParticles(ParticleTypes.SPLASH, pos.getX() + 0.5, pos.getY() + 1, pos.getZ() + 0.5, 8, 0.3, 0.2, 0.3, 0.05);
			if (!crop.isMaxAge(s)) {
				l.setBlock(pos, crop.getStateForAge(Math.min(crop.getMaxAge(), crop.getAge(s) + 3)), 2);
				grew++;
			}
		}
		g.swingNow();
		g.say(all.isEmpty() ? "אין פה גינה 🤷‍♀️ תכתוב \"תשתלי גינה\""
				: grew == 0 ? "🌾 הכל כבר גדל! תכתוב \"קטיף\"" : "💦 השקיתי! " + grew + " צמחים גדלו 🌱");
	}

	private static void harvest(GiantEntity g, ServerPlayer p) {
		ServerLevel l = p.level();
		int picked = 0;
		for (BlockPos pos : crops(p)) {
			BlockState s = l.getBlockState(pos);
			CropBlock crop = (CropBlock) s.getBlock();
			if (!crop.isMaxAge(s) || GardenLock.protects(p, pos)) continue;
			give(p, new ItemStack(s.is(Blocks.CARROTS) ? Items.CARROT : s.is(Blocks.POTATOES) ? Items.POTATO
					: s.is(Blocks.BEETROOTS) ? Items.BEETROOT : Items.WHEAT, 2));
			l.setBlock(pos, crop.getStateForAge(0), 3); // planted again straight away
			picked++;
		}
		g.swingNow();
		g.say(picked == 0 ? "עוד אין מה לקטוף 🌱 תכתוב \"תשקי את הגינה\"" : "🥕 קטפנו " + picked + " צמחים ושתלתי מחדש! 🧺");
	}

	// ========== the puppy ==========

	/** 0..GROWN for your puppy, -1 for any other wolf. */
	private static int stage(Entity e) {
		for (String tag : e.entityTags())
			if (tag.startsWith(PUPPY)) return Integer.parseInt(tag.substring(PUPPY.length()));
		return -1;
	}

	private static boolean isDogFood(ItemStack s) {
		return s.is(Items.BONE) || s.is(Items.BEEF) || s.is(Items.COOKED_BEEF) || s.is(Items.CHICKEN) || s.is(Items.COOKED_CHICKEN)
				|| s.is(Items.PORKCHOP) || s.is(Items.COOKED_PORKCHOP) || s.is(Items.MUTTON) || s.is(Items.COOKED_MUTTON);
	}

	private static Wolf puppyOf(ServerPlayer p) {
		var found = p.level().getEntities(EntityTypes.WOLF, w -> w.isAlive() && stage(w) >= 0 && w.isOwnedBy(p));
		return found.isEmpty() ? null : found.get(0);
	}

	private static void adopt(GiantEntity g, ServerPlayer p) {
		if (puppyOf(p) != null) {
			g.say("כבר יש לנו גור! 🐶 תכתוב \"איפה הגור\"");
			return;
		}
		ServerLevel l = p.level();
		Wolf dog = EntityTypes.WOLF.create(l, EntitySpawnReason.COMMAND);
		if (dog == null) return;
		Vec3 at = p.position().add(p.getLookAngle().multiply(2, 0, 2));
		dog.snapTo(at.x, p.getY(), at.z, p.getYRot() + 180, 0);
		dog.tame(p);
		dog.setBaby(true);
		dog.setAge(Integer.MIN_VALUE / 2); // grows by being fed, not by waiting
		dog.setCustomName(Component.literal("🐶 הגור שלנו"));
		dog.setPersistenceRequired();
		dog.addTag(PUPPY + 0);
		l.addFreshEntity(dog);
		give(p, new ItemStack(Items.BONE, 3));
		g.say("🐶 אימצנו גור! תאכיל אותו (קליק ימני עם עצם או בשר) והוא יגדל 🦴");
		g.progressEvent(p, "אימצנו גור", 10, "puppies");
	}

	private static void feed(ServerPlayer p, Wolf dog) {
		ServerLevel l = p.level();
		int was = stage(dog);
		int now = Math.min(GROWN, was + 1);
		dog.entityTags().remove(PUPPY + was);
		dog.addTag(PUPPY + now);
		dog.setHealth(dog.getMaxHealth());
		l.sendParticles(ParticleTypes.HEART, dog.getX(), dog.getY() + 1, dog.getZ(), 6, 0.3, 0.3, 0.3, 0);
		l.playSound(null, dog.getX(), dog.getY(), dog.getZ(), SoundEvents.PLAYER_BURP, SoundSource.NEUTRAL, 0.6f, 1.6f);
		if (was >= GROWN) {
			p.sendOverlayMessage(Component.literal("🐶 נהנה מהאוכל!"));
			return;
		}
		if (now < GROWN) {
			p.sendOverlayMessage(Component.literal("🐶 הגור גדל " + now + "/" + GROWN));
			return;
		}
		dog.setAge(0);
		dog.setBaby(false);
		var size = dog.getAttribute(Attributes.SCALE);
		if (size != null) size.setBaseValue(1.4);
		dog.setCustomName(Component.literal("🐕 הכלב שלנו"));
		Progress.title(p, "🐕 הגור גדל!", "עכשיו הוא כלב שומר גדול 💪");
	}

	private static void callPuppy(GiantEntity g, ServerPlayer p) {
		Wolf dog = puppyOf(p);
		if (dog == null) {
			g.say("אין פה גור שלנו 🤷‍♀️ אם עוד לא אימצנו, תכתוב \"לאמץ גור\"");
			return;
		}
		dog.setOrderedToSit(false);
		dog.snapTo(p.getX() + 1, p.getY(), p.getZ(), dog.getYRot(), 0);
		g.say("🐶 הנה הוא!");
	}

	// ========== the photo album ==========

	private static Path albumFile(ServerPlayer p) {
		return p.level().getServer().getWorldPath(LevelResource.ROOT).resolve("giantfriend_album_" + p.getUUID() + ".txt");
	}

	private static List<String> pictures(ServerPlayer p) {
		try {
			Path file = albumFile(p);
			return Files.exists(file) ? new ArrayList<>(Files.readAllLines(file, StandardCharsets.UTF_8)) : new ArrayList<>();
		} catch (IOException e) {
			return new ArrayList<>();
		}
	}

	private static void photo(GiantEntity g, ServerPlayer p) {
		List<String> all = pictures(p);
		long time = p.level().getOverworldClockTime() % 24000;
		String when = time < 12000 ? "☀️ ביום" : "🌙 בלילה";
		String where = p.level().dimension() == net.minecraft.world.level.Level.NETHER ? "בנת'ר"
				: p.level().dimension() == net.minecraft.world.level.Level.END ? "באנד" : "בעולם שלנו";
		String entry = "📸 יום " + (g.day() + 1) + " " + when + "\n" + where + "\nX " + p.getBlockX() + "  Z " + p.getBlockZ()
				+ (puppyOf(p) != null ? "\n🐶 גם הגור בתמונה" : "");
		all.add(entry.replace("\n", "\\n")); // one picture per line
		while (all.size() > 60) all.remove(0);
		try {
			Files.write(albumFile(p), all, StandardCharsets.UTF_8);
		} catch (IOException e) {
			g.say("לא הצלחתי לשמור את התמונה 😕");
			return;
		}
		g.say("📸 צ'יז!!! הדבקתי באלבום שלנו (תמונה " + all.size() + "). תכתוב \"אלבום\" לראות 💕 [selfie:1]");
	}

	private static void album(GiantEntity g, ServerPlayer p) {
		List<String> all = pictures(p);
		if (all.isEmpty()) {
			g.say("האלבום עוד ריק 📔 תכתוב \"תצלמי אותנו\"");
			return;
		}
		List<Filterable<Component>> pages = new ArrayList<>();
		for (String s : all) pages.add(Filterable.passThrough(Component.literal(s.replace("\\n", "\n"))));
		ItemStack book = new ItemStack(Items.WRITTEN_BOOK);
		book.set(DataComponents.WRITTEN_BOOK_CONTENT, new WrittenBookContent(Filterable.passThrough("האלבום שלנו"), "הענקית", 0, pages, true));
		var inv = p.getInventory();
		for (int i = 0; i < inv.getContainerSize(); i++)
			if (inv.getItem(i).is(Items.WRITTEN_BOOK) && inv.getItem(i).has(DataComponents.WRITTEN_BOOK_CONTENT)
					&& inv.getItem(i).get(DataComponents.WRITTEN_BOOK_CONTENT).title().raw().equals("האלבום שלנו")) {
				inv.setItem(i, book);
				g.say("📔 עדכנתי את האלבום שלנו!");
				return;
			}
		give(p, book);
		g.say("📔 הנה האלבום שלנו! (קליק ימני לקרוא)");
	}
}
