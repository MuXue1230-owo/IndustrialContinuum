package io.github.muxue1230.mi.neoforge.gametest;

import io.github.muxue1230.mi.api.MiConstants;
import io.github.muxue1230.mi.api.energy.EnergyMedium;
import io.github.muxue1230.mi.api.unit.Temperature;
import io.github.muxue1230.mi.logistics.port.FluidPortBlockEntity;
import io.github.muxue1230.mi.machines.MiControl;
import io.github.muxue1230.mi.machines.MiItems;
import io.github.muxue1230.mi.machines.MiPower;
import io.github.muxue1230.mi.machines.control.BasicControllerBlock;
import io.github.muxue1230.mi.machines.effect.RunIndicator;
import io.github.muxue1230.mi.machines.logic.ProcessMachineLogic;
import io.github.muxue1230.mi.machines.power.AirBlowerBlock;
import io.github.muxue1230.mi.machines.power.ChunkLoaderBlock;
import io.github.muxue1230.mi.machines.power.EnergyPortBlockEntity;
import io.github.muxue1230.mi.machines.power.EnergyStorageBlock;
import io.github.muxue1230.mi.machines.power.ElectricMotorBlock;
import io.github.muxue1230.mi.machines.power.HeaterBlock;
import io.github.muxue1230.mi.machines.power.LineNetworks;
import io.github.muxue1230.mi.machines.power.ServiceProfile;
import io.github.muxue1230.mi.machines.power.WaterPumpBlock;
import io.github.muxue1230.mi.multiblock.block.ControllerBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import static io.github.muxue1230.mi.neoforge.gametest.MultiblockGameTests.build;
import static io.github.muxue1230.mi.neoforge.gametest.MultiblockGameTests.check;
import static io.github.muxue1230.mi.neoforge.gametest.MvpGameTests.F;
import static io.github.muxue1230.mi.neoforge.gametest.MvpGameTests.TEMPLATE;
import static io.github.muxue1230.mi.neoforge.gametest.MvpGameTests.form;
import static io.github.muxue1230.mi.neoforge.gametest.MvpGameTests.reason;
import static io.github.muxue1230.mi.neoforge.gametest.ProcessGameTests.at;
import static io.github.muxue1230.mi.neoforge.gametest.ProcessGameTests.line;
import static io.github.muxue1230.mi.neoforge.gametest.ProcessGameTests.place;
import static io.github.muxue1230.mi.neoforge.gametest.ProcessGameTests.put;

/** 能源补全：特高压变电站、超级电容、飞轮、热网。 */
@GameTestHolder(MiConstants.MOD_ID)
@PrefixGameTestTemplate(false)
public final class EnergyStorageGameTests {
    private EnergyStorageGameTests() {}

    /** 特高压变电站：UHV 进线降压送到 EHV 出线。 */
    @GameTest(template = TEMPLATE, timeoutTicks = 200)
    public static void uhvSubstationStepsDownToEhv(GameTestHelper h) {
        BlockPos ctrl = new BlockPos(4, 1, 2);
        ControllerBlockEntity be = build(h, "uhv_substation", ctrl, F, new int[0]);
        place(h, at(h, ctrl, F, -1, 0, 0), MiPower.UHV_ENERGY_PORT.get(), EnergyPortBlockEntity.class);
        EnergyPortBlockEntity out = place(h, at(h, ctrl, F, 1, 0, 0), MiPower.EHV_ENERGY_OUTPUT_PORT.get(), EnergyPortBlockEntity.class);
        form(h, be, "特高压变电站");
        put(h, at(h, ctrl, F, -1, 0, -1), MiPower.CREATIVE_GENERATOR.get().defaultBlockState());
        h.succeedWhen(() -> check(h, out.buffer().stored() > 100_000,
                "EHV 出线口应收到降压后的电，实际 " + out.buffer().stored() + "，状态 " + reason(be)));
    }

    @GameTest(template = TEMPLATE)
    public static void reserveCapacityDoesNotCountAsCurrent(GameTestHelper h) {
        var lines = LineNetworks.get(h.getLevel());
        var anchor = h.absolutePos(new BlockPos(1, 1, 1));
        for (int y = 0; y < 4; y++) for (int z = 0; z < 7; z++) for (int x = 0; x < 7; x++) {
            put(h, anchor.offset(x, y, z), MiPower.LV_CABLE.get().defaultBlockState());
        }
        var banks = new EnergyStorageBlock.StorageBlockEntity[36];
        for (int i = 0; i < banks.length; i++) {
            banks[i] = place(h, anchor.offset(i % 6, 4, i / 6), MiPower.LV_SUPERCAPACITOR.get(),
                    EnergyStorageBlock.StorageBlockEntity.class);
        }
        var load = anchor.offset(6, 4, 6);
        for (int active : new int[]{1, 36}) {
            for (int i = 0; i < active; i++) banks[i].setStored(100_000);
            var motor = place(h, load, MiPower.ELECTRIC_MOTOR.get(), ElectricMotorBlock.MotorBlockEntity.class);
            lines.invalidate(anchor);
            lines.pump(banks[0].getBlockPos(), EnergyMedium.ELECTRIC);
            var net = lines.netAt(anchor);
            check(h, motor.endpoint(EnergyMedium.ELECTRIC).demand() == 0 && net.lastPower() == 20_000,
                    active + " banks cannot feed a 20 kW motor: " + net.lastPower());
            // Core's lumped circuit uses all 196 sections. MI-P measures the current in each branch.
            if (!ServiceProfile.enabled()) {
                double watts = 50 * 50 * 196 * 0.0008;
                check(h, Math.abs(net.lossWatts() - watts) < 1e-7, "Loss must follow 50 A, got " + net.lossWatts());
            }
            long debit = active * 100_000L;
            for (var bank : banks) debit -= bank.stored();
            check(h, Math.abs(debit - 10_000 - net.lossWatts() / 2) < 1.000001, "Wrong source debit " + debit);
            put(h, load, Blocks.AIR.defaultBlockState());
        }
        lines.invalidate(anchor);
        lines.pump(banks[0].getBlockPos(), EnergyMedium.ELECTRIC);
        check(h, lines.netAt(anchor).lossWatts() == 0, "Disconnected motor still costs energy");
        h.succeed();
    }

    /** 超级电容：有电时充满余量，断电后给区块加载器供电。 */
    @GameTest(template = TEMPLATE, timeoutTicks = 300)
    public static void supercapacitorRidesThroughOutage(GameTestHelper h) {
        var level = h.getLevel();
        BlockPos gen = new BlockPos(1, 2, 4);
        for (int x = 2; x <= 4; x++) put(h, h.absolutePos(new BlockPos(x, 2, 4)), line(MiPower.LV_CABLE.get(), Direction.Axis.X));
        put(h, h.absolutePos(gen), MiPower.CREATIVE_GENERATOR.get().defaultBlockState());
        put(h, h.absolutePos(new BlockPos(3, 3, 4)), MiPower.LV_SUPERCAPACITOR.get().defaultBlockState());
        put(h, h.absolutePos(new BlockPos(5, 2, 4)), MiPower.CHUNK_LOADER.get().defaultBlockState());
        var cap = (EnergyStorageBlock.StorageBlockEntity) level.getBlockEntity(h.absolutePos(new BlockPos(3, 3, 4)));
        var loader = (ChunkLoaderBlock.LoaderBlockEntity) level.getBlockEntity(h.absolutePos(new BlockPos(5, 2, 4)));
        h.runAfterDelay(60, () -> {
            check(h, cap.stored() > 50_000, "有电时超级电容应在充电，实际 " + cap.stored());
            check(h, loader.loading(), "区块加载器应在工作");
            put(h, h.absolutePos(gen), Blocks.AIR.defaultBlockState());
            long before = cap.stored();
            h.runAfterDelay(120, () -> {
                check(h, loader.loading(), "断电后超级电容应继续给区块加载器供电");
                check(h, cap.stored() < before, "超级电容应在放电：之前 " + before + "，现在 " + cap.stored());
                h.succeed();
            });
        });
    }

    // Stop the formed receiver so its inlet retains exactly what the adjacent drive sent.
    private static FluidPortBlockEntity receiver(GameTestHelper h, BlockPos drive) {
        var ctrl = drive.east(2);
        var tank = build(h, "fluid_tank", ctrl, F, new int[]{1});
        var in = MvpGameTests.fluidIn(h, ctrl, 1, 0, 0);
        MvpGameTests.fluidOut(h, ctrl, -1, 0, 0);
        form(h, tank, "Drive receiver");
        tank.machine().turnOff(BasicControllerBlock.STOPPED_BY_PLC, h.getLevel().getGameTime());
        return in;
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 145)
    public static void deliveredFlowDrivesPumpAndBlowerIndicators(GameTestHelper h) {
        BlockPos pumpPos = new BlockPos(4, 2, 3);
        BlockPos fanPos = new BlockPos(4, 2, 6);
        h.setBlock(4, 2, 4, MiPower.LV_SUPERCAPACITOR.get());
        ((EnergyStorageBlock.StorageBlockEntity) h.getBlockEntity(new BlockPos(4, 2, 4))).setStored(450_000);
        h.setBlock(4, 2, 5, MiPower.LV_CABLE.get());
        h.setBlock(4, 3, 4, MiPower.LV_CABLE.get());
        h.setBlock(pumpPos.above(), MiPower.LV_CABLE.get());
        h.setBlock(pumpPos, MiPower.WATER_PUMP.get());
        h.setBlock(fanPos, MiPower.AIR_BLOWER.get());
        for (var d : Direction.Plane.HORIZONTAL) h.setBlock(pumpPos.below().relative(d), Blocks.GLASS);
        h.setBlock(pumpPos.below(), Blocks.WATER);
        var out = receiver(h, pumpPos);
        var pump = (WaterPumpBlock.PumpBlockEntity) h.getBlockEntity(pumpPos);
        var fan = (AirBlowerBlock.BlowerBlockEntity) h.getBlockEntity(fanPos);
        pump.setLabel("intake");
        h.setBlock(pumpPos.west(), MiControl.DATA_CABLE.get());
        PlcGameTests.plc(h, pumpPos.west(2), """
                SCAN 2
                [redstone = 0] -> (intake.speed := 25)
                [redstone > 0] -> (intake.speed := 100)
                """);
        long[] low = new long[1];
        h.runAfterDelay(40, () -> {
            low[0] = out.tank().amount();
            check(h, low[0] > 0 && low[0] < 1000 && h.getBlockState(pumpPos).getValue(RunIndicator.LOAD) == 2
                    && pump.animRpm() == 30, "Quarter pump " + low[0] + " mB " + h.getBlockState(pumpPos));
            check(h, fan.animRpm() == 0, "Fan running without an air outlet");
            h.setBlock(pumpPos.west(3), Blocks.REDSTONE_BLOCK);
            receiver(h, fanPos);
        });
        h.runAfterDelay(80, () -> {
            check(h, out.tank().amount() - low[0] >= 1600 && pump.animRpm() == 120,
                    "No flow response to the PLC " + h.getBlockState(pumpPos));
            check(h, fan.animRpm() == 300, "Fan did not reach rated delivery " + h.getBlockState(fanPos));
            h.setBlock(pumpPos.below(), Blocks.GLASS);
            var air = ((FluidPortBlockEntity) h.getBlockEntity(fanPos.east())).tank();
            check(h, air.amount() >= 300, "Fan indicated full speed but delivered " + air.amount() + " mB");
            air.fill(air.content().withAmount(air.capacity()), false);
        });
        h.runAfterDelay(120, () -> {
            check(h, h.getBlockState(pumpPos).getValue(RunIndicator.LOAD) == 0
                    && pump.animRpm() == 0 && fan.animRpm() == 0, "No flow should spin down both machines");
            h.succeed();
        });
    }

    /** 工业 LED 灯：接上 LV 电就亮（亮度 15），断电后熄灭。 */
    @GameTest(template = TEMPLATE, timeoutTicks = 200)
    public static void ledLampLightsWhenPowered(GameTestHelper h) {
        var level = h.getLevel();
        BlockPos gen = new BlockPos(1, 2, 4);
        for (int x = 2; x <= 4; x++) put(h, h.absolutePos(new BlockPos(x, 2, 4)), line(MiPower.LV_CABLE.get(), Direction.Axis.X));
        put(h, h.absolutePos(gen), MiPower.CREATIVE_GENERATOR.get().defaultBlockState());
        BlockPos lampPos = h.absolutePos(new BlockPos(5, 2, 4));
        put(h, lampPos, MiPower.LED_LAMP.get().defaultBlockState());
        h.runAfterDelay(40, () -> {
            check(h, level.getBlockState(lampPos).getLightEmission(level, lampPos) == 15, "通电后 LED 灯应亮度 15");
            put(h, h.absolutePos(gen), Blocks.AIR.defaultBlockState());
            h.runAfterDelay(60, () -> {
                check(h, level.getBlockState(lampPos).getLightEmission(level, lampPos) == 0, "断电后 LED 灯应熄灭");
                h.succeed();
            });
        });
    }

    /** 飞轮：接在传动轴上吃余量储能。 */
    @GameTest(template = TEMPLATE, timeoutTicks = 200)
    public static void flywheelStoresShaftPower(GameTestHelper h) {
        put(h, h.absolutePos(new BlockPos(1, 2, 4)), MiPower.CREATIVE_MOTOR.get().defaultBlockState());
        for (int x = 2; x <= 3; x++) put(h, h.absolutePos(new BlockPos(x, 2, 4)), line(MiPower.SHAFT.get(), Direction.Axis.X));
        put(h, h.absolutePos(new BlockPos(4, 2, 4)), MiPower.FLYWHEEL.get().defaultBlockState());
        var fly = (EnergyStorageBlock.StorageBlockEntity) h.getLevel().getBlockEntity(h.absolutePos(new BlockPos(4, 2, 4)));
        h.succeedWhen(() -> check(h, fly.stored() > 100_000, "飞轮应储能，实际 " + fly.stored()));
    }

    /** 热网：燃烧加热器经热管把热送进砖砌熔炉的热口，炉子不烧自己的燃料也能升温。 */
    @GameTest(template = TEMPLATE, timeoutTicks = 400)
    public static void heatPipeWarmsFurnace(GameTestHelper h) {
        BlockPos ctrl = new BlockPos(4, 2, 3);
        ControllerBlockEntity be = build(h, "brick_furnace", ctrl, F, new int[0]);
        place(h, at(h, ctrl, F, -1, 0, 0), MiPower.HEAT_PORT.get(), EnergyPortBlockEntity.class);
        form(h, be, "砖砌熔炉");
        var fs = io.github.muxue1230.mi.machines.logic.FacilityStorage.of(h.getLevel(), h.absolutePos(ctrl));
        fs.itemIn().setItem(0, new ItemStack(MiItems.CRUSHED_COPPER_ORE.get(), 3));
        fs.itemIn().setItem(1, new ItemStack(MiItems.CRUSHED_TIN_ORE.get(), 1));
        put(h, at(h, ctrl, F, -1, 0, -1), line(MiPower.HEAT_PIPE.get(), Direction.Axis.Z));
        put(h, at(h, ctrl, F, -1, 0, -2), MiPower.COMBUSTION_HEATER.get().defaultBlockState());
        var heater = (HeaterBlock.HeaterBlockEntity) h.getLevel().getBlockEntity(at(h, ctrl, F, -1, 0, -2));
        heater.setItem(0, new ItemStack(Items.COAL, 16));
        var logic = (ProcessMachineLogic) be.logic();
        h.succeedWhen(() -> check(h, Temperature.toCelsius(logic.temperature()) > 80,
                "热管送热后炉温应升高，实际 " + Temperature.toCelsius(logic.temperature()) + " °C，状态 " + reason(be)));
    }
}
