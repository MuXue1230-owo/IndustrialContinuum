package io.github.muxue1230.mi.machines.research;

import io.github.muxue1230.mi.core.registry.MiDataComponents;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import java.util.List;

/** A destructive test coupon from a plant run. It carries no unlock or project history. */
public final class PilotCouponItem extends Item {
    public PilotCouponItem(Properties properties) { super(properties); }

    @Override
    public Component getName(ItemStack stack) {
        var topic = stack.get(MiDataComponents.RESEARCH_TOPIC.get());
        if (topic == null) return super.getName(stack);
        return Component.translatable("item.mi.pilot_coupon.topic",
                Component.translatableWithFallback(ResearchTopics.nameKey(topic), topic.toString()));
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("item.mi.pilot_coupon.hint").withStyle(ChatFormatting.GRAY));
    }
}
