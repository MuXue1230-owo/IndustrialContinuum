package io.github.muxue1230.mi.plc.cli;

import io.github.muxue1230.mi.plc.bios.Bios;
import io.github.muxue1230.mi.plc.bios.BiosDisplay;
import io.github.muxue1230.mi.plc.peripheral.SpiVideo;

/** Optional raster sink. This uses the guest's DMA mappings and the same cadence as an attached panel. */
final class BenchMonitor {
    private static final byte[] DARK = {};
    private byte[] raster = DARK;
    private long next;
    private int base, mode;

    void clear() {
        raster = DARK;
        base = mode = 0;
        next = 0;
    }

    void sample(SpiVideo video, Bios bios, int slot, long tick) {
        if (tick < next && base == video.base() && mode == video.mode()) return;
        base = video.base();
        mode = video.mode();
        next = tick + 4;
        if (raster.length != video.size()) raster = new byte[video.size()];
        if (raster.length > 0) video.read(bios.cpu().bus().bridge(), slot, raster);
    }

    int read(SpiVideo video, String field) {
        return switch (field) {
            case "VMODE" -> video.mode();
            case "VBASE" -> video.base();
            case "VFAULT" -> video.fault() ? 1 : 0;
            case "VFIRST" -> pixel(raster, false);
            case "VLAST" -> pixel(raster, true);
            default -> throw new IllegalArgumentException("Unknown video probe " + field);
        };
    }

    static int pixel(byte[] raster, boolean last) {
        if (raster.length == 0) return 0;
        if (raster.length == BiosDisplay.BYTES)
            return last ? (raster[raster.length - 1] >>> 7) & 1 : raster[0] & 1;
        int i = last ? raster.length - 3 : 0;
        return (raster[i + 2] & 255) << 16 | (raster[i] & 255) << 8 | (raster[i + 1] & 255);
    }
}
