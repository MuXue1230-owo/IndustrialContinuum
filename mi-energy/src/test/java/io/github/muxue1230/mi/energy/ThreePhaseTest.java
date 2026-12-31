package io.github.muxue1230.mi.energy;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

final class ThreePhaseTest {
    @Test void balancedLineAndNeutral() {
        var bus = new ThreePhase();
        bus.add(0, 12_000, 0);
        var r = bus.read(400);
        assertEquals(17.320508, r.a(), 1e-5);
        assertEquals(0, r.neutral(), 1e-8);
        assertEquals(1, r.copperFactor(), 1e-8);
        assertEquals(12_000, r.thermalVA(), 1e-6);
        bus.reset();
        bus.add(1, 12_000, 0);
        r = bus.read(400);
        assertEquals(r.a(), r.neutral(), 1e-6);
        assertEquals(6, r.copperFactor(), 1e-6);
        assertEquals(36_000, r.thermalVA(), 1e-6);
        bus.add(2, 12_000, 0);
        bus.add(3, 12_000, 0);
        assertEquals(0, bus.read(400).neutral(), 1e-7);
        assertEquals(0, bus.read(400).imbalance(), 1e-7);
    }

    @Test void shuntVarsCannotSupplyActiveWork() {
        var bus = new ThreePhase();
        bus.add(0, 8_000, 6_000);
        assertEquals(.8, bus.read(400).pf(), 1e-8);
        assertEquals(1.5625, bus.read(400).copperFactor(), 1e-6);
        bus.add(0, 0, -6_000);
        assertEquals(1, bus.read(400).pf(), 1e-8);
        assertEquals(8_000, bus.read(400).p(), 1e-8);
        bus.add(0, 0, -6_000);
        assertEquals(-6000, bus.read(400).q(), 1e-6);
        assertEquals(.8, bus.read(400).pf(), 1e-8);
        assertThrows(IllegalArgumentException.class, () -> bus.add(4, 1, 0));
        assertThrows(IllegalArgumentException.class, () -> bus.add(1, Double.NaN, 0));
    }
}
