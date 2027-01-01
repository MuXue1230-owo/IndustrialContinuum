package io.github.muxue1230.mi.machines.effect;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import org.jetbrains.annotations.Nullable;

/**
 * 单方块设备的「运行中」外观（方块状态 powered）：最近 1 秒内干过活就算运行，
 * 每 10 tick 最多改一次方块状态，只通知客户端，不触发邻居更新。
 */
public final class RunIndicator {
    /** Last ten ticks of measured work in eighths of rating. No samples or counters are saved. */
    public static final IntegerProperty LOAD = IntegerProperty.create("drive_load", 0, 8);
    private double work;
    private long lastActive = Long.MIN_VALUE / 2;

    public static float fraction(BlockState state) {
        if (!state.hasProperty(LOAD)) return 1f;
        // Legacy powered states have no load sample until the next update.
        int band = state.getValue(LOAD);
        return band == 0 && state.getValue(BlockStateProperties.POWERED) ? 1f : band / 8f;
    }

    public void mark(ServerLevel level) {
        mark(level, 1);
    }

    public void mark(ServerLevel level, double fraction) {
        lastActive = level.getGameTime();
        work += Math.clamp(fraction, 0.0, 1.0);
    }

    public void update(ServerLevel level, BlockPos pos) {
        update(level, pos, null, 0);
    }

    /** Commit any supplementary appearance in the same block update as the running flag. */
    public void update(ServerLevel level, BlockPos pos, @Nullable IntegerProperty detail, int value) {
        long now = level.getGameTime();
        if (now % 10 != 0) return;
        boolean on = now - lastActive <= 20;
        BlockState s = level.getBlockState(pos);
        int band = on ? Math.clamp(Math.round(work * 8 / 10), 1, 8) : 0;
        work = 0;
        if (!s.hasProperty(BlockStateProperties.POWERED)) return;
        var next = s.setValue(BlockStateProperties.POWERED, on);
        if (s.hasProperty(LOAD)) next = next.setValue(LOAD, band);
        if (detail != null && s.hasProperty(detail)) next = next.setValue(detail, on ? value : 0);
        if (next != s) level.setBlock(pos, next, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
    }
}
