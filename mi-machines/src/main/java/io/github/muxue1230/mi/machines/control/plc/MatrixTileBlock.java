package io.github.muxue1230.mi.machines.control.plc;

import io.github.muxue1230.mi.core.block.BlockProfile;
import io.github.muxue1230.mi.core.block.ProfiledBlock;
import io.github.muxue1230.mi.machines.MiControl;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.BlockHitResult;
import org.jetbrains.annotations.Nullable;

import static net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING;

/** A passive extension has no block entity, ticker, framebuffer, or network subscription. */
public class MatrixTileBlock extends ProfiledBlock {
    static final int WIDTH = 8, HEIGHT = 5;
    static final BlockProfile RECEIVER = BlockProfile.facing(
            box(0, 0, 10, 16, 16, 11), box(0, 0, 11, 16, 16, 13),
            box(1, 1, 13, 15, 15, 14), box(2, 2, 14, 14, 10, 15),
            box(5, 4, 15, 11, 8, 16), box(0.5, 0, 9.75, 2.5, 0.375, 10),
            box(3, 0, 9.75, 3.75, 0.375, 10));
    private static final BlockProfile TILE = BlockProfile.facing(
            box(0, 0, 10, 16, 16, 11), box(0, 0, 11, 16, 16, 13),
            box(1, 1, 13, 15, 15, 14), box(2, 2, 14, 4, 14, 16),
            box(12, 2, 14, 14, 14, 16), box(4, 7, 14, 12, 9, 15));

    public MatrixTileBlock(Properties properties) { this(properties, TILE); }

    MatrixTileBlock(Properties properties, BlockProfile profile) {
        super(properties, profile);
        registerDefaultState(stateDefinition.any().setValue(HORIZONTAL_FACING, Direction.NORTH));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(HORIZONTAL_FACING);
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        return defaultBlockState().setValue(HORIZONTAL_FACING, ctx.getHorizontalDirection().getOpposite());
    }

    private static boolean tile(Level level, BlockPos pos, Direction front) {
        if (!level.isLoaded(pos)) return false;
        var state = level.getBlockState(pos);
        return state.is(MiControl.MATRIX_TILE.get()) && state.getValue(HORIZONTAL_FACING) == front;
    }

    /** Bottom left as seen by the operator. Reject holes, protrusions and shared edges. */
    static int measure(Level level, BlockPos origin, Direction front) {
        var right = front.getCounterClockWise();
        int width = 1, height = 1;
        while (width <= WIDTH && tile(level, origin.relative(right, width), front)) width++;
        while (height <= HEIGHT && tile(level, origin.above(height), front)) height++;
        if (width > WIDTH || height > HEIGHT) return 0;
        for (int i = 0; i < width; i++) {
            var col = origin.relative(right, i);
            if (tile(level, col.below(), front) || tile(level, col.above(height), front)) return 0;
            for (int j = 1; i > 0 && j < height; j++) if (!tile(level, col.above(j), front)) return 0;
        }
        for (int j = 0; j < height; j++) {
            var row = origin.above(j);
            if (tile(level, row.relative(right, -1), front) || tile(level, row.relative(right, width), front)) return 0;
        }
        return width * 16 + height;
    }

    /** Only used on a click, never per passive tile per tick. */
    public static @Nullable DotMatrixBlock.Panel receiver(Level level, BlockPos pos, Direction front) {
        if (!tile(level, pos, front)) return null;
        var left = front.getClockWise();
        for (int y = 0; y < HEIGHT; y++) for (int x = 0; x < WIDTH; x++) {
            var at = pos.below(y).relative(left, x);
            if (!level.isLoaded(at) || !(level.getBlockEntity(at) instanceof DotMatrixBlock.Panel panel)
                    || !panel.wall() || panel.getBlockState().getValue(HORIZONTAL_FACING) != front) continue;
            int shape = measure(level, at, front);
            if (x < (shape >> 4) && y < (shape & 15)) return panel;
        }
        return null;
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                                         Player player, BlockHitResult hit) {
        var panel = receiver(level, pos, state.getValue(HORIZONTAL_FACING));
        boolean toggle = player.isShiftKeyDown() && player.getMainHandItem().isEmpty();
        if (level.isClientSide) {
            if (!toggle && panel != null && panel.frame().connected()) DotMatrixBlock.open.accept(panel);
        } else if (toggle || panel == null || !panel.frame().connected()) {
            player.displayClientMessage(Component.translatable(panel == null ? "mi.matrix.rectangle"
                    : toggle ? "mi.matrix.receiver" : "mi.matrix.signal"), true);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}
