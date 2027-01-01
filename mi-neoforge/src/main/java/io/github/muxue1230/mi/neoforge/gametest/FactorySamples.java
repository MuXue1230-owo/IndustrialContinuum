package io.github.muxue1230.mi.neoforge.gametest;

import com.sun.management.ThreadMXBean;
import io.github.muxue1230.mi.machines.control.plc.PlcScans;
import net.minecraft.server.MinecraftServer;

import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Locale;
import java.util.stream.LongStream;

/** No file writes on the measured tick path. Use the server's last complete tick, never the smoothed TPS. */
final class FactorySamples {
    private static final String[] COLUMNS = {"tick_ns", "pre_ns", "execute_sum_ns", "post_ns", "wait_ns",
            "jvm_allocated_bytes", "jobs", "worker_jobs", "queued", "timeouts", "faults", "cycles", "server_tick",
            "dispatch_max_ns", "execute_max_ns", "not_started", "running", "recorded_at_ms"};
    private static final int TICK_NS = 0, ALLOCATED = 5, SERVER_TICK = 12, RECORDED_AT = 17;
    private static final ThreadMXBean THREADS = ManagementFactory.getPlatformMXBean(ThreadMXBean.class);
    private final String phase;
    private final long[][] rows;
    private int count;
    private long previous;
    private int previousTick = -1;

    FactorySamples(String phase, int length) {
        this(phase, length, true);
    }

    static FactorySamples idle(int length) {
        return new FactorySamples("idle", length, false);
    }

    private FactorySamples(String phase, int length, boolean withPlc) {
        this.phase = phase;
        // The empty baseline has no PLC observer. Its 14 zero columns would pin
        // 112 MB for the entire million-tick comparison, including production.
        rows = new long[COLUMNS.length][];
        for (int i = 0; i < rows.length; i++) {
            if (withPlc || i == TICK_NS || i == ALLOCATED || i == SERVER_TICK || i == RECORDED_AT)
                rows[i] = new long[length];
        }
    }

    void begin() {
        if (THREADS == null || !THREADS.isThreadAllocatedMemorySupported() || !THREADS.isThreadAllocatedMemoryEnabled())
            throw new IllegalStateException("JVM allocation counters unavailable");
        previous = THREADS.getTotalThreadAllocatedBytes();
    }

    void record(MinecraftServer server, PlcScans.Sample sample) {
        int current = server.getTickCount();
        long[] times = server.getTickTimesNanos();
        long bytes = THREADS.getTotalThreadAllocatedBytes();
        record(current, times[current % times.length], bytes - previous, System.currentTimeMillis(), sample);
        previous = bytes;
    }

    void record(int current, long ns, long allocated, long recordedAt, PlcScans.Sample sample) {
        if (previousTick != -1 && previousTick + 1 != current) throw new IllegalStateException("Missing server ticks");
        if (ns <= 0) throw new IllegalStateException("Invalid server time");
        if (sample != null && rows[1] == null) throw new IllegalStateException("Unexpected PLC sample in idle baseline");
        previousTick = current;
        rows[TICK_NS][count] = ns;
        rows[ALLOCATED][count] = allocated;
        rows[SERVER_TICK][count] = current;
        rows[RECORDED_AT][count] = recordedAt;
        if (sample != null) {
            rows[1][count] = sample.preNanos();
            rows[2][count] = sample.executionNanos();
            rows[3][count] = sample.postNanos();
            rows[4][count] = sample.waitNanos();
            rows[6][count] = sample.jobs();
            rows[7][count] = sample.direct() ? 0 : sample.jobs();
            rows[8][count] = sample.queued();
            rows[9][count] = sample.timeouts();
            rows[10][count] = sample.failed();
            rows[11][count] = sample.cycles();
            var timing = sample.timing();
            rows[13][count] = timing.maxDispatchNanos();
            rows[14][count] = timing.maxExecutionNanos();
            rows[15][count] = timing.notStarted();
            rows[16][count] = timing.running();
        }
        count++;
    }

    int count() { return count; }
    private LongStream values(int column) {
        return rows[column] == null ? LongStream.empty() : Arrays.stream(rows[column], 0, count);
    }
    private long total(int column) { return values(column).sum(); }
    long faults() { return total(10); }
    long jobs() { return total(6); }
    long cycles() { return total(11); }
    double mspt() { return total(TICK_NS) / (1e6 * count); }
    long ticksOver(long nanos) { return values(TICK_NS).filter(t -> t > nanos).count(); }

    private String stats(int column, double scale) {
        long p95 = 0, p99 = 0, max = 0;
        if (rows[column] != null) {
            long[] data = Arrays.copyOf(rows[column], count);
            Arrays.sort(data);
            p95 = data[Math.ceilDiv(95 * count, 100) - 1];
            p99 = data[Math.ceilDiv(99 * count, 100) - 1];
            max = data[count - 1];
        }
        return String.format(Locale.ROOT, "%s mean=%.6f p95=%.6f p99=%.6f max=%.6f",
                COLUMNS[column].replace("_ns", "_ms"), total(column) / scale / count,
                p95 / scale, p99 / scale, max / scale);
    }

    String report() {
        if (count == 0) return phase + " samples=0";
        var result = new StringBuilder(phase + " samples=" + count + " jobs=" + jobs() + " worker_jobs=" + total(7)
                + " queue_peak=" + values(8).max().orElse(0)
                + " timeouts=" + total(9) + " faults=" + faults() + " cycles=" + cycles()
                + " not_started=" + total(15) + " running=" + total(16));
        for (int i = 0; i <= 5; i++) result.append('\n').append(stats(i, i == 5 ? 1 : 1e6));
        result.append('\n').append(stats(13, 1e6)).append('\n').append(stats(14, 1e6));
        return result.toString();
    }

    void write(Path dir) throws IOException {
        try (var out = Files.newBufferedWriter(dir.resolve(phase + ".csv"))) {
            out.write(String.join(",", COLUMNS));
            out.newLine();
            var buffer = new StringBuilder(144);
            for (int i = 0; i < count; i++) {
                buffer.setLength(0);
                for (long[] column : rows) {
                    if (!buffer.isEmpty()) buffer.append(',');
                    buffer.append(column == null ? 0 : column[i]);
                }
                buffer.append('\n');
                out.write(buffer.toString());
            }
        }
    }
}
