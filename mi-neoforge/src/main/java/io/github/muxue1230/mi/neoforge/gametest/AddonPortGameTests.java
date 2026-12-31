package io.github.muxue1230.mi.neoforge.gametest;

import io.github.muxue1230.mi.api.MiConstants;
import io.github.muxue1230.mi.api.control.ControlPoint;
import io.github.muxue1230.mi.api.energy.CurrentType;
import io.github.muxue1230.mi.api.energy.EnergyMedium;
import io.github.muxue1230.mi.api.energy.EnergyPort;
import io.github.muxue1230.mi.api.energy.VoltageTier;
import io.github.muxue1230.mi.api.fluid.TemperedFluid;
import io.github.muxue1230.mi.api.machine.DataPointProvider;
import io.github.muxue1230.mi.api.machine.DataPointSink;
import io.github.muxue1230.mi.api.material.PurityGrade;
import io.github.muxue1230.mi.api.port.FluidEndpoint;
import io.github.muxue1230.mi.api.port.ItemEndpoint;
import io.github.muxue1230.mi.api.unit.Temperature;
import io.github.muxue1230.mi.logistics.MiLogistics;
import io.github.muxue1230.mi.machines.MiControl;
import io.github.muxue1230.mi.machines.MiPower;
import io.github.muxue1230.mi.machines.MiTransport;
import io.github.muxue1230.mi.machines.control.NetworkMonitorItem;
import io.github.muxue1230.mi.machines.control.SensorBlock;
import io.github.muxue1230.mi.machines.power.CreativeSourceBlock;
import io.github.muxue1230.mi.machines.power.EnergyEndpoints;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.EnchantingTableBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.function.Predicate;

import static io.github.muxue1230.mi.neoforge.gametest.MultiblockGameTests.check;
import static io.github.muxue1230.mi.neoforge.gametest.MvpGameTests.TEMPLATE;
import static io.github.muxue1230.mi.neoforge.gametest.ProcessGameTests.put;

/** A real block entity with only public port contracts. No mod registration leaks into the release. */
@GameTestHolder(MiConstants.MOD_ID)
@PrefixGameTestTemplate(false)
public final class AddonPortGameTests {
    private AddonPortGameTests() {}

    private static final class Port extends EnchantingTableBlockEntity implements EnergyPort, ItemEndpoint,
            FluidEndpoint, ControlPoint, DataPointProvider {
        EnergyMedium medium = EnergyMedium.ELECTRIC;
        VoltageTier tier = VoltageTier.LV;
        CurrentType current = CurrentType.ANY;
        long energy, capacity = 1000, output, limit = 1000;
        int deposits, withdrawals;
        int stock;
        boolean outlet;
        TemperedFluid fluid = TemperedFluid.EMPTY;
        String label = "rack";

        Port(BlockPos pos, BlockState state) { super(pos, state); }
        public String label() { return label; }
        public void setLabel(String name) { label = name; }
        public double readControl(String field) { return field.equals("COUNT") ? stock : Double.NaN; }
        public void writeDataPoints(DataPointSink sink) {
            sink.put("count", -1L);
            sink.put("Temperature", 49.5);
            sink.put("busy", stock > 0);
            sink.put("kind", "storage");
        }
        public ItemStack insert(ItemStack stack, boolean simulate) {
            if (!stack.is(Items.IRON_INGOT) || outlet) return stack;
            int n = Math.min(5 - stock, stack.getCount());
            if (!simulate) stock += n;
            return stack.copyWithCount(stack.getCount() - n);
        }
        public ItemStack extract(Predicate<ItemStack> filter, int amount, boolean simulate) {
            if (!outlet) return ItemStack.EMPTY;
            int n = Math.min(stock, amount);
            var items = new ItemStack(Items.IRON_INGOT, n);
            if (n <= 0 || !filter.test(items)) return ItemStack.EMPTY;
            if (!simulate) stock -= n;
            return items;
        }
        public int count(Predicate<ItemStack> filter) { return filter.test(new ItemStack(Items.IRON_INGOT)) ? stock : 0; }
        public TemperedFluid offer() { return outlet ? fluid : TemperedFluid.EMPTY; }
        public TemperedFluid take(long amount) {
            long n = Math.min(offer().amount(), amount);
            var taken = fluid.withAmount(n);
            fluid = fluid.withAmount(fluid.amount() - n);
            return taken;
        }
        public long receive(TemperedFluid f, boolean simulate) {
            if (outlet || f.isEmpty()) return 0;
            if (!simulate) fluid = fluid.mix(f);
            return f.amount();
        }
        public EnergyMedium medium() { return medium; }
        public VoltageTier tier() { return tier; }
        public CurrentType currentType() { return current; }
        public long acceptable() { return Math.max(0, capacity - energy); }
        public long available() { return Math.min(energy, output); }
        public long insert(long joules, boolean simulate) {
            long n = Math.min(Math.min(joules, limit), acceptable());
            if (!simulate && n > 0) { energy += n; deposits++; }
            return n;
        }
        public long extract(long joules, boolean simulate) {
            long n = Math.min(Math.min(joules, limit), available());
            if (!simulate && n > 0) { energy -= n; withdrawals++; }
            return n;
        }
    }

    private static Port port(GameTestHelper h, BlockPos pos) {
        var state = Blocks.ENCHANTING_TABLE.defaultBlockState();
        put(h, pos, state);
        var port = new Port(pos, state);
        h.getLevel().setBlockEntity(port);
        return port;
    }

    @GameTest(template = TEMPLATE)
    public static void funnelTransfersBetweenBareItemEndpoints(GameTestHelper h) {
        var funnel = h.absolutePos(new BlockPos(3, 2, 2));
        var from = port(h, funnel.west());
        from.outlet = true;
        from.stock = 13;
        var to = port(h, funnel.east());
        put(h, funnel, MiTransport.FUNNEL.get().defaultBlockState().setValue(BlockStateProperties.FACING, Direction.WEST));
        var sensor = to.getBlockPos().above();
        put(h, sensor, MiControl.INVENTORY_SENSOR.get().defaultBlockState().setValue(BlockStateProperties.FACING, Direction.DOWN));
        h.runAfterDelay(24, () -> {
            check(h, from.stock == 8 && to.stock == 5, "Item port simulation/limits " + from.stock + " -> " + to.stock);
            check(h, ((SensorBlock.SensorBlockEntity) h.getLevel().getBlockEntity(sensor)).read() == 5, "Item endpoint count");
            h.succeed();
        });
    }

    @GameTest(template = TEMPLATE)
    public static void externalFluidSourceWakesAfterThePipeHasGoneIdle(GameTestHelper h) {
        var pipe = h.absolutePos(new BlockPos(3, 2, 2));
        var from = port(h, pipe.west());
        from.outlet = true;
        var to = port(h, pipe.east());
        put(h, pipe, MiLogistics.STEEL_FLUID_PIPE.get().defaultBlockState());
        h.runAfterDelay(16, () -> from.fluid = new TemperedFluid(Fluids.WATER, 500,
                Temperature.ofCelsius(75), 210_000, PurityGrade.HIGH));
        h.runAfterDelay(38, () -> {
            check(h, to.fluid.amount() > 0 && from.fluid.amount() + to.fluid.amount() == 500,
                    "Late fluid offer lost or duplicated: " + to.fluid);
            check(h, to.fluid.purity() == PurityGrade.HIGH && to.fluid.temperature() > Temperature.AMBIENT
                    && to.fluid.pressure() > 0, "Fluid state lost in the pipe");
            h.succeed();
        });
    }

    @GameTest(template = TEMPLATE)
    public static void plcBasicSensorAndMonitorReadPublicDataPoints(GameTestHelper h) {
        var cable = new BlockPos(3, 2, 3);
        var rack = port(h, h.absolutePos(cable.south()));
        rack.stock = 4;
        put(h, h.absolutePos(cable), MiControl.DATA_CABLE.get().defaultBlockState());
        var sensor = rack.getBlockPos().above();
        put(h, sensor, MiControl.TEMPERATURE_SENSOR.get().defaultBlockState().setValue(BlockStateProperties.FACING, Direction.DOWN));
        var plc = PlcGameTests.plc(h, cable.north(), """
                SCAN 1
                VAR qty : INT; active : INT; END_VAR
                qty := rack.count;
                active := rack.busy;
                """);
        plc.setRunning(false);
        var basic = MvpGameTests.controller(h, cable.west(), "IF rack.busy = 1 THEN SIGNAL 13");
        check(h, plc.step(h.getLevel()) && plc.missing().isEmpty() && plc.variables().get("qty") == 4
                && plc.variables().get("active") == 1, "Control or provider read " + plc.variables() + plc.missing());
        check(h, NetworkMonitorItem.dataPoints(rack).contains("kind = storage"), "Text diagnostic not visible");
        check(h, ((SensorBlock.SensorBlockEntity) h.getLevel().getBlockEntity(sensor)).read() == 49.5, "Temperature field");
        h.succeedWhen(() -> h.assertTrue(basic.signal() == 13, "Basic controller missing public field " + basic.missing()));
    }

    @GameTest(template = TEMPLATE)
    public static void lvCableFeedsPublicPortAndIsolatesIncompatibleLoads(GameTestHelper h) {
        var wire = h.absolutePos(new BlockPos(3, 2, 3));
        put(h, wire.west(), MiPower.CREATIVE_GENERATOR.get().defaultBlockState());
        ((CreativeSourceBlock.CreativeSourceBlockEntity) h.getLevel().getBlockEntity(wire.west())).setCurrent(CurrentType.DC);
        put(h, wire, MiPower.LV_CABLE.get().defaultBlockState());
        Port good = port(h, wire.east());
        good.current = CurrentType.DC;
        good.limit = 71;
        Port ac = port(h, wire.north());
        ac.current = CurrentType.AC;
        Port mv = port(h, wire.south());
        mv.tier = VoltageTier.MV;
        Port heat = port(h, wire.above());
        heat.tier = null;
        heat.medium = EnergyMedium.HEAT;
        Port direct = port(h, wire.west(2));
        direct.capacity = 87;
        Port invalid = port(h, wire.west().above());
        invalid.tier = null;
        check(h, EnergyEndpoints.find(h.getLevel(), heat.getBlockPos(), EnergyMedium.ELECTRIC) == null,
                "A heat port appeared on an electrical network");
        h.runAfterDelay(16, () -> {
            check(h, good.energy > 0 && good.energy == 71L * good.deposits && good.deposits <= 2,
                    "LV cable must respect the port limit and solve once per interval: " + good.energy);
            check(h, direct.energy == 87 && direct.deposits == 1, "Adjacent supply failed");
            check(h, ac.energy + mv.energy + heat.energy + invalid.energy == 0, "Wrong voltage, current or medium accepted");
            h.succeed();
        });
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 100)
    public static void publicSourceWakesAnIdleGridAndTracksReplacement(GameTestHelper h) {
        var wire = h.absolutePos(new BlockPos(3, 2, 2));
        var source = port(h, wire.west());
        source.capacity = 0;
        source.output = 500;
        source.limit = 23;
        var sink = port(h, wire.east());
        sink.capacity = 500;
        put(h, wire, MiPower.LV_CABLE.get().defaultBlockState());
        h.runAfterDelay(13, () -> {
            check(h, sink.energy == 0, "Idle port created energy");
            source.energy = 500;
        });
        h.runAfterDelay(32, () -> {
            check(h, sink.energy > 0 && sink.energy <= 46 && 500 - source.energy >= sink.energy
                    && source.withdrawals > 0, "External producer was not debited for delivery");
            var old = sink.energy;
            put(h, wire.east(), Blocks.AIR.defaultBlockState());
            var replacement = port(h, wire.east());
            h.runAfterDelay(16, () -> {
                check(h, replacement.energy > 0 && sink.energy == old, "Stale endpoint after replacement");
                h.succeed();
            });
        });
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 100)
    public static void publicBufferChargesOnlyWithSurplusAndDischargesIntoALoad(GameTestHelper h) {
        var wire = h.absolutePos(new BlockPos(3, 2, 2));
        var battery = port(h, wire.north());
        battery.energy = 100;
        battery.output = 300;
        var load = port(h, wire.east());
        load.capacity = 60;
        put(h, wire, MiPower.LV_CABLE.get().defaultBlockState());
        put(h, wire.west(), MiPower.CREATIVE_GENERATOR.get().defaultBlockState());
        h.runAfterDelay(15, () -> {
            check(h, load.energy == 60 && battery.energy > 100 && battery.withdrawals == 0, "Surplus did not charge storage");
            put(h, wire.west(), Blocks.AIR.defaultBlockState());
            long before = battery.energy;
            load.capacity += 50;
            h.runAfterDelay(15, () -> {
                check(h, load.energy == 110 && before - battery.energy >= 50, "Public storage could not discharge");
                h.succeed();
            });
        });
    }
}
