package io.github.muxue1230.mi.neoforge.gametest;

import com.google.gson.JsonObject;
import io.github.muxue1230.mi.api.MiConstants;
import io.github.muxue1230.mi.machines.power.BreakerBlock;
import io.github.muxue1230.mi.machines.power.WaterWheelBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.HashMap;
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
            "hand_crusher", "robotic_arm", "shaft", "lathe", "milling_machine", "grinder", "drill_press",
            "agitator", "flywheel", "iron_turbine_rotor", "precision_turbine_rotor", "turbine_rotor");

    @GameTest(template = TEMPLATE)
    public static void staticHousingsFitBundledModelsInEveryOrientation(GameTestHelper h) {
        int solids = 0, liquid = 0, checked = 0, partial = 0;
        var models = new HashMap<JsonObject, VoxelShape>();
        for (var block : BuiltInRegistries.BLOCK) {
            var id = BuiltInRegistries.BLOCK.getKey(block);
            if (!id.getNamespace().equals(MiConstants.MOD_ID)) continue;
            if (block instanceof LiquidBlock) {
                if (!block.defaultBlockState().getCollisionShape(h.getLevel(), BlockPos.ZERO).isEmpty())
                    h.fail("Solid barrier in a fluid " + id);
                liquid++;
                continue;
            }
            solids++;
            var body = shape(h, block.defaultBlockState());
            if (body.isEmpty() || Shapes.joinIsNotEmpty(body, Shapes.block(), BooleanOp.ONLY_FIRST))
                h.fail("Empty or out-of-block hitbox " + id);
            if (Shapes.joinIsNotEmpty(Shapes.block(), body, BooleanOp.ONLY_FIRST)) partial++;
            var data = Objects.requireNonNull(json("assets/mi/blockstates/" + id.getPath() + ".json"));
            if (block instanceof WaterWheelBlock) continue; // Entirely drawn by a renderer. Tested along all axes separately.
            if (data.has("multipart")) {
                checked += multipart(h, block, data);
                continue;
            }
            for (var entry : data.getAsJsonObject("variants").entrySet()) {
                BlockState state = variant(block, entry.getKey());
                var expected = models.computeIfAbsent(entry.getValue().getAsJsonObject(), ModelShapeGameTests::model);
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
        org.slf4j.LoggerFactory.getLogger("MI/Shapes").info(
                "Checked {} solid blocks ({} partial), {} fluids, {} model variants", solids, partial, liquid, checked);
        boolean create = ModList.get().isLoaded("create");
        check(h, create == BuiltInRegistries.BLOCK.containsKey(MiConstants.id("power_coupler")), "Create coupler registration");
        check(h, solids >= (create ? 241 : 240) && partial >= 82 && liquid >= 31 && checked >= 1118,
                "Incomplete block shape coverage");
        h.succeed();
    }

    private static int multipart(GameTestHelper h, Block block, JsonObject data) {
        // Hub, individual arms and all arms together, with each lever or saddle position. The separate
        // mask test also verifies all intermediate combinations without re-reading any assets.
        var parts = new HashMap<JsonObject, VoxelShape>();
        for (var el : data.getAsJsonArray("multipart")) {
            var part = el.getAsJsonObject();
            parts.put(part, model(part.getAsJsonObject("apply")));
        }
        int n = 0;
        var base = block.defaultBlockState();
        var option = block instanceof BreakerBlock ? BreakerBlock.OPEN
                : base.hasProperty(BlockStateProperties.OPEN) ? BlockStateProperties.OPEN
                : io.github.muxue1230.mi.logistics.pipe.PipeBlock.SADDLE;
        for (int enabledState = 0; enabledState <= (base.hasProperty(option) ? 1 : 0); enabledState++) {
            if (enabledState == 1) base = base.setValue(option, true);
            for (int mask : new int[]{0, 1, 2, 4, 8, 16, 32, 63}) {
                var state = base;
                for (var d : Direction.values())
                    state = state.setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(d), (mask & 1 << d.ordinal()) != 0);
                var expected = Shapes.empty();
                for (var entry : parts.entrySet()) {
                    var when = entry.getKey().getAsJsonObject("when");
                    boolean enabled = true;
                    if (when != null) for (var test : when.entrySet())
                        if (!matches(state, test.getKey(), test.getValue().getAsString())) enabled = false;
                    if (!enabled) continue;
                    expected = Shapes.joinUnoptimized(expected, entry.getValue(), BooleanOp.OR);
                }
                if (Shapes.joinIsNotEmpty(expected, shape(h, state), BooleanOp.NOT_SAME))
                    h.fail("Multipart profile does not match model " + state);
                n++;
            }
        }
        return n;
    }

    private static boolean matches(BlockState state, String key, String value) {
        var property = state.getBlock().getStateDefinition().getProperty(key);
        return property != null && property.getValue(value).filter(state.getValue(property)::equals).isPresent();
    }

    private static BlockState variant(Block block, String key) {
        for (var state : block.getStateDefinition().getPossibleStates()) {
            boolean matches = true;
            if (!key.isEmpty()) for (String test : key.split(",")) {
                String[] kv = test.split("=");
                if (!matches(state, kv[0], kv[1])) matches = false;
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
                if (part.has("rotation")) continue; // Oblique stator blades share the axial envelope tested in game.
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
