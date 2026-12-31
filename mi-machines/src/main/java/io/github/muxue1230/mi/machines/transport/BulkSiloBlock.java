package io.github.muxue1230.mi.machines.transport;

import io.github.muxue1230.mi.core.block.BlockProfile;
import io.github.muxue1230.mi.core.gui.GuiWriter;
import io.github.muxue1230.mi.machines.MiTransport;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.Container;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;
import java.util.stream.IntStream;

/** One loose bulk product per bin. Components (e.g. purity) are part of the grade. */
public final class BulkSiloBlock extends HandlingBlock {
    public BulkSiloBlock(Properties props) {
        super(props, BlockProfile.facing(box(1,6,1,15,14,15), box(4,6,0,12,13,1), box(0,14,0,16,16,16),
                box(3,3,3,13,6,13), box(5,0,5,11,3,11),
                box(0,0,0,2,14,2), box(14,0,0,16,14,2), box(0,0,14,2,14,16), box(14,0,14,16,14,16)));
    }
    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new Bin(pos, state); }
    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level l, BlockState s, BlockEntityType<T> type) {
        return null;
    }
    @Override protected boolean hasAnalogOutputSignal(BlockState s) { return true; }
    @Override protected int getAnalogOutputSignal(BlockState s, Level l, BlockPos pos) {
        return AbstractContainerMenu.getRedstoneSignalFromContainer((Container) l.getBlockEntity(pos));
    }

    public static final class Bin extends Device {
        private static final int SLOTS = 27;
        private static final List<SlotSpec> LAYOUT = IntStream.range(0, SLOTS)
                .mapToObj(i -> new SlotSpec(i, 8 + (i % 9) * 18, 22 + i / 9 * 18, true)).toList();
        public Bin(BlockPos pos, BlockState state) { super(MiTransport.SILO_ENTITY.get(), pos, state, SLOTS); }

        @Override public List<SlotSpec> guiSlots() { return LAYOUT; }
        private ItemStack grade() {
            for (ItemStack s : items) if (!s.isEmpty()) return s;
            return ItemStack.EMPTY;
        }
        @Override public boolean canPlaceItem(int slot, ItemStack s) {
            if (!s.is(BulkHandlingBlock.BULK)) return false;
            ItemStack stored = grade();
            return stored.isEmpty() || ItemStack.isSameItemSameComponents(stored, s);
        }
        @Override public boolean canPlaceItemThroughFace(int slot, ItemStack s, Direction side) {
            return side != Direction.DOWN && canPlaceItem(slot, s);
        }
        @Override public boolean canTakeItemThroughFace(int slot, ItemStack stack, Direction side) {
            return side == Direction.DOWN || side == facing();
        }
        private int count() { return items.stream().mapToInt(ItemStack::getCount).sum(); }
        private int capacity() { var s = grade(); return SLOTS * (s.isEmpty() ? 64 : Math.min(getMaxStackSize(), s.getMaxStackSize())); }
        @Override public double readControl(String field) {
            return switch (field) {
                case "", "COUNT" -> count();
                case "CAPACITY" -> capacity();
                case "FILL" -> (double) count() / capacity();
                default -> Double.NaN;
            };
        }
        @Override public void writeGui(GuiWriter out) {
            if (!grade().isEmpty()) out.line(grade().getHoverName());
            out.value(tr("stored"), count() + " / " + capacity());
            out.line(tr("silo"));
            labelEditor(out);
        }
    }
}
