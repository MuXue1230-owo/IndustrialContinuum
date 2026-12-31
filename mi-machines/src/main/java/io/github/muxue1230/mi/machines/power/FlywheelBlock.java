package io.github.muxue1230.mi.machines.power;

import io.github.muxue1230.mi.core.block.BlockProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/**
 * 飞轮储能：在储能方块的基础上多一个水平轴向（放置时轮轴朝向玩家视线的左右方向，轮盘正对玩家），
 * 底座上一只重型铸铁飞轮，储能越多转得越快（看着的转速 = 放电转速 / 40）。
 */
public class FlywheelBlock extends EnergyStorageBlock {
    private static final BlockProfile WHEEL = BlockProfile.horizontalAxle(BlockProfile.union(
            box(0, 0, 1, 16, 2, 15), box(0, 2, 4, 3, 9, 12), box(13, 2, 4, 16, 9, 12),
            box(0, 6, 5, 3.01, 13, 11), box(12.99, 6, 5, 16, 13, 11),
            box(0, 12.5, 4.5, 3, 13.5, 11.5), box(13, 12.5, 4.5, 16, 13.5, 11.5),
            box(3, 2, 2, 13, 3, 14), box(0, 7.5, 6.5, 16, 10.5, 9.5),
            BlockProfile.disk(Direction.Axis.X, 4, 12, 9, 8, 6.9)));

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return WHEEL.shape(state);
    }

    public FlywheelBlock(Properties properties, Spec spec) {
        super(properties.noOcclusion(), spec);
        registerDefaultState(stateDefinition.any()
                .setValue(BlockStateProperties.POWERED, false)
                .setValue(BlockStateProperties.HORIZONTAL_AXIS, Direction.Axis.X));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(BlockStateProperties.HORIZONTAL_AXIS);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        // 轮盘正对玩家：轮轴和视线垂直
        return defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_AXIS,
                ctx.getHorizontalDirection().getClockWise().getAxis());
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        if (rotation == Rotation.CLOCKWISE_90 || rotation == Rotation.COUNTERCLOCKWISE_90) {
            Direction.Axis a = state.getValue(BlockStateProperties.HORIZONTAL_AXIS);
            return state.setValue(BlockStateProperties.HORIZONTAL_AXIS, a == Direction.Axis.X ? Direction.Axis.Z : Direction.Axis.X);
        }
        return state;
    }
}
