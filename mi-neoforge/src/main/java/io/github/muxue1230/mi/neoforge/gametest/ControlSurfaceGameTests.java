package io.github.muxue1230.mi.neoforge.gametest;

import io.github.muxue1230.mi.api.MiConstants;
import io.github.muxue1230.mi.api.energy.CurrentType;
import io.github.muxue1230.mi.api.fluid.TemperedFluid;
import io.github.muxue1230.mi.api.machine.ReasonCode;
import io.github.muxue1230.mi.api.unit.Temperature;
import io.github.muxue1230.mi.api.unit.Units;
import io.github.muxue1230.mi.core.config.MiClientConfig;
import io.github.muxue1230.mi.core.config.MiServerConfig;
import io.github.muxue1230.mi.logistics.port.FluidPortBlockEntity;
import io.github.muxue1230.mi.logistics.port.ItemPortBlockEntity;
import io.github.muxue1230.mi.machines.MiBlocks;
import io.github.muxue1230.mi.machines.MiControl;
import io.github.muxue1230.mi.machines.MiFluids;
import io.github.muxue1230.mi.machines.MiItems;
import io.github.muxue1230.mi.machines.MiPower;
import io.github.muxue1230.mi.machines.MiTransport;
import io.github.muxue1230.mi.machines.control.BasicControllerBlock;
import io.github.muxue1230.mi.machines.control.plc.PlcBlock;
import io.github.muxue1230.mi.machines.effect.MachineControllerBlock;
import io.github.muxue1230.mi.machines.gui.FacilitySync;
import io.github.muxue1230.mi.machines.gui.ThermalReadout;
import io.github.muxue1230.mi.machines.logic.FacilityStorage;
import io.github.muxue1230.mi.machines.logic.FluidTankLogic;
import io.github.muxue1230.mi.machines.logic.PowerConversionLogic;
import io.github.muxue1230.mi.machines.logic.ProcessMachineLogic;
import io.github.muxue1230.mi.machines.power.BreakerBlock;
import io.github.muxue1230.mi.machines.power.GearboxBlock;
import io.github.muxue1230.mi.machines.transport.ConveyorBlock;
import io.github.muxue1230.mi.machines.transport.FunnelBlock;
import io.github.muxue1230.mi.machines.transport.RoboticArmBlock;
import io.github.muxue1230.mi.multiblock.block.ControllerBlockEntity;
import io.github.muxue1230.mi.multiblock.block.MiBlockStateProperties;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import static io.github.muxue1230.mi.neoforge.gametest.MultiblockGameTests.build;
import static io.github.muxue1230.mi.neoforge.gametest.MultiblockGameTests.check;
import static io.github.muxue1230.mi.neoforge.gametest.MvpGameTests.F;
import static io.github.muxue1230.mi.neoforge.gametest.MvpGameTests.TEMPLATE;
import static io.github.muxue1230.mi.neoforge.gametest.MvpGameTests.fluidIn;
import static io.github.muxue1230.mi.neoforge.gametest.MvpGameTests.fluidOut;
import static io.github.muxue1230.mi.neoforge.gametest.MvpGameTests.form;
import static io.github.muxue1230.mi.neoforge.gametest.MvpGameTests.itemIn;
import static io.github.muxue1230.mi.neoforge.gametest.MvpGameTests.itemOut;
import static io.github.muxue1230.mi.neoforge.gametest.PlcGameTests.plc;
import static io.github.muxue1230.mi.neoforge.gametest.ProcessGameTests.at;
import static io.github.muxue1230.mi.neoforge.gametest.ProcessGameTests.put;

/** M1 控制面补全：默认控制器（.sp / .heat / .auto / NEW_OFF）、保护整定值上限、断路器/齿轮箱/过滤/换流站入网。 */
@GameTestHolder(MiConstants.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ControlSurfaceGameTests {
    private ControlSurfaceGameTests() {}

    /** 砖砌熔炉恒温器：PLC 改 .sp 到 400 °C 后稳在 400 °C 附近；写 .heat := 0 接管并停热；写 -1 交还自动。 */
    @GameTest(template = TEMPLATE, timeoutTicks = 400)
    public static void processMachineSetpointAndManualHeat(GameTestHelper h) {
        BlockPos ctrl = new BlockPos(4, 2, 3);
        ControllerBlockEntity be = build(h, "brick_furnace", ctrl, F, new int[0]);
        ItemPortBlockEntity in = itemIn(h, ctrl, -1, 0, 0);
        itemOut(h, ctrl, 1, 0, 0);
        form(h, be, "砖砌熔炉");
        be.setLabel("furnace");
        in.setItem(0, new ItemStack(MiItems.CRUSHED_IRON_ORE.get(), 4));
        in.setItem(1, new ItemStack(Items.COAL, 32));
        put(h, at(h, ctrl, F, 0, 0, -1), MiControl.DATA_CABLE.get().defaultBlockState());
        var p = plc(h, new BlockPos(4, 2, 1), """
                SCAN 2
                furnace.sp := 400
                [redstone > 0] -> (furnace.heat := 0)
                [redstone = 0] -> (furnace.heat := -1)
                """);
        var logic = (ProcessMachineLogic) be.logic();
        logic.setTemperature(Temperature.ofCelsius(370));
        h.runAfterDelay(100, () -> {
            double c = Temperature.toCelsius(logic.temperature());
            check(h, c >= 390 && c <= 410, "改 .sp=400 后炉温应稳在 400 °C 附近，实际 " + c);
            check(h, PlcBlock.PlcBlockEntity.dataPoint(be, "auto") == 1, "默认恒温器应处于 auto=1");
            put(h, h.absolutePos(new BlockPos(4, 2, 0)), Blocks.REDSTONE_BLOCK.defaultBlockState());
        });
        h.runAfterDelay(200, () -> {
            check(h, PlcBlock.PlcBlockEntity.dataPoint(be, "auto") == 0, "写 .heat=0 后应为 auto=0");
            double c = Temperature.toCelsius(logic.temperature());
            check(h, c < 395, "停热后应开始降温，实际 " + c + "，缺失 " + p.missing());
            put(h, h.absolutePos(new BlockPos(4, 2, 0)), Blocks.AIR.defaultBlockState());
        });
        h.runAfterDelay(240, () -> {
            check(h, PlcBlock.PlcBlockEntity.dataPoint(be, "auto") == 1, "写 .heat=-1 后应交还默认控制器");
            h.succeed();
        });
    }

    /** Exercise the same copyable program in both editions, including any package header. */
    private static String guide(GameTestHelper h, String book, String entry, String language) throws java.io.IOException {
        String zh = ManualGameTests.program(book, "zh_cn", entry, language, 0);
        check(h, zh.equals(ManualGameTests.program(book, "en_us", entry, language, 0)), "Guide program drift " + entry);
        if (language.equals("c") && !zh.startsWith("#!MI-PLC")) return "#!MI-PLC 2\n#@language c\n" + zh;
        return zh;
    }

    private static PlcBlock.PlcBlockEntity guidePlc(GameTestHelper h, BlockPos at, String program, net.minecraft.world.item.Item cpu) {
        h.setBlock(at, MiControl.PLC.get());
        var p = (PlcBlock.PlcBlockEntity) h.getBlockEntity(at);
        p.setItem(p.mainRomSlot(), new ItemStack(MiItems.ROM_1.get()));
        p.setItem(p.ramSlot1(), new ItemStack(MiItems.RAM_1.get()));
        p.setItem(p.cpuSlot(), new ItemStack(cpu));
        p.accept(20_000, 0);
        h.setBlock(at.below(), MiPower.CREATIVE_GENERATOR.get());
        check(h, p.writeProgramToRom(program), "C guide flash " + p.buildError());
        p.setRunning(true);
        return p;
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 5450)
    public static void copiedKilnProgramFiresFromColdAndAdmitsIron(GameTestHelper h) throws java.io.IOException {
        var ctrl = new BlockPos(4, 2, 3);
        var be = build(h, "brick_furnace", ctrl, F, new int[0]);
        form(h, be, "Brick furnace");
        var storage = FacilityStorage.of(h.getLevel(), be.getBlockPos());
        check(h, storage != null && storage.hasItems(), "Starter furnace requires no external ports");
        var in = storage.itemIn();
        var out = storage.itemOut();
        var logic = (ProcessMachineLogic) be.logic();
        be.setLabel("kiln");
        var enable = new BlockPos(4, 2, 0);
        h.setBlock(ctrl.north(), MiControl.DATA_CABLE.get());
        var p = guidePlc(h, ctrl.north(2), guide(h, "plc_c", "control/kiln", "c"), MiItems.CPU_1.get());
        h.runAfterDelay(60, () -> {
            check(h, p.scans() > 0 && PlcBlock.PlcBlockEntity.readDevice(be, "ON") == 0,
                    "Disabled at boot " + p.fault() + " " + p.missing());
            in.setItem(0, new ItemStack(Items.COAL, 4));
            h.setBlock(enable, Blocks.REDSTONE_BLOCK);
        });
        h.runAfterDelay(260, () -> {
            double c = Temperature.toCelsius(logic.temperature());
            check(h, c > 65 && c < 105 && logic.quota() == 0 && PlcBlock.PlcBlockEntity.dataPoint(be, "heat") == 100,
                    "No manual preheat " + c + " " + p.fault() + " " + p.missing());
            check(h, Math.abs(PlcBlock.PlcBlockEntity.readDevice(be, "TEMP") - c) < .01, "Old C guide point");
        });
        h.runAfterDelay(4800, () -> {
            double c = Temperature.toCelsius(logic.temperature());
            check(h, c > 1115 && c < 1155 && logic.quota() == -1 && logic.batchesDone() == 0 && out.isEmpty(),
                    "Hysteresis or admission failed " + c + " quota " + logic.quota() + " " + p.fault());
            check(h, h.getBlockState(ctrl).getValue(MachineControllerBlock.EMBERS) == 3, "Hot lining before the first charge");
            in.setItem(1, new ItemStack(MiItems.CRUSHED_IRON_ORE.get()));
        });
        h.runAfterDelay(5120, () -> {
            check(h, out.count(s -> s.is(Items.IRON_INGOT)) == 1 && logic.batchesDone() == 1,
                    "Expected one iron ingot " + be.machine().reason().id());
            h.setBlock(enable, Blocks.AIR);
        });
        h.runAfterDelay(5350, () -> {
            double c = Temperature.toCelsius(logic.temperature());
            check(h, c < 1130 && logic.quota() == 0 && PlcBlock.PlcBlockEntity.readDevice(be, "ON") == 0
                    && PlcBlock.PlcBlockEntity.dataPoint(be, "heat") == 0, "Lever failed to stop " + c);
            System.out.println("[mi-kiln] C cold start, one ingot, lever off, cooling to " + c
                    + " C, coal left=" + in.getItem(0).getCount() + " scans=" + p.scans());
            h.succeed();
        });
    }

    private static void residual(GameTestHelper h, BlockPos ctrl, int band) {
        var s = h.getBlockState(ctrl);
        check(h, s.getValue(MachineControllerBlock.EMBERS) == band && !s.getValue(MiBlockStateProperties.ACTIVE)
                && s.getLightEmission(h.getLevel(), h.absolutePos(ctrl)) == 4 * band, "Residual heat " + band + " " + s);
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 490)
    public static void stoppedFurnaceLosesIncandescenceWithoutRestarting(GameTestHelper h) {
        var ctrl = new BlockPos(4, 2, 3);
        var be = build(h, "brick_furnace", ctrl, F, new int[0]);
        var in = itemIn(h, ctrl, -1, 0, 0);
        itemOut(h, ctrl, 1, 0, 0);
        form(h, be, "Cooling window");
        var logic = (ProcessMachineLogic) be.logic();
        be.machine().turnOff(BasicControllerBlock.STOPPED_BY_PLC, h.getLevel().getGameTime());
        in.setItem(0, new ItemStack(Items.COAL, 3));
        // Begin just above each threshold and let passive heat loss cross it.
        logic.setTemperature(Temperature.ofCelsius(1110));
        h.runAfterDelay(35, () -> residual(h, ctrl, 3));
        h.runAfterDelay(135, () -> {
            residual(h, ctrl, 2);
            logic.setTemperature(Temperature.ofCelsius(805));
        });
        h.runAfterDelay(255, () -> {
            residual(h, ctrl, 1);
            logic.setTemperature(Temperature.ofCelsius(503));
        });
        h.runAfterDelay(375, () -> {
            residual(h, ctrl, 0);
            check(h, in.getItem(0).getCount() == 3 && logic.batchesDone() == 0, "No hidden fire or admission");
            logic.setTemperature(Temperature.ofCelsius(1200));
        });
        h.runAfterDelay(410, () -> {
            residual(h, ctrl, 3);
            h.setBlock(ctrl.above(), Blocks.AIR);
        });
        h.runAfterDelay(460, () -> {
            var s = h.getBlockState(ctrl);
            check(h, !s.getValue(MiBlockStateProperties.FORMED)
                    && s.getLightEmission(h.getLevel(), h.absolutePos(ctrl)) == 0, "Unformed heater must go dark " + s);
            h.succeed();
        });
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 1850)
    public static void copiedCExamplesReadRealFurnaceAndPositionValve(GameTestHelper h) throws java.io.IOException {
        var ctrl = new BlockPos(4, 2, 3);
        var be = build(h, "brick_furnace", ctrl, F, new int[0]);
        var in = itemIn(h, ctrl, -1, 0, 0);
        itemOut(h, ctrl, 1, 0, 0);
        form(h, be, "Valve demo");
        be.setLabel("kiln");
        in.setItem(0, new ItemStack(Items.COAL, 4));
        h.setBlock(ctrl.north(), MiControl.DATA_CABLE.get());
        var actuator = ctrl.north().east();
        h.setBlock(actuator, io.github.muxue1230.mi.logistics.MiLogistics.VALVE.get());
        var valve = (io.github.muxue1230.mi.logistics.pipe.ValveBlock.ValveBlockEntity) h.getBlockEntity(actuator);
        valve.setLabel("valve");
        var p = guidePlc(h, ctrl.north(2), guide(h, "plc_c", "c/functions", "c"), MiItems.RISC_CPU_3.get());
        var pid = guide(h, "plc_c", "control/io_fb", "c");
        h.runAfterDelay(1500, () -> {
            double c = PlcBlock.PlcBlockEntity.readDevice(be, "temperature");
            check(h, c > 425 && Math.abs(valve.opening() - (c - 200) / 10) < 2,
                    "Proportional opening " + valve.opening() + " at " + c + " " + p.fault() + " " + p.missing());
            check(h, p.writeProgramToRom(pid), "PID example " + p.buildError());
        });
        h.runAfterDelay(1520, () -> check(h, valve.opening() == 0, "Timer must hold the valve closed"));
        h.runAfterDelay(1650, () -> {
            check(h, valve.opening() == 100, "PID at high demand " + valve.opening() + " " + p.fault());
            be.setLabel("detached");
        });
        h.runAfterDelay(1790, () -> {
            check(h, valve.opening() == 0, "A missing measurement must close the connected valve");
            h.succeed();
        });
    }

    /** Stock furnace, no PLC, no ports or recipe. Holding temperature must still pay for heat loss. */
    @GameTest(template = TEMPLATE, timeoutTicks = 5350)
    public static void emptyBrickFurnaceMaintainsHeatOnCharcoal(GameTestHelper h) {
        var ctrl = new BlockPos(4, 2, 3);
        var be = build(h, "brick_furnace", ctrl, F, new int[0]);
        form(h, be, "Charcoal furnace");
        var storage = FacilityStorage.of(h.getLevel(), be.getBlockPos());
        var logic = (ProcessMachineLogic) be.logic();
        var registries = h.getLevel().registryAccess();
        var first = new CompoundTag();
        storage.itemIn().setItem(0, new ItemStack(Items.CHARCOAL, 4));
        h.runAfterDelay(4600, () -> {
            logic.save(first, registries);
            double c = Temperature.toCelsius(logic.temperature());
            check(h, Math.abs(c - 1150) < .1 && storage.itemIn().getItem(0).getCount() == 1,
                    "Default setpoint on charcoal alone: " + c);
            check(h, be.machine().reason().equals(ReasonCode.MISSING_INPUT)
                    && PlcBlock.PlcBlockEntity.readDevice(be, "RUN") == 0
                    && PlcBlock.PlcBlockEntity.readDevice(be, "ON") == 1, "Empty thermostat misreported as production");
        });
        h.runAfterDelay(5000, () -> {
            var held = new CompoundTag();
            logic.save(held, registries);
            double loss = first.getDouble("heat_buffer") - held.getDouble("heat_buffer");
            // 15 W/K × (1150 − 20) K × 20 s, sampled every ten ticks.
            check(h, loss > 320_000 && loss < 355_000 && Math.abs(Temperature.toCelsius(logic.temperature()) - 1150) < .1,
                    "Thermostat must cover the loss from stored fuel: " + loss);
            check(h, storage.itemOut().isEmpty() && logic.batchesDone() == 0, "Produced without a charge");
            var data = FacilitySync.build(be);
            var line = ThermalReadout.statusLine(data);
            check(h, Component.translatable("mi.gui.hold_ready", MiClientConfig.temperature(1150, 0)).equals(line),
                    "Empty hot furnace only reports " + data.getString("reason"));
            storage.itemIn().setItem(1, new ItemStack(MiItems.CRUSHED_IRON_ORE.get()));
        });
        h.runAfterDelay(5100, () -> check(h, logic.batchesDone() == 1 && storage.itemOut().isEmpty()
                && ThermalReadout.statusLine(FacilitySync.build(be)) == null, "A working charge must replace the ready line"));
        h.runAfterDelay(5300, () -> {
            check(h, storage.itemOut().count(s -> s.is(Items.IRON_INGOT)) == 1 && logic.batchesDone() == 1,
                    "Hot admission failed");
            System.out.println("[mi-kiln] Charcoal alone reached 1150 C, held through tick 5000, then one iron ingot");
            h.succeed();
        });
    }

    /** Idle polling spans 100 ticks. A late delivery or command must not pay for that entire interval. */
    @GameTest(template = TEMPLATE, timeoutTicks = 140)
    public static void coldBrickFurnaceHeatsOnlyAfterFuelArrives(GameTestHelper h) {
        lateIgnition(h, "delivery");
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 140)
    public static void plcCanOpenColdHeaterWithoutReinsertingCoal(GameTestHelper h) {
        lateIgnition(h, "heat");
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 140)
    public static void plcCanRaiseColdTargetWithoutReinsertingCoal(GameTestHelper h) {
        lateIgnition(h, "sp");
    }

    private static void lateIgnition(GameTestHelper h, String trigger) {
        var ctrl = new BlockPos(4, 2, 3);
        var be = build(h, "brick_furnace", ctrl, F, new int[0]);
        form(h, be, "Delayed brick furnace");
        var local = FacilityStorage.of(h.getLevel(), be.getBlockPos());
        var logic = (ProcessMachineLogic) be.logic();
        var lever = ctrl.north(3);
        boolean delivery = trigger.equals("delivery");
        if (!delivery) {
            be.setLabel("kiln");
            h.setBlock(ctrl.north(), MiControl.DATA_CABLE.get());
            plc(h, ctrl.north(2), "SCAN 2\n[redstone = 0] -> (kiln." + trigger + " := "
                    + (trigger.equals("heat") ? 0 : 20) + ")\n[redstone > 0] -> (kiln." + trigger + " := 100)\n");
            h.runAfterDelay(25, () -> local.itemIn().setItem(0, new ItemStack(Items.COAL, 4)));
        }
        h.runAfterDelay(70, () -> {
            check(h, be.instance().idle() && Temperature.toCelsius(logic.temperature()) < 20.5
                    && (delivery || local.itemIn().getItem(0).getCount() == 4), "Cold idle expected before " + trigger);
            if (delivery) local.itemIn().setItem(0, new ItemStack(Items.COAL, 4));
            else h.setBlock(lever, Blocks.REDSTONE_BLOCK);
        });
        h.runAfterDelay(86, () -> {
            double c = Temperature.toCelsius(logic.temperature());
            // 40 kW / 6 kJ per degree, 16 ticks since the event plus one scheduler interval at most.
            check(h, c > 22 && c < 27 && local.itemIn().getItem(0).getCount() == 3
                    && local.itemOut().isEmpty() && logic.batchesDone() == 0, trigger + " 16 ticks after ignition: " + c);
            h.succeed();
        });
    }

    /** First ignite with fuel only. A real program holds admission, switches to manual and stops the furnace. */
    @GameTest(template = TEMPLATE, timeoutTicks = 760)
    public static void plcPreheatsEmptyBrickFurnaceAndKeepsTheBatchOnHold(GameTestHelper h) throws java.io.IOException {
        String ladder = guide(h, "plc_design", "points/surface", "ladder");
        BlockPos ctrl = new BlockPos(4, 2, 3);
        var be = build(h, "brick_furnace", ctrl, F, new int[0]);
        var in = itemIn(h, ctrl, -1, 0, 0);
        var out = itemOut(h, ctrl, 1, 0, 0);
        form(h, be, "空炉预热");
        var logic = (ProcessMachineLogic) be.logic();
        be.setLabel("kiln");
        in.setItem(0, new ItemStack(Items.COAL, 4));
        h.runAfterDelay(100, () -> {
            double c = Temperature.toCelsius(logic.temperature());
            check(h, c > 40 && c < 65 && in.getItem(0).getCount() == 3
                    && be.machine().reason().equals(ProcessMachineLogic.PREHEATING), "只放煤冷启动 " + c);
            check(h, logic.batchesDone() == 0 && out.isEmpty(), "空炉不能生成产物");
            var data = FacilitySync.build(be);
            var unit = MiClientConfig.temperatureUnit;
            try {
                MiClientConfig.temperatureUnit = MiClientConfig.TemperatureUnit.CELSIUS;
                var automatic = ThermalReadout.statusLine(data);
                check(h, automatic != null && automatic.getString().endsWith(Math.round(c) + " → 1150 °C"),
                        "Automatic preheat should show actual and target temperatures " + automatic);
                MiClientConfig.temperatureUnit = MiClientConfig.TemperatureUnit.KELVIN;
                var kelvin = ThermalReadout.statusLine(data);
                check(h, kelvin != null && kelvin.getString().endsWith(Math.round(c + 273.15) + " → 1423 K"),
                        "Both readings should use the display unit " + kelvin);
            } finally {
                MiClientConfig.temperatureUnit = unit;
            }
            check(h, PlcBlock.PlcBlockEntity.dataPoint(be, "sp") == 1150
                    && PlcBlock.PlcBlockEntity.readDevice(be, "RUN") == 0, "Preheating is not a production batch");
            put(h, at(h, ctrl, F, 0, 0, -1), MiControl.DATA_CABLE.get().defaultBlockState());
            plc(h, new BlockPos(4, 2, 1), ladder);
        });
        var power = h.absolutePos(new BlockPos(4, 2, 0));
        h.runAfterDelay(310, () -> {
            double c = Temperature.toCelsius(logic.temperature());
            check(h, Math.abs(c - 95) < 1 && logic.quota() == 0, "零配额时独立恒温 " + c);
            var paused = ThermalReadout.statusLine(FacilitySync.build(be));
            check(h, Component.translatable("mi.gui.hold_paused", MiClientConfig.temperature(95, 0)).equals(paused),
                    "Zero quota must not ask the player to insert ore: " + paused);
            put(h, power, Blocks.REDSTONE_BLOCK.defaultBlockState());
        });
        h.runAfterDelay(365, () -> {
            var manual = ThermalReadout.statusLine(FacilitySync.build(be));
            check(h, manual != null && manual.getString().endsWith("50%") && !manual.getString().contains("→"),
                    "Manual heat must not imply a thermostat limit " + manual);
        });
        h.runAfterDelay(510, () -> {
            double c = Temperature.toCelsius(logic.temperature());
            check(h, c > 112 && c < 120 && be.machine().status() == io.github.muxue1230.mi.api.machine.MachineStatus.OFF,
                    "手动 50% 可超过设定值，PLC 应停炉 " + c);
            check(h, PlcBlock.PlcBlockEntity.dataPoint(be, "heat") == 50, "PLC 没有接管功率");
            check(h, ThermalReadout.statusLine(FacilitySync.build(be)) == null, "Cooling hearth must show its stop reason");
        });
        h.runAfterDelay(670, () -> {
            double c = Temperature.toCelsius(logic.temperature());
            check(h, c < 115 && c > 109 && in.getItem(0).getCount() == 3, "停机自然散热、不再取煤 " + c);
            put(h, power, Blocks.AIR.defaultBlockState());
        });
        h.runAfterDelay(710, () -> {
            check(h, PlcBlock.PlcBlockEntity.dataPoint(be, "auto") == 1
                    && be.machine().status() != io.github.muxue1230.mi.api.machine.MachineStatus.OFF
                    && logic.batchesDone() == 0 && out.isEmpty(), "复机回到自动、空炉无产物");
            h.succeed();
        });
    }

    /** 服务端配置 controllers.defaultMode = NEW_OFF 时，新建成的砖砌熔炉默认交给外部（.auto=0），不自动加热。 */
    @GameTest(template = TEMPLATE, timeoutTicks = 120)
    public static void defaultModeNewOffPreventsAutoHeating(GameTestHelper h) {
        BlockPos ctrl = new BlockPos(4, 2, 3);
        ControllerBlockEntity be = build(h, "brick_furnace", ctrl, F, new int[0]);
        ItemPortBlockEntity in = itemIn(h, ctrl, -1, 0, 0);
        itemOut(h, ctrl, 1, 0, 0);
        var prev = MiServerConfig.defaultControllerMode;
        MiServerConfig.defaultControllerMode = MiServerConfig.DefaultControllerMode.NEW_OFF;
        try {
            form(h, be, "砖砌熔炉");
        } finally {
            MiServerConfig.defaultControllerMode = prev;
        }
        in.setItem(0, new ItemStack(MiItems.CRUSHED_IRON_ORE.get(), 4));
        in.setItem(1, new ItemStack(Items.COAL, 16));
        h.runAfterDelay(60, () -> {
            var logic = (ProcessMachineLogic) be.logic();
            double c = Temperature.toCelsius(logic.temperature());
            check(h, PlcBlock.PlcBlockEntity.dataPoint(be, "auto") == 0, "NEW_OFF 下新设施应为 auto=0");
            check(h, c < 25, "NEW_OFF 下不应自动点火加热，实际炉温 " + c);
            check(h, in.getItem(1).getCount() == 16, "NEW_OFF 下不应消耗燃料煤");
            h.succeed();
        });
    }

    /** 储罐安全阀整定 .relief 上限受罐体耐压约束（无法关保护），写低整定值（5 bar）提前起跳泄放；.sp / .heat 可写。 */
    @GameTest(template = TEMPLATE, timeoutTicks = 120)
    public static void fluidTankReliefSetpointAndHeaterControl(GameTestHelper h) {
        BlockPos ctrl = new BlockPos(4, 2, 3);
        ControllerBlockEntity be = build(h, "fluid_tank", ctrl, F, new int[]{1});
        FluidPortBlockEntity in = fluidIn(h, ctrl, -1, 0, 0);
        fluidOut(h, ctrl, 1, 0, 0);
        put(h, at(h, ctrl, F, 0, -1, 0), MiBlocks.SAFETY_VALVE.get().defaultBlockState());
        form(h, be, "储罐");
        be.setLabel("tank");
        var logic = (FluidTankLogic) be.logic();
        check(h, logic.writeControl("RELIEF", 999), "写 .relief 应被接受并钳制");
        check(h, PlcBlock.PlcBlockEntity.dataPoint(be, "relief") <= 16.01, "安全阀整定不应超过罐体耐压 16 bar");
        check(h, logic.writeControl("RELIEF", 5), "写 .relief=5 bar 应成功");
        check(h, logic.writeControl("SP", 120), "写 .sp=120 应成功");
        check(h, logic.writeControl("HEAT", 50), "写 .heat=50 应成功");
        check(h, PlcBlock.PlcBlockEntity.dataPoint(be, "sp") == 120, ".sp 应回读 120");
        check(h, PlcBlock.PlcBlockEntity.dataPoint(be, "auto") == 0, "接管后 .auto 应为 0");
        in.tank().fill(new TemperedFluid(MiFluids.COMPRESSED_AIR.get(), 1000, Temperature.ofCelsius(25)).withPressure(Units.bar(10)), false);
        h.succeedWhen(() -> check(h, logic.vented() > 0, "10 bar 气体进入 5 bar 整定安全阀应泄放"));
    }

    /** 断路器、齿轮箱、漏斗/传送带/机械臂过滤通过数据网络由工厂中控读写控制。 */
    @GameTest(template = TEMPLATE, timeoutTicks = 120)
    public static void breakerGearboxAndLogisticsFilterOverNetwork(GameTestHelper h) {
        var level = h.getLevel();
        BlockPos fcPos = h.absolutePos(new BlockPos(2, 1, 2));
        put(h, fcPos, MiControl.FACTORY_CONTROLLER.get().defaultBlockState());
        for (int x = 3; x <= 7; x++) put(h, h.absolutePos(new BlockPos(x, 1, 2)), MiControl.DATA_CABLE.get().defaultBlockState());

        BlockPos brkPos = h.absolutePos(new BlockPos(3, 1, 3));
        put(h, brkPos, MiControl.LV_BREAKER.get().defaultBlockState());
        var brk = (BreakerBlock.BreakerBlockEntity) level.getBlockEntity(brkPos);
        brk.setLabel("brk");

        BlockPos gbxPos = h.absolutePos(new BlockPos(4, 1, 3));
        put(h, gbxPos, MiPower.GEARBOX.get().defaultBlockState());
        var gbx = (GearboxBlock.GearboxBlockEntity) level.getBlockEntity(gbxPos);
        gbx.setLabel("gbx");

        BlockPos fnlPos = h.absolutePos(new BlockPos(5, 1, 3));
        put(h, fnlPos, MiTransport.FUNNEL.get().defaultBlockState());
        var fnl = (FunnelBlock.FunnelBlockEntity) level.getBlockEntity(fnlPos);
        fnl.setLabel("fnl");

        BlockPos cnvPos = h.absolutePos(new BlockPos(6, 1, 3));
        put(h, cnvPos, MiTransport.CONVEYOR.get().defaultBlockState());
        var cnv = (ConveyorBlock.ConveyorBlockEntity) level.getBlockEntity(cnvPos);
        cnv.setLabel("cnv");

        BlockPos armPos = h.absolutePos(new BlockPos(7, 1, 3));
        put(h, armPos, MiTransport.ROBOTIC_ARM.get().defaultBlockState());
        var arm = (RoboticArmBlock.ArmBlockEntity) level.getBlockEntity(armPos);
        arm.setLabel("arm");

        var fc = (PlcBlock.PlcBlockEntity) level.getBlockEntity(fcPos);
        PlcGameTests.equipStandard(fc);
        fc.setProgram("""
                SCAN 2
                item := CALL("mi:item_id", ITEM := "minecraft:iron_ingot")
                brk.setting := 1
                gbx.ratio := 2
                [redstone = 0] -> (brk.open := 1) (fnl.filter := item.ID) (cnv.filter := item.ID) (arm.filter := item.ID)
                [redstone > 0] -> (brk.close := 1) (fnl.filter := 0) (cnv.filter := 0) (arm.filter := 0)
                """);
        check(h, fc.buildError().isEmpty() && fc.program().errors().isEmpty(), "程序应无错误 " + fc.buildError());
        int ironId = BuiltInRegistries.ITEM.getId(Items.IRON_INGOT);

        h.runAfterDelay(30, () -> {
            check(h, level.getBlockState(brkPos).getValue(BreakerBlock.SETTING) == 1, "断路器整定应改为 1 档");
            check(h, level.getBlockState(brkPos).getValue(BreakerBlock.OPEN), "断路器应遥控分闸");
            check(h, brk.readControl("CLOSED") == 0 && brk.readControl("TRIPPED") == 0, "遥控分闸不应记为故障跳闸");
            check(h, gbx.ratio() == 0.5 && gbx.readControl("RATIO") == 2, "齿轮箱变比应切到 2 档 (×1/2)");
            check(h, fnl.readControl("FILTER") == ironId, "漏斗过滤应设为铁锭 ID=" + ironId);
            check(h, cnv.readControl("FILTER") == ironId, "传送带过滤应设为铁锭");
            check(h, arm.readControl("FILTER") == ironId, "机械臂过滤应设为铁锭");
            put(h, h.absolutePos(new BlockPos(1, 1, 2)), Blocks.REDSTONE_BLOCK.defaultBlockState());
        });
        h.runAfterDelay(60, () -> {
            check(h, !level.getBlockState(brkPos).getValue(BreakerBlock.OPEN) && brk.readControl("CLOSED") == 1, "断路器应遥控合闸");
            check(h, fnl.readControl("FILTER") == 0 && cnv.readControl("FILTER") == 0 && arm.readControl("FILTER") == 0, "写 0 应清空三者过滤");
            h.succeed();
        });
    }

    /** 直流换流站：PLC 写 .inverting 在整流 / 逆变间切换（包括从整流态切换）。 */
    @GameTest(template = TEMPLATE, timeoutTicks = 20)
    public static void hvdcConverterInvertingFromControlPoint(GameTestHelper h) {
        CompoundTag tag = new CompoundTag();
        tag.putBoolean("reversible", true);
        tag.putString("current_in", "ac");
        tag.putString("current_out", "dc");
        PowerConversionLogic logic = new PowerConversionLogic(tag);
        check(h, !logic.inverting() && logic.currentIn() == CurrentType.AC && logic.currentOut() == CurrentType.DC, "初始应为整流");
        check(h, logic.writeControl("INVERTING", 1), "整流态下也应允许写 INVERTING=1");
        check(h, logic.inverting() && logic.currentIn() == CurrentType.DC && logic.currentOut() == CurrentType.AC, "应切换为逆变");
        check(h, logic.writeControl("INVERTING", 0), "应允许切回整流");
        check(h, !logic.inverting() && logic.currentIn() == CurrentType.AC && logic.currentOut() == CurrentType.DC, "应恢复整流");
        h.succeed();
    }
}
