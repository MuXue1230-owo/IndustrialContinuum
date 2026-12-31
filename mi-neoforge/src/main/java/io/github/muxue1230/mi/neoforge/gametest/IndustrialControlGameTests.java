package io.github.muxue1230.mi.neoforge.gametest;

import io.github.muxue1230.mi.api.MiConstants;
import io.github.muxue1230.mi.api.control.ControlPoint;
import io.github.muxue1230.mi.api.fluid.TemperedFluid;
import io.github.muxue1230.mi.api.unit.Temperature;
import io.github.muxue1230.mi.logistics.MiLogistics;
import io.github.muxue1230.mi.logistics.port.FluidPortBlockEntity;
import io.github.muxue1230.mi.machines.MiFluids;
import io.github.muxue1230.mi.machines.power.EnergyPortBlockEntity;
import io.github.muxue1230.mi.machines.power.EnergyStorageBlock.StorageBlockEntity;
import io.github.muxue1230.mi.machines.power.GridSync;
import io.github.muxue1230.mi.multiblock.block.ControllerBlockEntity;
import net.minecraft.core.Direction;
import io.github.muxue1230.mi.machines.MiControl;
import io.github.muxue1230.mi.machines.MiPower;
import io.github.muxue1230.mi.machines.MiTransport;
import io.github.muxue1230.mi.machines.control.plc.PlcBlock.PlcBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Block;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import static io.github.muxue1230.mi.neoforge.gametest.MultiblockGameTests.check;
import static io.github.muxue1230.mi.neoforge.gametest.ProcessGameTests.place;
import static io.github.muxue1230.mi.neoforge.gametest.ProcessGameTests.put;

@GameTestHolder(MiConstants.MOD_ID)
@PrefixGameTestTemplate(false)
public final class IndustrialControlGameTests {
    @GameTest(template = "empty_9x9", timeoutTicks = 520)
    public static void aFiniteBatteryCanBlackStartAnAcBusTwice(GameTestHelper h) {
        var level = h.getLevel();
        var battery = new BlockPos(4, 1, 1);
        var rack = MultiblockGameTests.build(h, "battery_bank", battery, Direction.NORTH, new int[]{1});
        var charge = place(h, h.absolutePos(battery.west()), MiPower.MV_ENERGY_PORT.get(), EnergyPortBlockEntity.class);
        var source = place(h, h.absolutePos(battery.west().south(3)), MiPower.MV_ENERGY_OUTPUT_PORT.get(), EnergyPortBlockEntity.class);
        check(h, rack.tryForm(null, true), "battery rack " + rack.lastErrors());
        var pos = new BlockPos(4, 1, 6);
        var inverter = MultiblockGameTests.build(h, "grid_forming_inverter", pos, Direction.NORTH, new int[0]);
        var dc = place(h, h.absolutePos(pos.west()), MiPower.MV_ENERGY_PORT.get(), EnergyPortBlockEntity.class);
        var ac = place(h, h.absolutePos(pos.east()), MiPower.MV_ENERGY_OUTPUT_PORT.get(), EnergyPortBlockEntity.class);
        check(h, inverter.tryForm(null, true), "black-start inverter " + inverter.lastErrors());
        var link = h.absolutePos(pos.west().north());
        var bus = h.absolutePos(pos.east(2));
        var cable = MiPower.MV_CABLE.get().defaultBlockState();
        var load = place(h, bus.east(), MiPower.MV_SUPERCAPACITOR.get(), StorageBlockEntity.class);
        put(h, bus, cable);
        var nets = io.github.muxue1230.mi.machines.power.LineNetworks.get(level);
        check(h, charge.accept(900_000, 0) == 900_000, "finite initial charge");
        h.runAfterDelay(170, () -> {
            check(h, source.available() > 700_000 && dc.buffer().stored() == 0 && ac.available() == 0 && load.stored() == 0,
                    "open starting feeder leaked power, rack output " + source.available());
            put(h, link, cable);
        });
        h.runAfterDelay(240, () -> {
            check(h, load.stored() > 600_000 && load.stored() < 900_000 && ac.gridForming(), "no finite black start " + load.stored()
                    + " J, rack " + source.available() + ", DC " + dc.buffer().stored() + ", AC " + ac.available()
                    + ", inverter " + inverter.machine().reason().id());
            level.removeBlock(link, false);
            load.extract(load.available());
            load.extract(load.available());
            check(h, load.stored() == 0, "test load not discharged");
        });
        h.runAfterDelay(290, () -> {
            check(h, load.stored() == 0 && nets.netAt(bus).reference() == null, "stale phase or free energy on dead bus");
            check(h, charge.accept(900_000, 0) == 900_000, "second finite charge");
            put(h, link, cable);
        });
        h.succeedWhen(() -> {
            check(h, h.getTick() > 300 && load.stored() > 600_000 && load.stored() < 900_000,
                    "second start has " + load.stored() + " J");
        });
    }

    private static ControllerBlockEntity turbine(GameTestHelper h, int x, int sign) {
        BlockPos pos = new BlockPos(x, 1, 1);
        var c = MultiblockGameTests.build(h, "gas_turbine", pos, Direction.NORTH, new int[]{1});
        var fuel = place(h, h.absolutePos(pos.west()), MiLogistics.FLUID_INPUT_PORT.get(), FluidPortBlockEntity.class);
        place(h, h.absolutePos(pos.south(4).east(sign)), MiPower.MV_ENERGY_OUTPUT_PORT.get(), EnergyPortBlockEntity.class);
        if (x == 2) place(h, h.absolutePos(pos.south(4).west()), MiPower.MV_ENERGY_OUTPUT_PORT.get(), EnergyPortBlockEntity.class);
        check(h, c.tryForm(null, true), "generator " + x + " " + c.lastErrors());
        fuel.tank().fill(new TemperedFluid(MiFluids.NATURAL_GAS.get(), 6000, Temperature.ofCelsius(25)), false);
        c.setLabel(x == 2 ? "gwest" : "geast");
        return c;
    }

    @GameTest(template = "empty_9x9", timeoutTicks = 340)
    public static void parallelTurbinesShareLoadAndRecoverAfterIslandSplit(GameTestHelper h) {
        var level = h.getLevel();
        var west = turbine(h, 2, 1);
        var east = turbine(h, 6, -1);
        var bridge = h.absolutePos(new BlockPos(4, 1, 6));
        var wire = MiPower.MV_CABLE.get().defaultBlockState();
        var plc = place(h, bridge.north(6), MiControl.FACTORY_CONTROLLER.get(), PlcBlockEntity.class);
        for (int dx : new int[]{-2, -1, 1, 2})
            put(h, bridge.north(6).east(dx), MiControl.DATA_CABLE.get().defaultBlockState());
        PlcGameTests.equipStandard(plc);
        plc.setRunning(false);
        check(h, plc.writeProgramToRom("gwest.DROOP := 2;\ngeast.DROOP := 4;") && plc.step(level)
                && plc.missing().isEmpty(), "governor ROM " + plc.buildError() + plc.missing());
        check(h, PlcBlockEntity.readDevice(west, "DROOP") == 2 && PlcBlockEntity.readDevice(east, "DROOP") == 4, "droop setting");
        var load = place(h, bridge.south(), MiPower.MV_SUPERCAPACITOR.get(), StorageBlockEntity.class);
        // Prime the real MV output buffers from fuel, then close the common bus.
        h.runAfterDelay(155, () -> {
            load.setStored(4_902_000);
            put(h, bridge.west(3), wire);
            put(h, bridge.west(2), wire);
            put(h, bridge.west(), wire);
            put(h, bridge.east(), wire);
            put(h, bridge, wire);
        });
        h.onEachTick(() -> {
            if (h.getTick() > 155 && h.getTick() < 260) load.setStored(4_902_000);
        });
        h.runAfterDelay(200, () -> {
            double a = PlcBlockEntity.readDevice(west, "GRID_LOAD"), b = PlcBlockEntity.readDevice(east, "GRID_LOAD");
            double f = PlcBlockEntity.readDevice(west, "FREQUENCY"), f2 = PlcBlockEntity.readDevice(east, "FREQUENCY");
            check(h, b > 60_000 && Math.abs(a - 2 * b) < 20 && Math.abs(f - f2) < .02
                    && f < GridSync.ratedFrequency(level), "parallel dispatch W " + a + " / " + b + ", Hz " + f + " / " + f2);
            level.removeBlock(bridge.east(), false);
        });
        h.runAfterDelay(241, () -> {
            double a = PlcBlockEntity.readDevice(west, "GRID_LOAD"), b = PlcBlockEntity.readDevice(east, "GRID_LOAD");
            check(h, a >= 190_000 && b == 0, "stale allocation across open line " + a + " / " + b);
            put(h, bridge.east(), wire);
        });
        h.runAfterDelay(257, () -> {
            check(h, PlcBlockEntity.readDevice(east, "GRID_LOAD") > 60_000, "reconnection did not resume sharing");
        });
        h.runAfterDelay(306, () -> {
            check(h, load.stored() > 4_999_900 && PlcBlockEntity.readDevice(west, "GRID_LOAD") < 500
                    && Math.abs(PlcBlockEntity.readDevice(west, "FREQUENCY") - GridSync.ratedFrequency(level)) < .02,
                    "unloaded generator frequency did not recover");
            h.succeed();
        });
    }

    private static ControlPoint attach(GameTestHelper h, BlockPos pos, Block block, String label) {
        var point = place(h, pos, block, ControlPoint.class);
        point.setLabel(label);
        return point;
    }

    @GameTest(template = "empty_9x9", timeoutTicks = 60)
    public static void playerRomDrivesUtilityAndLogisticsActuators(GameTestHelper h) {
        var level = h.getLevel();
        var p = h.absolutePos(new BlockPos(2, 2, 4));
        for (int i = 0; i < 4; i++) put(h, p.east(i), MiControl.DATA_CABLE.get().defaultBlockState());
        var plc = place(h, p.west(), MiControl.FACTORY_CONTROLLER.get(), PlcBlockEntity.class);
        PlcGameTests.equipStandard(plc);
        plc.setRunning(false);
        var header = attach(h, p.north(), MiPower.STEAM_HEADER.get(), "steam");
        var pump = attach(h, p.south(), MiPower.INDUSTRIAL_HEAT_PUMP.get(), "cold");
        var plate = attach(h, p.east().south(), MiPower.PLATE_HEAT_EXCHANGER.get(), "hx");
        var scale = attach(h, p.east().north(), MiTransport.SCALE.get(), "coal");
        var dock = attach(h, p.east(2).north(), MiTransport.DOCK.get(), "quay");
        var board = attach(h, p.east(3).north(), MiPower.FEEDER.get(), "board");
        check(h, plc.writeProgramToRom("""
                steam.REDUCE := 1;
                cold.TARGET := -10;
                hx.BYPASS := 1;
                coal.TARGET := 1300;
                coal.UNIT_G := 250;
                coal.TARE := 1;
                quay.UNLOAD := 1;
                board.CAP := 3;
                board.DELAY := 2;
                board.PHASE := 1;
                board.SOFT := 1;
                """) && plc.step(level) && plc.missing().isEmpty(), "utility ROM " + plc.buildError() + plc.missing());
        check(h, header.readControl("REDUCE") == 1 && pump.readControl("TARGET") == -10 && plate.readControl("BYPASS") == 1,
                "thermal points did not commit");
        check(h, scale.readControl("TARGET") == 1300 && scale.readControl("UNIT_G") == 250 && dock.readControl("UNLOAD") == 1,
                "handling points did not commit");
        check(h, board.readControl("PHASE") == 1 && board.readControl("CAP") == 3 && board.readControl("SOFT") == 1
                && board.readControl("DELAY") == 2, "feeder points did not commit");
        check(h, !plc.writeProgramToRom("steam.MOVED := 10;"), "read-only counter became writable");
        h.succeed();
    }
}
