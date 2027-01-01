package io.github.muxue1230.mi.neoforge.client;

import io.github.muxue1230.mi.core.gui.GuiDevices;
import io.github.muxue1230.mi.machines.MiControl;
import io.github.muxue1230.mi.machines.MiItems;
import io.github.muxue1230.mi.machines.control.plc.PlcBlock.PlcBlockEntity;
import io.github.muxue1230.mi.plc.runtime.Binary;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;

import static io.github.muxue1230.mi.neoforge.client.DevGuiCheck.*;

/** Bring the VS Code station.mirm into both CPUs through the actual editor and single-step button. */
final class DevGuiCheckStation {
    private static BlockPos pos;
    private static byte[] image;
    private static volatile int verified;

    private static void step(Minecraft mc) {
        String label = Component.translatable("mi.plc.step").getString();
        for (int i = 0; i < 5; i++) {
            for (var widget : mc.screen.children()) {
                if (widget instanceof Button b && b.visible && b.active && b.getMessage().getString().equals(label)) {
                    b.onPress();
                    return;
                }
            }
            press(mc, ">");
        }
        throw new IllegalStateException("No single-step button");
    }

    // Exercise hit testing at the two adjacent edges. Calling onPress would miss an overlap.
    private static void openTool(Minecraft mc, boolean bios) {
        var label = bios ? Component.literal("BIOS") : Component.translatable("mi.plc.diagram_button");
        var button = mc.screen.children().stream().filter(Button.class::isInstance).map(Button.class::cast)
                .filter(b -> b.visible && b.active && b.getMessage().equals(label)).findFirst().orElseThrow();
        int x = button.getX() + (bios ? button.getWidth() - 1 : 1);
        mc.screen.mouseClicked(x, button.getY() + button.getHeight() / 2, 0);
        var expected = Component.translatable(bios ? "mi.plc.bios.title" : "mi.plc.diagram");
        if (!mc.screen.getTitle().equals(expected))
            throw new IllegalStateException(label.getString() + " opened " + mc.screen.getTitle().getString());
    }

    static byte[] readImage(Minecraft mc, Path rom) {
        mc.getTutorial().setStep(net.minecraft.client.tutorial.TutorialSteps.NONE);
        mc.options.tutorialStep = net.minecraft.client.tutorial.TutorialSteps.NONE;
        try {
            if (!Files.isRegularFile(rom) || Files.size(rom) > 262144) throw new IllegalArgumentException("Invalid ROM file");
            return Files.readAllBytes(rom);
        } catch (java.io.IOException e) {
            throw new IllegalStateException("Missing test ROM", e);
        }
    }

    static void importImage(Minecraft mc, int phase, Path rom, String shotName) {
        switch (phase) {
            case 70 -> {
                mc.getToasts().clear();
                press(mc, Component.translatable("mi.plc.editor_button").getString());
            }
            case 90 -> mc.screen.onFilesDrop(List.of(rom));
            case 101 -> shot(shotName + "_confirm");
            case 106 -> press(mc, Component.translatable("mi.plc.editor.burn_image").getString());
            case 130 -> mc.screen.onClose();
        }
    }

    static void run(Minecraft mc, int tick, Path rom) {
        if (tick == 2) image = readImage(mc, rom);
        boolean risc = tick < 201;
        String id = risc ? "risc_3" : "cisc_3";
        int phase = tick - (risc ? 0 : 200);
        importImage(mc, phase, rom, "station_" + id);
        switch (phase) {
            case 35 -> server((level, player) -> {
                player.setGameMode(GameType.CREATIVE);
                pos = player.blockPosition().offset(risc ? -1 : 1, 0, -3);
                level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
                level.setBlock(pos, MiControl.PLC.get().defaultBlockState(), 3);
                var plc = (PlcBlockEntity) level.getBlockEntity(pos);
                plc.setItem(plc.mainRomSlot(), new ItemStack(MiItems.ROM_3.get()));
                plc.setItem(plc.ramSlot1(), new ItemStack(MiItems.RAM_2.get()));
                plc.setItem(plc.cpuSlot(), new ItemStack((risc ? MiItems.RISC_CPU_3 : MiItems.CISC_CPU_3).get()));
                plc.accept(20_000, 0);
                plc.setRunning(false);
                GuiDevices.open(player, plc);
            });
            case 135 -> openTool(mc, true);
            case 139, 188 -> mc.screen.onClose();
            case 142 -> step(mc);
            case 160 -> server((level, player) -> {
                var plc = (PlcBlockEntity) level.getBlockEntity(pos);
                var vars = plc.variables();
                var text = plc.textVariables(4);
                boolean ok = !plc.running() && plc.scans() == 1 && Arrays.equals(image, plc.installedImage())
                        && "A-水泵".equals(text.get("name")) && vars.getOrDefault("n", -1d) == 4
                        && vars.getOrDefault("pos", -1d) == 4 && vars.getOrDefault("fill", -1d) == 75;
                com.mojang.logging.LogUtils.getLogger().info("[mi-station] " + id + " sha256=" + Binary.digest(image) + " bytes=" + image.length
                        + " scans=" + plc.scans() + " " + text + " " + vars + " error=" + plc.buildError()
                        + " fault=" + plc.bootFault() + " verified=" + ok);
                if (ok) verified |= risc ? 1 : 2;
            });
            case 170 -> {
                shot("station_" + id + "_step");
                press(mc, ">");
            }
            case 182 -> shot("station_" + id + "_values");
            case 184 -> openTool(mc, false);
            case 190 -> {
                if (verified != (risc ? 1 : 3)) throw new IllegalStateException("Station round trip failed on " + id);
                mc.screen.onClose();
                if (!risc) {
                    com.mojang.logging.LogUtils.getLogger().info("[mi-station] PASS");
                    mc.stop();
                }
            }
            default -> {}
        }
    }
}
