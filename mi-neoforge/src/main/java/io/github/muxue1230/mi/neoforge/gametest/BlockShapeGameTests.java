package io.github.muxue1230.mi.neoforge.gametest;

import io.github.muxue1230.mi.api.MiConstants;
import io.github.muxue1230.mi.logistics.MiLogistics;
import io.github.muxue1230.mi.machines.MiControl;
import io.github.muxue1230.mi.machines.MiPower;
import io.github.muxue1230.mi.machines.control.DataCableBlock;
import io.github.muxue1230.mi.machines.power.BreakerBlock;
import io.github.muxue1230.mi.machines.power.LineBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import static io.github.muxue1230.mi.neoforge.gametest.MultiblockGameTests.check;
import static io.github.muxue1230.mi.neoforge.gametest.MvpGameTests.TEMPLATE;
import static io.github.muxue1230.mi.neoforge.gametest.ProcessGameTests.put;

@GameTestHolder(MiConstants.MOD_ID)
@PrefixGameTestTemplate(false)
public final class BlockShapeGameTests {
    private BlockShapeGameTests() {}

    private static boolean contains(VoxelShape shape, double x, double y, double z) {
        return shape.toAabbs().stream().anyMatch(box -> box.contains(x / 16, y / 16, z / 16));
    }

    static VoxelShape shape(GameTestHelper h, BlockState state) {
        var outline = state.getShape(h.getLevel(), BlockPos.ZERO);
        var collision = state.getCollisionShape(h.getLevel(), BlockPos.ZERO);
        if (outline != collision && Shapes.joinIsNotEmpty(outline, collision, BooleanOp.NOT_SAME))
            h.fail("Selection and collision differ for " + state);
        return outline;
    }

    @GameTest(template = TEMPLATE)
    public static void everyPipeAndCableMaskHasOnlyItsConnectedArms(GameTestHelper h) {
        int count = 0;
        for (var block : BuiltInRegistries.BLOCK) {
            if (!BuiltInRegistries.BLOCK.getKey(block).getNamespace().equals(MiConstants.MOD_ID)) continue;
            if (!(block instanceof LineBlock line && !line.isShaft() || block instanceof DataCableBlock
                    || block instanceof io.github.muxue1230.mi.logistics.pipe.PipeBlock)) continue;
            for (int mask = 0; mask < 64; mask++) {
                BlockState state = block.defaultBlockState();
                for (var d : Direction.values()) state = state.setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(d),
                        (mask & 1 << d.ordinal()) != 0);
                var s = shape(h, state);
                if (!contains(s, 8, 8, 8) || contains(s, 1, 1, 1)) h.fail("Missing hub or blocked corner " + state);
                for (var d : Direction.values()) {
                    boolean hit = contains(s, 8 + d.getStepX() * 7.5, 8 + d.getStepY() * 7.5, 8 + d.getStepZ() * 7.5);
                    if (hit != state.getValue(PipeBlock.PROPERTY_BY_DIRECTION.get(d))) h.fail("Wrong " + d + " arm " + state);
                }
                count++;
            }
        }
        check(h, count >= 25 * 64, "Missing connected block variants " + count);
        h.succeed();
    }

    @GameTest(template = TEMPLATE)
    public static void insulationFlangesHandlesAndCouplingsFollowTheirModels(GameTestHelper h) {
        var widths = java.util.Map.of(MiPower.LV_CABLE, 4, MiPower.MV_CABLE, 6, MiPower.HV_CABLE, 6,
                MiPower.EHV_CABLE, 8, MiPower.UHV_CABLE, 10, MiPower.SUPERCONDUCTING_CABLE, 8,
                MiPower.HTS_CABLE, 10, MiPower.HEAT_PIPE, 8);
        widths.forEach((wire, width) -> {
            var bounds = shape(h, wire.get().defaultBlockState()).bounds();
            check(h, bounds.getXsize() * 16 == width, "Wrong conductor width " + wire.get());
        });
        var pipe = MiLogistics.STEEL_FLUID_PIPE.get().defaultBlockState().setValue(BlockStateProperties.NORTH, true);
        var s = shape(h, pipe);
        check(h, contains(s, 4.5, 8, .5) && !contains(s, 4.5, 8, 2), "End flange and bore must differ");
        check(h, contains(shape(h, pipe.rotate(Rotation.CLOCKWISE_90)), 15.5, 8, 4.5), "Pipe did not turn east");
        check(h, contains(shape(h, pipe.mirror(Mirror.LEFT_RIGHT)), 8, 8, 15.5), "Pipe did not mirror south");
        var breaker = MiControl.LV_BREAKER.get().defaultBlockState();
        var closed = shape(h, breaker);
        var open = shape(h, breaker.setValue(BreakerBlock.OPEN, true));
        check(h, contains(closed, 8, 10, 2) && !contains(open, 8, 10, 2)
                && contains(open, 8, 6, 2) && !contains(closed, 8, 6, 2), "Breaker lever is stale");
        var shaft = shape(h, MiPower.SHAFT.get().defaultBlockState().setValue(BlockStateProperties.AXIS, Direction.Axis.X));
        check(h, contains(shaft, 8, 5.5, 8) && !contains(shaft, 1, 5.5, 8) && contains(shaft, 1, 8, 8), "Shaft collar");
        var fibre = shape(h, MiControl.OPTICAL_TRUNK.get().defaultBlockState().setValue(BlockStateProperties.AXIS, Direction.Axis.Z));
        check(h, contains(fibre, 5.5, 8, 1) && !contains(fibre, 5.5, 8, 5), "Trunk coupling");
        h.succeed();
    }

    @GameTest(template = TEMPLATE)
    public static void movingToolingHasStableAxlesAndAccessibleGaps(GameTestHelper h) {
        for (String id : java.util.List.of("water_wheel", "large_water_wheel")) {
            var base = BuiltInRegistries.BLOCK.get(MiConstants.id(id)).defaultBlockState();
            for (var axis : Direction.Axis.values()) {
                var state = base.setValue(BlockStateProperties.AXIS, axis);
                var s = shape(h, state);
                var shaft = Direction.get(Direction.AxisDirection.POSITIVE, axis);
                var rim = axis == Direction.Axis.X ? Direction.UP : Direction.EAST;
                var center = new Vec3(8, 8, 8);
                var end = center.relative(shaft, 7.8);
                var off = end.relative(rim, 5);
                var edge = center.relative(rim, 7.5);
                check(h, contains(s, end.x, end.y, end.z) && !contains(s, off.x, off.y, off.z)
                        && !contains(s, .2, .2, .2), "Axle or corner " + state);
                check(h, contains(s, edge.x, edge.y, edge.z) == id.equals("water_wheel"), "Hub width " + state);
            }
        }
        for (String id : java.util.List.of("turbine_rotor", "iron_turbine_rotor", "precision_turbine_rotor", "flywheel")) {
            var base = BuiltInRegistries.BLOCK.get(MiConstants.id(id)).defaultBlockState();
            for (var axis : java.util.List.of(Direction.Axis.X, Direction.Axis.Z)) {
                var state = base.setValue(BlockStateProperties.HORIZONTAL_AXIS, axis);
                var s = shape(h, state);
                boolean x = axis == Direction.Axis.X;
                check(h, contains(s, 8, 15, 8) && !contains(s, x ? 3.5 : 8, 15, x ? 8 : 3.5)
                        && contains(s, x ? 1 : 8, 8, x ? 8 : 1), "Rotor or side clearance " + state);
                if (!id.equals("flywheel"))
                    check(h, contains(s, x ? .5 : 8, 14, x ? 8 : .5)
                            && !contains(s, x ? .5 : 8, 10, x ? 8 : .5), "Stator opening " + state);
            }
        }
        h.succeed();
    }

    @GameTest(template = TEMPLATE)
    public static void mountedToolsBeltsAndFramesLeaveRealClearances(GameTestHelper h) {
        var level = h.getLevel();
        var pos = h.absolutePos(new BlockPos(3, 3, 3));
        var p = Vec3.atCenterOf(pos);
        var ray = new ClipContext(p.add(0, 0, -.8), p.add(0, 0, .8),
                ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, CollisionContext.empty());
        var frame = BuiltInRegistries.BLOCK.get(MiConstants.id("steel_frame")).defaultBlockState();
        put(h, pos, frame);
        check(h, level.noCollision(AABB.ofSize(p, .6, .6, .6)) && level.clip(ray).getType() == HitResult.Type.MISS,
                "Solid wall in the middle of a hollow frame");
        check(h, !level.noCollision(AABB.ofSize(p.add(.45, 0, .45), .04, .04, .04)), "Missing corner post");
        var board = MiControl.TELEMETRY_BOARD.get().defaultBlockState();
        for (var dir : Direction.Plane.HORIZONTAL) {
            var state = board.setValue(BlockStateProperties.HORIZONTAL_FACING, dir);
            var s = shape(h, state);
            check(h, !contains(s, 8, 8, 8) && contains(s, 8 - dir.getStepX() * 7, 8, 8 - dir.getStepZ() * 7),
                    "Panel does not sit against wall " + dir);
            check(h, state.rotate(Rotation.CLOCKWISE_90).getValue(BlockStateProperties.HORIZONTAL_FACING) == dir.getClockWise(),
                    "Structure rotation left a panel behind");
        }
        var bench = shape(h, BuiltInRegistries.BLOCK.get(MiConstants.id("hand_assembly_bench")).defaultBlockState());
        check(h, contains(bench, 2, 8, 2) && !contains(bench, 8, 8, 8) && contains(bench, 8, 13, 8), "Bench legs, gap or top");
        for (String id : java.util.List.of("conveyor", "fast_conveyor", "express_conveyor", "sorter")) {
            var belt = BuiltInRegistries.BLOCK.get(MiConstants.id(id)).defaultBlockState()
                    .setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH);
            var s = shape(h, belt);
            var turned = shape(h, belt.rotate(Rotation.CLOCKWISE_90));
            check(h, contains(s, 8, 3, 8) && !contains(s, 8, 5, 8) && contains(s, 1, 5, 8)
                    && !contains(turned, 1, 5, 8) && contains(turned, 8, 5, 1), "Belt or guide rails " + id);
            check(h, contains(s, 8, 9, 8) == id.equals("sorter") && !contains(s, 8, 12, 8), "Sorting gate " + id);
        }
        h.succeed();
    }

    @GameTest(template = TEMPLATE)
    public static void restoringUnconnectedStatesJoinsBothEndsAndKeepsOtherProperties(GameTestHelper h) {
        var level = h.getLevel();
        var pos = h.absolutePos(new BlockPos(3, 3, 3));
        var cable = MiControl.DATA_CABLE.get().defaultBlockState();
        int flags = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
        level.setBlock(pos.west(), MiControl.BASIC_CONTROLLER.get().defaultBlockState(), flags);
        level.setBlock(pos, cable, flags);
        level.setBlock(pos.east(), cable, flags);
        level.setBlock(pos.east(2), MiControl.TELEMETRY_BOARD.get().defaultBlockState(), flags);
        var breaker = MiControl.LV_BREAKER.get().defaultBlockState().setValue(BreakerBlock.OPEN, true);
        level.setBlock(pos.below(), breaker, flags);
        level.setBlock(pos.below().east(), MiPower.LV_CABLE.get().defaultBlockState(), flags);
        check(h, level.getBlockState(pos) == cable, "Fixture must start with the old arm-less state");
        h.runAfterDelay(2, () -> {
            for (var at : java.util.List.of(pos, pos.east())) {
                var state = level.getBlockState(at);
                check(h, state.getValue(BlockStateProperties.WEST) && state.getValue(BlockStateProperties.EAST),
                        "Missing data cable arm after restore " + state);
            }
            var restored = level.getBlockState(pos.below());
            check(h, restored.getValue(BreakerBlock.OPEN) && restored.getValue(BlockStateProperties.EAST)
                    && level.getBlockState(pos.below().east()).getValue(BlockStateProperties.WEST),
                    "Restoring a power cable must preserve the open circuit");
            h.succeed();
        });
    }

    @GameTest(template = TEMPLATE)
    public static void addingAndRemovingAnArmChangesActualRayAndCollision(GameTestHelper h) {
        var level = h.getLevel();
        var pos = h.absolutePos(new BlockPos(3, 3, 3));
        var point = Vec3.atLowerCornerOf(pos).add(.94, .5, .5);
        var box = AABB.ofSize(point, .04, .04, .04);
        var ray = new ClipContext(point.add(0, .45, 0), point.add(0, -.45, 0),
                ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, CollisionContext.empty());
        for (var line : java.util.List.of(MiPower.LV_CABLE.get(), MiLogistics.COPPER_FLUID_PIPE.get(), MiControl.DATA_CABLE.get())) {
            put(h, pos, line.defaultBlockState());
            check(h, level.noCollision(box) && level.clip(ray).getType() == HitResult.Type.MISS, "Isolated arm " + line);
            put(h, pos.east(), line.defaultBlockState());
            var hit = level.clip(ray);
            check(h, !level.noCollision(box) && hit.getType() == HitResult.Type.BLOCK && hit.getBlockPos().equals(pos),
                    "Cannot touch or pick connected arm " + line);
            put(h, pos.east(), Blocks.AIR.defaultBlockState());
            check(h, level.noCollision(box) && level.clip(ray).getType() == HitResult.Type.MISS, "Ghost arm " + line);
        }
        h.succeed();
    }
}
