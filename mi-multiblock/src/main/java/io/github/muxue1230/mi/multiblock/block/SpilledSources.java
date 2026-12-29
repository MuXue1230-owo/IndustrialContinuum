package io.github.muxue1230.mi.multiblock.block;

import io.github.muxue1230.mi.api.MiConstants;
import io.github.muxue1230.mi.api.fluid.TemperedFluid;
import io.github.muxue1230.mi.api.unit.Units;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

/** Per-dimension metadata only. The real source block remains the sole owner of its 1000 mB. */
public final class SpilledSources extends SavedData {
    private static final Factory<SpilledSources> FACTORY = new Factory<>(SpilledSources::new, SpilledSources::load, null);
    private final Long2ObjectOpenHashMap<TemperedFluid> sources = new Long2ObjectOpenHashMap<>();

    public static SpilledSources get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(FACTORY, "mi_spilled_sources");
    }

    void put(BlockPos pos, TemperedFluid portion) {
        sources.put(pos.asLong(), portion.withAmount(Units.CUBIC_METER_MB));
        setDirty();
    }

    void remove(BlockPos pos) {
        if (sources.remove(pos.asLong()) != null) setDirty();
    }

    public TemperedFluid read(BlockPos pos) {
        return sources.getOrDefault(pos.asLong(), TemperedFluid.EMPTY);
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        var list = new ListTag();
        var ops = registries.createSerializationContext(NbtOps.INSTANCE);
        sources.long2ObjectEntrySet().forEach(e -> {
            var entry = new CompoundTag();
            entry.putLong("pos", e.getLongKey());
            entry.put("source", TemperedFluid.CODEC.encodeStart(ops, e.getValue()).getOrThrow());
            list.add(entry);
        });
        tag.putInt(MiConstants.DATA_VERSION_KEY, MiConstants.DATA_VERSION);
        tag.put("sources", list);
        return tag;
    }

    public static SpilledSources load(CompoundTag tag, HolderLookup.Provider registries) {
        var data = new SpilledSources();
        var ops = registries.createSerializationContext(NbtOps.INSTANCE);
        for (var entry : tag.getList("sources", Tag.TAG_COMPOUND)) {
            if (!(entry instanceof CompoundTag row) || !row.contains("pos", Tag.TAG_LONG)) continue;
            TemperedFluid.CODEC.parse(ops, row.getCompound("source")).result()
                    .filter(f -> !f.isEmpty() && f.amount() == Units.CUBIC_METER_MB)
                    .ifPresent(f -> data.sources.put(row.getLong("pos"), f));
        }
        return data;
    }
}
