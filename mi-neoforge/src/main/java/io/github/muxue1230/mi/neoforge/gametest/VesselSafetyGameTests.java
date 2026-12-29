package io.github.muxue1230.mi.neoforge.gametest;

import io.github.muxue1230.mi.api.MiConstants;
import io.github.muxue1230.mi.api.fluid.TemperedFluid;
import io.github.muxue1230.mi.api.fluid.VesselSafety;
import io.github.muxue1230.mi.api.fluid.VesselStrength;
import io.github.muxue1230.mi.api.machine.MachineStatus;
import io.github.muxue1230.mi.api.material.PurityGrade;
import io.github.muxue1230.mi.api.multiblock.StructureState;
import io.github.muxue1230.mi.logistics.MiLogistics;
import io.github.muxue1230.mi.logistics.port.FluidPortBlockEntity;
import io.github.muxue1230.mi.machines.MiBlocks;
import io.github.muxue1230.mi.machines.MiFluids;
import io.github.muxue1230.mi.machines.logic.FluidTankLogic;
import io.github.muxue1230.mi.multiblock.block.ControllerBlockEntity;
import io.github.muxue1230.mi.multiblock.world.StructureWorlds;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

import static io.github.muxue1230.mi.api.fluid.VesselSafety.Action.*;
import static io.github.muxue1230.mi.api.unit.Units.bar;
import static io.github.muxue1230.mi.neoforge.gametest.MultiblockGameTests.build;
import static io.github.muxue1230.mi.neoforge.gametest.MultiblockGameTests.check;
import static io.github.muxue1230.mi.neoforge.gametest.MvpGameTests.TEMPLATE;
import static io.github.muxue1230.mi.neoforge.gametest.ProcessGameTests.*;

@GameTestHolder(MiConstants.MOD_ID)
@PrefixGameTestTemplate(false)
public final class VesselSafetyGameTests {
    private static final BlockPos CTRL = new BlockPos(4, 2, 1);
    private static final Direction F = Direction.NORTH;

    @GameTest(template = TEMPLATE)
    public static void sphereValvePreservesPressureBoundariesAndLocksOnlyOnce(GameTestHelper h) {
        var valve = new VesselSafety.FixedValve(bar(1.6), bar(1.3), 100);
        var safety = new VesselSafety();
        var feed = new TemperedFluid(Fluids.WATER, 1000, 3178, bar(1.3), PurityGrade.HIGH);
        var closed = safety.receive(valve, feed, 0, 1000, false);
        check(h, closed.action() == ACCEPT && closed.retained().equals(feed), "Valve opened at setting");
        var high = feed.withPressure(bar(1.6));
        var preview = safety.receive(valve, high, 701, 1000, true);
        check(h, safety.vented() == 0 && !safety.ruptured(), "Preview changed vessel");
        var actual = safety.receive(valve, high, 701, 1000, false);
        check(h, preview.equals(actual) && actual.action() == RELIEVE && actual.consumed() == 299
                && actual.retained().equals(feed.withAmount(270)) && actual.released() == 29 && safety.vented() == 29,
                "Valve should charge 299, keep 270 and release 29 mB: " + actual);
        check(h, safety.receive(valve, high, 1000, 1000, false).consumed() == 0, "Overfilled the sphere");
        var overload = high.withPressure(bar(1.6) + 1);
        var dry = safety.receive(valve, overload, 971, 1000, true);
        check(h, dry.action() == RUPTURE && !safety.ruptured() && safety.vented() == 29, "Simulated rupture");
        var broken = safety.receive(valve, overload, 971, 1000, false);
        check(h, broken.equals(dry) && broken.consumed() == 0 && broken.released() == 971
                && safety.vented() == 1000 && safety.ruptured(), "Burst must reject intake and release stock");
        var tag = new CompoundTag();
        safety.save(tag);
        var restored = new VesselSafety();
        restored.load(tag);
        var locked = restored.receive(valve, overload, 971, 1000, false);
        check(h, locked.action() == LOCKED && locked.released() == 0 && locked.consumed() == 0
                && restored.vented() == 1000, "Repeated loss while locked");
        check(h, restored.repair() && !restored.repair() && restored.vented() == 1000
                && restored.receive(valve, feed, 0, 1000, false).equals(closed), "Repair must only unlock");
        restored.load(new CompoundTag());
        check(h, !restored.ruptured() && restored.vented() == 0, "Pre-valve save");
        h.succeed();
    }

    @GameTest(template = TEMPLATE)
    public static void tankPressureRatioIsConservativeAndHonorsStrengthProvider(GameTestHelper h) {
        var safety = new VesselSafety();
        var steam = new TemperedFluid(MiFluids.HIGH_PRESSURE_STEAM.get(), 1000, 6732, bar(40), PurityGrade.HIGH);
        var last = safety.receiveTank(null, bar(16), bar(16), true, steam, 999, 1000, false);
        check(h, last.consumed() == 3 && last.released() == 2
                && last.retained().equals(steam.withPressure(bar(16)).withAmount(1)), "Pressure rounding " + last);
        var full = safety.receiveTank(null, bar(16), bar(16), true, steam, 1000, 1000, false);
        check(h, full.consumed() == 1000 && full.retained().isEmpty() && full.released() == 1000, "Full tank");
        var water = new TemperedFluid(Fluids.WATER, 1000, 3000, bar(40), PurityGrade.HIGH);
        var liquid = safety.receiveTank(null, bar(16), bar(10), false, water, 1, 1000, false);
        check(h, liquid.retained().equals(water.withPressure(bar(10)).withAmount(999))
                && liquid.released() == 0 && safety.vented() == 1002, "Liquid pressure relief");
        var huge = safety.receiveTank(null, 2, 2, true, steam.withAmount(Long.MAX_VALUE).withPressure(3),
                0, Long.MAX_VALUE, true);
        check(h, huge.consumed() == Long.MAX_VALUE - 1 && huge.retained().amount() == 6148914691236517204L
                && huge.consumed() - huge.retained().amount() == huge.released(), "Overflow " + huge);
        var saved = VesselStrength.get();
        try {
            VesselStrength.install((ctx, rated) -> bar(40));
            var blocked = safety.receiveTank(null, bar(16), 0, true, steam, 100, 1000, false);
            check(h, blocked.action() == BLOCK && blocked.consumed() == 0 && !safety.ruptured(), "At burst boundary");
            var burst = safety.receiveTank(null, bar(16), 0, true, steam.withPressure(bar(40) + 1), 100, 1000, false);
            check(h, burst.action() == RUPTURE && burst.released() == 100 && burst.consumed() == 0
                    && safety.vented() == 1002, "Strength override or double-counted burst");
        } finally {
            VesselStrength.install(saved);
        }
        var params = new CompoundTag();
        params.putDouble("max_pressure_bar", 0.8);
        var low = new FluidTankLogic(params);
        low.writeControl("RELIEF", 1.1);
        var config = new CompoundTag();
        low.writeConfig(config, h.getLevel().registryAccess());
        check(h, config.getLong("relief_setting") == bar(0.8), "Valve above a sub-bar vessel's rating");
        h.succeed();
    }

    @GameTest(template = TEMPLATE)
    public static void oldTankDamageSurvivesBlockReloadUntilReformed(GameTestHelper h) {
        var level = h.getLevel();
        var world = StructureWorlds.get(level);
        var be = build(h, "fluid_tank", CTRL, F, new int[]{1});
        place(h, at(h, CTRL, F, -1, 0, 0), MiLogistics.FLUID_INPUT_PORT.get(), FluidPortBlockEntity.class);
        place(h, at(h, CTRL, F, 1, 0, 0), MiLogistics.FLUID_OUTPUT_PORT.get(), FluidPortBlockEntity.class);
        check(h, be.tryForm(null, true), "Tank formation");
        var tag = new CompoundTag();
        tag.putBoolean("ruptured", true);
        tag.putLong("vented", 123);
        be.logic().load(tag, level.registryAccess());
        be.context().fault(FluidTankLogic.RUPTURED);
        var saved = be.saveWithFullMetadata(level.registryAccess());
        var pos = be.getBlockPos();
        var state = level.getBlockState(pos);
        level.removeBlockEntity(pos);
        var restored = (ControllerBlockEntity) BlockEntity.loadStatic(pos, state, saved, level.registryAccess());
        level.setBlockEntity(restored);
        // NBT already contains FORMED before the end-of-tick activation has rebuilt the runtime.
        h.startSequence().thenWaitUntil(() -> h.assertTrue(restored.instance() != null
                        && restored.state() == StructureState.FORMED && restored.logic() instanceof FluidTankLogic, "Resume tank"))
                .thenExecute(() -> {
                    var tank = (FluidTankLogic) restored.logic();
                    check(h, tank.ruptured() && tank.vented() == 123 && restored.machine().status() == MachineStatus.FAULT,
                            "Reload repaired the tank or reset valve history");
                    var config = new CompoundTag();
                    tank.writeConfig(config, level.registryAccess());
                    check(h, !config.contains("ruptured") && !config.contains("vented"), "Copied damage or history");
                    restored.invalidate(world, restored.instance(), List.of());
                    check(h, restored.tryForm(null, true) && !tank.ruptured() && tank.vented() == 123
                            && restored.machine().status() != MachineStatus.FAULT, "Reforming must repair and preserve totals");
                }).thenSucceed();
    }

    @GameTest(template = TEMPLATE)
    public static void fifthLayerCannotDisappearThroughOpenValve(GameTestHelper h) {
        var be = build(h, "fluid_tank", CTRL, F, new int[]{1});
        var in = place(h, at(h, CTRL, F, -1, 0, 0), MiLogistics.FLUID_INPUT_PORT.get(), FluidPortBlockEntity.class);
        place(h, at(h, CTRL, F, 1, 0, 0), MiLogistics.FLUID_OUTPUT_PORT.get(), FluidPortBlockEntity.class);
        put(h, at(h, CTRL, F, 0, -1, 0), MiBlocks.SAFETY_VALVE.get().defaultBlockState());
        check(h, be.tryForm(null, true), "Tank formation");
        var tank = (FluidTankLogic) be.logic();
        for (var fluid : List.of(Fluids.WATER, Fluids.LAVA, MiFluids.LOW_PRESSURE_STEAM.get(), MiFluids.BRINE.get()))
            check(h, tank.fill(new TemperedFluid(fluid, 100, 3000), false) == 100, "Layer fill");
        var feed = new TemperedFluid(MiFluids.HIGH_PRESSURE_STEAM.get(), 1000, 6732, bar(40), PurityGrade.HIGH);
        in.tank().fill(feed, false);
        tank.tick(be.context(), 5);
        check(h, in.tank().content().equals(feed) && tank.vented() == 0, "Fifth layer was consumed");
        h.succeed();
    }
}
