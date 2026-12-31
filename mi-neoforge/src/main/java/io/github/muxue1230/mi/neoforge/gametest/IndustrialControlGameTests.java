package io.github.muxue1230.mi.neoforge.gametest;

import io.github.muxue1230.mi.api.MiConstants;
import io.github.muxue1230.mi.api.control.ControlPoint;
import io.github.muxue1230.mi.machines.MiControl;
import io.github.muxue1230.mi.machines.MiPower;
import io.github.muxue1230.mi.machines.MiTransport;
import io.github.muxue1230.mi.machines.control.plc.PlcBlock.PlcBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Block;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import static io.github.muxue1230.mi.neoforge.gametest.MultiblockGameTests.check;
import static io.github.muxue1230.mi.neoforge.gametest.ProcessGameTests.place;
import static io.github.muxue1230.mi.neoforge.gametest.ProcessGameTests.put;

@GameTestHolder(MiConstants.MOD_ID)
@PrefixGameTestTemplate(false)
public final class IndustrialControlGameTests {
    private static ControlPoint attach(GameTestHelper h, BlockPos pos, Block block, String label) {
        var point = place(h, pos, block, ControlPoint.class);
        point.setLabel(label);
        return point;
    }

    @GameTest(template = "empty_9x9", timeoutTicks = 60)
    public static void playerRomDrivesUtilityAndLogisticsActuators(GameTestHelper h) {
        var level = h.getLevel();
        var p = h.absolutePos(new BlockPos(2, 2, 4));
        for (int i = 0; i < 4; i++) put(h, p.east(i), MiControl.DATA_CABLE.get().defaultBlockState());
        var plc = place(h, p.west(), MiControl.FACTORY_CONTROLLER.get(), PlcBlockEntity.class);
        PlcGameTests.equipStandard(plc);
        plc.setRunning(false);
        var header = attach(h, p.north(), MiPower.STEAM_HEADER.get(), "steam");
        var pump = attach(h, p.south(), MiPower.INDUSTRIAL_HEAT_PUMP.get(), "cold");
        var plate = attach(h, p.east().south(), MiPower.PLATE_HEAT_EXCHANGER.get(), "hx");
        var scale = attach(h, p.east().north(), MiTransport.SCALE.get(), "coal");
        var dock = attach(h, p.east(2).north(), MiTransport.DOCK.get(), "quay");
        var board = attach(h, p.east(3).north(), MiPower.FEEDER.get(), "board");
        check(h, plc.writeProgramToRom("""
                steam.REDUCE := 1;
                cold.TARGET := -10;
                hx.BYPASS := 1;
                coal.TARGET := 1300;
                coal.UNIT_G := 250;
                coal.TARE := 1;
                quay.UNLOAD := 1;
                board.CAP := 3;
                board.DELAY := 2;
                board.PHASE := 1;
                board.SOFT := 1;
                """) && plc.step(level) && plc.missing().isEmpty(), "utility ROM " + plc.buildError() + plc.missing());
        check(h, header.readControl("REDUCE") == 1 && pump.readControl("TARGET") == -10 && plate.readControl("BYPASS") == 1,
                "thermal points did not commit");
        check(h, scale.readControl("TARGET") == 1300 && scale.readControl("UNIT_G") == 250 && dock.readControl("UNLOAD") == 1,
                "handling points did not commit");
        check(h, board.readControl("PHASE") == 1 && board.readControl("CAP") == 3 && board.readControl("SOFT") == 1
                && board.readControl("DELAY") == 2, "feeder points did not commit");
        check(h, !plc.writeProgramToRom("steam.MOVED := 10;"), "read-only counter became writable");
        h.succeed();
    }
}
