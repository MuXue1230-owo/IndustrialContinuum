package io.github.muxue1230.mi.machines;

import io.github.muxue1230.mi.core.block.BlockProfile;
import io.github.muxue1230.mi.core.block.ProfiledBlock;
import io.github.muxue1230.mi.core.registry.MiRegistries;
import io.github.muxue1230.mi.platform.MiPlatform;
import io.github.muxue1230.mi.platform.RegistryRef;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.BlockHitResult;

import static io.github.muxue1230.mi.machines.MiBlocks.register;
import static net.minecraft.world.level.block.Block.box;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.OPEN;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.POWERED;

/** Walkways, supports and guard rails share a 16-pixel top datum. Only the optional route plate stores text. None tick. */
public final class MiConstruction {
    private MiConstruction() {}

    public static final RegistryRef<ProfiledBlock> WALKWAY = register("steel_walkway", () ->
            new ProfiledBlock(steel(), BlockProfile.fixed(
                    box(0, 13, 0, 2, 16, 16), box(14, 13, 0, 16, 16, 16),
                    box(2, 14, 0, 14, 16, 2), box(2, 14, 4, 14, 16, 6),
                    box(2, 14, 8, 14, 16, 10), box(2, 14, 12, 14, 16, 14),
                    box(2, 14, 15, 14, 16, 16), box(7, 2, 0, 9, 14, 16),
                    box(5, 0, 0, 11, 2, 16))));

    public static final RegistryRef<ProfiledBlock> STEPS = register("steel_steps", () ->
            new Oriented(BlockProfile.facing(
                    box(0, 6, 0, 16, 8, 8), box(0, 14, 8, 16, 16, 16),
                    box(1, 0, 0, 3, 6, 8), box(13, 0, 0, 15, 6, 8),
                    box(1, 0, 8, 3, 14, 16), box(13, 0, 8, 15, 14, 16),
                    box(3, 10, 14, 13, 12, 16))));

    public static final RegistryRef<ProfiledBlock> RAIL = register("safety_railing", () ->
            new Oriented(BlockProfile.facing(
                    box(0, 0, 13, 2, 14, 15), box(14, 0, 13, 16, 14, 15),
                    box(0, 14, 13, 16, 16, 15), box(2, 7, 13, 14, 9, 15), box(2, 0, 13, 14, 3, 15))));

    public static final RegistryRef<ProfiledBlock> GATE = register("safety_gate", Gate::new);

    public static final RegistryRef<ProfiledBlock> RACK_POST = register("pipe_rack_post", () ->
            new ProfiledBlock(steel(), BlockProfile.fixed(
                    box(2, 0, 2, 14, 2, 14), box(4, 2, 4, 12, 14, 6),
                    box(4, 2, 10, 12, 14, 12), box(7, 2, 6, 9, 14, 10), box(0, 14, 3, 16, 16, 13))));

    public static final RegistryRef<ProfiledBlock> GIRDER = register("steel_girder", () ->
            new Oriented(BlockProfile.facing(
                    box(0, 14, 3, 16, 16, 13), box(0, 7, 7, 16, 14, 9),
                    box(0, 5, 3, 16, 7, 13), box(7, 7, 4, 9, 14, 7), box(7, 7, 9, 9, 14, 12))));

    public static final RegistryRef<ProfiledBlock> BRACKET = register("wall_bracket", () ->
            new Oriented(BlockProfile.facing(
                    box(3, 0, 14, 13, 16, 16), box(3, 14, 0, 13, 16, 14),
                    box(5, 11, 2, 11, 14, 14), box(6, 8, 5, 10, 11, 14),
                    box(6, 5, 8, 10, 8, 14), box(6, 2, 11, 10, 5, 14))));

    public static final RegistryRef<RoutePlateBlock> ROUTE_PLATE = register("route_plate", () -> new RoutePlateBlock(steel()));
    public static final RegistryRef<BlockEntityType<RoutePlateBlock.Plate>> PLATE_ENTITY =
            MiRegistries.BLOCK_ENTITIES.register("route_plate", () -> MiPlatform.get().createBlockEntityType(
                    RoutePlateBlock.Plate::new, ROUTE_PLATE.get()));

    static void init() {}

    private static BlockBehaviour.Properties steel() {
        return BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(3, 6)
                .requiresCorrectToolForDrops().sound(SoundType.METAL).noOcclusion();
    }

    private static class Oriented extends ProfiledBlock {
        Oriented(BlockProfile shape) {
            super(steel(), shape);
            registerDefaultState(defaultBlockState().setValue(HORIZONTAL_FACING, Direction.NORTH));
        }

        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            builder.add(HORIZONTAL_FACING);
        }

        @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
            return defaultBlockState().setValue(HORIZONTAL_FACING, context.getHorizontalDirection().getOpposite());
        }
    }

    private static final class Gate extends Oriented {
        private static final BlockProfile SWUNG = BlockProfile.facing(
                box(0, 0, 12, 2, 16, 16), box(14, 0, 12, 16, 16, 16),
                box(0, 2, 0, 2, 4, 12), box(0, 13, 0, 2, 15, 12), box(0, 4, 0, 2, 13, 2));
        private static final BlockProfile SHUT = BlockProfile.facing(
                box(0, 0, 12, 2, 16, 16), box(14, 0, 12, 16, 16, 16),
                box(2, 2, 13, 14, 4, 15), box(2, 13, 13, 14, 15, 15), box(12, 4, 13, 14, 13, 15));

        Gate() {
            super(state -> (state.getValue(OPEN) ? SWUNG : SHUT).shape(state));
            registerDefaultState(defaultBlockState().setValue(OPEN, false).setValue(POWERED, false));
        }

        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            super.createBlockStateDefinition(builder);
            builder.add(OPEN, POWERED);
        }

        @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
            boolean high = context.getLevel().hasNeighborSignal(context.getClickedPos());
            return super.getStateForPlacement(context).setValue(OPEN, high).setValue(POWERED, high);
        }

        @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                                            Player player, BlockHitResult hit) {
            if (!level.isClientSide) move(level, pos, state, !state.getValue(OPEN));
            return InteractionResult.sidedSuccess(level.isClientSide);
        }

        @Override protected void neighborChanged(BlockState state, Level level, BlockPos pos,
                                                 Block block, BlockPos from, boolean moving) {
            if (level.isClientSide) return;
            boolean high = level.hasNeighborSignal(pos);
            if (high != state.getValue(POWERED)) move(level, pos, state.setValue(POWERED, high), high);
        }

        private static void move(Level level, BlockPos pos, BlockState state, boolean open) {
            level.setBlock(pos, state.setValue(OPEN, open), Block.UPDATE_ALL);
            if (state.getValue(OPEN) == open) return;
            level.playSound(null, pos, open ? SoundEvents.IRON_TRAPDOOR_OPEN : SoundEvents.IRON_TRAPDOOR_CLOSE,
                    SoundSource.BLOCKS, .65f, 1.15f);
            level.gameEvent(null, open ? GameEvent.BLOCK_OPEN : GameEvent.BLOCK_CLOSE, pos);
        }
    }
}
