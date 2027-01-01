package io.github.muxue1230.mi.neoforge.client;

import io.github.muxue1230.mi.logistics.MiLogistics;
import io.github.muxue1230.mi.machines.MiConstruction;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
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
                    build(level);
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
                mc.options.hideGui = hidden;
                com.mojang.logging.LogUtils.getLogger().info("[mi-works] PASS gate and service platform");
                mc.stop();
            }
        }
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
