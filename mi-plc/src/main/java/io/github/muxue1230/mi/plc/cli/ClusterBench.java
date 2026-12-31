package io.github.muxue1230.mi.plc.cli;

import io.github.muxue1230.mi.plc.profile.CpuModel;
import io.github.muxue1230.mi.plc.profile.CpuProfiles;
import io.github.muxue1230.mi.plc.runtime.DebugProbe;
import io.github.muxue1230.mi.plc.runtime.PlcMachine;
import io.github.muxue1230.mi.plc.runtime.RetainChip;
import io.github.muxue1230.mi.plc.runtime.RetainedMemory;

import java.io.IOException;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.regex.Pattern;

/** Bounded, deterministic bench. Every scan runs in an isolated machine. Wires latch once per world tick. */
final class ClusterBench {
    private static final int MAX_STATIONS = 64, MAX_TICKS = 4096, MAX_ROWS = 4096;
    private static final Pattern NAME = Pattern.compile("([A-Za-z_][A-Za-z_0-9-]{0,30})(?:\\[(\\d{1,3})\\.\\.(\\d{1,3})])?");
    private final PlcCli host;
    private final boolean panels;
    private final CpuProfiles profiles;
    private final PrintStream out, err;
    private final Map<String, Node> nodes = new LinkedHashMap<>();
    private final List<Wire> wires = new ArrayList<>();
    private final Map<Integer, List<Input>> inputs = new HashMap<>();
    private final Map<Integer, List<Check>> checks = new HashMap<>();
    private final BenchNetwork bus = new BenchNetwork();
    private final Map<Integer, List<Runnable>> changes = new HashMap<>();
    private final Set<String> changesAt = new HashSet<>();
    private List<Node> ordered;
    private int ticks, rows, assertions, scans;

    ClusterBench(PlcCli host, CpuProfiles profiles, PrintStream out, PrintStream err, boolean panels) {
        this.host = host;
        this.panels = panels;
        this.profiles = profiles;
        this.out = out;
        this.err = err;
    }

    private record Program(Path path, CpuModel cpu, List<Path> modules) {}
    private record Declaration(int line, String name, Path path, CpuModel cpu) {}
    private record Field(Node node, String name) {
        @Override public String toString() { return node.name + "." + name; }
    }
    private record Wire(Field from, Field to) {}
    private record Input(Field to, Double value) {}
    private record Check(Field field, String expected, boolean text, int line) {}

    private static final class Board {
        final BenchHardware rack = new BenchHardware();
        Path bios;
        boolean mirror;
    }

    private final class Node {
        final String name;
        final PlcCli.StationImage image;
        final Board board;
        final PlcCli.StationImage firmware;
        final List<RetainChip> chips;
        RetainedMemory retained;
        PlcMachine plc;
        boolean restart;
        final Set<String> sensors = new LinkedHashSet<>();
        final Map<String, Double> readings = new LinkedHashMap<>(), outputs;

        Node(String name, PlcCli.StationImage image, Board board, PlcCli.StationImage firmware) throws IOException {
            this.name = name;
            this.image = image;
            this.board = board;
            this.firmware = firmware;
            if (panels) board.rack.connectPanel();
            plc = host.bootStation(image, board.rack);
            chips = plc.bios().cpu().boot().hardware().nvram().stream()
                    .map(size -> new RetainChip(RetainChip.Kind.FRAM, size)).toList();
            boot();
            outputs = new LinkedHashMap<>(plc.safeOutputs());
            for (var point : plc.bios().cpu().boot().metadata().io())
                if (!point.output()) sensors.add(point.sampleName());
        }

        private void boot() throws IOException {
            if (firmware != null) board.rack.start(host.firmware(firmware, image,
                    board.mirror ? image.image() : new byte[0], board.rack), plc);
            retained = chips.isEmpty() ? null : new RetainedMemory(plc.bios().cpu().boot(), plc.identity(), chips);
        }

        void power(boolean on) {
            if (board.rack.powered() == on) return;
            board.rack.power(on);
            outputs.clear();
            outputs.putAll(plc.safeOutputs());
            restart = on;
        }

        void reboot() throws IOException {
            plc = host.bootStation(image, board.rack);
            boot();
            restart = false;
        }

        DebugProbe.Reading probe(String field, int tick) {
            if (field.startsWith("@")) {
                long value = field.equals("@SCANS") ? (board.rack.ready() ? plc.bios().cpu().scan() : 0)
                        : board.rack.observe(field, tick);
                return new DebugProbe.Reading(DebugProbe.Kind.NUMBER, Long.toString(value));
            }
            if (!board.rack.ready()) return new DebugProbe.Reading(DebugProbe.Kind.OFFLINE, "∅");
            return DebugProbe.read(plc, field);
        }

        Field port(String key, boolean output) {
            Set<String> names = output ? outputs.keySet() : sensors;
            String canonical = PlcCli.pointName(key, names);
            if (!names.contains(canonical))
                throw new IllegalArgumentException("Unknown " + (output ? "output " : "input ") + name + "." + key);
            return new Field(this, canonical);
        }
    }

    private static int bound(String value, int max) {
        int n = Integer.parseInt(value);
        if (n < 1 || n > max) throw new IllegalArgumentException("Expected 1.." + max + ", got " + value);
        return n;
    }

    private static double number(String s) {
        double d = Double.parseDouble(s);
        if (!Double.isFinite(d)) throw new IllegalArgumentException("Expected a finite number");
        return d;
    }

    private static Path source(Path root, String name) throws IOException {
        if (name.indexOf(':') >= 0 || name.indexOf('\\') >= 0 || name.startsWith("/"))
            throw new IllegalArgumentException("Use a relative station path with forward slashes");
        Path file = root;
        for (String part : name.split("/", -1)) {
            file = file.resolve(part);
            if (part.isEmpty() || part.equals(".") || part.equals("..") || Files.isSymbolicLink(file))
                throw new IllegalArgumentException("Invalid station path " + name);
        }
        if (!Files.isRegularFile(file) || !file.toRealPath().startsWith(root.toRealPath()))
            throw new IllegalArgumentException("Missing or outside station file " + name);
        return file;
    }

    private static void declare(int line, String spec, Path path, CpuModel cpu, Map<String, Declaration> rack) {
        var match = NAME.matcher(spec);
        if (!match.matches()) throw new IllegalArgumentException("Invalid station or range " + spec);
        int from = match.group(2) == null ? 0 : bound(match.group(2), 999);
        int to = from == 0 ? 0 : bound(match.group(3), 999);
        if (to < from) throw new IllegalArgumentException("Reversed station range");
        for (int i = from; i <= to; i++) {
            String name = match.group(1) + (from == 0 ? "" : i);
            if (rack.putIfAbsent(name, new Declaration(line, name, path, cpu)) != null)
                throw new IllegalArgumentException("Duplicate station " + name);
            if (rack.size() > MAX_STATIONS) throw new IllegalArgumentException("At most 64 stations");
        }
    }

    int run(Path plan, String text, boolean editor) throws IOException {
        if (!plan.getFileName().toString().endsWith(".micluster"))
            throw new IllegalArgumentException("Expected FILE.micluster");
        var root = plan.toAbsolutePath().normalize().getParent();
        var rack = new LinkedHashMap<String, Declaration>();
        var commands = new LinkedHashMap<Integer, String[]>();
        int line = 0;
        for (String raw : text.lines().toList()) {
            line++;
            String data = raw.strip();
            if (data.isEmpty() || data.startsWith("#")) continue;
            String[] args = data.split("\\s+", 4);
            try {
                switch (args[0]) {
                    case "ticks" -> {
                        if (ticks != 0 || args.length != 2) throw new IllegalArgumentException("Expected one ticks N");
                        ticks = bound(args[1], MAX_TICKS);
                    }
                    case "station" -> {
                        if (args.length != 4) throw new IllegalArgumentException("Expected station NAME MODEL FILE");
                        var cpu = CpuModel.fromId(args[2].toLowerCase(Locale.ROOT).replace('-', '_'));
                        declare(line, args[1], source(root, args[3]), cpu, rack);
                    }
                    default -> commands.put(line, args);
                }
            } catch (IllegalArgumentException ex) {
                throw at(plan, line, ex);
            }
        }
        if (ticks == 0 || rack.isEmpty()) throw new IllegalArgumentException("Specify ticks and at least one station");
        // Bind by station, so a single bench can mix bare images and different module lists.
        var modules = new HashMap<String, List<Path>>();
        var boards = new LinkedHashMap<String, Board>();
        for (var name : rack.keySet()) boards.put(name, new Board());
        for (var it = commands.entrySet().iterator(); it.hasNext();) {
            var cmd = it.next();
            var args = cmd.getValue();
            if (!Set.of("module", "card", "bios").contains(args[0])) continue;
            it.remove();
            try {
                if (args[0].equals("card")) {
                    if (args.length < 3) throw new IllegalArgumentException("Expected card STATION.X0 TYPE [SEGMENT]");
                    var spec = BiosPreview.Socket.parse(args[2]);
                    String segment = args.length == 3 ? "" : args[3];
                    if (args.length == 4 && !segment.matches("[a-zA-Z_][a-zA-Z0-9_-]{0,30}"))
                        throw new IllegalArgumentException("Invalid segment " + segment);
                    int slot = socket(args[1]);
                    for (String id : matching(station(args[1]), rack.keySet()))
                        boards.get(id).rack.install(bus, slot, spec, segment);
                    continue;
                }
                if (args[0].equals("bios")) {
                    if (args.length < 3 || args.length == 4 && !args[3].equals("mirror"))
                        throw new IllegalArgumentException("Expected bios STATION FILE [mirror]");
                    var file = source(root, args[2]);
                    for (String id : matching(args[1], rack.keySet())) {
                        var board = boards.get(id);
                        if (board.bios != null) throw new IllegalArgumentException("Duplicate B ROM on " + id);
                        board.bios = file;
                        board.mirror = args.length == 4;
                    }
                    continue;
                }
                if (args.length != 3) throw new IllegalArgumentException("Expected module STATION FILE");
                Path path = source(root, args[2]);
                for (String id : matching(args[1], rack.keySet())) {
                    var files = modules.computeIfAbsent(id, k -> new ArrayList<>());
                    if (files.size() >= 16 || files.contains(path))
                        throw new IllegalArgumentException("Duplicate or too many modules for " + id);
                    files.add(path);
                }
            } catch (IllegalArgumentException ex) {
                throw at(plan, cmd.getKey(), ex);
            }
        }
        var images = new HashMap<Program, PlcCli.StationImage>();
        var firmware = new HashMap<Program, PlcCli.StationImage>();
        int scanCount = 0;
        for (var row : rack.values()) {
            var key = new Program(row.path, row.cpu, List.copyOf(modules.getOrDefault(row.name, List.of())));
            try {
                var image = images.get(key);
                if (image == null) {
                    image = host.stationImage(key.path, key.cpu, key.modules);
                    images.put(key, image);
                }
                var board = boards.get(row.name);
                PlcCli.StationImage reset = null;
                if (board.bios != null) {
                    var b = new Program(board.bios, row.cpu, List.of());
                    reset = firmware.get(b);
                    if (reset == null) {
                        reset = host.stationImage(b.path, b.cpu, b.modules);
                        firmware.put(b, reset);
                    }
                }
                var node = new Node(row.name, image, board, reset);
                nodes.put(row.name, node);
                scanCount += reset == null ? ticks / node.plc.layout().scanTicks() : ticks;
            } catch (RuntimeException | IOException problem) {
                err.printf("%s:%d: station %s (%s)%n", plan, row.line, row.name, key.path);
                throw problem;
            }
        }
        int limit = editor ? 4096 : 65536;
        if (scanCount > limit) throw new IllegalArgumentException("Scenario exceeds " + limit + " scans");
        // A stable Post order breaks ties for the last bytes of a shared segment.
        ordered = nodes.values().stream().sorted(Comparator.comparing(n -> n.name)).toList();
        var driven = new HashSet<Field>();
        var supplied = new HashSet<Field>();
        for (var cmd : commands.entrySet()) {
            try {
                schedule(cmd.getKey(), cmd.getValue(), driven, supplied);
            } catch (IllegalArgumentException ex) {
                throw at(plan, cmd.getKey(), ex);
            }
        }
        if (checks.isEmpty()) throw new IllegalArgumentException("Add watch, expect or expect-text to observe a sample");
        for (int t = 1; t <= ticks; t++) if (!advance(plan, t)) return 2;
        out.printf(Locale.ROOT, "stations=%d images=%d wires=%d ticks=%d scans=%d assertions=%d%n",
                rack.size(), images.size(), wires.size(), ticks, scans, assertions);
        if (!firmware.isEmpty()) out.println("firmware=" + firmware.size());
        return 0;
    }

    private static IllegalArgumentException at(Path plan, int line, IllegalArgumentException ex) {
        return new IllegalArgumentException(plan + ":" + line + ": " + ex.getMessage(), ex);
    }

    private static int socket(String spec) {
        if (!spec.matches("[^.]++\\.X[01]")) throw new IllegalArgumentException("Expected STATION.X0 or STATION.X1");
        return spec.charAt(spec.length() - 1) - '0';
    }

    private static String station(String spec) { return spec.substring(0, spec.length() - 3); }

    private List<Field> select(String spec) {
        int dot = spec.indexOf('.');
        if (dot < 1 || !(DebugProbe.valid(spec.substring(dot + 1)) || spec.substring(dot + 1).startsWith("@")))
            throw new IllegalArgumentException("Expected STATION.FIELD, got " + spec);
        String id = spec.substring(0, dot), field = spec.substring(dot + 1);
        var fields = matching(id, nodes.keySet()).stream().map(k -> new Field(nodes.get(k), field)).toList();
        if (field.startsWith("@")) for (var f : fields) f.node.probe(field, 0);
        return fields;
    }

    private static List<String> matching(String id, Set<String> names) {
        var matches = id.endsWith("*")
                ? names.stream().filter(n -> n.startsWith(id.substring(0, id.length() - 1))).toList()
                : names.contains(id) ? List.of(id) : List.<String>of();
        if (matches.isEmpty()) throw new IllegalArgumentException("Unknown station " + id);
        return matches;
    }

    private void schedule(int line, String[] args, Set<Field> driven, Set<Field> supplied) {
        String op = args[0];
        if (Set.of("pin", "power", "panel", "link").contains(op)) {
            if (args.length != 4) throw new IllegalArgumentException("Expected " + op + " TICK TARGET VALUE");
            int tick = bound(args[1], ticks);
            boolean board = op.equals("power") || op.equals("panel");
            if (board && !Set.of("on", "off").contains(args[3]))
                throw new IllegalArgumentException("Expected " + op + " on or off");
            int slot = board ? -1 : socket(args[2]);
            for (String id : matching(board ? args[2] : station(args[2]), nodes.keySet())) {
                var node = nodes.get(id);
                if (++rows > MAX_ROWS) throw new IllegalArgumentException("Too many expanded commands");
                if (!changesAt.add(tick + "/" + id + "/" + (board ? op : slot)))
                    throw new IllegalArgumentException("Duplicate change at " + tick + " for " + id);
                Runnable apply = switch (op) {
                    case "power" -> () -> node.power(args[3].equals("on"));
                    case "panel" -> () -> node.board.rack.panel(args[3].equals("on"));
                    default -> node.board.rack.injection(slot, op, args[3]);
                };
                changes.computeIfAbsent(tick, k -> new ArrayList<>()).add(apply);
            }
            return;
        }
        boolean wire = op.equals("wire"), input = op.equals("input");
        if (!Set.of("wire", "input", "watch", "expect", "expect-text").contains(op)
                || args.length != (wire || op.equals("watch") ? 3 : 4))
            throw new IllegalArgumentException("Invalid " + op + " directive");
        int tick = wire ? 0 : bound(args[1], ticks);
        Field source = null;
        if (wire) {
            var from = select(args[1]);
            if (from.size() != 1) throw new IllegalArgumentException("A wire requires one driver");
            source = from.getFirst().node.port(from.getFirst().name, true);
        }
        for (var field : select(args[2])) {
            if (++rows > MAX_ROWS) throw new IllegalArgumentException("Too many expanded commands");
            if (wire || input) {
                Field target = field.node.port(field.name, false);
                if (driven.contains(target) || wire && supplied.contains(target))
                    throw new IllegalArgumentException("Multiple drivers for " + target);
                if (wire) {
                    driven.add(target);
                    wires.add(new Wire(source, target));
                } else {
                    supplied.add(target);
                    var events = inputs.computeIfAbsent(tick, k -> new ArrayList<>());
                    if (events.stream().anyMatch(e -> e.to.equals(target)))
                        throw new IllegalArgumentException("Duplicate input for " + target + " at tick " + tick);
                    events.add(new Input(target, args[3].equals("off") ? null : number(args[3])));
                }
            } else {
                boolean text = op.equals("expect-text");
                String value = args.length == 3 ? null : args[3];
                if (text) {
                    if (value.length() > 512 || !value.matches("'(?:[^']|'')*+'"))
                        throw new IllegalArgumentException("Expected a single-quoted ST string");
                    value = value.substring(1, value.length() - 1).replace("''", "'");
                } else if (value != null) {
                    if (value.equals("off") && field.name.startsWith("in:")) {
                        field.node.port(field.name.substring(3), false);
                    } else number(value);
                }
                checks.computeIfAbsent(tick, k -> new ArrayList<>()).add(new Check(field, value, text, line));
            }
        }
    }

    private boolean advance(Path plan, int tick) throws IOException {
        changes.getOrDefault(tick, List.of()).forEach(Runnable::run);
        for (var node : ordered) if (node.restart) node.reboot();
        bus.begin(tick);
        // Take all wire samples before executing any PLC. The declaration order cannot affect a feedback loop.
        for (var wire : wires) {
            var source = wire.from;
            wire.to.node.readings.put(wire.to.name, source.node.outputs.get(source.name));
        }
        for (var input : inputs.getOrDefault(tick, List.of())) {
            if (input.value == null) input.to.node.readings.remove(input.to.name);
            else input.to.node.readings.put(input.to.name, input.value);
        }
        for (var node : ordered) {
            var plc = node.plc;
            var hw = node.board.rack;
            if (hw.booting()) {
                try {
                    hw.clock(tick, plc);
                } catch (RuntimeException failure) {
                    err.printf("tick=%d station=%s B ROM %s: %s%n", tick, node.name, node.firmware.file(), failure.getMessage());
                    return false;
                }
                continue;
            }
            if (!hw.ready() || tick % plc.layout().scanTicks() != 0) continue;
            PlcMachine.Scan result;
            try {
                result = plc.scan(tick, node.readings, profiles, 0, hw.replies());
            } catch (IllegalArgumentException invalid) {
                err.printf("tick=%d station=%s %s%n", tick, node.name, invalid.getMessage());
                return false;
            }
            scans++;
            if (!result.success()) {
                var fault = result.fault();
                err.printf("tick=%d station=%s scan=%d %s PC=%06X source=%s%n", tick, node.name,
                        result.number(), fault.code(), fault.pc(), node.image.file());
                host.stationFault(node.image, plc.faultSourcePc(), fault.pc(), fault.code().name());
                return false;
            }
            if (node.retained != null) node.retained.commit(plc.bios().cpu().bus(), true, false);
            if (!hw.finish(plc, result, tick)) {
                err.printf("tick=%d station=%s requires a world device, no receipts simulated%n", tick, node.name);
                return false;
            }
            node.outputs.putAll(result.outputs());
        }
        for (var node : ordered) node.board.rack.refresh(node.plc, tick);
        boolean passed = true;
        for (var check : checks.getOrDefault(tick, List.of())) {
            var field = check.field;
            var plc = field.node.plc;
            var actual = field.node.probe(field.name, tick);
            if (check.expected == null) {
                out.printf(Locale.ROOT, "tick=%d scan=%d %s=%s%n", tick, plc.bios().cpu().scan(), field, actual.preview());
                if (actual.present()) continue;
            } else {
                assertions++;
                if (!check.text && check.expected.equals("off")) {
                    if (actual.kind() == DebugProbe.Kind.OFFLINE && plc.bios().cpu().scan() > 0) continue;
                } else if (check.text ? actual.kind() == DebugProbe.Kind.TEXT && check.expected.equals(actual.value())
                        : actual.kind() == DebugProbe.Kind.NUMBER && number(check.expected) == number(actual.value()))
                    continue;
            }
            err.printf("%s:%d: tick=%d station=%s %s expected=%s got=%s%n", plan, check.line, tick, field.node.name,
                    field.name, check.expected == null ? "readable" : check.expected, actual.preview());
            passed = false;
        }
        return passed;
    }
}
