package io.github.muxue1230.mi.neoforge.client;

import io.github.muxue1230.mi.api.MiConstants;
import io.github.muxue1230.mi.api.fluid.TemperedFluid;
import io.github.muxue1230.mi.api.unit.Temperature;
import io.github.muxue1230.mi.api.unit.Units;
import io.github.muxue1230.mi.core.config.MiClientConfig;
import io.github.muxue1230.mi.logistics.MiLogistics;
import io.github.muxue1230.mi.logistics.port.FluidPortBlockEntity;
import io.github.muxue1230.mi.machines.MiBlocks;
import io.github.muxue1230.mi.machines.MiFluids;
import io.github.muxue1230.mi.machines.control.BasicControllerBlock;
import io.github.muxue1230.mi.machines.effect.MachineControllerBlock;
import io.github.muxue1230.mi.machines.env.MiEnvironment;
import io.github.muxue1230.mi.machines.env.VentBlock;
import io.github.muxue1230.mi.machines.gui.FacilityMenu;
import io.github.muxue1230.mi.machines.gui.ThermalReadout;
import io.github.muxue1230.mi.machines.logic.FacilityStorage;
import io.github.muxue1230.mi.machines.logic.FluidTankLogic;
import io.github.muxue1230.mi.machines.logic.ProcessMachineLogic;
import io.github.muxue1230.mi.multiblock.StructureRegistry;
import io.github.muxue1230.mi.multiblock.Transform;
import io.github.muxue1230.mi.multiblock.block.ControllerBlockEntity;
import io.github.muxue1230.mi.multiblock.block.MiBlockStateProperties;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

import static io.github.muxue1230.mi.neoforge.client.DevGuiCheck.server;
import static io.github.muxue1230.mi.neoforge.client.DevGuiCheck.shot;

/** Isolated client fixture. Calibrated embers, coal-only ignition and real steam discharge. */
final class DevGuiCheckThermal {
    private static final BlockPos ROW = new BlockPos(113, 221, 56);
    private static final int[] CALIBRATION = {20, 650, 940, 1200};
    private static final Transform NORTH = new Transform(Direction.NORTH, false);

    static void platform(ServerLevel level, BlockPos origin, int height, Block backdrop) {
        for (int x = -11; x <= 11; x++) for (int z = -10; z <= 4; z++) {
            var p = origin.offset(x, -2, z);
            level.setBlock(p, Blocks.POLISHED_ANDESITE.defaultBlockState(), 3);
            for (int y = 1; y <= height; y++)
                level.setBlock(p.above(y), (z == 4 ? backdrop : Blocks.AIR).defaultBlockState(), 3);
        }
    }

    static ControllerBlockEntity furnace(ServerLevel level, BlockPos at) {
        var def = StructureRegistry.INSTANCE.get(MiConstants.id("brick_furnace")).orElseThrow();
        for (var c : def.layout(new int[0])) level.setBlock(NORTH.apply(at, c.x(), c.y(), c.z()),
                DevGuiCheck.galleryState(c.matcher(), Direction.NORTH), 3);
        var be = (ControllerBlockEntity) level.getBlockEntity(at);
        if (!be.tryForm(null, true)) throw new IllegalStateException(be.lastErrors().toString());
        return be;
    }

    private static void build(ServerLevel level, ServerPlayer sp) {
        sp.setGameMode(GameType.CREATIVE);
        sp.getAbilities().flying = true;
        sp.onUpdateAbilities();
        sp.teleportTo(level, ROW.getX() + .5, ROW.getY() + .3, ROW.getZ() - 7.4, 0, 9);
        level.setDayTime(18000);
        platform(level, ROW, 7, Blocks.DEEPSLATE_BRICKS);
        for (int i = 0; i < CALIBRATION.length; i++) {
            var be = furnace(level, ROW.east(6 - i * 4));
            be.machine().turnOff(BasicControllerBlock.STOPPED_BY_PLC, level.getGameTime());
            if (i != 0) ((ProcessMachineLogic) be.logic()).setTemperature(Temperature.ofCelsius(CALIBRATION[i]));
        }
    }

    private static final BlockPos TANK = ROW.east(30), STEAM = TANK.east(4), SMOKE = TANK.west(4);
    private static long fed, fuelAt;
    private static double coalTemperature;

    private static void plumbing(ServerLevel level, ServerPlayer sp) {
        sp.teleportTo(level, TANK.getX() + .5, TANK.getY() + .8, TANK.getZ() - 7.3, 0, 4);
        level.setDayTime(5000);
        fed = 0;
        platform(level, TANK, 10, Blocks.LIGHT_GRAY_CONCRETE);
        var def = StructureRegistry.INSTANCE.get(MiConstants.id("fluid_tank")).orElseThrow();
        for (var c : def.layout(new int[]{1})) level.setBlock(NORTH.apply(TANK, c.x(), c.y(), c.z()),
                DevGuiCheck.galleryState(c.matcher(), Direction.NORTH), 3);
        level.setBlock(TANK.east(), MiLogistics.FLUID_INPUT_PORT.get().defaultBlockState(), 3);
        level.setBlock(TANK.west(), MiLogistics.FLUID_OUTPUT_PORT.get().defaultBlockState(), 3);
        level.setBlock(TANK.above(2), MiBlocks.SAFETY_VALVE.get().defaultBlockState(), 3);
        var be = (ControllerBlockEntity) level.getBlockEntity(TANK);
        if (!be.tryForm(null, true)) throw new IllegalStateException(be.lastErrors().toString());
        for (var stack : new BlockPos[]{STEAM, SMOKE}) {
            level.setBlock(stack.below(), MiBlocks.MACHINE_CASING.get().defaultBlockState(), 3);
            level.setBlock(stack, MiEnvironment.CHIMNEY.get().defaultBlockState(), 3);
        }
    }

    private static void feed(ServerLevel level, ServerPlayer sp) {
        var inlet = (FluidPortBlockEntity) level.getBlockEntity(TANK.east());
        fed += inlet.fillExternal(new TemperedFluid(MiFluids.HIGH_PRESSURE_STEAM.get(), 200,
                Temperature.ofCelsius(400), Units.bar(40), TemperedFluid.DEFAULT_PURITY), false);
        ((VentBlock.VentBlockEntity) level.getBlockEntity(STEAM)).receive(
                new TemperedFluid(MiFluids.LOW_PRESSURE_STEAM.get(), 10, Temperature.ofCelsius(180)), false);
        ((VentBlock.VentBlockEntity) level.getBlockEntity(SMOKE)).receive(
                new TemperedFluid(MiFluids.FLUE_GAS.get(), 10, Temperature.ofCelsius(150)), false);
    }

    private static void checkPlumes(Minecraft mc, boolean flowing) {
        if (mc.level.getBlockState(STEAM).getValue(VentBlock.PLUME) != (flowing ? VentBlock.STEAM : 0)
                || mc.level.getBlockState(SMOKE).getValue(VentBlock.PLUME) != (flowing ? VentBlock.SMOKE : 0))
            throw new IllegalStateException("Stack state mismatch, flowing=" + flowing);
    }

    static void tick(Minecraft mc, int tick) {
        mc.getToasts().clear();
        var first = ROW.east(6);
        if (tick >= 382 && tick < 497 && tick % 4 == 0) server(DevGuiCheckThermal::feed);
        switch (tick) {
            case 35 -> { mc.options.hideGui = true; server(DevGuiCheckThermal::build); }
            case 127 -> {
                for (int i = 0; i < CALIBRATION.length; i++) {
                    var p = ROW.east(6 - i * 4);
                    var state = mc.level.getBlockState(p);
                    if (state.getValue(MachineControllerBlock.EMBERS) != i || state.getValue(MiBlockStateProperties.ACTIVE)
                            || state.getLightEmission(mc.level, p) != 4 * i)
                        throw new IllegalStateException("Unexpected stopped hearth " + state);
                }
                shot("thermal_lining");
                server((level, sp) -> {
                    var be = (ControllerBlockEntity) level.getBlockEntity(first);
                    sp.teleportTo(level, first.getX() + .5, first.getY(), first.getZ() - 3, 0, 10);
                    sp.getInventory().setItem(9, new ItemStack(Items.COAL, 4));
                    ControllerBlockEntity.menuOpener.accept(sp, be);
                });
            }
            case 155 -> {
                var menu = (FacilityMenu) mc.player.containerMenu;
                if (!"off".equals(menu.data().getString("status")) || !menu.data().getBoolean("internal"))
                    throw new IllegalStateException("Expected a stopped starter furnace with local slots");
                mc.gameMode.handleInventoryButtonClick(menu.containerId, FacilityMenu.BTN_POWER);
            }
            case 225 -> {
                var menu = (FacilityMenu) mc.player.containerMenu;
                if (!"idle".equals(menu.data().getString("status")) || !menu.getSlot(FacilityMenu.PLAYER).getItem().is(Items.COAL))
                    throw new IllegalStateException("Expected empty running furnace and coal in inventory");
                server((level, sp) -> fuelAt = level.getGameTime());
                mc.gameMode.handleInventoryMouseClick(menu.containerId, FacilityMenu.PLAYER, 0, ClickType.QUICK_MOVE, mc.player);
            }
            case 305 -> {
                var menu = (FacilityMenu) mc.player.containerMenu;
                if (!ProcessMachineLogic.PREHEATING.translationKey().equals(menu.data().getString("reason"))
                        || menu.getSlot(FacilityMenu.IN).getItem().getCount() != 3
                        || menu.getSlot(FacilityMenu.OUT).hasItem() || menu.getSlot(FacilityMenu.PLAYER).hasItem())
                    throw new IllegalStateException("Coal-only preheat did not reach menu");
                shot("thermal_menu");
                mc.player.closeContainer();
                server((level, sp) -> sp.teleportTo(level, ROW.getX() + .5, ROW.getY() + .3, ROW.getZ() - 7.4, 0, 9));
            }
            case 346 -> {
                shot("thermal_preheat");
                if (!mc.level.getBlockState(first).getValue(MiBlockStateProperties.ACTIVE))
                    throw new IllegalStateException("Coal-only furnace not firing");
                server((level, sp) -> {
                    var be = (ControllerBlockEntity) level.getBlockEntity(first);
                    var store = FacilityStorage.of(level, first);
                    double c = Temperature.toCelsius(((ProcessMachineLogic) be.logic()).temperature());
                    long elapsed = level.getGameTime() - fuelAt;
                    double ceiling = 20 + (elapsed + be.tickInterval()) * 40_000d / (20 * 6_000);
                    if (c <= 30 || c > ceiling + .1 || store.itemIn().getItem(0).getCount() != 3 || !store.itemOut().isEmpty())
                        throw new IllegalStateException("Coal-only heat or inventory mismatch " + c + " C after " + elapsed + " ticks");
                    coalTemperature = c;
                });
            }
            case 362 -> server(DevGuiCheckThermal::plumbing);
            case 472 -> {
                checkPlumes(mc, true);
                shot("thermal_steam");
            }
            case 642 -> {
                checkPlumes(mc, false);
                shot("thermal_clear");
                server((level, sp) -> {
                    var tank = (FluidTankLogic) ((ControllerBlockEntity) level.getBlockEntity(TANK)).logic();
                    long kept = tank.totalAmount() + ((FluidPortBlockEntity) level.getBlockEntity(TANK.west())).tank().amount();
                    if (coalTemperature <= 30 || fed <= 0 || tank.vented() * 5 != fed * 3 || fed != kept + tank.vented())
                        throw new IllegalStateException("Tank or furnace mismatch " + fed + "/" + kept + "/" + tank.vented());
                    org.slf4j.LoggerFactory.getLogger("MI/GUI").info(
                            "[mi-thermal] PASS stopped light 0/4/8/12, menu ignition, coal-only {} C, fed {} kept {} vented {} mB, stacks clear",
                            coalTemperature, fed, kept, tank.vented());
                });
            }
            // Opt in to a full cold start. The first furnace has only the four coal moved through the menu.
            case 657 -> {
                if (!"1".equals(System.getenv("MI_GUICHECK_HOLD"))) mc.stop();
            }
            case 5040 -> server((level, sp) -> {
                var be = (ControllerBlockEntity) level.getBlockEntity(first);
                sp.teleportTo(level, first.getX() + .5, first.getY(), first.getZ() - 3, 0, 10);
                ControllerBlockEntity.menuOpener.accept(sp, be);
            });
            case 5070, 5100 -> {
                var menu = (FacilityMenu) mc.player.containerMenu;
                var line = ThermalReadout.statusLine(menu.data());
                var expected = Component.translatable(tick == 5070 ? "mi.gui.hold_ready" : "mi.gui.hold_paused",
                        MiClientConfig.temperature(1150, 0));
                if (!expected.equals(line) || mc.font.width(expected) > 144
                        || menu.getSlot(FacilityMenu.IN).getItem().getCount() != 1 || menu.getSlot(FacilityMenu.OUT).hasItem())
                    throw new IllegalStateException("Furnace hold mismatch: " + line);
                shot(tick == 5070 ? "thermal_ready" : "thermal_paused");
                if (tick == 5070) server((level, sp) -> {
                    var be = (ControllerBlockEntity) level.getBlockEntity(first);
                    ((ProcessMachineLogic) be.logic()).setQuota(0);
                    be.setChanged();
                });
                else mc.gameMode.handleInventoryButtonClick(menu.containerId, FacilityMenu.BTN_POWER);
            }
            case 5140 -> {
                var menu = (FacilityMenu) mc.player.containerMenu;
                if (!"off".equals(menu.data().getString("status")) || ThermalReadout.statusLine(menu.data()) != null)
                    throw new IllegalStateException("Stopped furnace still claims to hold");
                shot("thermal_stopped");
                org.slf4j.LoggerFactory.getLogger("MI/GUI").info("[mi-thermal] PASS cold hold, zero quota and menu stop");
            }
            case 5150 -> mc.stop();
        }
    }
}
