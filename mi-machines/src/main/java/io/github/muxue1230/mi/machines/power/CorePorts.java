package io.github.muxue1230.mi.machines.power;

import io.github.muxue1230.mi.api.energy.CurrentType;
import io.github.muxue1230.mi.api.energy.EnergyMedium;
import io.github.muxue1230.mi.api.energy.EnergyPort;
import io.github.muxue1230.mi.api.energy.VoltageTier;
import io.github.muxue1230.mi.api.port.FluidEndpoint;
import io.github.muxue1230.mi.api.port.ItemEndpoint;
import io.github.muxue1230.mi.api.port.PortApi;
import io.github.muxue1230.mi.logistics.port.PortViews;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import org.jetbrains.annotations.Nullable;

/** Public contacts are short-lived. A removed terminal or a changed face cannot act on its replacement. */
public enum CorePorts implements PortApi {
    INSTANCE;

    @Override public @Nullable ItemEndpoint item(ServerLevel level, BlockPos pos, Direction side) {
        return level.isLoaded(pos) ? PortViews.item(level.getBlockEntity(pos), side) : null;
    }

    @Override public @Nullable FluidEndpoint fluid(ServerLevel level, BlockPos pos, Direction side) {
        return level.isLoaded(pos) ? PortViews.fluid(level.getBlockEntity(pos), side) : null;
    }

    @Override public @Nullable EnergyPort energy(ServerLevel level, BlockPos pos, EnergyMedium medium, Direction side) {
        if (side == null) return null;
        var endpoint = EnergyEndpoints.find(level, pos, medium, side);
        if (endpoint == null) return null;
        if (medium.equals(EnergyMedium.MECHANICAL)) return new Shaft(level, pos, side, endpoint);
        if (endpoint.isStorage()) return new Storage(level, pos, side, endpoint);
        return new Contact(level, pos, side, endpoint);
    }

    private static class Contact implements EnergyPort {
        private final ServerLevel level;
        private final BlockPos pos;
        private final Direction side;
        final EnergyEndpoint endpoint;

        Contact(ServerLevel level, BlockPos pos, Direction side, EnergyEndpoint endpoint) {
            this.level = level;
            this.pos = pos.immutable();
            this.side = side;
            this.endpoint = endpoint;
        }

        final boolean valid() {
            return EnergyEndpoints.same(endpoint, EnergyEndpoints.find(level, pos, medium(), side));
        }

        @Override public EnergyMedium medium() { return endpoint.medium(); }
        @Override public @Nullable VoltageTier tier() { return endpoint.tier(); }
        @Override public CurrentType currentType() { return endpoint.currentType(); }
        @Override public long acceptable() {
            return valid() && !endpoint.isProducer() ? Math.max(0, endpoint.demand()) : 0;
        }
        @Override public long available() {
            return valid() && (endpoint.isProducer() || endpoint.isStorage()) ? Math.max(0, endpoint.available()) : 0;
        }
        @Override public long insert(long joules, boolean simulate) {
            if (joules <= 0 || !valid() || endpoint.isProducer()) return 0;
            long n = EnergyEndpoints.quoteInput(endpoint, joules);
            if (simulate || n <= 0) return n;
            return Math.clamp(endpoint.accept(n, this instanceof Shaft shaft ? shaft.incomingRpm : 0), 0, n);
        }
        @Override public long extract(long joules, boolean simulate) {
            if (joules <= 0 || !valid() || !(endpoint.isProducer() || endpoint.isStorage())) return 0;
            long n = EnergyEndpoints.quoteOutput(endpoint, joules);
            return simulate || n <= 0 ? n : Math.clamp(endpoint.extract(n), 0, n);
        }
    }

    private static final class Storage extends Contact implements EnergyPort.Storage {
        Storage(ServerLevel level, BlockPos pos, Direction side, EnergyEndpoint endpoint) {
            super(level, pos, side, endpoint);
        }
    }

    private static final class Shaft extends Contact implements EnergyPort.Rotary {
        private double incomingRpm;

        Shaft(ServerLevel level, BlockPos pos, Direction side, EnergyEndpoint endpoint) {
            super(level, pos, side, endpoint);
        }

        @Override public double rpm() { return valid() ? endpoint.rpm() : 0; }
        @Override public long ratedPower() { return valid() ? endpoint.ratedPower() : 0; }
        @Override public double maxTorque() { return valid() ? endpoint.maxTorque() : 0; }
        @Override public double loadTorque() { return valid() ? endpoint.loadTorque() : 0; }
        @Override public void onLoad(double torque) {
            if (valid() && Double.isFinite(torque) && torque >= 0) endpoint.onLoad(torque);
        }
        @Override public void onRotation(double rpm) {
            incomingRpm = Double.isFinite(rpm) ? Math.max(0, rpm) : 0;
            if (valid() && !endpoint.isProducer() && endpoint.demand() <= 0) endpoint.accept(0, incomingRpm);
        }
    }
}
