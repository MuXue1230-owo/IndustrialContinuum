package io.github.muxue1230.mi.neoforge.gametest;

import io.github.muxue1230.mi.api.MiConstants;
import io.github.muxue1230.mi.api.fluid.TemperedFluid;
import io.github.muxue1230.mi.api.material.PurityGrade;
import io.github.muxue1230.mi.api.unit.Temperature;
import io.github.muxue1230.mi.api.unit.Units;
import io.github.muxue1230.mi.core.registry.MiDataComponents;
import io.github.muxue1230.mi.logistics.MiLogistics;
import io.github.muxue1230.mi.logistics.port.FluidPortBlockEntity;
import io.github.muxue1230.mi.machines.MiBlocks;
import io.github.muxue1230.mi.machines.MiFluids;
import io.github.muxue1230.mi.machines.MiItems;
import io.github.muxue1230.mi.machines.MiPower;
import io.github.muxue1230.mi.machines.logic.ProcessMachineLogic;
import io.github.muxue1230.mi.machines.power.EnergyPortBlockEntity;
import io.github.muxue1230.mi.machines.research.Prototype.Subject;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestGenerator;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestFunction;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.material.Fluid;
import net.neoforged.neoforge.gametest.GameTestHolder;

import java.util.ArrayList;
import java.util.List;

import static io.github.muxue1230.mi.machines.research.Prototype.Subject.*;
import static io.github.muxue1230.mi.neoforge.gametest.MultiblockGameTests.build;
import static io.github.muxue1230.mi.neoforge.gametest.MultiblockGameTests.check;
import static io.github.muxue1230.mi.neoforge.gametest.MvpGameTests.*;
import static io.github.muxue1230.mi.neoforge.gametest.ProcessGameTests.at;
import static io.github.muxue1230.mi.neoforge.gametest.ProcessGameTests.place;
import static io.github.muxue1230.mi.neoforge.gametest.ProcessGameTests.put;
import static io.github.muxue1230.mi.neoforge.gametest.ResearchGameTests.dossier;

/** Actual multiblocks in automatic mode. Expected bills are independent of the recipe files. */
@GameTestHolder(MiConstants.MOD_ID)
public final class PilotPlantGameTests {
    private record Run(Subject subject, String plant, String product, int count, int standard, int eco, int fast) {}

    @GameTestGenerator
    public static List<TestFunction> production() {
        var tests = new ArrayList<TestFunction>();
        for (var run : List.of(new Run(LINING, "electric_arc_furnace", "thermal_barrier_bricks", 4, 320, 380, 200),
                new Run(ROTOR, "precision_casting", "precision_turbine_rotor", 1, 480, 540, 300),
                new Run(BOILER, "forge_press", "supercritical_coil", 2, 360, 420, 240),
                new Run(CASCADE, "precision_casting", "cascade_heat_pump", 1, 360, 420, 240),
                new Run(PURIFIER, "air_separation_unit", "", 0, 160, 180, 100),
                new Run(INSERT, "electric_arc_furnace", "diamond_edge_tool", 2, 360, 420, 220),
                new Run(OVERLAY, "wafer_fab", "integrated_circuit", 6, 600, 680, 380),
                new Run(TAPE, "electric_arc_furnace", "hts_cable", 4, 480, 540, 300))) {
            for (String mode : List.of("", "_pilot", "_eco", "_fast")) {
                tests.add(new TestFunction(IndustrialGameTests.BATCH, "pilotplant." + run.subject.id + mode,
                        MiConstants.MOD_ID + ":" + TEMPLATE, 900, 0, true, h -> produce(h, run, mode)));
            }
        }
        return tests;
    }

    private static ItemStack part(String id, int count) {
        return new ItemStack(BuiltInRegistries.ITEM.get(MiConstants.id(id)), count);
    }

    private static TemperedFluid electronics(Fluid fluid, long amount) {
        return new TemperedFluid(fluid, amount, Temperature.AMBIENT, Units.bar(5), PurityGrade.ELECTRONIC);
    }

    private static void produce(GameTestHelper h, Run run, String mode) {
        boolean eco = mode.equals("_eco"), pilot = mode.equals("_pilot");
        var s = run.subject;
        String topic = s.id + (pilot ? "" : mode);
        var p = new BlockPos(4, 2, 1);
        if (s == BOILER) put(h, at(h, p, F, 0, -2, 1), Blocks.STONE.defaultBlockState());
        var be = build(h, run.plant, p, F, s == OVERLAY ? new int[]{4} : new int[0]);
        boolean wide = s == OVERLAY || run.plant.equals("electric_arc_furnace");
        var in = itemIn(h, p, wide ? -2 : -1, s == PURIFIER ? 2 : 0, s == PURIFIER ? 1 : 0);
        var out = itemOut(h, p, wide ? -1 : 1, s == PURIFIER ? 2 : 0, s == PURIFIER ? 1 : 0);
        var inputs = new ArrayList<FluidPortBlockEntity>();
        var outlets = new ArrayList<FluidPortBlockEntity>();
        if (s == BOILER) {
            put(h, at(h, p, F, 0, 0, 2), MiPower.SHAFT_PORT.get().defaultBlockState());
            put(h, at(h, p, F, 0, 0, 3), MiPower.CREATIVE_MOTOR.get().defaultBlockState());
        } else {
            BlockPos source = wide ? at(h, p, F, 2, 0, 0) : at(h, p, F, 0, s == PURIFIER ? 0 : 1, 2);
            var supply = place(h, source, MiPower.HV_ENERGY_PORT.get(), EnergyPortBlockEntity.class);
            h.onEachTick(() -> supply.accept(supply.demand(), 0));
        }
        switch (s) {
            case LINING -> {
                in.setItem(0, part("refractory_bricks", 4));
                in.setItem(1, part("alumina", eco ? 1 : 2));
                in.setItem(2, part("ceramic_shell", 1));
            }
            case ROTOR, CASCADE -> {
                in.setItem(0, part(s == ROTOR ? "turbine_rotor" : "industrial_heat_pump", 1));
                in.setItem(1, part(s == ROTOR ? "ceramic_shell" : "cooling_coil", s == ROTOR || eco ? 1 : 2));
                if (s == CASCADE) in.setItem(2, part("control_board", 1));
                inputs.add(fluidIn(h, p, 0, 0, 2));
                inputs.getFirst().tank().fill(new TemperedFluid(molten("superalloy"), s == CASCADE ? 144 : eco ? 288 : 432,
                        Temperature.ofCelsius(1450)), false);
            }
            case BOILER -> {
                in.setItem(0, part("high_pressure_pipe", 4));
                in.setItem(1, part("alloy_steel_plate", 2));
                in.setItem(2, part("superalloy_ingot", eco ? 1 : 2));
            }
            case INSERT, TAPE -> {
                if (s == INSERT) {
                    in.setItem(0, part("carbide_tool", 2));
                    in.setItem(1, part("industrial_diamond", eco ? 1 : 2));
                } else {
                    in.setItem(0, part("superconducting_wire", eco ? 3 : 4));
                    in.setItem(1, part("copper_wire", 4));
                    in.setItem(2, part("alumina", 2));
                }
                inputs.add(fluidIn(h, p, 1, 0, 0));
                inputs.getFirst().tank().fill(s == INSERT ? electronics(MiFluids.OXYGEN.get(), 200)
                        : electronics(MiFluids.ARGON.get(), 20), false);
            }
            case OVERLAY -> {
                for (int i = 0; i < 4; i++) put(h, at(h, p, F, 0, 1, 2 + i), MiBlocks.HEPA_FILTER.get().defaultBlockState());
                in.setItem(0, part("silicon_wafer", 1));
                in.setItem(1, new ItemStack(Items.COPPER_INGOT));
                in.setItem(2, part("gold_bonding_wire", 1));
                for (int i = 0; i < 2; i++) in.getItem(i).set(MiDataComponents.PURITY.get(), PurityGrade.ELECTRONIC);
                inputs.add(fluidIn(h, p, 1, 0, 0));
                inputs.add(fluidIn(h, p, 1, 1, 0));
                inputs.get(0).tank().fill(electronics(MiFluids.NITROGEN.get(), 500), false);
                inputs.get(1).tank().fill(new TemperedFluid(MiFluids.PHOTORESIST.get(), eco ? 30 : 50, Temperature.AMBIENT), false);
            }
            case PURIFIER -> {
                in.setItem(0, part("alumina", eco ? 1 : 2));
                inputs.add(fluidIn(h, p, -1, 0, 0));
                inputs.add(fluidIn(h, p, 1, 0, 0));
                inputs.get(0).tank().fill(new TemperedFluid(MiFluids.COMPRESSED_AIR.get(), 2000,
                        Temperature.AMBIENT).withPressure(Units.bar(10)), false);
                inputs.get(1).tank().fill(new TemperedFluid(MiFluids.BRINE.get(), 500, Temperature.ofCelsius(-10)), false);
                outlets.add(fluidOut(h, p, -1, 0, 1));
                outlets.add(fluidOut(h, p, 1, 0, 1));
                outlets.add(fluidOut(h, p, 0, 2, 0));
                outlets.add(place(h, at(h, p, F, 0, 2, 2), MiLogistics.FLUID_BYPRODUCT_PORT.get(), FluidPortBlockEntity.class));
            }
            default -> throw new AssertionError(s);
        }
        if (pilot) in.setItem(3, new ItemStack(MiItems.PILOT_BLANK.get()));
        in.setItem(4, dossier(topic));
        form(h, be, run.plant);
        var logic = (ProcessMachineLogic) be.logic();
        long start = h.getLevel().getGameTime();
        h.succeedWhen(() -> {
            long elapsed = h.getLevel().getGameTime() - start;
            String state = topic + " " + mode + " " + reason(be) + " " + out.getItem(0) + " t=" + elapsed;
            if (pilot) {
                check(h, out.getItem(0).is(MiItems.PILOT_COUPON.get())
                        && MiConstants.id(s.id).equals(out.getItem(0).get(MiDataComponents.RESEARCH_TOPIC.get()))
                        && out.count(t -> !t.isEmpty()) == 1 && MiDataComponents.workmanship(out.getItem(0)) > 0, state);
            } else if (s == PURIFIER) {
                check(h, fluidAmount(outlets, MiFluids.NITROGEN.get()) == 1560
                        && fluidAmount(outlets, MiFluids.OXYGEN.get()) == 420
                        && fluidAmount(outlets, MiFluids.ARGON.get()) == 20 && out.isEmpty()
                        && outlets.subList(0, 3).stream().allMatch(o -> o.tank().content().purity() == PurityGrade.ELECTRONIC), state);
            } else {
                var product = part(run.product, 1).getItem();
                check(h, out.count(t -> t.is(product)) == run.count, state);
            }
            if (s == PURIFIER) check(h, fluidAmount(outlets, MiFluids.BRINE.get()) == 500, state);
            check(h, in.count(t -> !t.isEmpty()) == 1 && ItemStack.matches(in.getItem(4), dossier(topic))
                    && inputs.stream().allMatch(t -> t.tank().isEmpty()) && logic.batchesDone() == 1, state);
            int ticks = eco ? run.eco : mode.equals("_fast") ? run.fast : run.standard;
            // Creative motor runs at 120 rpm. Forge recipes specify the duration at 60 rpm.
            int expected = s == BOILER ? ticks / 2 : ticks;
            check(h, elapsed >= expected - 10 && elapsed <= expected + 40, state);
            System.out.println("[mi-pilot] " + s.id + mode + " elapsed=" + elapsed + " nominal=" + ticks);
        });
    }
}
