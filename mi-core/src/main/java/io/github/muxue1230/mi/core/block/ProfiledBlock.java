package io.github.muxue1230.mi.core.block;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

import static net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING;

/** The same cached solid drives picking, collision and support. Partial housings let light through. */
public class ProfiledBlock extends Block {
    private final BlockProfile profile;

    public ProfiledBlock(Properties properties, BlockProfile profile) {
        super(profile == BlockProfile.FULL ? properties : properties.noOcclusion());
        this.profile = profile;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return profile.shape(state);
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        if (state.hasProperty(FACING)) return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
        if (state.hasProperty(HORIZONTAL_FACING))
            return state.setValue(HORIZONTAL_FACING, rotation.rotate(state.getValue(HORIZONTAL_FACING)));
        return super.rotate(state, rotation);
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        if (state.hasProperty(FACING)) return state.setValue(FACING, mirror.mirror(state.getValue(FACING)));
        if (state.hasProperty(HORIZONTAL_FACING))
            return state.setValue(HORIZONTAL_FACING, mirror.mirror(state.getValue(HORIZONTAL_FACING)));
        return super.mirror(state, mirror);
    }
}
