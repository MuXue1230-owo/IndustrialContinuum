package io.github.muxue1230.mi.neoforge.client;

import io.github.muxue1230.mi.api.MiConstants;
import io.github.muxue1230.mi.api.unit.Temperature;
import io.github.muxue1230.mi.machines.control.BasicControllerBlock;
import io.github.muxue1230.mi.machines.effect.MachineControllerBlock;
import io.github.muxue1230.mi.machines.logic.FacilityStorage;
import io.github.muxue1230.mi.machines.logic.ProcessMachineLogic;
import io.github.muxue1230.mi.multiblock.StructureRegistry;
import io.github.muxue1230.mi.multiblock.Transform;
import io.github.muxue1230.mi.multiblock.block.ControllerBlockEntity;
import io.github.muxue1230.mi.multiblock.block.MiBlockStateProperties;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;

import static io.github.muxue1230.mi.neoforge.client.DevGuiCheck.server;
import static io.github.muxue1230.mi.neoforge.client.DevGuiCheck.shot;

/** Test world only. Check each residual colour separately from a live coal-only ignition. */
final class DevGuiCheckThermal {
    private static final BlockPos ROW = new BlockPos(113, 221, 56);
    private static final int[] CALIBRATION = {20, 650, 940, 1200};
    private static final Transform NORTH = new Transform(Direction.NORTH, false);

    private static void build(ServerLevel level, ServerPlayer sp) {
        sp.setGameMode(GameType.CREATIVE);
        sp.getAbilities().flying = true;
        sp.onUpdateAbilities();
        sp.teleportTo(level, ROW.getX() + .5, ROW.getY() + .3, ROW.getZ() - 7.4, 0, 9);
        level.setDayTime(18000);
        for (int x = -11; x <= 11; x++) for (int z = -10; z <= 4; z++) {
            var p = ROW.offset(x, -2, z);
            level.setBlock(p, Blocks.POLISHED_ANDESITE.defaultBlockState(), 3);
            for (int y = 1; y <= 7; y++)
                level.setBlock(p.above(y), (z == 4 ? Blocks.DEEPSLATE_BRICKS : Blocks.AIR).defaultBlockState(), 3);
        }
        var def = StructureRegistry.INSTANCE.get(MiConstants.id("brick_furnace")).orElseThrow();
        for (int i = 0; i < CALIBRATION.length; i++) {
            var at = ROW.east(6 - i * 4);
            for (var c : def.layout(new int[0])) level.setBlock(NORTH.apply(at, c.x(), c.y(), c.z()),
                    DevGuiCheck.galleryState(c.matcher(), Direction.NORTH), 3);
            var be = (ControllerBlockEntity) level.getBlockEntity(at);
            if (!be.tryForm(null, true)) throw new IllegalStateException(be.lastErrors().toString());
            be.machine().turnOff(BasicControllerBlock.STOPPED_BY_PLC, level.getGameTime());
            ((ProcessMachineLogic) be.logic()).setTemperature(Temperature.ofCelsius(CALIBRATION[i]));
        }
    }

    static void tick(Minecraft mc, int tick) {
        mc.getToasts().clear();
        var first = ROW.east(6);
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
                    FacilityStorage.of(level, first).itemIn().setItem(0, new ItemStack(Items.COAL, 4));
                    be.machine().turnOn(level.getGameTime());
                });
            }
            case 214 -> {
                shot("thermal_preheat");
                if (!mc.level.getBlockState(first).getValue(MiBlockStateProperties.ACTIVE))
                    throw new IllegalStateException("Coal-only furnace not firing");
                server((level, sp) -> {
                    var be = (ControllerBlockEntity) level.getBlockEntity(first);
                    var store = FacilityStorage.of(level, first);
                    double c = Temperature.toCelsius(((ProcessMachineLogic) be.logic()).temperature());
                    if (c > 30 && store.itemIn().getItem(0).getCount() == 3 && store.itemOut().isEmpty())
                        org.slf4j.LoggerFactory.getLogger("MI/GUI").info("[mi-thermal] PASS stopped light 0/4/8/12, coal-only {} C", c);
                });
            }
            case 230 -> mc.stop();
        }
    }
}
