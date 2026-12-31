package io.github.muxue1230.mi.machines.control;

import io.github.muxue1230.mi.machines.gui.InstrumentMenu;
import io.github.muxue1230.mi.platform.MiPlatform;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.context.UseOnContext;

/** A passive test lead. Only the player holding this tool subscribes to samples. */
public final class InstrumentItem extends Item {
    private final boolean scope;

    public InstrumentItem(boolean scope) {
        super(new Item.Properties().stacksTo(1));
        this.scope = scope;
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        if (context.getPlayer() instanceof ServerPlayer player) {
            var at = context.getClickedPos();
            MiPlatform.get().openMenu(player, new SimpleMenuProvider(
                    (id, inv, p) -> new InstrumentMenu(id, inv, at, scope), context.getItemInHand().getHoverName()),
                    buf -> { buf.writeBlockPos(at); buf.writeBoolean(scope); });
        }
        return InteractionResult.sidedSuccess(context.getLevel().isClientSide);
    }
}
