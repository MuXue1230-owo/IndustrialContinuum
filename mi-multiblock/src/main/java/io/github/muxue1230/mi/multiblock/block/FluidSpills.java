package io.github.muxue1230.mi.multiblock.block;

import io.github.muxue1230.mi.api.Subscription;
import io.github.muxue1230.mi.api.fluid.TemperedFluid;
import io.github.muxue1230.mi.api.multiblock.DropSink;
import io.github.muxue1230.mi.core.MiCore;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluid;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * 控制器拆除时洒出的流体（多方块框架 11.2 #2）：框架只负责把液体放成方块，
 * 有害液体和气体计入区块污染由上层（mi-machines 的环境工程）挂在这里处理。
 */
public final class FluidSpills {
    @FunctionalInterface
    public interface Listener {
        void spilled(ServerLevel level, BlockPos pos, Fluid fluid, long amount);
    }

    private static volatile Listener listener;
    private static final List<DropSink.SpillListener> observers = new CopyOnWriteArrayList<>();

    private FluidSpills() {}

    public static void setListener(Listener l) {
        listener = l;
    }

    public static Subscription subscribe(DropSink.SpillListener listener) {
        DropSink.SpillListener registration = listener::spilled;
        observers.add(registration);
        return () -> observers.remove(registration);
    }

    static void fire(ServerLevel level, BlockPos pos, TemperedFluid portion) {
        Listener l = listener;
        if (l != null) l.spilled(level, pos, portion.fluid(), portion.amount());
        for (var observer : observers) {
            try {
                observer.spilled(level, pos, portion);
            } catch (RuntimeException e) {
                MiCore.LOGGER.error("Fluid spill observer failed at {}", pos, e);
            }
        }
    }

    public static Optional<TemperedFluid> at(ServerLevel level, BlockPos pos) {
        if (!level.getServer().isSameThread() || !level.isInWorldBounds(pos) || !level.isLoaded(pos))
            return Optional.empty();
        var data = SpilledSources.get(level);
        var portion = data.read(pos);
        if (portion.isEmpty()) return Optional.empty();
        var state = level.getFluidState(pos);
        if (state.isSource() && state.getType() == portion.fluid()) return Optional.of(portion);
        data.remove(pos);
        return Optional.empty();
    }

    public static void changed(ServerLevel level, BlockPos pos, BlockState before, BlockState after) {
        if (before.getFluidState().isSource() && (before.getBlock() != after.getBlock()
                || before.getFluidState() != after.getFluidState()) && level.getServer().isSameThread())
            SpilledSources.get(level).remove(pos);
    }
}
