package io.github.muxue1230.mi.machines.power;

import io.github.muxue1230.mi.api.energy.EnergyMedium;
import io.github.muxue1230.mi.api.energy.VoltageTier;
import io.github.muxue1230.mi.machines.MiPower;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

/** Normal electric cables and heat pipes. Superconductors and breakers keep their special rules. */
public final class ServiceLineBlock extends LineBlock implements EntityBlock {
    public ServiceLineBlock(Properties properties, EnergyMedium medium, @Nullable VoltageTier tier, double ohms) {
        super(properties, medium, tier, ohms);
    }

    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new Section(pos, state);
    }

    public static final class Section extends ServiceEntity {
        // Stock conductor only. A fitted material profile owns its own heat reservoir.
        private double excess, measuredAmps;
        private long updated = -1;

        private double cooled(long now) {
            return updated < 0 || now < updated ? 0 : excess * Math.exp(-(now - updated) / 1200.0);
        }

        double limit(long now) {
            return Math.clamp(1 - (cooled(now) - 45) / 140, .55, 1);
        }

        void dissipate(long now, double joules, double amps, double ohms, double nominalAmps) {
            if (service.rating() != null) return;
            // One minute time constant. At rated current a standard cable approaches a 65 K rise.
            double capacity = Math.max(.001, ohms * nominalAmps * nominalAmps * 60 / 65);
            excess = Math.min(250, cooled(now) + Math.max(0, joules) / capacity);
            measuredAmps = amps;
            updated = now;
        }

        public double celsius(long now) {
            return service.rating() != null ? service.temperature(now)
                    : io.github.muxue1230.mi.api.unit.Temperature.toCelsius(io.github.muxue1230.mi.api.unit.Temperature.AMBIENT) + cooled(now);
        }

        public double amps(long now) {
            if (service.rating() != null) return service.lastCurrent(now);
            return updated >= 0 && now >= updated && now - updated <= 10 ? measuredAmps : 0;
        }

        @Override protected void saveAdditional(net.minecraft.nbt.CompoundTag tag, net.minecraft.core.HolderLookup.Provider registries) {
            super.saveAdditional(tag, registries);
            if (cooled(now()) > .01) {
                tag.putDouble("cable_rise", excess);
                tag.putLong("cable_time", updated);
            }
        }

        @Override protected void loadAdditional(net.minecraft.nbt.CompoundTag tag, net.minecraft.core.HolderLookup.Provider registries) {
            super.loadAdditional(tag, registries);
            double temp = tag.getDouble("cable_rise");
            excess = Double.isFinite(temp) ? Math.clamp(temp, 0, 250) : 0;
            updated = tag.contains("cable_time") ? tag.getLong("cable_time") : -1;
            measuredAmps = 0;
        }

        public Section(BlockPos pos, BlockState state) {
            super(MiPower.LINE_SECTION.get(), pos, state);
        }
    }
}
