package io.github.muxue1230.mi.machines.effect;

import io.github.muxue1230.mi.api.MiConstants;
import io.github.muxue1230.mi.api.multiblock.StructureContext;
import io.github.muxue1230.mi.core.config.MiClientConfig;
import io.github.muxue1230.mi.machines.MiFluids;
import io.github.muxue1230.mi.multiblock.block.CasingBlock;
import io.github.muxue1230.mi.multiblock.block.MiBlockStateProperties;
import io.github.muxue1230.mi.multiblock.world.StructureWorlds;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.Fluid;

/** Classifying a plume has no effect on condensation, pollution or accepted fluid types. */
public final class SteamPlume {
    private static final TagKey<Fluid> LIVE = TagKey.create(Registries.FLUID, MiConstants.id("condensing_steam"));
    private static final TagKey<Fluid> COMMON = TagKey.create(Registries.FLUID, ResourceLocation.fromNamespaceAndPath("c", "steam"));

    static final int VENT = 207;
    private static final Direction[] FACES = {
            Direction.UP, Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST, Direction.DOWN
    };

    private SteamPlume() {}

    /** No extra block entity or saved state. Only actual safety-valve releases send a block event. */
    public static final class Valve extends CasingBlock {
        public Valve(Properties properties) { super(properties); }

        @Override protected boolean triggerEvent(BlockState state, Level level, BlockPos pos, int id, int param) {
            if (id == VENT) return event(state, level, pos, param);
            return super.triggerEvent(state, level, pos, id, param);
        }
    }

    static boolean event(BlockState state, Level level, BlockPos pos, int param) {
        if (!state.getValue(MiBlockStateProperties.FORMED)) return false;
        if (level.isClientSide) jet(level, pos, Direction.from3DDataValue(param & 7), (param >> 3) & 3);
        return true;
    }

    /** A transient outlet for a relief device, independent of the pollution accounting position. */
    public static final class Outlet {
        private long next;
        private BlockPos valve;
        private Direction face;

        public void release(StructureContext ctx, Fluid fluid, long amount, boolean shellValve) {
            var level = ctx.level();
            if (amount <= 0 || level.getGameTime() < next || !steam(fluid)) return;
            next = level.getGameTime() + 5;
            var pos = ctx.controllerPos();
            Direction dir;
            if (shellValve) {
                if (!open(level)) findValve(level, pos);
                if (valve == null) return;
                pos = valve;
                dir = face;
            } else {
                var state = level.getBlockState(pos);
                if (!(state.getBlock() instanceof MachineControllerBlock)) return;
                dir = state.getValue(BlockStateProperties.HORIZONTAL_FACING);
                if (!clear(level, pos.relative(dir))) return;
            }
            int size = amount >= 500 ? 3 : amount >= 100 ? 2 : 1;
            level.blockEvent(pos, level.getBlockState(pos).getBlock(), VENT, dir.get3DDataValue() | (size << 3));
        }

        public void reset() { valve = null; next = 0; }

        private boolean open(ServerLevel level) {
            return valve != null && level.isLoaded(valve) && level.getBlockState(valve).getBlock() instanceof Valve
                    && clear(level, valve.relative(face));
        }

        private static boolean clear(ServerLevel level, BlockPos pos) {
            return level.isLoaded(pos) && level.getBlockState(pos).isAir();
        }

        private void findValve(ServerLevel level, BlockPos controller) {
            valve = null;
            var world = StructureWorlds.getIfPresent(level);
            var tank = world == null ? null : world.structureAt(controller);
            if (tank == null) return;
            for (long key : tank.members().keySet()) {
                var at = BlockPos.of(key);
                if (!level.isLoaded(at) || !(level.getBlockState(at).getBlock() instanceof Valve)) continue;
                for (var dir : FACES) {
                    var outside = at.relative(dir);
                    if (tank.members().containsKey(outside.asLong()) || !clear(level, outside)) continue;
                    valve = at;
                    face = dir;
                    return;
                }
            }
        }
    }

    public static boolean steam(Fluid fluid) {
        var state = fluid.defaultFluidState();
        return fluid == MiFluids.EXHAUST_STEAM.get() || state.is(LIVE) || state.is(COMMON);
    }

    public static boolean smoky(Fluid fluid) {
        return fluid == MiFluids.FLUE_GAS.get() || fluid == MiFluids.COKE_OVEN_GAS.get()
                || fluid == MiFluids.BLAST_FURNACE_GAS.get();
    }

    /** Steam leaving an open face. The jet expands as it clears the valve. */
    public static void jet(Level level, BlockPos pos, Direction out, int strength) {
        var r = level.random;
        for (int i = 0; i < MiClientConfig.effectPasses(2 + strength); i++) {
            double v = .05 + strength * .027 + r.nextDouble() * .035;
            double x = pos.getX() + .5 + out.getStepX() * .61;
            double y = pos.getY() + .5 + out.getStepY() * .61;
            double z = pos.getZ() + .5 + out.getStepZ() * .61;
            level.addParticle(ParticleTypes.CLOUD, x + r.nextGaussian() * .04, y, z + r.nextGaussian() * .04,
                    out.getStepX() * v + r.nextGaussian() * .022, out.getStepY() * v + .016,
                    out.getStepZ() * v + r.nextGaussian() * .022);
        }
    }
}
