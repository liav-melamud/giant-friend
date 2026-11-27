package com.liav.giant;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

import net.fabricmc.fabric.api.creativetab.v1.FabricCreativeModeTab;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SlimeBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;

/** The park blocks: ride stations, track, cart, games, trampoline and turbo pad. */
final class ParkBlocks {
	static final List<Item> ITEMS = new ArrayList<>();

	/** A block that does something when you right-click it. Ride stations also remember which way they face. */
	static class Clickable extends Block {
		static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;

		interface Action { void click(ServerLevel l, ServerPlayer p, BlockPos pos, BlockState s); }

		private final Action action;

		Clickable(Properties props, Action action) {
			super(props);
			this.action = action;
			registerDefaultState(getStateDefinition().any().setValue(FACING, Direction.SOUTH));
		}

		@Override
		protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(FACING); }

		@Override
		public BlockState getStateForPlacement(BlockPlaceContext ctx) { return defaultBlockState().setValue(FACING, ctx.getHorizontalDirection()); }

		@Override
		protected InteractionResult useWithoutItem(BlockState s, Level level, BlockPos pos, Player player, BlockHitResult hit) {
			if (level instanceof ServerLevel l && player instanceof ServerPlayer p) action.click(l, p, pos.immutable(), s);
			return InteractionResult.SUCCESS;
		}
	}

	static final Block TRACK = add("coaster_track", Block::new, base().noOcclusion().lightLevel(s -> 6));
	static final Block CART = add("coaster_cart", Block::new, base().noOcclusion().lightLevel(s -> 10));
	static final Block COASTER = add("coaster_station", p -> new Clickable(p, (l, pl, pos, s) -> Rides.board(l, pl, pos, s.getValue(Clickable.FACING), Rides.Type.COASTER)), base());
	static final Block FERRIS = add("ferris_station", p -> new Clickable(p, (l, pl, pos, s) -> Rides.board(l, pl, pos, s.getValue(Clickable.FACING), Rides.Type.FERRIS)), base());
	static final Block CAROUSEL = add("carousel_station", p -> new Clickable(p, (l, pl, pos, s) -> Rides.board(l, pl, pos, s.getValue(Clickable.FACING), Rides.Type.CAROUSEL)), base());
	static final Block ARCADE = add("arcade", p -> new Clickable(p, (l, pl, pos, s) -> ParkGames.startTargets(l, pl, pos)), base());
	static final Block TARGET = add("target", p -> new Clickable(p, (l, pl, pos, s) -> ParkGames.hit(l, pl, pos)), base().lightLevel(s -> 12));
	static final Block WHEEL = add("prize_wheel", p -> new Clickable(p, (l, pl, pos, s) -> ParkGames.spin(l, pl, pos)), base());
	static final Block TRAMPOLINE = add("trampoline", SlimeBlock::new, base().jumpFactor(2.4f));
	static final Block TURBO = add("turbo", Block::new, base().speedFactor(1.7f).lightLevel(s -> 8));

	private static BlockBehaviour.Properties base() { return BlockBehaviour.Properties.of().strength(1.0f, 4.0f); }

	private static Block add(String name, Function<BlockBehaviour.Properties, Block> make, BlockBehaviour.Properties props) {
		Identifier id = Identifier.fromNamespaceAndPath(GiantFriendMod.MOD_ID, name);
		Block block = Registry.register(BuiltInRegistries.BLOCK, id, make.apply(props.setId(ResourceKey.create(Registries.BLOCK, id))));
		ITEMS.add(Registry.register(BuiltInRegistries.ITEM, id,
				new BlockItem(block, new Item.Properties().setId(ResourceKey.create(Registries.ITEM, id)).useBlockDescriptionPrefix())));
		return block;
	}

	static void register() {
		Registry.register(BuiltInRegistries.CREATIVE_MODE_TAB, Identifier.fromNamespaceAndPath(GiantFriendMod.MOD_ID, "park"),
				FabricCreativeModeTab.builder().title(Component.translatable("itemGroup.giantfriend.park"))
						.icon(() -> new ItemStack(COASTER)).displayItems((params, out) -> ITEMS.forEach(out::accept)).build());
	}

	static void give(ServerPlayer p) {
		for (Item i : ITEMS) {
			ItemStack s = new ItemStack(i, i == TRACK.asItem() || i == TRAMPOLINE.asItem() || i == TURBO.asItem() ? 32 : 2);
			if (!p.getInventory().add(s)) p.spawnAtLocation((ServerLevel) p.level(), s);
		}
	}
}
