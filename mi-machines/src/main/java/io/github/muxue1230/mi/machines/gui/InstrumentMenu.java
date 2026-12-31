package io.github.muxue1230.mi.machines.gui;

import io.github.muxue1230.mi.api.energy.CurrentType;
import io.github.muxue1230.mi.api.unit.Temperature;
import io.github.muxue1230.mi.logistics.pipe.FluidNetworks;
import io.github.muxue1230.mi.logistics.pipe.PipeBlock;
import io.github.muxue1230.mi.logistics.pipe.ValveBlock;
import io.github.muxue1230.mi.machines.MiItems;
import io.github.muxue1230.mi.machines.power.BreakerBlock;
import io.github.muxue1230.mi.machines.power.LineBlock;
import io.github.muxue1230.mi.machines.power.LineNetworks;
import io.github.muxue1230.mi.machines.power.PmuBlock;
import io.github.muxue1230.mi.machines.power.ServiceEntity;
import io.github.muxue1230.mi.platform.MiPlatform;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import org.jetbrains.annotations.Nullable;

/** The server only sends a single sample to the person holding a meter within reach. */
public final class InstrumentMenu extends AbstractContainerMenu implements SyncedMenu {
    private final Player owner;
    private final BlockPos pos;
    private final Block target;
    private final boolean scope;
    private CompoundTag data = new CompoundTag();
    private long last = -1;

    public InstrumentMenu(int id, Inventory inv, BlockPos pos, boolean scope) {
        super(MiMenus.INSTRUMENT.get(), id);
        owner = inv.player;
        this.pos = pos.immutable();
        this.scope = scope;
        target = owner.level().getBlockState(pos).getBlock();
    }

    public boolean scope() { return scope; }
    public BlockPos pos() { return pos; }
    @Override public void receive(CompoundTag sample) { data = sample; }
    @Override public CompoundTag data() { return data; }
    @Override public ItemStack quickMoveStack(Player p, int slot) { return ItemStack.EMPTY; }

    @Override
    public boolean stillValid(Player p) {
        return owner == p && p.isHolding(scope ? MiItems.HAND_SCOPE.get() : MiItems.MULTIMETER.get())
                && p.distanceToSqr(pos.getX() + .5, pos.getY() + .5, pos.getZ() + .5) <= 64
                && p.level().isLoaded(pos) && p.level().getBlockState(pos).is(target);
    }

    @Override
    public void broadcastChanges() {
        super.broadcastChanges();
        if (!(owner instanceof ServerPlayer player) || !stillValid(player)) return;
        var level = player.serverLevel();
        long now = level.getGameTime();
        int period = !scope || target instanceof PipeBlock || target instanceof LineBlock ? 5 : 1;
        if (last >= 0 && now - last < period) return;
        last = now;
        data = read(level, pos);
        MiPlatform.get().sendToPlayer(player, new FacilitySyncPayload(containerId, data));
    }

    private static final class Sample {
        final CompoundTag tag = new CompoundTag();
        int count;
        void put(String key, double value, String unit) {
            if (!Double.isFinite(value)) return;
            tag.putString("k" + count, key);
            tag.putDouble("v" + count, value);
            tag.putString("u" + count, unit);
            tag.putInt("n", ++count);
        }
        CompoundTag finish(String status, @Nullable BlockPos pin) {
            tag.putString("state", status);
            if (pin != null) tag.putLong("pin", pin.asLong());
            return tag;
        }
    }

    public static CompoundTag read(ServerLevel level, BlockPos pos) {
        var s = new Sample();
        long now = level.getGameTime();
        s.tag.putLong("tick", now);
        if (!level.isLoaded(pos)) return s.finish("offline", null);
        var state = level.getBlockState(pos);
        if (state.getBlock() instanceof PipeBlock) {
            var net = FluidNetworks.get(level).netAt(pos);
            if (net == null) return s.finish("offline", null);
            var r = net.inspect(pos);
            s.put("flow", r.flow(), "mB/s");
            s.put("drive", r.drive() / 1000.0, "kPa");
            s.put("delivered", r.delivery() / 1000.0, "kPa");
            s.put("back", r.consumerPressure() / 1000.0, "kPa");
            s.put("limit", r.rate(), "mB/s");
            if (r.temperature() > 0) s.put("temperature", Temperature.toCelsius(r.temperature()), "°C");
            s.put("heater", r.heat(), "W");
            s.put("length", r.sections(), "m");
            return s.finish(r.state(), r.location());
        }
        if (level.getBlockEntity(pos) instanceof ValveBlock.ValveBlockEntity valve) {
            int v = valve.effectiveOpening(level);
            s.put("opening", v, "%");
            s.put("setting", valve.opening(), "%");
            s.put("signal", level.getBestNeighborSignal(pos), "");
            return s.finish(v > 0 ? "open" : valve.opening() > 0 ? "interlock" : "closed", pos);
        }
        if (state.getBlock() instanceof LineBlock line) {
            if (line instanceof BreakerBlock breaker && state.getValue(BreakerBlock.OPEN)) {
                s.put("limit", breaker.tripPower(state), "W");
                return s.finish("isolated", pos);
            }
            var net = LineNetworks.get(level).netAt(pos);
            if (net == null) return s.finish("offline", pos);
            boolean fresh = net.liveSample();
            var open = net.openContact(pos);
            long watts = fresh ? net.lastPower() : 0;
            s.put("power", watts, "W");
            var ref = fresh ? net.reference() : null;
            if (line.tier() != null) {
                if (ref != null) {
                    s.put("hz", ref.frequency(now), "Hz");
                    s.put("phase", PmuBlock.absolutePhase(ref, level, now), "°");
                    s.put("voltage", line.tier().ratedVoltage() * ref.voltage(now), "V");
                }
                s.put("nominal", line.tier().ratedVoltage(), "V");
                s.put("load", 100.0 * watts / line.tier().lineCapacity(), "%");
                s.put("shed", fresh ? net.shedFraction() * 100 : 0, "%");
            } else if (line.isShaft()) s.put("speed", fresh ? net.lastRpm() : 0, "rpm");
            s.put("loss", net.lossWatts(), "W");
            if (net.phases() != null) {
                var r = net.phases();
                s.put("pf", r.pf(), "");
                s.put("vars", r.q(), "var");
                s.put("ia", r.a(), "A");
                s.put("ib", r.b(), "A");
                s.put("ic", r.c(), "A");
                s.put("in", r.neutral(), "A");
            }
            if (net.phases() != null && level.getBlockEntity(pos) instanceof io.github.muxue1230.mi.machines.power.ServiceLineBlock.Section section) {
                s.put("temperature", section.celsius(now), "°C");
                s.put("current", section.amps(now), "A");
            } else if (level.getBlockEntity(pos) instanceof ServiceEntity e && e.service().rating() != null) {
                s.put("temperature", e.service().temperature(now), "°C");
                s.put("current", e.service().lastCurrent(now), "A");
            }
            s.put("length", net.size(), "m");
            String status = !fresh ? "offline" : line.tier() == null ? line.isShaft() ? "shaft" : "heat"
                    : net.currentType() == CurrentType.DC ? "dc" : net.currentType() == CurrentType.AC ? "ac" : "offline";
            return s.finish(open == null ? status : "open_branch", open);
        }
        s.put("signal", level.getBestNeighborSignal(pos), "");
        int output = 0;
        for (var side : Direction.values()) output = Math.max(output, state.getSignal(level, pos, side));
        s.put("output", output, "");
        if (state.hasAnalogOutputSignal()) s.put("comparator", state.getAnalogOutputSignal(level, pos), "");
        return s.finish("redstone", null);
    }
}
