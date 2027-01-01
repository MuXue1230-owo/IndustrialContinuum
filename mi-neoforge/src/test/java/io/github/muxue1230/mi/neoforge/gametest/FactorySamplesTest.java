package io.github.muxue1230.mi.neoforge.gametest;

import io.github.muxue1230.mi.machines.control.plc.PlcScans;
import io.github.muxue1230.mi.plc.runtime.ScanBatch;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class FactorySamplesTest {
    private static final PlcScans.Sample SCAN = new PlcScans.Sample(2,
            new ScanBatch.Timing(3, 14, 15, 16, 17), 4, 5, 7, 9, 10, 11, false, 12);

    @Test void idleMatchesFullStorageIncludingUnwrittenCounters(@TempDir Path dir) throws IOException {
        var idle = FactorySamples.idle(128);
        var full = new FactorySamples("idle", 128);
        for (int i = 1; i <= 100; i++) {
            for (var samples : new FactorySamples[]{idle, full})
                samples.record(i, i * 1_000_000L, 4_000_000_000L + i, 1_800_000_000_000L + i, null);
        }
        assertEquals(100, idle.count());
        assertEquals(50.5, idle.mspt());
        assertEquals(50, idle.ticksOver(50_000_000));
        assertEquals(full.report(), idle.report());
        assertTrue(idle.report().contains("p95=95.000000 p99=99.000000 max=100.000000"));
        full.write(dir);
        var file = dir.resolve("idle.csv");
        var expected = Files.readString(file);
        idle.write(dir);
        assertEquals(expected, Files.readString(file));
        assertEquals("100000000,0,0,0,0,4000000100,0,0,0,0,0,0,100,0,0,0,0,1800000000100",
                Files.readAllLines(file).getLast());
    }

    @Test void baselineRejectsUnexpectedWorkAndGaps() {
        var idle = FactorySamples.idle(2);
        assertThrows(IllegalStateException.class, () -> idle.record(12, 100, 0, 1, SCAN));
        assertEquals(0, idle.count());
        idle.record(12, 100, 0, 1, null);
        assertThrows(IllegalStateException.class, () -> idle.record(14, 100, 0, 2, null));
        assertEquals(1, idle.count());
    }

    @Test void productionStillCapturesAllEighteenFields(@TempDir Path dir) throws IOException {
        var active = new FactorySamples("factory", 1);
        active.record(13, 1, 6, 18, SCAN);
        assertEquals(7, active.jobs());
        assertEquals(11, active.faults());
        assertEquals(12, active.cycles());
        assertTrue(active.report().contains("queue_peak=9 timeouts=10 faults=11"));
        active.write(dir);
        assertEquals("1,2,3,4,5,6,7,7,9,10,11,12,13,14,15,16,17,18",
                Files.readAllLines(dir.resolve("factory.csv")).getLast());
    }
}
