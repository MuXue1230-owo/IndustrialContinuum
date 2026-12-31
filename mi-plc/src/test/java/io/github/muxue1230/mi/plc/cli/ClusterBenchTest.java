package io.github.muxue1230.mi.plc.cli;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.*;

class ClusterBenchTest {
    @TempDir Path dir;

    private String run(int expected, String... args) {
        var bytes = new ByteArrayOutputStream();
        var out = new PrintStream(bytes, true, UTF_8);
        assertEquals(expected, PlcCli.run(args, out, out), () -> bytes.toString(UTF_8));
        return bytes.toString(UTF_8);
    }

    private Path file(String name, String contents) throws IOException {
        return Files.writeString(dir.resolve(name), contents);
    }

    private String cluster(int expected, String source) throws IOException {
        return run(expected, "cluster", file("rack.micluster", source).toString());
    }

    @Test void realBoardsHandoffWithLatencyLossPowerAndCableFaults() throws IOException {
        var messages = run(0, "cluster", "examples/network.micluster");
        assertTrue(messages.contains("scans=47 assertions=28"), messages);
        assertTrue(messages.contains("west.@X0_RECEIVED=6"));
        assertTrue(messages.contains("east.@X0_RECEIVED=4"));
        for (var file : List.of("boot-loader.c", "boot-exchange.c"))
            Files.copy(Path.of("examples", file), dir.resolve(file));
        String example = Files.readString(Path.of("examples/network.micluster"));
        String reverse = example.replace("station west risc_2 boot-loader.c\nstation east cisc_3 boot-loader.c",
                "station east cisc_3 boot-loader.c\nstation west risc_2 boot-loader.c");
        assertEquals(messages.lines().sorted().toList(), cluster(0, reverse).lines().sorted().toList());
        String separated = example.substring(0, example.indexOf("link 1"))
                .replace("fast-nic bus", "fast-nic north");
        assertTrue(cluster(0, separated + "expect 16 *.@HOLD 22\nexpect 16 *.@X0_RECEIVED 0").contains("scans=0"));
    }

    @Test void inFlightPacketCannotSurviveAnOutage() throws IOException {
        for (var name : List.of("boot-loader.c", "boot-exchange.c"))
            Files.copy(Path.of("examples", name), dir.resolve(name));
        var plan = """
                ticks 38
                station low risc_2 boot-loader.c
                station high cisc_3 boot-loader.c
                card low.X1 adc=0
                card high.X1 adc=15
                card *.X0 nic
                bios * boot-exchange.c
                link 1 low.X0 delay=6
                expect 6 low.@X0_SENT 2
                link 8 high.X0 down
                link 9 high.X0 up
                expect 9 low.@X0_LOST 1
                expect 35 high.@X0_RECEIVED 0
                expect 35 high.@HOLD 23
                expect 35 low.reply 4095
                """;
        cluster(0, plan);
        cluster(0, plan.replace("link 8 high.X0 down", "power 8 high off")
                .replace("link 9 high.X0 up", "power 9 high on")
                .replace("expect 35 high.@HOLD 23", "expect 38 high.@HOLD 23"));
    }

    @Test void addressReuseAndDuplicateEndpointsNeverRedirectQueuedFrames() throws IOException {
        Files.copy(Path.of("examples/boot-loader.c"), dir.resolve("boot-loader.c"));
        String bios = Files.readString(Path.of("examples/boot-exchange.c"));
        file("exchange.c", bios);
        file("rebind.c", bios.replace("    for (int i =", """
                    mi_bios_spi(0, MI_NIC_ADDRESS | 7);
                    mi_bios_spi(0, MI_NIC_ADDRESS | 2);
                """ + "    for (int i ="));
        var plan = """
                ticks 36
                station a risc_2 boot-loader.c
                station b cisc_3 boot-loader.c
                card a.X1 adc=0
                card b.X1 adc=15
                card *.X0 nic
                bios a exchange.c
                bios b rebind.c
                link 1 a.X0 delay=8
                """;
        cluster(0, plan + """
                expect 6 a.@X0_SENT 2
                expect 35 a.@X0_LOST 1
                expect 35 b.@X0_RECEIVED 0
                expect 35 b.@HOLD 23
                """);
        cluster(0, plan.replace("card *.X0", "station c risc_2 boot-loader.c\ncard c.X1 adc=14\n"
                + "bios c exchange.c\ncard *.X0") + "expect 6 a.@X0_SENT 0\nexpect 8 a.@HOLD 22");
    }

    @Test void sixtyFourStationsShareAddressesOnlyOnDistinctSegments() throws IOException {
        for (var name : List.of("boot-loader.c", "boot-exchange.c"))
            Files.copy(Path.of("examples", name), dir.resolve(name));
        var plan = new StringBuilder("ticks 15\n");
        for (int i = 0; i < 64; i++) {
            int signal = (i % 2) * 8 + (i / 2) % 8;
            plan.append("station s").append(i).append(i % 2 == 0 ? " risc_2" : " cisc_3").append(" boot-loader.c\n")
                    .append("card s").append(i).append(".X0 nic pair").append(i / 2).append('\n')
                    .append("card s").append(i).append(".X1 adc=").append(signal).append('\n')
                    .append("expect 15 s").append(i).append(".reply ").append((signal ^ 8) * 273).append('\n');
        }
        plan.append("bios * boot-exchange.c\nexpect 15 *.@READY 1\nexpect 15 *.@X0_RECEIVED 2\n");
        assertTrue(cluster(0, plan.toString()).contains("assertions=192"));
    }

    @Test void connectingAStockPanelReallyWritesGuestRamAndMayClobberAnOverlappingPageTable() throws IOException {
        Files.copy(Path.of("examples/boot-loader.c"), dir.resolve("main.c"));
        var source = Files.readString(Path.of("examples/video.c"));
        file("north.c", source);
        file("overlap.c", source.replace("#define TABLE 0x11000", "#define TABLE 0x9200"));
        var plan = file("hotplug.micluster", """
                ticks 42
                station good risc_3 main.c
                station bad risc_3 main.c
                bios good north.c
                bios bad overlap.c
                card *.X0 video
                card *.X1 video
                expect 18 *.@X0_VFIRST 65280
                expect 18 *.@PANEL_BYTES 0
                panel 21 * on
                expect 26 *.@PANEL_BYTES 28800
                expect 26 bad.@X0_VFAULT 1
                expect 26 bad.@X0_VFIRST 0
                expect 26 good.@X0_VFAULT 0
                expect 26 good.@X0_VLAST 16711680
                expect 26 *.@X1_VLAST 1
                panel 28 * off
                expect 30 *.@PANEL_BYTES 0
                power 31 bad off
                power 32 bad on
                expect 42 good.@X0_VFIRST 65280
                expect 42 bad.@PANEL_BYTES 0
                """);
        assertTrue(run(0, "cluster", plan.toString(), "--ram", "1048576").contains("assertions=16"));
    }

    @Test void videoResetsOnlyWithItsOwnStationPower() throws IOException {
        for (var name : List.of("boot-loader.c", "video.c"))
            Files.copy(Path.of("examples", name), dir.resolve(name));
        var plan = file("video.micluster", """
                ticks 60
                station n1 risc_3 boot-loader.c
                station n2 cisc_3 boot-loader.c
                bios * video.c
                card *.X0 video
                card *.X1 video
                expect 18 *.@PANEL_BYTES 28800
                expect 18 *.@X0_VMODE 2
                expect 18 *.@X0_VFIRST 65280
                expect 18 *.@X1_VLAST 1
                power 20 n1 off
                expect 21 n1.@PANEL_BYTES 0
                expect 21 n1.@X0_VFIRST 0
                expect 21 n2.@X0_VLAST 16711680
                power 22 n1 on
                expect 60 *.@PANEL_BYTES 28800
                expect 60 *.@X0_VLAST 16711680
                expect 60 *.@X1_VMODE 1
                expect 60 *.@BOOTING 1
                expect 60 *.@SCANS 0
                """);
        assertTrue(run(0, "cluster", plan.toString(), "--ram", "1048576", "--panel").contains("assertions=21"));
    }

    @Test void pinChangesAndMailboxReceiptsAgreeWithTheSingleBoardRunner() throws IOException {
        var program = file("pin.st", """
                SCAN 1
                v := CALL("mi:spi", SLOT := 0, FRAME := 4096);
                p := CALL("mi:spi", SLOT := 0, FRAME := 8196);
                d := CALL("mi:spi", SLOT := 0, FRAME := 14335);
                """);
        run(0, "test", program.toString(), "--cpu", "risc_2,cisc_3", "--x0", "adc=5", "--scans", "4",
                "--expect", "v.RX=1365", "--expect", "v.CLOCKS=64", "--expect", "@X0_DUTY=2047",
                "--expect", "@X0_PERIOD=4", "--expect", "@FAILED=0");
        var plan = """
                ticks 8
                station cell[1..64] risc_2 pin.st
                card cell*.X0 adc=5
                pin 5 cell*.X0 12
                expect 4 *.v.RX 1365
                expect 4 *.@X0_PWM 0
                expect 6 *.v.RX 3276
                expect 6 *.@X0_PWM 15
                expect 7 *.@REPLIES 1
                expect 8 *.@CALLS 6
                expect 8 *.@REPLIES 0
                expect 8 *.@X0_FRAMES 6
                """;
        assertTrue(cluster(0, plan).contains("scans=512 assertions=512"));
        var missing = plan.substring(0, plan.indexOf("card ")).replace("[1..64]", "")
                + "expect 4 cell.@FAILED 3\nexpect 4 cell.v.OK 0\n";
        cluster(0, missing);
        file("world.st", "SCAN 1\ns := CALL(\"mi:plc_status\", DEVICE := \"line\");");
        assertTrue(cluster(2, "ticks 4\nstation pump risc_3 world.st\ncard pump.X0 nic\nwatch 2 pump.s.OK")
                .contains("requires a world device"));
    }

    @Test void coldPowerKeepsOnlyCommittedFramAndSealedMedia() throws IOException {
        file("count.st", """
                SCAN 1
                VAR RETAIN n : INT := 5; END_VAR
                VAR k : INT; END_VAR
                n := n + 1;
                k := k + 1;
                """);
        Files.copy(Path.of("examples/media.c"), dir.resolve("media.c"));
        cluster(0, """
                ticks 22
                station disk cisc_3 count.st
                station spare risc_3 count.st
                card disk.X0 media
                bios disk media.c
                expect 5 disk.@BOARD_TICKS 5
                expect 5 disk.@X0_FRAMES 262
                expect 8 disk.n 8
                power 9 * off
                expect 10 *.@POWER 0
                power 13 * on
                expect 17 disk.@X0_FRAMES 329
                expect 17 disk.@BOARD_TICKS 3
                expect 18 disk.k 3
                expect 18 disk.n 11
                expect 18 spare.k 6
                expect 18 spare.n 19
                """);
    }

    @Test void rackRejectsBadCardsUnobservablePinsAndConflictingEventsBeforeScanning() throws IOException {
        file("counter.st", "n := n + 1;");
        var base = "ticks 8\nstation p risc_2 counter.st\ncard p.X0 nic plant\nwatch 4 p.n\n";
        for (String row : List.of("card p.X0 media", "card p.X2 nic", "card p.X1 media zone", "bios p ../outside.c",
                "card p.X1 unknown", "link 3 p.X0 delay=0", "link 1 p.X1 up", "link 2 p.X0 down\nlink 2 p.X0 up",
                "pin 2 p.X0 4", "watch 3 p.@X0_ADC", "expect 2 p.@X1_LINK 1", "power 3 p zero",
                "power 7 p on\npower 7 p off", "watch 4 p.@UNDEFINED"))
            assertTrue(cluster(1, base + row).contains("rack.micluster:"), row);
    }

    @Test void shippedExampleRunsInBothOrdersAndAsActualRomMedia() throws IOException {
        Path rack = Path.of("examples", "rack.micluster");
        var plan = Files.readString(rack);
        var message = run(0, "cluster", rack.toString());
        assertTrue(message.contains("stations=64 images=4 wires=63 ticks=16 scans=268 assertions=192"), message);
        assertTrue(message.contains("tick=5 scan=5 relay.out:drain.RUN=1"), message);
        StringBuilder declarations = new StringBuilder();
        for (var row : plan.lines().filter(l -> l.startsWith("station ")).toList()) {
            var parts = row.split(" ");
            var src = rack.resolveSibling(parts[3]);
            String binary = parts[1].replace('[', '_').replace(']', '_').replace('.', '_') + ".mirm";
            run(0, "build", src.toString(), "--cpu", parts[2], "-o", dir.resolve(binary).toString());
            declarations.insert(0, row.replace(parts[3], binary) + "\n");
            plan = plan.replace(row, "");
        }
        assertEquals(message, cluster(0, declarations + plan));
    }

    @Test void modulesLinkToBothAssemblyAndCEntriesWithoutLosingIo() throws IOException {
        var tag = "#!MI-PLC 2\n#@bind drain : pump\n#@output 0 drain.RUN BOOL\n";
        var asm = file("main.mrasm", tag + ".global main\nmain:\nBL enabled\nMOV R1, #59392\nSTR R0, [R1]\nHLT\n");
        var cisc = file("main.mcasm", tag + ".global main\nmain:\nCALL enabled\nMOV [59392], AX\nHLT\n");
        var riscModule = file("state.mrasm", ".global enabled\nenabled:\nPUSH {LR}\nMOV R0, #1\nPOP {PC}\n");
        var ciscModule = file("state.mcasm", ".global enabled\nenabled:\nMOV AX, 1\nMOV DX, 0\nRET\n");
        file("probe.c", "extern int enabled(void);\nint x;\nvoid scan(void) { x = enabled(); }");
        run(0, "test", asm.toString(), "--module", riscModule.toString(), "--expect", "drain.RUN=1");
        run(0, "test", cisc.toString(), "--module", ciscModule.toString(), "--expect", "drain.RUN=1");
        run(1, "build", cisc.toString(), "--module", riscModule.toString());
        var plan = """
                ticks 4
                station east risc_2 main.mrasm
                station west cisc_2 main.mcasm
                station meter cisc_2 probe.c
                module west state.mcasm
                module east state.mrasm
                module meter state.mcasm
                expect 4 east.out:drain.RUN 1
                expect 4 west.out:drain.RUN 1
                expect 4 meter.x 1
                """;
        assertTrue(cluster(0, plan).contains("assertions=3"));
        assertTrue(cluster(1, plan + "module west state.mcasm").contains("Duplicate"));
        assertTrue(cluster(1, plan + "module west ../outside.mcasm").contains("path"));
    }

    @Test void stationRamIsPrivateAndUtf8ChecksAreExact() throws IOException {
        var source = file("泵 组.st", """
                #!MI-PLC 2
                #@bind rig : mi:mining_rig
                VAR tag : STRING[8]; n : INT; END_VAR
                IF rig.FLOODED <> 0 THEN n := n + 1; END_IF
                tag := 'A-泵';
                """);
        var plan = """
                station pump[1..2] risc_3 泵 组.st
                ticks 8
                input 1 pump1.rig.FLOODED 1
                input 1 pump2.rig.FLOODED 0
                input 5 pump1.rig.FLOODED off
                expect 4 pump1.n 1
                expect 8 pump1.n 1
                expect 8 pump1.in:rig.FLOODED off
                expect 8 pump2.in:rig.FLOODED 0
                expect 8 pump2.n 0
                expect-text 8 pump*.tag 'A-泵'
                watch 8 pump*.tag
                """;
        String result = cluster(0, plan);
        assertTrue(result.contains("pump2.tag=“A-泵”"), result);
        String zero = plan.replace("input 5 pump1.rig.FLOODED off", "input 5 pump1.rig.FLOODED 0");
        assertTrue(cluster(2, zero).contains("expected=off got=0"));
        assertTrue(cluster(2, plan.replace("'A-泵'", "'A-泵 '")).contains("tick=8 station=pump2"));
        assertTrue(cluster(2, plan.replace("pump2.n 0", "pump2.n 1")).contains("expected=1 got=0"));
        assertTrue(cluster(2, plan.replace("pump2.n 0", "pump2.miss 0")).contains("got=—"));
        assertTrue(Files.readString(source).contains("A-泵"));
    }

    @Test void checksSourceLocationsOnFailuresAndStopsAtTheFaultingTick() throws IOException {
        var bad = file("fault.st", "VAR n, d : INT; END_VAR\nd := 0;\nn := 4 / d;\n");
        String error = cluster(2, "ticks 8\nstation west cisc_3 fault.st\nwatch 8 west.n\n");
        assertTrue(error.contains("tick=4 station=west") && error.contains("FAULT_DIVIDE_BY_ZERO")
                && error.contains(bad + ":3:"), error);
        assertFalse(error.contains("tick=8"));
        file("fault.st", "VAR n : INT; END_VAR n := invalid(2);");
        assertTrue(cluster(1, "ticks 8\nstation west cisc_3 fault.st\nwatch 8 west.n").contains(bad.toString()));
    }

    @Test void rejectsEscapeAmbiguityUnboundedPlansAndMultiDriverPins() throws IOException {
        var path = dir.resolve("rack.micluster").toString();
        Files.copy(Path.of("examples/drain.st"), dir.resolve("drain.st"));
        String base = "station a risc_2 drain.st\nticks 4\nwatch 4 a.out:drain.RUN\n";
        for (String extra : List.of("station a risc_2 drain.st", "station b[1..64] risc_2 drain.st",
                "ticks 9", "input 0 a.rig.FLOODED 1", "input 5 a.rig.FLOODED 1", "input 1 z*.rig.FLOODED 1",
                "wire a.drain.RUN a.rig.FLOODED\ninput 2 a.rig.FLOODED off",
                "input 2 a.rig.FLOODED 1\nwire a.drain.RUN a.rig.FLOODED",
                "input 2 a.rig.FLOODED 1\ninput 2 a.rig.FLOODED 0",
                "wire a.rig.FLOODED a.rig.FLOODED", "input 1 a.rig.FLOODED NaN",
                "wire a.drain.RUN a.rig.FLOODED\nwire a.drain.RUN a.rig.FLOODED",
                "expect 4 a.drain.RUN nope", "expect-text 4 a.s 'oops", "watch 4 a.$internal",
                "station b risc_2 ../drain.st", "station b risc_2 C:/outside.st",
                "station b risc_2 /elsewhere.st", "station b risc_2 sub\\..\\drain.st"))
            assertTrue(cluster(1, base + extra).contains(path + ":"), extra);
        run(1, "cluster", path, "--cpu", "risc_2");
        run(1, "cluster", path, "--scans", "2");
        run(1, "cluster", path, "-o", dir.resolve("out.mirm").toString());
        assertFalse(Files.exists(dir.resolve("out.mirm")));
        assertTrue(cluster(1, base.replace("ticks 4", "ticks 4097")).contains("4096"));
    }

    @Test void editorUsesTheOpenBufferAsAReadOnlyScenario() throws IOException {
        var file = file("station.st", "j := 1;");
        String name = dir.resolve("test.micluster").toString();
        String plan = "ticks 4\nstation a risc_2 station.st\nexpect 4 a.j 2\n";
        String[] command = {"cluster", name};
        assertArrayEquals(command, EditorBridge.command(new ByteArrayInputStream(String.join("\0", command).getBytes(UTF_8))));
        byte[] data = String.join("\0", "mi-editor-1", plan, "1", file.toString(), "j := 2;", "cluster", name)
                .getBytes(UTF_8);
        var request = new ByteArrayOutputStream();
        new DataOutputStream(request).writeInt(data.length);
        request.write(data);
        var reply = new ByteArrayOutputStream();
        EditorBridge.serve(new ByteArrayInputStream(request.toByteArray()), reply);
        var frame = new DataInputStream(new ByteArrayInputStream(reply.toByteArray()));
        String[] response = new String(frame.readNBytes(frame.readInt()), UTF_8).split("\0", -1);
        assertEquals("0", response[1], response[3]);
        assertTrue(response[2].contains("assertions=1"));
        assertEquals("j := 1;", Files.readString(file));
        assertFalse(Files.exists(Path.of(name)));
    }
}
