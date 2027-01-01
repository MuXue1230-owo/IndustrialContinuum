package io.github.muxue1230.mi.neoforge.gametest;

import com.mojang.authlib.GameProfile;
import io.github.muxue1230.mi.api.MiConstants;
import io.github.muxue1230.mi.api.fluid.TemperedFluid;
import io.github.muxue1230.mi.api.material.PurityGrade;
import io.github.muxue1230.mi.api.unit.Temperature;
import io.github.muxue1230.mi.api.unit.Units;
import io.github.muxue1230.mi.logistics.MiLogistics;
import io.github.muxue1230.mi.logistics.port.FluidPortBlockEntity;
import io.github.muxue1230.mi.logistics.port.ItemPortBlockEntity;
import io.github.muxue1230.mi.machines.MiBlocks;
import io.github.muxue1230.mi.machines.MiFluids;
import io.github.muxue1230.mi.machines.MiItems;
import io.github.muxue1230.mi.machines.blueprint.FirstSteelPlanItem;
import io.github.muxue1230.mi.machines.logic.SteamTurbineLogic;
import io.github.muxue1230.mi.multiblock.block.ControllerBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

import static io.github.muxue1230.mi.neoforge.gametest.MultiblockGameTests.keepTicking;
import static io.github.muxue1230.mi.neoforge.gametest.MultiblockGameTests.check;

/** The starter plant in the primer. One finite charge from ambient, no stored energy or player after ignition. */
@GameTestHolder(MiConstants.MOD_ID)
@PrefixGameTestTemplate(false)
public final class FirstSteelGameTests {
    private static final String BATCH = "starter_steel";

    private FirstSteelGameTests() {}

    @AfterBatch(batch = BATCH)
    public static void release(ServerLevel level) { MultiblockGameTests.releaseFixtures(level); }

    @GameTest(template = "empty_16x16", batch = BATCH, timeoutTicks = 6400)
    public static void coalAndRawIronToNineIngotsUnderSteam(GameTestHelper h) {
        new Plant(h).start();
    }

    /** An almost-full inlet and a shallow outlet must not partially debit either side of the click. */
    @GameTest(template = "empty_9x9", batch = BATCH)
    public static void wholeBucketsCarryFluidStateAcrossThePlayerInventory(GameTestHelper h) {
        var pos = new BlockPos(4, 2, 1);
        var tank = MultiblockGameTests.build(h, "fluid_tank", pos, Direction.NORTH, new int[]{2});
        var in = MvpGameTests.fluidIn(h, pos, -1, 0, 0);
        var out = MvpGameTests.fluidOut(h, pos, 1, 0, 0);
        check(h, tank.tryForm(null, true), "Bucket station did not form");
        var sample = new TemperedFluid(Fluids.WATER, 1000, Temperature.ofCelsius(73), Units.bar(2), PurityGrade.HIGH);
        var p = new Plant(h);
        var player = FakePlayerFactory.get(h.getLevel(), new GameProfile(java.util.UUID.randomUUID(), "[MI Sampler]"));
        out.tank().fill(sample.withAmount(999), false);
        check(h, p.click(player, out, new ItemStack(Items.BUCKET)).is(Items.BUCKET)
                && out.tank().amount() == 999, "Partial bucket extraction");
        out.tank().fill(sample.withAmount(1), false);
        var bucket = p.click(player, out, new ItemStack(Items.BUCKET));
        check(h, bucket.is(Items.WATER_BUCKET) && out.tank().isEmpty(), "Pickup failed");
        in.tank().fill(sample.withAmount(15_001), false);
        check(h, p.click(player, in, bucket).is(Items.WATER_BUCKET) && in.tank().amount() == 15_001,
                "Partial bucket injection");
        in.tank().drain(Fluids.WATER, 15_001, false);
        check(h, p.click(player, in, bucket).is(Items.BUCKET) && sample.equals(in.tank().content()),
                "Player bucket changed temperature, pressure or purity " + in.tank().content());
        h.succeed();
    }

    private record Plant(GameTestHelper h) {
        private BlockPos pos(int x, int y, int z) {
            return h.absolutePos(new BlockPos(x, y, z));
        }

        private ControllerBlockEntity controller(int x, int y, int z) {
            return (ControllerBlockEntity) h.getLevel().getBlockEntity(pos(x, y, z));
        }

        private FluidPortBlockEntity fluid(int x, int y, int z) {
            return (FluidPortBlockEntity) h.getLevel().getBlockEntity(pos(x, y, z));
        }

        private ItemPortBlockEntity item(int x, int y, int z) {
            return (ItemPortBlockEntity) h.getLevel().getBlockEntity(pos(x, y, z));
        }

        private ItemStack craft(ItemStack... stacks) {
            var level = h.getLevel();
            var input = CraftingInput.of(stacks.length, 1, List.of(stacks));
            var recipe = level.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, input, level).orElseThrow();
            return recipe.value().assemble(input, level.registryAccess());
        }

        private ItemStack click(ServerPlayer player, FluidPortBlockEntity port, ItemStack stack) {
            player.setPos(port.getBlockPos().getCenter().add(0, 1, 0));
            check(h, MultiblockGameTests.rightClick(player, port.getBlockPos(), stack).consumesAction(),
                    "Unclaimed bucket click at " + port.getBlockPos());
            return player.getMainHandItem();
        }

        private void water(ServerPlayer player, FluidPortBlockEntity tank, int buckets) {
            for (int i = 0; i < buckets; i++)
                check(h, click(player, tank, new ItemStack(Items.WATER_BUCKET)).is(Items.BUCKET)
                        && tank.tank().amount() == (i + 1) * 1000L, "Water bucket " + (i + 1) + " rejected");
            check(h, tank.tank().fluid() == Fluids.WATER, "Unexpected water charge");
        }

        private void start() {
            keepTicking(h);
            var paper = craft(new ItemStack(Items.PAPER), new ItemStack(Items.RAW_IRON), new ItemStack(Items.COAL));
            check(h, paper.is(MiItems.FIRST_STEEL_PLAN.get()), "Cannot draw the first steel plan");
            var diverter = craft(new ItemStack(MiLogistics.FLUID_OUTPUT_PORT.get()), new ItemStack(Items.PISTON),
                    new ItemStack(Items.PURPLE_DYE));
            check(h, diverter.is(MiLogistics.FLUID_BYPRODUCT_PORT.get().asItem()), "Missing early gas outlet");
            for (var type : List.of("item", "fluid")) {
                var ordinary = BuiltInRegistries.ITEM.get(MiConstants.id(type + "_output_port"));
                var dedicated = BuiltInRegistries.ITEM.get(MiConstants.id(type + "_byproduct_port"));
                check(h, craft(new ItemStack(ordinary), new ItemStack(Items.COMPARATOR)).is(dedicated),
                        "Original comparator recipe changed");
            }

            // Place exactly the geometry on the print before adding the finite starting charge.
            var plan = FirstSteelPlanItem.layout();
            var origin = pos(0, 1, 0);
            check(h, plan.width() == 16 && plan.depth() == 16 && plan.height() == 11, "Starter footprint");
            for (var cell : plan.cells()) {
                check(h, cell.settings().isEmpty(), "Non-geometric print");
                var at = plan.at(origin, cell, Rotation.NONE, false);
                h.getLevel().setBlock(at, cell.state(), 3);
            }
            var oven = controller(1, 2, 3);
            var blast = controller(5, 2, 3);
            var converter = controller(10, 2, 7);
            var caster = controller(10, 2, 0);
            var shear = controller(13, 2, 0);
            var boiler = controller(5, 2, 10);
            var turbine = controller(8, 5, 10);
            var sub = controller(12, 5, 15);
            var feed = item(0, 2, 3);
            var tar = fluid(1, 3, 3);
            var gas = fluid(1, 5, 3);
            var charge = item(3, 2, 3);
            var slag = item(4, 2, 3);
            var topGas = fluid(6, 2, 3);
            var pig = fluid(8, 2, 7);
            var air = fluid(9, 2, 7);
            var basicSlag = item(12, 2, 7);
            var melt = fluid(10, 2, 2);
            var quench = fluid(10, 3, 0);
            var ingots = item(13, 3, 0);
            var fuel = item(6, 2, 10);
            var boilerWater = fluid(4, 2, 10);
            var supply = fluid(5, 5, 10);
            var steam = fluid(7, 5, 10);
            var condensate = fluid(7, 5, 15);
            var machines = new ControllerBlockEntity[]{oven, blast, converter, caster, shear, boiler, turbine, sub};
            for (var c : machines)
                check(h, c.tryForm(null, true), c.getBlockState() + " " + c.lastErrors().stream().limit(2).toList());
            var drive = (SteamTurbineLogic) turbine.logic();
            check(h, drive.ironRotorShare() == 1, "A steel component slipped into the initial turbine");
            var player = FakePlayerFactory.get(h.getLevel(), new GameProfile(java.util.UUID.randomUUID(), "[MI Steel]"));
            water(player, boilerWater, 16);
            water(player, quench, 1);
            check(h, click(player, boilerWater, new ItemStack(Items.WATER_BUCKET)).is(Items.WATER_BUCKET)
                    && boilerWater.tank().amount() == 16000, "Full boiler wasted a bucket");
            check(h, click(player, quench, new ItemStack(Items.BUCKET)).is(Items.BUCKET)
                    && quench.tank().amount() == 1000, "Withdrew from an inlet");
            check(h, click(player, condensate, new ItemStack(Items.WATER_BUCKET)).is(Items.WATER_BUCKET)
                    && condensate.tank().isEmpty(), "Filled an outlet");
            fuel.setItem(0, new ItemStack(Items.COAL, 16));
            feed.setItem(0, new ItemStack(Items.COAL, 52));
            charge.setItem(0, new ItemStack(Items.RAW_IRON, 8));
            charge.setItem(1, new ItemStack(MiBlocks.LIMESTONE.get(), 2));

            var steel = BuiltInRegistries.ITEM.get(MiConstants.id("steel_ingot"));
            h.onEachTick(() -> {
                int count = ingots.count(s -> s.is(steel));
                if (h.getTick() % 500 == 0 || count == 9) {
                    var log = new StringBuilder("[mi-starter] t=").append(h.getTick())
                            .append(" coal=").append(feed.count(s -> true)).append('+').append(fuel.count(s -> true))
                            .append(" coke=").append(charge.count(s -> s.is(MiItems.COKE.get())))
                            .append(" steam=").append(supply.tank().amount()).append('+').append(steam.tank().amount())
                            .append(" rpm=").append(Math.round(drive.rpm())).append(" water=").append(condensate.tank().amount())
                            .append(" air=").append(air.tank().amount()).append(" pig=").append(pig.tank().amount())
                            .append(" steel=").append(melt.tank().amount()).append(" ingots=").append(count);
                    for (var c : machines) log.append(' ').append(c.machine().reason().id().getPath());
                    System.out.println(log);
                }
                if (count < 9) return;
                check(h, count == 9 && melt.tank().isEmpty() && quench.tank().amount() == 550, "Casting mass balance");
                check(h, slag.count(s -> s.is(MiItems.SLAG.get())) == 2 && pig.tank().amount() == 1008
                        && basicSlag.count(s -> s.is(MiItems.STEEL_SLAG.get())) == 1, "Iron and slag balance");
                check(h, topGas.tank().fluid() == MiFluids.BLAST_FURNACE_GAS.get() && topGas.tank().amount() == 2000,
                        "Blast furnace gas");
                var tarPort = tar.tank().fluid() == MiFluids.COAL_TAR.get() ? tar : gas;
                var gasPort = tarPort == tar ? gas : tar;
                check(h, tarPort.tank().fluid() == MiFluids.COAL_TAR.get() && tarPort.tank().amount() == 1000
                        && gasPort.tank().fluid() == MiFluids.COKE_OVEN_GAS.get() && gasPort.tank().amount() == 2400,
                        "Coal tar and coke oven gas");
                check(h, !drive.tripped() && condensate.tank().amount() > 0, "No electricity from the starter turbine");
                long water = condensate.tank().amount();
                var returned = click(player, condensate, new ItemStack(Items.BUCKET));
                check(h, returned.is(Items.WATER_BUCKET) && condensate.tank().amount() == water - 1000,
                        "Missing exhaust water");
                check(h, click(player, quench, returned).is(Items.BUCKET) && quench.tank().amount() == 1550,
                        "Exhaust water could not be reused");
                var sample = click(player, tarPort, new ItemStack(Items.BUCKET));
                check(h, sample.is(MiFluids.COAL_TAR.get().getBucket()) && tarPort.tank().isEmpty(),
                        "Coal tar bucket not filled");
                check(h, click(player, tarPort, new ItemStack(Items.BUCKET)).is(Items.BUCKET)
                        && tarPort.tank().isEmpty(), "Collected nonexistent tar");
                h.succeed();
            });
        }
    }
}
