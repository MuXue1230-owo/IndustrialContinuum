package io.github.muxue1230.mi.neoforge.gametest;

import com.google.gson.JsonObject;
import io.github.muxue1230.mi.api.MiConstants;
import io.github.muxue1230.mi.core.block.ProfiledBlock;
import io.github.muxue1230.mi.machines.module.FrameCasingBlock;
import io.github.muxue1230.mi.machines.power.LineBlock;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.Objects;
import java.util.Set;

import static io.github.muxue1230.mi.neoforge.gametest.AssetGameTests.json;
import static io.github.muxue1230.mi.neoforge.gametest.BlockShapeGameTests.shape;
import static io.github.muxue1230.mi.neoforge.gametest.MultiblockGameTests.check;
import static io.github.muxue1230.mi.neoforge.gametest.MvpGameTests.TEMPLATE;

/** Check actual blockstate rotations and model boxes on a dedicated server, independently of the shape code. */
@GameTestHolder(MiConstants.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ModelShapeGameTests {
    private ModelShapeGameTests() {}

    // Block entity renderers supply extra moving parts. Their stationary housing must still be solid.
    private static final Set<String> ANIMATED = Set.of("creative_motor", "creative_generator", "electric_motor",
            "gas_compressor", "water_pump", "seawater_pump", "air_blower", "gearbox", "dc_generator",
            "hand_crusher", "robotic_arm");

    @GameTest(template = TEMPLATE)
    public static void staticHousingsFitBundledModelsInEveryOrientation(GameTestHelper h) {
        int checked = 0;
        for (var block : BuiltInRegistries.BLOCK) {
            var id = BuiltInRegistries.BLOCK.getKey(block);
            if (!id.getNamespace().equals(MiConstants.MOD_ID) || block instanceof LineBlock) continue;
            if (!(block instanceof ProfiledBlock || block instanceof FrameCasingBlock)) continue;
            var data = Objects.requireNonNull(json("assets/mi/blockstates/" + id.getPath() + ".json"));
            for (var entry : data.getAsJsonObject("variants").entrySet()) {
                BlockState state = variant(block, entry.getKey());
                var expected = model(entry.getValue().getAsJsonObject());
                var actual = shape(h, state);
                if (expected.isEmpty()) h.fail("No physical model for " + state);
                boolean animated = ANIMATED.contains(id.getPath());
                if (Shapes.joinIsNotEmpty(expected, actual, animated ? BooleanOp.ONLY_FIRST : BooleanOp.NOT_SAME))
                    h.fail("Profile does not match model " + state);
                if (animated && !Shapes.joinIsNotEmpty(Shapes.block(), actual, BooleanOp.ONLY_FIRST))
                    h.fail("Moving parts filled every gap " + state);
                checked++;
            }
        }
        check(h, checked >= 160, "Too few block model variants checked " + checked);
        h.succeed();
    }

    private static BlockState variant(Block block, String key) {
        for (var state : block.getStateDefinition().getPossibleStates()) {
            boolean matches = true;
            if (!key.isEmpty()) for (String test : key.split(",")) {
                String[] kv = test.split("=");
                var prop = block.getStateDefinition().getProperty(kv[0]);
                if (prop == null || !state.getValue(prop).toString().equals(kv[1])) matches = false;
            }
            if (matches) return state;
        }
        throw new IllegalArgumentException("No such variant for " + block + " " + key);
    }

    private static VoxelShape model(JsonObject variant) {
        String model = variant.get("model").getAsString();
        int rx = variant.has("x") ? variant.get("x").getAsInt() : 0;
        int ry = variant.has("y") ? variant.get("y").getAsInt() : 0;
        for (int depth = 0; depth < 8; depth++) {
            if (model.startsWith("minecraft:block/cube") || model.equals("minecraft:block/orientable"))
                return Shapes.block();
            var json = Objects.requireNonNull(json("assets/mi/models/" + model.substring(3) + ".json"), model);
            if (!json.has("elements")) {
                model = json.get("parent").getAsString();
                continue;
            }
            var out = Shapes.empty();
            for (var el : json.getAsJsonArray("elements")) {
                var part = el.getAsJsonObject();
                var a = rotate(part, "from", rx, ry);
                var b = rotate(part, "to", rx, ry);
                var box = Block.box(Math.min(a[0], b[0]), Math.min(a[1], b[1]), Math.min(a[2], b[2]),
                        Math.max(a[0], b[0]), Math.max(a[1], b[1]), Math.max(a[2], b[2]));
                out = Shapes.joinUnoptimized(out, box, BooleanOp.OR);
            }
            return out;
        }
        throw new IllegalArgumentException("Model parent cycle " + model);
    }

    private static double[] rotate(JsonObject box, String key, int rx, int ry) {
        var p = box.getAsJsonArray(key);
        double[] v = new double[3];
        for (int i = 0; i < 3; i++) v[i] = Math.clamp(p.get(i).getAsDouble(), 0, 16);
        for (int i = 0; i < rx; i += 90) v = new double[]{v[0], v[2], 16 - v[1]};
        for (int i = 0; i < ry; i += 90) v = new double[]{16 - v[2], v[1], v[0]};
        return v;
    }
}
