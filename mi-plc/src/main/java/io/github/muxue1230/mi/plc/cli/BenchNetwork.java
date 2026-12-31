package io.github.muxue1230.mi.plc.cli;

import io.github.muxue1230.mi.plc.peripheral.SpiNic;

import java.util.*;

/** Isolated segments. Post issues data and the next Pre (or later) makes it visible.
 * No host sockets, implicit pairing, ROM programmer or external callbacks. */
final class BenchNetwork {
    final class Port {
        final BenchHardware owner;
        final String segment;
        final int rate;
        private final SpiNic nic;
        private boolean plugged = true, loseOne;
        private int delay = 1, reserved, epoch;
        int blocked, sent, received, lost;

        Port(BenchHardware owner, String segment, int rate, SpiNic nic) {
            this.owner = owner;
            this.segment = segment;
            this.rate = rate;
            this.nic = nic;
            ports.add(this);
        }

        boolean connected() { return plugged && owner.online(); }
        int delay() { return delay; }

        void set(String mode) {
            switch (mode) {
                case "down", "up" -> {
                    boolean next = mode.equals("up");
                    if (plugged != next) disconnect();
                    plugged = next;
                }
                case "drop" -> loseOne = true;
                default -> delay = Integer.parseInt(mode.substring("delay=".length()));
            }
        }

        void disconnect() {
            epoch++;
            // Reject queued frames immediately. A cold replacement has fresh FIFO space.
            for (var it = pending.iterator(); it.hasNext();) {
                var f = it.next();
                if (f.source == this || f.destination == this) {
                    f.destination.reserved--;
                    f.source.lost++;
                    it.remove();
                }
            }
        }

        private boolean current(int generation, long binding) {
            return connected() && epoch == generation && nic.binding() == binding;
        }

        private Port route() {
            if (!connected()) return null;
            Port target = null;
            for (var other : ports) {
                if (other == this || !other.connected() || !segment.equals(other.segment)) continue;
                if (other.nic.local() == nic.local()) return null;
                if (other.nic.local() != nic.peer()) continue;
                if (other.owner == owner || target != null || !other.nic.accepts(nic)) return null;
                target = other;
            }
            return target;
        }

        boolean send(byte[] payload) {
            var target = route();
            int used = traffic.getOrDefault(segment, 0);
            if (target == null || target.reserved + target.nic.queued() >= SpiNic.DEPTH
                    || used + payload.length > Math.min(rate, target.rate)) {
                blocked++;
                return false; // SPI SEND returns zero. The guest can retry the same packet.
            }
            traffic.put(segment, used + payload.length);
            sent += payload.length;
            if (loseOne) {
                loseOne = false;
                lost++;
            } else {
                target.reserved++;
                pending.add(new Frame(tick + delay, this, epoch, nic.binding(),
                        target, target.epoch, target.nic.binding(), payload));
            }
            return true;
        }
    }

    private record Frame(long due, Port source, int sourceEpoch, long srcBinding, Port destination,
                         int targetEpoch, long dstBinding, byte[] packet) {}

    private final List<Port> ports = new ArrayList<>();
    private final List<Frame> pending = new ArrayList<>();
    private final Map<String, Integer> traffic = new HashMap<>();
    private long tick;

    void begin(long now) {
        tick = now;
        traffic.clear();
        for (var it = pending.iterator(); it.hasNext();) {
            var f = it.next();
            var from = f.source;
            var to = f.destination;
            boolean intact = from.current(f.sourceEpoch, f.srcBinding) && to.current(f.targetEpoch, f.dstBinding);
            if (intact && f.due > now) continue;
            it.remove();
            to.reserved--;
            if (intact && from.route() == to && to.nic.receive(from.nic, f.packet))
                to.received += f.packet.length;
            else from.lost++;
        }
    }
}
