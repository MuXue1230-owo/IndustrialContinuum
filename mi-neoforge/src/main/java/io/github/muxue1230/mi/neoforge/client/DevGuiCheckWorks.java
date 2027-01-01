package io.github.muxue1230.mi.neoforge.client;

import io.github.muxue1230.mi.logistics.MiLogistics;
import io.github.muxue1230.mi.machines.MiConstruction;
import io.github.muxue1230.mi.machines.MiControl;
import io.github.muxue1230.mi.machines.MiItems;
import io.github.muxue1230.mi.machines.MiPower;
import io.github.muxue1230.mi.machines.RoutePlateBlock;
import io.github.muxue1230.mi.machines.control.plc.PlcBlock;
import io.github.muxue1230.mi.machines.power.BreakerBlock;
import io.github.muxue1230.mi.machines.power.EnergyStorageBlock;
import io.github.muxue1230.mi.machines.power.PlantFittings;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import static io.github.muxue1230.mi.neoforge.client.DevGuiCheck.server;
import static io.github.muxue1230.mi.neoforge.client.DevGuiCheck.shot;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.OPEN;

/** In-engine model, collision and state-sync checks in the isolated client world. */
final class DevGuiCheckWorks {
    private static final BlockPos BASE = new BlockPos(112, 224, 96);
    private static final BlockPos GATE = BASE.offset(0, 3, 3);
    private static final BlockPos FEED = BASE.offset(-7, 0, 1);
    private static final BlockPos STOP = BASE.offset(-7, 0, 4);
    private static boolean hidden;

    private DevGuiCheckWorks() {}

    static void tick(Minecraft mc, int tick) {
        switch (tick) {
            case 30 -> {
                hidden = mc.options.hideGui;
                mc.options.hideGui = true;
                server((level, sp) -> {
                    sp.setGameMode(GameType.CREATIVE);
                    sp.getAbilities().flying = true;
                    sp.onUpdateAbilities();
                    sp.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
                    level.setDayTime(6000);
                    clearBranch(level);
                    build(level);
                    plate(level, sp, 1, 4, 6, "蒸汽 S1", Items.YELLOW_DYE, 0, true);
                    plate(level, sp, 0, 4, 6, "LV-2", Items.RED_DYE, 1, true);
                    plate(level, sp, -1, 4, 6, "Return", Items.LIGHT_BLUE_DYE, 2, true);
                    plate(level, sp, 2, 0, 0, "检修", Items.LIME_DYE, 3, false);
                    plate(level, sp, 3, 0, 0, "二号冷却水循环回水管", Items.BLUE_DYE, 2, false);
                    plate(level, sp, 4, 0, 0, "Compressor hall", Items.WHITE_DYE, 4, false);
                    sp.teleportTo(level, BASE.getX()+6.9, BASE.getY()+4.4, BASE.getZ()-5.9, 33, 16);
                });
            }
            case 100 -> {
                check(mc, false);
                shot("works_platform");
                server((level, sp) -> sp.teleportTo(level, BASE.getX()+.5, BASE.getY()+1.95, BASE.getZ()+.25, 0, 1));
            }
            case 135 -> {
                check(mc, false);
                shot("works_closed");
                server((level, sp) -> level.getBlockState(GATE).useWithoutItem(level, sp,
                        new BlockHitResult(Vec3.atCenterOf(GATE), Direction.NORTH, GATE, false)));
            }
            case 160 -> {
                check(mc, true);
                shot("works_open");
                server((level, sp) -> sp.teleportTo(level, BASE.getX()-3.9, BASE.getY()+3.1, BASE.getZ()+3.9, -85, 12));
            }
            case 190 -> {
                check(mc, true);
                shot("works_deck");
                server((level, sp) -> {
                    instrument(level);
                    level.setDayTime(18000);
                    sp.teleportTo(level, BASE.getX()-3.1, BASE.getY()+.6, BASE.getZ()-3.8, 22, 13);
                });
            }
            case 265 -> {
                lamps(mc, true);
                shot("works_live");
                server((level, sp) -> level.setBlock(STOP, Blocks.REDSTONE_BLOCK.defaultBlockState(), 3));
            }
            case 335 -> {
                lamps(mc, false);
                shot("works_dark");
                server((level, sp) -> level.removeBlock(STOP, false));
            }
            case 385 -> {
                lamps(mc, true);
                shot("works_restored");
                server((level, sp) -> {
                    level.setDayTime(6000);
                    sp.teleportTo(level, BASE.getX()+.5, BASE.getY()+3.3, BASE.getZ()+4.1, 0, 6);
                });
            }
            case 420 -> {
                for (int i = 0; i < 3; i++) {
                    var plate = (RoutePlateBlock.Plate) mc.level.getBlockEntity(BASE.offset(1-i, 4, 6));
                    if (plate == null || plate.arrow() != i || plate.caption().isEmpty()
                            || plate.ink() != switch (i) {
                                case 0 -> DyeColor.YELLOW;
                                case 1 -> DyeColor.RED;
                                default -> DyeColor.LIGHT_BLUE;
                            }) throw new IllegalStateException("Lost route plate " + i);
                }
                shot("works_labels");
                server((level, sp) -> sp.teleportTo(level, BASE.getX()+3.5, BASE.getY()+.1, BASE.getZ()-2.0, 0, 20));
            }
            case 460 -> {
                shot("works_names");
                mc.options.hideGui = hidden;
                com.mojang.logging.LogUtils.getLogger().info("[mi-works] PASS gate, platform, stack lights and PLC isolation");
                mc.stop();
            }
        }
    }

    private static void plate(ServerLevel level, ServerPlayer sp, int x, int y, int z, String label, Item dye,
                              int turns, boolean wall) {
        var pos = BASE.offset(x, y, z);
        level.removeBlock(pos, false);
        var state = MiConstruction.ROUTE_PLATE.get().defaultBlockState().setValue(HORIZONTAL_FACING, Direction.NORTH)
                .setValue(RoutePlateBlock.WALL, wall);
        level.setBlock(pos, state, 3);
        var item = new ItemStack(state.getBlock());
        item.set(DataComponents.CUSTOM_NAME, Component.literal(label));
        state.getBlock().setPlacedBy(level, pos, state, sp, item);
        var hit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.NORTH, pos, false);
        state.useItemOn(new ItemStack(dye), level, sp, InteractionHand.MAIN_HAND, hit);
        for (int i = 0; i < turns; i++) state.useWithoutItem(level, sp, hit);
    }

    private static void lamps(Minecraft mc, boolean powered) {
        if (mc.level.getBlockState(FEED).getValue(BreakerBlock.OPEN) == powered)
            throw new IllegalStateException("Cabinet did not follow the PLC");
        for (int band = 0; band < 3; band++) {
            var pos = BASE.offset(-2 - 2*band, 1, 1);
            var state = mc.level.getBlockState(pos);
            if (!state.is(MiPower.STACK_LIGHT.get()) || state.getValue(PlantFittings.StackLight.BAND) != band
                    || state.getLightEmission(mc.level, pos) != (powered ? 15 : 0))
                throw new IllegalStateException("Lamp " + band + " expected power=" + powered + ": " + state);
        }
    }

    private static void clearBranch(ServerLevel level) {
        // Only the small instrument bay in this disposable world, in case a previous run was interrupted.
        for (var pos : BlockPos.betweenClosed(BASE.offset(-8, 0, 1), BASE.offset(-2, 1, 3))) {
            if (level.getBlockEntity(pos) instanceof PlcBlock.PlcBlockEntity plc) plc.clearContent();
            level.removeBlock(pos, false);
        }
        level.removeBlock(STOP, false);
    }

    private static void program(ServerLevel level, int x, int y, int z, String source) {
        put(level, x, y, z, MiControl.PLC.get());
        var host = (PlcBlock.PlcBlockEntity) level.getBlockEntity(BASE.offset(x, y, z));
        host.setItem(host.mainRomSlot(), new ItemStack(MiItems.ROM_1.get()));
        host.setItem(host.ramSlot1(), new ItemStack(MiItems.RAM_1.get()));
        host.setItem(host.cpuSlot(), new ItemStack(MiItems.CPU_1.get()));
        host.accept(20_000, 0);
        if (!host.writeProgramToRom("SCAN 2\n" + source)) throw new IllegalStateException(host.buildError());
    }

    private static void instrument(ServerLevel level) {
        put(level, -8, 0, 1, MiPower.LV_SUPERCAPACITOR.get());
        var bank = (EnergyStorageBlock.StorageBlockEntity) level.getBlockEntity(FEED.west());
        bank.setStored(450_000);
        for (int x = -7; x <= -2; x++) {
            var pos = BASE.offset(x, 0, 1);
            var block = x == -7 || x % 2 == 0 ? MiControl.LV_CABINET.get() : MiPower.LV_CABLE_TRAY.get();
            level.setBlock(pos, Block.updateFromNeighbourShapes(block.defaultBlockState(), level, pos), 3);
            if (x % 2 == 0) put(level, x, 1, 1, MiPower.STACK_LIGHT.get());
        }
        ((BreakerBlock.BreakerBlockEntity) level.getBlockEntity(FEED)).setLabel("panel");
        var data = FEED.south();
        level.setBlock(data, Block.updateFromNeighbourShapes(MiControl.DATA_JUNCTION.get().defaultBlockState(), level, data), 3);
        for (int x : new int[] {-4, -6}) put(level, x, 0, 2, Blocks.POLISHED_ANDESITE);
        program(level, -4, 1, 2, "SIGNAL 4");
        program(level, -6, 1, 2, "SIGNAL 15");
        program(level, -7, 0, 3, """
                [redstone > 0] -> (panel.open := 1)
                [redstone = 0] -> (panel.close := 1)
                """);
    }

    private static void check(Minecraft mc, boolean open) {
        var state = mc.level.getBlockState(GATE);
        if (!state.is(MiConstruction.GATE.get()) || state.getValue(OPEN) != open)
            throw new IllegalStateException("Gate not synchronized: " + state);
    }

    private static void face(ServerLevel world, int x, int y, int z, Block block, Direction dir) {
        world.setBlock(BASE.offset(x, y, z), block.defaultBlockState().setValue(HORIZONTAL_FACING, dir), 3);
    }

    private static void put(ServerLevel world, int x, int y, int z, Block block) {
        world.setBlock(BASE.offset(x, y, z), block.defaultBlockState(), 3);
    }

    private static void build(ServerLevel level) {
        for (int x = -14; x <= 14; x++) for (int z = -8; z <= 10; z++) {
            var tile = (x == -1 || x == 2) && z <= 2 ? Blocks.YELLOW_CONCRETE
                    : z == 6 || x % 8 == 0 && z >= 5 ? Blocks.POLISHED_ANDESITE : Blocks.SMOOTH_STONE;
            put(level, x, -1, z, tile);
        }
        for (int x = -14; x <= 14; x++) {
            for (int y = 0; y < 10; y++) {
                var panel = y < 2 ? Blocks.GRAY_CONCRETE : y == 7 ? Blocks.CYAN_TERRACOTTA
                        : y == 5 || y == 6 ? Blocks.LIGHT_BLUE_STAINED_GLASS : Blocks.LIGHT_GRAY_CONCRETE;
                put(level, x, y, 10, panel);
                if (x % 5 == 0) put(level, x, y, 9, Blocks.POLISHED_DEEPSLATE);
            }
            boolean column = x % 5 == 0;
            if (column) {
                for (int y = 0; y <= 4; y++) put(level, x, y, 7, MiConstruction.RACK_POST.get());
                face(level, x, 4, 8, MiConstruction.BRACKET.get(), Direction.NORTH);
            } else put(level, x, 4, 7, MiConstruction.GIRDER.get());
            BlockPos pipe = BASE.offset(x, 5, 7);
            level.setBlock(pipe, io.github.muxue1230.mi.logistics.pipe.PipeBlock.connected(
                    MiLogistics.STEEL_FLUID_PIPE.get().defaultBlockState(), level, pipe), 3);
        }
        for (int x = -6; x <= 7; x++) {
            boolean leg = x == -6 || x == -2 || x == 3 || x == 7;
            if (leg) put(level, x, 0, 4, MiConstruction.RACK_POST.get());
            put(level, x, 1, 4, leg ? MiConstruction.RACK_POST.get() : MiConstruction.GIRDER.get());
            for (int z = 3; z <= 4; z++) put(level, x, 2, z, MiConstruction.WALKWAY.get());
            face(level, x, 3, 3, (x == 0 || x == 1) ? MiConstruction.GATE.get() : MiConstruction.RAIL.get(), Direction.SOUTH);
            face(level, x, 3, 4, MiConstruction.RAIL.get(), Direction.NORTH);
        }
        for (int x = 0; x < 2; x++) for (int step = 0; step < 3; step++) {
            for (int y = 0; y < step; y++) put(level, x, y, step, MiConstruction.RACK_POST.get());
            face(level, x, step, step, MiConstruction.STEPS.get(), Direction.NORTH);
        }
    }
}
