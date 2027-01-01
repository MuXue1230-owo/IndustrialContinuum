package io.github.muxue1230.mi.core.block;

import io.github.muxue1230.mi.api.MiConstants;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Physical geometry in block-model units. All joins and rotations happen once, never on a ray cast. */
@FunctionalInterface
public interface BlockProfile {
    BlockProfile FULL = state -> Shapes.block();

    VoxelShape shape(BlockState state);

    TagKey<Block> PASSIVE_PANELS = TagKey.create(Registries.BLOCK, MiConstants.id("passive_panels"));

    /** Stored text or decoration should not sprout a phantom fluid or electrical connection. */
    static boolean visualPort(BlockState neighbor) {
        return neighbor.hasBlockEntity() && !neighbor.is(PASSIVE_PANELS);
    }

    static VoxelShape union(VoxelShape first, VoxelShape... pieces) {
        if (pieces.length == 0) return first;
        VoxelShape result = first;
        for (var part : pieces) result = Shapes.joinUnoptimized(result, part, BooleanOp.OR);
        return result.optimize();
    }

    static BlockProfile fixed(VoxelShape first, VoxelShape... pieces) {
        var body = union(first, pieces);
        return state -> body;
    }

    /** FACING and HORIZONTAL_FACING models are authored pointing north. */
    static BlockProfile facing(VoxelShape north, VoxelShape... pieces) {
        var shapes = directions(union(north, pieces));
        return state -> shapes[state.getValue(state.hasProperty(BlockStateProperties.FACING)
                ? BlockStateProperties.FACING : BlockStateProperties.HORIZONTAL_FACING).ordinal()];
    }

    /** Stepped rotational envelope. The two centre coordinates follow the remaining axes in XYZ order. */
    static VoxelShape disk(Direction.Axis axis, double start, double end, double u, double v, double radius) {
        var result = Shapes.empty();
        for (int i = 0; i < 4; i++) {
            double a = radius * Math.cos(i * Math.PI / 8);
            double b = radius * Math.cos((3 - i) * Math.PI / 8);
            var strip = switch (axis) {
                case X -> Block.box(start, u - a, v - b, end, u + a, v + b);
                case Y -> Block.box(u - a, start, v - b, u + a, end, v + b);
                case Z -> Block.box(u - a, v - b, start, u + a, v + b, end);
            };
            result = Shapes.joinUnoptimized(result, strip, BooleanOp.OR);
        }
        return result.optimize();
    }

    /** Exact axis mapping for vertical models rotated with blockstate x=90 and then y=90. */
    static BlockProfile pillar(VoxelShape vertical) {
        var z = turn(vertical, Direction.DOWN);
        return axes(turn(z, Direction.EAST), vertical, z);
    }

    /** Some machines have a horizontal axle and are modelled along X, with the base always down. */
    static BlockProfile horizontalAxle(VoxelShape x) {
        var z = turn(x, Direction.EAST);
        return state -> state.getValue(BlockStateProperties.HORIZONTAL_AXIS) == Direction.Axis.X ? x : z;
    }

    private static BlockProfile axes(VoxelShape x, VoxelShape y, VoxelShape z) {
        return state -> switch (state.getValue(BlockStateProperties.AXIS)) {
            case X -> x;
            case Y -> y;
            case Z -> z;
        };
    }

    private static VoxelShape[] directions(VoxelShape north) {
        var shapes = new VoxelShape[6];
        for (var d : Direction.values()) shapes[d.ordinal()] = turn(north, d);
        return shapes;
    }

    private static VoxelShape turn(VoxelShape north, Direction face) {
        if (face == Direction.NORTH) return north;
        VoxelShape out = Shapes.empty();
        for (var b : north.toAabbs()) {
            var part = switch (face) {
                case EAST -> Shapes.box(1 - b.maxZ, b.minY, b.minX, 1 - b.minZ, b.maxY, b.maxX);
                case SOUTH -> Shapes.box(1 - b.maxX, b.minY, 1 - b.maxZ, 1 - b.minX, b.maxY, 1 - b.minZ);
                case WEST -> Shapes.box(b.minZ, b.minY, 1 - b.maxX, b.maxZ, b.maxY, 1 - b.minX);
                case UP -> Shapes.box(b.minX, 1 - b.maxZ, b.minY, b.maxX, 1 - b.minZ, b.maxY);
                case DOWN -> Shapes.box(b.minX, b.minZ, 1 - b.maxY, b.maxX, b.maxZ, 1 - b.minY);
                case NORTH -> throw new AssertionError();
            };
            out = Shapes.joinUnoptimized(out, part, BooleanOp.OR);
        }
        return out.optimize();
    }

    /** One shape per visible connection mask, shared across corrosion, power and trip settings. */
    static BlockProfile connections(VoxelShape hub, VoxelShape northArm) {
        var arms = directions(northArm);
        var cache = new VoxelShape[64];
        cache[0] = hub;
        for (int i = 1; i < cache.length; i++) {
            cache[i] = Shapes.or(cache[i & (i - 1)], arms[Integer.numberOfTrailingZeros(i)]);
        }
        var directions = Direction.values();
        return state -> {
            int mask = 0;
            for (var d : directions) {
                if (state.getValue(PipeBlock.PROPERTY_BY_DIRECTION.get(d))) mask |= 1 << d.ordinal();
            }
            return cache[mask];
        };
    }

    static BlockState transformConnections(BlockState state, Rotation rotation, Mirror mirror) {
        var result = state;
        var properties = PipeBlock.PROPERTY_BY_DIRECTION;
        for (var d : Direction.values()) {
            result = result.setValue(properties.get(rotation.rotate(mirror.mirror(d))), state.getValue(properties.get(d)));
        }
        return result;
    }
}
