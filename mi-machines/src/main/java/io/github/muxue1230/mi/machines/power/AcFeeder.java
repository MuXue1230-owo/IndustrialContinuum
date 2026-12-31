package io.github.muxue1230.mi.machines.power;

import io.github.muxue1230.mi.api.energy.CurrentType;
import io.github.muxue1230.mi.api.energy.VoltageTier;
import io.github.muxue1230.mi.energy.LineFlow;
import io.github.muxue1230.mi.energy.ThreePhase;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.List;

/** The phase model is engaged by a physical board. Reuses the same branch topology as active power. */
final class AcFeeder {
    private final ServerLevel level;
    private final BlockPos[] pos;
    private final VoltageTier tier;
    private final Long2IntOpenHashMap indices;
    private final FeederBlock.Board[] boards;
    private final double[] squared, peak, pair, smooth;
    private final int[] over;
    private final ThreePhase bus = new ThreePhase();
    private ThreePhase.Reading reading = ThreePhase.Reading.ZERO;
    private double[] ratios = new double[0];
    private static final Direction[] FACES = Direction.values();

    AcFeeder(ServerLevel level, BlockPos[] pos, Long2IntOpenHashMap indices, VoltageTier tier) {
        this.level = level;
        this.pos = pos;
        this.indices = indices;
        this.tier = tier;
        boards = new FeederBlock.Board[pos.length];
        squared = new double[pos.length];
        peak = new double[pos.length];
        pair = new double[pos.length];
        smooth = new double[pos.length];
        over = new int[pos.length];
    }

    void begin(long now) {
        reading = ThreePhase.Reading.ZERO;
        for (int i = 0; i < pos.length; i++) {
            boards[i] = level.getBlockEntity(pos[i].above()) instanceof FeederBlock.Board b && !b.isRemoved() ? b : null;
            if (boards[i] != null) boards[i].sample(reading, now);
        }
    }

    void prepare(int[] sinks, List<EnergyEndpoint> loads) {
        if (ratios.length < sinks.length) ratios = new double[sinks.length];
        for (int i = 0; i < sinks.length; i++) {
            var board = boards[sinks[i]];
            ratios[i] = loads.get(i).reactiveRatio(board != null && board.soft());
        }
    }

    double squared(int node) { return squared[node]; }
    double peak(int node) { return peak[node]; }
    ThreePhase.Reading reading() { return reading; }

    /** Four conductors with two components each. Restore the active-power solve afterwards. */
    void calculate(LineFlow flow, double[] resistance, int[] sources, long[] offers, long supply,
                   int[] sinks, long[] loads, long delivered, double seconds) {
        bus.reset();
        Arrays.fill(squared, 0);
        Arrays.fill(peak, 0);
        for (int i = 0; i < sinks.length; i++) {
            var board = boards[sinks[i]];
            double watts = loads[i] / seconds;
            bus.add(board == null ? 0 : board.phase(), watts, watts * ratios[i]);
        }
        for (var b : boards) if (b != null && b.banks() != 0) bus.add(b.phase(), 0, -compensation(b));
        reading = bus.read(tier.ratedVoltage());
        for (int k = 0; k < 8; k++) {
            flow.reset();
            double total = 0;
            boolean any = false;
            for (int i = 0; i < sinks.length; i++) {
                var b = boards[sinks[i]];
                double share = ThreePhase.component(b == null ? 0 : b.phase(), loads[i], loads[i] * ratios[i], k) / delivered;
                if (share == 0) continue;
                any = true;
                total += share;
                flow.terminal(sinks[i], -share);
            }
            for (int i = 0; i < pos.length; i++) {
                var b = boards[i];
                if (b == null || b.banks() == 0) continue;
                double share = ThreePhase.component(b.phase(), 0, -compensation(b) * seconds, k) / delivered;
                if (share == 0) continue;
                any = true;
                total += share;
                flow.terminal(i, -share);
            }
            if (any) {
                for (int i = 0; i < sources.length; i++) flow.terminal(sources[i], total * offers[i] / supply);
                flow.solve(resistance);
            }
            for (int i = 0; i < pos.length; i++) {
                double q = any ? flow.squared(i) : 0;
                squared[i] += 3 * q;
                if ((k & 1) == 0) pair[i] = q;
                else peak[i] = Math.max(peak[i], 3 * Math.sqrt(pair[i] + q));
            }
        }
        flow.reset();
    }

    private double compensation(FeederBlock.Board b) {
        // Each step is 1/16 of the connected phase rating. A contactor drops out with the load.
        return tier.lineCapacity() * (b.banks() / (b.phase() == 0 ? 16.0 : 48.0));
    }

    /** Locate a real path from the fault to an energised source, ignoring dead-end feeder branches. */
    boolean protect(int[] sources, long[] offers) {
        for (int origin = 0; origin < pos.length; origin++) {
            var board = boards[origin];
            if (board == null) continue;
            // Exposed bus bushings on top of the cabinet. Plain rain does not bridge the insulators.
            boolean wet = level.getFluidState(board.getBlockPos().above()).is(net.minecraft.tags.FluidTags.WATER);
            if (!wet && board.testPulse() == 0) continue;
            var path = new int[pos.length];
            Arrays.fill(path, -1);
            var todo = new ArrayDeque<Integer>();
            path[origin] = origin;
            todo.add(origin);
            int source = -1;
            while (!todo.isEmpty() && source < 0) {
                int i = todo.remove();
                for (int j = 0; j < sources.length; j++) if (i == sources[j] && offers[j] > 0) {
                    source = i;
                    break;
                }
                for (var d : FACES) {
                    int next = indices.get(pos[i].relative(d).asLong());
                    if (next >= 0 && path[next] == -1) {
                        path[next] = i;
                        todo.add(next);
                    }
                }
            }
            if (source < 0) continue;
            int closest = -1, grade = Integer.MAX_VALUE;
            for (int i = source; ; i = path[i]) {
                var state = level.getBlockState(pos[i]);
                if (state.getBlock() instanceof BreakerBlock breaker && breaker.protects(CurrentType.AC)
                        && !state.getValue(BreakerBlock.OPEN)) {
                    int delay = boards[i] == null ? 0 : boards[i].delay();
                    if (delay <= grade) { closest = i; grade = delay; }
                }
                if (i == origin) break;
            }
            if (closest == -1) {
                board.signalTrip(4);
                return wet;
            }
            int cause = wet ? 1 : board.testPulse();
            board.signalTrip(cause);
            if (boards[closest] != null) boards[closest].signalTrip(cause);
            ((BreakerBlock) level.getBlockState(pos[closest]).getBlock()).trip(level, pos[closest]);
            return true;
        }
        return false;
    }

    /** Trip just the branch carrying an excessive phase or neutral current. */
    void settle(double watts, long now) {
        int trip = -1;
        double worst = 1;
        for (int i = 0; i < pos.length; i++) {
            if (boards[i] != null) boards[i].sample(reading, now);
            var state = level.getBlockState(pos[i]);
            if (!(state.getBlock() instanceof BreakerBlock breaker) || !breaker.protects(CurrentType.AC)) continue;
            smooth[i] += .2 * (watts * peak[i] - smooth[i]);
            double ratio = smooth[i] / Math.max(1, breaker.tripPower(state));
            if (ratio <= 1) { over[i] = 0; continue; }
            if (++over[i] <= (boards[i] == null ? 0 : boards[i].delay())) continue;
            if (ratio > worst) { worst = ratio; trip = i; }
        }
        if (trip >= 0) {
            if (boards[trip] != null) boards[trip].signalTrip(3);
            ((BreakerBlock) level.getBlockState(pos[trip]).getBlock()).trip(level, pos[trip]);
        }
    }
}
