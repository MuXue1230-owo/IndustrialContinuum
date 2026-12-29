package io.github.muxue1230.mi.neoforge.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import io.github.muxue1230.mi.core.registry.MiDataComponents;
import io.github.muxue1230.mi.multiblock.block.FluidSpills;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;

/** The source is removed inside pickupBlock. Snapshot before it disappears and tag only its actual bucket. */
@Mixin(LiquidBlock.class)
public abstract class LiquidBlockMixin {
    @WrapMethod(method = "pickupBlock")
    private ItemStack mi$pickUpSpill(@Nullable Player player, LevelAccessor world, BlockPos pos,
                                     BlockState state, Operation<ItemStack> original) {
        var source = world instanceof ServerLevel level ? FluidSpills.at(level, pos).orElse(null) : null;
        ItemStack bucket = original.call(player, world, pos, state);
        if (source != null && !bucket.isEmpty() && bucket.is(source.fluid().getBucket())
                && !world.getFluidState(pos).isSource()) {
            bucket.set(MiDataComponents.TEMPERATURE.get(), source.temperature());
            bucket.set(MiDataComponents.PRESSURE.get(), source.pressure());
            bucket.set(MiDataComponents.PURITY.get(), source.purity());
        }
        return bucket;
    }
}
