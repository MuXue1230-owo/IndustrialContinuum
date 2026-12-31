package io.github.muxue1230.mi.neoforge.gametest;

import io.github.muxue1230.mi.api.MiConstants;
import io.github.muxue1230.mi.api.energy.CurrentType;
import io.github.muxue1230.mi.core.config.MiConfigurable;
import io.github.muxue1230.mi.machines.MiPower;
import io.github.muxue1230.mi.machines.MiTransport;
import io.github.muxue1230.mi.machines.power.CreativeSourceBlock;
import io.github.muxue1230.mi.machines.transport.BulkHandlingBlock;
import io.github.muxue1230.mi.machines.transport.ConveyorBlock;
import io.github.muxue1230.mi.platform.MiPlatform;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import static io.github.muxue1230.mi.neoforge.gametest.MultiblockGameTests.check;
import static io.github.muxue1230.mi.neoforge.gametest.MvpGameTests.TEMPLATE;
import static io.github.muxue1230.mi.neoforge.gametest.ProcessGameTests.put;

@GameTestHolder(MiConstants.MOD_ID)
@PrefixGameTestTemplate(false)
public final class BulkHandlingGameTests {
    private static final Direction OUT = Direction.EAST;
    private static BlockPos p(GameTestHelper h) { return h.absolutePos(new BlockPos(3, 2, 3)); }
    private static void horizontal(GameTestHelper h, BlockPos p, Block b) {
        put(h, p, b.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, OUT));
    }
    private static void duct(GameTestHelper h, BlockPos p, Direction d) {
        put(h, p, MiTransport.AIR_DUCT.get().defaultBlockState().setValue(BlockStateProperties.FACING, d));
    }
    private static BulkHandlingBlock.Head drive(GameTestHelper h, Block b) {
        horizontal(h, p(h), b);
        return (BulkHandlingBlock.Head) h.getLevel().getBlockEntity(p(h));
    }
    private static void power(GameTestHelper h, BlockPos p) {
        put(h, p.south(2), MiPower.CREATIVE_GENERATOR.get().defaultBlockState());
        ((CreativeSourceBlock.CreativeSourceBlockEntity) h.getLevel().getBlockEntity(p.south(2))).setCurrent(CurrentType.AC);
        put(h, p.south(), ProcessGameTests.line(MiPower.LV_CABLE.get(), Direction.Axis.Z));
    }
    private static Container bin(GameTestHelper h, BlockPos p) {
        horizontal(h, p, MiTransport.SILO.get());
        return (Container) h.getLevel().getBlockEntity(p);
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 180)
    public static void beltsClimbDescendAndStopAtLowCeilings(GameTestHelper h) {
        var p = p(h);
        horizontal(h, p, MiTransport.UPHILL.get());
        horizontal(h, p.east().above(), MiTransport.CONVEYOR.get());
        horizontal(h, p.east(2), MiTransport.DOWNHILL.get());
        var silo = bin(h, p.east(3));
        var belt = (ConveyorBlock.ConveyorBlockEntity) h.getLevel().getBlockEntity(p);
        var sand = new ItemStack(Items.SAND, 7);
        sand.set(DataComponents.CUSTOM_NAME, Component.literal("Grade 16"));
        belt.insert(sand, null, false);
        put(h, p.above(), Blocks.STONE.defaultBlockState());
        h.runAfterDelay(22, () -> {
            check(h, belt.extract(64, true).getCount() == 7, "A solid ceiling blocks the high end");
            put(h, p.above(), Blocks.AIR.defaultBlockState());
            h.runAfterDelay(50, () -> {
                check(h, ItemStack.matches(silo.getItem(0), sand), "Both elevations must preserve all seven portions");
                var t = MiPlatform.get().transfer();
                var other = new ItemStack(Items.SAND);
                check(h, !t.insertItem(h.getLevel(), p.east(3), Direction.UP, other, false).isEmpty(), "Never mix grades in a silo");
                check(h, t.extractItem(h.getLevel(), p.east(3), Direction.UP, x -> true, 7, false).isEmpty(), "No top discharge");
                check(h, t.extractItem(h.getLevel(), p.east(3), Direction.DOWN, x -> true, 7, false).getCount() == 7, "Bottom discharge");
                h.succeed();
            });
        });
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 220)
    public static void weighFeederRetainsRemainderAndCountsOnlyDeliveredItems(GameTestHelper h) {
        var p = p(h);
        var scale = drive(h, MiTransport.SCALE.get());
        var in = bin(h, p.west());
        var out = bin(h, p.east());
        in.setItem(0, new ItemStack(Items.COAL, 11));
        scale.writeControl("UNIT_G", 250);
        scale.writeControl("TARGET", 1300);
        scale.setLabel("feed");
        h.runAfterDelay(18, () -> {
            check(h, out.isEmpty() && scale.readControl("STATUS") == 4, "No work without LV AC");
            power(h, p);
            h.runAfterDelay(60, () -> {
                check(h, out.countItem(Items.COAL) == 5 && scale.readControl("WEIGHT") == 1250 && scale.readControl("STATUS") == 7,
                        "Whole items only, never overshoot requested mass");
                var regs = h.getLevel().registryAccess();
                var cfg = MiConfigurable.exportSafe(scale, regs);
                check(h, !cfg.contains("weight") && !cfg.contains("Items") && !cfg.contains("moved")
                        && !cfg.contains("joules") && cfg.getInt("unit") == 250, "Safe settings only");
                scale.loadWithComponents(cfg, regs);
                scale.loadWithComponents(scale.saveWithFullMetadata(regs), regs);
                check(h, scale.readControl("WEIGHT") == 1250 && scale.readControl("MOVED") == 5, "Preserve local dose on paste and load");
                scale.writeControl("TARGET", 1500);
                scale.writeControl("TARE", 1);
                h.runAfterDelay(65, () -> {
                    check(h, out.countItem(Items.COAL) == 11 && scale.readControl("WEIGHT") == 1500
                            && scale.isEmpty() && in.isEmpty(), "Deliver remainder exactly once");
                    h.succeed();
                });
            });
        });
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 240)
    public static void disconnectedScrewAndElevatorCannotDuplicateStock(GameTestHelper h) {
        var p = p(h);
        var sl = h.getLevel();
        var head = drive(h, MiTransport.SCREW.get());
        head.setItem(0, new ItemStack(Items.GRAVEL, 8));
        head.accept(4000, 0);
        var flight = MiTransport.SCREW_FLIGHT.get().defaultBlockState().setValue(BlockStateProperties.FACING, OUT);
        put(h, p.east(), flight);
        put(h, p.east(2), flight);
        horizontal(h, p.east(3), MiTransport.BUCKET.get());
        var lift = (BulkHandlingBlock.Head) sl.getBlockEntity(p.east(3));
        lift.accept(4000, 0);
        put(h, p.east(3).above(), MiTransport.BUCKET_SEGMENT.get().defaultBlockState());
        put(h, p.east(3).above(2), MiTransport.BUCKET_SEGMENT.get().defaultBlockState());
        var out = bin(h, p.east(4).above(2));
        h.runAfterDelay(5, () -> {
            check(h, head.readControl("PROGRESS") > 0, "Screw should be in transit");
            put(h, p.east(), Blocks.AIR.defaultBlockState());
            h.runAfterDelay(28, () -> {
                check(h, head.getItem(0).getCount() == 8 && out.isEmpty() && lift.isEmpty(), "Broken run holds cargo");
                var regs = sl.registryAccess();
                head.loadWithComponents(head.saveWithFullMetadata(regs), regs);
                put(h, p.east(), flight);
                h.runAfterDelay(60, () -> {
                    check(h, head.isEmpty() && lift.isEmpty() && out.countItem(Items.GRAVEL) == 8
                            && lift.readControl("LENGTH") == 2 && head.readControl("ENERGY") < 4000
                            && lift.readControl("ENERGY") < 4000, "Two physical runs with a single surviving batch");
                    h.succeed();
                });
            });
        });
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 260)
    public static void powderNeedsAirAndCannotRunInCircles(GameTestHelper h) {
        var p = p(h);
        var head = drive(h, MiTransport.PNEUMATIC.get());
        check(h, !head.canPlaceItem(0, new ItemStack(Items.IRON_INGOT))
                && !head.canPlaceItem(0, new ItemStack(Items.GRAVEL)), "No general item piping");
        head.setItem(0, new ItemStack(Items.REDSTONE, 8));
        head.accept(4000, 0);
        duct(h, p.east(), Direction.UP);
        duct(h, p.east().above(), Direction.DOWN);
        var out = bin(h, p.east(2).above());
        h.runAfterDelay(16, () -> {
            check(h, head.readControl("STATUS") == 2 && head.readControl("ENERGY") == 4000, "Loop holds powder");
            duct(h, p.east().above(), OUT);
            h.runAfterDelay(12, () -> {
                check(h, head.readControl("STATUS") == 5 && out.isEmpty(), "No compressed air, no work");
                put(h, p.south(), MiPower.AIR_BLOWER.get().defaultBlockState());
                power(h, p.south());
                h.runAfterDelay(120, () -> {
                    check(h, out.countItem(Items.REDSTONE) == 8 && head.isEmpty() && head.readControl("ENERGY") < 4000,
                            "Charged blower drives a bent powder line, status " + head.readControl("STATUS"));
                    h.succeed();
                });
            });
        });
    }
}
