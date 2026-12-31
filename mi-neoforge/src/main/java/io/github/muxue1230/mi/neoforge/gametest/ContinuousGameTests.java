package io.github.muxue1230.mi.neoforge.gametest;

import io.github.muxue1230.mi.api.MiConstants;
import io.github.muxue1230.mi.api.fluid.TemperedFluid;
import io.github.muxue1230.mi.api.material.PurityGrade;
import io.github.muxue1230.mi.api.unit.Temperature;
import io.github.muxue1230.mi.api.unit.Units;
import io.github.muxue1230.mi.logistics.MiLogistics;
import io.github.muxue1230.mi.logistics.port.FluidPortBlockEntity;
import io.github.muxue1230.mi.machines.MiBlocks;
import io.github.muxue1230.mi.machines.MiFluids;
import io.github.muxue1230.mi.machines.MiPower;
import io.github.muxue1230.mi.machines.logic.ProcessMachineLogic;
import io.github.muxue1230.mi.machines.gui.FacilityMenu;
import io.github.muxue1230.mi.machines.power.GasCompressorBlock.CompressorBlockEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import com.mojang.authlib.GameProfile;
import java.util.UUID;
import io.github.muxue1230.mi.machines.power.EnergyPortBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

import static io.github.muxue1230.mi.neoforge.gametest.MultiblockGameTests.build;
import static io.github.muxue1230.mi.neoforge.gametest.MultiblockGameTests.check;
import static io.github.muxue1230.mi.neoforge.gametest.MvpGameTests.*;
import static io.github.muxue1230.mi.neoforge.gametest.ProcessGameTests.at;
import static io.github.muxue1230.mi.neoforge.gametest.ProcessGameTests.place;
import static io.github.muxue1230.mi.neoforge.gametest.ProcessGameTests.put;

@GameTestHolder(MiConstants.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ContinuousGameTests {
    private static void replace(FluidPortBlockEntity in, TemperedFluid f) {
        in.tank().drain(null, in.tank().amount(), false);
        // The pipe entry point wakes the scheduler. Seed any remainder beyond this tick's port allowance.
        long n = in.fillExternal(f, false);
        if (n < f.amount()) in.tank().fill(f.withAmount(f.amount() - n), false);
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 390)
    public static void airSeparationPaysForEachChargeAndWaitsForAllOutlets(GameTestHelper h) {
        var ctrl = new BlockPos(4, 2, 2);
        var be = build(h, "air_separation_unit", ctrl, F, new int[0]);
        var gas = fluidIn(h, ctrl, -1, 0, 0);
        var brine = fluidIn(h, ctrl, 1, 0, 0);
        var power = place(h, at(h, ctrl, F, 0, 0, 2), MiPower.MV_ENERGY_PORT.get(), EnergyPortBlockEntity.class);
        var outlets = List.of(fluidOut(h, ctrl, -1, 0, 1), fluidOut(h, ctrl, 1, 0, 1), fluidOut(h, ctrl, 0, 2, 0));
        var warm = place(h, at(h, ctrl, F, 0, 2, 2), MiLogistics.FLUID_BYPRODUCT_PORT.get(), FluidPortBlockEntity.class);
        form(h, be, "air separation");
        var logic = (ProcessMachineLogic) be.logic();
        var air = new TemperedFluid(MiFluids.COMPRESSED_AIR.get(), 5000, Temperature.AMBIENT);
        var cold = new TemperedFluid(MiFluids.BRINE.get(), 1250, Temperature.ofCelsius(-5));
        replace(gas, air);
        replace(brine, cold.withPressure(Units.bar(8)));
        long[] supplied = {0};
        // A finite source, including every joule still buffered at the MV terminal. At
        // full rate this covers 68 + 48 + 28 + 8 ticks, short of the first discharge.
        long[] budget = {152L * 24000 / 20};
        h.onEachTick(() -> supplied[0] += power.accept(Math.min(power.demand(), budget[0] - supplied[0]), 0));
        h.runAfterDelay(25, () -> {
            check(h, logic.batchesDone() == 0 && gas.tank().amount() == 5000, "hydraulic pressure qualified the air");
            replace(gas, air.withPressure(Units.bar(6)));
            replace(brine, cold.withTemperature(Temperature.ofCelsius(-4)));
        });
        h.runAfterDelay(50, () -> {
            check(h, logic.batchesDone() == 0, "brine above the temperature limit got through");
            replace(brine, cold);
        });
        double[] stopped = {0};
        h.runAfterDelay(140, () -> {
            check(h, logic.batchesDone() == 4 && outlets.stream().allMatch(o -> o.tank().isEmpty()),
                    "expected four staggered charges before the first discharge, got " + logic.batchesDone() + " " + reason(be)
                            + " " + gas.tank().content() + " " + brine.tank().content() + " " + logic.progress().progress());
            var player = FakePlayerFactory.get(h.getLevel(), new GameProfile(UUID.randomUUID(), "[MI Air]"));
            player.setPos(Vec3.atCenterOf(be.getBlockPos()));
            var menu = new FacilityMenu(1, player.getInventory(), be.getBlockPos(), be, FacilityMenu.layoutOf(be));
            player.containerMenu = menu;
            try {
                check(h, !menu.clickMenuButton(player, FacilityMenu.HOLD_FEED)
                        && menu.clickMenuButton(player, FacilityMenu.INSPECT)
                        && menu.clickMenuButton(player, FacilityMenu.HOLD_FEED) && logic.feedHeld(), "hold feed refused");
            } finally {
                player.containerMenu = player.inventoryMenu;
            }
            check(h, supplied[0] == budget[0] && power.buffer().stored() == 0,
                    "source not exhausted: " + supplied[0] + " J supplied, " + power.buffer().stored() + " J buffered");
            stopped[0] = logic.progress().progress();
            CompoundTag t = new CompoundTag(), config = new CompoundTag();
            var reg = h.getLevel().registryAccess();
            logic.save(t, reg);
            logic.writeConfig(config, reg);
            check(h, t.getList("flow_queue", Tag.TAG_COMPOUND).size() == 3 && !config.contains("flow_queue")
                    && !config.contains("progress") && config.getBoolean("hold_feed"), "in-flight goods copied or lost");
            logic.load(t, reg);
            replace(warm, new TemperedFluid(Fluids.WATER, 1, Temperature.AMBIENT));
        });
        h.runAfterDelay(170, () -> {
            check(h, stopped[0] == logic.progress().progress() && gas.tank().amount() == 1000,
                    "advanced without power: " + stopped[0] + " -> " + logic.progress().progress() + " at " + power.buffer().stored() + " J");
            budget[0] = Long.MAX_VALUE;
        });
        h.runAfterDelay(202, () -> {
            check(h, outlets.stream().allMatch(o -> o.tank().isEmpty()) && brine.tank().amount() == 250,
                    "partial discharge into a blocked return");
            warm.tank().drain(null, 1, false);
        });
        h.runAfterDelay(320, () -> {
            check(h, fluidAmount(outlets, MiFluids.NITROGEN.get()) == 3120 && fluidAmount(outlets, MiFluids.OXYGEN.get()) == 840
                    && fluidAmount(outlets, MiFluids.ARGON.get()) == 40
                    && outlets.stream().allMatch(o -> o.tank().content().purity() == PurityGrade.HIGH)
                    && warm.tank().fluid() == MiFluids.BRINE.get() && warm.tank().amount() == 1000
                    && warm.tank().content().temperature() == Temperature.ofCelsius(20)
                    && logic.batchesDone() == 4 && logic.progress().recipeId() == null, "air train did not drain " + reason(be));
            long used = supplied[0] - power.buffer().stored();
            check(h, used == 4L * 24000 * 80 / 20, "wrong charge accounting " + used);
            h.succeed();
        });
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 90)
    public static void compressorCarriesGasQualityAndCannotUpgradeStoredLots(GameTestHelper h) {
        var pos = h.absolutePos(new BlockPos(4, 2, 2));
        var pump = place(h, pos, MiPower.GAS_COMPRESSOR.get(), CompressorBlockEntity.class);
        var port = pump.endpoint(pump.facing().getOpposite());
        var pure = new TemperedFluid(MiFluids.NITROGEN.get(), 20, Temperature.ofCelsius(20))
                .withPurity(PurityGrade.HIGH).withPressure(Units.bar(3));
        var cheap = pure.withPurity(PurityGrade.INDUSTRIAL).withPressure(Units.bar(1)).withTemperature(Temperature.ofCelsius(40));
        check(h, pump.writeControl("PRESSURE", 8) && port.receive(pure, false) == 20, "cannot feed compressor");
        h.onEachTick(() -> pump.accept(pump.demand(), 0));
        h.runAfterDelay(20, () -> {
            check(h, pump.outlet().pressure() == Units.bar(8) && pump.outlet().purity() == PurityGrade.HIGH, "pure gas degraded");
            pump.writeControl("PRESSURE", 14);
            port.receive(pure, false);
            port.receive(cheap, false);
            check(h, pump.intake().purity() == PurityGrade.INDUSTRIAL && pump.intake().pressure() == Units.bar(1)
                    && pump.intake().temperature() == Temperature.ofCelsius(30), "compressor inlet upgraded mixed gas");
        });
        h.succeedWhen(() -> check(h, pump.outlet().amount() == 60 && pump.outlet().pressure() == Units.bar(8)
                && pump.outlet().purity() == PurityGrade.INDUSTRIAL, "compressor outlet upgraded mixed gas"));
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 420)
    public static void ammoniaRequiresBothGasesAndKeepsTheCatalyst(GameTestHelper h) {
        var ctrl = new BlockPos(4, 2, 2);
        var be = build(h, "continuous_reactor", ctrl, F, new int[0]);
        var nitrogen = fluidIn(h, ctrl, -1, 0, 0);
        var hydrogen = fluidIn(h, ctrl, 1, 0, 0);
        var catalyst = itemIn(h, ctrl, -1, 0, 1);
        var output = fluidOut(h, ctrl, 1, 0, 1);
        put(h, at(h, ctrl, F, 0, 0, 1), MiBlocks.HEATING_JACKET.get().defaultBlockState());
        power(h, ctrl, MiPower.MV_ENERGY_PORT.get(), 0, 0, 3, 0, 0, 4);
        form(h, be, "continuous reactor");
        var logic = (ProcessMachineLogic) be.logic();
        logic.setQuota(3);
        catalyst.setItem(0, new ItemStack(Items.IRON_INGOT));
        var n2 = new TemperedFluid(MiFluids.NITROGEN.get(), 1000, Temperature.AMBIENT).withPressure(Units.bar(14));
        var h2 = new TemperedFluid(MiFluids.HYDROGEN.get(), 3000, Temperature.AMBIENT);
        replace(nitrogen, n2);
        replace(hydrogen, h2.withPressure(Units.bar(12)));
        h.runAfterDelay(30, () -> {
            check(h, logic.batchesDone() == 0, "unpurified gas accepted");
            replace(hydrogen, h2.withPressure(Units.bar(11)));
            replace(nitrogen, n2.withPurity(PurityGrade.HIGH));
        });
        h.runAfterDelay(60, () -> {
            check(h, logic.batchesDone() == 0, "low feed pressure hidden by other gas");
            replace(hydrogen, h2.withPressure(Units.bar(12)));
        });
        h.runAfterDelay(180, () -> check(h, logic.quota() == 0 && output.tank().isEmpty(), "missing metered charge " + reason(be) + " " + logic.quota() + " " + logic.progress().progress()));
        h.succeedWhen(() -> check(h, output.tank().fluid() == MiFluids.AMMONIA.get() && output.tank().amount() == 1500
                && nitrogen.tank().amount() == 250 && hydrogen.tank().amount() == 750
                && catalyst.count(s -> s.is(Items.IRON_INGOT)) == 1 && logic.batchesDone() == 3, "ammonia balance " + reason(be)));
    }
}
