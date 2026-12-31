package io.github.muxue1230.mi.neoforge.gametest;

import io.github.muxue1230.mi.api.MiApi;
import io.github.muxue1230.mi.api.MiConstants;
import io.github.muxue1230.mi.api.control.ControlPoint;
import io.github.muxue1230.mi.api.energy.CurrentType;
import io.github.muxue1230.mi.api.energy.EnergyPort;
import io.github.muxue1230.mi.api.plc.PlcCall;
import io.github.muxue1230.mi.api.storage.StorageEnvironment;
import io.github.muxue1230.mi.api.unit.Temperature;
import io.github.muxue1230.mi.core.MiCore;
import io.github.muxue1230.mi.machines.MiControl;
import io.github.muxue1230.mi.machines.MiPower;
import io.github.muxue1230.mi.machines.control.plc.PlcBlock.PlcBlockEntity;
import io.github.muxue1230.mi.machines.power.CreativeSourceBlock.CreativeSourceBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.Set;

import static io.github.muxue1230.mi.neoforge.gametest.MultiblockGameTests.check;
import static io.github.muxue1230.mi.neoforge.gametest.MvpGameTests.TEMPLATE;
import static io.github.muxue1230.mi.neoforge.gametest.ProcessGameTests.put;

/** The separate example JAR uses only published mi-api. Never import example classes into Core. */
@GameTestHolder(MiConstants.MOD_ID)
@PrefixGameTestTemplate(false)
public final class IceboxGameTests {
    private IceboxGameTests() {}

    /** No Core interfaces on the appliance, and no fixture classes on the Core compile classpath. */
    @GameTest(template = TEMPLATE, timeoutTicks = 100)
    public static void publishedLoadRunsOnCableAndProgramRom(GameTestHelper h) {
        var id = ResourceLocation.parse("mi_icebox:test_load");
        var version = net.neoforged.fml.ModList.get().getModContainerById("mi_icebox")
                .map(mod -> mod.getModInfo().getVersion().toString()).orElse("");
        if (version.equals("1.0.0") && !BuiltInRegistries.BLOCK.containsKey(id)) {
            MiCore.LOGGER.info("[MI-COMPAT-SKIP] Icebox 1.0.0 predates the LV appliance");
            h.succeed();
            return;
        }
        if (!CompatTestGuard.requireModLoaded(h, "mi_icebox", "IceboxGameTests.publishedLoadRunsOnCableAndProgramRom")) return;
        var level = h.getLevel();
        var pos = h.absolutePos(new BlockPos(3, 3, 3));
        var appliance = BuiltInRegistries.BLOCK.getOptional(id).orElseThrow();
        put(h, pos, appliance.defaultBlockState());
        var load = level.getBlockEntity(pos);
        check(h, load instanceof EnergyPort && load instanceof ControlPoint, "Missing public contracts");
        var power = (EnergyPort) load;
        var control = (ControlPoint) load;
        check(h, power.insert(2_000, true) == 1_000 && power.acceptable() == 1_000
                && control.readControl("") == 0, "A quote charged the load");
        put(h, pos.east(), MiControl.DATA_CABLE.get().defaultBlockState());
        put(h, pos.east(2), MiControl.FACTORY_CONTROLLER.get().defaultBlockState());
        var plc = (PlcBlockEntity) level.getBlockEntity(pos.east(2));
        PlcGameTests.equipStandard(plc);
        plc.setRunning(false);
        check(h, plc.writeProgramToRom("icebox.RUN := 0;") && plc.step(level)
                && control.readControl("RUN") == 0, "PLC could not inhibit input " + plc.buildError() + plc.missing());
        put(h, pos.west(2), MiPower.CREATIVE_GENERATOR.get().defaultBlockState());
        ((CreativeSourceBlockEntity) level.getBlockEntity(pos.west(2))).setCurrent(CurrentType.DC);
        put(h, pos.west(), MiPower.LV_CABLE.get().defaultBlockState());
        h.runAfterDelay(12, () -> {
            check(h, power.acceptable() == 0 && control.readControl("") == 0, "Stopped load took energy");
            check(h, plc.writeProgramToRom("sample := icebox.joules;\nfilled := icebox.full;\nicebox.RUN := 1;")
                    && plc.step(level) && power.acceptable() == 1_000, "PLC enable " + plc.buildError() + plc.missing());
            h.runAfterDelay(25, () -> {
                check(h, plc.step(level) && plc.missing().isEmpty() && plc.variables().getOrDefault("sample", -1d) == 1_000
                        && plc.variables().getOrDefault("filled", -1d) == 1, "Missing LV input " + plc.variables() + plc.missing());
                check(h, power.extract(1, false) == 0 && power.acceptable() == 0, "A sink became a source");
                control.setLabel("coldstore");
                control.writeControl("RUN", 0);
                var saved = load.saveWithFullMetadata(level.registryAccess());
                put(h, pos, Blocks.AIR.defaultBlockState());
                put(h, pos, appliance.defaultBlockState());
                var restored = level.getBlockEntity(pos);
                restored.loadWithComponents(saved, level.registryAccess());
                check(h, restored != load && restored instanceof ControlPoint cp && cp.label().equals("coldstore")
                        && cp.readControl("") == 1_000 && cp.readControl("RUN") == 0, "Load lost its stored state");
                MiCore.LOGGER.info("[MI-COMPAT-RUN] Icebox LV + PLC: 0 J stopped, 1000 J enabled, reload OK");
                h.succeed();
            });
        });
    }

    @GameTest(template = TEMPLATE)
    public static void publishedStorageHook(GameTestHelper h) {
        if (!CompatTestGuard.requireModLoaded(h, "mi_icebox", "IceboxGameTests.publishedStorageHook")) return;
        var id = ResourceLocation.parse("mi_icebox:cold_chain");
        var rule = MiApi.storage().condition(id).orElseThrow();
        var sealed = Set.of(ResourceLocation.parse("mi_storage:sealed"));
        var ice = new ItemStack(Items.BLUE_ICE);
        check(h, rule.appliesTo(ice) && !rule.appliesTo(new ItemStack(Items.DIRT)), "Wrong item scope");
        int cold = Temperature.ofCelsius(-18);
        check(h, rule.test(new StorageEnvironment(cold, 0.5, sealed), ice), "Inclusive threshold");
        check(h, !rule.test(new StorageEnvironment(cold + 1, 0.5, sealed), ice), "Warm by 0.1 K");
        check(h, !rule.test(new StorageEnvironment(cold, 0.5, Set.of()), ice), "Seal missing");
        check(h, MiApi.storage().conditions().stream().filter(c -> c.id().equals(id)).count() == 1,
                "Expected exactly one registered condition");
        h.succeed();
    }

    @GameTest(template = TEMPLATE)
    public static void publishedCommandRunsOnProgramRom(GameTestHelper h) {
        if (!CompatTestGuard.requireModLoaded(h, "mi_icebox", "IceboxGameTests.publishedCommandRunsOnProgramRom")) return;
        var command = MiApi.plc().command(ResourceLocation.parse("mi_icebox:count")).orElseThrow();
        check(h, command.schema().effect() == PlcCall.Effect.READ && command.schema().cycles() == 12, "Wrong fee");
        var pos = h.absolutePos(new BlockPos(3, 3, 3));
        put(h, pos.below(), Blocks.CHEST.defaultBlockState());
        var chest = (ChestBlockEntity) h.getLevel().getBlockEntity(pos.below());
        chest.setItem(0, new ItemStack(Items.BLUE_ICE, 13));
        chest.setItem(1, new ItemStack(Items.PACKED_ICE, 4));
        chest.setItem(2, new ItemStack(Items.BLUE_ICE, 6));
        put(h, pos, MiControl.FACTORY_CONTROLLER.get().defaultBlockState());
        var plc = (PlcBlockEntity) h.getLevel().getBlockEntity(pos);
        PlcGameTests.equipStandard(plc);
        plc.setRunning(false);
        String source = "r := CALL(\"mi_icebox:count\");\nice := r.COUNT;\n";
        check(h, plc.writeProgramToRom(source), "Compile add-on call: " + plc.buildError());
        check(h, plc.step(h.getLevel()) && plc.variables().getOrDefault("ice", -1d) == 0,
                "Do not return a synchronous result " + plc.variables());
        h.runAfterDelay(2, () -> {
            check(h, plc.step(h.getLevel()) && plc.variables().getOrDefault("ice", -1d) == 19,
                    "Missing next-scan reply " + plc.variables() + " " + plc.bootFault());
            check(h, chest.getItem(0).getCount() == 13 && chest.getItem(1).getCount() == 4
                    && chest.getItem(2).getCount() == 6, "Read-only command moved items");
            h.succeed();
        });
    }
}
