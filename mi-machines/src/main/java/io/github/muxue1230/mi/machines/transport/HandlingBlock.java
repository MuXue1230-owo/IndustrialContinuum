package io.github.muxue1230.mi.machines.transport;

import io.github.muxue1230.mi.api.control.ControlPoint;
import io.github.muxue1230.mi.api.energy.CurrentType;
import io.github.muxue1230.mi.api.energy.EnergyMedium;
import io.github.muxue1230.mi.api.energy.VoltageTier;
import io.github.muxue1230.mi.core.block.BlockProfile;
import io.github.muxue1230.mi.core.block.ProfiledBlock;
import io.github.muxue1230.mi.core.config.MiConfigurable;
import io.github.muxue1230.mi.core.gui.GuiDevice;
import io.github.muxue1230.mi.core.gui.GuiDevices;
import io.github.muxue1230.mi.core.gui.GuiWriter;
import io.github.muxue1230.mi.machines.control.DataNetwork;
import io.github.muxue1230.mi.machines.power.EnergyEndpoint;
import io.github.muxue1230.mi.machines.power.LineNetworks;
import io.github.muxue1230.mi.platform.MiPlatform;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.WorldlyContainer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.BlockHitResult;

import java.util.stream.IntStream;

/** Machine inventories have a single owner even when a route crosses a chunk border. */
public abstract class HandlingBlock extends ProfiledBlock implements EntityBlock {
    protected HandlingBlock(Properties properties, BlockProfile profile) {
        super(properties, profile);
        registerDefaultState(stateDefinition.any().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(BlockStateProperties.HORIZONTAL_FACING);
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        return defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, ctx.getHorizontalDirection());
    }

    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide ? null : (l, pos, s, be) -> {
            if (be instanceof Device d) d.tick((ServerLevel) l);
        };
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level l, BlockPos pos, Player p, BlockHitResult hit) {
        if (!l.isClientSide) GuiDevices.tryOpen(l, pos, p);
        return InteractionResult.sidedSuccess(l.isClientSide);
    }

    private void invalidate(Level l, BlockPos pos) {
        if (l instanceof ServerLevel sl) {
            DataNetwork.changed();
            LineNetworks.invalidateCached(sl, pos);
        }
    }

    @Override protected void onPlace(BlockState s, Level l, BlockPos pos, BlockState old, boolean moving) {
        super.onPlace(s, l, pos, old, moving);
        if (!old.is(this)) invalidate(l, pos);
    }

    @Override protected void onRemove(BlockState s, Level l, BlockPos pos, BlockState next, boolean moving) {
        if (!next.is(this)) {
            if (l instanceof ServerLevel && l.getBlockEntity(pos) instanceof Device d) {
                d.beforeDrop();
                Containers.dropContents(l, pos, d);
                l.updateNeighbourForOutputSignal(pos, this);
            }
            invalidate(l, pos);
        }
        super.onRemove(s, l, pos, next, moving);
    }

    static Component tr(String key, Object... args) { return Component.translatable("mi.handling." + key, args); }

    public abstract static class Device extends BlockEntity implements WorldlyContainer, ControlPoint, GuiDevice, MiConfigurable {
        protected final NonNullList<ItemStack> items;
        private final int[] slots;
        protected String label = "";

        protected Device(BlockEntityType<?> type, BlockPos pos, BlockState state, int slots) {
            super(type, pos, state);
            this.slots = IntStream.range(0, slots).toArray();
            items = NonNullList.withSize(slots, ItemStack.EMPTY);
        }

        protected void tick(ServerLevel level) {}
        protected void beforeDrop() {}
        protected Direction facing() { return getBlockState().getValue(BlockStateProperties.HORIZONTAL_FACING); }
        @Override public Container guiContainer() { return this; }
        @Override public int getContainerSize() { return items.size(); }
        @Override public boolean isEmpty() { return items.stream().allMatch(ItemStack::isEmpty); }
        @Override public ItemStack getItem(int i) { return items.get(i); }
        @Override public ItemStack removeItem(int i, int n) {
            ItemStack stack = ContainerHelper.removeItem(items, i, n);
            if (!stack.isEmpty()) setChanged();
            return stack;
        }
        @Override public ItemStack removeItemNoUpdate(int i) { return ContainerHelper.takeItem(items, i); }
        @Override public void setItem(int i, ItemStack stack) { items.set(i, stack); setChanged(); }
        @Override public void clearContent() { items.clear(); setChanged(); }
        @Override public boolean stillValid(Player p) { return Container.stillValidBlockEntity(this, p); }
        @Override public int[] getSlotsForFace(Direction side) { return slots; }
        @Override public boolean canPlaceItemThroughFace(int i, ItemStack stack, Direction side) {
            return side != facing() && canPlaceItem(i, stack);
        }
        @Override public boolean canTakeItemThroughFace(int i, ItemStack stack, Direction side) { return false; }
        @Override public String label() { return label.isEmpty() ? net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(getBlockState().getBlock()).getPath() : label; }
        @Override public void setLabel(String value) {
            label = value == null ? "" : value.trim();
            DataNetwork.changed();
            setChanged();
        }
        protected boolean canEdit(ServerPlayer p) {
            return p.level() == level && !p.isSpectator() && p.mayBuild() && stillValid(p) && level.mayInteract(p, worldPosition);
        }
        @Override public boolean guiText(ServerPlayer p, int id, String text) {
            if (id != 0 || !canEdit(p)) return false;
            setLabel(text);
            return true;
        }
        protected void labelEditor(GuiWriter out) {
            out.editor(0, label, false, Component.translatable("mi.gui.label_hint"));
        }
        @Override public void writeConfig(CompoundTag tag, HolderLookup.Provider regs) { tag.putString("label", label); }
        @Override public void readConfig(CompoundTag tag, HolderLookup.Provider regs) {
            label = tag.getString("label").trim();
            if (level != null) DataNetwork.changed();
        }
        @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider regs) {
            super.saveAdditional(tag, regs);
            writeConfig(tag, regs);
            ContainerHelper.saveAllItems(tag, items, regs);
        }
        @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider regs) {
            super.loadAdditional(tag, regs);
            readConfig(tag, regs);
            if (tag.getBoolean(CONFIG_ONLY_KEY)) return;
            items.clear();
            ContainerHelper.loadAllItems(tag, items, regs);
        }
    }

    public abstract static class Drive extends Device implements EnergyEndpoint {
        protected long energy, moved;
        protected boolean enabled = true;
        protected int status;
        protected Drive(BlockEntityType<?> type, BlockPos pos, BlockState state, int slots) { super(type, pos, state, slots); }

        @Override public EnergyMedium medium() { return EnergyMedium.ELECTRIC; }
        @Override public VoltageTier tier() { return VoltageTier.LV; }
        @Override public CurrentType currentType() { return CurrentType.AC; }
        @Override public boolean isProducer() { return false; }
        @Override public long available() { return 0; }
        @Override public long extract(long joules) { return 0; }
        protected int capacity() { return 4000; }
        @Override public long demand() { return enabled ? capacity() - energy : 0; }
        @Override public long accept(long j, double rpm) {
            long n = Math.clamp(j, 0L, demand());
            if (n > 0) { energy += n; setChanged(); }
            return n;
        }
        @Override public void overvoltage() { if (level instanceof ServerLevel sl) sl.destroyBlock(worldPosition, false); }

        @Override public double readControl(String field) {
            return switch (field) {
                case "", "STATUS" -> enabled ? status : 0;
                case "RUN", "ENABLE" -> enabled ? 1 : 0;
                case "ENERGY" -> energy;
                case "MOVED" -> moved;
                case "COUNT" -> items.stream().mapToInt(ItemStack::getCount).sum();
                default -> Double.NaN;
            };
        }
        @Override public boolean writeControl(String field, double value) {
            if (!Double.isFinite(value) || !(field.equals("RUN") || field.equals("ENABLE"))) return false;
            enabled = value > 0;
            setChanged();
            return true;
        }

        protected void transitBar(GuiWriter out, double fraction) {
            var value = Component.literal(Math.round(100 * fraction) + "%");
            out.bar(tr("progress"), fraction, 0xFF278674, value);
        }

        protected void controls(GuiWriter out) {
            out.button(0, tr(enabled ? "stop" : "start"));
            out.value(tr("energy"), energy + " J");
            out.value(tr("moved"), Long.toString(moved));
            labelEditor(out);
        }
        @Override public boolean guiButton(ServerPlayer p, int id) {
            return id == 0 && canEdit(p) && writeControl("RUN", enabled ? 0 : 1);
        }

        static ItemStack deliver(ServerLevel level, BlockPos pos, Direction dir, ItemStack stack, boolean simulate) {
            if (!level.isLoaded(pos)) return stack;
            if (level.getBlockEntity(pos) instanceof FunnelBlock.FunnelBlockEntity f) {
                return f.facing() == dir ? f.accept(level, stack, simulate) : stack;
            }
            return MiPlatform.get().transfer().insertItem(level, pos, dir.getOpposite(), stack, simulate);
        }

        @Override public void writeConfig(CompoundTag t, HolderLookup.Provider r) {
            super.writeConfig(t, r);
            t.putBoolean("stopped", !enabled);
        }
        @Override public void readConfig(CompoundTag t, HolderLookup.Provider r) {
            super.readConfig(t, r);
            enabled = !t.getBoolean("stopped");
        }
        @Override protected void saveAdditional(CompoundTag t, HolderLookup.Provider r) {
            super.saveAdditional(t, r);
            t.putLong("joules", energy);
            t.putLong("moved", moved);
        }
        @Override protected void loadAdditional(CompoundTag t, HolderLookup.Provider r) {
            super.loadAdditional(t, r);
            if (t.getBoolean(CONFIG_ONLY_KEY)) return;
            energy = Math.clamp(t.getLong("joules"), 0L, capacity());
            moved = Math.max(0, t.getLong("moved"));
        }
    }
}
