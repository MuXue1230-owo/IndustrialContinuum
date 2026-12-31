package io.github.muxue1230.mi.machines.control.plc;

import io.github.muxue1230.mi.api.plc.PlcExpansionCard;
import io.github.muxue1230.mi.api.plc.PlcExpansionItem;
import io.github.muxue1230.mi.plc.peripheral.Spi;
import io.github.muxue1230.mi.plc.peripheral.SpiMedia;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomData;

import java.util.List;

/** Only sealed sectors travel with a storage card. Registers, pending bytes and alarm latches are volatile. */
public final class PlcSpiItem extends Item implements PlcExpansionItem {
    private static final String MEDIA = "mi_spi_media";
    private final int type;
    private final PlcExpansionCard card;

    public PlcSpiItem(String id, int type) {
        super(new Item.Properties().stacksTo(1));
        this.type = type;
        this.card = Spi.card("mi:" + id, type);
    }

    public static void mount(ItemStack stack, SpiMedia media) {
        if (!(stack.getItem() instanceof PlcSpiItem item) || item.type != Spi.MEDIA)
            throw new IllegalArgumentException("Not SPI storage");
        var stored = stack.get(DataComponents.CUSTOM_DATA);
        try {
            media.mount(stored == null ? new byte[0] : BinaryTags.get(stored.copyTag(), MEDIA, SpiMedia.CAPACITY));
        } catch (IllegalArgumentException damaged) {
            media.mount(null);
        }
    }

    static void store(ItemStack stack, SpiMedia media) {
        if (!(stack.getItem() instanceof PlcSpiItem item) || item.type != Spi.MEDIA || !media.valid())
            throw new IllegalArgumentException("SPI_MEDIA_CHANGED");
        var old = stack.get(DataComponents.CUSTOM_DATA);
        var tag = old == null ? new CompoundTag() : old.copyTag();
        BinaryTags.put(tag, MEDIA, media.image(), SpiMedia.CAPACITY);
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        media.synced();
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tip, TooltipFlag flag) {
        if (type != Spi.MEDIA) return;
        var stored = stack.get(DataComponents.CUSTOM_DATA);
        int size = 0;
        if (stored != null) {
            try {
                size = BinaryTags.size(stored.copyTag(), MEDIA, SpiMedia.CAPACITY);
            } catch (IllegalArgumentException damaged) {
                size = -1;
            }
        }
        boolean invalid = size != 0 && size != SpiMedia.CAPACITY;
        String state = invalid ? "damaged" : size == 0 ? "blank" : "used";
        tip.add(Component.translatable("mi.spi.media." + state).withStyle(invalid ? ChatFormatting.RED : ChatFormatting.GRAY));
    }

    public int type() { return type; }
    @Override public PlcExpansionCard plcCard() { return card; }
}
