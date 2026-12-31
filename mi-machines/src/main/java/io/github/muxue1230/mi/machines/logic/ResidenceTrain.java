package io.github.muxue1230.mi.machines.logic;

import io.github.muxue1230.mi.api.machine.DataPointSink;
import io.github.muxue1230.mi.logistics.fluid.FluidPropertiesManager;
import io.github.muxue1230.mi.process.ProcessRecipe;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;

/**
 * Downstream charge is the normal process batch. These are the metered portions
 * behind it in the same tube. They advance together, never overtake and cannot
 * change product while the previous feed is still in the line.
 */
final class ResidenceTrain {
    static final class Portion {
        final long pressure;
        final @Nullable ProductionLot lot;
        double work;
        Portion(long pressure, @Nullable ProductionLot lot) {
            this.pressure = pressure;
            this.lot = lot;
        }
    }
    private final int stages;
    private final ArrayDeque<Portion> queue = new ArrayDeque<>();
    boolean hold;

    ResidenceTrain(int stages) { this.stages = Math.clamp(stages, 2, 16); }
    int following() { return queue.size(); }
    void clear() { queue.clear(); }
    void admit(long pressure, @Nullable ProductionLot lot) { queue.addLast(new Portion(pressure, lot)); }
    @Nullable Portion promote() { return queue.pollFirst(); }

    boolean space(double leadingWork, int duration) {
        if (hold || queue.size() >= stages - 1) return false;
        double last = queue.isEmpty() ? leadingWork : queue.getLast().work;
        return last + 1e-8 >= duration / (double) stages;
    }

    /** Pressure on an unrelated tank, or on the brine return, cannot qualify the process gas. */
    static long gasPressure(ProcessRecipe recipe, PortSet ports) {
        long minimum = Long.MAX_VALUE;
        for (var input : recipe.fluidInputs()) {
            long need = input.amount();
            for (var port : ports.fluidIn) {
                var f = port.tank().content();
                if (f.isEmpty() || !input.matches(f.fluid()) || !input.accepts(f.temperature(), f.purity())) continue;
                if (FluidPropertiesManager.INSTANCE.get(f.fluid()).gaseous()) minimum = Math.min(minimum, f.pressure());
                need -= f.amount();
                if (need <= 0) break;
            }
        }
        return minimum == Long.MAX_VALUE ? io.github.muxue1230.mi.api.unit.Units.ATMOSPHERE_PA : minimum;
    }

    void advance(double work, double rpm, double power, double wear, int temp, int clean, ProcessRecipe r) {
        for (var p : queue) {
            p.work += work;
            if (p.lot != null) p.lot.observe(work, rpm, power, wear, temp, p.pressure, clean, r.conditions());
        }
    }

    void data(DataPointSink sink, int head) {
        sink.put("flow_stages", stages);
        sink.put("in_flight", head + queue.size());
        sink.put("hold_feed", hold);
    }

    void save(CompoundTag root) {
        var rows = new ListTag();
        for (var portion : queue) {
            var t = new CompoundTag();
            t.putLong("pressure", portion.pressure);
            t.putDouble("work", portion.work);
            if (portion.lot != null) portion.lot.save(t);
            rows.add(t);
        }
        root.put("flow_queue", rows);
        root.putBoolean("hold_feed", hold);
    }

    void load(CompoundTag root, boolean active) {
        hold = root.getBoolean("hold_feed");
        queue.clear();
        if (!active) return;
        var rows = root.getList("flow_queue", Tag.TAG_COMPOUND);
        double previous = Double.POSITIVE_INFINITY;
        for (int i = 0; i < Math.min(stages - 1, rows.size()); i++) {
            var row = rows.getCompound(i);
            var portion = new Portion(row.getLong("pressure"), ProductionLot.load(row));
            double work = row.getDouble("work");
            if (!Double.isFinite(work) || work < 0 || work > previous) break;
            previous = portion.work = work;
            queue.addLast(portion);
        }
    }
}
