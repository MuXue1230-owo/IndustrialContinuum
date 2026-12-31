package io.github.muxue1230.mi.plc.peripheral;

import io.github.muxue1230.mi.plc.bios.BiosDisplay;
import io.github.muxue1230.mi.plc.bus.BoardBridge;

/**
 * Independent scanout head. The SPI registers hold addresses and format only.
 * Pixels always come from the owning board through the slot's IOMMU domain.
 */
public final class SpiVideo {
    public static final int LO = 0x1000, MID = 0x2000, HI = 0x3000, FLIP = 0x4000, STATUS = 0x5000;
    public static final int OFF = 0, MONO = 1, GBR = 2, FAULT = 0x100;
    private int staging, base, mode;
    private boolean fault;

    public int base() { return base; }
    public int mode() { return mode; }
    public boolean fault() { return fault; }
    public int size() { return mode == OFF ? 0 : mode == MONO ? BiosDisplay.BYTES : BiosDisplay.COLOR_BYTES; }

    public int transfer(int frame) {
        int bits = frame & 0xfff;
        switch (frame & ~0xfff) {
            case 0 -> { return bits == 0 ? Spi.VIDEO : -1; }
            case LO -> staging = (staging & ~0xfff) | bits;
            case MID -> staging = (staging & ~0xfff000) | bits << 12;
            case HI -> {
                if (bits > 255) return -1;
                staging = (staging & 0xffffff) | (bits << 24);
            }
            case FLIP -> {
                if (bits > GBR) return -1;
                mode = bits;
                base = staging;
                fault = false;
            }
            case STATUS -> { return bits == 0 ? mode | (fault ? FAULT : 0) : -1; }
            default -> { return -1; }
        }
        return bits;
    }

    /** The consumer owns this raster. Never display the readable prefix of an invalid mapping. */
    public boolean read(BoardBridge bridge, int slot, byte[] raster) {
        if (raster.length != size() || slot < 0 || slot > 1) throw new IllegalArgumentException("Video output");
        if (mode == OFF) return false;
        fault = !bridge.scanout(slot == 0 ? BoardBridge.SPI0 : BoardBridge.SPI1, base, raster);
        return !fault;
    }

    public void reset() {
        mode = staging = base = 0;
        fault = false;
    }

    public int[] save() { return new int[]{staging, base, mode, fault ? 1 : 0}; }

    public void restore(int[] words) {
        reset();
        if (words.length != 4 || words[2] < OFF || words[2] > GBR || (words[3] & ~1) != 0) return;
        staging = words[0];
        base = words[1];
        mode = words[2];
        fault = words[3] != 0;
    }
}
