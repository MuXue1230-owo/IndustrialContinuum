package io.github.muxue1230.mi.machines.transport;

import io.github.muxue1230.mi.api.MiConstants;
import io.github.muxue1230.mi.api.fluid.TemperedFluid;
import io.github.muxue1230.mi.api.port.FluidEndpoint;
import io.github.muxue1230.mi.core.block.BlockProfile;
import io.github.muxue1230.mi.core.gui.GuiWriter;
import io.github.muxue1230.mi.machines.MiFluids;
import io.github.muxue1230.mi.machines.MiTransport;
import io.github.muxue1230.mi.material.MaterialCatalogue;
import io.github.muxue1230.mi.platform.MiPlatform;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

public final class BulkHandlingBlock extends HandlingBlock {
    static final TagKey<Item> BULK = TagKey.create(Registries.ITEM, MiConstants.id("bulk_materials"));
    static final TagKey<Item> POWDER = TagKey.create(Registries.ITEM, MiConstants.id("bulk_powders"));
    public enum Kind {
        ELEVATOR(32, 16, 3, 7), SCREW(12, 8, 4, 4), AIR(48, 16, 1, 2), SCALE(0, 4, 2, 3);
        final int maxLength, batch, ticks, cost;
        Kind(int length, int batch, int ticks, int cost) {
            this.maxLength = length; this.batch = batch; this.ticks = ticks; this.cost = cost;
        }
    }
    public final Kind kind;

    public BulkHandlingBlock(Properties props, Kind kind) {
        super(props, switch (kind) {
            case ELEVATOR -> BlockProfile.facing(box(0,0,0,16,3,16), box(1,3,1,15,16,13), box(2,4,13,14,13,16),
                    box(2,6,0,14,13,1), box(0,13,1,16,15,13));
            case AIR -> BlockProfile.facing(box(0,0,1,16,3,15), box(1,3,2,15,14,14), box(4,4,0,12,12,16),
                    box(3,3,0,13,13,2), box(2,14,3,14,15,13), box(0,5,4,2,12,12));
            case SCREW -> BlockProfile.facing(box(1,0,1,15,4,15), box(2,4,0,14,14,16), box(0,8,7,16,15,15),
                    box(1,15,7,15,16,15), box(4,14,0,12,15,7), box(1,4,0,15,6,2));
            case SCALE -> BlockProfile.facing(box(0,0,1,16,3,15), box(2,3,4,14,7,12), box(0,7,0,16,11,16), box(4,2,2,12,7,4));
        });
        this.kind = kind;
    }
    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new Head(pos, state); }

    private record Route(BlockPos target, Direction out, int length, long key) {}

    public static final class Head extends Drive implements FluidEndpoint, FluidEndpoint.Sided {
        private final Kind kind;
        private int unit, target, weight, air;
        private int length, progress, duration, batch;
        private long routeKey;
        private ItemStack sample = ItemStack.EMPTY;
        private int retry;
        public Head(BlockPos pos, BlockState state) {
            super(MiTransport.BULK_ENTITY.get(), pos, state, 1);
            kind = ((BulkHandlingBlock) state.getBlock()).kind;
        }

        @Override public List<SlotSpec> guiSlots() { return List.of(new SlotSpec(0, 80, 39, true)); }
        @Override public boolean canPlaceItem(int slot, ItemStack stack) {
            return slot == 0 && stack.is(kind == Kind.AIR ? POWDER : BULK);
        }
        @Override public FluidEndpoint endpoint(Direction side) { return kind == Kind.AIR ? this : null; }
        @Override public TemperedFluid offer() { return TemperedFluid.EMPTY; }
        @Override public TemperedFluid take(long amount) { return TemperedFluid.EMPTY; }
        @Override public long receive(TemperedFluid fluid, boolean simulate) {
            if (kind != Kind.AIR || fluid.isEmpty() || fluid.fluid() != MiFluids.COMPRESSED_AIR.get()) return 0;
            int n = (int) Math.min(fluid.amount(), 2048 - air);
            if (!simulate && n > 0) { air += n; setChanged(); }
            return n;
        }

        // Follow physical segments in loaded chunks only. Never turn an interrupted path into an item drop.
        private Route trace(ServerLevel sl) {
            Direction out = facing();
            BlockPos pos = worldPosition;
            long key = pos.asLong();
            int n = 0;
            Set<BlockPos> visited = kind == Kind.AIR ? new HashSet<>() : null;
            if (kind == Kind.ELEVATOR) {
                while (sl.isLoaded(pos.above()) && sl.getBlockState(pos.above()).is(MiTransport.BUCKET_SEGMENT.get())) {
                    if (++n > kind.maxLength) return null;
                    pos = pos.above();
                }
            } else if (kind != Kind.SCALE) {
                var segment = (kind == Kind.SCREW ? MiTransport.SCREW_FLIGHT : MiTransport.AIR_DUCT).get();
                while (true) {
                    BlockPos next = pos.relative(out);
                    if (!sl.isLoaded(next)) return null;
                    var part = sl.getBlockState(next);
                    if (!part.is(segment)) break;
                    if (++n > kind.maxLength || visited != null && !visited.add(next)) return null;
                    var arrow = part.getValue(BlockStateProperties.FACING);
                    if (kind == Kind.SCREW && arrow.getAxis() != out.getAxis()) return null;
                    if (kind == Kind.AIR) out = arrow;
                    pos = next;
                    key = key * 31 + out.ordinal();
                }
            }
            if (n == 0 && kind != Kind.SCALE) return null;
            pos = pos.relative(out);
            if (!sl.isLoaded(pos) || pos.equals(worldPosition) || pos.equals(worldPosition.relative(facing().getOpposite()))) return null;
            return new Route(pos, out, n, (key * 31 + pos.asLong()) * 31 + n);
        }

        private int grams(ItemStack s) {
            if (unit > 0) return unit;
            var mat = MaterialCatalogue.effective(s);
            long liters = s.getItem() instanceof io.github.muxue1230.mi.material.item.MaterialItem item
                    ? Math.clamp(item.form().unitAmount(), 1L, 1_000_000L) : 1;
            // MI uses one litre per mB. Untyped loose items use a nominal litre until calibrated.
            return mat == null ? 1000 : Math.clamp(mat.density() * liters, 1, 100_000_000);
        }
        private void clearTrip() { batch = progress = duration = 0; sample = ItemStack.EMPTY; }
        private void waitFor(int code) { status = code; retry = 4; }

        @Override protected void tick(ServerLevel sl) {
            if (!enabled) return;
            if (retry > 0) { retry--; return; }
            if (kind == Kind.SCALE && target > 0 && weight >= target) { waitFor(6); return; }
            var cargo = items.getFirst();
            if (cargo.isEmpty()) {
                clearTrip();
                BlockPos back = worldPosition.relative(facing().getOpposite());
                if (!sl.isLoaded(back) || sl.getBlockEntity(back) instanceof ConveyorBlock.ConveyorBlockEntity) {
                    waitFor(1); return;
                }
                cargo = MiPlatform.get().transfer().extractItem(sl, back, facing(), s -> canPlaceItem(0, s), kind.batch, false);
                if (cargo.isEmpty()) { waitFor(1); return; }
                setItem(0, cargo);
            }
            if (!canPlaceItem(0, cargo)) { waitFor(8); return; }
            int limit = Math.min(kind.batch, cargo.getCount());
            int mass = kind == Kind.SCALE ? grams(cargo) : 0;
            if (mass > 0 && target > 0) limit = Math.min(limit, (target - weight) / mass);
            if (limit <= 0) { waitFor(7); return; }

            Route route = trace(sl);
            if (route == null) { length = 0; waitFor(2); return; }
            length = route.length;
            if (batch > limit || routeKey != route.key || !ItemStack.isSameItemSameComponents(sample, cargo)) clearTrip();
            if (batch == 0) {
                int left = deliver(sl, route.target, route.out, cargo.copyWithCount(limit), true).getCount();
                if (left >= limit) { waitFor(3); return; }
                batch = limit - left;
                routeKey = route.key;
                sample = cargo.copyWithCount(1);
                duration = 4 + kind.ticks * Math.max(1, length);
            }
            if (progress < duration) {
                int cost = kind.cost * (batch + 2);
                int gas = kind == Kind.AIR ? batch + 1 : 0;
                if (energy < cost) { waitFor(4); return; }
                if (air < gas) { waitFor(5); return; }
                energy -= cost;
                air -= gas;
                status = 9;
                progress++;
                setChanged();
                if (progress < duration) return;
            }
            int sent = batch - deliver(sl, route.target, route.out, cargo.copyWithCount(batch), false).getCount();
            if (sent <= 0) { waitFor(3); return; }
            cargo.shrink(sent);
            if (cargo.isEmpty()) items.set(0, ItemStack.EMPTY);
            weight = (int) Math.min(Integer.MAX_VALUE, weight + (long) mass * sent);
            moved += sent;
            batch -= sent;
            if (batch == 0) clearTrip();
            if (target > 0 && weight >= target) status = 6;
            setChanged();
        }

        @Override public double readControl(String field) {
            return switch (field) {
                case "LENGTH" -> length;
                case "AIR" -> air;
                case "WEIGHT" -> weight;
                case "TARGET" -> target;
                case "UNIT_G" -> grams(items.getFirst());
                case "PROGRESS" -> duration > 0 ? (double) progress / duration : 0;
                default -> super.readControl(field);
            };
        }
        @Override public boolean writeControl(String field, double value) {
            if (kind != Kind.SCALE || !Double.isFinite(value)) return super.writeControl(field, value);
            switch (field) {
                case "TARGET" -> target = Math.clamp((int) value, 0, 100_000_000);
                case "UNIT_G" -> unit = Math.clamp((int) value, 0, 100_000_000);
                case "TARE" -> { if (value > 0) weight = 0; }
                default -> { return super.writeControl(field, value); }
            }
            retry = 0;
            setChanged();
            return true;
        }
        @Override public void writeGui(GuiWriter out) {
            out.meta("side_tabs", new CompoundTag());
            out.tab(tr("route"));
            out.line(tr("status." + (enabled ? status : 0)));
            out.line(tr("tip." + kind.ordinal(), kind.maxLength));
            if (kind == Kind.AIR) out.value(tr("air"), air + " mB");
            if (kind != Kind.SCALE) out.value(tr("length"), length + " m");
            transitBar(out, readControl("PROGRESS"));
            if (kind == Kind.SCALE) {
                out.value(tr("mass"), weight + " g");
                if (target == 0) out.line(tr("continuous"));
                else out.value(tr("limit"), target + " g");
                if (unit != 0 || !isEmpty()) out.value(tr("unit"), grams(items.getFirst()) + " g");
                out.button(1, tr("tare"));
                out.tab(tr("dose"));
                out.line(tr("goal"));
                out.editor(1, Integer.toString(target), false, tr("goal"));
                out.line(tr("calibrate"));
                out.editor(2, Integer.toString(unit), false, tr("calibrate"));
            }
            out.tab(tr("drive"));
            controls(out);
        }
        @Override public boolean guiButton(ServerPlayer p, int id) {
            if (id == 1 && canEdit(p)) return writeControl("TARE", 1);
            return super.guiButton(p, id);
        }
        @Override public boolean guiText(ServerPlayer p, int id, String text) {
            if (id == 0) return super.guiText(p, id, text);
            if (!canEdit(p) || id < 1 || id > 2) return false;
            try { return writeControl(id == 1 ? "TARGET" : "UNIT_G", Integer.parseInt(text.trim())); }
            catch (NumberFormatException bad) { return false; }
        }
        @Override public void writeConfig(CompoundTag t, HolderLookup.Provider r) {
            super.writeConfig(t, r);
            if (kind == Kind.SCALE) { t.putInt("unit", unit); t.putInt("target", target); }
        }
        @Override public void readConfig(CompoundTag t, HolderLookup.Provider r) {
            super.readConfig(t, r);
            if (kind == Kind.SCALE) {
                unit = Math.clamp(t.getInt("unit"), 0, 100_000_000);
                target = Math.clamp(t.getInt("target"), 0, 100_000_000);
            }
        }
        @Override protected void saveAdditional(CompoundTag t, HolderLookup.Provider r) {
            super.saveAdditional(t, r);
            t.putInt("weight", weight);
            t.putInt("air", air);
            if (batch > 0 && ItemStack.isSameItemSameComponents(sample, items.getFirst())) {
                t.putInt("batch", batch);
                t.putInt("time", progress);
                t.putInt("duration", duration);
                t.putLong("route", routeKey);
            }
        }
        @Override protected void loadAdditional(CompoundTag t, HolderLookup.Provider r) {
            super.loadAdditional(t, r);
            if (t.getBoolean(CONFIG_ONLY_KEY)) return;
            weight = Math.max(0, t.getInt("weight"));
            air = Math.clamp(t.getInt("air"), 0, 2048);
            duration = Math.clamp(t.getInt("duration"), 0, 4 + kind.ticks * Math.max(1, kind.maxLength));
            progress = Math.clamp(t.getInt("time"), 0, duration);
            batch = duration == 0 ? 0 : Math.clamp(t.getInt("batch"), 0, kind.batch);
            sample = items.getFirst().copyWithCount(1);
            routeKey = t.getLong("route");
        }
    }
}
