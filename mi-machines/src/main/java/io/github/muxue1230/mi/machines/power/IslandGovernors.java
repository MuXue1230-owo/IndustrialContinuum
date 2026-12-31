package io.github.muxue1230.mi.machines.power;

import io.github.muxue1230.mi.api.energy.CurrentType;
import io.github.muxue1230.mi.api.unit.FixedMath;
import io.github.muxue1230.mi.energy.PrimaryDroop;
import net.minecraft.server.level.ServerLevel;
import org.jetbrains.annotations.Nullable;

import java.util.IdentityHashMap;
import java.util.List;

/**
 * Per-solve primary control for an isolated, opt-in group of synchronous units.
 * Never reinterpret an external source, inverter, storage discharge or the
 * transfer side of a transformer as another independent prime mover.
 */
final class IslandGovernors {
    private final List<EnergyEndpoint> ports;
    private static final class Machine {
        final PhaseSource.Governor governor;
        long rating, available, output;
        Machine(PhaseSource.Governor governor, long rating) {
            this.governor = governor;
            this.rating = rating;
        }
    }

    private final IdentityHashMap<PhaseSource.Governor, Machine> machines = new IdentityHashMap<>();
    private final Machine[] turbines;
    private final PrimaryDroop.Unit[] units;
    private final double seconds;
    private final long now;
    private long supply;
    private PrimaryDroop.Point last;

    static @Nullable IslandGovernors sample(ServerLevel level, long ticks, List<EnergyEndpoint> sources) {
        IslandGovernors bank = null;
        for (int i = 0; i < sources.size(); i++) {
            var port = sources.get(i);
            if (port.motoringDemand() > 0) return null;
            long available = port.available();
            if (available <= 0) continue;
            if (port.currentType() != CurrentType.AC || !port.gridForming() || EnergyEndpoints.external(port)) return null;
            var phase = port.phaseSource();
            var speed = phase == null ? null : phase.governor();
            if (speed == null || !(speed.droopPercent() > 0) || phase.root() != phase) return null;
            if (bank == null) bank = new IslandGovernors(sources, ticks, level.getGameTime());
            int hz = GridSync.ratedFrequency(level);
            long rating = Math.max(1, Math.round(phase.ratedPower() * bank.seconds));
            var unit = new PrimaryDroop.Unit(rating, available, hz * speed.noLoadRatio(), hz * speed.droopPercent() / 100);
            var machine = bank.machines.computeIfAbsent(speed, g -> new Machine(g, rating));
            machine.available = FixedMath.add(machine.available, available);
            bank.turbines[i] = machine;
            bank.units[i] = unit;
        }
        if (bank != null) {
            bank.apportionPorts();
            bank.publish(bank.point(0));
        }
        return bank;
    }

    private IslandGovernors(List<EnergyEndpoint> ports, long ticks, long now) {
        this.ports = ports;
        this.turbines = new Machine[ports.size()];
        this.units = new PrimaryDroop.Unit[ports.size()];
        this.seconds = ticks / 20.0;
        this.now = now;
    }

    /** Several bus connections on one turbine share the prime mover rating. */
    private void apportionPorts() {
        for (int i = 0; i < units.length; i++) {
            if (units[i] == null) {
                units[i] = new PrimaryDroop.Unit(1, 0, 50, 1);
                continue;
            }
            var machine = turbines[i];
            var original = units[i];
            long room = original.availableJ();
            long portion = Math.min(machine.rating, Math.max(1, FixedMath.mulDiv(machine.rating, room, machine.available)));
            if (portion != original.ratedJ()) {
                units[i] = new PrimaryDroop.Unit(Math.max(1, portion), portion == 0 ? 0 : room,
                        original.noLoadHz(), original.dropHz());
            }
            machine.rating -= portion;
            machine.available -= room;
            supply = FixedMath.add(supply, units[i].capacity());
        }
    }

    long capacity() { return supply; }
    long capacity(int i) { return units[i].capacity(); }

    PrimaryDroop.Point point(long request) {
        if (last == null || last.delivered() != request) last = PrimaryDroop.solve(units, request);
        return last;
    }

    long settle(long request) {
        var point = point(request);
        long paid = 0;
        for (int i = 0; i < ports.size(); i++) {
            long take = point.shares()[i];
            if (take > 0) paid += ports.get(i).extract(take);
        }
        publish(point);
        return paid;
    }

    private void publish(PrimaryDroop.Point point) {
        for (int i = 0; i < turbines.length; i++) {
            if (turbines[i] != null) turbines[i].output += point.shares()[i];
        }
        for (var m : machines.values()) {
            m.governor.dispatched(now, point.frequency(), Math.round(m.output / seconds));
            m.output = 0;
        }
    }
}
