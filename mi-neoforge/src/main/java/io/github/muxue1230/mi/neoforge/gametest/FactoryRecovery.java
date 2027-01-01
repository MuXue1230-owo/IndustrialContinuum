package io.github.muxue1230.mi.neoforge.gametest;

import io.github.muxue1230.mi.api.MiConstants;
import io.github.muxue1230.mi.machines.MiPower;
import io.github.muxue1230.mi.machines.control.plc.PlcBlock.PlcBlockEntity;
import io.github.muxue1230.mi.machines.logic.GasTurbineLogic;
import io.github.muxue1230.mi.machines.power.ChunkLoaderBlock;
import io.github.muxue1230.mi.material.MiMaterials;
import io.github.muxue1230.mi.multiblock.block.ControllerBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.Container;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

import static io.github.muxue1230.mi.neoforge.gametest.FactoryLine.expect;

/** An independent fault-injection run. No cuts, visiting tickets or reporting shortcuts in the soak. */
final class FactoryRecovery {
    static final int TICKS = 144_000;
    private static final TicketType<ChunkPos> VISIT = TicketType.create("mi_factory_return",
            Comparator.comparingLong(ChunkPos::toLong));
    private enum Phase { SERVICE, LEAVING, AWAY, RETURNING, FIRST, DRAIN, DARK, RESTART, FINISH }
    private final GameTestHelper helper;
    private final ServerLevel level;
    private final Consumer<ServerTickEvent.Post> listener = this::afterTick;
    private final Map<BlockPos, BlockState> disconnected = new LinkedHashMap<>();
    private final Map<BlockPos, UUID> cpus = new LinkedHashMap<>();
    private final BlockPos hub, loader, drive, dock;
    private final ChunkPos home;
    private final PlcBlockEntity firstHub;
    private Phase phase = Phase.SERVICE;
    private int elapsed, entered;
    private long darkScans;
    private int credited;
    private boolean visiting;

    FactoryRecovery(GameTestHelper helper, Map<String, PlcBlockEntity> controls, BlockPos loader, BlockPos drive, BlockPos dock) {
        this.helper = helper;
        level = helper.getLevel();
        this.loader = loader;
        this.drive = drive;
        this.dock = dock;
        home = new ChunkPos(loader);
        firstHub = controls.get("steel_orders");
        hub = firstHub.getBlockPos();
        for (var plc : controls.values()) cpus.put(plc.getBlockPos(), plc.chassisId());
    }

    void start() {
        NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, listener);
    }

    private void next(Phase state) {
        System.out.println("[mi-recovery] tick=" + elapsed + " " + phase + " -> " + state);
        phase = state;
        entered = elapsed;
    }

    private void cut(BlockPos load) {
        expect(disconnected.isEmpty(), "Previous feeder is still open");
        for (Direction side : Direction.values()) {
            BlockPos at = load.relative(side);
            var state = level.getBlockState(at);
            if (state.is(MiPower.LV_CABLE.get())) {
                disconnected.put(at, state);
                expect(level.removeBlock(at, false), "Could not isolate " + at);
            }
        }
        expect(!disconnected.isEmpty(), "No power connection at " + load);
    }

    private void reconnect() {
        disconnected.forEach((at, state) -> expect(level.isEmptyBlock(at) && level.setBlock(at, state, 3),
                "Failed to restore feeder at " + at));
        disconnected.clear();
    }

    private boolean allGone() {
        if (!firstHub.isRemoved() || ChunkLoaderBlock.heldChunks(level) != 0) return false;
        for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++)
            if (level.getChunkSource().hasChunk(home.x + x, home.z + z)) return false;
        return true;
    }

    private void visit(boolean enter) {
        if (visiting == enter) return;
        visiting = enter;
        for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) {
            var cp = new ChunkPos(home.x + x, home.z + z);
            if (enter) level.getChunkSource().addRegionTicket(VISIT, cp, 2, cp);
            else level.getChunkSource().removeRegionTicket(VISIT, cp, 2, cp);
        }
    }

    private PlcBlockEntity central() { return (PlcBlockEntity) level.getBlockEntity(hub); }

    private void verifyControllers() {
        expect(cpus.size() == 8, "Incomplete control room");
        cpus.forEach((at, id) -> {
            var plc = (PlcBlockEntity) level.getBlockEntity(at);
            expect(plc != null && id.equals(plc.chassisId()) && plc.running() && plc.scans() > 0
                    && plc.fault() == null && plc.romUsed() > 0, "Lost controller " + at
                    + (plc == null ? "" : " fault=" + plc.fault() + " scans=" + plc.scans()));
        });
    }

    private int inventory() {
        var plate = MiMaterials.item(MiConstants.id("steel"), MiConstants.id("plate")).orElseThrow();
        var barrel = (Container) level.getBlockEntity(dock);
        int total = 0;
        for (int i = 0; i < barrel.getContainerSize(); i++) {
            var stack = barrel.getItem(i);
            if (stack.is(plate)) total += stack.getCount();
        }
        return total;
    }

    private int receipts() {
        var book = central().orders().all();
        expect(book.size() == 3, "Lost order book after reload");
        int claimed = 0;
        for (var row : book) {
            expect(row.delivered == 0 || row.delivered == row.quantity, "Incomplete shipment " + row.id);
            claimed += row.delivered;
            if (claimed > credited) {
                expect(row.deadline > 0 && level.getGameTime() <= row.deadline, "Late shipment " + row.id);
                credited = claimed;
            }
        }
        expect(claimed == credited, "Lost a receipt after restart");
        int stock = inventory();
        expect(stock >= claimed, "Stock counted twice: receipts=" + claimed + " plates=" + stock);
        return claimed;
    }

    private void afterTick(ServerTickEvent.Post event) {
        if (event.getServer() != level.getServer()) return;
        try {
            ++elapsed;
            int age = elapsed - entered;
            switch (phase) {
                case SERVICE -> {
                    expect(elapsed < 7_000, "Turbine never entered maintenance");
                    if (elapsed < 3_900) return;
                    var turbine = (ControllerBlockEntity) level.getBlockEntity(drive);
                    if (((GasTurbineLogic) turbine.logic()).maintenanceStatus() != 1) return;
                    verifyControllers();
                    cut(loader);
                    next(Phase.LEAVING);
                }
                case LEAVING -> {
                    expect(age < 1_500, "Factory chunks did not unload after loader power loss");
                    if (allGone()) next(Phase.AWAY);
                }
                case AWAY -> {
                    expect(allGone(), "Unvisited factory reloaded itself");
                    if (age < 100) return;
                    visit(true);
                    for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++)
                        level.getChunk(home.x + x, home.z + z);
                    expect(central() != firstHub, "No new block entities read from disk");
                    reconnect();
                    next(Phase.RETURNING);
                }
                case RETURNING -> {
                    expect(age < 400, "Loader failed to recover");
                    if (age < 120 || ChunkLoaderBlock.heldChunks(level) != 9) return;
                    visit(false);
                    verifyControllers();
                    expect(receipts() == 0, "Early delivery after chunk reload");
                    next(Phase.FIRST);
                }
                case FIRST -> {
                    expect(elapsed < TICKS * 0.55, "First order did not finish after turbine service");
                    if (elapsed % 20 != 0 || receipts() != 18) return;
                    // Disconnect only the central controller. Wait for the actual onboard buffer
                    // to run dry before restoring the cable. No NBT patches or artificial reboots.
                    cut(hub);
                    next(Phase.DRAIN);
                }
                case DRAIN -> {
                    expect(age < 21_000, "Factory controller never lost power");
                    if (!"mi.plc.fault.power".equals(central().fault())) return;
                    darkScans = central().scans();
                    next(Phase.DARK);
                }
                case DARK -> {
                    expect(central().scans() == darkScans, "Dark controller executed a scan");
                    if (age < 100) return;
                    expect(receipts() == 18 && inventory() < 36, "No duplicate-credit challenge");
                    reconnect();
                    next(Phase.RESTART);
                }
                case RESTART -> {
                    expect(age < 600, "Automatic cold boot failed: " + central().fault());
                    if (central().scans() <= darkScans || age < 200) return;
                    verifyControllers();
                    expect(receipts() == 18, "Recredited the first shipment");
                    next(Phase.FINISH);
                }
                case FINISH -> {
                    expect(elapsed < TICKS, "Missing delivery after restart");
                    if (elapsed % 20 != 0 || receipts() != 58) return;
                    verifyControllers();
                    expect(inventory() == 58 && ChunkLoaderBlock.heldChunks(level) == 9,
                            "Missing stock or loader after repair");
                    System.out.println("[mi-recovery] PASS 9 chunks unloaded, 8 controllers restored, cold boot, 58 plates");
                    finish(null);
                }
            }
        } catch (Exception | AssertionError ex) {
            ex.printStackTrace();
            finish(phase + " at " + elapsed + ": " + ex);
        }
    }

    private void finish(String error) {
        NeoForge.EVENT_BUS.unregister(listener);
        visit(false);
        if (error == null) helper.runAfterDelay(1, helper::succeed);
        else helper.runAfterDelay(1, () -> helper.fail(error));
    }
}
