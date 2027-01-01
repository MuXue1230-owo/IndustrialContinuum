package io.github.muxue1230.mi.multiblock.world;

import org.junit.jupiter.api.Test;

import static io.github.muxue1230.mi.multiblock.world.StructureWorld.dueTime;
import static org.junit.jupiter.api.Assertions.assertEquals;

class StructureScheduleTest {
    @Test void aDelayedMachineServicesItsMissedTurnExactlyOnce() {
        assertEquals(20, dueTime(19, 0, 10, 20, 20, false));
        assertEquals(30, dueTime(31, 0, 10, 20, 29, false));
        assertEquals(30, dueTime(32, 0, 10, 30, 31, false));
        assertEquals(40, dueTime(40, 0, 10, 30, 39, false));
        assertEquals(60, dueTime(63, 0, 10, 40, 47, false));
    }

    @Test void idleAndSuspendedTimeCannotBecomeAnExtraTurn() {
        assertEquals(20, dueTime(111, 0, 10, 20, 109, true));
        assertEquals(120, dueTime(121, 0, 10, 20, 119, true));
        assertEquals(20, dueTime(112, 0, 10, 20, 111, false));
        assertEquals(194, dueTime(195, 0, 10, 194, 194, false));
        assertEquals(200, dueTime(200, 0, 10, 194, 199, false));
    }

    @Test void aRepeatedOneTickDeferralCostsNoWholeBatchAcrossAllPhases() {
        for (int interval : new int[]{2, 4, 10, 20}) {
            for (int id = 0; id < interval; id++) {
                long last = 0, visited = 0, processed = 0;
                for (int t = 1; t <= 2401; t++) {
                    if ((t + id) % interval == 0) continue;
                    long due = dueTime(t, id, interval, last, visited, false);
                    visited = t;
                    processed += Math.min(interval, due - last);
                    last = due;
                }
                assertEquals(2400 - id, processed);
            }
        }
    }
}
