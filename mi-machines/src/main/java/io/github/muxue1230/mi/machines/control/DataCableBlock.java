package io.github.muxue1230.mi.machines.control;

import io.github.muxue1230.mi.api.control.DataLabeled;
import io.github.muxue1230.mi.api.machine.DataPointProvider;
import io.github.muxue1230.mi.core.block.BlockProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** 数据线缆：把传感器、设施控制器、阀门接到基础控制器。 */
public class DataCableBlock extends Block {
    private static final BlockProfile SHAPE = BlockProfile.connections(
            box(5, 5, 5, 11, 11, 11), box(6, 6, 0, 10, 10, 5));

    public DataCableBlock(Properties properties) {
        super(properties);
        var state = stateDefinition.any();
        for (var side : PipeBlock.PROPERTY_BY_DIRECTION.values()) state = state.setValue(side, false);
        registerDefaultState(state);
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        PipeBlock.PROPERTY_BY_DIRECTION.values().forEach(p -> builder.add(p));
    }

    private static boolean connects(LevelReader level, BlockPos pos, BlockState state, Direction side) {
        if (state.getBlock() instanceof DataCableBlock || state.getBlock() instanceof MicrowaveRelayBlock
                || state.getBlock() instanceof BasicControllerBlock || state.getBlock() instanceof TelemetryBoardBlock) return true;
        if (state.getBlock() instanceof NetworkLinkBlock) return NetworkLinkBlock.connects(state, side);
        if (!state.hasBlockEntity() || !(level instanceof Level live) || !live.isLoaded(pos)) return false;
        var be = level.getBlockEntity(pos);
        return be instanceof DataLabeled || be instanceof DataPointProvider;
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        var state = defaultBlockState();
        for (var d : Direction.values()) {
            var neighbor = ctx.getClickedPos().relative(d);
            var level = ctx.getLevel();
            if (level.isLoaded(neighbor) && connects(level, neighbor, level.getBlockState(neighbor), d))
                state = state.setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(d), true);
        }
        return state;
    }

    @Override
    protected BlockState updateShape(BlockState state, Direction side, BlockState neighbor,
                                     LevelAccessor level, BlockPos pos, BlockPos next) {
        return state.setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(side), connects(level, next, neighbor, side));
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return BlockProfile.transformConnections(state, rotation, Mirror.NONE);
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return BlockProfile.transformConnections(state, Rotation.NONE, mirror);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return SHAPE.shape(state);
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moving) {
        super.onPlace(state, level, pos, old, moving);
        if (!level.isClientSide && old != state) DataNetwork.changed();
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moving) {
        if (!newState.is(state.getBlock())) DataNetwork.changed();
        super.onRemove(state, level, pos, newState, moving);
    }
}
