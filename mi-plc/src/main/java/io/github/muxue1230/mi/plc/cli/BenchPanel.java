package io.github.muxue1230.mi.plc.cli;

import io.github.muxue1230.mi.plc.bios.Bios;
import io.github.muxue1230.mi.plc.bios.BiosDisplay;
import io.github.muxue1230.mi.plc.bios.BoardBios;

import java.util.List;

/** A physical onboard panel runs the selected video ROM against the guest's real SRAM. */
final class BenchPanel {
    private BiosDisplay display;
    private Bios board;
    private long next;

    void reset() {
        display = null;
        board = null;
        next = 0;
    }

    void disconnect() {
        if (display != null) {
            try {
                display.present(board, BiosDisplay.Pins.OFF, List.of());
            } catch (RuntimeException invalid) {
                throw new IllegalArgumentException("Onboard panel: " + invalid.getMessage(), invalid);
            }
        }
        reset();
    }

    boolean due(long tick) { return tick >= next; }

    void present(Bios bios, BoardBios.Result startup, long tick, List<Bios.Event> events) {
        try {
            if (board != bios) {
                board = bios;
                display = new BiosDisplay(bios.cpu().boot().hardware(), bios, startup);
            }
            display.present(bios, BiosDisplay.Pins.ON, events);
            next = tick + 4;
        } catch (RuntimeException invalid) {
            throw new IllegalArgumentException("Onboard panel: " + invalid.getMessage(), invalid);
        }
    }

    int read(String key) {
        var plane = display == null ? null : display.plane();
        return switch (key) {
            case "@PANEL_BYTES" -> plane == null ? 0 : plane.bytes();
            case "@PANEL_LOW" -> plane == null ? 0 : plane.low();
            case "@PANEL_LOW_BYTES" -> plane == null ? 0 : plane.lowBytes();
            case "@PANEL_HIGH" -> plane == null ? 0 : plane.high();
            case "@PANEL_HIGH_BYTES" -> plane == null ? 0 : plane.highBytes();
            case "@PANEL_DIRECT" -> display != null && display.direct() ? 1 : 0;
            case "@PANEL_FIRST", "@PANEL_LAST" -> plane == null || !display.active() ? 0
                    : BenchMonitor.pixel(display.pixels(), key.equals("@PANEL_LAST"));
            default -> throw new IllegalArgumentException("Unknown onboard panel probe " + key);
        };
    }
}
