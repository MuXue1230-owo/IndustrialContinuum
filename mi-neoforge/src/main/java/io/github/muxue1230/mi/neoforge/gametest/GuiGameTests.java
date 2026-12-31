package io.github.muxue1230.mi.neoforge.gametest;

import io.github.muxue1230.mi.api.MiConstants;
import io.github.muxue1230.mi.api.fluid.TemperedFluid;
import io.github.muxue1230.mi.api.machine.MachineStatus;
import io.github.muxue1230.mi.api.unit.Temperature;
import io.github.muxue1230.mi.core.gui.GuiDevice;
import io.github.muxue1230.mi.core.gui.GuiWriter;
import io.github.muxue1230.mi.logistics.port.FluidPortBlockEntity;
import io.github.muxue1230.mi.logistics.port.ItemPortBlockEntity;
import io.github.muxue1230.mi.machines.MiFluids;
import io.github.muxue1230.mi.machines.MiItems;
import io.github.muxue1230.mi.machines.MiPower;
import io.github.muxue1230.mi.machines.gui.DeviceMenu;
import io.github.muxue1230.mi.machines.gui.FacilityMenu;
import io.github.muxue1230.mi.machines.gui.FacilitySync;
import io.github.muxue1230.mi.multiblock.block.ControllerBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import static io.github.muxue1230.mi.neoforge.gametest.MultiblockGameTests.build;
import static io.github.muxue1230.mi.neoforge.gametest.MultiblockGameTests.check;
import static io.github.muxue1230.mi.neoforge.gametest.MvpGameTests.F;
import static io.github.muxue1230.mi.neoforge.gametest.MvpGameTests.fluidIn;
import static io.github.muxue1230.mi.neoforge.gametest.MvpGameTests.form;
import static io.github.muxue1230.mi.neoforge.gametest.MvpGameTests.itemIn;
import static io.github.muxue1230.mi.neoforge.gametest.MvpGameTests.itemOut;
import static io.github.muxue1230.mi.neoforge.gametest.MvpGameTests.power;

/** 界面的服务端部分：槽位对应端口库存、Shift 点击、开关按钮、同步数据。 */
@GameTestHolder(MiConstants.MOD_ID)
@PrefixGameTestTemplate(false)
public final class GuiGameTests {
    private GuiGameTests() {}

    @GameTest(template = MvpGameTests.TEMPLATE, timeoutTicks = 80)
    public static void meterTracesIsolatedBranchesAndClosedValve(GameTestHelper h) {
        var level = h.getLevel();
        var at = h.absolutePos(new BlockPos(3, 2, 2));
        var valve = at.north();
        level.setBlock(at, io.github.muxue1230.mi.logistics.MiLogistics.STEEL_FLUID_PIPE.get().defaultBlockState(), 3);
        level.setBlock(valve, io.github.muxue1230.mi.logistics.MiLogistics.VALVE.get().defaultBlockState(), 3);
        var v = (io.github.muxue1230.mi.logistics.pipe.ValveBlock.ValveBlockEntity) level.getBlockEntity(valve);
        v.setOpening(0);
        var data = io.github.muxue1230.mi.machines.gui.InstrumentMenu.read(level, at);
        check(h, data.getString("state").equals("closed") && data.getLong("pin") == valve.asLong(), "Valve location " + data);
        check(h, v.buffer().isEmpty() && v.opening() == 0, "A probe changed the valve");
        v.setOpening(100);
        level.setBlock(valve.above(), net.minecraft.world.level.block.Blocks.REDSTONE_BLOCK.defaultBlockState(), 3);
        check(h, io.github.muxue1230.mi.machines.gui.InstrumentMenu.read(level, valve).getString("state").equals("interlock"),
                "Redstone closure mistaken for a manual closure");
        var wire = at.east(3);
        level.setBlock(wire, MiPower.LV_CABLE.get().defaultBlockState(), 3);
        level.setBlock(wire.north(), io.github.muxue1230.mi.machines.MiControl.LV_BREAKER.get().defaultBlockState()
                .setValue(io.github.muxue1230.mi.machines.power.BreakerBlock.OPEN, true), 3);
        data = io.github.muxue1230.mi.machines.gui.InstrumentMenu.read(level, wire);
        check(h, data.getString("state").equals("open_branch") && data.getLong("pin") == wire.north().asLong(),
                "Probe must locate an open breaker " + data);
        h.succeed();
    }

    @GameTest(template = MvpGameTests.TEMPLATE, timeoutTicks = 80)
    public static void scopeRequiresHeldInstrumentAndReach(GameTestHelper h) {
        var level = h.getLevel();
        var pos = h.absolutePos(new BlockPos(4, 2, 3));
        level.setBlock(pos, net.minecraft.world.level.block.Blocks.REDSTONE_BLOCK.defaultBlockState(), 3);
        var player = net.neoforged.neoforge.common.util.FakePlayerFactory.get(level, new com.mojang.authlib.GameProfile(
                java.util.UUID.fromString("f3562259-bd0c-4319-b77f-7918804a41a6"), "TestScope"));
        player.setPos(pos.getCenter());
        player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(MiItems.HAND_SCOPE.get()));
        var menu = new io.github.muxue1230.mi.machines.gui.InstrumentMenu(5, player.getInventory(), pos, true);
        var sample = io.github.muxue1230.mi.machines.gui.InstrumentMenu.read(level, pos);
        check(h, menu.stillValid(player) && sample.getDouble("v1") == 15, "Missing signal " + sample);
        player.setPos(pos.east(12).getCenter());
        check(h, !menu.stillValid(player), "Reading outside range");
        player.setPos(pos.getCenter());
        player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        check(h, !menu.stillValid(player), "Reading after dropping probe");
        h.succeed();
    }

    @GameTest(template = MvpGameTests.TEMPLATE, timeoutTicks = 100)
    public static void inspectSteelWithoutConsumingOrSelecting(GameTestHelper h) {
        var ctrl = new BlockPos(4, 1, 1);
        var be = build(h, "converter", ctrl, F, new int[0]);
        var metal = fluidIn(h, ctrl, -2, 0, 0);
        var air = fluidIn(h, ctrl, -1, 0, 0);
        var steel = MvpGameTests.fluidOut(h, ctrl, 1, 0, 0);
        itemOut(h, ctrl, 2, 0, 0);
        check(h, be.tryForm(null, true), "converter should form");
        var pig = io.github.muxue1230.mi.material.MiMaterials.fluid(MiConstants.id("pig_iron"), MiConstants.id("molten")).orElseThrow().get();
        metal.fillExternal(new TemperedFluid(pig, 1008, Temperature.ofCelsius(1500)), false);
        air.fillExternal(new TemperedFluid(MiFluids.COMPRESSED_AIR.get(), 4000, Temperature.AMBIENT), false);
        var viewer = new io.github.muxue1230.mi.machines.logic.ProcessInspection();
        var machine = (io.github.muxue1230.mi.machines.logic.ProcessMachineLogic) be.logic();
        var info = FacilitySync.inspect(be, viewer);
        check(h, info.getString("id").endsWith("converter/steel"), "nearest recipe " + info);
        check(h, info.getList("ports", Tag.TAG_COMPOUND).size() >= 4, "port positions missing");
        var rows = info.getList("rows", Tag.TAG_COMPOUND);
        check(h, rows.getCompound(0).getString("v").equals("1008 / 1296 mB  (−288)") && !rows.getCompound(0).getBoolean("ok"),
                "incorrect shortage " + rows);
        check(h, rows.getCompound(1).getBoolean("ok"), "air should be sufficient");
        viewer.step(1);
        var next = FacilitySync.inspect(be, viewer);
        check(h, !next.getString("id").equals(info.getString("id")) && machine.selectedRecipe() == 0, "browsing changed control");
        check(h, viewer.pin(be.context(), machine) && machine.selectedRecipe() == next.getInt("index"), "pin mismatch");
        check(h, metal.tank().amount() == 1008 && air.tank().amount() == 4000 && steel.tank().isEmpty(), "preview changed inventory");
        machine.selectRecipe(0);
        viewer.step(-1);
        metal.tank().drain(pig, 1008, false);
        metal.fillExternal(new TemperedFluid(pig, 1296, Temperature.ofCelsius(950)), false);
        var cold = FacilitySync.inspect(be, viewer).getList("rows", Tag.TAG_COMPOUND);
        check(h, !cold.getCompound(0).getBoolean("ok") && cold.getCompound(1).getString("v").contains("1200")
                && !cold.getCompound(1).getBoolean("ok"), "cold metal should not count " + cold);
        h.succeed();
    }

    @GameTest(template = MvpGameTests.TEMPLATE, timeoutTicks = 100)
    public static void facilityMenuMirrorsPorts(GameTestHelper h) {
        BlockPos ctrl = new BlockPos(4, 2, 1);
        ControllerBlockEntity be = build(h, "electrolysis_plant", ctrl, F, new int[]{2});
        ItemPortBlockEntity in = itemIn(h, ctrl, -2, 0, 0);
        ItemPortBlockEntity out = itemOut(h, ctrl, -1, 0, 0);
        FluidPortBlockEntity acid = fluidIn(h, ctrl, 1, 0, 0);
        power(h, ctrl, MiPower.LV_ENERGY_PORT.get(), -1, 1, 0, -1, 1, -1);
        form(h, be, "电解车间");
        acid.tank().fill(new TemperedFluid(MiFluids.SULFURIC_ACID.get(), 500, Temperature.ofCelsius(25)), false);
        // 停机，免得测试期间开工把阳极板吃掉
        be.machine().turnOff(io.github.muxue1230.mi.api.machine.ReasonCode.STOPPED_BY_USER, h.getLevel().getGameTime());

        var player = net.neoforged.neoforge.common.util.FakePlayerFactory.getMinecraft(h.getLevel());
        FacilityMenu menu = new FacilityMenu(1, player.getInventory(), be.getBlockPos(), be, FacilityMenu.layoutOf(be));
        player.getInventory().setItem(0, new ItemStack(MiItems.COPPER_ANODE.get(), 5));
        int hotbar0 = menu.slots.size() - 9;
        menu.quickMoveStack(player, hotbar0);
        check(h, in.count(s -> s.is(MiItems.COPPER_ANODE.get())) == 5, "Shift 点击应把阳极板放进进料口");
        check(h, menu.getSlot(FacilityMenu.IN).getItem().is(MiItems.COPPER_ANODE.get()), "进料槽应显示端口里的物品");
        check(h, !menu.getSlot(FacilityMenu.OUT).mayPlace(new ItemStack(Items.COPPER_INGOT)), "出料槽只能取");
        out.setItem(0, new ItemStack(Items.COPPER_INGOT, 3));
        check(h, menu.getSlot(FacilityMenu.OUT).getItem().getCount() == 3, "出料槽应显示出料口的物品");

        menu.clickMenuButton(player, FacilityMenu.BTN_POWER);
        check(h, be.machine().status() != MachineStatus.OFF, "开机按钮应开机");
        menu.clickMenuButton(player, FacilityMenu.BTN_POWER);
        check(h, be.machine().status() == MachineStatus.OFF, "再按应停机");

        CompoundTag sync = FacilitySync.build(be);
        check(h, sync.getString("state").equals("formed"), "同步数据应有成型状态");
        check(h, sync.getList("fluids", Tag.TAG_COMPOUND).size() == 1
                && sync.getList("fluids", Tag.TAG_COMPOUND).getCompound(0).getLong("amount") == 500, "同步数据应有硫酸液位：" + sync);
        check(h, sync.getList("energy", Tag.TAG_COMPOUND).size() == 1, "同步数据应有能源口");
        check(h, !sync.getList("dp", Tag.TAG_COMPOUND).isEmpty(), "同步数据应有数据点");
        h.succeed();
    }

    @GameTest(template = MvpGameTests.TEMPLATE, timeoutTicks = 100)
    public static void unformedFacilityMenuShowsErrors(GameTestHelper h) {
        BlockPos ctrl = new BlockPos(4, 2, 1);
        ControllerBlockEntity be = build(h, "electrolysis_plant", ctrl, F, new int[]{2});
        h.setBlock(ctrl.offset(0, 1, 1), net.minecraft.world.level.block.Blocks.AIR);
        be.tryForm(null, true);
        CompoundTag sync = FacilitySync.build(be);
        check(h, !sync.getString("state").equals("formed") && !sync.getList("errors", Tag.TAG_STRING).isEmpty(),
                "未成型时应同步错误列表：" + sync);
        var player = net.neoforged.neoforge.common.util.FakePlayerFactory.getMinecraft(h.getLevel());
        FacilityMenu menu = new FacilityMenu(1, player.getInventory(), be.getBlockPos(), be, FacilityMenu.layoutOf(be));
        check(h, !menu.getSlot(FacilityMenu.IN).isActive(), "未成型时没有端口槽");
        h.succeed();
    }

    @GameTest(template = MvpGameTests.TEMPLATE, timeoutTicks = 100)
    public static void deviceMenusExposeContents(GameTestHelper h) {
        BlockPos pos = new BlockPos(2, 2, 2);
        h.setBlock(pos, io.github.muxue1230.mi.logistics.MiLogistics.ITEM_INPUT_PORT.get());
        ItemPortBlockEntity port = (ItemPortBlockEntity) h.getBlockEntity(pos);
        port.setItem(4, new ItemStack(Items.IRON_INGOT, 7));
        var player = net.neoforged.neoforge.common.util.FakePlayerFactory.getMinecraft(h.getLevel());
        DeviceMenu menu = new DeviceMenu(1, player.getInventory(), port.getBlockPos(), port, port.guiSlots(), DeviceMenu.layoutOf(port));
        check(h, menu.deviceSlots() == 9 && menu.getSlot(4).getItem().getCount() == 7, "端口界面应有 9 格并对应库存");

        BlockPos v = new BlockPos(4, 2, 2);
        h.setBlock(v, io.github.muxue1230.mi.logistics.MiLogistics.VALVE.get());
        var valve = (io.github.muxue1230.mi.logistics.pipe.ValveBlock.ValveBlockEntity) h.getBlockEntity(v);
        valve.guiButton(player, 1);
        check(h, valve.opening() == 75, "关小一档应到 75%，实际 " + valve.opening());
        valve.guiText(player, 2, "cooling");
        check(h, valve.label().equals("cooling"), "标签应能在界面里改");
        GuiWriter w = new GuiWriter(h.getLevel().registryAccess());
        ((GuiDevice) valve).writeGui(w);
        check(h, w.build().getList("widgets", Tag.TAG_COMPOUND).size() >= 4, "阀门界面应有液位、开度、按钮、标签");
        h.succeed();
    }
}
