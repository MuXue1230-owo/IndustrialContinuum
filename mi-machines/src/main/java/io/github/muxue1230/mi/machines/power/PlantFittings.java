package io.github.muxue1230.mi.machines.power;

import io.github.muxue1230.mi.api.energy.EnergyMedium;
import io.github.muxue1230.mi.api.energy.VoltageTier;
import io.github.muxue1230.mi.core.block.BlockProfile;
import io.github.muxue1230.mi.machines.control.DataCableBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Enclosures for ordinary electrical and data hardware. The underlying networks stay interchangeable. */
public final class PlantFittings {
    private PlantFittings() {}

    public static final class Tray extends ServiceLineBlock {
        private static final BlockProfile BODY = BlockProfile.connections(BlockProfile.union(
                box(6, 6, 6, 10, 10, 10), box(3, 4, 3, 13, 6, 13),
                box(4, 0, 4, 5, 4, 12), box(11, 0, 4, 12, 4, 12)), BlockProfile.union(
                box(6, 6, 0, 10, 10, 6), box(3, 4, 0, 13, 6, 3),
                box(3, 6, 0, 4, 8, 3), box(12, 6, 0, 13, 8, 3)));

        public Tray(Properties props) {
            super(props, EnergyMedium.ELECTRIC, VoltageTier.LV, 0.0008);
        }

        @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
            return BODY.shape(state);
        }
    }

    public static final class Junction extends DataCableBlock {
        private static final BlockProfile BODY = BlockProfile.connections(
                box(3, 3, 3, 13, 13, 13), box(6, 6, 0, 10, 10, 3));

        public Junction(Properties props) { super(props); }

        @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
            return BODY.shape(state);
        }
    }

    public static final class Cabinet extends BreakerBlock {
        private static BlockProfile enclosure(int y) {
            return BlockProfile.connections(BlockProfile.union(
                    box(2, 1, 2, 14, 15, 14), box(2, 0, 3, 4, 1, 13), box(12, 0, 3, 14, 1, 13),
                    box(4, y, 1, 6, y+2, 2), box(10, y, 14, 12, y+2, 15),
                    box(1, y, 10, 2, y+2, 12), box(14, y, 4, 15, y+2, 6)),
                    box(6, 6, 0, 10, 10, 2));
        }

        private static final BlockProfile CLOSED = enclosure(10);
        private static final BlockProfile OPENED = enclosure(6);

        public Cabinet(Properties props) { super(props, VoltageTier.LV); }

        @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
            return (state.getValue(OPEN) ? OPENED : CLOSED).shape(state);
        }
    }

    /** LV supplies the lamp. Redstone selects a lens and never provides the working energy. */
    public static final class StackLight extends LedLampBlock {
        public static final IntegerProperty BAND = IntegerProperty.create("band", 0, 2);
        private static final BlockProfile BODY = BlockProfile.fixed(
                box(3, 0, 3, 13, 2, 13), box(6, 2, 6, 10, 4, 10),
                box(5, 4, 5, 11, 16, 11));

        public StackLight(Properties props) {
            super(props);
            registerDefaultState(defaultBlockState().setValue(BAND, 0));
        }

        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            super.createBlockStateDefinition(builder);
            builder.add(BAND);
        }

        @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
            return BODY.shape(state);
        }

        private static int band(Level level, BlockPos pos) {
            int signal = level.getBestNeighborSignal(pos);
            return signal == 0 ? 0 : signal < 8 ? 1 : 2;
        }

        @Override public BlockState getStateForPlacement(BlockPlaceContext ctx) {
            return defaultBlockState().setValue(BAND, band(ctx.getLevel(), ctx.getClickedPos()));
        }

        @Override protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block neighbor,
                                                 BlockPos from, boolean moving) {
            if (level.isClientSide) return;
            int selected = band(level, pos);
            if (selected != state.getValue(BAND))
                level.setBlock(pos, state.setValue(BAND, selected), Block.UPDATE_CLIENTS);
        }
    }
}
