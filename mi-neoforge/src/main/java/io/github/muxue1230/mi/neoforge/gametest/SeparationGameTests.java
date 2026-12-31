package io.github.muxue1230.mi.neoforge.gametest;

import com.mojang.authlib.GameProfile;
import io.github.muxue1230.mi.api.MiConstants;
import io.github.muxue1230.mi.api.fluid.TemperedFluid;
import io.github.muxue1230.mi.api.unit.Temperature;
import io.github.muxue1230.mi.logistics.MiLogistics;
import io.github.muxue1230.mi.logistics.port.FluidPortBlockEntity;
import io.github.muxue1230.mi.machines.MiFluids;
import io.github.muxue1230.mi.machines.control.plc.PlcBlock.PlcBlockEntity;
import io.github.muxue1230.mi.machines.gui.FacilityMenu;
import io.github.muxue1230.mi.machines.gui.FacilitySync;
import io.github.muxue1230.mi.machines.logic.ProcessInspection;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.UUID;

import static io.github.muxue1230.mi.neoforge.gametest.MultiblockGameTests.build;
import static io.github.muxue1230.mi.neoforge.gametest.MultiblockGameTests.check;
import static io.github.muxue1230.mi.neoforge.gametest.MvpGameTests.*;
import static io.github.muxue1230.mi.neoforge.gametest.ProcessGameTests.at;
import static io.github.muxue1230.mi.neoforge.gametest.ProcessGameTests.place;

@GameTestHolder(MiConstants.MOD_ID)
@PrefixGameTestTemplate(false)
public final class SeparationGameTests {
    @GameTest(template = TEMPLATE, timeoutTicks = 680)
    public static void aShortTowerPaysForRefluxAcrossReload(GameTestHelper h) {
        var outs = new ArrayList<FluidPortBlockEntity>();
        var be = petro(h, new BlockPos(4, 2, 0), 3, 1000, 0, outs);
        var logic = petroLogic(be);
        logic.setTemperatures(370, 20);
        var player = FakePlayerFactory.get(h.getLevel(), new GameProfile(UUID.randomUUID(), "[MI Tower]"));
        player.setPos(Vec3.atCenterOf(be.getBlockPos()));
        var menu = new FacilityMenu(1, player.getInventory(), be.getBlockPos(), be, FacilityMenu.layoutOf(be));
        player.containerMenu = menu;
        try {
            check(h, !menu.clickMenuButton(player, FacilityMenu.MORE), "adjustment outside of inspection");
            check(h, menu.clickMenuButton(player, FacilityMenu.INSPECT) && menu.clickMenuButton(player, FacilityMenu.MORE)
                    && logic.reflux() == 10, "manual reflux button");
            player.setPos(Vec3.atCenterOf(be.getBlockPos().above(12)));
            check(h, !menu.clickMenuButton(player, FacilityMenu.MORE) && logic.reflux() == 10, "remote change");
        } finally { player.containerMenu = player.inventoryMenu; }
        logic.writeControl("REFLUX", 100);
        var view = FacilitySync.inspect(be, new ProcessInspection());
        check(h, view.getInt("stages") == 5 && view.getDouble("value") == 100, "effective trays");
        h.runAfterDelay(60, () -> {
            var save = new CompoundTag();
            var regs = h.getLevel().registryAccess();
            logic.writeControl("REFLUX", 0);
            logic.save(save, regs);
            logic.load(save, regs);
            var config = new CompoundTag();
            logic.writeConfig(config, regs);
            check(h, logic.reflux() == 0 && logic.activeReflux() == 100 && !config.contains("batch_reflux")
                    && PlcBlockEntity.readDevice(be, "REBOILER_POWER") > 0, "in-flight reflux was changed or free");
        });
        h.runAfterDelay(300, () -> check(h, outs.stream().allMatch(o -> o.tank().isEmpty())
                && logic.tank(MiFluids.NAPHTHA.get()) == 0, "reflux finished at straight-through speed"));
        h.succeedWhen(() -> {
            long naphtha = logic.tank(MiFluids.NAPHTHA.get());
            long tail = fluidAmount(outs, MiFluids.HEAVY_OIL.get());
            check(h, h.getTick() >= 390 && naphtha == 300 && tail == 150 && fluidAmount(outs, MiFluids.DIESEL.get()) == 250
                    && fluidAmount(outs, MiFluids.FUEL_OIL.get()) == 200 && logic.activeReflux() == 0,
                    "full crude cut, naphtha " + naphtha + ", heavy " + tail + ", status " + reason(be));
        });
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 540)
    public static void refineryOverflowWaitsForTheDedicatedGasOutlet(GameTestHelper h) {
        var ctrl = new BlockPos(4, 2, 0);
        var be = build(h, "petrochemical_plant", ctrl, F, new int[]{4});
        itemIn(h, ctrl, -1, 0, 0).setItem(0, new ItemStack(Items.COAL, 24));
        var oil = fluidIn(h, ctrl, 1, 0, 0);
        oil.tank().fill(new TemperedFluid(MiFluids.CRUDE_OIL.get(), 1000, Temperature.ofCelsius(25)), false);
        var gas = place(h, at(h, ctrl, F, 0, 1, 0), MiLogistics.FLUID_BYPRODUCT_PORT.get(), FluidPortBlockEntity.class);
        var outs = new ArrayList<FluidPortBlockEntity>();
        for (int i = 0; i < 4; i++) outs.add(fluidOut(h, ctrl, 1, 0, 3 + i));
        form(h, be, "reflux");
        gas.tank().fill(new TemperedFluid(Fluids.WATER, 1, Temperature.AMBIENT), false);
        var logic = petroLogic(be);
        // Fill the internal fuel drum, turn the burner off and start hot to isolate overflow routing.
        var regs = h.getLevel().registryAccess();
        var state = new CompoundTag();
        logic.save(state, regs);
        state.getCompound("tanks").putLong("mi:refinery_gas", 4000);
        logic.load(state, regs);
        logic.writeControl("TOWER_HEAT", 0);
        logic.writeControl("REFLUX", 50);
        logic.setTemperatures(420, 20);
        h.runAfterDelay(335, () -> {
            check(h, oil.tank().isEmpty() && outs.stream().allMatch(o -> o.tank().isEmpty())
                    && logic.tank(MiFluids.NAPHTHA.get()) == 0, "blocked gas outlet allowed a partial flush");
            gas.tank().drain(null, 1, false);
        });
        h.succeedWhen(() -> check(h, gas.tank().fluid() == MiFluids.REFINERY_GAS.get() && gas.tank().amount() == 100
                && logic.tank(MiFluids.NAPHTHA.get()) == 300 && fluidAmount(outs, MiFluids.HEAVY_OIL.get()) == 150
                && fluidAmount(outs, MiFluids.REFINERY_GAS.get()) == 0, "wrong outlet or double output, " + reason(be)));
    }
}
