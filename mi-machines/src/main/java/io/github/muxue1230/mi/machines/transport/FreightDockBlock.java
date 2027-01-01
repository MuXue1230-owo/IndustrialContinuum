package io.github.muxue1230.mi.machines.transport;

import io.github.muxue1230.mi.api.energy.EnergyMedium;
import io.github.muxue1230.mi.api.energy.VoltageTier;
import io.github.muxue1230.mi.api.fluid.TemperedFluid;
import io.github.muxue1230.mi.api.port.FluidEndpoint;
import io.github.muxue1230.mi.api.unit.Temperature;
import io.github.muxue1230.mi.core.block.BlockProfile;
import io.github.muxue1230.mi.core.gui.GuiWriter;
import io.github.muxue1230.mi.machines.MiTransport;
import io.github.muxue1230.mi.machines.power.EnergyEndpoint;
import io.github.muxue1230.mi.machines.power.EnergyEndpoints;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;

/** Two terminal types, each switchable between loading and discharge. Empty carriers go back on the hook. */
public final class FreightDockBlock extends HandlingBlock {
    private final boolean hot;
    public FreightDockBlock(Properties props, boolean hot) {
        super(props, hot ? BlockProfile.facing(box(0,0,0,16,3,16), box(2,3,2,14,5,14), box(5,3,0,11,7,2),
                box(0,3,2,2,13,14), box(14,3,2,16,13,14), box(2,8,6,4,9.5,10), box(12,8,6,14,9.5,10))
                : BlockProfile.facing(box(0,0,0,16,3,16), box(1,3,1,15,6,15), box(0,6,0,16,8,16),
                    box(1,8,1,3,11,15), box(13,8,1,15,11,15), box(5,3,0,11,6,1)));
        this.hot = hot;
    }
    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new Dock(pos, state); }

    public static final class Dock extends Drive implements FluidEndpoint, FluidEndpoint.Sided, EnergyEndpoints.Multi {
        private static final int SLOTS = 27;
        private static final List<SlotSpec> LAYOUT = IntStream.rangeClosed(0, SLOTS)
                .mapToObj(i -> i == 0 ? new SlotSpec(0, 80, 19, true) :
                        new SlotSpec(i, 8 + (i - 1) % 9 * 18, 41 + (i - 1) / 9 * 18, true)).toList();
        private final boolean hot;
        private boolean unload, heating, seal;
        private int target;
        private long heat;
        private LadleView ladle = LadleView.ABSENT;

        public Dock(BlockPos pos, BlockState state) {
            super(MiTransport.DOCK_ENTITY.get(), pos, state, ((FreightDockBlock) state.getBlock()).hot ? 1 : 1 + SLOTS);
            hot = ((FreightDockBlock) state.getBlock()).hot;
            target = hot ? 1296 : 64;
        }

        @Override public List<SlotSpec> guiSlots() { return hot ? LAYOUT.subList(0, 1) : LAYOUT; }
        private ItemStack carrier() { return items.getFirst(); }
        public boolean accepts(ItemStack s) {
            if (s.getCount() != 1) return false;
            if (hot) return FreightItem.ladle(s);
            if (!FreightItem.crate(s)) return false;
            var load = FreightItem.cargo(s);
            return load.stream().limit(SLOTS + 1).count() <= SLOTS
                    && load.nonEmptyStream().allMatch(FreightItem::packable);
        }
        @Override public boolean canPlaceItem(int i, ItemStack s) {
            if (i == 0) return accepts(s);
            return !hot && !unload && FreightItem.packable(s);
        }
        @Override public boolean canTakeItemThroughFace(int i, ItemStack s, Direction side) {
            return i == 0 ? ready() : unload;
        }
        @Override public boolean canPlaceItemThroughFace(int i, ItemStack s, Direction side) { return canPlaceItem(i, s); }

        private int stock() { return items.stream().skip(1).mapToInt(ItemStack::getCount).sum(); }
        private long now() { return level == null ? 0 : level.getGameTime(); }
        private TemperedFluid metal() { return FreightItem.contents(carrier(), now()); }
        private boolean loaded() {
            return hot ? !metal().isEmpty() : FreightItem.cargo(carrier()).nonEmptyStream().findAny().isPresent();
        }
        public boolean ready() {
            if (!enabled || carrier().isEmpty()) return false;
            if (hot) return unload ? metal().isEmpty() : metal().amount() >= target || seal && !metal().isEmpty();
            return unload != loaded();
        }

        /** Link interlock. Perform both checks on the server immediately before handing over ownership. */
        boolean canReceive(ItemStack cargo) {
            if (!enabled || !carrier().isEmpty() || !accepts(cargo)) return false;
            return unload == (hot ? !FreightItem.contents(cargo, now()).isEmpty()
                    : FreightItem.cargo(cargo).nonEmptyStream().findAny().isPresent());
        }
        ItemStack lift() {
            if (!ready()) return ItemStack.EMPTY;
            seal = false;
            var cargo = removeItem(0, 1);
            refreshLadle();
            return cargo;
        }
        boolean lower(ItemStack s) {
            if (!canReceive(s)) return false;
            seal = false;
            setItem(0, s);
            refreshLadle();
            return true;
        }

        public LadleView ladle() { return ladle; }

        private void refreshLadle() {
            if (!hot || !(level instanceof ServerLevel sl)) return;
            var next = LadleView.of(carrier(), now());
            if (next.equals(ladle)) return;
            ladle = next;
            sl.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }

        @Override public CompoundTag getUpdateTag(HolderLookup.Provider regs) {
            var tag = new CompoundTag();
            if (hot) LadleView.of(carrier(), now()).write(tag);
            return tag;
        }

        @Override public ClientboundBlockEntityDataPacket getUpdatePacket() {
            return hot ? ClientboundBlockEntityDataPacket.create(this) : null;
        }

        @Override protected void tick(ServerLevel sl) {
            if ((sl.getGameTime() + worldPosition.asLong()) % 5 != 0) return;
            // A disconnected or disabled stand still contains a cooling ladle.
            refreshLadle();
            if (!enabled) return;
            if (carrier().isEmpty()) { seal = false; status = 1; return; }
            if (!accepts(carrier())) { status = 8; return; }
            if (hot) {
                warmUp();
                status = ready() ? 2 : frozen(metal()) ? 5 : energy < 20 ? 4 : 3;
                return;
            }
            if (ready()) { status = 2; return; }
            if (energy < 200) { status = 4; return; }
            if (unload) {
                if (stock() != 0) { status = 6; return; }
                var copy = FreightItem.cargo(carrier()).stream().map(ItemStack::copy).toList();
                for (int i = 0; i < copy.size(); i++) items.set(i + 1, copy.get(i));
                carrier().set(DataComponents.CONTAINER, ItemContainerContents.EMPTY);
                moved += stock();
            } else {
                int n = stock();
                if (n == 0 || !seal && n < target) { status = 3; return; }
                int need = Math.min(target, n);
                List<ItemStack> output = new ArrayList<>();
                for (int i = 1; i < items.size() && need > 0; i++) {
                    var s = items.get(i);
                    if (s.isEmpty()) continue;
                    if (!FreightItem.packable(s)) { status = 8; return; }
                    int take = Math.min(need, s.getCount());
                    output.add(s.copyWithCount(take));
                    need -= take;
                }
                // Construct the complete manifest before taking any inventory.
                var manifest = ItemContainerContents.fromItems(output);
                int count = Math.min(target, n);
                int rest = count;
                for (int i = 1; i < items.size() && rest > 0; i++) {
                    ItemStack s = items.get(i);
                    int take = Math.min(rest, s.getCount());
                    s.shrink(take);
                    rest -= take;
                }
                carrier().set(DataComponents.CONTAINER, manifest);
                moved += count;
            }
            seal = false;
            energy -= 200;
            status = 2;
            setChanged();
        }

        @Override public FluidEndpoint endpoint(Direction side) { return hot ? this : null; }
        private static boolean frozen(TemperedFluid f) {
            return !f.isEmpty() && FreightItem.properties(f).isFrozenAt(f.temperature());
        }
        @Override public long receive(TemperedFluid feed, boolean simulate) {
            if (!enabled || !hot || unload || seal || !FreightItem.ladle(carrier()) || !FreightItem.isMetal(feed) || frozen(feed)) return 0;
            var f = metal();
            if (!f.isEmpty() && (f.fluid() != feed.fluid() || f.purity() != feed.purity())) return 0;
            long n = Math.min(Math.min(target - f.amount(), feed.amount()), energy / 2);
            if (n <= 0) return 0;
            if (!simulate) {
                FreightItem.fill(carrier(), f.mix(feed.withAmount(n)), now());
                energy -= 2 * n;
                moved += n;
                setChanged();
            }
            return n;
        }
        @Override public TemperedFluid offer() {
            if (!enabled || !hot || !unload || energy < 2) return TemperedFluid.EMPTY;
            var f = metal();
            if (f.isEmpty() || frozen(f)) return TemperedFluid.EMPTY;
            return f.withAmount(Math.min(energy / 2, f.amount()));
        }
        @Override public TemperedFluid take(long amount) {
            var f = offer();
            if (amount <= 0 || f.isEmpty()) return TemperedFluid.EMPTY;
            long n = Math.min(amount, f.amount());
            var full = metal();
            FreightItem.fill(carrier(), full.withAmount(full.amount() - n), now());
            energy -= n * 2;
            moved += n;
            setChanged();
            return f.withAmount(n);
        }

        private final EnergyEndpoint heater = new EnergyEndpoint() {
            @Override public EnergyMedium medium() { return EnergyMedium.HEAT; }
            @Override public VoltageTier tier() { return null; }
            @Override public boolean isProducer() { return false; }
            @Override public long available() { return 0; }
            @Override public long extract(long j) { return 0; }
            @Override public long demand() {
                return enabled && heating ? Math.clamp(requiredHeat() - heat, 0L, 100_000L - heat) : 0;
            }
            @Override public long accept(long j, double rpm) {
                long n = Math.min(demand(), Math.max(0, j));
                if (n > 0) { heat += n; setChanged(); }
                return n;
            }
        };

        @Override public EnergyEndpoint endpoint(EnergyMedium m) {
            return m.equals(EnergyMedium.ELECTRIC) ? this : hot && m.equals(EnergyMedium.HEAT) ? heater : null;
        }

        private double heatPerStep(TemperedFluid f) {
            var props = FreightItem.properties(f);
            return Math.max(1, io.github.muxue1230.mi.logistics.fluid.FluidThermal.heatCapacity(f.amount(), props) / 10);
        }
        private long requiredHeat() {
            var f = metal();
            if (f.isEmpty()) return 0;
            int limit = FreightItem.properties(f).freezingPoint() + 500;
            return Math.max(0, (long) Math.ceil((limit - f.temperature()) * heatPerStep(f)));
        }
        private void warmUp() {
            if (!heating || heat == 0) return;
            var f = metal();
            double cost = heatPerStep(f);
            int steps = (int) (Math.min(requiredHeat(), heat) / cost);
            if (steps <= 0) return;
            heat -= (long) Math.ceil(cost * steps);
            FreightItem.fill(carrier(), f.withTemperature(f.temperature() + steps), now());
            setChanged();
        }

        @Override public double readControl(String field) {
            return switch (field) {
                case "TARGET" -> target;
                case "UNLOAD" -> unload ? 1 : 0;
                case "READY" -> ready() ? 1 : 0;
                case "CARRIER" -> carrier().isEmpty() ? 0 : 1;
                case "STOCK" -> hot ? metal().amount() : stock();
                case "TEMP" -> hot && !metal().isEmpty() ? Temperature.toCelsius(metal().temperature()) : Double.NaN;
                case "HEAT" -> heating ? 1 : 0;
                case "FROZEN" -> hot && frozen(metal()) ? 1 : 0;
                default -> super.readControl(field);
            };
        }
        @Override public boolean writeControl(String field, double v) {
            if (!Double.isFinite(v)) return false;
            switch (field) {
                case "UNLOAD" -> { unload = v > 0; seal = false; }
                case "HEAT" -> { if (!hot) return false; heating = v > 0; }
                case "TARGET" -> target = Math.clamp((int) v, 1, hot ? FreightItem.CAPACITY : SLOTS * 64);
                case "SEAL" -> {
                    if (unload || carrier().isEmpty() || (hot ? metal().isEmpty() : stock() <= 0)) return false;
                    seal = v > 0;
                }
                default -> { return super.writeControl(field, v); }
            }
            setChanged();
            return true;
        }

        @Override public void writeGui(GuiWriter out) {
            out.meta("side_tabs", new CompoundTag());
            out.tab(tr("terminal"));
            out.line(tr("dock." + (enabled ? status : 0)));
            out.button(1, tr(unload ? "unload" : "load"));
            if (hot) {
                var f = metal();
                out.fluid(tr("melt"), f.fluid(), f.amount(), FreightItem.CAPACITY, f.temperature(), f.pressure());
                out.button(2, tr(heating ? "heated" : "cold"));
            } else out.value(tr("stored"), unload ? Integer.toString(stock()) : stock() + " / " + target);
            if (!unload) {
                out.line(tr(hot ? "size_mb" : "size"));
                out.editor(1, Integer.toString(target), false, tr(hot ? "size_mb" : "size"));
                out.button(3, tr("seal"));
            }
            out.tab(tr("drive"));
            controls(out);
        }
        @Override public boolean guiButton(ServerPlayer p, int id) {
            if (!canEdit(p)) return false;
            return switch (id) {
                case 1 -> writeControl("UNLOAD", unload ? 0 : 1);
                case 2 -> writeControl("HEAT", heating ? 0 : 1);
                case 3 -> writeControl("SEAL", 1);
                default -> super.guiButton(p, id);
            };
        }
        @Override public boolean guiText(ServerPlayer p, int id, String text) {
            if (id != 1) return super.guiText(p, id, text);
            if (!canEdit(p)) return false;
            try { return writeControl("TARGET", Integer.parseInt(text.trim())); }
            catch (NumberFormatException ignored) { return false; }
        }
        @Override public void writeConfig(CompoundTag t, HolderLookup.Provider r) {
            super.writeConfig(t, r);
            t.putBoolean("unload", unload);
            t.putInt("target", target);
            t.putBoolean("heater", heating);
        }
        @Override public void readConfig(CompoundTag t, HolderLookup.Provider r) {
            super.readConfig(t, r);
            unload = t.getBoolean("unload");
            heating = hot && t.getBoolean("heater");
            target = Math.clamp(t.getInt("target"), 1, hot ? FreightItem.CAPACITY : SLOTS * 64);
            seal = false;
        }
        @Override protected void saveAdditional(CompoundTag t, HolderLookup.Provider r) {
            super.saveAdditional(t, r);
            t.putBoolean("seal", seal);
            t.putLong("heat", heat);
        }
        @Override protected void loadAdditional(CompoundTag t, HolderLookup.Provider r) {
            if (t.contains(LadleView.KEY) && (level == null || level.isClientSide)) {
                ladle = LadleView.read(t);
                return;
            }
            super.loadAdditional(t, r);
            if (t.getBoolean(CONFIG_ONLY_KEY)) return;
            heat = Math.clamp(t.getLong("heat"), 0L, 100_000L);
            seal = t.getBoolean("seal");
            if (hot) ladle = LadleView.of(carrier(), now());
        }
    }
}
