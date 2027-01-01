package io.github.muxue1230.mi.neoforge.gametest;

import io.github.muxue1230.mi.api.MiConstants;
import io.github.muxue1230.mi.core.config.MiConfigurable;
import io.github.muxue1230.mi.logistics.MiLogistics;
import io.github.muxue1230.mi.logistics.pipe.PipeBlock;
import io.github.muxue1230.mi.machines.MiConstruction;
import io.github.muxue1230.mi.machines.MiControl;
import io.github.muxue1230.mi.machines.MiPower;
import io.github.muxue1230.mi.machines.RoutePlateBlock;
import io.github.muxue1230.mi.machines.power.BreakerBlock;
import io.github.muxue1230.mi.machines.power.EnergyStorageBlock;
import io.github.muxue1230.mi.machines.power.PlantFittings;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import static io.github.muxue1230.mi.neoforge.gametest.MultiblockGameTests.check;
import static io.github.muxue1230.mi.neoforge.gametest.MvpGameTests.TEMPLATE;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.OPEN;

@GameTestHolder(MiConstants.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ConstructionGameTests {
    private ConstructionGameTests() {}

    @GameTest(template = TEMPLATE)
    public static void routePlateIsPaintNotANetworkEndpoint(GameTestHelper h) {
        var at = new BlockPos(3, 2, 4);
        h.setBlock(at.west(), MiLogistics.STEEL_FLUID_PIPE.get());
        h.setBlock(at.east(), MiPower.LV_CABLE.get());
        h.setBlock(at, MiConstruction.ROUTE_PLATE.get());
        var plate = (RoutePlateBlock.Plate) h.getBlockEntity(at);
        check(h, !h.getBlockState(at.west()).getValue(PipeBlock.SIDES.get(Direction.EAST))
                && !h.getBlockState(at.east()).getValue(PipeBlock.SIDES.get(Direction.WEST)), "Phantom branch");
        var player = h.makeMockPlayer(GameType.SURVIVAL);
        var tag = new ItemStack(Items.NAME_TAG);
        tag.set(DataComponents.CUSTOM_NAME, Component.literal("蒸汽 S-01"));
        player.setItemInHand(InteractionHand.MAIN_HAND, tag);
        h.useBlock(at, player);
        var dye = new ItemStack(Items.LIGHT_BLUE_DYE, 2);
        player.setItemInHand(InteractionHand.MAIN_HAND, dye);
        h.useBlock(at, player);
        h.useBlock(at, player);
        check(h, "蒸汽 S-01".equals(plate.caption()) && plate.ink() == DyeColor.LIGHT_BLUE && dye.getCount() == 1,
                "Name tag or dye failed");
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        for (int turn = 1; turn <= 6; turn++) {
            h.useBlock(at, player);
            check(h, plate.arrow() == turn % 5, "Wrong direction at turn " + turn);
        }
        player.setShiftKeyDown(true);
        h.useBlock(at, player);
        player.setShiftKeyDown(false);
        check(h, plate.arrow() == 1, "Reading the plate changed the arrow");
        var regs = h.getLevel().registryAccess();
        var config = MiConfigurable.exportSafe(plate, regs);
        var copyPos = at.south(2);
        h.setBlock(copyPos, MiConstruction.ROUTE_PLATE.get().defaultBlockState().setValue(RoutePlateBlock.WALL, true));
        var copy = (RoutePlateBlock.Plate) h.getBlockEntity(copyPos);
        copy.loadWithComponents(config, regs);
        check(h, config.equals(MiConfigurable.exportSafe(copy, regs)) && copy.getBlockState().getValue(RoutePlateBlock.WALL),
                "Plate lost its paint or changed its support");
        var extra = config.copy();
        extra.putString("caption", "\n§" + "A".repeat(48));
        extra.putInt("arrow", -22);
        extra.putInt("energy", 10_000);
        copy.readConfig(extra, regs);
        check(h, copy.caption().equals("A".repeat(24)) && copy.arrow() == 0
                && !MiConfigurable.exportSafe(copy, regs).contains("energy"), "Malformed plate config escaped");
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.PAPER));
        h.useBlock(at, player);
        check(h, plate.caption().isEmpty() && plate.arrow() == 1, "Erasing caption reset arrow");
        h.succeed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 280)
    public static void plcDrivesTowerLampAndIsolatesItsPowerThroughJunction(GameTestHelper h) {
        var isolator = new BlockPos(3, 2, 4);
        var lamp = new BlockPos(5, 2, 4);
        h.setBlock(1, 2, 4, MiPower.LV_SUPERCAPACITOR.get());
        var source = (EnergyStorageBlock.StorageBlockEntity) h.getBlockEntity(new BlockPos(1, 2, 4));
        source.setStored(450_000);
        h.setBlock(2, 2, 4, MiPower.LV_CABLE.get());
        h.setBlock(isolator, MiControl.LV_CABINET.get());
        var cabinet = (BreakerBlock.BreakerBlockEntity) h.getBlockEntity(isolator);
        cabinet.setLabel("panel");
        h.setBlock(4, 2, 4, MiPower.LV_CABLE_TRAY.get());
        h.setBlock(lamp, MiPower.STACK_LIGHT.get());
        h.setBlock(3, 2, 3, MiControl.DATA_CABLE.get());
        h.setBlock(4, 2, 3, MiControl.DATA_JUNCTION.get());
        var host = PlcGameTests.plc(h, new BlockPos(5, 2, 3), """
                SCAN 2
                counter := counter + 1
                [counter < 20] -> (SIGNAL 0)
                [counter >= 20 AND counter < 40] -> (SIGNAL 4)
                [counter >= 40] -> (SIGNAL 15)
                [counter = 60] -> (panel.open := 1)
                [counter = 100] -> (panel.close := 1)
                """);
        h.runAfterDelay(25, () -> {
            lens(h, lamp, 0, true);
            check(h, source.stored() < 450_000, "Lamp drew no current through tray");
        });
        h.runAfterDelay(60, () -> lens(h, lamp, 1, true));
        h.runAfterDelay(100, () -> lens(h, lamp, 2, true));
        h.runAfterDelay(175, () -> {
            check(h, cabinet.readControl("OPEN") == 1 && !cabinet.tripped(), "Remote open via data box failed");
            lens(h, lamp, 2, false);
        });
        h.runAfterDelay(240, () -> {
            check(h, host.fault() == null && cabinet.readControl("CLOSED") == 1, "Could not restore branch");
            lens(h, lamp, 2, true);
            h.succeed();
        });
    }

    private static void lens(GameTestHelper h, BlockPos lamp, int band, boolean lit) {
        var state = h.getBlockState(lamp);
        check(h, state.getValue(PlantFittings.StackLight.BAND) == band
                && state.getLightEmission(h.getLevel(), h.absolutePos(lamp)) == (lit ? 15 : 0),
                "Expected lens " + band + " lit=" + lit + ", got " + state);
    }

    @GameTest(template = TEMPLATE)
    public static void pipeRestsOnSteelWithoutSpawningAnOutlet(GameTestHelper h) {
        BlockPos pos = new BlockPos(3, 3, 3);
        var down = PipeBlock.SIDES.get(Direction.DOWN);
        h.setBlock(pos, MiLogistics.STEEL_FLUID_PIPE.get().defaultBlockState().setValue(PipeBlock.CORROSION, 2));
        for (var rack : new net.minecraft.world.level.block.Block[]{MiConstruction.RACK_POST.get(),
                MiConstruction.GIRDER.get(), MiConstruction.BRACKET.get()}) {
            h.setBlock(pos.below(), rack);
            var state = h.getBlockState(pos);
            check(h, state.getValue(PipeBlock.SADDLE) && !state.getValue(down), "No saddle on " + rack);
            h.setBlock(pos.below(), Blocks.AIR);
            check(h, !h.getBlockState(pos).getValue(PipeBlock.SADDLE), "Floating saddle");
        }
        h.setBlock(pos.below(), MiLogistics.STEEL_FLUID_PIPE.get());
        var state = h.getBlockState(pos);
        check(h, !state.getValue(PipeBlock.SADDLE) && state.getValue(down)
                && state.getValue(PipeBlock.CORROSION) == 2, "Downward flow arm or wear lost");
        h.succeed();
    }

    @GameTest(template = TEMPLATE)
    public static void climbAndPassThroughMaintenanceGate(GameTestHelper h) {
        h.setBlock(4, 1, 1, Blocks.SMOOTH_STONE);
        h.setBlock(4, 2, 2, MiConstruction.STEPS.get());
        for (int z = 3; z <= 7; z++) h.setBlock(4, 2, z, MiConstruction.WALKWAY.get());
        var gate = new BlockPos(4, 3, 4);
        h.setBlock(gate, MiConstruction.GATE.get());
        var player = h.makeMockPlayer(GameType.SURVIVAL);
        var floor = h.absolutePos(new BlockPos(4, 2, 1));
        player.setPos(floor.getX() + .5, floor.getY(), floor.getZ() + .5);
        var stride = new Vec3(0, -.08, .1);
        for (int i = 0; i < 40; i++) player.move(MoverType.SELF, stride);
        check(h, Math.abs(player.getY() - floor.getY() - 1) < .001, "Could not walk up both treads");
        double stopped = player.getZ() - floor.getZ();
        check(h, stopped > 3.4 && stopped < 3.6, "Gate missed the player or steps obstructed: " + stopped);
        h.useBlock(gate, player);
        check(h, h.getBlockState(gate).getValue(OPEN), "Hand release");
        for (int i = 0; i < 20; i++) player.move(MoverType.SELF, stride);
        check(h, player.getZ() - floor.getZ() > 5.4 && Math.abs(player.getY() - floor.getY() - 1) < .001,
                "Not enough clearance or grating lost support");
        h.useBlock(gate, player);
        check(h, !h.getBlockState(gate).getValue(OPEN), "Manual close");
        h.setBlock(gate.east(), Blocks.REDSTONE_BLOCK);
        check(h, h.getBlockState(gate).getValue(OPEN), "Powered release");
        h.setBlock(gate.east(), Blocks.AIR);
        check(h, !h.getBlockState(gate).getValue(OPEN), "Falling edge did not close the gate");
        h.succeed();
    }
}
