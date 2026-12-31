package io.github.muxue1230.mi.machines.power;

import io.github.muxue1230.mi.api.energy.CurrentType;
import io.github.muxue1230.mi.api.energy.EnergyMedium;
import io.github.muxue1230.mi.api.energy.EnergyPort;
import io.github.muxue1230.mi.api.energy.VoltageTier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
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
        if (!level.isLoaded(pos)) return null;
        var be = level.getBlockEntity(pos);
        if (be instanceof Sided s) return side == null ? null : s.endpoint(medium, side);
        if (be instanceof Multi m) return m.endpoint(medium);
        if (be instanceof EnergyEndpoint e) return e.medium().equals(medium) ? e : null;
        if (be instanceof EnergyPort port && medium.equals(port.medium())) {
            // A missing voltage is not a universal transformer.
            if (medium.equals(EnergyMedium.ELECTRIC) != (port.tier() != null)) return null;
            return new PublicPort(port);
        }
        return null;
    }

    /** A fresh view for this solve. Never retain a block entity across chunk unloads. */
    private record PublicPort(EnergyPort port) implements EnergyEndpoint {
        @Override public EnergyMedium medium() { return port.medium(); }
        @Override public @Nullable VoltageTier tier() { return port.tier(); }
        @Override public CurrentType currentType() { return port.currentType(); }
        @Override public boolean isProducer() { return port.available() > 0 && port.acceptable() <= 0; }
        @Override public boolean isStorage() { return port.available() > 0 && port.acceptable() > 0; }
        @Override public long demand() { return Math.max(0, port.acceptable()); }
        @Override public long available() {
            long offered = port.available();
            return offered <= 0 ? 0 : Math.clamp(port.extract(offered, true), 0, offered);
        }
        @Override public long extract(long joules) {
            return joules <= 0 ? 0 : Math.clamp(port.extract(joules, false), 0, joules);
        }
        @Override public long accept(long joules, double rpm) {
            long request = Math.min(joules, demand());
            if (request <= 0) return 0;
            long fits = Math.clamp(port.insert(request, true), 0, request);
            return fits == 0 ? 0 : Math.clamp(port.insert(fits, false), 0, fits);
        }
        // The public contract has no destructive fault callback. Isolate only the mismatched load.
        @Override public WrongCurrent wrongCurrent() { return WrongCurrent.NO_OUTPUT; }
    }

    /**
     * 不经线路、直接贴着的设备之间送能量（电动机贴着机械轴口、创造模式能源贴着能源口）。
     * @return 送出的 J
     */
    public static long feedAdjacent(ServerLevel level, BlockPos pos, EnergyEndpoint source) {
        long sent = 0;
        for (Direction d : Direction.values()) {
            long have = source.available();
            if (have <= 0) break;
            EnergyEndpoint e = find(level, pos.relative(d), source.medium(), d.getOpposite());
            if (e == null || e.isProducer() || e == source || source.isStorage() && e.isStorage()) continue;
            if (source.tier() != null && e.tier() != null && source.tier() != e.tier()) continue;
            // 直接贴着的设备之间也要电流类型对得上（主规格 4.6）；对不上就不送，只提示
            if (!e.currentType().compatibleWith(source.currentType()) && e.wrongCurrent() != EnergyEndpoint.WrongCurrent.NONE) {
                e.setCurrentMismatch(true);
                continue;
            }
            double rpm = source.rpm();
            if (source.medium().equals(EnergyMedium.MECHANICAL)
                    && level.getBlockEntity(pos) instanceof ServiceEntity be && be.service().rating() != null) {
                rpm = LineNetworks.loadedRpm(rpm, source.ratedPower(), e.loadTorque(), source.maxTorque());
                if (rpm <= 0) continue;
            }
            long n = e.accept(Math.min(have, e.demand()), rpm);
            if (n > 0) sent += source.extract(n);
        }
        return sent;
    }
}
