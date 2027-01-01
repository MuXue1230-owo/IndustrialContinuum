package io.github.muxue1230.mi.neoforge.client;

import io.github.muxue1230.mi.api.MiConstants;
import io.github.muxue1230.mi.machines.MiBlocks;
import io.github.muxue1230.mi.machines.MiItems;
import io.github.muxue1230.mi.multiblock.block.ControllerBlockEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.advancements.AdvancementsScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

import static io.github.muxue1230.mi.neoforge.client.DevGuiCheck.server;
import static io.github.muxue1230.mi.neoforge.client.DevGuiCheck.shot;

/** Inventory and nearby structure notifications in the isolated client world. No advancement grants. */
final class DevGuiCheckMilestones {
    private static final BlockPos KILN = new BlockPos(64, 222, 64);
    private static final String[] CHECKS = {"t0/first_steel_plan", "t0/brick_furnace", "t0/hand_crush"};

    private DevGuiCheckMilestones() {}

    private static void expect(ServerPlayer player, String id, boolean done) {
        var holder = player.getServer().getAdvancements().get(MiConstants.id(id));
        if (holder == null || player.getAdvancements().getOrStartProgress(holder).isDone() != done)
            throw new IllegalStateException(id + " expected done=" + done);
    }

    static void tick(Minecraft mc, int tick) {
        mc.getToasts().clear();
        switch (tick) {
            case 30 -> server((level, sp) -> {
                sp.setGameMode(GameType.CREATIVE);
                sp.getAbilities().flying = true;
                sp.onUpdateAbilities();
                sp.teleportTo(level, 64.5, 222.5, 60, 0, 20);
                sp.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
                sp.inventoryMenu.broadcastChanges();
                level.setBlock(KILN, Blocks.AIR.defaultBlockState(), 3);
                for (var path : CHECKS) {
                    var entry = level.getServer().getAdvancements().get(MiConstants.id(path));
                    if (entry == null) throw new IllegalStateException("Missing milestone " + path);
                    for (var key : entry.value().criteria().keySet()) sp.getAdvancements().revoke(entry, key);
                }
            });
            case 55 -> server((level, sp) -> {
                expect(sp, "t0/first_steel_plan", false);
                sp.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(MiItems.FIRST_STEEL_PLAN.get()));
                sp.inventoryMenu.broadcastChanges();
            });
            case 85 -> server((level, sp) -> {
                expect(sp, "t0/first_steel_plan", true);
                expect(sp, "t0/brick_furnace", false);
                expect(sp, "t0/hand_crush", false);
                for (int y = -1; y <= 1; y++) for (int z = 0; z < 3; z++) for (int x = -1; x <= 1; x++) {
                    if (x == 0 && y == 0 && z == 0) continue;
                    var block = x == 0 && z == 1 && y >= 0 ? Blocks.AIR : Blocks.BRICKS;
                    level.setBlock(KILN.offset(x, y, z), block.defaultBlockState(), 3);
                }
                level.setBlock(KILN, MiBlocks.BRICK_FURNACE_CONTROLLER.get().defaultBlockState()
                        .setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH), 3);
                if (!(level.getBlockEntity(KILN) instanceof ControllerBlockEntity kiln) || !kiln.tryForm(null, true))
                    throw new IllegalStateException("Brick furnace did not form");
            });
            case 110 -> server((level, sp) -> {
                expect(sp, "t0/brick_furnace", true);
                expect(sp, "t0/hand_crush", false);
                sp.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(MiItems.CRUSHED_IRON_ORE.get()));
                sp.inventoryMenu.broadcastChanges();
            });
            case 135 -> server((level, sp) -> {
                for (var id : CHECKS) expect(sp, id, true);
            });
            case 160 -> {
                var book = mc.player.connection.getAdvancements();
                var root = book.getTree().get(MiConstants.id("t0/root"));
                if (root == null) throw new IllegalStateException("Milestone tab missing on client");
                mc.setScreen(new AdvancementsScreen(book));
                book.setSelectedTab(root.holder(), true);
            }
            case 190 -> {
                if (!(mc.screen instanceof AdvancementsScreen)) throw new IllegalStateException("Milestones closed");
                shot("milestones");
                com.mojang.logging.LogUtils.getLogger().info("[mi-milestones] PASS inventory, out-of-order formation, tab");
                mc.stop();
            }
        }
    }
}
