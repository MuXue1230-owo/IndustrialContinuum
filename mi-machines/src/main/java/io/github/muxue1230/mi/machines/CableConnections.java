package io.github.muxue1230.mi.machines;

import io.github.muxue1230.mi.logistics.pipe.PipeBlock;
import io.github.muxue1230.mi.logistics.pipe.FluidNetworks;
import io.github.muxue1230.mi.machines.control.DataCableBlock;
import io.github.muxue1230.mi.machines.control.DataNetwork;
import io.github.muxue1230.mi.machines.control.MicrowaveRelayBlock;
import io.github.muxue1230.mi.machines.control.NetworkLinkBlock;
import io.github.muxue1230.mi.machines.power.LineBlock;
import io.github.muxue1230.mi.machines.power.LineNetworks;
import io.github.muxue1230.mi.platform.PlatformEvents;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

import java.util.WeakHashMap;

/** Restore arms missing from older saves and placements which skip getStateForPlacement. */
final class CableConnections {
    private static final Direction[] SIDES = Direction.values();
    private CableConnections() {}

    private static boolean cable(BlockState state) {
        return state.getBlock() instanceof DataCableBlock || state.getBlock() instanceof PipeBlock
                || state.getBlock() instanceof LineBlock line && !line.isShaft();
    }

    static void register(PlatformEvents events) {
        var queued = new WeakHashMap<ServerLevel, LongOpenHashSet>();
        events.onLevelUnload(queued::remove);
        events.onLevelUnload(LineNetworks::unload);
        events.onLevelUnload(FluidNetworks::unload);
        events.onBlockChanged((level, pos, old, state) -> {
            if (!state.is(old.getBlock()) && cable(state))
                queued.computeIfAbsent(level, ignored -> new LongOpenHashSet()).add(pos.asLong());
        });
        events.onChunkLoad((level, chunk) -> {
            // findBlocks skips sections without a matching palette entry. World reads must wait
            // until the chunk is fully loaded. A neighbouring chunk can arrive in either order.
            var pending = queued.computeIfAbsent(level, ignored -> new LongOpenHashSet());
            chunk.findBlocks(CableConnections::link, (pos, state) -> {
                if (cable(state)) pending.add(pos.asLong());
                invalidateBorder(level, pos, state);
                queueBorder(pending, pos);
            });
            for (var pos : chunk.getBlockEntitiesPos()) {
                if (!border(pos)) continue;
                // Networks built against an unloaded chunk have no boundary entry for this device.
                LineNetworks.invalidateCached(level, pos);
                FluidNetworks.invalidateCached(level, pos);
                queueBorder(pending, pos);
            }
        });
        events.onChunkUnload((level, chunk) -> chunk.findBlocks(CableConnections::link,
                (pos, state) -> invalidateBorder(level, pos, state)));
        events.onLevelTickEnd(level -> {
            var pending = queued.remove(level);
            if (pending == null) return;
            for (var it = pending.iterator(); it.hasNext();) {
                var pos = BlockPos.of(it.nextLong());
                if (!level.isLoaded(pos)) continue;
                var before = level.getBlockState(pos);
                if (!cable(before)) continue;
                var after = before;
                for (var side : SIDES) {
                    var next = pos.relative(side);
                    if (level.isLoaded(next))
                        after = after.updateShape(side, level.getBlockState(next), level, pos, next);
                }
                if (after != before) level.setBlock(pos, after, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            }
        });
    }

    private static boolean link(BlockState state) {
        return cable(state) || state.getBlock() instanceof LineBlock || state.getBlock() instanceof NetworkLinkBlock
                || state.getBlock() instanceof MicrowaveRelayBlock;
    }

    private static boolean border(BlockPos pos) {
        int x = pos.getX() & 15, z = pos.getZ() & 15;
        return x == 0 || x == 15 || z == 0 || z == 15;
    }

    private static void invalidateBorder(ServerLevel level, BlockPos pos, BlockState state) {
        if (!border(pos)) return;
        if (state.getBlock() instanceof LineBlock) LineNetworks.invalidateCached(level, pos);
        else if (state.getBlock() instanceof PipeBlock) FluidNetworks.invalidateCached(level, pos);
        else DataNetwork.changed();
    }

    private static void queueBorder(LongOpenHashSet pending, BlockPos pos) {
        if ((pos.getX() & 15) == 0) pending.add(pos.west().asLong());
        if ((pos.getX() & 15) == 15) pending.add(pos.east().asLong());
        if ((pos.getZ() & 15) == 0) pending.add(pos.north().asLong());
        if ((pos.getZ() & 15) == 15) pending.add(pos.south().asLong());
    }
}
