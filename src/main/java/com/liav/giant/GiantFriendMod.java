package com.liav.giant;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.message.v1.ServerMessageEvents;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.commands.Commands;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class GiantFriendMod implements ModInitializer {
	public static final String MOD_ID = "giantfriend";
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	public static final ResourceKey<EntityType<?>> GIANT_KEY =
			ResourceKey.create(Registries.ENTITY_TYPE, Identifier.fromNamespaceAndPath(MOD_ID, "giant"));

	// Base size is a normal player; the SCALE attribute (x10) makes her huge.
	public static final EntityType<GiantEntity> GIANT = Registry.register(
			BuiltInRegistries.ENTITY_TYPE,
			GIANT_KEY,
			EntityType.Builder.of(GiantEntity::new, MobCategory.MISC)
					.sized(0.6f, 2.0f) // same height as her model, so you can stand on her head
					.eyeHeight(1.8f)
					.clientTrackingRange(16)
					.build(GIANT_KEY));

	@Override
	public void onInitialize() {
		raiseSizeLimit();
		FabricDefaultAttributeRegistry.register(GIANT, GiantEntity.createAttributes());
		ParkBlocks.register();
		net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents.END_SERVER_TICK.register(server -> {
			Rides.tick(server);
			ParkGames.tick(server);
		});
		net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			Rides.stopAll(server);
			ParkGames.stopAll();
			History.forget();
		});

		// Her AI brain (for words she doesn't know) runs while a world is open.
		// (it starts only when she meets words she doesn't know, and rests after a few quiet minutes, to save memory)
		net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents.END_SERVER_TICK.register(srv -> {
			if (srv.getTickCount() % 600 == 0) Brain.idleCheck();
		});
		net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STOPPING.register(srv -> Brain.stop());

		// Clean-ups for things that may stay stuck if the world closed in the middle
		net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents.ENTITY_LOAD.register((e, level) -> {
			if (e.entityTags().contains(Extras.FROZEN_TAG) && e instanceof net.minecraft.world.entity.Mob m) {
				m.setNoAi(false);
				m.removeTag(Extras.FROZEN_TAG);
			}
			// (so: add this tag only AFTER addFreshEntity, otherwise the new entity is removed at once)
			if (e.entityTags().contains(Extras.TWIN_TAG)) e.discard();
		});
		net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> server.execute(() -> {
			ServerPlayer p = handler.getPlayer();
			if (p.entityTags().contains(Extras.FLY_TAG)) {
				p.removeTag(Extras.FLY_TAG);
				if (!p.isCreative() && !p.isSpectator()) {
					p.getAbilities().mayfly = false;
					p.getAbilities().flying = false;
					p.onUpdateAbilities();
				}
			}
		}));

		// Quests and the shooting range count what you beat
		net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents.AFTER_DEATH.register((e, src) -> {
			if (!(src.getEntity() instanceof ServerPlayer p) || !(e.level() instanceof net.minecraft.server.level.ServerLevel)) return;
			GiantEntity g = GiantEntity.findNearest(p, 200);
			if (g == null) return;
			if (e.entityTags().contains(Extras2.TARGET_TAG)) g.more.targetKilled(e, p);
			else if (e.getType() == net.minecraft.world.entity.EntityTypes.ZOMBIE) g.more.questCount(p, Extras2.Quest.ZOMBIES);
		});
		// She follows you through portals (Nether, End) - and in the End she goes for the dragon
		net.fabricmc.fabric.api.entity.event.v1.ServerEntityLevelChangeEvents.AFTER_PLAYER_CHANGE_LEVEL.register((p, from, to) -> {
			for (GiantEntity g : from.getEntities(GIANT, x -> x.bossPlayer() == p && !x.isSister() && x.isFollowing() && x.distanceTo(p) < 200)) {
				net.minecraft.world.phys.Vec3 at = p.position().add(3, 0, 3);
				var moved = g.teleport(new net.minecraft.world.level.portal.TeleportTransition(to, at, net.minecraft.world.phys.Vec3.ZERO,
						p.getYRot(), 0, net.minecraft.world.level.portal.TeleportTransition.DO_NOTHING));
				if (moved instanceof GiantEntity ng) {
					ng.setBoss(p);
					boolean end = to.dimension() == net.minecraft.world.level.Level.END;
					ng.say(end ? "🐉 הגענו לאנד! אני נלחמת בדרקון - תירה עליו חצים! 💪" : "באתי איתך! 💪 אני שומרת עליך כאן");
					if (end) ng.orderFight(x -> x instanceof net.minecraft.world.entity.boss.enderdragon.EnderDragon);
				}
			}
		});

		// Every chat message is sent to the giant's "brain".
		ServerMessageEvents.CHAT_MESSAGE.register((message, sender, params) -> {
			String text = message.signedContent();
			sender.level().getServer().execute(() -> ChatBrain.onChat(sender, text));
		});

		// closing the world: wake from dreams and remove the egg hunt, so nothing is left behind
		net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			for (var level : server.getAllLevels())
				for (GiantEntity g : level.getEntities(GIANT, x -> true)) g.ideas.stopGames(level);
		});

		// the big kindergarten: you stay inside, and can't break it
		net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents.END_SERVER_TICK.register(GardenLock::tick);
		// big you: higher jumps, longer reach, smashing; under her feet: squashed
		net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents.END_SERVER_TICK.register(BigAndSmall::tick);
		net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents.BEFORE.register((level, player, pos, state, blockEntity) ->
				!(player instanceof ServerPlayer p && GardenLock.protects(p, pos)));
		Activity.register();
		BigPowers.register();
		Battles.register();
		MiniGames.register();
		Family.register();
		LifeTogether.register();
		BigAndSmall.registerBigBreak(); // after the garden lock, so protected blocks never count
		net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents.AFTER_RESPAWN.register((from, to, alive) -> GardenLock.copy(from, to));

		// doctor tools (right click while inside her body)
		net.fabricmc.fabric.api.event.player.UseItemCallback.EVENT.register((player, level, hand) -> {
			if (!level.isClientSide() && player instanceof ServerPlayer p && level instanceof net.minecraft.server.level.ServerLevel sl
					&& p.entityTags().contains(BodyTrip.INSIDE)) {
				var held = p.getItemInHand(hand);
				for (GiantEntity g : sl.getEntities(GIANT, x -> x.trip != null && x.trip.isFor(p)))
					if (g.trip.useTool(p, held)) return net.minecraft.world.InteractionResult.SUCCESS;
			}
			return net.minecraft.world.InteractionResult.PASS;
		});
		// feeding the baby animals and riding the giant dog
		net.fabricmc.fabric.api.event.player.UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> Ideas.useOnAnimal(player, level, hand, entity));

		// /tpa -> teleport to your giant.  /tpa sister -> to the little sister.  /tpa <player> -> to a friend.
		CommandRegistrationCallback.EVENT.register((dispatcher, ctx, selection) -> dispatcher.register(
				Commands.literal("tpa")
						.executes(c -> tpTo(c.getSource().getPlayerOrException(), false))
						.then(Commands.literal("giant").executes(c -> tpTo(c.getSource().getPlayerOrException(), false)))
						.then(Commands.literal("sister").executes(c -> tpTo(c.getSource().getPlayerOrException(), true)))
						.then(Commands.argument("player", net.minecraft.commands.arguments.EntityArgument.player()).executes(c -> {
							ServerPlayer p = c.getSource().getPlayerOrException();
							ServerPlayer to = net.minecraft.commands.arguments.EntityArgument.getPlayer(c, "player");
							if (to.level() != p.level()) {
								p.sendSystemMessage(Component.literal("😕 " + to.getName().getString() + " בעולם אחר (נת'ר / אנד)"));
								return 0;
							}
							p.stopRiding();
							p.teleportTo(to.getX(), to.getY(), to.getZ());
							p.sendSystemMessage(Component.literal("✨ שוגרת אל " + to.getName().getString() + "!"));
							to.sendSystemMessage(Component.literal("✨ " + p.getName().getString() + " השתגר אליך!"));
							return 1;
						}))));

		// /giant  -> summon her next to you.   /giant remove -> send her away.
		CommandRegistrationCallback.EVENT.register((dispatcher, ctx, selection) -> dispatcher.register(
				Commands.literal("giant")
						.executes(c -> {
							ServerPlayer p = c.getSource().getPlayerOrException();
							GiantEntity g = GiantEntity.spawnNear(p);
							g.say("היי " + p.getName().getString() + "! אני הענקית שלך 💪 תלחץ G לתפריט עם כל הכפתורים, או תכתוב לי בצ'אט מה לעשות");
							return 1;
						})
						.then(Commands.literal("remove").executes(c -> {
							ServerPlayer p = c.getSource().getPlayerOrException();
							GardenLock.release(p);
							int n = 0;
							for (GiantEntity g : GiantEntity.findAll(p, 512)) {
								if (g.level() instanceof net.minecraft.server.level.ServerLevel sl) g.releaseHideout(sl); // put the world back
								if (g.trip != null && g.level() instanceof net.minecraft.server.level.ServerLevel sl2) g.trip.finish(sl2, false);
								if (g.level() instanceof net.minecraft.server.level.ServerLevel sl3) g.ideas.stopGames(sl3);
								g.discard();
								n++;
							}
							p.sendSystemMessage(Component.literal("הוסרו " + n + " ענקיות"));
							return n;
						}))
						// /giant house build|restore (testing)
						.then(Commands.literal("house").then(Commands.argument("what", StringArgumentType.word()).executes(c -> {
							var level = c.getSource().getLevel();
							var all = level.getEntities(GIANT, e -> true);
							if (all.isEmpty()) return 0;
							String what = StringArgumentType.getString(c, "what");
							String res = what.equals("sleep") ? all.get(0).debugSleep(level)
									: what.equals("stomp") ? "stomped " + all.get(0).stomp()
									: what.equals("press") ? all.get(0).debugPress(level)
									: what.startsWith("b_") ? debugBuild(level, all.get(0), what.substring(2))
									: String.valueOf(all.get(0).debugHouse(level, what.equals("build")));
							c.getSource().sendSuccess(() -> Component.literal(res), false);
							return 1;
						})))
						// /giant size <0.25-100>  (1 = your size, 10 = normal)
						.then(Commands.literal("size").then(Commands.argument("n", com.mojang.brigadier.arguments.DoubleArgumentType.doubleArg(GiantEntity.MIN_SIZE, GiantEntity.MAX_SIZE)).executes(c -> {
							var level = c.getSource().getLevel();
							double n = com.mojang.brigadier.arguments.DoubleArgumentType.getDouble(c, "n");
							int k = 0;
							double h = 0;
							for (GiantEntity g : level.getEntities(GIANT, e -> true)) { g.setSize(n); k++; h = g.getBbHeight(); }
							int count = k;
							double height = h;
							c.getSource().sendSuccess(() -> Component.literal("size " + n + " -> " + count + " giants, height " + Math.round(height) + " blocks"), false);
							return k;
						})))
						// /giant answer <1-4>  (clicking a trivia answer in chat)
						.then(Commands.literal("answer").then(Commands.argument("n", com.mojang.brigadier.arguments.IntegerArgumentType.integer(1, 4)).executes(c -> {
							ServerPlayer p = c.getSource().getPlayerOrException();
							GiantEntity g = GiantEntity.findNearest(p, 200);
							if (g != null) g.extras.answer(com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(c, "n"), p);
							return 1;
						})))
						// /giant ask <text> -> what her AI brain makes of it (testing)
						.then(Commands.literal("ask").then(Commands.argument("text", StringArgumentType.greedyString()).executes(c -> {
							var src = c.getSource();
							String text = StringArgumentType.getString(c, "text");
							Brain.ask(text, a -> src.getServer().execute(() -> src.sendSuccess(() -> Component.literal(
									a == null ? "no answer" : "command=" + a.command() + " | reply=" + a.reply()), false)));
							return 1;
						})))
						// /giant where <text> -> where she would take you (for testing)
						.then(Commands.literal("where").then(Commands.argument("text", StringArgumentType.greedyString()).executes(c -> {
							var level = c.getSource().getLevel();
							var all = level.getEntities(GIANT, e -> true);
							if (all.isEmpty()) return 0;
							String t = " " + StringArgumentType.getString(c, "text").toLowerCase(java.util.Locale.ROOT) + " ";
							Places.Found f = Places.find(t, level, all.get(0).blockPosition(), null, all.get(0));
							String msg = f == null ? "not found" : f == Places.NONE ? "no place in text" : f.name() + " @ " + f.pos().toShortString();
							c.getSource().sendSuccess(() -> Component.literal(msg), false);
							return 1;
						})))
						// /giant parse <text> -> shows how she understands an item request (for testing)
						.then(Commands.literal("parse").then(Commands.argument("text", StringArgumentType.greedyString()).executes(c -> {
							var level = c.getSource().getLevel();
							var all = level.getEntities(GIANT, e -> true);
							if (all.isEmpty()) {
								c.getSource().sendFailure(Component.literal("no giant loaded"));
								return 0;
							}
							String t = " " + StringArgumentType.getString(c, "text").toLowerCase(java.util.Locale.ROOT) + " ";
							ItemRequest.Result r = ItemRequest.parse(t, all.get(0));
							StringBuilder sb = new StringBuilder(String.join(" + ", r.said()));
							for (var st : r.items()) sb.append("\n").append(st.getItem()).append(" x").append(st.getCount()).append(' ').append(st.getEnchantments());
							c.getSource().sendSuccess(() -> Component.literal(sb.toString()), false);
							return 1;
						})))));

		LOGGER.info("Giant Friend loaded");
	}

	/** Testing: build one of her gifts next to her. */
	private static String debugBuild(net.minecraft.server.level.ServerLevel l, GiantEntity g, String kind) {
		var pos = g.position();
		var look = new net.minecraft.world.phys.Vec3(1, 0, 0);
		var at = Builder.ahead(l, pos, look, 12);
		switch (kind) {
			case "tree" -> Builder.treeHouse(l, at);
			case "castle" -> Builder.castle(l, Builder.ahead(l, pos, look, 30));
			case "island" -> Builder.island(l, at);
			case "rainbow" -> Builder.rainbow(l, pos, look);
			case "coaster" -> Builder.coaster(l, at);
			case "portal" -> Builder.portal(l, at, net.minecraft.core.Direction.EAST);
			case "heart" -> Builder.picture(l, pos, look, "heart");
			case "treasure" -> { return "treasure at " + Builder.treasure(l, g.blockPosition(), g.getRandom()); }
			case "park" -> Builder.amusementPark(l, Builder.ahead(l, pos, look, 40));
			case "school" -> Builder.school(l, Builder.ahead(l, pos, look, 70));
			case "volcano" -> { return "crater " + Builder.volcano(l, Builder.ahead(l, pos, look, 100)); }
			case "stadium" -> Builder.stadium(l, Builder.ahead(l, pos, look, 140));
			case "ship" -> { return "cockpit " + Builder.spaceship(l, Builder.ahead(l, pos, look, 170)); }
			case "planet" -> { return "planet top " + Builder.planet(l, g.blockPosition().above(60)); }
			case "maze" -> { return "maze entrance " + Builder.maze(l, Builder.ahead(l, pos, look, 210), g.getRandom()); }
			case "portrait" -> Builder.portrait(l, pos, new net.minecraft.world.phys.Vec3(0, 0, 1));
			default -> { return "unknown"; }
		}
		return "built " + kind + " at " + at.toShortString();
	}

	/** Minecraft's size (scale) attribute stops at 16 - she can grow up to 100. Runs on client and server. */
	private static void raiseSizeLimit() {
		try {
			Object attr = net.minecraft.world.entity.ai.attributes.Attributes.SCALE.value();
			java.lang.reflect.Field max = net.minecraft.world.entity.ai.attributes.RangedAttribute.class.getDeclaredField("maxValue");
			max.setAccessible(true);
			max.setDouble(attr, GiantEntity.MAX_SIZE);
			// a huge you can click on things far below (normal limit: 64 blocks)
			max.setDouble(net.minecraft.world.entity.ai.attributes.Attributes.ENTITY_INTERACTION_RANGE.value(), 256);
			max.setDouble(net.minecraft.world.entity.ai.attributes.Attributes.BLOCK_INTERACTION_RANGE.value(), 512);
			// and you can shrink to 1/100 when you ride her while she shrinks
			java.lang.reflect.Field min = net.minecraft.world.entity.ai.attributes.RangedAttribute.class.getDeclaredField("minValue");
			min.setAccessible(true);
			min.setDouble(attr, GiantEntity.MIN_PLAYER_SIZE);
			LOGGER.info("Giant size limit raised to {}", GiantEntity.MAX_SIZE);
		} catch (ReflectiveOperationException | RuntimeException e) {
			LOGGER.warn("Could not raise the size limit (she stays max 16): {}", e.toString());
		}
	}

	/** Teleports you next to your giant (or her little sister). */
	static int tpTo(ServerPlayer p, boolean sister) {
		var l = (net.minecraft.server.level.ServerLevel) p.level();
		GiantEntity g = l.getEntities(GIANT, x -> x.isSister() == sister).stream()
				.min(java.util.Comparator.comparingDouble((GiantEntity x) -> (x.bossPlayer() == p ? 0 : 1e12) + x.distanceToSqr(p))).orElse(null);
		if (g == null) {
			p.sendSystemMessage(Component.literal(sister ? "🩵 אין פה אחות קטנה - תכתוב \"תקראי לאחות קטנה\"" : "אין פה ענקית - תכתוב /giant כדי לזמן אותה"));
			return 0;
		}
		if (!sister && g.love() == GiantEntity.Love.KIDNAPPED && g.bossPlayer() == p) {
			p.sendSystemMessage(Component.literal("😜 לא לא! אתה בכלוב שלה... אפשר לברוח רק כשהיא ישנה"));
			return 0;
		}
		var look = g.getLookAngle().multiply(1, 0, 1);
		look = look.lengthSqr() < 1e-4 ? new net.minecraft.world.phys.Vec3(0, 0, 1) : look.normalize();
		double off = g.getBbWidth() / 2 + 2, x = g.getX() + look.x * off, z = g.getZ() + look.z * off;
		int y = Builder.ground(l, (int) Math.floor(x), (int) Math.floor(z));
		p.stopRiding();
		p.teleportTo(x, y, z);
		p.sendSystemMessage(Component.literal("✨ שוגרת אל " + (sister ? "האחות הקטנה" : "הענקית") + "!"));
		g.say(sister ? "🩵 היי! באת לשחק איתי? 😄" : "הופה! הגעת אליי 😄");
		return 1;
	}
}
