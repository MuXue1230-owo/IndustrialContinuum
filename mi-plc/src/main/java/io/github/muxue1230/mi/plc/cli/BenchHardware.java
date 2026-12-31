package io.github.muxue1230.mi.plc.cli;

import io.github.muxue1230.mi.plc.bios.Bios;
import io.github.muxue1230.mi.plc.bios.BoardBios;
import io.github.muxue1230.mi.plc.cpu.Processor.Request;
import io.github.muxue1230.mi.plc.peripheral.Spi;
import io.github.muxue1230.mi.plc.runtime.PlcMachine;

import java.util.*;

/** The same register windows and SPI slaves used at the game's Post boundary.
 * The bench never invents a receipt for a command that needs a world. */
final class BenchHardware {
    private final class Socket {
        final int type;
        final Spi.Slave slave;
        final BenchMonitor monitor;
        final BenchNetwork.Port port;
        Spi.Pins pins;
        boolean sent;
        int rx, errors, frames;

        Socket(BenchNetwork bus, BiosPreview.Socket spec, String segment) {
            type = spec.type();
            monitor = type == Spi.VIDEO ? new BenchMonitor() : null;
            pins = spec.pins();
            slave = new Spi.Slave((from, payload) -> transmit(payload));
            port = type == Spi.NETWORK || type == Spi.FAST_NETWORK
                    ? bus.new Port(BenchHardware.this, segment, pins.rate(), slave.nic()) : null;
        }

        private boolean transmit(byte[] payload) { return port != null && port.send(payload); }

        void commit(Bios bios, int index, long tick, boolean reset) {
            var window = bios.devices().slot(index);
            var reply = reset ? slave.commit(window, type, pins, tick)
                    : slave.commit(window, type, pins, tick, driver(index));
            sent = reply != null;
            if (sent) sample(reply, slave.lastFrames());
        }

        private void sample(int result, int count) {
            rx = result & 0xffff;
            if (result < 0) errors++;
            frames += count;
        }

        int read(String name, long tick) {
            if (name.startsWith("V") && monitor != null) return monitor.read(slave.video(), name);
            return switch (name) {
                case "CARD" -> type;
                case "FRAMES" -> frames;
                case "RX" -> rx;
                case "ERRORS" -> errors;
                case "ADC" -> analog(pins.signal() * 273);
                case "PWM" -> analog(powered && slave.output(tick) ? 15 : 0);
                case "PERIOD" -> analog(slave.period());
                case "DUTY" -> analog(slave.duty());
                case "LINK" -> nic().connected() ? 1 : 0;
                case "DELAY" -> nic().delay();
                case "SENT" -> nic().sent;
                case "RECEIVED" -> nic().received;
                case "LOST" -> nic().lost;
                case "BLOCKED" -> nic().blocked;
                case "QUEUED" -> { nic(); yield slave.nic().queued(); }
                default -> throw new IllegalArgumentException("Unknown socket probe " + name);
            };
        }

        private int analog(int value) {
            if (type != Spi.ADC_PWM) throw new IllegalArgumentException("Expected an analog card");
            return value;
        }

        private BenchNetwork.Port nic() {
            if (port == null) throw new IllegalArgumentException("Expected a network card");
            return port;
        }
    }

    final BiosPreview.Socket[] specs = new BiosPreview.Socket[2];
    private final Socket[] sockets = new Socket[2];
    private final Map<Request, PlcMachine.Receipt> replies = new LinkedHashMap<>();
    private boolean powered = true;
    private BoardBios.Result boot;
    private final BenchPanel panel = new BenchPanel();
    private boolean connected;
    private long tick;
    private int failures, calls;

    void connectPanel() { connected = true; }

    void panel(boolean on) {
        if (connected == on) return;
        if (!on) panel.disconnect();
        connected = on;
    }

    void install(BenchNetwork bus, int i, BiosPreview.Socket spec, String segment) {
        if (specs[i] != null) throw new IllegalArgumentException("Duplicate card at X" + i);
        var socket = new Socket(bus, spec, segment);
        if (socket.port == null && !segment.isEmpty()) throw new IllegalArgumentException("Only NICs join a segment");
        specs[i] = spec;
        sockets[i] = socket;
    }

    boolean powered() { return powered; }
    boolean online() { return powered && (boot == null || !boot.held()); }
    boolean booting() { return powered && boot != null && boot.waiting(); }
    boolean ready() { return online() && !booting(); }

    void power(boolean on) {
        if (on == powered) return;
        powered = on;
        boot = null;
        replies.clear();
        panel.reset();
        for (var s : sockets) if (s != null) {
            if (s.port != null) s.port.disconnect();
            s.slave.reset();
            if (s.monitor != null) s.monitor.clear();
            s.rx = 0;
            s.sent = false;
        }
    }

    /** Grammar and card checks happen when scheduling, even for unpowered stations. */
    Runnable injection(int index, String op, String value) {
        var s = socket(index);
        if (op.equals("pin")) {
            if (!value.matches("[0-9]|1[0-5]")) throw new IllegalArgumentException("Expected ADC level 0..15");
            int level = s.analog(Integer.parseInt(value));
            return () -> s.pins = new Spi.Pins(level, 0, 0, 0, 0);
        }
        var port = s.nic();
        if (!Set.of("up", "down", "drop").contains(value)
                && !(value.matches("delay=[1-9][0-9]{0,3}") && Integer.parseInt(value.substring(6)) <= 4096))
            throw new IllegalArgumentException("Expected up, down, drop or delay=1..4096");
        return () -> port.set(value);
    }

    private Socket socket(int index) {
        Socket s = sockets[index];
        if (s == null) throw new IllegalArgumentException("Empty socket X" + index);
        return s;
    }

    private Spi.Input driver(int index) { return boot == null ? null : boot.input(index); }

    void start(BoardBios.Result result, PlcMachine plc) {
        boot = result;
        if (result.waiting()) return;
        BoardBios.checkConsole(plc.bios().cpu().boot().hardware(), result);
        if (!result.held()) {
            result.handoff(plc.bios());
            // The B ROM drained any final POST bytes before transferring control.
            if (connected) panel.present(plc.bios(), result, tick, result.events());
        } else for (var s : sockets) if (s != null) s.slave.reset();
    }

    void clock(long now, PlcMachine plc) {
        commit(boot.machine(), now, true);
        start(boot.resume(now), plc);
    }

    void refresh(PlcMachine plc, long now) {
        if (connected && online() && panel.due(now)) {
            var bios = booting() ? boot.machine() : plc.bios();
            panel.present(bios, boot, now, bios.drainEvents());
        }
        for (int i = 0; i < sockets.length; i++) {
            var s = sockets[i];
            if (s == null || s.monitor == null) continue;
            if (online()) s.monitor.sample(s.slave.video(), booting() ? boot.machine() : plc.bios(), i, now);
            else s.monitor.clear();
        }
    }

    private void commit(Bios bios, long now, boolean reset) {
        tick = now;
        for (int i = 0; i < sockets.length; i++) if (sockets[i] != null) sockets[i].commit(bios, i, tick, reset);
    }

    List<PlcMachine.Receipt> replies() { return List.copyOf(replies.values()); }

    boolean finish(PlcMachine plc, PlcMachine.Scan result, long now) {
        commit(plc.bios(), now, false);
        if (connected) panel.present(plc.bios(), boot, now, plc.bios().drainEvents());
        if (replies.isEmpty() && result.requests().isEmpty()) return true;
        var live = plc.waiting();
        replies.keySet().retainAll(live);
        for (var call : result.requests()) {
            if (!call.command().equals("mi:spi")) return false;
            if (!live.contains(call.request()) || replies.containsKey(call.request())) continue;
            calls++;
            var value = exchange(plc.bios(), call);
            if (!value.success()) failures++;
            replies.put(call.request(), value);
        }
        return replies.keySet().equals(live);
    }

    private PlcMachine.Receipt exchange(Bios bios, PlcMachine.Call call) {
        var args = call.numbers();
        double slot = args.getOrDefault("SLOT", -1d), word = args.getOrDefault("FRAME", -1d);
        if ((slot == 0 || slot == 1) && word >= 0 && word <= 65535 && word == Math.rint(word)) {
            int i = (int) slot;
            var s = sockets[i];
            if (s != null && !s.sent) {
                s.sent = true;
                int result = s.slave.transfer(s.type, (int) word, s.pins, tick, driver(i));
                s.slave.reply(bios.devices().slot(i), result);
                s.sample(result, 1);
                if (result >= 0) return new PlcMachine.Receipt(call.request(), true, 0,
                        Map.of("RX", (double) result, "CLOCKS", (double) Spi.CLOCKS, "CARD", (double) s.type));
            }
        }
        return new PlcMachine.Receipt(call.request(), false, 0, Map.of());
    }

    long observe(String key, long now) {
        if (key.startsWith("@PANEL_")) return panel.read(key);
        return switch (key) {
            case "@POWER" -> powered ? 1 : 0;
            case "@READY" -> ready() ? 1 : 0;
            case "@BOOTING" -> booting() ? 1 : 0;
            case "@HOLD" -> boot == null ? 0 : boot.hold();
            case "@BOARD_TICKS" -> boot == null ? 0 : boot.frames();
            case "@CALLS" -> calls;
            case "@FAILED" -> failures;
            case "@REPLIES" -> replies.size();
            default -> {
                if (!key.matches("@X[01]_[A-Z]+")) throw new IllegalArgumentException("Unknown hardware probe " + key);
                yield socket(key.charAt(2) - '0').read(key.substring(4), now);
            }
        };
    }
}
