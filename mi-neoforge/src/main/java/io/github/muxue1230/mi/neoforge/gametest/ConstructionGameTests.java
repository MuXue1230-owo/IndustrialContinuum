package io.github.muxue1230.mi.neoforge.gametest;

import io.github.muxue1230.mi.api.MiConstants;
import io.github.muxue1230.mi.logistics.MiLogistics;
import io.github.muxue1230.mi.logistics.pipe.PipeBlock;
import io.github.muxue1230.mi.machines.MiConstruction;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import static io.github.muxue1230.mi.neoforge.gametest.MultiblockGameTests.check;
import static io.github.muxue1230.mi.neoforge.gametest.MvpGameTests.TEMPLATE;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.OPEN;

@GameTestHolder(MiConstants.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ConstructionGameTests {
    private ConstructionGameTests() {}

    @GameTest(template = TEMPLATE)
    public static void pipeRestsOnSteelWithoutSpawningAnOutlet(GameTestHelper h) {
        BlockPos pos = new BlockPos(3, 3, 3);
        var down = PipeBlock.SIDES.get(net.minecraft.core.Direction.DOWN);
        h.setBlock(pos, MiLogistics.STEEL_FLUID_PIPE.get().defaultBlockState().setValue(PipeBlock.CORROSION, 2));
        for (var rack : new net.minecraft.world.level.block.Block[]{MiConstruction.RACK_POST.get(),
                MiConstruction.GIRDER.get(), MiConstruction.BRACKET.get()}) {
            h.setBlock(pos.below(), rack);
            var state = h.getBlockState(pos);
            check(h, state.getValue(PipeBlock.SADDLE) && !state.getValue(down), "No saddle on " + rack);
            h.setBlock(pos.below(), Blocks.AIR);
            check(h, !h.getBlockState(pos).getValue(PipeBlock.SADDLE), "Floating saddle");
        }
        h.setBlock(pos.below(), MiLogistics.STEEL_FLUID_PIPE.get());
        var state = h.getBlockState(pos);
        check(h, !state.getValue(PipeBlock.SADDLE) && state.getValue(down)
                && state.getValue(PipeBlock.CORROSION) == 2, "Downward flow arm or wear lost");
        h.succeed();
    }

    @GameTest(template = TEMPLATE)
    public static void climbAndPassThroughMaintenanceGate(GameTestHelper h) {
        h.setBlock(4, 1, 1, Blocks.SMOOTH_STONE);
        h.setBlock(4, 2, 2, MiConstruction.STEPS.get());
        for (int z = 3; z <= 7; z++) h.setBlock(4, 2, z, MiConstruction.WALKWAY.get());
        var gate = new BlockPos(4, 3, 4);
        h.setBlock(gate, MiConstruction.GATE.get());
        var player = h.makeMockPlayer(GameType.SURVIVAL);
        var floor = h.absolutePos(new BlockPos(4, 2, 1));
        player.setPos(floor.getX() + .5, floor.getY(), floor.getZ() + .5);
        var stride = new Vec3(0, -.08, .1);
        for (int i = 0; i < 40; i++) player.move(MoverType.SELF, stride);
        check(h, Math.abs(player.getY() - floor.getY() - 1) < .001, "Could not walk up both treads");
        double stopped = player.getZ() - floor.getZ();
        check(h, stopped > 3.4 && stopped < 3.6, "Gate missed the player or steps obstructed: " + stopped);
        h.useBlock(gate, player);
        check(h, h.getBlockState(gate).getValue(OPEN), "Hand release");
        for (int i = 0; i < 20; i++) player.move(MoverType.SELF, stride);
        check(h, player.getZ() - floor.getZ() > 5.4 && Math.abs(player.getY() - floor.getY() - 1) < .001,
                "Not enough clearance or grating lost support");
        h.useBlock(gate, player);
        check(h, !h.getBlockState(gate).getValue(OPEN), "Manual close");
        h.setBlock(gate.east(), Blocks.REDSTONE_BLOCK);
        check(h, h.getBlockState(gate).getValue(OPEN), "Powered release");
        h.setBlock(gate.east(), Blocks.AIR);
        check(h, !h.getBlockState(gate).getValue(OPEN), "Falling edge did not close the gate");
        h.succeed();
    }
}
