package io.github.muxue1230.mi.multiblock.blueprint;

import io.github.muxue1230.mi.api.multiblock.ModuleBlock;
import io.github.muxue1230.mi.api.multiblock.PortBlock;
import io.github.muxue1230.mi.multiblock.Transform;
import io.github.muxue1230.mi.multiblock.block.ControllerBlockEntity;
import io.github.muxue1230.mi.multiblock.definition.BlockMatcher;
import io.github.muxue1230.mi.multiblock.definition.Cell;
import io.github.muxue1230.mi.multiblock.definition.StructureDefinition;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Construction intent is separate from the live footprint, inventory and machine state. */
public final class BlueprintDesign {
    private final StructureDefinition def;
    private final int[] counts;
    private final Map<BlockPos, Block> picks = new HashMap<>();
    private boolean mirrored;
    private boolean custom;

    public BlueprintDesign(ControllerBlockEntity be, StructureDefinition def) {
        this.def = def;
        counts = def.defaultSegmentCounts();
        mirrored = be.isMirrored() && def.allowMirror();
        int[] previous = be.segmentCounts();
        var tag = be.construction();
        if (tag.getString("id").equals(def.id().toString())) {
            custom = true;
            mirrored = tag.getBoolean("mirror") && def.allowMirror();
            previous = tag.getIntArray("segments");
            for (var entry : tag.getList("parts", Tag.TAG_COMPOUND)) {
                var item = (CompoundTag) entry;
                var id = ResourceLocation.tryParse(item.getString("block"));
                if (id != null && picks.size() < 4096) BuiltInRegistries.BLOCK.getOptional(id)
                        .ifPresent(b -> picks.put(BlockPos.of(item.getLong("at")), b));
            }
        }
        if (previous.length == counts.length) for (int i = 0; i < counts.length; i++) {
            var s = def.segments().get(i);
            counts[i] = Math.clamp(previous[i], s.min(), s.max());
        }
    }

    public int[] counts() { return counts.clone(); }
    public List<Cell> cells() { return def.layout(counts); }
    public Transform transform(ControllerBlockEntity be) { return new Transform(be.facing(), mirrored); }
    public boolean custom() { return custom; }

    public boolean resize(int i, int delta) {
        if (i < 0 || i >= counts.length || (delta != 1 && delta != -1)) return false;
        var s = def.segments().get(i);
        int next = counts[i] + delta;
        if (next < s.min() || next > s.max()) return false;
        // Retain choices on the head, surviving segments and moving tail.
        int depth = s.part().depth();
        int end = def.head().depth();
        for (int j = 0; j <= i; j++) end += def.segments().get(j).part().depth() * counts[j];
        var old = new HashMap<>(picks);
        picks.clear();
        for (var e : old.entrySet()) {
            var p = e.getKey();
            if (p.getZ() >= end) picks.put(p.offset(0, 0, depth * delta), e.getValue());
            else if (delta > 0 || p.getZ() < end - depth) picks.put(p, e.getValue());
        }
        counts[i] = next;
        custom = true;
        return true;
    }

    public boolean mirror() {
        if (!def.allowMirror()) return false;
        mirrored = !mirrored;
        custom = true;
        return true;
    }

    static boolean selectable(BlockMatcher m) { return m instanceof BlockMatcher.Port || m instanceof BlockMatcher.Slot; }

    private static boolean fits(BlockMatcher m, Block b) {
        return b.asItem() != Items.AIR && ((m instanceof BlockMatcher.Port p && p.isPort(b.defaultBlockState()))
                || (m instanceof BlockMatcher.Slot s && s.isModule(b.defaultBlockState())));
    }

    private static BlockPos key(Cell cell) { return new BlockPos(cell.x(), cell.y(), cell.z()); }

    public boolean choose(Cell cell, Block b) {
        if (!selectable(cell.matcher()) || b != null && !fits(cell.matcher(), b)) return false;
        if (b == null) picks.remove(key(cell));
        else picks.put(key(cell), b);
        custom = true;
        return true;
    }

    Block chosen(Cell cell) {
        Block block = picks.get(key(cell));
        return block != null && fits(cell.matcher(), block) ? block : null;
    }

    static List<Block> alternatives(BlockMatcher matcher) {
        List<Block> options = new ArrayList<>();
        for (Block b : BuiltInRegistries.BLOCK)
            if ((b instanceof PortBlock || b instanceof ModuleBlock) && fits(matcher, b)) options.add(b);
        options.sort(Comparator.comparing(b -> BuiltInRegistries.BLOCK.getKey(b).toString()));
        return options;
    }

    public BlockState target(Cell cell, Transform t) {
        Block block = chosen(cell);
        return block == null ? BlueprintPlan.suggest(cell.matcher(), t) : BlueprintPlan.placeable(cell.matcher(), block, t);
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putString("id", def.id().toString());
        tag.putBoolean("mirror", mirrored);
        tag.putIntArray("segments", counts);
        var parts = new ListTag();
        for (Cell cell : cells()) {
            Block block = chosen(cell);
            if (block == null) continue;
            CompoundTag part = new CompoundTag();
            part.putLong("at", key(cell).asLong());
            part.putString("block", BuiltInRegistries.BLOCK.getKey(block).toString());
            parts.add(part);
        }
        tag.put("parts", parts);
        return tag;
    }
}
