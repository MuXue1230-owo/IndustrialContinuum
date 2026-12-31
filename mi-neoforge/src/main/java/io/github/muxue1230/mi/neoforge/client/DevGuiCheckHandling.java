package io.github.muxue1230.mi.neoforge.client;

import io.github.muxue1230.mi.api.energy.CurrentType;
import io.github.muxue1230.mi.machines.MiItems;
import io.github.muxue1230.mi.machines.MiPower;
import io.github.muxue1230.mi.machines.MiTransport;
import io.github.muxue1230.mi.machines.power.CreativeSourceBlock;
import io.github.muxue1230.mi.machines.transport.CraneBlock;
import io.github.muxue1230.mi.machines.transport.FreightDockBlock;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.BlockHitResult;

import static io.github.muxue1230.mi.neoforge.client.DevGuiCheck.server;
import static io.github.muxue1230.mi.neoforge.client.DevGuiCheck.shot;

/** Integrated client fixture, only active with -Dmi.guiCheck and MI_GUICHECK_SCENE=handling. */
final class DevGuiCheckHandling {
    private static final BlockPos BASE = new BlockPos(52, 220, 52);
    private static final BlockPos HOME = BASE.west(4);
    private static final BlockPos END = BASE.east(4);
    private static final BlockPos CRANE = HOME.above(4);
    private static final BlockPos SCALE = BASE.south(2);
    private static volatile boolean seen;
    private static boolean delivered;

    private static void face(ServerLevel level, BlockPos p, Block b) {
        level.setBlock(p, b.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.EAST), 3);
    }
    private static void ac(ServerLevel level, BlockPos p, Direction d) {
        level.setBlock(p.relative(d, 2), MiPower.CREATIVE_GENERATOR.get().defaultBlockState(), 3);
        ((CreativeSourceBlock.CreativeSourceBlockEntity) level.getBlockEntity(p.relative(d, 2))).setCurrent(CurrentType.AC);
        level.setBlock(p.relative(d), MiPower.LV_CABLE.get().defaultBlockState().setValue(BlockStateProperties.AXIS, d.getAxis()), 3);
    }

    private static void build(ServerLevel level, ServerPlayer sp) {
        sp.setGameMode(GameType.CREATIVE);
        sp.getAbilities().flying = true;
        sp.onUpdateAbilities();
        sp.teleportTo(level, BASE.getX()+.5, BASE.getY()+2.6, BASE.getZ()+9, 180, 12);
        level.setDayTime(4000);
        for (int x = -8; x <= 8; x++) for (int z = -5; z <= 6; z++) {
            var pos = BASE.offset(x, 0, z);
            for (int i = 0; i <= 6; i++) level.setBlock(pos.above(i), Blocks.AIR.defaultBlockState(), 3);
            level.setBlock(pos.below(), (z == -2 || z == 3 ? Blocks.YELLOW_CONCRETE : Blocks.SMOOTH_STONE).defaultBlockState(), 3);
        }
        for (var p : new BlockPos[]{HOME, END}) {
            for (int y = 0; y <= 4; y++) for (var side : new Direction[]{Direction.NORTH, Direction.SOUTH})
                level.setBlock(p.relative(side).above(y), MiTransport.GANTRY_LEG.get().defaultBlockState(), 3);
            face(level, p, MiTransport.DOCK.get());
            ac(level, p, Direction.DOWN);
        }
        for (int i = 1; i <= 8; i++) face(level, CRANE.east(i), MiTransport.CRANE_RAIL.get());
        face(level, CRANE, MiTransport.GANTRY.get());
        ac(level, CRANE, Direction.UP);
        face(level, SCALE, MiTransport.SCALE.get());
        ac(level, SCALE, Direction.DOWN);
        face(level, SCALE.east(), MiTransport.BUCKET.get());
        ac(level, SCALE.east(), Direction.DOWN);
        for (int y = 1; y <= 2; y++)
            level.setBlock(SCALE.east().above(y), MiTransport.BUCKET_SEGMENT.get().defaultBlockState(), 3);
        face(level, SCALE.east(2).above(2), MiTransport.SILO.get());
        face(level, SCALE.west(), MiTransport.DOWNHILL.get());
        face(level, SCALE.west(2).above(), MiTransport.CONVEYOR.get());
        face(level, SCALE.west(3), MiTransport.UPHILL.get());
        ((FreightDockBlock.Dock) level.getBlockEntity(END)).writeControl("UNLOAD", 1);
        var a = (FreightDockBlock.Dock) level.getBlockEntity(HOME);
        a.setItem(0, new ItemStack(MiItems.FREIGHT_CRATE.get()));
        a.writeControl("TARGET", 27);
    }
    private static void open(ServerPlayer p, BlockPos at) {
        p.teleportTo(p.serverLevel(), at.getX() + .5, at.getY() + .6, at.getZ() + 2.8, 180, 30);
        var hand = InteractionHand.MAIN_HAND;
        p.setItemInHand(hand, ItemStack.EMPTY);
        p.gameMode.useItemOn(p, p.serverLevel(), ItemStack.EMPTY, hand,
                new BlockHitResult(at.getCenter(), Direction.SOUTH, at, false));
    }

    static void tick(Minecraft mc, int tick) {
        mc.getToasts().clear();
        if (!seen && tick > 85 && tick < 166 && mc.level.getBlockEntity(CRANE) instanceof CraneBlock.Hoist crane) {
            var v = crane.pose(0);
            if (!v.load().isEmpty() && v.offset() >= 3 && v.offset() <= 6) {
                shot("freight_in_motion");
                seen = true;
            }
        }
        switch (tick) {
            case 35 -> { mc.options.hideGui = true; server(DevGuiCheckHandling::build); }
            case 85 -> server((level, sp) -> {
                ((FreightDockBlock.Dock) level.getBlockEntity(HOME)).setItem(1, new ItemStack(Items.IRON_INGOT, 27));
                ((io.github.muxue1230.mi.machines.transport.ConveyorBlock.ConveyorBlockEntity)
                        level.getBlockEntity(SCALE.west(3))).insert(new ItemStack(Items.COAL, 9), null, false);
            });
            case 165 -> shot("handling");
            case 210 -> {
                mc.options.hideGui = false;
                server((level, sp) -> {
                    var b = (FreightDockBlock.Dock) level.getBlockEntity(END);
                    var bin = (io.github.muxue1230.mi.machines.transport.BulkSiloBlock.Bin) level.getBlockEntity(SCALE.east(2).above(2));
                    var hoist = (CraneBlock.Hoist) level.getBlockEntity(CRANE);
                    System.out.println("[mi-handling] ingots=" + b.countItem(Items.IRON_INGOT) + " coal=" + bin.countItem(Items.COAL)
                            + " trips=" + hoist.readControl("MOVED") + " status=" + hoist.readControl("STATUS") + " visible=" + seen);
                    delivered = seen && b.countItem(Items.IRON_INGOT) == 27 && bin.countItem(Items.COAL) == 9
                            && hoist.readControl("MOVED") == 2;
                    open(sp, END);
                });
            }
            case 244 -> { shot("freight_arrival"); mc.player.closeContainer(); }
            case 260 -> server((level, sp) -> open(sp, SCALE));
            case 286 -> {
                shot("weigh_feeder");
                var title = net.minecraft.network.chat.Component.translatable("mi.handling.dose").getString();
                mc.screen.children().stream().filter(w -> w instanceof net.minecraft.client.gui.components.Button b
                        && title.equals(b.getMessage().getString())).findFirst()
                        .ifPresent(w -> ((net.minecraft.client.gui.components.Button) w).onPress());
            }
            case 300 -> {
                var inputs = mc.screen.children().stream().filter(w -> w instanceof net.minecraft.client.gui.components.EditBox box
                        && box.visible && box.getValue().equals("0")).map(w -> (net.minecraft.client.gui.components.EditBox) w)
                        .sorted(java.util.Comparator.comparingInt(net.minecraft.client.gui.components.EditBox::getY)).toList();
                if (inputs.size() == 2) {
                    for (int i = 0; i < 2; i++) {
                        var box = inputs.get(i);
                        box.setValue(i == 0 ? "1300" : "250");
                        box.keyPressed(org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER, 0, 0);
                    }
                }
            }
            case 325 -> {
                shot("weigh_calibration");
                server((level, sp) -> {
                    var scale = (io.github.muxue1230.mi.machines.transport.BulkHandlingBlock.Head) level.getBlockEntity(SCALE);
                    if (delivered && scale.readControl("UNIT_G") == 250 && scale.readControl("TARGET") == 1300)
                        org.slf4j.LoggerFactory.getLogger("MI/GUI").info("[mi-handling] PASS cargo, trolley and live calibration");
                });
            }
            case 340 -> mc.stop();
        }
    }
}
