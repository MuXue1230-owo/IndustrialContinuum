package io.github.muxue1230.mi.neoforge.gametest;

import io.github.muxue1230.mi.api.MiApi;
import io.github.muxue1230.mi.api.MiConstants;
import io.github.muxue1230.mi.api.plc.PlcEvent;
import io.github.muxue1230.mi.api.storage.StorageEvent;
import io.github.muxue1230.mi.machines.MiControl;
import io.github.muxue1230.mi.multiblock.block.ControllerBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import static io.github.muxue1230.mi.neoforge.gametest.MultiblockGameTests.build;
import static io.github.muxue1230.mi.neoforge.gametest.MultiblockGameTests.check;
import static io.github.muxue1230.mi.neoforge.gametest.MvpGameTests.TEMPLATE;
import static io.github.muxue1230.mi.neoforge.gametest.ProcessGameTests.put;

@GameTestHolder(MiConstants.MOD_ID)
@PrefixGameTestTemplate(false)
public final class PlcEventGameTests {
    private static final BlockPos RACK = new BlockPos(4, 2, 4);
    private static final BlockPos CABLE = RACK.north();
    private static final String PROGRAM = """
            SCAN 1
            VAR code : INT; qty : INT; product : INT; depth : INT; lost : INT; END_VAR
            code := rack.mi_event;
            qty := rack.mi_event_value;
            product := rack.mi_event_item;
            depth := rack.mi_event_depth;
            lost := rack.mi_event_lost;
            """;

    private static ControllerBlockEntity rack(GameTestHelper h) {
        var rack = build(h, "prototype_chamber", RACK, MvpGameTests.F, new int[0]);
        check(h, rack.tryForm(null, true), "Rack fixture failed");
        rack.setLabel("rack");
        put(h, h.absolutePos(CABLE), MiControl.DATA_CABLE.get().defaultBlockState());
        return rack;
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 120)
    public static void storeAndRetrieveAreIndependentInputsOnRealRomAndBasicRules(GameTestHelper h) {
        var level = h.getLevel();
        var warehouse = rack(h);
        var plc = PlcGameTests.plc(h, CABLE.north(), PROGRAM);
        plc.setRunning(false);
        var basic = MvpGameTests.controller(h, CABLE.west(), """
                IF rack.mi_event = 1 AND rack.mi_event_value = 5 THEN SIGNAL 15
                IF rack.mi_event = 2 AND rack.mi_event_value = 2 THEN SIGNAL 6
                """);
        check(h, basic.buildError().isEmpty(), basic.buildError());
        check(h, plc.step(level) && plc.missing().isEmpty(), "Subscribe to rack " + plc.missing());
        h.startSequence().thenExecuteAfter(15, () -> {
            var codes = new ArrayList<Integer>();
            Consumer<PlcEvent> listener = e -> codes.add(e.code());
            try (var first = MiApi.plc().subscribe(listener); var second = MiApi.plc().subscribe(listener)) {
                var stack = new ItemStack(Items.ICE, 5);
                MiApi.storage().fire(new StorageEvent(StorageEvent.Kind.STORE, level, warehouse.getBlockPos(), stack));
                first.close();
                first.close();
                stack.setCount(2);
                MiApi.storage().fire(new StorageEvent(StorageEvent.Kind.RETRIEVE, level, warehouse.getBlockPos(), stack));
            }
            MiApi.storage().fire(new StorageEvent(StorageEvent.Kind.STORE, level, warehouse.getBlockPos(), ItemStack.EMPTY));
            check(h, codes.equals(List.of(1, 1, 2)), "Listener lifetime " + codes);
            check(h, plc.step(level) && plc.variables().get("code") == 1 && plc.variables().get("qty") == 5
                    && plc.variables().get("depth") == 2
                    && plc.variables().get("product") == BuiltInRegistries.ITEM.getId(Items.ICE),
                    "First event snapshot " + plc.variables());
            check(h, plc.step(level) && plc.variables().get("code") == 2 && plc.variables().get("qty") == 2
                    && plc.variables().get("depth") == 1, "Second event " + plc.variables());
            check(h, plc.step(level) && plc.variables().get("code") == 0 && plc.variables().get("depth") == 0
                    && plc.variables().get("qty") == 0, "Duplicate or empty transfer " + plc.variables());
        }).thenWaitUntil(() -> h.assertTrue(basic.signal() == 15, "BASIC missed STORE " + basic.missing()))
          .thenWaitUntil(() -> h.assertTrue(basic.signal() == 6, "BASIC missed RETRIEVE"))
          .thenSucceed();
    }

    @GameTest(template = TEMPLATE)
    public static void eventQueueIsBoundedScopedAndDoesNotReplayOnReconnect(GameTestHelper h) {
        var level = h.getLevel();
        var source = rack(h).getBlockPos();
        var plc = PlcGameTests.plc(h, CABLE.north(), PROGRAM);
        plc.setRunning(false);
        var api = MiApi.plc();
        check(h, plc.step(level), "Subscribe");
        api.postEvent(new PlcEvent(level.getServer().getLevel(Level.NETHER), source, 7, -1));
        check(h, plc.step(level) && plc.variables().get("code") == 0, "Cross-dimension delivery");
        var member = source.south(2);
        for (int i = 1; i <= 35; i++)
            check(h, api.postEvent(new PlcEvent(level, member, 7, -i)), "Member event rejected");
        check(h, plc.step(level) && plc.variables().get("code") == 7 && plc.variables().get("qty") == -4
                && plc.variables().get("depth") == 32 && plc.variables().get("lost") == 3,
                "Ring overflow " + plc.variables());
        check(h, plc.step(level) && plc.variables().get("qty") == -5 && plc.variables().get("lost") == 0,
                "Repeated loss " + plc.variables());
        put(h, h.absolutePos(CABLE), Blocks.AIR.defaultBlockState());
        check(h, plc.step(level) && !plc.missing().isEmpty(), "Cable removal must invalidate the input");
        api.postEvent(new PlcEvent(level, source, 8, 1));
        put(h, h.absolutePos(CABLE), MiControl.DATA_CABLE.get().defaultBlockState());
        check(h, plc.step(level) && plc.missing().isEmpty() && plc.variables().get("depth") == 0,
                "Reconnected reader got old data " + plc.variables());
        api.postEvent(new PlcEvent(level, source, 9, 1));
        check(h, plc.step(level) && plc.variables().get("code") == 9, "New input after reconnection");
        h.succeed();
    }
}
