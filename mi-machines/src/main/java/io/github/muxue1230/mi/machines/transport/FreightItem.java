package io.github.muxue1230.mi.machines.transport;

import io.github.muxue1230.mi.api.fluid.TemperedFluid;
import io.github.muxue1230.mi.api.fluid.FluidProperties;
import io.github.muxue1230.mi.api.unit.Temperature;
import io.github.muxue1230.mi.logistics.fluid.FluidPropertiesManager;
import io.github.muxue1230.mi.logistics.fluid.FluidThermal;
import io.github.muxue1230.mi.material.MaterialCatalogue;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.block.ShulkerBoxBlock;

import java.util.List;

/** Sealed loads travel as ordinary unstackable items, never as an inventory reference. */
public final class FreightItem extends Item {
    public static final int CAPACITY = 12_960;
    private static final String KEY = "mi_ladle";
    private final boolean ladle;

    public FreightItem(boolean ladle) {
        super(new Properties().stacksTo(1).fireResistant());
        this.ladle = ladle;
    }
    @Override public boolean canFitInsideContainerItems() { return false; }
    public static boolean ladle(ItemStack s) { return s.getItem() instanceof FreightItem item && item.ladle; }
    public static boolean crate(ItemStack s) {
        return s.getItem() instanceof FreightItem item && !item.ladle
                || s.getItem() instanceof BlockItem block && block.getBlock() instanceof ShulkerBoxBlock
                && !s.has(DataComponents.BLOCK_ENTITY_DATA);
    }
    public static ItemContainerContents cargo(ItemStack stack) {
        return stack.getOrDefault(DataComponents.CONTAINER, ItemContainerContents.EMPTY);
    }
    static boolean packable(ItemStack item) {
        return !item.isEmpty() && item.getItem().canFitInsideContainerItems()
                && !item.has(DataComponents.CONTAINER) && !item.has(DataComponents.BUNDLE_CONTENTS)
                && !item.has(DataComponents.BLOCK_ENTITY_DATA);
    }
    static boolean isMetal(TemperedFluid f) {
        if (f.isEmpty()) return false;
        var id = BuiltInRegistries.FLUID.getKey(f.fluid());
        var sheet = MaterialCatalogue.lookup(id);
        return sheet != null && sheet.family() == MaterialCatalogue.Family.METAL
                && !FluidPropertiesManager.INSTANCE.get(f.fluid()).gaseous();
    }

    static FluidProperties properties(TemperedFluid f) {
        var raw = FluidPropertiesManager.INSTANCE.get(f.fluid());
        if (raw.freezingPoint() > 0) return raw;
        // Several molten-fluid packs leave the phase boundary on the material definition.
        var sheet = MaterialCatalogue.lookup(BuiltInRegistries.FLUID.getKey(f.fluid()));
        if (sheet == null || sheet.solidusC() == 0) return raw;
        return new FluidProperties(Temperature.ofCelsius(sheet.solidusC()), raw.boilingPoint(),
                raw == FluidProperties.DEFAULT ? sheet.heatCapacity() : raw.specificHeat(),
                raw == FluidProperties.DEFAULT ? sheet.density() : raw.density(),
                raw.corrosive(), raw.hazardous(), raw.gaseous());
    }

    public static TemperedFluid contents(ItemStack stack, long now) {
        if (!ladle(stack)) return TemperedFluid.EMPTY;
        var data = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        if (!data.contains(KEY)) return TemperedFluid.EMPTY;
        var tag = data.getCompound(KEY);
        var fluid = TemperedFluid.CODEC.parse(NbtOps.INSTANCE, tag).result().orElse(TemperedFluid.EMPTY);
        if (fluid.isEmpty() || fluid.amount() > CAPACITY) return TemperedFluid.EMPTY;
        // Rates follow the pipe thermal model. Preserve the original timestamp on probes and simulations.
        long ticks = now - tag.getLong("packed");
        if (ticks <= 0) return fluid;
        var props = properties(fluid);
        int temp = FluidThermal.coolTowardsAmbient(fluid.temperature(), Temperature.AMBIENT, fluid.amount(),
                props, 0.65, 0, (int) Math.min(ticks, Integer.MAX_VALUE));
        return fluid.withTemperature(temp);
    }
    static void fill(ItemStack s, TemperedFluid f, long now) {
        if (!ladle(s) || s.getCount() != 1) throw new IllegalArgumentException("Expected one ladle");
        CustomData.update(DataComponents.CUSTOM_DATA, s, tag -> {
            if (f.isEmpty()) tag.remove(KEY);
            else {
                var liquid = (net.minecraft.nbt.CompoundTag) TemperedFluid.CODEC.encodeStart(NbtOps.INSTANCE, f).getOrThrow();
                liquid.putLong("packed", now);
                tag.put(KEY, liquid);
            }
        });
    }

    @Override public void appendHoverText(ItemStack stack, TooltipContext ctx, List<Component> lines, TooltipFlag flag) {
        if (ladle) {
            var fluid = contents(stack, 0);
            if (!fluid.isEmpty()) {
                lines.add(Component.translatable(BuiltInRegistries.FLUID.getKey(fluid.fluid()).toLanguageKey("fluid_type")));
                lines.add(Component.literal(fluid.amount() + " mB"));
            }
            lines.add(HandlingBlock.tr("ladle_hint"));
        } else {
            var load = cargo(stack);
            lines.add(HandlingBlock.tr("packed", load.nonEmptyStream().mapToInt(ItemStack::getCount).sum()));
            load.nonEmptyStream().limit(3).forEach(i -> lines.add(i.getHoverName().copy().append(" × " + i.getCount())));
        }
    }
}
