package io.github.muxue1230.mi.plc.codegen;

import io.github.muxue1230.mi.plc.frontend.SourceLanguage;
import io.github.muxue1230.mi.plc.ir.IoCatalog;
import io.github.muxue1230.mi.plc.profile.CpuModel;
import io.github.muxue1230.mi.plc.profile.CpuProfiles;
import io.github.muxue1230.mi.plc.runtime.PlcMachine;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class IndustrialIoTest {
    @Test void stAndCProduceTheSameActuatorFrameOnBothArchitectures() {
        var profiles = CpuProfiles.defaults();
        var expected = Map.of("board.CAP", 3d, "header.REDUCE", 1d, "cold.TARGET", -10d, "coal.UNIT_G", 250d,
                "cargo.SEAL", 1d, "board.PHASE", 2d, "board.RESET", 0d, "coal.TARE", 0d);
        for (var model : CpuModel.values()) {
            for (var lang : List.of(SourceLanguage.ST, SourceLanguage.C)) {
                String source = lang == SourceLanguage.C ? """
                        #include <miplcstd.h>
                        void scan(void) {
                            mi_write_i32("board.cap", 3);
                            mi_write_bool("header.reduce", true);
                            mi_write_i32("cold.target", -10);
                            mi_write_i32("coal.unit_g", 250);
                            mi_write_bool("cargo.seal", true);
                            mi_write_i32("board.phase", 2);
                            mi_write_bool("board.reset", false);
                            mi_write_bool("coal.tare", false);
                        }
                        """ : """
                        board.CAP := 3;
                        header.REDUCE := 1;
                        cold.TARGET := -10;
                        coal.UNIT_G := 250;
                        cargo.SEAL := 1;
                        board.PHASE := 2;
                        board.RESET := 0;
                        coal.TARE := 0;
                        """;
                var program = PlcToolchain.compile(model.hardware, lang, source);
                var plc = new PlcMachine(PlcToolchainTest.boot(model, program.image()), profiles, false);
                var scan = plc.scan(1, Map.of(), profiles, 1_000_000, List.of());
                assertNull(scan.fault());
                assertEquals(expected, scan.outputs(), model + " " + lang);
            }
        }
    }

    @Test void boundedWritesAndCommandsRemainDistinctFromMeasurements() {
        var catalog = IoCatalog.offline();
        for (String pulse : List.of("TARE", "SEAL", "RESET")) {
            assertTrue(catalog.resolve("tag", pulse).write());
            assertFalse(catalog.resolve("tag", pulse).read());
        }
        for (String sensor : List.of("MOVED", "FLOW", "THERMAL_W", "TRIP", "PF", "EVAPORATED", "WEIGHT", "AUTO"))
            assertFalse(catalog.resolve("tag", sensor).write());
        for (String bad : List.of("board.CAP := 9;", "board.DELAY := 4;", "v := coal.TARE;", "pump.THERMAL_W := 1;"))
            assertThrows(IllegalArgumentException.class, () -> PlcToolchain.compile(CpuModel.RISC_2.hardware, SourceLanguage.ST, bad));
    }
}
