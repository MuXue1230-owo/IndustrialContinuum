package io.github.muxue1230.mi.machines.power;

import io.github.muxue1230.mi.api.MiConstants;
import io.github.muxue1230.mi.api.control.DataLabeled;
import io.github.muxue1230.mi.api.energy.EnergyPort;
import io.github.muxue1230.mi.api.machine.DataPointProvider;
import io.github.muxue1230.mi.api.port.FluidEndpoint;
import io.github.muxue1230.mi.logistics.pipe.FluidNetworks;
import io.github.muxue1230.mi.logistics.pipe.PipeBlock;
import io.github.muxue1230.mi.logistics.port.PortViews;
import io.github.muxue1230.mi.machines.control.DataNetwork;
import io.github.muxue1230.mi.platform.PlatformEvents;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;

import java.util.WeakHashMap;

/** Add-ons do not have access to Core's pump/activate calls. Track only their loaded positions. */
public final class AddonPortTicks {
    private static final Direction[] SIDES = Direction.values();
    private final LongOpenHashSet pending = new LongOpenHashSet();
    private final LongOpenHashSet ports = new LongOpenHashSet();
    private final LongOpenHashSet data = new LongOpenHashSet();

    private AddonPortTicks() {}

    public static void register(PlatformEvents events) {
        var worlds = new WeakHashMap<ServerLevel, AddonPortTicks>();
        events.onLevelUnload(worlds::remove);
        events.onBlockChanged((level, pos, before, after) -> {
            if (after.is(before.getBlock())) return;
            var ticks = worlds.get(level);
            if (before.hasBlockEntity() && ticks != null) {
                ticks.forget(pos);
            }
            if (after.hasBlockEntity() && !BuiltInRegistries.BLOCK.getKey(after.getBlock()).getNamespace().equals(MiConstants.MOD_ID)) {
                // Wait until the placing mod has finished constructing and configuring the entity.
                worlds.computeIfAbsent(level, ignored -> new AddonPortTicks()).pending.add(pos.asLong());
            }
        });
        events.onChunkLoad((level, chunk) -> {
            if (!(chunk instanceof LevelChunk full)) return;
            var loaded = full.getBlockEntities();
            for (var pos : full.getBlockEntitiesPos()) {
                // Pending block-entity NBT can be materialised after the chunk load event.
                var be = loaded.get(pos);
                if (be == null || external(be) || dataProvider(be))
                    worlds.computeIfAbsent(level, ignored -> new AddonPortTicks()).pending.add(pos.asLong());
            }
        });
        events.onChunkUnload((level, chunk) -> {
            var world = worlds.get(level);
            if (world == null) return;
            for (var pos : chunk.getBlockEntitiesPos()) world.forget(pos);
        });
        events.onLevelTickEnd(level -> {
            var world = worlds.get(level);
            if (world != null && level.tickRateManager().runsNormally()) world.tick(level);
        });
    }

    private void forget(BlockPos pos) {
        long key = pos.asLong();
        pending.remove(key);
        ports.remove(key);
        if (data.remove(key)) DataNetwork.changed();
    }

    private static boolean dataProvider(BlockEntity be) {
        return (be instanceof DataLabeled || be instanceof DataPointProvider) && !be.isRemoved()
                && !BuiltInRegistries.BLOCK.getKey(be.getBlockState().getBlock()).getNamespace().equals(MiConstants.MOD_ID);
    }

    private static boolean external(BlockEntity be) {
        if (be == null || be.isRemoved()) return false;
        if (be instanceof EnergyPort || be instanceof EnergyPort.Sided) return true;
        if (!(be instanceof FluidEndpoint || be instanceof FluidEndpoint.Sided)) return false;
        // Stock pumps, valves and formed output ports wake their own networks.
        return !BuiltInRegistries.BLOCK.getKey(be.getBlockState().getBlock()).getNamespace().equals(MiConstants.MOD_ID);
    }

    private void tick(ServerLevel level) {
        if (!pending.isEmpty()) {
            var batch = pending.toLongArray();
            pending.clear();
            boolean changed = false;
            for (long key : batch) {
                var pos = BlockPos.of(key);
                if (!level.isLoaded(pos)) continue;
                var be = level.getBlockEntity(pos);
                if (dataProvider(be)) changed |= data.add(key);
                if (!external(be)) continue;
                ports.add(key);
                if (be instanceof EnergyPort || be instanceof EnergyPort.Sided)
                    for (var d : SIDES) LineNetworks.get(level).boundaryChanged(pos.relative(d));
            }
            if (changed) DataNetwork.changed();
        }
        if (level.getGameTime() % FluidNetworks.SOLVE_INTERVAL != 0) return;
        // A transfer can change the world and remove a port during iteration.
        if (ports.isEmpty()) return;
        for (long key : ports.toLongArray()) {
            var pos = BlockPos.of(key);
            var be = level.isLoaded(pos) ? level.getBlockEntity(pos) : null;
            if (!external(be)) {
                ports.remove(key);
                continue;
            }
            if (be instanceof EnergyPort.Sided sided) {
                for (var side : SIDES) {
                    var next = pos.relative(side);
                    if (!level.isLoaded(next)) continue;
                    var state = level.getBlockState(next);
                    if (!state.hasBlockEntity() && !(state.getBlock() instanceof LineBlock)) continue;
                    var port = sided.energyPort(side);
                    if (port != null && port.available() > 0) {
                        var source = EnergyEndpoints.adapt(be, port);
                        if (source == null) continue;
                        if (source.isProducer()) EnergyEndpoints.feedAdjacent(level, pos, source, side);
                        LineNetworks.get(level).pumpSide(pos, port.medium(), side);
                    }
                }
            } else if (be instanceof EnergyPort port && port.available() > 0) {
                var source = EnergyEndpoints.find(level, pos, port.medium());
                if (source != null) {
                    if (source.isProducer()) EnergyEndpoints.feedAdjacent(level, pos, source);
                    LineNetworks.get(level).pump(pos, port.medium());
                }
            }
            if (!(be instanceof FluidEndpoint || be instanceof FluidEndpoint.Sided)) continue;
            for (Direction side : SIDES) {
                var pipe = pos.relative(side);
                if (!level.isLoaded(pipe) || !(level.getBlockState(pipe).getBlock() instanceof PipeBlock)) continue;
                var out = PortViews.fluid(be, side);
                if (out != null && !out.offer().isEmpty()) FluidNetworks.get(level).activate(pipe);
            }
        }
    }
}
