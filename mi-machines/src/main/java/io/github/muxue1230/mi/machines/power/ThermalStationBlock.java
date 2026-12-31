package io.github.muxue1230.mi.machines.power;

import io.github.muxue1230.mi.api.energy.EnergyMedium;
import io.github.muxue1230.mi.api.energy.VoltageTier;
import io.github.muxue1230.mi.api.fluid.FluidProperties;
import io.github.muxue1230.mi.api.fluid.TemperedFluid;
import io.github.muxue1230.mi.api.port.FluidEndpoint;
import io.github.muxue1230.mi.api.unit.Temperature;
import io.github.muxue1230.mi.api.unit.Units;
import io.github.muxue1230.mi.core.block.BlockProfile;
import io.github.muxue1230.mi.core.gui.GuiWriter;
import io.github.muxue1230.mi.logistics.fluid.FluidPropertiesManager;
import io.github.muxue1230.mi.logistics.fluid.FluidThermal;
import io.github.muxue1230.mi.logistics.fluid.HeatExchange;
import io.github.muxue1230.mi.logistics.fluid.TemperedTank;
import io.github.muxue1230.mi.logistics.pipe.FluidNetworks;
import io.github.muxue1230.mi.logistics.pipe.PipeBlock;
import io.github.muxue1230.mi.logistics.port.PortViews;
import io.github.muxue1230.mi.machines.MiFluids;
import io.github.muxue1230.mi.machines.MiPower;
import io.github.muxue1230.mi.machines.transport.HandlingBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import org.jetbrains.annotations.Nullable;

/** Independent primary and service circuits. Flow follows the arrow, service travels right to left. */
public final class ThermalStationBlock extends HandlingBlock {
    public enum Kind {
        PLATE, HEADER, CONDENSER, TOWER, PUMP;
        boolean dual() { return this != HEADER && this != TOWER; }
        boolean electric() { return this == TOWER || this == PUMP; }
    }
    private final Kind kind;
    public ThermalStationBlock(Properties props, Kind kind) {
        super(props, switch (kind) {
            case PLATE -> BlockProfile.facing(
                    box(0,0,0,16,2,16), box(5,5,0,11,11,2), box(5,5,14,11,11,16),
                    box(0,5,5,2,11,11), box(14,5,5,16,11,11), box(2,2,2,14,13,4),
                    box(2,2,12,14,13,14), box(2,3,4,14,12,12), box(3,2,4,13,14,5),
                    box(3,2,6,13,14,7), box(3,2,8,13,14,9), box(3,2,10,13,14,11),
                    box(5,13,2,11,14,4));
            case HEADER -> BlockProfile.facing(
                    box(0,0,0,16,2,16), box(5,5,0,11,11,2), box(5,5,14,11,11,16),
                    box(0,5,5,2,11,11), box(14,5,5,16,11,11), box(2,4,2,14,12,14),
                    box(3,2,3,5,4,13), box(11,2,3,13,4,13), box(3,12,4,6,15,7),
                    box(9,12,8,12,15,11), box(6,12,2,10,13,6));
            case CONDENSER -> BlockProfile.facing(
                    box(0,0,0,16,2,16), box(5,5,0,11,11,2), box(5,5,14,11,11,16),
                    box(0,5,5,2,11,11), box(14,5,5,16,11,11), box(2,2,2,14,12,14),
                    box(3,12,3,13,13,13), box(3,13,3,4,15,13), box(6,13,3,7,15,13),
                    box(9,13,3,10,15,13), box(12,13,3,13,15,13), box(5,12,1,11,13,3));
            case TOWER -> BlockProfile.facing(
                    box(0,0,0,16,2,16), box(5,5,0,11,11,2), box(5,5,14,11,11,16),
                    box(2,2,2,14,6,14), box(3,6,2,13,11,14), box(4,11,4,12,13,12),
                    box(2,13,2,14,15,14), box(5,11,1,11,12,4));
            case PUMP -> BlockProfile.facing(
                    box(0,0,0,16,2,16), box(5,5,0,11,11,2), box(5,5,14,11,11,16),
                    box(0,5,5,2,11,11), box(14,5,5,16,11,11), box(2,2,2,14,13,14),
                    box(3,13,3,8,15,13), box(9,13,3,13,15,13), box(5,12,1,11,13,2),
                    box(11,7,1,14,11,2));
        });
        this.kind = kind;
    }
    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new Station(pos, state); }

    @Override protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moving) {
        super.onPlace(state, level, pos, old, moving);
        if (level instanceof ServerLevel sl && old != state) FluidNetworks.invalidateCached(sl, pos);
    }

    @Override protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moving) {
        if (level instanceof ServerLevel sl && next != state) FluidNetworks.invalidateCached(sl, pos);
        super.onRemove(state, level, pos, next, moving);
    }

    public static final class Station extends Drive implements FluidEndpoint.Sided, EnergyEndpoints.Multi {
        private static final int BATCH_TICKS = 5;
        private static final int BUFFER = 16_000;
        private static final long HEAT_BUFFER = 120_000;
        private final Kind kind;
        private final Socket feed, product, service, returned;
        private final EnergyEndpoint heatPort = new RecoveredHeat();
        private final boolean cascade;
        private int target = 5;
        private boolean reduce, bypass;
        private long heat, evaporated, flow, watts, inputWatts;
        private double latent;

        public Station(BlockPos pos, BlockState state) {
            super(MiPower.THERMAL_STATION_ENTITY.get(), pos, state, 0);
            kind = ((ThermalStationBlock) state.getBlock()).kind;
            cascade = state.is(MiPower.CASCADE_HEAT_PUMP.get());
            feed = new Socket(true, kind == Kind.HEADER ? 64_000 : BUFFER);
            product = new Socket(false, BUFFER);
            service = new Socket(true, BUFFER);
            returned = new Socket(false, BUFFER);
        }

        @Override public @Nullable Container guiContainer() { return null; }
        @Override protected int capacity() { return cascade ? 48_000 : kind == Kind.PUMP ? 24_000 : kind == Kind.TOWER ? 4000 : 0; }
        @Override public @Nullable EnergyEndpoint endpoint(EnergyMedium medium) {
            if (kind == Kind.HEADER && medium.equals(EnergyMedium.HEAT)) return heatPort;
            return medium.equals(EnergyMedium.ELECTRIC) && kind.electric() ? this : null;
        }

        @Override public @Nullable FluidEndpoint endpoint(Direction side) {
            if (side == null || side.getAxis().isVertical()) return null;
            if (side == facing().getOpposite()) return feed;
            if (side == facing() || kind == Kind.HEADER) return product;
            if (!kind.dual()) return null;
            return side == facing().getClockWise() ? service : returned;
        }

        private boolean valid(Fluid fluid, boolean primary) {
            if (fluid == Fluids.EMPTY) return false;
            return switch (kind) {
                case PLATE -> true;
                case HEADER -> fluid == MiFluids.HIGH_PRESSURE_STEAM.get() || fluid == MiFluids.LOW_PRESSURE_STEAM.get();
                case CONDENSER -> primary ? fluid == MiFluids.EXHAUST_STEAM.get() : fluid == Fluids.WATER;
                case PUMP -> fluid == Fluids.WATER || primary && fluid == MiFluids.BRINE.get();
                case TOWER -> fluid == Fluids.WATER;
            };
        }

        private final class Socket extends TemperedTank implements FluidEndpoint {
            private final boolean inlet;
            Socket(boolean inlet, long capacity) {
                super(capacity);
                this.inlet = inlet;
                setOnChange(Station.this::setChanged);
            }
            @Override public TemperedFluid offer() { return inlet ? TemperedFluid.EMPTY : content(); }
            @Override public TemperedFluid take(long n) { return inlet ? TemperedFluid.EMPTY : drain(null, n, false); }
            @Override public long receive(TemperedFluid f, boolean simulate) {
                if (!inlet || !enabled || f.isEmpty() || !valid(f.fluid(), this == feed)) return 0;
                return fill(f, simulate);
            }
            @Override public long backPressure() {
                return !isEmpty() && props(fluid()).gaseous()
                        ? Math.max(Units.ATMOSPHERE_PA, content().pressure()) : Units.ATMOSPHERE_PA;
            }
            void push(ServerLevel level, Direction side) {
                if (isEmpty()) return;
                BlockPos pos = worldPosition.relative(side);
                if (!level.isLoaded(pos)) return;
                if (level.getBlockState(pos).getBlock() instanceof PipeBlock) {
                    FluidNetworks.get(level).activate(pos);
                    return;
                }
                var dest = PortViews.fluid(level.getBlockEntity(pos), side.getOpposite());
                if (dest == null || content().pressure() + pumpHead() <= dest.backPressure()) return;
                long n = dest.receive(content(), true);
                if (n > 0) take(dest.receive(content().withAmount(Math.min(n, amount())), false));
            }
        }

        private final class RecoveredHeat implements EnergyEndpoint {
            @Override public EnergyMedium medium() { return EnergyMedium.HEAT; }
            @Override public @Nullable VoltageTier tier() { return null; }
            @Override public boolean isProducer() { return true; }
            @Override public long available() { return heat; }
            @Override public long extract(long requested) {
                long n = Math.clamp(requested, 0L, heat);
                if (n > 0) { heat -= n; setChanged(); }
                return n;
            }
            @Override public long demand() { return 0; }
            @Override public long accept(long j, double rpm) { return 0; }
        }

        @Override protected void tick(ServerLevel level) {
            if (heat > 0) LineNetworks.get(level).pump(worldPosition, EnergyMedium.HEAT);
            if ((level.getGameTime() + worldPosition.asLong()) % BATCH_TICKS != 0) return;
            flow = watts = inputWatts = 0;
            status = enabled ? process(level) : 0;
            product.push(level, facing());
            if (kind == Kind.HEADER) {
                product.push(level, facing().getClockWise());
                product.push(level, facing().getCounterClockWise());
            } else if (kind.dual()) returned.push(level, facing().getCounterClockWise());
        }

        private static FluidProperties props(Fluid fluid) { return FluidPropertiesManager.INSTANCE.get(fluid); }
        private static int c(int degrees) { return Temperature.ofCelsius(degrees); }
        private static int floor(Fluid fluid) {
            if (fluid == Fluids.WATER) return c(1);
            if (fluid == MiFluids.BRINE.get()) return c(-20);
            var p = props(fluid);
            return Math.max(1, p.gaseous() ? p.boilingPoint() + 1 : p.freezingPoint() + 1);
        }
        private static int ceiling(Fluid fluid) {
            if (fluid == Fluids.WATER || fluid == MiFluids.BRINE.get()) return c(95);
            var p = props(fluid);
            return p.boilingPoint() > 0 && !p.gaseous() ? p.boilingPoint() - 1 : c(1800);
        }

        // A pass commits to internal tanks only. Both destinations are checked before any drain or work.
        private int process(ServerLevel level) {
            if (feed.isEmpty()) return 1;
            if (kind.dual() && service.isEmpty()) return 2;
            if (product.space() == 0 || kind.dual() && returned.space() == 0) return 3;
            return switch (kind) {
                case TOWER -> cool(level);
                case HEADER -> distribute();
                case CONDENSER -> condense();
                case PUMP, PLATE -> transfer();
            };
        }

        private int commit(long n, TemperedFluid a, TemperedFluid b, long work, double joules) {
            if (work > energy) return 4;
            if (product.fill(a, true) != a.amount() || returned.fill(b, true) != b.amount()) return 3;
            feed.drain(null, n, false);
            service.drain(null, b.amount(), false);
            product.fill(a, false);
            returned.fill(b, false);
            energy -= work;
            moved += n;
            flow = n * (20 / BATCH_TICKS);
            watts = Math.round(joules * (20 / BATCH_TICKS));
            inputWatts = work * (20 / BATCH_TICKS);
            setChanged();
            return 7;
        }

        private int distribute() {
            long n = Math.min(1000, Math.min(feed.amount(), product.space()));
            var steam = feed.content().withAmount(n);
            long recovered = 0;
            if (reduce && steam.fluid() == MiFluids.HIGH_PRESSURE_STEAM.get()) {
                // The 3 -> 2 kJ/mB grade change releases at most 600 J/mB into the heat bus.
                // The regulator can still vent unused heat when its buffer fills.
                recovered = Math.min(HEAT_BUFFER - heat, n * 600);
                steam = new TemperedFluid(MiFluids.LOW_PRESSURE_STEAM.get(), n,
                        Math.min(steam.temperature(), c(180)), Math.min(steam.pressure(), Units.bar(10)), steam.purity());
            }
            int result = commit(n, steam, TemperedFluid.EMPTY, 0, recovered);
            if (result == 7) heat += recovered;
            return result;
        }

        private int transfer() {
            long batch = cascade ? 500 : 250;
            long a = Math.min(batch, Math.min(feed.amount(), product.space()));
            long b = Math.min(batch, Math.min(service.amount(), returned.space()));
            var left = feed.content().withAmount(a);
            var right = service.content().withAmount(b);
            if (bypass) return commit(a, left, right, 0, 0);
            if (kind == Kind.PUMP && energy == 0) return 4;
            double ca = FluidThermal.heatCapacity(a, props(left.fluid()));
            double cb = FluidThermal.heatCapacity(b, props(right.fluid()));
            var pass = kind == Kind.PUMP
                    ? HeatExchange.pump(left.temperature(), right.temperature(), ca, cb, Math.max(c(target), floor(left.fluid())),
                            ceiling(right.fluid()), Math.min(cascade ? 12_000 : 6000, energy), cascade)
                    : HeatExchange.passive(left.temperature(), right.temperature(), ca, cb,
                            floor(left.fluid()), ceiling(right.fluid()), .82, 45_000);
            if (!pass.transferred()) return 5;
            return commit(a, left.withTemperature(pass.source()), right.withTemperature(pass.sink()),
                    pass.electrical(), pass.delivered());
        }

        private int condense() {
            // Six cooling-water units per unit of exhaust. Service water never enters the boiler circuit.
            if (service.amount() < 6) return 2;
            if (returned.space() < 6) return 3;
            long n = Math.min(125, Math.min(feed.amount(), product.space()));
            n = Math.min(n, Math.min(service.amount(), returned.space()) / 6);
            double ca = FluidThermal.heatCapacity(n * 6, props(Fluids.WATER));
            int rise = (int) Math.floor(550 * n * 10 / ca);
            int outlet = service.temperature() + rise;
            int condensate = Math.max(c(45), service.temperature() + 20);
            if (outlet > c(95) || outlet >= Math.min(c(100), feed.temperature()) || condensate > c(95)) return 5;
            var water = new TemperedFluid(Fluids.WATER, n, condensate).withPurity(feed.content().purity());
            return commit(n, water, service.content().withAmount(6 * n).withTemperature(outlet), 0, ca * rise / 10);
        }

        private int cool(ServerLevel level) {
            if (!level.getBlockState(worldPosition.above()).isAir()) return 6;
            long n = Math.min(1000, Math.min(feed.amount(), product.space()));
            int delta = Math.min(350, Math.max(0, feed.temperature() - c(25)));
            if (delta == 0) return commit(n, feed.content().withAmount(n), TemperedFluid.EMPTY, 0, 0);
            long work = (n + 7) / 8;
            double q = FluidThermal.heatCapacity(n, props(Fluids.WATER)) * delta / 10;
            // Carry fractional evaporation through saves and tiny batches.
            double total = latent + q;
            long loss = Math.min(n, (long) Math.floor(total / 2230));
            var water = feed.content().withTemperature(feed.temperature() - delta).withAmount(n - loss);
            int result = commit(n, water, TemperedFluid.EMPTY, work, q);
            if (result == 7) {
                evaporated += loss;
                latent = total - loss * 2230;
            }
            return result;
        }

        @Override public double readControl(String field) {
            return switch (field) {
                case "IN" -> feed.amount();
                case "OUT" -> product.amount();
                case "IN_TEMP" -> Temperature.toCelsius(feed.temperature());
                case "OUT_TEMP" -> Temperature.toCelsius(product.temperature());
                case "PRESSURE" -> product.content().pressure();
                case "FLOW" -> flow;
                case "THERMAL_W" -> watts;
                case "POWER" -> inputWatts;
                case "SERVICE_IN" -> service.amount();
                case "SERVICE_OUT" -> returned.amount();
                case "SERVICE_TEMP" -> Temperature.toCelsius(returned.temperature());
                case "HEAT" -> heat;
                case "EVAPORATED" -> evaporated;
                case "TARGET" -> target;
                case "REDUCE" -> reduce ? 1 : 0;
                case "BYPASS" -> bypass ? 1 : 0;
                default -> super.readControl(field);
            };
        }
        @Override public boolean writeControl(String field, double value) {
            if (!Double.isFinite(value)) return false;
            if (field.equals("TARGET") && kind == Kind.PUMP) target = Math.clamp((int) Math.round(Math.clamp(value, -20, 85)), -20, 85);
            else if (field.equals("REDUCE") && kind == Kind.HEADER) reduce = value > 0;
            else if (field.equals("BYPASS") && (kind == Kind.PUMP || kind == Kind.PLATE)) bypass = value > 0;
            else return super.writeControl(field, value);
            setChanged();
            return true;
        }

        private static Component msg(String key, Object... args) { return Component.translatable("mi.thermal." + key, args); }
        private static void gauge(GuiWriter out, String key, TemperedTank tank) {
            var f = tank.content();
            out.fluid(msg(key), f.fluid(), f.amount(), tank.capacity(), f.temperature(), f.pressure());
        }
        @Override public void writeGui(GuiWriter out) {
            out.tab(msg("process"));
            out.line(msg("status." + (enabled ? status : 0)));
            gauge(out, "in", feed);
            gauge(out, "out", product);
            out.value(msg("rate"), flow + " mB/s");
            out.value(msg("thermal"), watts + " W");
            if (kind == Kind.HEADER) out.value(msg("heat"), heat + " J");
            if (kind == Kind.TOWER) out.value(msg("loss"), evaporated + " mB");
            if (kind.dual()) {
                out.tab(msg("service"));
                gauge(out, "service_in", service);
                gauge(out, "service_out", returned);
                if (kind == Kind.CONDENSER) out.line(msg("ratio"));
                if (kind == Kind.PUMP && inputWatts > 0)
                    out.value(Component.literal("COP"), Double.toString(Math.round(watts * 100.0 / inputWatts) / 100.0));
            }
            out.tab(msg("control"));
            out.button(0, msg(enabled ? "stop" : "start"));
            if (kind.electric()) {
                out.value(msg("input"), inputWatts + " W");
                out.value(msg("buffer"), energy + " J");
            }
            if (kind == Kind.HEADER) out.button(1, msg(reduce ? "reduce" : "straight"));
            if (kind == Kind.PUMP || kind == Kind.PLATE) out.button(2, msg(bypass ? "bypass" : "exchange"));
            if (kind == Kind.PUMP) {
                out.value(msg("setpoint"), target + " °C");
                out.button(3, Component.literal("−5 °C"));
                out.button(4, Component.literal("+5 °C"));
            }
            out.value(msg("total"), moved + " mB");
            labelEditor(out);
            out.tab(msg("hookup"));
            String type = kind.name().toLowerCase(java.util.Locale.ROOT);
            out.line(msg(type + ".feed"));
            out.line(msg(type + ".out"));
            out.line(msg(type + ".utility"));
            out.line(msg(type + ".limit"));
        }

        @Override public boolean guiButton(ServerPlayer player, int id) {
            if (!canEdit(player)) return false;
            return switch (id) {
                case 1 -> writeControl("REDUCE", reduce ? 0 : 1);
                case 2 -> writeControl("BYPASS", bypass ? 0 : 1);
                case 3, 4 -> writeControl("TARGET", target + (id == 3 ? -5 : 5));
                default -> super.guiButton(player, id);
            };
        }

        @Override public void writeConfig(CompoundTag t, HolderLookup.Provider r) {
            super.writeConfig(t, r);
            if (kind == Kind.PUMP) t.putInt("target", target);
            if (kind == Kind.HEADER) t.putBoolean("reduce", reduce);
            if (kind == Kind.PUMP || kind == Kind.PLATE) t.putBoolean("bypass", bypass);
        }
        @Override public void readConfig(CompoundTag t, HolderLookup.Provider r) {
            super.readConfig(t, r);
            target = t.contains("target") ? Math.clamp(t.getInt("target"), -20, 85) : 5;
            reduce = kind == Kind.HEADER && t.getBoolean("reduce");
            bypass = (kind == Kind.PUMP || kind == Kind.PLATE) && t.getBoolean("bypass");
        }
        @Override protected void saveAdditional(CompoundTag t, HolderLookup.Provider r) {
            super.saveAdditional(t, r);
            t.put("feed", feed.save());
            t.put("product", product.save());
            if (kind.dual()) {
                t.put("service", service.save());
                t.put("return", returned.save());
            }
            if (kind == Kind.HEADER) t.putLong("heat", heat);
            if (kind == Kind.TOWER) {
                t.putDouble("latent", latent);
                t.putLong("evaporated", evaporated);
            }
        }
        @Override protected void loadAdditional(CompoundTag t, HolderLookup.Provider r) {
            super.loadAdditional(t, r);
            if (t.getBoolean(CONFIG_ONLY_KEY)) return;
            feed.load(t.getCompound("feed"));
            product.load(t.getCompound("product"));
            service.load(t.getCompound("service"));
            returned.load(t.getCompound("return"));
            heat = Math.clamp(t.getLong("heat"), 0L, HEAT_BUFFER);
            double remainder = t.getDouble("latent");
            latent = remainder >= 0 && remainder < 2230 ? remainder : 0;
            evaporated = Math.max(0, t.getLong("evaporated"));
        }
    }
}
