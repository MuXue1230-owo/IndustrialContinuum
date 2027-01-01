package io.github.muxue1230.mi.neoforge;

import io.github.muxue1230.mi.logistics.port.FluidPortBlockEntity;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUtils;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.fluids.FluidType;

/** One whole bucket per click, subject to the very same port direction, capacity and rate as a pipe. */
final class PortBuckets {
    private PortBuckets() {}

    private static boolean filled(ItemStack stack) {
        return stack.is(Items.WATER_BUCKET) || stack.is(Items.LAVA_BUCKET) || stack.getItem() instanceof MiBucketItem;
    }

    static void onRightClick(PlayerInteractEvent.RightClickBlock e) {
        var held = e.getItemStack();
        boolean take = held.is(Items.BUCKET);
        if (!take && !filled(held)) return;
        var level = e.getLevel();
        var pos = e.getPos();
        if (e.getEntity().isShiftKeyDown() || e.isCanceled() || e.getUseItem() == TriState.FALSE
                || e.getUseBlock() == TriState.FALSE || !level.isLoaded(pos)
                || !(level.getBlockEntity(pos) instanceof FluidPortBlockEntity port)) return;
        // Consume the click on both sides even on refusal. A full input must not spill water onto the floor.
        e.setCanceled(true);
        e.setCancellationResult(InteractionResult.sidedSuccess(level.isClientSide));
        if (!(e.getEntity() instanceof ServerPlayer player) || player.isSpectator() || !player.mayBuild()
                || !level.mayInteract(player, pos)) return;
        ItemStack result = take ? collect(port) : pour(port, held);
        if (result.isEmpty()) {
            player.displayClientMessage(Component.translatable(!port.isFormed() ? "mi.port.unformed" :
                    take ? "mi.bucket.cannot_take" : "mi.bucket.cannot_pour"), true);
            return;
        }
        boolean lava = take ? result.is(Items.LAVA_BUCKET) : held.is(Items.LAVA_BUCKET);
        if (take || !player.hasInfiniteMaterials())
            player.setItemInHand(e.getHand(), ItemUtils.createFilledResult(held, player, result));
        var sound = take ? (lava ? SoundEvents.BUCKET_FILL_LAVA : SoundEvents.BUCKET_FILL)
                : (lava ? SoundEvents.BUCKET_EMPTY_LAVA : SoundEvents.BUCKET_EMPTY);
        level.playSound(null, pos, sound, SoundSource.BLOCKS, 1, 1);
        level.gameEvent(player, take ? GameEvent.FLUID_PICKUP : GameEvent.FLUID_PLACE, pos);
        player.displayClientMessage(port.describe(), true);
    }

    private static ItemStack collect(FluidPortBlockEntity port) {
        int n = FluidType.BUCKET_VOLUME;
        var liquid = port.drainExternal(n, true);
        if (liquid.amount() != n || liquid.fluid() == Fluids.EMPTY) return ItemStack.EMPTY;
        var bucket = new ItemStack(liquid.fluid().getBucket());
        if (!filled(bucket)) return ItemStack.EMPTY;
        FluidItemState.copy(FluidItemState.toStack(liquid, n), bucket);
        return port.drainExternal(n, false).amount() == n ? bucket : ItemStack.EMPTY;
    }

    private static ItemStack pour(FluidPortBlockEntity port, ItemStack held) {
        int n = FluidType.BUCKET_VOLUME;
        var stack = new MiCapabilities.BucketState(held.copyWithCount(1)).getFluid();
        if (stack.isEmpty() || stack.getAmount() != n) return ItemStack.EMPTY;
        var liquid = FluidItemState.fromStack(stack);
        if (port.fillExternal(liquid, true) != n || port.fillExternal(liquid, false) != n) return ItemStack.EMPTY;
        return new ItemStack(Items.BUCKET);
    }
}
