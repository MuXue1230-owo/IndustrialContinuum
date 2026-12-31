package io.github.muxue1230.mi.machines.module;

import io.github.muxue1230.mi.core.block.BlockProfile;
import io.github.muxue1230.mi.multiblock.block.CasingBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 钢结构框架：空心型钢梁。梁贴着方块边界的面带 cullface；框架本身不遮挡（noOcclusion），
 * 所以相邻两块框架之间重合的梁面要在这里剔除，否则框架阵列内部会多画一层层梁面并闪烁。
 */
public class FrameCasingBlock extends CasingBlock {
    private static final VoxelShape FRAME = BlockProfile.union(
            box(0, 0, 0, 2, 16, 2), box(0, 0, 0, 16, 2, 2), box(0, 0, 0, 2, 2, 16),
            box(0, 0, 14, 2, 16, 16), box(0, 0, 14, 16, 2, 16), box(0, 14, 0, 2, 16, 16),
            box(14, 0, 0, 16, 16, 2), box(0, 14, 0, 16, 16, 2), box(14, 0, 0, 16, 2, 16),
            box(14, 0, 14, 16, 16, 16), box(0, 14, 14, 16, 16, 16), box(14, 14, 0, 16, 16, 16));

    public FrameCasingBlock(Properties properties) {
        super(properties.noOcclusion());
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return FRAME;
    }

    @Override
    protected boolean skipRendering(BlockState state, BlockState adjacent, Direction side) {
        return adjacent.is(this) || super.skipRendering(state, adjacent, side);
    }
}
