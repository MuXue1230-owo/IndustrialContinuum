package io.github.muxue1230.mi.neoforge.gametest;

import io.github.muxue1230.mi.api.MiConstants;
import io.github.muxue1230.mi.api.energy.CurrentType;
import io.github.muxue1230.mi.api.energy.EnergyMedium;
import io.github.muxue1230.mi.api.fluid.TemperedFluid;
import io.github.muxue1230.mi.api.material.PurityGrade;
import io.github.muxue1230.mi.api.unit.Temperature;
import io.github.muxue1230.mi.api.unit.Units;
import io.github.muxue1230.mi.core.config.MiConfigurable;
import io.github.muxue1230.mi.machines.MiItems;
import io.github.muxue1230.mi.machines.MiPower;
import io.github.muxue1230.mi.machines.MiTransport;
import io.github.muxue1230.mi.machines.power.CreativeSourceBlock;
import io.github.muxue1230.mi.machines.transport.CraneBlock;
import io.github.muxue1230.mi.machines.transport.FreightDockBlock;
import io.github.muxue1230.mi.machines.transport.FreightItem;
import io.github.muxue1230.mi.platform.MiPlatform;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import static io.github.muxue1230.mi.neoforge.gametest.MultiblockGameTests.check;
import static io.github.muxue1230.mi.neoforge.gametest.MvpGameTests.TEMPLATE;
import static io.github.muxue1230.mi.neoforge.gametest.ProcessGameTests.put;

@GameTestHolder(MiConstants.MOD_ID)
@PrefixGameTestTemplate(false)
public final class FreightGameTests {
    private static void block(GameTestHelper h, BlockPos p, Block b) {
        put(h, p, b.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.EAST));
    }
    private static FreightDockBlock.Dock station(GameTestHelper h, BlockPos p, boolean hot, boolean unload) {
        block(h, p, hot ? MiTransport.LADLE_STAND.get() : MiTransport.DOCK.get());
        var dock = (FreightDockBlock.Dock) h.getLevel().getBlockEntity(p);
        dock.writeControl("UNLOAD", unload ? 1 : 0);
        dock.accept(4000, 0);
        return dock;
    }
    private static CraneBlock.Hoist line(GameTestHelper h, BlockPos p, boolean gantry) {
        block(h, p, gantry ? MiTransport.GANTRY.get() : MiTransport.BRIDGE.get());
        for (int n = 1; n <= 4; n++) block(h, p.east(n), MiTransport.CRANE_RAIL.get());
        return (CraneBlock.Hoist) h.getLevel().getBlockEntity(p);
    }
    private static void supply(GameTestHelper h, BlockPos p) {
        put(h, p.above(2), MiPower.CREATIVE_GENERATOR.get().defaultBlockState());
        ((CreativeSourceBlock.CreativeSourceBlockEntity) h.getLevel().getBlockEntity(p.above(2))).setCurrent(CurrentType.AC);
        put(h, p.above(), ProcessGameTests.line(MiPower.LV_CABLE.get(), Direction.Axis.Y));
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 250)
    public static void suspendedCrateSurvivesLossOfPowerRailAndReload(GameTestHelper h) {
        var p = h.absolutePos(new BlockPos(2, 4, 3));
        var head = line(h, p, false);
        var a = station(h, p.below(2), false, false);
        var b = station(h, p.east(4).below(2), false, true);
        var sl = h.getLevel();
        var named = new ItemStack(Items.IRON_INGOT, 13);
        named.set(DataComponents.CUSTOM_NAME, Component.literal("EAF batch 23"));
        var transfers = MiPlatform.get().transfer();
        check(h, transfers.insertItem(sl, a.getBlockPos(), Direction.SOUTH, new ItemStack(MiItems.FREIGHT_CRATE.get()), false).isEmpty()
                && transfers.insertItem(sl, a.getBlockPos(), Direction.WEST, named.copy(), false).isEmpty(), "Dock inputs");
        check(h, !a.canPlaceItem(1, new ItemStack(Items.SHULKER_BOX))
                && !a.canPlaceItem(1, new ItemStack(MiItems.MOLTEN_LADLE.get())), "Never nest carriers");
        a.writeControl("TARGET", 13);
        head.accept(540, 0);
        h.runAfterDelay(22, () -> {
            check(h, head.readControl("LOAD") == 1 && head.readControl("STATUS") == 4 && b.isEmpty() && a.isEmpty(),
                    "The brake must retain one crate after six ticks of power");
            var cfg = MiConfigurable.exportSafe(head, sl.registryAccess());
            check(h, !cfg.contains("Items") && !cfg.contains("time") && !head.getUpdateTag(sl.registryAccess()).contains("Items"),
                    "Only motion and shell go to observers, only settings go to schematics");
            head.loadWithComponents(head.saveWithFullMetadata(sl.registryAccess()), sl.registryAccess());
            put(h, p.east(2), Blocks.AIR.defaultBlockState());
            supply(h, p);
        });
        h.runAfterDelay(49, () -> {
            check(h, head.readControl("STATUS") == 2 && head.readControl("LOAD") == 1, "Broken beam blocks flight");
            block(h, p.east(2), MiTransport.CRANE_RAIL.get());
            put(h, p.east(3).below(), Blocks.IRON_BLOCK.defaultBlockState());
        });
        h.runAfterDelay(67, () -> {
            check(h, head.readControl("STATUS") == 2 && b.isEmpty(), "Occupied clearance blocks travel");
            put(h, p.east(3).below(), Blocks.AIR.defaultBlockState());
        });
        h.runAfterDelay(178, () -> {
            check(h, head.isEmpty() && head.readControl("MOVED") == 2 && a.getItem(0).is(MiItems.FREIGHT_CRATE.get())
                    && FreightItem.cargo(a.getItem(0)).nonEmptyStream().findAny().isEmpty(), "Single empty crate returned");
            var actual = transfers.extractItem(sl, b.getBlockPos(), Direction.DOWN, s -> true, 64, false);
            check(h, ItemStack.matches(named, actual) && b.isEmpty(), "Only the original named batch leaves the dock");
            h.succeed();
        });
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 200)
    public static void freestandingGantryNeedsBothPairsOfLegsAndAcceptsShulkers(GameTestHelper h) {
        var p = h.absolutePos(new BlockPos(2, 4, 4));
        var head = line(h, p, true);
        var a = station(h, p.below(2), false, false);
        var b = station(h, p.east(4).below(2), false, true);
        a.setItem(0, new ItemStack(Items.RED_SHULKER_BOX));
        a.setItem(1, new ItemStack(Items.DIAMOND, 5));
        a.writeControl("SEAL", 1);
        supply(h, p);
        for (var base : new BlockPos[]{p, p.east(4)}) for (var side : new Direction[]{Direction.NORTH, Direction.SOUTH}) {
            var leg = base.relative(side);
            put(h, leg.below(3), Blocks.STONE.defaultBlockState());
            for (int d = 2; d >= 0; d--) put(h, leg.below(d), MiTransport.GANTRY_LEG.get().defaultBlockState());
        }
        put(h, p.north().below(), Blocks.AIR.defaultBlockState());
        h.runAfterDelay(24, () -> {
            check(h, head.readControl("STATUS") == 2 && a.ready() && b.isEmpty(), "Unsupported span must stay put");
            put(h, p.north().below(), MiTransport.GANTRY_LEG.get().defaultBlockState());
        });
        h.runAfterDelay(127, () -> {
            check(h, a.getItem(0).is(Items.RED_SHULKER_BOX) && b.countItem(Items.DIAMOND) == 5
                    && head.readControl("MOVED") == 2, "Round trip must preserve the shulker and contents");
            h.succeed();
        });
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 260)
    public static void hotLadleCoolsFreezesAndRecoversOnlyWithSuppliedHeat(GameTestHelper h) {
        var p = h.absolutePos(new BlockPos(2, 4, 3));
        var head = line(h, p, false);
        var a = station(h, p.below(2), true, false);
        var b = station(h, p.east(4).below(2), true, true);
        supply(h, p);
        a.setItem(0, new ItemStack(MiItems.MOLTEN_LADLE.get()));
        var steel = BuiltInRegistries.FLUID.get(MiConstants.id("molten_steel"));
        var f = new TemperedFluid(steel, 144, Temperature.ofCelsius(1511), Units.bar(2), PurityGrade.ELECTRONIC);
        a.writeControl("TARGET", 144);
        check(h, a.receive(new TemperedFluid(Fluids.WATER, 144, f.temperature()), false) == 0
                && a.receive(f, true) == 144 && a.readControl("STOCK") == 0, "No water or simulation changes");
        check(h, a.receive(f, false) == 144 && a.receive(f, false) == 0, "Meter one ingot into the ladle");
        var sl = h.getLevel();
        var safe = MiConfigurable.exportSafe(a, sl.registryAccess());
        check(h, !safe.contains("Items") && !safe.contains("ladleView"), "Never copy molten cargo");
        var observer = new FreightDockBlock.Dock(a.getBlockPos(), a.getBlockState());
        var packet = a.getUpdateTag(sl.registryAccess());
        check(h, packet.getAllKeys().equals(java.util.Set.of("ladleView")), "Only the public ladle appearance may travel");
        observer.loadWithComponents(packet, sl.registryAccess());
        check(h, observer.isEmpty() && observer.ladle().fill() == 1 && observer.ladle().heat() > 0
                && !observer.ladle().solid(), "A single ingot remains visible without transferring the cargo");
        h.runAfterDelay(86, () -> {
            check(h, b.readControl("STOCK") == 144 && b.readControl("FROZEN") == 1 && b.take(144).isEmpty(),
                    "Below the steel solidus, station cannot pour");
            observer.loadWithComponents(b.getUpdateTag(sl.registryAccess()), sl.registryAccess());
            check(h, observer.ladle().solid() && observer.ladle().heat() > 0, "A frozen crust can still glow");
            b.writeControl("HEAT", 1);
            check(h, b.endpoint(EnergyMedium.HEAT).accept(100_000, 0) > 0, "Heat pipe endpoint accepts measured joules");
        });
        h.runAfterDelay(106, () -> {
            observer.loadWithComponents(b.getUpdateTag(sl.registryAccess()), sl.registryAccess());
            check(h, !observer.ladle().solid(), "Reheating must remove the surface crust");
            var part = b.take(44);
            check(h, part.amount() == 44 && part.purity() == f.purity() && part.pressure() == f.pressure()
                    && part.temperature() > f.temperature(), "Reheated, still the same grade and pressure");
            var load = b.saveWithFullMetadata(sl.registryAccess());
            b.loadWithComponents(load, sl.registryAccess());
            check(h, b.take(200).amount() == 100 && b.take(1).isEmpty(), "No overdraw across save/load");
        });
        h.runAfterDelay(188, () -> {
            check(h, head.readControl("MOVED") == 2 && b.isEmpty() && FreightItem.ladle(a.getItem(0))
                    && a.readControl("STOCK") == 0, "Empty ladle returns");
            observer.loadWithComponents(b.getUpdateTag(sl.registryAccess()), sl.registryAccess());
            check(h, observer.ladle().fill() == -1, "No phantom vessel at the unloading stand");
            observer.loadWithComponents(a.getUpdateTag(sl.registryAccess()), sl.registryAccess());
            check(h, observer.ladle().fill() == 0, "Bare lining visible on the returned carrier");
            h.succeed();
        });
    }
}
