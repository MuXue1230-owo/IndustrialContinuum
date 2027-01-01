package io.github.muxue1230.mi.machines.transport;

import io.github.muxue1230.mi.api.unit.Temperature;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;

/** Public appearance only. The server keeps the actual metal, quantities, timestamp and item data. */
public record LadleView(int fill, int heat, boolean solid) {
    public static final LadleView ABSENT = new LadleView(-1, 0, false);
    private static final LadleView EMPTY = new LadleView(0, 0, false);
    public static final int LEVELS = 16;
    public static final int HEAT_STEPS = 24;
    static final String KEY = "ladleView";

    static LadleView of(ItemStack item, long time) {
        if (!FreightItem.ladle(item)) return ABSENT;
        var f = FreightItem.contents(item, time);
        if (f.isEmpty()) return EMPTY;
        int height = Math.clamp(Math.round((double) f.amount() * LEVELS / FreightItem.CAPACITY), 1, LEVELS);
        int glow = Math.clamp(Math.round((Temperature.toCelsius(f.temperature()) - 400) / 50.0), 0, HEAT_STEPS);
        return new LadleView(height, glow, FreightItem.properties(f).isFrozenAt(f.temperature()));
    }

    // A single presentation field for both the hoist and the stand. Zero also clears a prior load.
    void write(CompoundTag tag) {
        tag.putShort(KEY, (short) ((fill + 1) | (heat << 5) | (solid ? 1024 : 0)));
    }

    static LadleView read(CompoundTag tag) {
        int value = tag.getShort(KEY);
        int fill = (value & 31) - 1;
        if (fill < 0) return ABSENT;
        if (fill == 0) return EMPTY;
        return new LadleView(Math.min(fill, LEVELS), Math.min((value >> 5) & 31, HEAT_STEPS), (value & 1024) != 0);
    }
}
