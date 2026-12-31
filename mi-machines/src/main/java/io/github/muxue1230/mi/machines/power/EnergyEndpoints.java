package io.github.muxue1230.mi.machines.power;

import io.github.muxue1230.mi.api.energy.CurrentType;
import io.github.muxue1230.mi.api.energy.EnergyMedium;
import io.github.muxue1230.mi.api.energy.EnergyPort;
import io.github.muxue1230.mi.api.energy.VoltageTier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jetbrains.annotations.Nullable;

/** 查找某位置、某介质的能源设备端。 */
public final class EnergyEndpoints {
    private EnergyEndpoints() {}

    /** 一个方块同时有几种介质的端（电动机：电进、轴出）。 */
    public interface Multi {
        @Nullable EnergyEndpoint endpoint(EnergyMedium medium);
    }

    /** 不同的面是不同的端（齿轮箱：输入面取能、输出面送能）。 */
    public interface Sided {
        @Nullable EnergyEndpoint endpoint(EnergyMedium medium, Direction side);
    }

    public static @Nullable EnergyEndpoint find(ServerLevel level, BlockPos pos, EnergyMedium medium) {
        return find(level, pos, medium, null);
    }

    /** @param side 从设备哪一面接入；null 表示不区分（分面设备此时找不到端）。 */
    public static @Nullable EnergyEndpoint find(ServerLevel level, BlockPos pos, EnergyMedium medium, @Nullable Direction side) {
        if (medium == null || !level.isLoaded(pos)) return null;
        var be = level.getBlockEntity(pos);
        if (be == null || be.isRemoved()) return null;
        if (be instanceof Sided s) return side == null ? null : s.endpoint(medium, side);
        if (be instanceof Multi m) return m.endpoint(medium);
        if (be instanceof EnergyEndpoint e) return e.medium().equals(medium) ? e : null;
        EnergyPort port = be instanceof EnergyPort.Sided sided ? (side == null ? null : sided.energyPort(side))
                : be instanceof EnergyPort p ? p : null;
        return port != null && medium.equals(port.medium()) ? adapt(be, port) : null;
    }

    static @Nullable EnergyEndpoint adapt(BlockEntity owner, EnergyPort port) {
        var medium = port.medium();
        // A missing voltage is not a universal transformer.
        if (medium == null || medium.equals(EnergyMedium.ELECTRIC) != (port.tier() != null)) return null;
        if (port instanceof EnergyPort.Rotary && !medium.equals(EnergyMedium.MECHANICAL)) return null;
        return new PublicPort(owner, port);
    }

    static boolean sided(@Nullable BlockEntity be) {
        return be instanceof Sided || be instanceof EnergyPort.Sided;
    }

    static boolean same(@Nullable EnergyEndpoint a, @Nullable EnergyEndpoint b) {
        return a == b || a instanceof PublicPort x && b instanceof PublicPort y && x.owner == y.owner && x.port == y.port;
    }

    /** A port may take whole packets only. A quote for 1,000 J says nothing about a 15 J allocation. */
    static long quoteInput(EnergyEndpoint endpoint, long joules) {
        if (joules <= 0) return 0;
        if (endpoint instanceof PublicPort view) return view.quoteInput(joules);
        return Math.clamp(endpoint.demand(), 0, joules);
    }

    static long quoteOutput(EnergyEndpoint endpoint, long joules) {
        if (joules <= 0) return 0;
        if (endpoint instanceof PublicPort view) return view.quoteOutput(joules);
        return Math.clamp(endpoint.available(), 0, joules);
    }

    /** A fresh view for this solve. Never retain a block entity across chunk unloads. */
    private record PublicPort(BlockEntity owner, EnergyPort port) implements EnergyEndpoint {
        @Override public EnergyMedium medium() { return port.medium(); }
        @Override public @Nullable VoltageTier tier() { return port.tier(); }
        @Override public CurrentType currentType() { return port.currentType(); }
        @Override public boolean isProducer() {
            return !(port instanceof EnergyPort.Storage) && port.available() > 0 && port.acceptable() <= 0;
        }
        @Override public boolean isStorage() {
            return port instanceof EnergyPort.Storage || port.available() > 0 && port.acceptable() > 0;
        }
        @Override public long demand() { return quoteInput(Long.MAX_VALUE); }
        @Override public long available() { return quoteOutput(Long.MAX_VALUE); }
        private long quoteInput(long joules) {
            if (joules <= 0 || owner.isRemoved()) return 0;
            long room = Math.min(joules, port.acceptable());
            return room <= 0 ? 0 : Math.clamp(port.insert(room, true), 0, room);
        }
        private long quoteOutput(long joules) {
            if (joules <= 0 || owner.isRemoved()) return 0;
            long offered = Math.min(joules, port.available());
            return offered <= 0 ? 0 : Math.clamp(port.extract(offered, true), 0, offered);
        }
        @Override public long extract(long joules) {
            long fits = quoteOutput(joules);
            return fits == 0 || owner.isRemoved() ? 0 : Math.clamp(port.extract(fits, false), 0, fits);
        }
        @Override public long accept(long joules, double rpm) {
            if (owner.isRemoved()) return 0;
            if (port instanceof EnergyPort.Rotary shaft) shaft.onRotation(rpm);
            long fits = quoteInput(joules);
            return fits == 0 || owner.isRemoved() ? 0 : Math.clamp(port.insert(fits, false), 0, fits);
        }
        @Override public double rpm() { return port instanceof EnergyPort.Rotary r ? finite(r.rpm()) : 0; }
        @Override public double loadTorque() { return port instanceof EnergyPort.Rotary r ? finite(r.loadTorque()) : 0; }
        @Override public long ratedPower() { return port instanceof EnergyPort.Rotary r ? Math.max(0, r.ratedPower()) : Long.MAX_VALUE; }
        @Override public double maxTorque() {
            if (!(port instanceof EnergyPort.Rotary r)) return Double.POSITIVE_INFINITY;
            double torque = r.maxTorque();
            return torque == Double.POSITIVE_INFINITY ? torque : finite(torque);
        }
        @Override public void onLoad(double torque) {
            if (!owner.isRemoved() && port instanceof EnergyPort.Rotary r) r.onLoad(torque);
        }
        private static double finite(double value) { return Double.isFinite(value) ? Math.max(0, value) : 0; }
        // The public contract has no destructive fault callback. Isolate only the mismatched load.
        @Override public WrongCurrent wrongCurrent() { return WrongCurrent.NO_OUTPUT; }
    }

    /**
     * 不经线路、直接贴着的设备之间送能量（电动机贴着机械轴口、创造模式能源贴着能源口）。
     * @return 送出的 J
     */
    public static long feedAdjacent(ServerLevel level, BlockPos pos, EnergyEndpoint source) {
        return feedAdjacent(level, pos, source, null);
    }

    static long feedAdjacent(ServerLevel level, BlockPos pos, EnergyEndpoint source, @Nullable Direction output) {
        long sent = 0;
        for (Direction d : Direction.values()) {
            if (output != null && d != output) continue;
            long have = source.available();
            if (have <= 0) break;
            EnergyEndpoint e = find(level, pos.relative(d), source.medium(), d.getOpposite());
            if (e == null || e.isProducer() || same(e, source) || source.isStorage() && e.isStorage()) continue;
            if (source.tier() != null && e.tier() != null && source.tier() != e.tier()) continue;
            // 直接贴着的设备之间也要电流类型对得上（主规格 4.6）；对不上就不送，只提示
            if (!e.currentType().compatibleWith(source.currentType()) && e.wrongCurrent() != EnergyEndpoint.WrongCurrent.NONE) {
                e.setCurrentMismatch(true);
                continue;
            }
            double rpm = source.rpm();
            if (source.medium().equals(EnergyMedium.MECHANICAL)
                    && (source instanceof PublicPort || level.getBlockEntity(pos) instanceof ServiceEntity be && be.service().rating() != null)) {
                if (source instanceof PublicPort) source.onLoad(e.loadTorque());
                rpm = LineNetworks.loadedRpm(rpm, source.ratedPower(), e.loadTorque(), source.maxTorque());
                if (rpm <= 0) continue;
            }
            long request = quoteInput(e, have);
            if (source instanceof PublicPort) {
                if (e instanceof PublicPort && request > 0) {
                    // A source might round down to a different packet size. Do not withdraw
                    // an amount already known to be unacceptable on a direct connection.
                    long offered = quoteOutput(source, request);
                    if (offered != request && quoteInput(e, offered) != offered) continue;
                    request = offered;
                }
                // Simulation is advisory. Never credit a neighbour for more than was actually taken.
                long taken = source.extract(request);
                long used = e.accept(taken, rpm);
                sent += taken - refund(source, taken - used);
            } else {
                long n = e.accept(request, rpm);
                if (n > 0) sent += source.extract(n);
            }
        }
        return sent;
    }

    static boolean external(EnergyEndpoint port) { return port instanceof PublicPort; }

    static long refund(EnergyEndpoint source, long surplus) {
        if (surplus <= 0 || !(source instanceof PublicPort view) || view.owner.isRemoved()) return 0;
        var port = view.port;
        long room = Math.min(surplus, port.acceptable());
        if (room <= 0) return 0;
        long n = Math.clamp(port.insert(room, true), 0, room);
        return n == 0 ? 0 : Math.clamp(port.insert(n, false), 0, n);
    }
}
