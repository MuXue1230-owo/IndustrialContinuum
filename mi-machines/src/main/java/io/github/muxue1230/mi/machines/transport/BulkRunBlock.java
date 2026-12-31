package io.github.muxue1230.mi.machines.transport;

import io.github.muxue1230.mi.core.block.BlockProfile;
import io.github.muxue1230.mi.core.block.ProfiledBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/** The arrow marks the outlet. Only ducts turn. A screw shaft must remain straight. */
public class BulkRunBlock extends ProfiledBlock {
    public static final class Duct extends BulkRunBlock {
        public Duct(Properties props) { super(props, true); }

        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            super.createBlockStateDefinition(builder);
            PipeBlock.PROPERTY_BY_DIRECTION.values().forEach(p -> builder.add(p));
        }

        private boolean arm(BlockState s, Direction side, BlockState neighbor) {
            if (s.getValue(BlockStateProperties.FACING) == side) return false;
            if (neighbor.getBlock() instanceof Duct) return neighbor.getValue(BlockStateProperties.FACING) == side.getOpposite();
            return neighbor.getBlock() instanceof BulkHandlingBlock head && head.kind == BulkHandlingBlock.Kind.AIR
                    && neighbor.getValue(BlockStateProperties.HORIZONTAL_FACING) == side.getOpposite();
        }

        @Override public BlockState getStateForPlacement(BlockPlaceContext ctx) {
            var s = super.getStateForPlacement(ctx);
            for (var d : Direction.values()) {
                var p = ctx.getClickedPos().relative(d);
                if (ctx.getLevel().isLoaded(p)) s = s.setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(d),
                        arm(s, d, ctx.getLevel().getBlockState(p)));
            }
            return s;
        }

        @Override protected BlockState updateShape(BlockState state, Direction side, BlockState neighbor,
                                                   LevelAccessor level, BlockPos pos, BlockPos next) {
            return state.setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(side), arm(state, side, neighbor));
        }
        @Override protected BlockState rotate(BlockState state, Rotation rotation) {
            return BlockProfile.transformConnections(super.rotate(state, rotation), rotation, Mirror.NONE);
        }
        @Override protected BlockState mirror(BlockState state, Mirror mirror) {
            return BlockProfile.transformConnections(super.mirror(state, mirror), Rotation.NONE, mirror);
        }
    }

    private static BlockProfile ductProfile() {
        var arms = BlockProfile.connections(box(3,3,3,13,13,13),
                BlockProfile.union(box(4,4,0,12,12,3), box(3,3,0,13,13,1)));
        var outlet = BlockProfile.facing(box(3,3,0,13,13,2), box(4,4,2,12,12,3), box(4,13,4,12,14,12));
        return net.minecraft.Util.memoize((BlockState state) ->
                net.minecraft.world.phys.shapes.Shapes.or(arms.shape(state), outlet.shape(state)))::apply;
    }

    private final boolean bends;
    public BulkRunBlock(Properties props) { this(props, false); }
    private BulkRunBlock(Properties props, boolean bends) {
        super(props, bends ? ductProfile() : BlockProfile.facing(
                box(2,3,0,14,8,16), box(2,8,0,4,14,16), box(12,8,0,14,14,16), box(6,8,0,10,11,16),
                box(1,2,1,15,15,3), box(1,2,13,15,15,15),
                box(4,7,5,12,12,7), box(4,7,9,12,12,11), box(1,2,5,15,4,7), box(1,2,9,15,4,11)));
        this.bends = bends;
        var state = stateDefinition.any().setValue(BlockStateProperties.FACING, Direction.NORTH);
        if (bends) for (var d : Direction.values()) state = state.setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(d), false);
        registerDefaultState(state);
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(BlockStateProperties.FACING);
    }
    @Override public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        return defaultBlockState().setValue(BlockStateProperties.FACING,
                bends ? ctx.getNearestLookingDirection() : ctx.getHorizontalDirection());
    }
}
