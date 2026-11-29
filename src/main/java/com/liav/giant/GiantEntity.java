package com.liav.giant;

import java.util.ArrayDeque;
import java.util.Comparator;
import java.util.Deque;
import java.util.List;
import java.util.UUID;
import java.util.ArrayList;
import java.util.function.Predicate;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public class GiantEntity extends PathfinderMob {
	public static final double SCALE = 10.0;
	public static final double MAX_SIZE = 100.0;
	public static final double MIN_PLAYER_SIZE = 0.01;
	public static final double MIN_SIZE = 0.1;
	/** Above this size she's a "titan": she glides over the ground instead of bumping into every block (no lag). */
	public static final double TITAN = 16.0;

	public enum Mode { IDLE, FOLLOW, HOLD, CARRY, MINE, FIGHT, FIGHT_PLAYER, WISH, RIDE, TRAVEL, DANCE, FAIRY, HIDING, RACE, TAG, CHASE, SNOWBALL, SEEK, MINIGAME }

	/** Where she holds you: in her hand, hugged to her chest, or sitting on her shoulder. Synced so the client draws you in the right spot. */
	public static final byte IN_HAND = 0, HUGGED = 1, ON_SHOULDER = 2, CONTROLLED = 3;
	private static final EntityDataAccessor<Byte> HOLD_STYLE = SynchedEntityData.defineId(GiantEntity.class, EntityDataSerializers.BYTE);
	/** Id of the player carrying her in their hand (-1 = nobody). Synced so your own screen keeps her right on your hand. */
	private static final EntityDataAccessor<Integer> CARRIER = SynchedEntityData.defineId(GiantEntity.class, EntityDataSerializers.INT);
	/** Roles swapped WITH skins: you look like her and she looks like you (client side, see PlayerSkinMixin). */
	private static final EntityDataAccessor<Boolean> SKINS_SWAPPED = SynchedEntityData.defineId(GiantEntity.class, EntityDataSerializers.BOOLEAN);
	/** Where you carry her: 0 = on your hand, 1 = on your head, 2 = on your shoulder. */
	private static final EntityDataAccessor<Byte> CARRY_SPOT = SynchedEntityData.defineId(GiantEntity.class, EntityDataSerializers.BYTE);
	/** She's flying around you like a fairy. */
	private static final EntityDataAccessor<Boolean> FLYING = SynchedEntityData.defineId(GiantEntity.class, EntityDataSerializers.BOOLEAN);
	/** Her clothes: 0 normal, 1 pajamas, 2 dress, 3 netherite, 4 princess. */
	private static final EntityDataAccessor<Byte> OUTFIT = SynchedEntityData.defineId(GiantEntity.class, EntityDataSerializers.BYTE);

	final Extras extras = new Extras(this);
	final Extras2 more = new Extras2(this);
	/** The blocks her last build replaced (for "undo"). */
	/** Blocks put there for a short time (race goal); saved so they're cleaned up even if the world closes. */
	final java.util.Map<BlockPos, net.minecraft.world.level.block.state.BlockState> tempBlocks = new java.util.HashMap<>();
	private final java.util.Map<BlockPos, net.minecraft.world.level.block.state.BlockState> restoreOnLoad = new java.util.HashMap<>();
	final Progress progress = new Progress();               // hers: mood, shared diary, travel book
	final java.util.Map<UUID, Progress> friends = new java.util.LinkedHashMap<>(); // each friend: level, achievements, memories
	private final java.util.Set<UUID> greetedNow = new java.util.HashSet<>();
	private boolean sister;
	SisterPlay play;
	BlockPos garden; // her kindergarten
	BodyTrip trip;   // you are inside her body (doctor game)
	final Ideas ideas = new Ideas(this);
	private long lastGreet = -100000;

	private final SimpleContainer bag = new SimpleContainer(27);
	private Mode mode = Mode.FOLLOW;
	private ServerPlayer boss;            // the player she listens to
	private LivingEntity enemy;           // current fight target
	private Predicate<LivingEntity> enemyFilter;
	private final Deque<BlockPos> digQueue = new ArrayDeque<>();
	private BlockPos digCenter;
	private int attackCooldown;
	private boolean filledBag;

	// ---- feelings ----
	public enum Love { OK, ASKING, SITTING, KIDNAPPED }
	private static final int LONELY_TICKS = 5 * 60 * 20;   // 5 minutes without playing
	private static final int ANSWER_TICKS = 30 * 20;       // 30 seconds to answer her
	private static final int DEBT_TICKS = 3 * 60 * 20;     // 3 minutes to pay her
	private Love love = Love.OK;
	private long lastPlayed = -1;
	private long askedAt;
	private Gift owed;          // what you promised her for the last favor
	private long owedSince;
	private Vec3 sitSpot;
	private Hideout hideout;                                   // her house + your cage while she keeps you
	private final Deque<Long> escapeHits = new ArrayDeque<>(); // when you hit her while caged
	private static final int ESCAPE_HITS = 12, ESCAPE_WINDOW = 5 * 20;
	private int refusals;
	private final CageGames games = new CageGames();
	private boolean asleep;
	private ArenaDuel duel;
	private long sleepUntil, lastTickleLine;
	private static final int SLEEP_TICKS = 90 * 20;
	private Conversation.Ask ask = Conversation.Ask.NONE;

	public Conversation.Ask ask() { return ask; }
	public void setAsk(Conversation.Ask a) { ask = a; }

	/** First "no" = a warning, second = kidnapped. Returns true if she kidnaps you now. */
	public boolean warnBeforeKidnap() {
		if (refusals >= 1) {
			refusals = 0;
			startKidnap();
			return true;
		}
		refusals = 1;
		return false;
	}

	/** You told her to go away - she walks off sadly and waits. */
	public void goAway() {
		stopAll();
		ejectPassengers();
		if (boss != null) {
			Vec3 away = position().subtract(boss.position()).multiply(1, 0, 1);
			if (away.lengthSqr() < 0.01) away = new Vec3(1, 0, 0);
			Vec3 to = boss.position().add(away.normalize().scale(30));
			walkTo(to, 0.8);
		}
		mode = Mode.IDLE;
	}

	/** Things she asks for in return for a favor. */
	public record Gift(net.minecraft.world.item.Item item, String name, Wish wish) {
		Gift(net.minecraft.world.item.Item item, String name) { this(item, name, null); }
		public boolean isWish() { return wish != null; }
	}

	/** Most of the time she doesn't want stuff - she wants to cuddle and carry you around. */
	public enum Wish { HOLD, CARRY, HUG, SHOULDER }
	private static final Gift[] WISHES = {
			new Gift(null, "להחזיק אותך ביד שלי ולהסתכל עליך קצת 🤲", Wish.HOLD),
			new Gift(null, "לסחוב אותך לטיול 🚶‍♀️", Wish.CARRY),
			new Gift(null, "חיבוק גדול 🤗", Wish.HUG),
			new Gift(null, "לשים אותך על הכתף שלי ולטייל ככה 🥰", Wish.SHOULDER),
	};
	private static final int WISH_TICKS = 40 * 20;
	private Wish doing;
	private long wishUntil;
	private Vec3 strollTarget;
	private double strollHeading;

	// ---- riding, travelling, playing ----
	/** Is the jump key down for this rider? The client replaces this with the real key. */
	public static java.util.function.Predicate<Player> JUMP_KEY =
			p -> p instanceof ServerPlayer sp && sp.getLastClientInput().jump();
	private Vec3 travelTarget;
	private String travelName;
	private BlockPos home;
	private int danceTicks;
	private long lastDefendLine;
	private static final Gift[] GIFTS = {
			new Gift(Items.POPPY, "פרח אדום 🌹"),
			new Gift(Items.DANDELION, "פרח צהוב 🌼"),
			new Gift(Items.COOKIE, "עוגייה 🍪"),
			new Gift(Items.APPLE, "תפוח 🍎"),
			new Gift(Items.BREAD, "לחם 🍞"),
			new Gift(Items.CAKE, "עוגה 🎂"),
			new Gift(Items.SWEET_BERRIES, "פירות יער 🫐"),
			new Gift(Items.CARROT, "גזר 🥕"),
			new Gift(Items.DIAMOND, "יהלום אחד 💎"),
			new Gift(Items.EMERALD, "אמרלד 💚"),
	};

	public GiantEntity(EntityType<? extends PathfinderMob> type, Level level) {
		super(type, level);
		setPersistenceRequired();
		setCustomName(Component.literal("ענקית").withStyle(ChatFormatting.LIGHT_PURPLE));
		setCustomNameVisible(true);
		refreshDimensions(); // make the hitbox x10 too, not only the picture
	}

	@Override
	public void tick() {
		// the scale is known only after the entity is created - keep the hitbox in sync (client + server)
		if (tickCount < 5 || tickCount % 40 == 0) refreshDimensions();
		boolean titan = isTitan();
		Player carrier = carrier();
		boolean flying = entityData.get(FLYING);
		noPhysics = titan || carrier != null || flying;
		setNoGravity(titan || carrier != null || flying);
		super.tick();
		if (carrier != null) {
			// sitting on your right hand, looking at you
			double ps = carrier.getScale();
			float yaw = carrier.yBodyRot * ((float) Math.PI / 180f);
			double fx = -Math.sin(yaw), fz = Math.cos(yaw);   // forward
			double rx = -Math.cos(yaw), rz = -Math.sin(yaw);  // right
			byte spot = entityData.get(CARRY_SPOT);
			double f = spot == 0 ? 0.45 : spot == 1 ? -0.05 : 0.0, r = spot == 0 ? 0.38 : spot == 1 ? 0 : 0.3;
			double up = spot == 0 ? 0.78 : spot == 1 ? 1.85 : 1.45;
			double x = carrier.getX() + fx * f * ps + rx * r * ps;
			double z = carrier.getZ() + fz * f * ps + rz * r * ps;
			double y = carrier.getY() + up * ps;
			setPos(x, y, z);
			setDeltaMovement(Vec3.ZERO);
			float face = spot == 0 ? carrier.yBodyRot + 180f : carrier.yBodyRot; // on your head/shoulder she looks where you look
			setYRot(face);
			yBodyRot = yHeadRot = face;
			fallDistance = 0;
		}
		// a titan walks on top of the land (and the sea), whatever is under her
		if (titan && !isPassenger() && isLocalInstanceAuthoritative()) {
			double ground = groundAt(getX(), getZ());
			if (!Double.isNaN(ground)) { // never sink into the void when the world around isn't loaded yet
				double y = getY() + Math.max(-1.5, Math.min(3, ground - getY()));
				if (Math.abs(y - getY()) > 0.01) setPos(getX(), Math.max(y, ground - 0.5), getZ());
			}
			Vec3 v = getDeltaMovement();
			if (v.y != 0) setDeltaMovement(v.x, 0, v.z);
		}
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		super.defineSynchedData(builder);
		builder.define(HOLD_STYLE, IN_HAND);
		builder.define(CARRIER, -1);
		builder.define(SKINS_SWAPPED, false);
		builder.define(CARRY_SPOT, (byte) 0);
		builder.define(FLYING, false);
		builder.define(OUTFIT, (byte) 0);
	}

	private void setHoldStyle(byte style) { entityData.set(HOLD_STYLE, style); }

	public static AttributeSupplier.Builder createAttributes() {
		return PathfinderMob.createMobAttributes()
				.add(Attributes.SCALE, SCALE)
				.add(Attributes.MAX_HEALTH, 500)
				.add(Attributes.MOVEMENT_SPEED, 0.45)
				.add(Attributes.ATTACK_DAMAGE, 60)
				.add(Attributes.KNOCKBACK_RESISTANCE, 1.0)
				.add(Attributes.STEP_HEIGHT, 10.0)
				.add(Attributes.SAFE_FALL_DISTANCE, 200.0)
				.add(Attributes.FOLLOW_RANGE, 128.0);
	}

	// ---------- spawning / finding ----------

	public static GiantEntity spawnNear(ServerPlayer p) {
		ServerLevel level = p.level();
		GiantEntity g = GiantFriendMod.GIANT.create(level, EntitySpawnReason.COMMAND);
		Vec3 look = p.getLookAngle().multiply(1, 0, 1).normalize();
		Vec3 pos = p.position().add(look.scale(12));
		// stand on the ground at that spot (not inside it, not in the air)
		int groundY = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
				(int) Math.floor(pos.x), (int) Math.floor(pos.z));
		g.snapTo(pos.x, groundY, pos.z, p.getYRot() + 180f, 0f);
		g.refreshDimensions();
		g.boss = p;
		level.addFreshEntity(g);
		return g;
	}

	public static List<GiantEntity> findAll(ServerPlayer p, double range) {
		return p.level().getEntitiesOfClass(GiantEntity.class, p.getBoundingBox().inflate(range), Entity::isAlive);
	}

	public static GiantEntity findNearest(ServerPlayer p, double range) {
		return findAll(p, range).stream().filter(g -> !g.sister && !g.entityTags().contains(Extras.TWIN_TAG)).min(Comparator.comparingDouble(g -> g.distanceToSqr(p))).orElse(null);
	}

	// ---------- the bag (netherite she owns but does not wear) ----------

	private void fillBagOnce() {
		if (getCustomName() == null) {
			setCustomName(Component.literal("ענקית").withStyle(ChatFormatting.LIGHT_PURPLE));
			setCustomNameVisible(true);
		}
		if (filledBag) return;
		filledBag = true;
		if (!bag.isEmpty()) return;
		bag.addItem(enchanted(new ItemStack(Items.NETHERITE_HELMET), Enchantments.PROTECTION, 10, Enchantments.UNBREAKING, 10));
		bag.addItem(enchanted(new ItemStack(Items.NETHERITE_CHESTPLATE), Enchantments.PROTECTION, 10, Enchantments.UNBREAKING, 10));
		bag.addItem(enchanted(new ItemStack(Items.NETHERITE_LEGGINGS), Enchantments.PROTECTION, 10, Enchantments.UNBREAKING, 10));
		bag.addItem(enchanted(new ItemStack(Items.NETHERITE_BOOTS), Enchantments.PROTECTION, 10, Enchantments.UNBREAKING, 10));
		bag.addItem(enchanted(new ItemStack(Items.NETHERITE_SWORD), Enchantments.SHARPNESS, 20, Enchantments.LOOTING, 10));
		bag.addItem(enchanted(new ItemStack(Items.NETHERITE_PICKAXE), Enchantments.EFFICIENCY, 10, Enchantments.FORTUNE, 10));
		bag.addItem(enchanted(new ItemStack(Items.NETHERITE_AXE), Enchantments.SHARPNESS, 20, Enchantments.EFFICIENCY, 10));
		bag.addItem(enchanted(new ItemStack(Items.NETHERITE_SHOVEL), Enchantments.EFFICIENCY, 10, Enchantments.UNBREAKING, 10));
	}

	public ItemStack enchanted(ItemStack stack, ResourceKey<Enchantment> a, int la, ResourceKey<Enchantment> b, int lb) {
		var lookup = level().registryAccess().lookupOrThrow(Registries.ENCHANTMENT);
		stack.enchant(lookup.getOrThrow(a), la);
		if (b != null) stack.enchant(lookup.getOrThrow(b), lb);
		return stack;
	}

	public SimpleContainer bag() {
		fillBagOnce();
		return bag;
	}

	/** Takes the first item in her bag matching the filter, or empty. */
	public ItemStack takeFromBag(Predicate<ItemStack> filter) {
		fillBagOnce();
		for (int i = 0; i < bag.getContainerSize(); i++) {
			ItemStack s = bag.getItem(i);
			if (!s.isEmpty() && filter.test(s)) {
				bag.setItem(i, ItemStack.EMPTY);
				return s;
			}
		}
		return ItemStack.EMPTY;
	}

	@Override
	protected InteractionResult mobInteract(Player player, InteractionHand hand) {
		if (!level().isClientSide()) {
			ItemStack held = player.getItemInHand(hand);
			if (isGift(held)) {
				ItemStack one = held.copyWithCount(1);
				held.shrink(1);
				receiveGift(one);
				return InteractionResult.SUCCESS;
			}
			if (isSmallFor(player) && held.isEmpty() && !player.isShiftKeyDown() && player instanceof ServerPlayer sp) {
				if (carriedBy(sp)) putDownBy(sp);
				else pickedUpBy(sp);
				return InteractionResult.SUCCESS;
			}
			fillBagOnce();
			player.openMenu(new SimpleMenuProvider(
					(id, inv, p) -> ChestMenu.threeRows(id, inv, bag),
					Component.literal("התיק של הענקית")));
		}
		return InteractionResult.SUCCESS;
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput out) {
		super.addAdditionalSaveData(out);
		out.putBoolean("FilledBag", filledBag);
		if (home != null) out.putLong("Home", home.asLong());
		if (hideout != null) hideout.save(out.child("Hideout"));
		progress.save(out.child("Progress"));
		StringBuilder ids = new StringBuilder();
		for (var e : friends.entrySet()) {
			ids.append(e.getKey()).append(';');
			e.getValue().save(out.child("Friend_" + e.getKey()));
		}
		out.putString("FriendIds", ids.toString());
		// short-lived blocks (cloud seat, race goal): remembered so they get removed after a reload
		java.util.Map<BlockPos, net.minecraft.world.level.block.state.BlockState> temp = new java.util.HashMap<>(tempBlocks);
		temp.putAll(cloudBlocks);
		long[] tp = new long[temp.size()];
		int[] ti = new int[temp.size()];
		int k = 0;
		for (var e : temp.entrySet()) { tp[k] = e.getKey().asLong(); ti[k++] = net.minecraft.world.level.block.Block.getId(e.getValue()); }
		StringBuilder sb = new StringBuilder();
		for (long v : tp) sb.append(v).append(',');
		out.putString("TempPos", sb.toString());
		out.putIntArray("TempIds", ti);
		out.putBoolean("Sister", sister);
		if (garden != null) out.putLong("Garden", garden.asLong());
		if (trip != null) out.putString("BodyTrip", trip.save());
		out.putBoolean("MoodWeather", ideas.weather);
		out.putInt("Outfit", entityData.get(OUTFIT));
		ContainerHelper.saveAllItems(out.child("Bag"), bag.getItems());
	}

	@Override
	protected void readAdditionalSaveData(ValueInput in) {
		super.readAdditionalSaveData(in);
		filledBag = in.getBooleanOr("FilledBag", false);
		in.getLong("Home").ifPresent(l -> home = BlockPos.of(l));
		hideout = in.child("Hideout").map(Hideout::load).orElse(null);
		in.child("Progress").ifPresent(progress::load);
		for (String id : in.getStringOr("FriendIds", "").split(";")) {
			if (id.isBlank()) continue;
			try {
				UUID u = UUID.fromString(id);
				Progress f = new Progress();
				in.child("Friend_" + id).ifPresent(f::load);
				friends.put(u, f);
			} catch (IllegalArgumentException ignored) {}
		}
		String[] tps = in.getStringOr("TempPos", "").split(",");
		int[] tis = in.getIntArray("TempIds").orElse(new int[0]);
		for (int k = 0; k < Math.min(tps.length, tis.length); k++)
			try { restoreOnLoad.put(BlockPos.of(Long.parseLong(tps[k])), net.minecraft.world.level.block.Block.stateById(tis[k])); } catch (NumberFormatException ignored) {}
		sister = in.getBooleanOr("Sister", false);
		long gp = in.getLongOr("Garden", Long.MIN_VALUE);
		garden = gp == Long.MIN_VALUE ? null : BlockPos.of(gp);
		String bt = in.getStringOr("BodyTrip", "");
		trip = bt.isEmpty() ? null : BodyTrip.load(this, bt);
		ideas.weather = in.getBooleanOr("MoodWeather", false);
		entityData.set(OUTFIT, (byte) in.getIntOr("Outfit", 0));
		if (hideout != null) love = Love.KIDNAPPED;
		in.child("Bag").ifPresent(c -> ContainerHelper.loadAllItems(c, bag.getItems()));
	}

	// ---------- talking ----------

	/** Goes up every time somebody writes in the chat, so an answer to you is never swallowed. */
	static int chatTurn;
	private String lastSaid;
	private long lastSaidAt;
	private int lastSaidTurn;

	public void say(String msg) {
		// the same line again and again (without you writing anything) is shown only once
		if (msg.equals(lastSaid) && lastSaidTurn == chatTurn && level().getGameTime() - lastSaidAt < 20 * 30) return;
		lastSaid = msg;
		lastSaidAt = level().getGameTime();
		lastSaidTurn = chatTurn;
		msg = msg.replace("\uFE0F", ""); // the game font shows these "emoji style" marks as boxes
		if (level() instanceof ServerLevel sl) {
			sl.getServer().getPlayerList().broadcastSystemMessage(
					(sister ? Component.literal("<אחות קטנה> ").withStyle(ChatFormatting.AQUA) : Component.literal("<ענקית> ").withStyle(ChatFormatting.LIGHT_PURPLE))
							.append(Component.literal(msg).withStyle(ChatFormatting.WHITE)), false);
		}
	}

	// ---------- orders (called by ChatBrain) ----------

	public void setBoss(ServerPlayer p) { this.boss = p; }
	public Mode mode() { return mode; }
	public Love love() { return love; }

	/** Only when she's just standing or following - not in games, kidnapping, doctor trips or while you carry her. */
	boolean canSquash() {
		return !sister && love == Love.OK && (mode == Mode.IDLE || mode == Mode.FOLLOW) && carrier() == null
				&& !isVehicle() && trip == null;
	}
	public Gift owed() { return owed; }

	/** Any time you play with her, the 5-minute loneliness timer restarts. */
	public void played() { lastPlayed = level().getGameTime(); }

	/** She did you a favor - now she wants something back. */
	public void askForPayment() {
		owedSince = level().getGameTime();
		if (random.nextFloat() < 0.75f) {
			owed = WISHES[random.nextInt(WISHES.length)];
			say("בתמורה אני רוצה " + owed.name() + " מסכים? תכתוב כן 💕");
		} else {
			owed = GIFTS[random.nextInt(GIFTS.length)];
			say("בתמורה אני רוצה " + owed.name() + " (או כל אוכל או פרח) - קליק ימני עליי עם זה ביד, או תזרוק לידי עם Q 😊");
		}
	}

	/** You said yes to her wish - now she cuddles / carries you for a while, and then you're even. */
	public void startWish() {
		if (owed == null || !owed.isWish() || boss == null) return;
		Wish w = owed.wish();
		stopAll();
		doing = w;
		wishUntil = level().getGameTime() + (w == Wish.HUG || w == Wish.HOLD ? WISH_TICKS / 2 : WISH_TICKS);
		owedSince = level().getGameTime();
		grab(w == Wish.HUG ? HUGGED : w == Wish.SHOULDER ? ON_SHOULDER : IN_HAND);
		mode = Mode.WISH;
		strollTarget = null;
		say(switch (w) {
			case HOLD -> "יששש! 🤲 אתה כל כך קטן וחמוד...";
			case CARRY -> "יאללה טיול! 🚶‍♀️ אני בוחרת לאן!";
			case HUG -> "בוא אליי! 🤗💕";
			case SHOULDER -> "הופה, על הכתף! 🥰 תחזיק חזק!";
		});
	}

	public boolean busyWithWish() { return mode == Mode.WISH; }

	/** How she holds you right now (the client uses this to pose her arms). */
	public byte holdStyle() { return entityData.get(HOLD_STYLE); }

	// ---------- following + protecting you ----------

	private void tickFollow(ServerLevel level) {
		// anything hostile close to you? she fights it first
		if (enemy != null && (!enemy.isAlive() || enemy.distanceTo(boss) > 40)) enemy = null;
		if (enemy == null && tickCount % 10 == 0) {
			enemy = level.getEntitiesOfClass(LivingEntity.class, boss.getBoundingBox().inflate(16),
							e -> e.isAlive() && e instanceof net.minecraft.world.entity.monster.Enemy && !(e instanceof GiantEntity))
					.stream().min(Comparator.comparingDouble(e -> e.distanceToSqr(boss))).orElse(null);
			if (enemy != null && level.getGameTime() - lastDefendLine > 600) {
				lastDefendLine = level.getGameTime();
				say("אף אחד לא נוגע בך! 💢");
			}
		}
		boolean titan = isTitan();
		if (enemy != null) {
			if (!titan) {
				attack(level, enemy, (float) getAttributeValue(Attributes.ATTACK_DAMAGE), 10);
				return;
			}
			// a titan doesn't walk over to the monster (she'd walk right over you) - she zaps it from where she is
			if (attackCooldown <= 0) {
				attackCooldown = 10;
				hitAnimation();
				enemy.hurtServer(level, damageSources().mobAttack(this), (float) getAttributeValue(Attributes.ATTACK_DAMAGE));
			}
		}
		lookAtBoss();
		double dist = flatDistanceToBoss();
		double keep = keepDistance();
		if (dist > keep) walkTo(towardBoss(keep - 2), 1.0); // close enough: she stays put, so she never walks onto you
		// stuck in blocks, or left far behind? she just teleports to you
		if (tickCount % 20 == 0) {
			if (dist > keep && dist > lastFollowDist - 1.0) stuckTicks += 20;
			else stuckTicks = 0;
			lastFollowDist = dist;
			if (stuckTicks >= 80 || dist > keep + 58) {
				teleportToBoss();
				if (level().getGameTime() - lastTeleportLine > 400) {
					lastTeleportLine = level().getGameTime();
					say("🌀 נתקעתי, אז פשוט השתגרתי אלייך! 😄");
				}
			}
		}
	}

	/** How far from you she stops: the bigger she is (or you are), the further. */
	private double keepDistance() {
		return Math.max(14, getBbWidth() / 2 + boss.getBbWidth() / 2 + 10);
	}

	private double flatDistanceToBoss() {
		return Math.hypot(boss.getX() - getX(), boss.getZ() - getZ());
	}

	/** The spot on the line between you and her that is {@code away} blocks from you (on her side). */
	private Vec3 towardBoss(double away) {
		Vec3 d = position().subtract(boss.position()).multiply(1, 0, 1);
		if (d.lengthSqr() < 0.01) d = boss.getLookAngle().multiply(1, 0, 1);
		if (d.lengthSqr() < 0.01) d = new Vec3(0, 0, 1);
		d = d.normalize().scale(away);
		return new Vec3(boss.getX() + d.x, getY(), boss.getZ() + d.z);
	}

	private double lastFollowDist;
	private int stuckTicks;
	private long lastTeleportLine;

	/** "Phone call": she drops from the sky right next to you. */
	public void dropFromSky() {
		if (boss == null || !(level() instanceof ServerLevel sl)) return;
		stopAll();
		entityData.set(CARRIER, -1);
		Vec3 look = boss.getLookAngle().multiply(1, 0, 1).normalize().scale(getBbWidth() / 2 + 4);
		teleportTo(boss.getX() + look.x, boss.getY() + 25, boss.getZ() + look.z);
		sl.sendParticles(net.minecraft.core.particles.ParticleTypes.CLOUD, getX(), getY(), getZ(), 60, 2, 1, 2, 0.1);
		say("📞 הלו? באה!!! 🪂");
		mode = Mode.FOLLOW;
	}

	/** Appears next to you, on safe ground, a little behind you. */
	public void teleportToBoss() {
		if (boss == null || !(level() instanceof ServerLevel sl) || boss.level() != level()) return;
		stuckTicks = 0;
		double back = getBbWidth() / 2 + boss.getBbWidth() / 2 + (isTitan() ? 10 : 3);
		Vec3 look = boss.getLookAngle().multiply(1, 0, 1);
		if (look.lengthSqr() < 1e-4) look = new Vec3(0, 0, 1);
		look = look.normalize();
		for (int tryN = 0; tryN < 8; tryN++) {
			double a = Math.PI + tryN * Math.PI / 4; // behind you first, then around
			double cx = Math.cos(a), sx = Math.sin(a);
			Vec3 dir = new Vec3(look.x * cx - look.z * sx, 0, look.x * sx + look.z * cx);
			double x = boss.getX() + dir.x * back, z = boss.getZ() + dir.z * back;
			int y = sl.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(x), (int) Math.floor(z));
			if (Math.abs(y - boss.getY()) > 12 && tryN < 7) continue; // not on top of a mountain / in a cave far below
			setDeltaMovement(Vec3.ZERO);
			getNavigation().stop();
			teleportTo(x, y, z);
			lastFollowDist = flatDistanceToBoss();
			return;
		}
	}

	/** Floating where something else puts her (flying with wings, on a dragon, as a boat). */
	void setHovering(boolean on) {
		entityData.set(FLYING, on);
		if (on) getNavigation().stop();
	}

	// ---------- size ----------

	public double size() { return getAttributeBaseValue(Attributes.SCALE); }

	public boolean isTitan() { return getAttributeValue(Attributes.SCALE) > TITAN; }

	/** Ground height under her (5 samples), works on client and server. */
	/** Ground height under her (5 samples). Returns NaN if that part of the world isn't loaded (then she must not move up/down). */
	private double groundAt(double x, double z) {
		double r = Math.min(getBbWidth() / 2 - 0.5, 20);
		int best = Integer.MIN_VALUE;
		for (double[] o : new double[][] {{0, 0}, {r, r}, {r, -r}, {-r, r}, {-r, -r}}) {
			int bx = (int) Math.floor(x + o[0]), bz = (int) Math.floor(z + o[1]);
			if (!level().hasChunk(bx >> 4, bz >> 4)) continue; // not loaded: an unloaded chunk looks like a bottomless hole
			best = Math.max(best, level().getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, bx, bz));
		}
		return best <= level().getMinY() + 1 ? Double.NaN : best;
	}

	// a titan is too big to check every block / drop of water inside her body each tick
	@Override
	protected boolean updateFluidInteraction() {
		return isTitan() ? false : super.updateFluidInteraction();
	}

	@Override
	protected void applyEffectsFromBlocks() {
		if (!isTitan()) super.applyEffectsFromBlocks();
	}

	/** Grow or shrink her (1 = your size, 10 = normal giant, 16 = biggest). */
	public void setSize(double scale) {
		scale = Math.max(MIN_SIZE, Math.min(MAX_SIZE, scale));
		double before = size();
		// you're sitting on her? you shrink / grow together with her, so she stays just as big compared to you
		if (boss != null && (boss.getVehicle() == this || bossOnTop()) && before > 0) {
			var ps = boss.getAttribute(Attributes.SCALE);
			if (ps != null) ps.setBaseValue(Math.max(MIN_PLAYER_SIZE, Math.min(MAX_SIZE, ps.getBaseValue() * scale / before)));
		}
		noPhysics = scale > TITAN; // set first, so the game doesn't search the whole area for free space (a long freeze)
		getAttribute(Attributes.SCALE).setBaseValue(scale);
		// small giants walk a bit slower and climb less, so they don't zoom around
		getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(scale > TITAN ? Math.min(1.5, 0.45 * scale / TITAN)
				: Math.max(0.25, Math.min(0.45, 0.25 + scale * 0.02)));
		getAttribute(Attributes.STEP_HEIGHT).setBaseValue(Math.max(1.0, Math.min(scale, 20)));
		refreshDimensions();
		if (onGround() || scale > 1) teleportTo(getX(), getY(), getZ()); // re-sync position after the size change
		// she grew right on top of you? she moves aside
		if (scale > before && scale >= 8 && boss != null && boss.level() == level() && !boss.isPassenger() && !bossOnTop()
				&& entityData.get(CARRIER) == -1 && flatDistanceToBoss() < getBbWidth() / 2 + boss.getBbWidth() / 2 + 2)
			teleportToBoss();
	}

	// ---------- you drive her ----------

	public void orderRide() {
		stopAll();
		grab(CONTROLLED);
		mode = Mode.RIDE;
		getNavigation().stop();
	}

	@Override
	public LivingEntity getControllingPassenger() {
		if (entityData.get(HOLD_STYLE) == CONTROLLED && getFirstPassenger() instanceof Player p) return p;
		return super.getControllingPassenger();
	}

	@Override
	protected void tickRidden(Player rider, Vec3 input) {
		super.tickRidden(rider, input);
		setRot(rider.getYRot(), rider.getXRot() * 0.25f);
		yRotO = yBodyRot = yHeadRot = getYRot();
		if (onGround() && JUMP_KEY.test(rider)) {
			Vec3 v = getDeltaMovement();
			setDeltaMovement(v.x, 1.15, v.z); // a giant jump: about 7 blocks high
		}
	}

	@Override
	protected Vec3 getRiddenInput(Player rider, Vec3 travel) {
		float side = rider.xxa * 0.6f;
		float fwd = rider.zza;
		if (fwd < 0) fwd *= 0.5f;
		return new Vec3(side, 0, fwd);
	}

	@Override
	protected float getRiddenSpeed(Player rider) {
		return (float) getAttributeValue(Attributes.MOVEMENT_SPEED) * 0.8f;
	}

	private void tickRide(ServerLevel level) {
		if (!hasPassenger(boss)) {
			setHoldStyle(IN_HAND);
			mode = Mode.FOLLOW;
			say("ירדת! 🙂 תגיד לי מתי לשחק שוב");
			return;
		}
		// she smashes monsters she walks into, and trees/leaves in her way
		if (attackCooldown <= 0) {
			LivingEntity near = level.getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(5),
					e -> e.isAlive() && e instanceof net.minecraft.world.entity.monster.Enemy && !(e instanceof GiantEntity))
					.stream().findFirst().orElse(null);
			if (near != null) {
				attackCooldown = 12;
				hitAnimation();
				near.hurtServer(level, damageSources().mobAttack(this), (float) getAttributeValue(Attributes.ATTACK_DAMAGE));
			}
		}
		smashSoftBlocksAhead(level);
	}

	// ---------- she takes you somewhere ----------

	public void orderTravel(BlockPos target, String name) {
		stopAll();
		travelTarget = new Vec3(target.getX() + 0.5, target.getY(), target.getZ() + 0.5);
		travelName = name;
		grab(ON_SHOULDER);
		mode = Mode.TRAVEL;
		getNavigation().stop();
	}

	public void setHome(BlockPos pos) { home = pos; }
	public BlockPos home() { return home; }

	private void tickTravel(ServerLevel level) {
		if (travelTarget == null) { mode = Mode.FOLLOW; return; }
		if (!hasPassenger(boss)) {
			say("ירדת באמצע הדרך 😮 תגיד \"תמשיכי\" ואני אקח אותך ל" + travelName);
			mode = Mode.IDLE;
			return;
		}
		double dx = travelTarget.x - getX(), dz = travelTarget.z - getZ();
		double dist = Math.sqrt(dx * dx + dz * dz);
		if (dist < 6) {
			travelTarget = null;
			ejectPassengers();
			setHoldStyle(IN_HAND);
			mode = Mode.FOLLOW;
			say("הגענו ל" + travelName + "! 🎉");
			progress.visited(travelName, getBlockX(), getBlockZ());
			more.arrived(level);
			if (boss != null) progressEvent(boss, "טיילנו ל" + travelName, 5, "travels");
			return;
		}
		// big giant steps: about 24 blocks a second
		double step = Math.min(1.2, dist);
		double nx = getX() + dx / dist * step, nz = getZ() + dz / dist * step;
		double ground = groundUnder(level, nx, nz);
		double ny = Math.max(ground, getY() + Math.max(-2, Math.min(2, ground - getY())));
		float yaw = (float) (Math.atan2(dz, dx) * 180 / Math.PI) - 90f;
		setDeltaMovement(Vec3.ZERO);
		setPos(nx, ny, nz);
		setYRot(yaw);
		yBodyRot = yHeadRot = yaw;
		if (tickCount % 600 == 0) say("עוד " + (int) dist + " בלוקים ל" + travelName + " 🚶‍♀️");
	}

	public void resumeTravel() {
		if (travelTarget == null) return;
		grab(ON_SHOULDER);
		mode = Mode.TRAVEL;
	}

	public boolean hasTravel() { return travelTarget != null; }

	/** Highest ground (or water surface) under her whole body, so she walks on top of hills and seas. */
	private double groundUnder(ServerLevel level, double x, double z) {
		double r = getBbWidth() / 2 - 0.5;
		int best = Integer.MIN_VALUE;
		for (double[] o : new double[][] {{0, 0}, {r, r}, {r, -r}, {-r, r}, {-r, -r}})
			best = Math.max(best, level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
					(int) Math.floor(x + o[0]), (int) Math.floor(z + o[1])));
		return best;
	}

	// ---------- fun ----------

	public void doJump() {
		if (onGround()) {
			setDeltaMovement(getDeltaMovement().x, 1.15, getDeltaMovement().z);
			needsSync = true;
		}
	}

	public void orderDance() { orderDance(200); }

	public void orderDance(int ticks) {
		stopAll();
		danceTicks = ticks;
		mode = Mode.DANCE;
		getNavigation().stop();
	}

	private void tickDance() {
		if (--danceTicks <= 0) { mode = Mode.FOLLOW; say("פפפ, איזה כיף! 💃"); return; }
		float yaw = getYRot() + 18f;
		setYRot(yaw);
		yBodyRot = yHeadRot = yaw;
		if (danceTicks % 10 == 0) hitAnimation();
		if (danceTicks % 40 == 0) doJump();
	}

	/** Throws you high up in the air - you float down slowly. */
	public void throwBoss() {
		if (boss == null) return;
		ejectPassengers();
		boss.stopRiding();
		Vec3 look = boss.getLookAngle().multiply(1, 0, 1).normalize().scale(1.2);
		boss.setDeltaMovement(look.x, 3.0, look.z);
		boss.connection.send(new net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket(boss));
		boss.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.SLOW_FALLING, 20 * 12, 0, false, false));
		mode = Mode.FOLLOW;
	}

	// ---------- roles swap: when she's small, YOU carry HER ----------

	/** How many times bigger she is than this player (a giant of 1 next to a player of 0.01 is 100x bigger!). */
	public double ratioTo(Player p) {
		return p == null ? size() : size() / Math.max(MIN_PLAYER_SIZE, p.getScale());
	}

	/** "Small" and "huge" are compared to YOU: if you shrank, a normal-size giant is still huge for you. */
	public boolean isSmallFor(Player p) { return ratioTo(p) <= 2.0; }
	public boolean isHugeFor(Player p) { return ratioTo(p) >= 12.0; }

	public boolean isSmall() { return isSmallFor(boss); }

	/** Looks at you - but not when you're right next to / under her (then every tiny step of yours would spin her around). */
	void lookAtBoss() {
		if (boss == null) return;
		double dx = boss.getX() - getX(), dz = boss.getZ() - getZ();
		if (Math.sqrt(dx * dx + dz * dz) > getBbWidth() / 2 + 1.5) getLookControl().setLookAt(boss);
	}

	// ---------- never stuck: if she can't get anywhere for 3 seconds, she hops forward ----------

	private Vec3 lastProgressPos = Vec3.ZERO;
	private int noProgress, spinTicks;

	private void unstick(ServerLevel level) {
		if (tickCount % 20 != 0) return;
		boolean trying = getMoveControl().hasWanted() && !isTitan() && !isPassenger()
				&& (mode == Mode.FIGHT || mode == Mode.MINE || mode == Mode.WISH || mode == Mode.CARRY);
		Vec3 now = position();
		if (trying && now.distanceTo(lastProgressPos) < 0.6) noProgress += 20;
		else noProgress = 0;
		lastProgressPos = now;
		if (noProgress < 60) return;
		noProgress = 0;
		Vec3 goal = new Vec3(getMoveControl().getWantedX(), getY(), getMoveControl().getWantedZ());
		Vec3 dir = goal.subtract(now).multiply(1, 0, 1);
		if (dir.lengthSqr() < 1) return;
		double step = Math.min(8 + getBbWidth(), dir.length());
		dir = dir.normalize();
		double x = getX() + dir.x * step, z = getZ() + dir.z * step;
		double y = groundAt(x, z);
		if (Double.isNaN(y)) return; // that part of the world isn't loaded - don't hop into nothing
		setDeltaMovement(Vec3.ZERO);
		teleportTo(x, y, z);
		level.sendParticles(net.minecraft.core.particles.ParticleTypes.POOF, x, y + 1, z, 30, 1, 1, 1, 0.05);
		if (mode == Mode.WISH) strollTarget = null;
	}

	// ---------- more things YOU do to her ----------

	public void hearts(int n) {
		if (level() instanceof ServerLevel sl)
			sl.sendParticles(net.minecraft.core.particles.ParticleTypes.HEART, getX(), getY() + getBbHeight(), getZ(), n,
					getBbWidth() / 2, getBbHeight() / 4, getBbWidth() / 2, 0.1);
	}

	public void tickled() {
		hitAnimation();
		hearts(8);
		say(random.nextBoolean() ? "חחחחחחחח די!!! 😂😂 זה מדגדג!" : "היהיהיהי 🤭 לא בבטן!! חחחח");
	}

	public void spunBy() {
		spinTicks = 40;
		say("ווווווו!!! 🌀 אני מסתובבת!");
	}

	public void fedBy() {
		hearts(6);
		owed = null;
		played();
		say("יאמי!!! 😋🍪 תודה! (זה נחשב גם כתשלום 💕)");
	}

	public void intoPocket(ServerPlayer p) {
		setSize(0.3);
		pickedUpBy(p);
		say("אני בכיס שלך! 👖 כמה חמים פה 🥰");
	}
	public boolean isHuge() { return isHugeFor(boss); }

	/** Really huge in the world (needed to change the weather / sky - being big only compared to a tiny you isn't enough). */
	public boolean isWorldHuge() { return size() >= 12.0; }

	private static final String[] CARRIED_LINES = {
			"ככה זה מרגיש להיות קטנה! 😆", "וואו, אתה כל כך גבוה מפה! 😮", "לאן אתה לוקח אותי? 🥰",
			"תיזהר לא להפיל אותי! 😅", "עכשיו אני מבינה למה אתה אוהב שאני מחזיקה אותך 💕",
	};

	public Player carrier() {
		int id = entityData.get(CARRIER);
		return id == -1 ? null : level().getEntity(id) instanceof Player p ? p : null;
	}

	public boolean carriedBy(Player p) { return entityData.get(CARRIER) == p.getId(); }

	/** You pick her up: she shrinks to fit (0.1) and sits on your hand. */
	public void pickedUpBy(ServerPlayer p) {
		stopAll();
		ejectPassengers();
		stopRiding();
		boss = p;
		double fit = Math.max(MIN_SIZE, 0.25 * p.getScale());
		if (size() > fit * 5) setSize(fit); // shrinks to fit in your hand
		entityData.set(CARRIER, p.getId());
		entityData.set(CARRY_SPOT, (byte) 0);
		entityData.set(FLYING, false);
		mode = Mode.IDLE;
		say("הופה! אני על היד שלך! 😆 עכשיו התחלפנו בתפקידים! (\"אני אוריד אותך\" או קליק ימני כדי להוריד)");
	}

	public void putDownBy(ServerPlayer p) {
		entityData.set(CARRIER, -1);
		Vec3 front = p.position().add(p.getLookAngle().multiply(1, 0, 1).normalize().scale(1.2 * p.getScale()));
		teleportTo(front.x, p.getY(), front.z);
		mode = Mode.FOLLOW;
		say("תודה על הטרמפ! 😄");
	}

	public void thrownBy(ServerPlayer p) {
		entityData.set(CARRIER, -1);
		Vec3 look = p.getLookAngle().multiply(1, 0, 1).normalize();
		setDeltaMovement(look.x * 1.6, 0.9, look.z * 1.6);
		needsSync = true;
		mode = Mode.FOLLOW;
		say("וויייייי!!! 😆🚀");
	}

	/** Climbs from your hand onto your head (1) or shoulder (2). */
	public void climbOnto(ServerPlayer p, byte spot) {
		if (!carriedBy(p)) pickedUpBy(p);
		entityData.set(CARRY_SPOT, spot);
	}

	// ---------- a tiny fairy flying around your head ----------

	public void becomeFairy() {
		stopAll();
		entityData.set(CARRIER, -1);
		if (size() > 0.6) setSize(0.3);
		entityData.set(FLYING, true);
		mode = Mode.FAIRY;
	}

	private void tickFairy(ServerLevel level) {
		if (boss == null) return;
		double ps = boss.getScale();
		double a = tickCount * 0.12;
		double r = 1.2 * ps + 0.4;
		Vec3 to = new Vec3(boss.getX() + Math.cos(a) * r, boss.getY() + 1.6 * ps + Math.sin(tickCount * 0.25) * 0.25 * ps, boss.getZ() + Math.sin(a) * r);
		Vec3 now = position();
		setPos(now.lerp(to, 0.35));
		setDeltaMovement(Vec3.ZERO);
		float yaw = (float) (Math.atan2(to.z - now.z, to.x - now.x) * 180 / Math.PI) - 90f;
		setYRot(yaw);
		yBodyRot = yHeadRot = yaw;
		if (tickCount % 3 == 0)
			level.sendParticles(net.minecraft.core.particles.ParticleTypes.END_ROD, getX(), getY() + getBbHeight() / 2, getZ(), 1, 0.05, 0.05, 0.05, 0.01);
		if (tickCount % 400 == 0) say(random.nextBoolean() ? "✨ טינג טינג! אני פיה קטנה! 🧚‍♀️" : "🧚‍♀️ אני עפה סביבך! ✨");
	}

	// ---------- hide and seek ----------

	private long hidingSince;

	/** She runs off and hides somewhere 15-35 blocks away. Find her! */
	public boolean hide() {
		if (boss == null || !(level() instanceof ServerLevel sl)) return false;
		stopAll();
		entityData.set(CARRIER, -1);
		for (int i = 0; i < 20; i++) {
			double a = random.nextDouble() * Math.PI * 2, d = 15 + random.nextDouble() * 20;
			double x = boss.getX() + Math.cos(a) * d, z = boss.getZ() + Math.sin(a) * d;
			int y = sl.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(x), (int) Math.floor(z));
			if (Math.abs(y - boss.getY()) > 10) continue;
			sl.sendParticles(net.minecraft.core.particles.ParticleTypes.POOF, getX(), getY() + 0.5, getZ(), 20, 0.3, 0.3, 0.3, 0.02);
			teleportTo(x, y, z);
			mode = Mode.HIDING;
			hidingSince = sl.getGameTime();
			return true;
		}
		return false;
	}

	public boolean hiding() { return mode == Mode.HIDING; }

	/** "Where are you?" while hiding: hot or cold. */
	public String hotCold() {
		double d = distanceTo(boss);
		return d < 8 ? "🔥🔥 רותח!!! אתה ממש קרוב!" : d < 15 ? "🔥 חם!" : d < 25 ? "🌤️ פושר..." : "🥶 קר! אתה רחוק";
	}

	private void tickHiding(ServerLevel level) {
		getNavigation().stop();
		if (distanceTo(boss) < Math.max(3, getBbWidth() + 2)) {
			mode = Mode.FOLLOW;
			hearts(10);
			say("😆 מצאת אותי!!! 🎉 אתה הכי טוב במחבואים! עוד פעם? (\"מחבואים\")");
			progressEvent(boss, "מצאת אותי במחבואים", 5, "hideFound");
			return;
		}
		if (level.getGameTime() - hidingSince > 20 * 120) {
			addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.GLOWING, 20 * 30, 0));
			say("טוב, אני זוהרת עכשיו כדי שתמצא אותי ✨😄 (" + hotCold() + ")");
			hidingSince = level.getGameTime();
		}
	}

	// ---------- big: rains and a cloud to sit on ----------

	private int rainLeft;
	private net.minecraft.world.item.Item rainItem = Items.COOKIE;

	public void itemRain(net.minecraft.world.item.Item item) {
		rainItem = item;
		rainLeft = 60;
	}

	private void tickRain(ServerLevel level) {
		if (rainLeft <= 0 || boss == null || tickCount % 2 != 0) return;
		rainLeft--;
		double a = random.nextDouble() * Math.PI * 2, d = random.nextDouble() * 6;
		var ie = new net.minecraft.world.entity.item.ItemEntity(level, boss.getX() + Math.cos(a) * d, boss.getY() + 12, boss.getZ() + Math.sin(a) * d,
				new ItemStack(rainItem));
		level.addFreshEntity(ie);
	}

	private final java.util.Map<BlockPos, net.minecraft.world.level.block.state.BlockState> cloudBlocks = new java.util.HashMap<>();
	private long cloudUntil;

	/** Builds you a fluffy cloud up in the sky and puts you on it (it disappears after 2 minutes). */
	public void cloudSeat() {
		if (boss == null || !(level() instanceof ServerLevel sl)) return;
		removeCloud(sl);
		ejectPassengers();
		boss.stopRiding();
		int cy = (int) Math.min(sl.getMaxY() - 5, Math.max(boss.getY() + 50, 195));
		BlockPos c = new BlockPos(boss.getBlockX(), cy, boss.getBlockZ());
		for (int dx = -3; dx <= 3; dx++)
			for (int dz = -3; dz <= 3; dz++) {
				if (dx * dx + dz * dz > 11) continue; // round
				BlockPos p = c.offset(dx, 0, dz);
				if (!sl.getBlockState(p).isAir()) continue;
				cloudBlocks.put(p, sl.getBlockState(p));
				sl.setBlock(p, net.minecraft.world.level.block.Blocks.WOOL.white().defaultBlockState(), 3);
			}
		boss.teleportTo(c.getX() + 0.5, cy + 1, c.getZ() + 0.5);
		boss.fallDistance = 0;
		cloudUntil = sl.getGameTime() + 20 * 120;
	}

	private void removeCloud(ServerLevel level) {
		for (var e : cloudBlocks.entrySet()) level.setBlock(e.getKey(), e.getValue(), 3);
		if (!cloudBlocks.isEmpty() && boss != null && boss.getY() > 150)
			boss.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.SLOW_FALLING, 20 * 90, 0, false, false));
		cloudBlocks.clear();
	}

	// ---------- swapping roles ----------

	private double swapHerSize = -1, swapYourSize = -1;

	public boolean swapped() { return swapHerSize > 0; }
	public boolean skinsSwapped() { return entityData.get(SKINS_SWAPPED); }

	/** You become the giant and she becomes small (her size and yours trade places). With skins = you also look like each other. */
	public void swapRoles(ServerPlayer p, boolean skins) {
		boss = p;
		if (carriedBy(p)) entityData.set(CARRIER, -1);
		swapHerSize = size();
		var a = p.getAttribute(Attributes.SCALE);
		swapYourSize = a == null ? 1 : a.getBaseValue();
		setPlayerSize(p, swapHerSize);
		setSize(swapYourSize);
		entityData.set(SKINS_SWAPPED, skins);
		mode = Mode.FOLLOW;
	}

	private static final String[] SWAP_WISHES = {
			"🥺 עכשיו כשאתה הענק... תרים אותי? (\"אני ארים אותך\")",
			"תזרוק אותי לשמיים! 😆 (\"אני אזרוק אותך\")",
			"אתה כל כך גדול! 😮 תעשה רעידת אדמה! (\"רעידת אדמה\")",
			"תסובב אותי! 🌀 (\"אני אסובב אותך\")",
			"אני פחות קטנה ממך... תשים אותי על הראש שלך? (\"תטפסי על הראש שלי\")",
	};

	/** While roles are swapped, now SHE asks YOU for things. */
	private void tickSwapWishes(ServerLevel level) {
		if (!swapped() || carrier() != null || level.getGameTime() % 1800 != 900) return;
		say(SWAP_WISHES[random.nextInt(SWAP_WISHES.length)]);
	}

	public void unswap(ServerPlayer p) {
		if (!swapped()) return;
		setPlayerSize(p, swapYourSize);
		setSize(swapHerSize);
		swapHerSize = swapYourSize = -1;
		entityData.set(SKINS_SWAPPED, false);
	}

	// ---------- super powers when she's HUGE ----------

	/** Lifts you all the way up to the clouds - then you float down slowly. */
	public void cloudLift() {
		if (boss == null || !(level() instanceof ServerLevel sl)) return;
		ejectPassengers();
		boss.stopRiding();
		hitAnimation();
		double target = Math.max(200, boss.getY() + 40);
		int ticks = (int) Math.ceil(target - boss.getY());
		boss.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.LEVITATION, ticks, 19, false, false));
		boss.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.SLOW_FALLING, ticks + 20 * 120, 0, false, false));
		sl.sendParticles(net.minecraft.core.particles.ParticleTypes.CLOUD, boss.getX(), boss.getY(), boss.getZ(), 60, 1.5, 0.5, 1.5, 0.05);
		mode = Mode.FOLLOW;
	}

	/** Shoots you up like a rocket! */
	public void rocketBoss() {
		if (boss == null || !(level() instanceof ServerLevel sl)) return;
		ejectPassengers();
		boss.stopRiding();
		Vec3 look = boss.getLookAngle().multiply(1, 0, 1).normalize();
		boss.setDeltaMovement(look.x * 2.5, 4.5, look.z * 2.5);
		boss.connection.send(new net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket(boss));
		boss.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.SLOW_FALLING, 20 * 60, 0, false, false));
		sl.playSound(null, boss.getX(), boss.getY(), boss.getZ(), net.minecraft.sounds.SoundEvents.FIREWORK_ROCKET_LAUNCH,
				net.minecraft.sounds.SoundSource.NEUTRAL, 3f, 0.6f);
		sl.sendParticles(net.minecraft.core.particles.ParticleTypes.EXPLOSION_EMITTER, boss.getX(), boss.getY(), boss.getZ(), 1, 0, 0, 0, 0);
		sl.sendParticles(net.minecraft.core.particles.ParticleTypes.FIREWORK, boss.getX(), boss.getY(), boss.getZ(), 80, 0.5, 0.5, 0.5, 0.3);
		mode = Mode.FOLLOW;
	}

	private final Deque<LivingEntity> missiles = new ArrayDeque<>();

	/** Fires missiles at every monster around you. Returns how many. */
	public int fireMissiles() {
		if (boss == null || !(level() instanceof ServerLevel sl)) return 0;
		missiles.clear();
		sl.getEntitiesOfClass(LivingEntity.class, boss.getBoundingBox().inflate(48),
						e -> e.isAlive() && e instanceof net.minecraft.world.entity.monster.Enemy && !(e instanceof GiantEntity)
								&& e.distanceTo(boss) >= 7)
				.stream().sorted(Comparator.comparingDouble(e -> e.distanceToSqr(boss))).limit(15).forEach(missiles::add);
		return missiles.size();
	}

	private void tickMissiles(ServerLevel level) {
		if (missiles.isEmpty() || tickCount % 5 != 0) return;
		LivingEntity t = missiles.poll();
		if (t == null || !t.isAlive()) return;
		hitAnimation();
		level.playSound(null, getX(), getEyeY(), getZ(), net.minecraft.sounds.SoundEvents.FIREWORK_ROCKET_LAUNCH, net.minecraft.sounds.SoundSource.NEUTRAL, 3f, 0.8f);
		// a trail of sparks from her hand to the target, then BOOM (no holes in the ground)
		Vec3 from = getEyePosition(), to = t.position().add(0, t.getBbHeight() / 2, 0);
		for (int i = 0; i <= 12; i++) {
			Vec3 p = from.lerp(to, i / 12.0);
			level.sendParticles(net.minecraft.core.particles.ParticleTypes.FIREWORK, p.x, p.y, p.z, 3, 0.1, 0.1, 0.1, 0.01);
		}
		level.explode(this, to.x, to.y, to.z, 2.0f, Level.ExplosionInteraction.NONE);
		t.hurtServer(level, damageSources().mobAttack(this), 60f);
	}

	/** Stomps so hard the ground shakes: every monster nearby flies away. */
	public int stomp() {
		if (!(level() instanceof ServerLevel sl)) return 0;
		hitAnimation();
		doJump();
		sl.playSound(null, getX(), getY(), getZ(), net.minecraft.sounds.SoundEvents.GENERIC_EXPLODE.value(), net.minecraft.sounds.SoundSource.NEUTRAL, 4f, 0.5f);
		for (int i = 0; i < 24; i++) {
			double a = i * Math.PI / 12;
			sl.sendParticles(net.minecraft.core.particles.ParticleTypes.POOF, getX() + Math.cos(a) * 10, getY() + 0.5, getZ() + Math.sin(a) * 10, 8, 1, 0.2, 1, 0.05);
		}
		int n = 0;
		for (LivingEntity e : sl.getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(32),
				e -> e.isAlive() && e instanceof net.minecraft.world.entity.monster.Enemy && !(e instanceof GiantEntity))) {
			Vec3 push = e.position().subtract(position()).multiply(1, 0, 1).normalize().scale(2.5);
			e.hurtServer(sl, damageSources().mobAttack(this), 30f);
			e.setDeltaMovement(push.x, 1.4, push.z);
			e.needsSync = true;
			n++;
		}
		if (boss != null && boss.onGround() && boss.distanceTo(this) < 40) {
			boss.setDeltaMovement(boss.getDeltaMovement().add(0, 0.6, 0));
			boss.connection.send(new net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket(boss));
		}
		return n;
	}

	/** Pushes the clouds away: sunny day. */
	// ---------- more super powers ----------

	/** Gives her the food / flower in your hand (when she's too big to click on). */
	public boolean takeGiftFrom(ServerPlayer p) {
		for (InteractionHand h : InteractionHand.values()) {
			ItemStack held = p.getItemInHand(h);
			if (isGift(held)) {
				ItemStack one = held.copyWithCount(1);
				held.shrink(1);
				receiveGift(one);
				return true;
			}
		}
		return false;
	}

	/** A giant ROAR: every monster around you gets scared, weak and slow, and runs away. */
	public int roar() {
		if (boss == null || !(level() instanceof ServerLevel sl)) return 0;
		sl.playSound(null, getX(), getEyeY(), getZ(), net.minecraft.sounds.SoundEvents.RAVAGER_ROAR, net.minecraft.sounds.SoundSource.HOSTILE, 5f, 0.5f);
		int n = 0;
		for (LivingEntity e : monstersNear(64, 0)) {
			Vec3 push = e.position().subtract(boss.position()).multiply(1, 0, 1).normalize().scale(1.8);
			e.setDeltaMovement(push.x, 0.6, push.z);
			e.needsSync = true;
			e.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.WEAKNESS, 20 * 30, 2));
			e.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.SLOWNESS, 20 * 30, 2));
			e.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.GLOWING, 20 * 30, 0));
			n++;
		}
		return n;
	}

	/** Lightning on every monster around you (no fires). */
	public int lightning() {
		if (boss == null || !(level() instanceof ServerLevel sl)) return 0;
		int n = 0;
		for (LivingEntity e : monstersNear(48, 6)) {
			if (n >= 12) break;
			var bolt = net.minecraft.world.entity.EntityTypes.LIGHTNING_BOLT.create(sl, net.minecraft.world.entity.EntitySpawnReason.TRIGGERED);
			if (bolt == null) continue;
			bolt.snapTo(e.getX(), e.getY(), e.getZ());
			bolt.setVisualOnly(true);
			sl.addFreshEntity(bolt);
			e.hurtServer(sl, damageSources().lightningBolt(), 40f);
			n++;
		}
		return n;
	}

	private List<LivingEntity> monstersNear(double r, double notCloserThan) {
		return level().getEntitiesOfClass(LivingEntity.class, boss.getBoundingBox().inflate(r),
				e -> e.isAlive() && e instanceof net.minecraft.world.entity.monster.Enemy && !(e instanceof GiantEntity)
						&& e.distanceTo(boss) >= notCloserThan);
	}

	private int fireworksLeft;

	/** A big fireworks show in the sky around you. */
	public void fireworksShow() { fireworksLeft = 30; }

	private void tickFireworks(ServerLevel level) {
		if (fireworksLeft <= 0 || tickCount % 4 != 0 || boss == null) return;
		fireworksLeft--;
		var r = random;
		int[] colors = {0xFF5FA2, 0xB36BFF, 0x5FD3FF, 0xFFE15F, 0x7CFF6B, 0xFFFFFF, 0xFF7A3D};
		var shapes = net.minecraft.world.item.component.FireworkExplosion.Shape.values();
		ItemStack rocket = new ItemStack(Items.FIREWORK_ROCKET);
		rocket.set(net.minecraft.core.component.DataComponents.FIREWORKS, new net.minecraft.world.item.component.Fireworks(1 + r.nextInt(2),
				List.of(new net.minecraft.world.item.component.FireworkExplosion(shapes[r.nextInt(shapes.length)],
						it.unimi.dsi.fastutil.ints.IntList.of(colors[r.nextInt(colors.length)], colors[r.nextInt(colors.length)]),
						it.unimi.dsi.fastutil.ints.IntList.of(colors[r.nextInt(colors.length)]), true, true))));
		double a = r.nextDouble() * Math.PI * 2, d = 8 + r.nextDouble() * 20;
		level.addFreshEntity(new net.minecraft.world.entity.projectile.FireworkRocketEntity(level,
				boss.getX() + Math.cos(a) * d, boss.getY() + 1, boss.getZ() + Math.sin(a) * d, rocket));
	}

	/** Gives you super powers for 2 minutes. */
	public void superPowers() {
		if (boss == null) return;
		int t = 20 * 120;
		boss.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.STRENGTH, t, 2));
		boss.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.SPEED, t, 2));
		boss.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.JUMP_BOOST, t, 2));
		boss.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.RESISTANCE, t, 1));
		boss.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.REGENERATION, t, 1));
		boss.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.NIGHT_VISION, t, 0));
		boss.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.ABSORPTION, t, 3));
		hearts(12);
	}

	public void weather(String what) {
		if (!(level() instanceof ServerLevel sl)) return;
		var src = sl.getServer().createCommandSourceStack().withSuppressedOutput();
		sl.getServer().getCommands().performPrefixedCommand(src, what);
		hitAnimation();
	}

	/** Your own size (for "make me bigger / smaller / normal"). */
	public static void setPlayerSize(ServerPlayer p, double s) {
		var a = p.getAttribute(Attributes.SCALE);
		if (a != null) a.setBaseValue(Math.max(MIN_PLAYER_SIZE, Math.min(MAX_SIZE, s)));
	}

	public void sunshine() {
		if (!(level() instanceof ServerLevel sl)) return;
		var src = sl.getServer().createCommandSourceStack().withSuppressedOutput();
		sl.getServer().getCommands().performPrefixedCommand(src, "weather clear");
		sl.getServer().getCommands().performPrefixedCommand(src, "time set day");
		hitAnimation();
	}

	// ---------- standing on her ----------

	/** Players can stand on top of her head (but walk through her sides, so she never traps you). */
	@Override
	public boolean canBeCollidedWith(Entity other) {
		return other instanceof Player && !hasPassenger(other) && isStandingOnTop(other, 0.6);
	}

	public boolean isStandingOnTop(Entity e, double slack) {
		AABB bb = getBoundingBox();
		double feet = e.getY();
		return feet >= bb.maxY - slack && feet <= bb.maxY + 1.5
				&& e.getX() > bb.minX - 0.3 && e.getX() < bb.maxX + 0.3
				&& e.getZ() > bb.minZ - 0.3 && e.getZ() < bb.maxZ + 0.3;
	}

	/** Lifts you onto her head, where you can walk around freely. */
	public void putOnHead(boolean walk) {
		stopAll();
		ejectPassengers();
		if (boss == null) return;
		boss.stopRiding();
		boss.teleportTo(getX(), getBoundingBox().maxY + 0.05, getZ());
		mode = walk ? Mode.CARRY : Mode.IDLE;
		getNavigation().stop();
	}

	private boolean bossOnTop() { return boss != null && isStandingOnTop(boss, 0.3); }

	/** Jumping off a 20-block giant would hurt - she makes you float down gently. */
	private void catchFallingBoss() {
		if (boss == null || boss.onGround() || boss.isPassenger() || boss.fallDistance < 2.5) return;
		double dx = boss.getX() - getX(), dz = boss.getZ() - getZ();
		if (dx * dx + dz * dz > 15 * 15 || boss.getY() > getBoundingBox().maxY + 3) return;
		boss.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.SLOW_FALLING, 60, 0, false, false));
	}

	private static final String[] WISH_LINES = {
			"אתה הכי חמוד בעולם 💕", "אני לא עוזבת אותך עוד רגע 🥰", "איזה כיף לי איתך!",
			"תסתכל כמה גבוה אנחנו! 😄", "לה לה לה 🎵",
	};

	private void tickWish(ServerLevel level) {
		long now = level.getGameTime();
		if (now >= wishUntil) {
			ejectPassengers();
			setHoldStyle(IN_HAND);
			doing = null;
			owed = null;
			mode = Mode.FOLLOW;
			played();
			say("תודה!! זה היה הכי כיף 🥰 עכשיו אנחנו מסודרים!");
			return;
		}
		if (!hasPassenger(boss)) {
			// you jumped off - she grabs you again
			if (now % 40 == 0 && distanceTo(boss) < 40) {
				say("היי! עוד לא סיימתי 😤💕");
				grab(doing == Wish.HUG ? HUGGED : doing == Wish.SHOULDER ? ON_SHOULDER : IN_HAND);
			}
			return;
		}
		if (now % 200 == 100) say(WISH_LINES[random.nextInt(WISH_LINES.length)]);
		if (doing == Wish.CARRY || doing == Wish.SHOULDER) {
			if (strollTarget == null || position().distanceToSqr(strollTarget) < 25) {
				// keep walking roughly the same way (a gentle turn), not spinning around
				strollHeading = strollTarget == null ? getYRot() * Math.PI / 180 : strollHeading + (random.nextDouble() - 0.5) * 1.2;
				strollTarget = position().add(-Math.sin(strollHeading) * 25, 0, Math.cos(strollHeading) * 25);
			}
			walkTo(strollTarget, 0.9);
			smashSoftBlocksAhead(level);
		} else {
			getNavigation().stop();
		}
	}

	void grab(byte style) {
		setHoldStyle(style);
		if (boss != null && !hasPassenger(boss)) {
			boss.stopRiding();
			boss.startRiding(this, true, true);
		}
	}

	/** Any of her favorite things counts as a gift (not only the one she asked for). */
	public static boolean isGift(ItemStack s) {
		if (s.isEmpty()) return false;
		for (Gift g : GIFTS) if (s.is(g.item())) return true;
		return s.has(net.minecraft.core.component.DataComponents.FOOD);
	}

	private void receiveGift(ItemStack gift) {
		String what = gift.getHoverName().getString();
		if (owed != null) say("תודה!! " + what + " בשבילי? אתה הכי טוב 🥰 עכשיו אנחנו מסודרים!");
		else say("וואו, " + what + "! תודה 🥰");
		owed = null;
		played();
		if (love != Love.OK && love != Love.KIDNAPPED) forgive();
		if (progress.mood == Progress.Mood.HUNGRY) { progress.mood = Progress.Mood.HAPPY; say("עכשיו אני שבעה ושמחה! 😄"); }
		if (boss != null) {
			progressEvent(boss, "נתת לענקית " + what, 5, "gifts");
			more.questCount(boss, Extras2.Quest.GIFTS);
		}
	}

	/** You agreed / said sorry. */
	public void forgive() {
		boolean wasSitting = love == Love.SITTING;
		love = Love.OK;
		sitSpot = null;
		setPose(net.minecraft.world.entity.Pose.STANDING);
		played();
		owedSince = level().getGameTime(); // a fresh 3 minutes to pay
		if (boss != null) boss.removeEffect(net.minecraft.world.effect.MobEffects.SLOWNESS);
		say(wasSitting ? "יששש! קמתי. גם אני אוהבת אותך! 🥰" : "יופי!! אני כל כך שמחה 🥰 בוא נעשה משהו ביחד!");
		mode = Mode.FOLLOW;
	}

	// ---------- kidnapping ----------

	/** You said no too many times / ignored her: she takes you to a house she builds, and keeps you in a cage. */
	public void startKidnap() {
		if (boss == null || !(level() instanceof ServerLevel sl)) return;
		if (hideout != null) return;
		stopAll();
		love = Love.KIDNAPPED;
		sitSpot = null;
		setPose(net.minecraft.world.entity.Pose.STANDING);
		boss.removeEffect(net.minecraft.world.effect.MobEffects.SLOWNESS);
		grab(IN_HAND);
		mode = Mode.IDLE;
		hideout = Hideout.plan(sl, blockPosition(), size());
		escapeHits.clear();
		if (isSmall()) ejectPassengers(); // too small to carry you
		say("זהו! 😤💕 אתה בא איתי. אני בונה לנו בית, ושם תישאר איתי לתמיד!");
		progress.remember(day(), "הענקית חטפה אותך לבית שלה");
	}

	/** Called when you say no to something she wants. Twice in a row = kidnapped. */
	public void refused() {
		if (++refusals >= 2) {
			refusals = 0;
			startKidnap();
		} else {
			String what = owed() == null ? "" : "ביקשתי " + owed().name() + " ואמרת לא... ";
			say("😢 " + what + "עוד \"לא\" אחד ואני לוקחת אותך איתי הביתה... ולא נותנת לך לצאת 😤");
		}
	}

	public void agreed() { refusals = 0; }

	private static final String[] CAGE_LINES = {
			"עכשיו אתה רק שלי 💕", "אתה כל כך חמוד בכלוב הקטן שלך 🥰", "לא, לא, אתה לא הולך לשום מקום 😤",
			"אני אשמור עליך פה לתמיד 💗", "רוצה עוד עוגייה? 🍪",
	};

	private void tickKidnap(ServerLevel level) {
		if (hideout == null) { love = Love.OK; return; }
		if (boss.distanceToSqr(Vec3.atCenterOf(hideout.center)) > 300 * 300 && hideout.built()) {
			// you got far away somehow (died, teleported) - she gives up
			releaseHideout(level);
			say("לאן נעלמת?? 😭 טוב... הבית נעלם");
			return;
		}
		if (!hideout.built()) {
			getNavigation().stop();
			if (tickCount % 4 == 0) hitAnimation();
			if (hideout.buildStep(level, 4000)) {
				ejectPassengers();
				Vec3 cell = hideout.cellCenter();
				boss.teleportTo(cell.x, cell.y, cell.z);
				games.reset();
				games.nextGameAt = level.getGameTime() + 100;
				say("הנה הבית החדש שלנו 🏠💕 ואתה בכלוב הקטן שלך! עכשיו אתה חייב לשחק איתי 😏 (ואל תחשוב לברוח... אני אף פעם לא ישנה 😴... כמעט אף פעם)");
			}
			return;
		}
		long nowT = level.getGameTime();
		if (isSmall()) {
			// she's too small to block the cage - you can just walk out
			if (nowT % 200 == 0) say("אני קטנה מדי לשמור עליך... 🥺 אל תברח, טוב?");
			double ox = boss.getX() - (hideout.center.getX() + 0.5), oz = boss.getZ() - (hideout.center.getZ() + 0.5);
			if (Math.max(Math.abs(ox), Math.abs(oz)) > hideout.half + 4) {
				releaseHideout(level);
				say("😭 ברחת לי! אני קטנה מדי לעצור אותך... טוב, ניצחת. תבוא לשחק איתי, כן?");
			progressEvent(boss, "ברחת מהבית של הענקית", 10, "escapes");
				ask = Conversation.Ask.PLAY_AGAIN;
			}
			return;
		}
		if (asleep) {
			tickAsleep(level, nowT);
			return;
		}
		if (isSleeping()) stopSleeping();
		if (duel != null) {
			tickDuel(level);
			return;
		}
		// stand right in front of the cage and watch you
		Vec3 spot = hideout.guardSpot(getBbWidth() / 2);
		setDeltaMovement(Vec3.ZERO);
		setPos(spot.x, spot.y, spot.z);
		getNavigation().stop();
		setYRot(90f);
		yBodyRot = yHeadRot = 90f;
		getLookControl().setLookAt(boss);
		if (boss.isPassenger()) boss.stopRiding();
		if (!hideout.cell().contains(boss.position())) {
			Vec3 cell = hideout.cellCenter();
			boss.teleportTo(cell.x, cell.y, cell.z);
			if (tickCount % 40 == 0) say("היי! לאן אתה הולך? 😤 תחזור לכלוב!");
		}
		long now = level.getGameTime();
		// you MUST play with her
		if (games.kind == null && now >= games.nextGameAt) {
			if (games.tired()) {
				// enough games - now the arena: beat her to get out!
				duel = new ArenaDuel();
				say("⚔️ שיחקנו מספיק! רוצה לצאת? תצטרך לנצח אותי בזירה! 😤");
				return;
			}
			say(games.start(now));
		} else if (games.kind != null && now - games.askedAt > CageGames.ANSWER_TICKS) {
			say(games.refused(now));
		}
		if (now % 40 == 0) hideout.repairCage(level);
		if (now % 1200 == 600) {
			ItemStack food = new ItemStack(random.nextBoolean() ? Items.COOKIE : Items.BREAD, 3);
			if (!boss.getInventory().add(food)) boss.spawnAtLocation(level, food);
			say("הבאתי לך אוכל 🍪 שלא תהיה רעב");
		} else if (now % 600 == 0 && games.kind == null) {
			say(CAGE_LINES[random.nextInt(CAGE_LINES.length)]);
		}
	}

	/** Hitting her doesn't free you any more. While she sleeps, it wakes her up! */
	private void escapeHit(ServerLevel level) {
		long now = level.getGameTime();
		if (asleep) {
			wakeUp(level, "איי!! העירת אותי! 😤 חשבת לברוח, הא?");
			return;
		}
		if (now - lastTickleLine > 60) {
			lastTickleLine = now;
			hitAnimation();
			say(random.nextBoolean() ? "חחח זה מדגדג 😂 מכות לא יעזרו לך! רק משחקים..." : "😝 לא כואב לי! תשחק איתי במקום להרביץ");
		}
	}

	// ---------- she gets tired, falls asleep, and you can sneak out ----------

	private void fallAsleep(ServerLevel level) {
		asleep = true;
		sleepUntil = level.getGameTime() + SLEEP_TICKS;
		BlockPos bed = hideout.placeBed(level);
		startSleeping(bed);
		hideout.setDoor(level, true);
		say("🥱 אני... כל כך... עייפה... רק אעצום עיניים לרגע... 😴");
		boss.sendSystemMessage(Component.literal("🤫 הענקית נרדמה! הדלת בקיר פתוחה - צא מהכלוב וברח מהבית בשקט! (אל תרביץ לה, היא תתעורר)"));
	}

	private void tickAsleep(ServerLevel level, long now) {
		if (now % 160 == 0) say("💤 זזזז... עוגיות... זזזז...");
		more.dream(level);
		boss.sendOverlayMessage(Component.literal("🤫 היא ישנה - ברח! (" + Math.max(0, (sleepUntil - now) / 20) + " שניות)"));
		double dx = boss.getX() - (hideout.center.getX() + 0.5), dz = boss.getZ() - (hideout.center.getZ() + 0.5);
		if (Math.max(Math.abs(dx), Math.abs(dz)) > hideout.half + 4) {
			// you made it out!
			stopSleeping();
			asleep = false;
			releaseHideout(level);
			say("😱 מה?! איפה אתה?! ברחת לי!! ... טוב, הפעם ניצחת 😭 אבל תבוא לשחק איתי, כן?");
			progressEvent(boss, "ברחת כשהענקית ישנה", 10, "escapes");
			ask = Conversation.Ask.PLAY_AGAIN;
			return;
		}
		if (now >= sleepUntil) wakeUp(level, "🥱 בוקר טוב! ... רגע, למה אתה לא בכלוב?! 😤 חזרה פנימה!");
	}

	private void wakeUp(ServerLevel level, String line) {
		asleep = false;
		stopSleeping();
		hideout.setDoor(level, false);
		games.reset();
		games.nextGameAt = level.getGameTime() + 100;
		Vec3 cell = hideout.cellCenter();
		if (!hideout.cell().contains(boss.position())) {
			boss.teleportTo(cell.x, cell.y, cell.z);
			say(line);
		} else {
			say("🥱 קמתי! טוב שנשארת בכלוב 🥰 בוא נשחק עוד!");
		}
	}

	private void tickDuel(ServerLevel level) {
		Vec3 spot = hideout.arenaGiantSpot(getBbWidth() / 2);
		setDeltaMovement(Vec3.ZERO);
		setPos(spot.x, spot.y, spot.z);
		getNavigation().stop();
		setYRot(90f);
		yBodyRot = yHeadRot = 90f;
		getLookControl().setLookAt(boss);
		switch (duel.tick(level, this, boss, hideout)) {
			case PLAYER_WON -> {
				duel = null;
				releaseHideout(level);
				say("😭 לא!!! ניצחת אותי בזירה... טוב, הבטחתי - אתה חופשי! 🏆 אבל תבוא לשחק איתי, כן?");
				progressEvent(boss, "ניצחת את הענקית בזירה", 15, "arenaWins");
				progress.count("escapes", 1);
				ask = Conversation.Ask.PLAY_AGAIN;
			}
			case GIANT_WON -> {
				duel = null;
				Vec3 cell = hideout.cellCenter();
				boss.teleportTo(cell.x, cell.y, cell.z);
				say("😎 ניצחתי!!! ... אבל וואו, איזה קרב מעייף... 🥱");
				fallAsleep(level); // after a big fight she falls asleep - your second chance!
			}
			default -> {}
		}
	}

	public void swingNow() { hitAnimation(); }

	/** Your chat while you're in her cage. */
	public void cageChat(String t) {
		if (!(level() instanceof ServerLevel sl)) return;
		long now = sl.getGameTime();
		if (duel != null) {
			duel.chatChoice(t);
			if (!duel.choosing()) say("רגע, עוד לא! 😄 חכה ל-3... 2... 1...");
			return;
		}
		if (asleep) {
			say("💤 זזזז... (ששש! היא ישנה)");
			return;
		}
		if (hideout == null || !hideout.built()) {
			say("עוד רגע אני מסיימת לבנות לנו בית! 🏠");
			return;
		}
		if (games.kind != null) {
			if (Conversation.has(t, "לא רוצה", "לא משחק", "לא בא לי", "די", "don't want")) {
				say(games.refused(now));
				return;
			}
			String r = games.answer(t, now);
			if (r != null) say(r);
			return;
		}
		if (Conversation.has(t, "תני לי לצאת", "תוציאי אותי", "שחררי", "let me out")) {
			say("לא! 😤 אתה נשאר פה ומשחק איתי! (אולי כשאני אירדם... 😴 לא, אני לא ישנה אף פעם)");
		} else {
			say("עוד רגע משחק הבא! 🎲 (שיחקנו " + games.played + " מתוך " + games.needed + ")");
		}
	}

	/** Removes the house (the world goes back like before) and lets you go. */
	public void releaseHideout(ServerLevel level) {
		duel = null;
		extras.cleanup(level);
		more.cleanup();
		removeCloud(level);
		if (isSleeping()) stopSleeping();
		asleep = false;
		games.reset();
		if (hideout != null) hideout.restore(level);
		hideout = null;
		escapeHits.clear();
		ejectPassengers();
		love = Love.OK;
		owed = null;
		refusals = 0;
		played();
		mode = Mode.FOLLOW;
	}

	public boolean isKeepingYou() { return love == Love.KIDNAPPED; }

	/** "I got hurt" - full hearts, full food, bad effects gone. */
	public void healBoss() {
		if (boss == null) return;
		boss.setHealth(boss.getMaxHealth());
		boss.getFoodData().eat(20, 1.0f);
		boss.removeEffect(net.minecraft.world.effect.MobEffects.POISON);
		boss.removeEffect(net.minecraft.world.effect.MobEffects.WITHER);
		boss.removeEffect(net.minecraft.world.effect.MobEffects.HUNGER);
		boss.clearFire();
		boss.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.REGENERATION, 200, 1));
		hitAnimation();
	}

	/** "Help, I'm stuck!" - she pulls you out and puts you on safe open ground nearby. */
	public void rescue() {
		if (boss == null || !(level() instanceof ServerLevel sl)) return;
		stopAll();
		ejectPassengers();
		boss.stopRiding();
		BlockPos at = boss.blockPosition();
		for (int r = 0; r <= 12; r++)
			for (int dx = -r; dx <= r; dx++)
				for (int dz = -r; dz <= r; dz++) {
					if (Math.max(Math.abs(dx), Math.abs(dz)) != r) continue; // ring by ring, closest first
					int x = at.getX() + dx, z = at.getZ() + dz;
					int y = sl.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
					BlockPos feet = new BlockPos(x, y, z);
					var below = sl.getBlockState(feet.below());
					if (!sl.getBlockState(feet).isAir() || !sl.getBlockState(feet.above()).isAir()) continue;
					if (!below.getFluidState().isEmpty() || below.is(net.minecraft.world.level.block.Blocks.CACTUS)
							|| below.is(net.minecraft.world.level.block.Blocks.MAGMA_BLOCK)) continue;
					boss.teleportTo(x + 0.5, y, z + 0.5);
					boss.fallDistance = 0;
					mode = Mode.FOLLOW;
					return;
				}
		// nowhere good nearby - lift you into her hand instead
		orderHold();
	}

	/** For testing from the console: build the whole house at once, or take it away. */
	public String debugPress(ServerLevel level) {
		return hideout == null ? "no house" : "pressed=" + hideout.pressedButton(level) + " half=" + hideout.half + " height=" + hideout.height;
	}

	/** Testing: put her to bed and open the door (no player needed). */
	public String debugSleep(ServerLevel level) {
		if (hideout == null || !hideout.built()) return "no house";
		BlockPos bed = hideout.placeBed(level);
		boolean ok = startSleeping(bed);
		hideout.setDoor(level, true);
		return "sleeping=" + isSleeping() + " start=" + ok + " bedOrientation=" + getBedOrientation() + " pos=" + blockPosition().toShortString();
	}

	public int debugHouse(ServerLevel level, boolean build) {
		if (!build) { releaseHideout(level); return 0; }
		hideout = Hideout.plan(level, blockPosition(), size());
		while (!hideout.buildStep(level, 100000)) {}
		return 1;
	}

	/** You said no (or ignored her) - she sits on you and hits you until you agree. */
	public void startSitting() {
		if (boss == null) return;
		stopAll();
		ejectPassengers();
		boss.stopRiding();
		love = Love.SITTING;
		sitSpot = boss.position();
		setPose(net.minecraft.world.entity.Pose.CROUCHING);
		say("אה ככה?! 😤 אני יושבת עליך עד שתגיד שאתה מסכים! (תכתוב \"מסכים\" או \"סליחה\")");
	}

	private static final String[] LOVE_LINES = {
			"אני אוהבת אותך! 💕 תגיד שאתה מסכים!",
			"למה אתה לא משחק איתי? 😭",
			"לא אקום עד שתסכים! 😤",
			"אתה החבר הכי טוב שלי, אז תסכים כבר! 💗",
	};

	private void tickFeelings(ServerLevel level) {
		long now = level.getGameTime();
		if (lastPlayed < 0) lastPlayed = now;
		switch (love) {
			case OK -> {
				if (mode != Mode.IDLE && mode != Mode.FOLLOW) lastPlayed = now; // busy with you = playing
				if (owed != null && now - owedSince > DEBT_TICKS) {
					say("לא נתת לי " + owed.name() + " כמו שהבטחת! 😠");
					startKidnap();
				} else if (now - lastPlayed > LONELY_TICKS) {
					love = Love.ASKING;
					askedAt = now;
					say("לא שיחקת איתי כבר 5 דקות! 😢 אתה עוד אוהב אותי? תכתוב כן או לא");
				}
			}
			case ASKING -> {
				lookAtBoss();
				if (now - askedAt > ANSWER_TICKS) {
					say("לא ענית לי...");
					startKidnap();
				}
			}
			case KIDNAPPED -> tickKidnap(level);
			case SITTING -> {
				// sit right on top of the player and keep them there
				if (sitSpot == null) sitSpot = boss.position();
				if (boss.position().distanceToSqr(sitSpot) > 2.25) boss.teleportTo(sitSpot.x, sitSpot.y, sitSpot.z);
				setPos(sitSpot.x, sitSpot.y, sitSpot.z);
				setPose(net.minecraft.world.entity.Pose.CROUCHING);
				boss.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.SLOWNESS, 40, 6));
				if (now % 60 == 0) {
					hitAnimation();
					// little love-hits: hurts a bit but never kills you
					if (boss.getHealth() > 6) boss.hurtServer(level, damageSources().mobAttack(this), 2f);
					if (now % 120 == 0) say(LOVE_LINES[random.nextInt(LOVE_LINES.length)]);
				}
			}
		}
	}

	/** Gifts thrown on the ground next to her. */
	private void pickUpGifts(ServerLevel level) {
		if (tickCount % 10 != 0) return;
		AABB area = getBoundingBox().inflate(4);
		// when she's huge you can't reach her - anything you drop near YOU counts too
		if (boss != null && boss.level() == level && boss.distanceTo(this) < getBbWidth() + 16)
			area = area.minmax(boss.getBoundingBox().inflate(6));
		for (net.minecraft.world.entity.item.ItemEntity ie : level.getEntitiesOfClass(
				net.minecraft.world.entity.item.ItemEntity.class, area)) {
			ItemStack s = ie.getItem();
			// only what a player threw to her - not what zombies and other monsters drop
			if (ie.getOwner() instanceof Player && isGift(s)) {
				ItemStack one = s.copyWithCount(1);
				ie.discard(); // the whole pile at once, with one "thank you"
				receiveGift(one);
				return;
			}
		}
	}

	public void orderFollow() { stopAll(); mode = Mode.FOLLOW; }
	public void orderStay() { stopAll(); mode = Mode.IDLE; getNavigation().stop(); }

	public void orderHold() { orderHold(IN_HAND); }

	public void orderHold(byte style) {
		stopAll();
		grab(style);
		mode = Mode.HOLD;
	}

	public void orderCarry() { orderCarry(IN_HAND); }

	public void orderCarry(byte style) { orderHold(style); mode = Mode.CARRY; }

	public void orderPutDown() {
		ejectPassengers();
		setHoldStyle(IN_HAND);
		if (mode == Mode.HOLD || mode == Mode.CARRY) mode = Mode.FOLLOW;
	}

	public void orderFight(Predicate<LivingEntity> filter) {
		stopAll();
		enemyFilter = filter;
		mode = Mode.FIGHT;
	}

	public void orderFightMe() { stopAll(); ejectPassengers(); mode = Mode.FIGHT_PLAYER; }

	/** Dig a big round hole at the spot the boss is looking at. */
	public boolean orderMineAt(BlockPos center, int radius) {
		stopAll();
		digCenter = center;
		for (int dy = radius; dy >= -radius; dy--)
			for (int dx = -radius; dx <= radius; dx++)
				for (int dz = -radius; dz <= radius; dz++)
					if (dx * dx + dy * dy + dz * dz <= radius * radius)
						digQueue.add(center.offset(dx, dy, dz));
		mode = Mode.MINE;
		return true;
	}

	public void setMaxHealth(double hp) {
		getAttribute(Attributes.MAX_HEALTH).setBaseValue(Math.max(1, Math.min(1024, hp)));
		setHealth(getMaxHealth());
	}

	private void stopAll() {
		entityData.set(FLYING, false);
		enemy = null;
		enemyFilter = null;
		digQueue.clear();
		digCenter = null;
		if (mode == Mode.FIGHT_PLAYER) setTarget(null);
	}

	// ---------- the brain, every tick ----------

	@Override
	protected void customServerAiStep(ServerLevel level) {
		super.customServerAiStep(level);
		fillBagOnce();
		if (attackCooldown > 0) attackCooldown--;
		if (boss != null && (boss.isRemoved() || boss.level() != level)) boss = null;
		if (boss == null) {
			Player p = level.getNearestPlayer(this, 128);
			if (p instanceof ServerPlayer sp) {
				boss = sp;

			}
		}
		if (trip != null) {
			trip.tick(level);
			return;
		}
		if (sister) {
			tickSister(level);
			return;
		}
		ideas.tick(level);
		if (!restoreOnLoad.isEmpty()) {
			for (var e : restoreOnLoad.entrySet()) level.setBlock(e.getKey(), e.getValue(), 3);
			restoreOnLoad.clear();
		}
		pickUpGifts(level);
		if (boss == null) return;
		if (spinTicks > 0) {
			spinTicks--;
			float yaw = getYRot() + 36f;
			setYRot(yaw);
			yBodyRot = yHeadRot = yaw;
			if (spinTicks == 0) say("😵‍💫 הכל מסתובב... עוד פעם! 😆");
		}
		if (entityData.get(CARRIER) != -1 && carrier() == null) entityData.set(CARRIER, -1); // you logged out
		if (carrier() != null) { // you are carrying her - roles swapped!
			played();
			if (tickCount % 300 == 0) say(CARRIED_LINES[random.nextInt(CARRIED_LINES.length)]);
			return;
		}

		catchFallingBoss();
		tickMissiles(level);
		tickFireworks(level);
		tickRain(level);
		extras.tick(level);
		more.tick(level);
		tickMoodAndGreeting(level);
		greetFriends(level);
		if (!cloudBlocks.isEmpty() && level.getGameTime() > cloudUntil) {
			removeCloud(level);
			say("☁️ הענן נמס! תרחף למטה לאט 🪶");
		}
		tickSwapWishes(level);
		if (!isVehicle() && mode != Mode.WISH && entityData.get(HOLD_STYLE) != IN_HAND) setHoldStyle(IN_HAND);
		tickFeelings(level);
		if (love == Love.SITTING || love == Love.KIDNAPPED) return;

		switch (mode) {
			case IDLE -> lookAtBoss();
			case FOLLOW -> tickFollow(level);
			case RIDE -> tickRide(level);
			case TRAVEL -> tickTravel(level);
			case DANCE -> tickDance();
			case FAIRY -> tickFairy(level);
			case RACE -> extras.tickRace(level);
			case TAG -> extras.tickTag(level);
			case CHASE -> extras.tickChase(level);
			case SNOWBALL -> extras.tickSnowballs(level);
			case SEEK -> extras.tickSeek(level);
			case MINIGAME -> more.tickGame(level);
			case HIDING -> tickHiding(level);
			case WISH -> tickWish(level);
			case HOLD -> {
				if (!hasPassenger(boss)) mode = Mode.FOLLOW;
			}
			case CARRY -> {
				if (!hasPassenger(boss) && !bossOnTop()) { mode = Mode.FOLLOW; break; }
				// walk where the rider is looking
				Vec3 dir = boss.getLookAngle().multiply(1, 0, 1).normalize();
				walkTo(position().add(dir.scale(12)), 1.2);
				smashSoftBlocksAhead(level);
			}
			case MINE -> tickMine(level);
			case FIGHT -> tickFight(level);
			case FIGHT_PLAYER -> tickFightPlayer(level);
		}
		unstick(level);
	}

	public void walkToward(Vec3 target, double speed) { walkTo(target, speed); }

	public ServerPlayer bossPlayer() { return boss; }
	public void setModeRace() { stopAll(); entityData.set(CARRIER, -1); mode = Mode.RACE; }
	public void setModeTag() { stopAll(); entityData.set(CARRIER, -1); mode = Mode.TAG; }
	public void setModeFollow() { mode = Mode.FOLLOW; }
	public void setModeGame(Mode m) { stopAll(); entityData.set(CARRIER, -1); mode = m; }
	public boolean isTagMode() { return mode == Mode.TAG; }
	public boolean isFollowing() { return mode == Mode.FOLLOW; }
	public boolean isSister() { return sister; }
	public byte outfit() { return entityData.get(OUTFIT); }
	public void setOutfit(int o) { entityData.set(OUTFIT, (byte) o); }

	long day() { return level().getOverworldClockTime() / 24000L; }

	/** Something happened: diary + friendship points + achievements, with a little party when you level up. */
	public void progressEvent(ServerPlayer p, String what, int xp, String counter) {
		if (p == null) return;
		Progress f = friend(p);
		progress.remember(day(), p.getName().getString() + ": " + what);
		f.remember(day(), what);
		int lvl = f.addXp(xp);
		List<Progress.Achievement> got = counter == null ? f.check() : f.count(counter, 1);
		if (lvl > 0) {
			Progress.title(p, "⭐ רמת חברות " + lvl + "!", "אנחנו חברים עוד יותר טובים 💕");
			hearts(15);
			say("⭐ עלינו לרמת חברות " + lvl + "!!! 💕");
			got.addAll(f.check());
			if (!p.getInventory().add(new ItemStack(Items.DIAMOND, lvl))) p.spawnAtLocation((ServerLevel) level(), new ItemStack(Items.DIAMOND, lvl));
		}
		for (Progress.Achievement a : got) {
			Progress.title(p, "🏆 הישג חדש!", a.name());
			say("🏆 הישג חדש: " + a.name() + "! קיבלת אמרלד 💚");
			level().playSound(null, p.getX(), p.getY(), p.getZ(), net.minecraft.sounds.SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, net.minecraft.sounds.SoundSource.PLAYERS, 1f, 1f);
			if (!p.getInventory().add(new ItemStack(Items.EMERALD, 1))) p.spawnAtLocation((ServerLevel) level(), new ItemStack(Items.EMERALD, 1));
		}
	}

	// ---------- moods, greeting, her little sister ----------

	private void tickMoodAndGreeting(ServerLevel level) {
		long now = level.getGameTime();
		if (progress.firstDay < 0) progress.firstDay = day();
		// a short start guide, only once, a few seconds after you first meet her
		if (!sister && tickCount > 100 && !progress.counters.containsKey("guide")) {
			progress.counters.put("guide", 1);
			say("👋 היי! שלושה דברים להתחלה: לוחצים G לתפריט עם הכל, כותבים לי בצ'אט (למשל \"תרימי אותי\"), וכותבים \"הוראות\" כדי לקבל ספר הסברים 📖");
		}
		if (now > progress.moodUntil) {
			Progress.Mood[] all = Progress.Mood.values();
			Progress.Mood m = all[random.nextInt(all.length)];
			boolean first = progress.moodUntil == 0;
			progress.mood = m;
			progress.moodUntil = now + 20 * 60 * (6 + random.nextInt(6));
			if (!first) say(switch (m) {
				case HAPPY -> "אני כל כך שמחה היום! 😄💕";
				case TIRED -> "🥱 אני קצת עייפה... אולי נשיר שיר ערש? (\"תשירי שיר ערש\")";
				case HUNGRY -> "🤤 אני רעבה! תביא לי משהו לאכול? (תחזיק אוכל ותכתוב \"קחי\")";
				case BORED -> "😑 משעמם לי... " + Conversation.idea();
				case SILLY -> "🤪 אני במצב רוח מצחיק! רוצה לדגדג אותי? (\"אני אדגדג אותך\")";
			});
		}
		// random sneeze when she's huge in the world
		if (isWorldHuge() && random.nextInt(20 * 60 * 6) == 0) {
			extras.sneeze(level);
			say("א... א... אפצ'ייייי!!! 🤧 סליחה 😅");
		}
	}

	/** Every friend has their own friendship level, achievements and memories. */
	public Progress friend(Player p) {
		Progress f = friends.computeIfAbsent(p.getUUID(), u -> {
			Progress n = new Progress();
			n.firstDay = day();
			return n;
		});
		f.name = p.getName().getString();
		return f;
	}

	/** She says hi to every friend who comes near (once per visit). */
	private void greetFriends(ServerLevel level) {
		if (tickCount % 40 != 0) return;
		for (ServerPlayer p : level.getEntitiesOfClass(ServerPlayer.class, getBoundingBox().inflate(40))) {
			if (!greetedNow.add(p.getUUID())) continue;
			boolean isNew = !friends.containsKey(p.getUUID());
			Progress f = friend(p);
			String name = p.getName().getString();
			if (isNew && !friends.isEmpty() && friends.size() > 1) {
				say("👋 חבר חדש!!! נעים מאוד " + name + " 💕 אני הענקית! (תלחץ G כדי לראות מה אני יודעת)");
			} else if (isNew) {
				say("👋 היי " + name + "! אני הענקית שלך 💕 (תלחץ G לתפריט)");
			} else {
				long days = Math.max(0, day() - f.firstDay);
				String memory = f.lastMemory.isEmpty() ? "" : " (בפעם האחרונה: " + f.lastMemory + ")";
				say("👋 " + name + "!!! התגעגעתי 💕 אנחנו חברים כבר " + (days + 1) + " ימים, רמת חברות " + f.level() + memory);
			}
			hearts(8);
			more.dailyGift(p, f);
		}
	}

	/** Who is my best friend? */
	public String leaderboard() {
		if (friends.isEmpty()) return "עוד אין לי חברים... 🥺";
		List<Progress> list = new ArrayList<>(friends.values());
		list.sort((a, b) -> b.xp - a.xp);
		StringBuilder sb = new StringBuilder("🏆 החברים שלי: ");
		String[] medals = {"🥇", "🥈", "🥉"};
		for (int i = 0; i < list.size(); i++)
			sb.append(i < 3 ? medals[i] : (i + 1) + ".").append(" ").append(list.get(i).name).append(" (רמה ").append(list.get(i).level())
					.append(", ").append(list.get(i).achievements.size()).append(" הישגים)  ");
		return sb.toString();
	}

	/** Her little sister: follows you around, dances, says cute things. */
	public void makeSister() {
		sister = true;
		setOutfit(2);
		setSize(4);
		setCustomName(Component.literal("אחות קטנה").withStyle(ChatFormatting.AQUA));
	}

	private void tickSister(ServerLevel level) {
		if (boss == null) return;
		if (play == null) play = new SisterPlay(this);
		play.tick(level, boss);
	}

	void walkTo(Vec3 target, double speed) {
		getMoveControl().setWantedPosition(target.x, target.y, target.z, speed);
	}

	void hitAnimation() {
		swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
	}

	private void tickMine(ServerLevel level) {
		if (digCenter == null || digQueue.isEmpty()) {
			say("סיימתי לחצוב! ⛏️");
			mode = Mode.FOLLOW;
			return;
		}
		Vec3 c = Vec3.atCenterOf(digCenter);
		getLookControl().setLookAt(c);
		double horiz = Math.sqrt(Math.pow(c.x - getX(), 2) + Math.pow(c.z - getZ(), 2));
		if (horiz > getBbWidth() + 6) {
			walkTo(c, 1.0);
			return;
		}
		getNavigation().stop();
		if (tickCount % 4 == 0) hitAnimation();
		// break ~12 blocks per tick so a crater appears in a couple of seconds
		for (int i = 0; i < 12 && !digQueue.isEmpty(); i++) {
			BlockPos p = digQueue.poll();
			BlockState st = level.getBlockState(p);
			if (st.isAir() || st.getDestroySpeed(level, p) < 0) continue;
			level.destroyBlock(p, true, this, 512);
		}
	}

	private void tickFight(ServerLevel level) {
		if (enemy == null || !enemy.isAlive() || distanceTo(enemy) > 96) {
			enemy = null;
			AABB box = boss.getBoundingBox().inflate(48);
			List<LivingEntity> list = level.getEntitiesOfClass(LivingEntity.class, box,
					e -> e.isAlive() && e != this && e != boss && !(e instanceof Player)
							&& !(e instanceof GiantEntity) && enemyFilter != null && enemyFilter.test(e));
			enemy = list.stream().min(Comparator.comparingDouble(e -> e.distanceToSqr(this))).orElse(null);
			if (enemy == null) {
				if (Battles.ongoing(this)) return; // the next wave is on its way
				say("ניצחתי את כולם! 🏆");
				mode = Mode.FOLLOW;
				return;
			}
		}
		attack(level, enemy, (float) getAttributeValue(Attributes.ATTACK_DAMAGE), 10);
	}

	private void tickFightPlayer(ServerLevel level) {
		if (!boss.isAlive()) {
			say("חחח ניצחתי אותך! 😎 בוא נשחק שוב");
			mode = Mode.IDLE;
			return;
		}
		attack(level, boss, 3f, 30);
	}

	private void attack(ServerLevel level, LivingEntity target, float damage, int cooldown) {
		getLookControl().setLookAt(target);
		double reach = getBbWidth() / 2 + target.getBbWidth() / 2 + 5;
		double horiz = Math.sqrt(Math.pow(target.getX() - getX(), 2) + Math.pow(target.getZ() - getZ(), 2));
		if (horiz > reach) {
			walkTo(target.position(), 1.2);
			smashSoftBlocksAhead(level);
			return;
		}
		getNavigation().stop();
		if (attackCooldown <= 0) {
			attackCooldown = cooldown;
			hitAnimation();
			// in a battle she leaves you something to do
			if (target.entityTags().contains(Battles.TAG)) { damage *= 0.4f; attackCooldown = cooldown * 2; }
			target.hurtServer(level, damageSources().mobAttack(this), damage);
			Vec3 push = target.position().subtract(position()).multiply(1, 0, 1).normalize().scale(damage > 10 ? 2.0 : 0.8);
			// in a battle the enemy stays in front of you instead of flying away
			if (!target.entityTags().contains(Battles.TAG)) target.push(push.x, 0.6, push.z);
		}
	}

	/** She is huge: trees, leaves and plants in her way just get knocked over. */
	private void smashSoftBlocksAhead(ServerLevel level) {
		if (!horizontalCollision || tickCount % 5 != 0) return;
		Vec3 fwd = Vec3.directionFromRotation(0, getYRot()).scale(getBbWidth() / 2 + 1);
		BlockPos base = BlockPos.containing(position().add(fwd));
		int half = (int) Math.ceil(getBbWidth() / 2);
		for (int dy = 0; dy < getBbHeight(); dy++)
			for (int dx = -half; dx <= half; dx++)
				for (int dz = -half; dz <= half; dz++) {
					BlockPos p = base.offset(dx, dy, dz);
					BlockState st = level.getBlockState(p);
					float hard = st.getDestroySpeed(level, p);
					if (!st.isAir() && hard >= 0 && hard <= 2.0f) level.destroyBlock(p, true, this, 512);
				}
	}

	// ---------- getting hurt ----------

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
		if (source.getEntity() != null && hasPassenger(source.getEntity())) return false; // don't get hurt by the one she holds
		if (sister && source.getEntity() instanceof ServerPlayer sp0) {
			if (play == null) play = new SisterPlay(this);
			play.hitBy(sp0);
			return false;
		}
		if (mode == Mode.TAG && source.getEntity() instanceof ServerPlayer tp) {
			extras.tagged(tp);
			return false;
		}
		if (mode == Mode.SNOWBALL && source.getEntity() instanceof ServerPlayer sp) {
			extras.snowballHit(sp);
			return false;
		}
		if (love == Love.KIDNAPPED && source.getEntity() instanceof ServerPlayer p && p == boss) {
			escapeHit(level);
			return false;
		}
		boolean hurt = super.hurtServer(level, source, amount);
		if (hurt && source.getEntity() instanceof ServerPlayer p && mode != Mode.FIGHT_PLAYER && random.nextInt(3) == 0) {
			say("איי! למה אתה מרביץ לי? 😢 (תכתוב \"תילחמי בי\" אם אתה רוצה קרב)");
		}
		return hurt;
	}

	@Override
	public void die(DamageSource source) {
		if (level() instanceof ServerLevel sl) {
			say(source.getEntity() instanceof Player ? "ניצחת אותי... קח את כל הנת'רייט שלי 💀" : "אוי לא... 💀");
			for (ItemStack s : bag.getItems()) if (!s.isEmpty()) spawnAtLocation(sl, s.copy());
			bag.clearContent();
			if (hideout != null) releaseHideout(sl);
		}
		super.die(source);
	}

	// ---------- holding a player in her hand ----------

	@Override
	protected Vec3 getPassengerAttachmentPoint(Entity passenger, EntityDimensions dims, float scale) {
		float yaw = yBodyRot * ((float) Math.PI / 180f);
		byte style = entityData.get(HOLD_STYLE);
		double w = getBbWidth(), h = getBbHeight();
		double fwd, side, up;
		// model numbers: 1 pixel of her skin = 1/16 block x scale; she is 32 pixels tall
		double px = h / 32.0;
		if (style == CONTROLLED) { fwd = 0; side = 0; up = 32 * px; }                 // sitting on top of her head, steering
		else if (style == HUGGED) { fwd = 3.0 * px; side = 0; up = 16 * px; }              // in her arms, against her chest
		else if (style == ON_SHOULDER) { fwd = 0; side = 5.5 * px; up = 24 * px; }  // sitting on her right shoulder
		else { fwd = 8 * px; side = 5.5 * px; up = 24 * px; }                         // on her stretched-out right hand
		double x = -Math.sin(yaw) * fwd - Math.cos(yaw) * side;
		double z = Math.cos(yaw) * fwd - Math.sin(yaw) * side;
		return new Vec3(x, up, z);
	}

	@Override
	public boolean removeWhenFarAway(double dist) { return false; }

	@Override
	public boolean isPushable() { return false; }
}
