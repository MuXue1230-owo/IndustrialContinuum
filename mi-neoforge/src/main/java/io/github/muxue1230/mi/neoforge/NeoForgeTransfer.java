package io.github.muxue1230.mi.neoforge;

import io.github.muxue1230.mi.api.port.ItemEndpoint;
import io.github.muxue1230.mi.logistics.port.PortViews;
import io.github.muxue1230.mi.platform.Transfer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.material.Fluid;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemHandlerHelper;

/** 通过 NeoForge 能力与相邻方块交换物品和流体。 */
final class NeoForgeTransfer implements Transfer {
    @Override
    public java.util.List<ItemStack> snapshotItems(ServerLevel level, BlockPos pos, Direction side) {
        if (!level.isLoaded(pos)) return null;
        IItemHandler h = level.getCapability(Capabilities.ItemHandler.BLOCK, pos, side);
        if (h == null) return null;
        java.util.List<ItemStack> out = new java.util.ArrayList<>(h.getSlots());
        for (int i = 0; i < h.getSlots(); i++) out.add(h.getStackInSlot(i).copy());
        return out;
    }

    @Override
    public ItemStack insertItem(ServerLevel level, BlockPos pos, Direction side, ItemStack stack, boolean simulate) {
        if (stack.isEmpty()) return ItemStack.EMPTY;
        if (!level.isLoaded(pos)) return stack;
        var owner = level.getBlockEntity(pos);
        IItemHandler h = owner instanceof ItemEndpoint.Sided ? null
                : level.getCapability(Capabilities.ItemHandler.BLOCK, pos, side);
        // An explicit MI side map takes precedence. Otherwise keep the platform's capability authoritative.
        if (h != null) return ItemHandlerHelper.insertItemStacked(h, stack, simulate);
        var port = PortViews.item(owner, side);
        return port == null ? stack : port.insert(stack, simulate);
    }

    @Override
    public ItemStack extractItem(ServerLevel level, BlockPos pos, Direction side,
                                 java.util.function.Predicate<ItemStack> filter, int max, boolean simulate) {
        if (max <= 0 || !level.isLoaded(pos)) return ItemStack.EMPTY;
        var owner = level.getBlockEntity(pos);
        IItemHandler h = owner instanceof ItemEndpoint.Sided ? null
                : level.getCapability(Capabilities.ItemHandler.BLOCK, pos, side);
        if (h == null) {
            var port = PortViews.item(owner, side);
            return port == null ? ItemStack.EMPTY : port.extract(filter, max, simulate);
        }
        for (int i = 0; i < h.getSlots(); i++) {
            ItemStack in = h.getStackInSlot(i);
            if (in.isEmpty() || !filter.test(in)) continue;
            ItemStack got = h.extractItem(i, Math.min(max, in.getCount()), simulate);
            if (!got.isEmpty()) return got;
        }
        return ItemStack.EMPTY;
    }

    @Override
    public long insertFluid(ServerLevel level, BlockPos pos, Direction side, Fluid fluid, long amount, int temperature, boolean simulate) {
        if (amount <= 0 || !level.isLoaded(pos)) return 0;
        IFluidHandler h = level.getCapability(Capabilities.FluidHandler.BLOCK, pos, side);
        if (h == null) return 0;
        int n = (int) Math.min(Integer.MAX_VALUE, amount);
        return h.fill(new FluidStack(fluid, n), simulate ? IFluidHandler.FluidAction.SIMULATE : IFluidHandler.FluidAction.EXECUTE);
    }
}
