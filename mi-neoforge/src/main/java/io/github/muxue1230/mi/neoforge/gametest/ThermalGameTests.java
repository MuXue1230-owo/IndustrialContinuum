package io.github.muxue1230.mi.neoforge.gametest;

import io.github.muxue1230.mi.api.MiConstants;
import io.github.muxue1230.mi.api.energy.EnergyMedium;
import io.github.muxue1230.mi.api.fluid.TemperedFluid;
import io.github.muxue1230.mi.api.material.PurityGrade;
import io.github.muxue1230.mi.api.unit.Temperature;
import io.github.muxue1230.mi.api.unit.Units;
import io.github.muxue1230.mi.logistics.MiLogistics;
import io.github.muxue1230.mi.logistics.pipe.FluidNetworks;
import io.github.muxue1230.mi.logistics.port.FluidPortBlockEntity;
import io.github.muxue1230.mi.machines.MiBlocks;
import io.github.muxue1230.mi.machines.MiFluids;
import io.github.muxue1230.mi.machines.logic.GasTurbineLogic;
import io.github.muxue1230.mi.machines.logic.ProcessMachineLogic;
import io.github.muxue1230.mi.machines.logic.SteamTurbineLogic;
import io.github.muxue1230.mi.machines.MiPower;
import io.github.muxue1230.mi.machines.power.EnergyPortBlockEntity;
import io.github.muxue1230.mi.machines.power.ThermalStationBlock.Station;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import static io.github.muxue1230.mi.neoforge.gametest.MultiblockGameTests.build;
import static io.github.muxue1230.mi.neoforge.gametest.MultiblockGameTests.check;
import static io.github.muxue1230.mi.neoforge.gametest.MvpGameTests.fluidIn;
import static io.github.muxue1230.mi.neoforge.gametest.MvpGameTests.fluidOut;
import static io.github.muxue1230.mi.neoforge.gametest.MvpGameTests.form;
import static io.github.muxue1230.mi.neoforge.gametest.MvpGameTests.reason;
import static io.github.muxue1230.mi.neoforge.gametest.ProcessGameTests.at;
import static io.github.muxue1230.mi.neoforge.gametest.ProcessGameTests.place;
import static net.minecraft.core.Direction.*;

@GameTestHolder(MiConstants.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ThermalGameTests {
    private static final String TEMPLATE = "empty_9x9";
    private static TemperedFluid water(long n, double degrees) {
        return new TemperedFluid(Fluids.WATER, n, Temperature.ofCelsius(degrees));
    }
    private static Station station(GameTestHelper h, BlockPos pos, Block block, Direction facing) {
        MultiblockGameTests.keepTicking(h);
        h.getLevel().setBlock(pos, block.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, facing), 3);
        return (Station) h.getLevel().getBlockEntity(pos);
    }

    @GameTest(template = TEMPLATE, batch = IndustrialGameTests.BATCH)
    public static void retrofitLiningReducesOnlyShellLoss(GameTestHelper h) {
        var ctrl = new BlockPos(4, 1, 2);
        var b = build(h, "large_boiler", ctrl, NORTH, new int[0]);
        form(h, b, "old boiler");
        int start = Temperature.ofCelsius(410);
        var old = (ProcessMachineLogic) b.logic();
        old.setTemperature(start);
        old.tickWhenStopped(b.context(), 2400);
        int plainLoss = start - old.temperature();
        b.dismantle();
        var base = h.absolutePos(ctrl);
        for (var pos : BlockPos.betweenClosed(base.offset(-2, -1, 0), base.offset(2, 1, 4))) {
            // Keep Q (the five optional port seats) unmodified.
            if (pos.getY() == base.getY() && (pos.getZ() == base.getZ() ||
                    pos.getZ() == base.getZ() + 4 && pos.getX() == base.getX())) continue;
            if (h.getLevel().getBlockState(pos).is(MiBlocks.REFRACTORY_BRICKS.get()))
                h.getLevel().setBlockAndUpdate(pos, MiBlocks.THERMAL_BARRIER_BRICKS.get().defaultBlockState());
        }
        form(h, b, "lined boiler");
        var lined = (ProcessMachineLogic) b.logic();
        lined.setTemperature(start);
        lined.tickWhenStopped(b.context(), 2400);
        int linedLoss = start - lined.temperature();
        check(h, linedLoss > .64 * plainLoss && linedLoss < .72 * plainLoss, "cooling " + plainLoss + " -> " + linedLoss);
        h.succeed();
    }

    @GameTest(template = TEMPLATE, batch = IndustrialGameTests.BATCH, timeoutTicks = 160)
    public static void gasTurbineGainsEightPercentWithPrecisionShaft(GameTestHelper h) {
        var p = new BlockPos(4, 2, 1);
        var t = build(h, "gas_turbine", p, NORTH, new int[]{1});
        var gas = fluidIn(h, p, -1, 0, 0);
        var exhaust = fluidOut(h, p, 1, 0, 0);
        var mv = place(h, at(h, p, NORTH, -1, 0, 4), MiPower.MV_ENERGY_OUTPUT_PORT.get(), EnergyPortBlockEntity.class);
        balance(h, p, 3);
        form(h, t, "precision gas turbine");
        gas.tank().fill(new TemperedFluid(MiFluids.NATURAL_GAS.get(), 4000, Temperature.AMBIENT), false);
        h.onEachTick(() -> mv.draw(Long.MAX_VALUE));
        var logic = (GasTurbineLogic) t.logic();
        h.succeedWhen(() -> check(h, logic.power() > 300_000 && logic.power() < 305_000
                && exhaust.tank().fluid() == MiFluids.HOT_EXHAUST.get(), "gas output " + logic.power() + " " + reason(t)));
    }

    @GameTest(template = TEMPLATE, batch = IndustrialGameTests.BATCH)
    public static void cascadeChillsTheSameBrineWithLessEnergy(GameTestHelper h) {
        var p = h.absolutePos(new BlockPos(2, 2, 2));
        var original = station(h, p, MiPower.INDUSTRIAL_HEAT_PUMP.get(), NORTH);
        var upgrade = station(h, p.east(4), MiPower.CASCADE_HEAT_PUMP.get(), NORTH);
        for (var pump : java.util.List.of(original, upgrade)) {
            pump.writeControl("TARGET", -10);
            pump.endpoint(SOUTH).receive(new TemperedFluid(MiFluids.BRINE.get(), 100, Temperature.ofCelsius(10)), false);
            pump.endpoint(EAST).receive(water(100, 25), false);
            pump.accept(20_000, 0);
        }
        h.runAfterDelay(16, () -> {
            long normal = 20_000 - Math.round(original.readControl("ENERGY"));
            long reduced = 20_000 - Math.round(upgrade.readControl("ENERGY"));
            check(h, reduced > 0 && reduced < normal && original.endpoint(NORTH).take(100).temperature()
                    == Temperature.ofCelsius(-10) && upgrade.endpoint(NORTH).take(100).temperature() == Temperature.ofCelsius(-10),
                    "compressor work " + normal + " / " + reduced);
            var reject = upgrade.endpoint(WEST).take(100);
            check(h, reject.amount() == 100 && (reject.temperature() - Temperature.ofCelsius(25)) * 41.86 <= 7920 + reduced,
                    "hot side gained more than extracted heat and compressor work");
            h.succeed();
        });
    }

    private static void balance(GameTestHelper h, BlockPos ctrl, int shafts) {
        for (int z = 1; z <= shafts; z++) {
            var p = at(h, ctrl, NORTH, 0, 0, z);
            check(h, h.getLevel().getBlockState(p).is(MiBlocks.TURBINE_ROTOR.get()), "missing shaft " + z);
            h.getLevel().setBlockAndUpdate(p, MiBlocks.PRECISION_TURBINE_ROTOR.get().defaultBlockState());
        }
    }

    @GameTest(template = TEMPLATE, batch = IndustrialGameTests.BATCH, timeoutTicks = 520)
    public static void supercriticalBoilerPaysBothInputsAndRunsTurbineThroughPipe(GameTestHelper h) {
        var boiler = new BlockPos(1, 2, 1);
        var b = build(h, "once_through_boiler", boiler, NORTH, new int[0]);
        var feed = fluidIn(h, boiler, 1, 0, 0);
        var steam = fluidOut(h, boiler, -1, 0, 0);
        var heat = place(h, at(h, boiler, NORTH, 0, 0, 3), MiPower.HEAT_PORT.get(), EnergyPortBlockEntity.class);
        var pump = place(h, at(h, boiler, NORTH, 0, 1, 3), MiPower.MV_ENERGY_PORT.get(), EnergyPortBlockEntity.class);
        form(h, b, "once-through boiler");
        var ctrl = new BlockPos(5, 2, 1);
        var t = build(h, "steam_turbine", ctrl, NORTH, new int[]{1});
        var inlet = fluidIn(h, ctrl, 1, 0, 0);
        var stale = fluidIn(h, ctrl, -1, 0, 0);
        var spent = place(h, at(h, ctrl, NORTH, 1, 0, 4), MiLogistics.FLUID_BYPRODUCT_PORT.get(), FluidPortBlockEntity.class);
        var mv = place(h, at(h, ctrl, NORTH, -1, 0, 4), MiPower.MV_ENERGY_OUTPUT_PORT.get(), EnergyPortBlockEntity.class);
        balance(h, ctrl, 3);
        form(h, t, "precision steam turbine");
        var sc = MiFluids.SUPERCRITICAL_STEAM.get();
        var degraded = new TemperedFluid(sc, 120, Temperature.ofCelsius(600)).withPressure(Units.bar(220));
        stale.tank().fill(degraded, false);
        feed.tank().fill(water(960, 25), false);
        pump.accept(115_200, 0);
        long[] offered = {0}, produced = {0};
        boolean[] enabled = {false};
        h.onEachTick(() -> {
            if (enabled[0]) offered[0] += heat.accept(Math.min(heat.demand(), 4_320_000 - offered[0]), 0);
            produced[0] += mv.draw(Long.MAX_VALUE);
        });
        h.runAfterDelay(28, () -> {
            check(h, feed.tank().amount() == 960 && pump.buffer().stored() == 115_200 && steam.tank().isEmpty(),
                    "pump-only startup must wait for heat");
            check(h, t.machine().reason().equals(SteamTurbineLogic.STEAM_GRADE) && stale.tank().amount() == 120,
                    "low-pressure steam was admitted " + reason(t));
            stale.tank().drain(null, 120, false);
            stale.tank().fill(degraded.withTemperature(Temperature.ofCelsius(449)).withPressure(Units.bar(245)), false);
            enabled[0] = true;
        });
        h.runAfterDelay(110, () -> {
            var f = steam.tank().content();
            check(h, f.fluid() == sc && f.amount() == 960 && f.pressure() == Units.bar(245)
                    && f.temperature() == Temperature.ofCelsius(600) && feed.tank().isEmpty()
                    && offered[0] == 4_320_000 && heat.buffer().stored() == 0 && pump.buffer().stored() == 0,
                    "boiler balance " + f + " " + reason(b) + " heat=" + offered[0] + " pump=" + pump.buffer().stored());
            check(h, stale.tank().amount() == 120 && spent.tank().isEmpty(), "cold steam was admitted");
            var pipe = h.absolutePos(new BlockPos(3, 2, 1));
            h.getLevel().setBlockAndUpdate(pipe, MiLogistics.SUPERCRITICAL_PIPE.get().defaultBlockState());
        });
        h.succeedWhen(() -> {
            check(h, spent.tank().amount() == 960 && steam.tank().isEmpty() && inlet.tank().isEmpty()
                    && stale.tank().amount() == 120 && spent.tank().fluid() == MiFluids.EXHAUST_STEAM.get(),
                    "steam balance " + reason(t) + " " + steam.tank().content() + " / " + inlet.tank().content()
                            + " / " + spent.tank().amount());
            check(h, produced[0] > 300_000 && produced[0] < 960 * 3500 * .26 * 1.08, "shaft energy " + produced[0]);
            System.out.println("[mi-pilot] supercritical in=4320000+115200J steam=960mB out=" + produced[0] + "J");
        });
    }

    @GameTest(template = TEMPLATE, batch = IndustrialGameTests.BATCH)
    public static void mixedShaftAcceptsLegacySteamOnly(GameTestHelper h) {
        var p = new BlockPos(4, 2, 1);
        var t = build(h, "steam_turbine", p, NORTH, new int[]{1});
        var inlet = fluidIn(h, p, 1, 0, 0);
        var high = fluidIn(h, p, -1, 0, 0);
        fluidOut(h, p, 1, 0, 4);
        place(h, at(h, p, NORTH, -1, 0, 4), MiPower.MV_ENERGY_OUTPUT_PORT.get(), EnergyPortBlockEntity.class);
        balance(h, p, 2);
        form(h, t, "mixed shaft");
        inlet.tank().fill(new TemperedFluid(MiFluids.SUPERCRITICAL_STEAM.get(), 250,
                Temperature.ofCelsius(600)).withPressure(Units.bar(245)), false);
        h.runAfterDelay(24, () -> {
            var logic = (SteamTurbineLogic) t.logic();
            check(h, t.machine().reason().equals(SteamTurbineLogic.ROTORS)
                    && Math.abs(logic.efficiency(1) - .26 * (1 + .08 * 2 / 3)) < .00001, "mixed " + reason(t));
            high.fillExternal(new TemperedFluid(MiFluids.HIGH_PRESSURE_STEAM.get(), 240,
                    Temperature.ofCelsius(400)).withPressure(Units.bar(40)), false);
        });
        h.succeedWhen(() -> check(h, high.tank().amount() > 0 && high.tank().amount() < 240
                && inlet.tank().amount() == 250, "mixed rotor fallback " + reason(t)));
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 600)
    public static void externalTurbineExhaustReturnsAllBoilerWater(GameTestHelper h) {
        BlockPos ctrl = new BlockPos(3, 1, 1);
        var turbine = build(h, "steam_turbine", ctrl, NORTH, new int[]{2});
        var in = place(h, at(h, ctrl, NORTH, -1, 0, 0), MiLogistics.FLUID_INPUT_PORT.get(), FluidPortBlockEntity.class);
        var former = place(h, at(h, ctrl, NORTH, 1, 0, 0), MiLogistics.FLUID_OUTPUT_PORT.get(), FluidPortBlockEntity.class);
        var mv = place(h, at(h, ctrl, NORTH, 1, 0, 5), MiPower.MV_ENERGY_OUTPUT_PORT.get(), EnergyPortBlockEntity.class);
        var end = at(h, ctrl, NORTH, -1, 0, 5);
        var out = place(h, end, MiLogistics.FLUID_BYPRODUCT_PORT.get(), FluidPortBlockEntity.class);
        check(h, turbine.tryForm(null, true), "External turbine: " + turbine.lastErrors());
        var level = h.getLevel();
        var gas = MiFluids.EXHAUST_STEAM.get();
        out.tank().fill(new TemperedFluid(gas, out.tank().capacity(), Temperature.ofCelsius(106)), false);
        in.fillExternal(new TemperedFluid(MiFluids.HIGH_PRESSURE_STEAM.get(), 1500, Temperature.ofCelsius(400),
                Units.bar(40), PurityGrade.HIGH), false);
        var condenser = station(h, end.east(2), MiPower.SURFACE_CONDENSER.get(), EAST);
        var towerPos = end.east(2).north(2);
        var tower = station(h, towerPos, MiPower.COOLING_TOWER.get(), NORTH);
        level.setBlock(towerPos.south(), MiLogistics.STEEL_FLUID_PIPE.get().defaultBlockState(), 3);
        level.setBlock(towerPos.above(), Blocks.IRON_BLOCK.defaultBlockState(), 3);
        check(h, condenser.endpoint(SOUTH).receive(water(9000, 25), false) == 9000, "cooling feed");
        check(h, condenser.endpoint(WEST).receive(water(1, 20), false) == 0, "reject boiler water in exhaust");
        h.runAfterDelay(40, () -> {
            check(h, in.tank().amount() == 1500 && mv.buffer().stored() == 0, "blocked exhaust consumed steam");
            out.tank().drain(null, Long.MAX_VALUE, false);
            level.setBlock(end.east(), MiLogistics.INSULATED_STEEL_FLUID_PIPE.get().defaultBlockState(), 3);
        });
        h.runAfterDelay(180, () -> {
            check(h, tower.readControl("MOVED") == 0 && tower.readControl("IN") > 0, "fan obstruction ignored or no heat rejection. Steam "
                    + in.tank().amount() + ", exhaust " + out.tank().amount() + ", turbine " + turbine.machine().reason().id()
                    + ", mask " + out.isFormed() + ", primary " + condenser.readControl("IN") + " -> " + condenser.readControl("OUT")
                    + ", cooling " + condenser.readControl("SERVICE_IN") + " -> " + condenser.readControl("SERVICE_OUT")
                    + ", condenser status " + condenser.readControl("STATUS") + ", tower " + tower.readControl("IN") + ", "
                    + tower.readControl("STATUS") + ", moved " + tower.readControl("MOVED"));
            level.removeBlock(towerPos.above(), false);
        });
        h.runAfterDelay(210, () -> {
            check(h, tower.readControl("MOVED") == 0 && tower.readControl("STATUS") == 4, "unpowered cooling");
            level.setBlock(towerPos.below(), MiPower.LV_CABLE.get().defaultBlockState(), 3);
            level.setBlock(towerPos.below().east(), MiPower.CREATIVE_GENERATOR.get().defaultBlockState(), 3);
        });
        h.succeedWhen(() -> {
            var water = condenser.endpoint(EAST).offer();
            var cooled = tower.endpoint(NORTH).offer();
            var net = FluidNetworks.get(level).netAt(end.east());
            check(h, net != null && net.totalCondensed() == 0 && water.amount() == 1500 && water.fluid() == Fluids.WATER
                    && water.purity() == PurityGrade.HIGH && out.tank().isEmpty() && former.tank().isEmpty()
                    && in.tank().isEmpty() && mv.buffer().stored() > 0, "single return " + water.amount() + " mB, exhaust "
                    + out.tank().amount() + ", steam " + in.tank().amount() + ", generated " + mv.buffer().stored());
            check(h, cooled.amount() + tower.readControl("EVAPORATED") == 9000 && cooled.amount() < 9000
                    && cooled.temperature() <= Temperature.ofCelsius(25.1), "cooling mass balance " + cooled.amount()
                    + " + " + tower.readControl("EVAPORATED") + ", remaining " + tower.readControl("IN") + ", status " + tower.readControl("STATUS"));
        });
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 70)
    public static void headerReducesWithoutDuplicatingOrBoosting(GameTestHelper h) {
        var pos = h.absolutePos(new BlockPos(4, 1, 4));
        var header = station(h, pos, MiPower.STEAM_HEADER.get(), NORTH);
        var batch = new TemperedFluid(MiFluids.HIGH_PRESSURE_STEAM.get(), 100, Temperature.ofCelsius(400),
                Units.bar(40), PurityGrade.HIGH);
        check(h, header.endpoint(SOUTH).receive(batch, true) == 100 && header.readControl("IN") == 0, "simulation changed buffer");
        header.endpoint(SOUTH).receive(batch, false);
        header.writeControl("REDUCE", 1);
        h.runAfterDelay(12, () -> {
            var heat = header.endpoint(EnergyMedium.HEAT);
            var sample = header.endpoint(WEST).take(20);
            long total = sample.amount() + header.endpoint(EAST).take(50).amount() + header.endpoint(NORTH).take(100).amount();
            check(h, sample.purity() == PurityGrade.HIGH && sample.fluid() == MiFluids.LOW_PRESSURE_STEAM.get()
                    && sample.temperature() == Temperature.ofCelsius(180) && sample.pressure() == Units.bar(10)
                    && total == 100 && heat.available() == 60_000 && heat.extract(65_000) == 60_000
                    && heat.extract(1) == 0 && header.endpoint(EnergyMedium.ELECTRIC) == null, "header mass or heat");
            header.endpoint(SOUTH).receive(batch.withPressure(Units.bar(3)), false);
        });
        h.runAfterDelay(24, () -> {
            check(h, header.endpoint(EAST).offer().pressure() == Units.bar(3), "header boosted pressure");
            var regs = h.getLevel().registryAccess();
            var config = new CompoundTag();
            header.writeConfig(config, regs);
            var copy = station(h, pos.east(2), MiPower.STEAM_HEADER.get(), SOUTH);
            copy.readConfig(config, regs);
            check(h, copy.readControl("REDUCE") == 1 && copy.readControl("OUT") == 0 && copy.readControl("HEAT") == 0,
                    "configuration copied steam or recoverable heat");
            h.succeed();
        });
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 120)
    public static void plateAndHeatPumpKeepBothCircuitsIsolated(GameTestHelper h) {
        var pos = h.absolutePos(new BlockPos(2, 1, 2));
        var plate = station(h, pos, MiPower.PLATE_HEAT_EXCHANGER.get(), NORTH);
        var pump = station(h, pos.east(4), MiPower.INDUSTRIAL_HEAT_PUMP.get(), WEST);
        var brine = new TemperedFluid(MiFluids.BRINE.get(), 100, Temperature.ofCelsius(10), Units.bar(2), PurityGrade.CRUDE);
        plate.endpoint(SOUTH).receive(water(100, 80).withPurity(PurityGrade.ELECTRONIC), false);
        pump.endpoint(EAST).receive(brine, false);
        pump.endpoint(NORTH).receive(water(100, 25), false);
        check(h, pump.writeControl("TARGET", -10), "cannot set cold target");
        h.runAfterDelay(15, () -> {
            check(h, plate.readControl("IN") == 100 && plate.readControl("OUT") == 0 && pump.readControl("IN") == 100,
                    "pass without service or compressor power");
            plate.endpoint(EAST).receive(brine, false);
            pump.accept(20_000, 0);
        });
        h.runAfterDelay(30, () -> {
            var a = plate.endpoint(NORTH).offer();
            var b = plate.endpoint(WEST).offer();
            check(h, a.amount() == 100 && b.amount() == 100 && a.temperature() < Temperature.ofCelsius(80)
                    && b.temperature() > Temperature.ofCelsius(10) && a.purity() == PurityGrade.ELECTRONIC
                    && b.fluid() == brine.fluid() && b.purity() == PurityGrade.CRUDE && b.pressure() == Units.bar(2), "fluid mixing");
            var chilled = pump.endpoint(WEST).offer();
            var hot = pump.endpoint(SOUTH).offer();
            double cost = 20_000 - pump.readControl("ENERGY");
            check(h, chilled.amount() == 100 && chilled.temperature() == Temperature.ofCelsius(-10)
                    && hot.amount() == 100 && hot.temperature() > Temperature.ofCelsius(25)
                    && cost > 0 && (hot.temperature() - Temperature.ofCelsius(25)) * 41.86 <= 7920 + cost, "heat pump balance");
            var regs = h.getLevel().registryAccess();
            var saved = pump.saveWithoutMetadata(regs);
            var copy = station(h, pos.south(3), MiPower.INDUSTRIAL_HEAT_PUMP.get(), NORTH);
            copy.loadWithComponents(saved, regs);
            check(h, copy.readControl("TARGET") == -10 && copy.endpoint(NORTH).take(100).equals(chilled)
                    && copy.endpoint(WEST).take(100).equals(hot) && copy.readControl("ENERGY") == 20_000 - cost, "reload lost a circuit");
            // The service outlet still contains brine. Do not consume or heat either replacement input.
            plate.endpoint(EAST).receive(water(100, 10), false);
            plate.endpoint(SOUTH).receive(water(100, 80), false);
        });
        h.runAfterDelay(45, () -> {
            check(h, plate.readControl("IN") == 100 && plate.readControl("SERVICE_IN") == 100
                    && plate.readControl("STATUS") == 3, "partial drain into blocked service outlet");
            h.succeed();
        });
    }
}
