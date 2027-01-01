package io.github.muxue1230.mi.neoforge.client;

import io.github.muxue1230.mi.api.machine.MachineStatus;
import io.github.muxue1230.mi.api.unit.Temperature;
import io.github.muxue1230.mi.core.gui.GuiDevices;
import io.github.muxue1230.mi.machines.MiControl;
import io.github.muxue1230.mi.machines.MiItems;
import io.github.muxue1230.mi.machines.MiPower;
import io.github.muxue1230.mi.machines.control.plc.PlcBlock.PlcBlockEntity;
import io.github.muxue1230.mi.machines.gui.FacilityMenu;
import io.github.muxue1230.mi.machines.logic.FacilityStorage;
import io.github.muxue1230.mi.machines.logic.ProcessMachineLogic;
import io.github.muxue1230.mi.multiblock.block.ControllerBlockEntity;
import io.github.muxue1230.mi.plc.runtime.Binary;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.MultiLineEditBox;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;

import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;

import static io.github.muxue1230.mi.neoforge.client.DevGuiCheck.*;

/** Import one player ROM on two cold rigs. Use the editor and a physical lever for the entire control sequence. */
final class DevGuiCheckKiln {
    private static final BlockPos FURNACE = new BlockPos(113, 221, 56);
    private static final BlockPos PLC = FURNACE.north(2), SWITCH = PLC.west();
    private static volatile int verified;
    private static byte[] image;

    private static void build(ServerLevel level, ServerPlayer player, boolean risc) {
        player.setGameMode(GameType.CREATIVE);
        player.getAbilities().flying = true;
        player.onUpdateAbilities();
        player.teleportTo(level, PLC.getX() - 3.8, PLC.getY() + 1.1, PLC.getZ() - 1.9, -51, 23);
        level.setDayTime(6000);
        DevGuiCheckThermal.platform(level, FURNACE, 6, Blocks.DEEPSLATE_BRICKS);
        // Rebuilding this isolated rig drops the previous CPU, ROM, RAM and coal.
        level.getEntitiesOfClass(ItemEntity.class, new AABB(PLC).inflate(8, 3, 7)).forEach(ItemEntity::discard);
        var furnace = DevGuiCheckThermal.furnace(level, FURNACE);
        furnace.setLabel("kiln");
        level.setBlock(FURNACE.north(), MiControl.DATA_CABLE.get().defaultBlockState(), 3);
        level.setBlock(PLC.below(), MiPower.CREATIVE_GENERATOR.get().defaultBlockState(), 3);
        level.setBlock(PLC, MiControl.PLC.get().defaultBlockState(), 3);
        level.setBlock(SWITCH.below(), Blocks.POLISHED_ANDESITE.defaultBlockState(), 3);
        level.setBlock(SWITCH, Blocks.LEVER.defaultBlockState().setValue(BlockStateProperties.ATTACH_FACE, AttachFace.FLOOR), 3);
        var plc = (PlcBlockEntity) level.getBlockEntity(PLC);
        plc.setItem(plc.mainRomSlot(), new ItemStack(MiItems.ROM_1.get()));
        plc.setItem(plc.ramSlot1(), new ItemStack(MiItems.RAM_1.get()));
        plc.setItem(plc.cpuSlot(), new ItemStack((risc ? MiItems.CPU_1 : MiItems.HIGH_SPEED_PROCESSOR).get()));
        plc.setRunning(false);
        GuiDevices.open(player, plc);
    }

    private static void flip(ServerLevel level, ServerPlayer player, boolean on) {
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        player.gameMode.useItemOn(player, level, ItemStack.EMPTY, InteractionHand.MAIN_HAND,
                new BlockHitResult(SWITCH.getCenter(), Direction.NORTH, SWITCH, false));
        if (level.getBlockState(SWITCH).getValue(BlockStateProperties.POWERED) != on)
            throw new IllegalStateException("Lever did not switch");
    }

    private static void checkHint(Minecraft mc, boolean binary) {
        var hint = Component.translatable(binary ? "mi.plc.no_source" : "mi.plc.hint");
        if (mc.screen.children().stream().noneMatch(widget -> widget instanceof MultiLineEditBox box
                && box.visible && box.active != binary && box.getValue().isEmpty() && box.getMessage().equals(hint)))
            throw new IllegalStateException("Unexpected ROM preview, expected " + hint.getString());
    }

    static void run(Minecraft mc, int tick, Path rom) {
        if (tick == 2) image = DevGuiCheckStation.readImage(mc, rom);
        boolean risc = tick <= 440;
        int phase = risc ? tick : tick - 440;
        String id = risc ? "risc_1" : "cisc_2";
        DevGuiCheckStation.importImage(mc, phase, rom, "kiln_" + id);
        switch (phase) {
            case 35 -> {
                mc.gui.getChat().clearMessages(false);
                server((level, player) -> build(level, player, risc));
            }
            case 93 -> {
                checkHint(mc, true);
                press(mc, Component.translatable("gui.cancel").getString());
            }
            case 97 -> {
                checkHint(mc, false);
                mc.screen.onFilesDrop(List.of(rom));
            }
            case 142 -> press(mc, Component.translatable("mi.plc.run").getString());
            case 173 -> {
                checkHint(mc, true);
                shot("kiln_" + id + "_run");
                mc.screen.onClose();
            }
            case 187 -> server((level, player) -> {
                var plc = (PlcBlockEntity) level.getBlockEntity(PLC);
                var be = (ControllerBlockEntity) level.getBlockEntity(FURNACE);
                if (!plc.running() || plc.scans() < 1 || !Arrays.equals(image, plc.installedImage())
                        || be.machine().status() != MachineStatus.OFF)
                    throw new IllegalStateException("Imported ROM did not stop the furnace on " + id + ": "
                            + plc.buildError() + " " + plc.fault() + " " + plc.missing());
                FacilityStorage.of(level, FURNACE).itemIn().setItem(0, new ItemStack(Items.COAL, 4));
            });
            case 220 -> server((level, player) -> {
                if (FacilityStorage.of(level, FURNACE).itemIn().getItem(0).getCount() != 4)
                    throw new IllegalStateException("Disabled furnace consumed coal");
                flip(level, player, true);
            });
            case 252 -> mc.options.hideGui = true;
            case 265 -> shot("kiln_" + id + "_rig");
            case 280 -> mc.options.hideGui = false;
            case 300 -> server((level, player) ->
                    ControllerBlockEntity.menuOpener.accept(player, (ControllerBlockEntity) level.getBlockEntity(FURNACE)));
            case 340 -> {
                var menu = (FacilityMenu) mc.player.containerMenu;
                if (!ProcessMachineLogic.PREHEATING.translationKey().equals(menu.data().getString("reason"))
                        || menu.getSlot(FacilityMenu.IN).getItem().getCount() != 3 || menu.getSlot(FacilityMenu.OUT).hasItem())
                    throw new IllegalStateException("Live preheat missing on " + id);
                shot("kiln_" + id + "_heat");
                mc.player.closeContainer();
            }
            case 355 -> server((level, player) -> {
                var be = (ControllerBlockEntity) level.getBlockEntity(FURNACE);
                var logic = (ProcessMachineLogic) be.logic();
                if (Temperature.toCelsius(logic.temperature()) <= 45 || logic.quota() != 0 || logic.batchesDone() != 0
                        || PlcBlockEntity.dataPoint(be, "heat") != 100 || PlcBlockEntity.dataPoint(be, "auto") != 0)
                    throw new IllegalStateException("Missing manual heating on " + id);
                flip(level, player, false);
            });
            case 405 -> server((level, player) -> {
                var plc = (PlcBlockEntity) level.getBlockEntity(PLC);
                var be = (ControllerBlockEntity) level.getBlockEntity(FURNACE);
                if (!plc.running() || be.machine().status() != MachineStatus.OFF || PlcBlockEntity.dataPoint(be, "heat") != 0)
                    throw new IllegalStateException("Shutdown failed on " + id);
                com.mojang.logging.LogUtils.getLogger().info("[mi-kiln-rom] {} sha256={} scans={} temperature={}",
                        id, Binary.digest(image), plc.scans(), PlcBlockEntity.dataPoint(be, "temperature"));
                verified |= risc ? 1 : 2;
            });
            case 425 -> {
                if (verified != (risc ? 1 : 3)) throw new IllegalStateException("Missing acknowledgement on " + id);
                if (!risc) {
                    com.mojang.logging.LogUtils.getLogger().info("[mi-kiln-rom] PASS");
                    mc.stop();
                }
            }
        }
    }
}
