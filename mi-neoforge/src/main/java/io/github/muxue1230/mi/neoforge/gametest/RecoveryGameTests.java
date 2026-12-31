package io.github.muxue1230.mi.neoforge.gametest;

import io.github.muxue1230.mi.api.MiConstants;
import io.github.muxue1230.mi.api.fluid.TemperedFluid;
import io.github.muxue1230.mi.api.machine.WearView;
import io.github.muxue1230.mi.api.material.PurityGrade;
import io.github.muxue1230.mi.api.unit.Temperature;
import io.github.muxue1230.mi.core.registry.MiDataComponents;
import io.github.muxue1230.mi.logistics.MiLogistics;
import io.github.muxue1230.mi.logistics.port.FluidPortBlockEntity;
import io.github.muxue1230.mi.logistics.port.ItemPortBlockEntity;
import io.github.muxue1230.mi.machines.MiBlocks;
import io.github.muxue1230.mi.machines.MiFluids;
import io.github.muxue1230.mi.machines.MiItems;
import io.github.muxue1230.mi.machines.MiPower;
import io.github.muxue1230.mi.machines.env.MiEnvironment;
import io.github.muxue1230.mi.machines.power.EnergyPortBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import static io.github.muxue1230.mi.neoforge.gametest.MultiblockGameTests.build;
import static io.github.muxue1230.mi.neoforge.gametest.MultiblockGameTests.check;
import static io.github.muxue1230.mi.neoforge.gametest.MvpGameTests.*;
import static io.github.muxue1230.mi.neoforge.gametest.ProcessGameTests.at;
import static io.github.muxue1230.mi.neoforge.gametest.ProcessGameTests.place;
import static io.github.muxue1230.mi.neoforge.gametest.ProcessGameTests.put;

@GameTestHolder(MiConstants.MOD_ID)
@PrefixGameTestTemplate(false)
public final class RecoveryGameTests {
    private static void supply(GameTestHelper h, int x, int y, int z) {
        var p = place(h, h.absolutePos(new BlockPos(x, y, z)), MiPower.MV_ENERGY_PORT.get(), EnergyPortBlockEntity.class);
        h.onEachTick(() -> p.accept(p.demand(), 0));
    }

    /** No transfer code in the fixture. Every intermediate must cross a pair of adjacent ports. */
    @GameTest(template = TEMPLATE, timeoutTicks = 1850)
    public static void zincFromDustViaPressColumnCrystalsAndElectrolysis(GameTestHelper h) {
        var r = new BlockPos(1, 2, 0);
        var leach = build(h, "chemical_reactor", r, F, new int[0]);
        var dust = itemIn(h, r, 1, 0, 0);
        var acid = fluidIn(h, r, -1, 0, 0);
        var water = fluidIn(h, r, 1, 1, 1);
        fluidOut(h, r, 0, 0, 2);
        put(h, at(h, r, F, 0, 0, 1), MiBlocks.AGITATOR.get().defaultBlockState());
        supply(h, 2, 3, 1);
        form(h, leach, "dust leach");

        var p = new BlockPos(2, 2, 3);
        var press = build(h, "filter_press", p, F, new int[0]);
        fluidIn(h, p, 1, 0, 0);
        fluidOut(h, p, 0, 0, 2);
        var slag = place(h, at(h, p, F, -2, 0, 0), MiLogistics.ITEM_BYPRODUCT_PORT.get(), ItemPortBlockEntity.class);
        supply(h, 0, 2, 3);
        form(h, press, "filter press");

        var c = new BlockPos(1, 2, 6);
        var column = build(h, "solvent_extractor", c, F, new int[0]);
        fluidIn(h, c, -1, 0, 0);
        var reagent = fluidIn(h, c, 1, 0, 0);
        var recycle = place(h, at(h, c, F, 1, 0, 1), MiLogistics.FLUID_BYPRODUCT_PORT.get(), FluidPortBlockEntity.class);
        fluidOut(h, c, -1, 0, 1);
        var sludge = itemOut(h, c, 0, 0, 2);
        supply(h, 1, 5, 6);
        form(h, column, "extraction column");

        var x = new BlockPos(6, 2, 7);
        var cooler = build(h, "crystallizer", x, Direction.EAST, new int[0]);
        place(h, h.absolutePos(new BlockPos(3, 2, 7)), MiLogistics.FLUID_INPUT_PORT.get(), FluidPortBlockEntity.class);
        var cold = place(h, h.absolutePos(new BlockPos(6, 2, 8)), MiLogistics.FLUID_INPUT_PORT.get(), FluidPortBlockEntity.class);
        var warm = place(h, h.absolutePos(new BlockPos(6, 2, 6)), MiLogistics.FLUID_BYPRODUCT_PORT.get(), FluidPortBlockEntity.class);
        place(h, h.absolutePos(new BlockPos(5, 2, 6)), MiLogistics.ITEM_OUTPUT_PORT.get(), ItemPortBlockEntity.class);
        supply(h, 5, 2, 8);
        form(h, cooler, "crystallizer");

        var e = new BlockPos(5, 2, 3);
        var cells = build(h, "electrolysis_plant", e, Direction.WEST, new int[]{1});
        place(h, h.absolutePos(new BlockPos(5, 2, 5)), MiLogistics.ITEM_INPUT_PORT.get(), ItemPortBlockEntity.class);
        var zinc = place(h, h.absolutePos(new BlockPos(5, 2, 4)), MiLogistics.ITEM_OUTPUT_PORT.get(), ItemPortBlockEntity.class);
        var bath = place(h, h.absolutePos(new BlockPos(5, 2, 2)), MiLogistics.FLUID_INPUT_PORT.get(), FluidPortBlockEntity.class);
        supply(h, 5, 2, 1);
        form(h, cells, "electrowinning");

        dust.setItem(0, new ItemStack(MiItems.EAF_DUST.get(), 8));
        acid.tank().fill(new TemperedFluid(MiFluids.SULFURIC_ACID.get(), 500, Temperature.AMBIENT), false);
        water.tank().fill(new TemperedFluid(Fluids.WATER, 500, Temperature.AMBIENT), false);
        reagent.tank().fill(new TemperedFluid(MiFluids.FLOTATION_REAGENT.get(), 100, Temperature.AMBIENT), false);
        cold.tank().fill(new TemperedFluid(MiFluids.BRINE.get(), 500, Temperature.ofCelsius(0)), false);
        bath.tank().fill(new TemperedFluid(Fluids.WATER, 500, Temperature.AMBIENT), false);
        h.runAfterDelay(1800, () -> {
            check(h, false, "Dust chain stuck. Feed " + dust.getItem(0) + "/" + acid.tank().amount() + "/" + water.tank().amount()
                    + ", press " + slag.getItem(0) + ", column " + recycle.tank().amount() + "/" + sludge.getItem(0)
                    + ", brine " + cold.tank().amount() + "/" + warm.tank().amount()
                    + ", output " + bath.tank().amount() + "/" + zinc.getItem(0)
                    + ", starts " + java.util.stream.Stream.of(leach, press, column, cooler, cells)
                    .map(b -> ((io.github.muxue1230.mi.machines.logic.ProcessMachineLogic) b.logic()).batchesDone()).toList());
        });
        h.succeedWhen(() -> {
            check(h, zinc.count(s -> s.is(io.github.muxue1230.mi.process.OutputUnification.targetOf(part("zinc", "ingot"))) && s.get(MiDataComponents.PURITY.get()) == PurityGrade.HIGH) == 5,
                    "no zinc: " + reason(leach) + " " + reason(press) + " " + reason(column) + " " + reason(cooler) + " " + reason(cells));
            check(h, dust.isEmpty() && acid.tank().isEmpty() && water.tank().isEmpty() && bath.tank().isEmpty()
                    && reagent.tank().isEmpty() && cold.tank().isEmpty(), "unused raw inputs");
            check(h, slag.count(s -> s.is(MiItems.SLAG.get())) == 2 && sludge.count(s -> s.is(MiEnvironment.SLUDGE.get())) == 1
                    && recycle.tank().fluid() == MiFluids.SULFURIC_ACID.get() && recycle.tank().amount() == 200
                    && warm.tank().fluid() == MiFluids.BRINE.get() && warm.tank().amount() == 500
                    && warm.tank().temperature() == Temperature.ofCelsius(25), "lost slag, sludge, acid or brine");
        });
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 240)
    public static void wetGasSplitsOnlyWithColdWaterAndDryOutlets(GameTestHelper h) {
        var c = new BlockPos(4, 2, 2);
        var be = build(h, "gas_liquid_separator", c, F, new int[0]);
        var gas = fluidIn(h, c, 1, 0, 0);
        var cold = fluidIn(h, c, -1, 0, 0);
        var outs = java.util.List.of(fluidOut(h, c, 1, 0, 1), fluidOut(h, c, -1, 0, 1));
        var hot = place(h, at(h, c, F, 0, 1, 2), MiLogistics.FLUID_BYPRODUCT_PORT.get(), FluidPortBlockEntity.class);
        power(h, c, MiPower.MV_ENERGY_PORT.get(), 0, 0, 2, 0, 0, 3);
        form(h, be, "separator");
        var supply = new TemperedFluid(Fluids.WATER, 500, Temperature.ofCelsius(25));
        gas.tank().fill(new TemperedFluid(MiFluids.REFINERY_GAS.get(), 1000, Temperature.ofCelsius(60))
                .withPressure(io.github.muxue1230.mi.api.unit.Units.bar(4)), false);
        cold.tank().fill(supply.withTemperature(Temperature.ofCelsius(26)), false);
        h.runAfterDelay(40, () -> {
            check(h, gas.tank().amount() == 1000, "consumed gas above the coolant limit");
            cold.tank().drain(null, 500, false);
            long n = cold.fillExternal(supply, false);
            if (n < 500) cold.tank().fill(supply.withAmount(500 - n), false);
        });
        h.succeedWhen(() -> check(h, gas.tank().isEmpty() && cold.tank().isEmpty()
                && fluidAmount(outs, MiFluids.FUEL_GAS.get()) == 750 && fluidAmount(outs, MiFluids.NAPHTHA.get()) == 25
                && hot.tank().fluid() == Fluids.WATER && hot.tank().amount() == 500
                && hot.tank().temperature() == Temperature.ofCelsius(45), "wet gas balance " + reason(be)));
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 1030)
    public static void dualFeedSurvivesBlockedOutputAndReload(GameTestHelper h) {
        var c = new BlockPos(4, 2, 1);
        var machine = build(h, "machining_center", c, F, new int[0]);
        var in = itemIn(h, c, -2, 0, 0);
        var out = itemOut(h, c, -1, 0, 0);
        var coolant = fluidIn(h, c, 1, 0, 0);
        var oil = fluidIn(h, c, 1, 0, 4);
        power(h, c, MiPower.LV_ENERGY_PORT.get(), 2, 0, 0, 2, 0, -1);
        put(h, at(h, c, F, -1, 0, 1), MiBlocks.MILLING_MACHINE.get().defaultBlockState());
        form(h, machine, "dual feed");
        var fallback = io.github.muxue1230.mi.machines.logic.FacilityStorage.of(h.getLevel(), machine.getBlockPos()).itemOut();
        for (var target : java.util.List.of(out, fallback))
            for (int i = 0; i < target.getContainerSize(); i++) target.setItem(i, new ItemStack(Items.COBBLESTONE, 64));
        coolant.tank().fill(new TemperedFluid(MiFluids.CUTTING_FLUID.get(), 250, Temperature.AMBIENT), false);
        oil.tank().fill(new TemperedFluid(MiFluids.LUBRICATING_OIL.get(), 50, Temperature.AMBIENT), false);
        in.setItem(0, new ItemStack(part("steel", "plate"), 4));
        var logic = machine.logic();
        h.runAfterDelay(200, () -> {
            check(h, coolant.tank().amount() == 200 && oil.tank().amount() == 40, "unexpected remainder during outlet jam " + coolant.tank().amount() + "/" + oil.tank().amount());
            var t = new CompoundTag();
            logic.save(t, h.getLevel().registryAccess());
            logic.load(t, h.getLevel().registryAccess());
        });
        h.runAfterDelay(240, out::clearContent);
        h.runAfterDelay(610, () -> {
            var t = new CompoundTag();
            logic.save(t, h.getLevel().registryAccess());
            check(h, t.getDouble("wear_carry") == .75, "three pieces must carry 0.75 wear across reload " + t.getDouble("wear_carry"));
            logic.load(t, h.getLevel().registryAccess());
        });
        h.succeedWhen(() -> {
            check(h, out.count(s -> s.is(part("steel", "gear"))) == 8, "lost machined parts " + reason(machine));
            check(h, coolant.tank().amount() == 50 && oil.tank().amount() == 10, "wrong dosage");
            check(h, ((WearView.Provider) logic).wearParts().getFirst().damage() == 1, "wrong dual-feed wear");
        });
    }
}
