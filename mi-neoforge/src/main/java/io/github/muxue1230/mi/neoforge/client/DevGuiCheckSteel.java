package io.github.muxue1230.mi.neoforge.client;

import io.github.muxue1230.mi.machines.MiItems;
import io.github.muxue1230.mi.multiblock.blueprint.BlueprintClient;
import io.github.muxue1230.mi.multiblock.blueprint.BlueprintPayload;
import io.github.muxue1230.mi.neoforge.compat.ponder.MiPonderPlugin;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;

import static io.github.muxue1230.mi.neoforge.client.DevGuiCheck.server;
import static io.github.muxue1230.mi.neoforge.client.DevGuiCheck.shot;

/** Click through the player route in the instrument test world. Excluded from the game jar. */
final class DevGuiCheckSteel {
    private static final BlockPos CORNER = new BlockPos(47, 246, 32);
    private static final BlockPos BLOCKED = CORNER.west(14).south(4).above(2);
    private static final InteractionHand HAND = InteractionHand.MAIN_HAND;

    private DevGuiCheckSteel() {}

    private static BlueprintPayload check(int layer, int done, int ghosts) {
        var packet = BlueprintClient.current();
        if (packet == null || !packet.controller().equals(CORNER.above()) || packet.layer() != layer
                || packet.total() != 702 || packet.done() != done || packet.ghosts().size() != ghosts) {
            throw new IllegalStateException("Wrong first steel projection " + (packet == null ? "hidden"
                    : packet.controller() + " #" + packet.layer() + " " + packet.done() + "/" + packet.total()
                    + " ghosts " + packet.ghosts().size()));
        }
        return packet;
    }

    private static void next(boolean close) {
        server((level, sp) -> {
            sp.setShiftKeyDown(close);
            try {
                sp.gameMode.useItem(sp, level, sp.getItemInHand(HAND), HAND);
            } finally {
                sp.setShiftKeyDown(false);
            }
        });
    }

    static void tick(Minecraft mc, int tick) {
        mc.getToasts().clear();
        switch (tick) {
            case 30 -> server((level, sp) -> {
                sp.setGameMode(GameType.CREATIVE);
                sp.getAbilities().flying = true;
                sp.onUpdateAbilities();
                sp.teleportTo(level, 47.5, 247, 29.5, 0, 20);
                sp.setItemInHand(HAND, new ItemStack(MiItems.FIRST_STEEL_PLAN.get()));
                level.setDayTime(6000L);
                for (var p : BlockPos.betweenClosed(CORNER.west(15), CORNER.south(15)))
                    level.setBlock(p, Blocks.SMOOTH_STONE.defaultBlockState(), 3);
                level.setBlock(BLOCKED, Blocks.STONE.defaultBlockState(), 3);
                level.setBlock(CORNER.west(6).above(), Blocks.AIR.defaultBlockState(), 3);
            });
            case 60 -> mc.gui.getChat().clearMessages(false);
            case 65 -> server((level, sp) -> {
                if (!sp.gameMode.useItemOn(sp, level, sp.getItemInHand(HAND), HAND,
                        new BlockHitResult(CORNER.getCenter().add(0, .5, 0), Direction.UP, CORNER, false)).consumesAction())
                    throw new IllegalStateException("Plan rejected at pad");
            });
            case 85 -> {
                var layer = check(0, 0, 118);
                var cell = layer.ghosts().getFirst();
                server((level, sp) -> {
                    level.setBlock(cell.pos(), Block.stateById(cell.stateId()), 3);
                    sp.teleportTo(level, 39.5, 254, 24.5, 0, 34);
                });
            }
            case 120 -> { check(0, 1, 117); shot("steel_pad"); next(false); }
            case 150 -> {
                var layer = check(1, 1, 93);
                if (layer.ghosts().stream().noneMatch(g -> g.pos().equals(BLOCKED) && g.wrong() && g.stateId() == 0))
                    throw new IllegalStateException("Firebox obstruction missing");
                shot("steel_check");
                if (!BlueprintRenderer.turnPage(1)) throw new IllegalStateException("Material page failed");
                server((level, sp) -> level.setBlock(BLOCKED, Blocks.AIR.defaultBlockState(), 3));
            }
            case 172 -> shot("steel_materials");
            case 180 -> {
                check(1, 1, 92);
                server((level, sp) -> {
                    for (int i = 0; i < 10; i++) sp.gameMode.useItem(sp, level, sp.getItemInHand(HAND), HAND);
                });
            }
            case 210 -> { check(Integer.MIN_VALUE, 1, 701); shot("steel_plant"); next(true); }
            case 240 -> {
                if (BlueprintClient.current() != null) throw new IllegalStateException("Projection did not clear");
                MiPonderPlugin.openForDev(MiItems.FIRST_STEEL_PLAN.get());
            }
            case 410, 655, 780, 935, 1060, 1170 -> {
                if (mc.screen == null || !mc.screen.getClass().getName().contains("Ponder"))
                    throw new IllegalStateException("First Steel Ponder lesson did not open");
                shot("steel_lesson_" + tick);
            }
            case 1190 -> {
                com.mojang.logging.LogUtils.getLogger().info("[mi-steel] PASS 702, layer progress, obstruction, all layers, close, lesson");
                mc.stop();
            }
        }
    }
}
