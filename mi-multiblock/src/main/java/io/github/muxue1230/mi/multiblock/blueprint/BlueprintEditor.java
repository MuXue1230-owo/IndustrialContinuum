package io.github.muxue1230.mi.multiblock.blueprint;

import io.github.muxue1230.mi.api.MiConstants;
import io.github.muxue1230.mi.multiblock.MiMultiblock;
import io.github.muxue1230.mi.multiblock.block.ControllerBlockEntity;
import io.github.muxue1230.mi.multiblock.definition.BlockMatcher;
import io.github.muxue1230.mi.multiblock.definition.StructureDefinition;
import io.github.muxue1230.mi.multiblock.item.BlueprintItem;
import io.github.muxue1230.mi.multiblock.match.StructureMatcher;
import io.github.muxue1230.mi.platform.MiPlatform;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.lang.ref.WeakReference;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.ThreadLocalRandom;

/** A player edits a private draft. Only Apply publishes it to the controller and builder. */
public final class BlueprintEditor {
    private static final Map<ServerPlayer, BlueprintEditor> OPEN = new WeakHashMap<>();
    public static final int PREV = 0, NEXT = 1, MIRROR = 2, BACKWARD = 3, FORWARD = 4, APPLY = 5, RESET = 6, CANCEL = 7;
    private final WeakReference<ControllerBlockEntity> target;
    private final StructureDefinition def;
    private final BlueprintDesign design;
    private final CompoundTag original;
    private final Map<BlockMatcher, List<Block>> options = new HashMap<>();
    private final long token = ThreadLocalRandom.current().nextLong();
    private final long start;
    private long last;
    private int requests;

    private BlueprintEditor(ControllerBlockEntity be, StructureDefinition def) {
        this.target = new WeakReference<>(be);
        this.def = def;
        this.design = new BlueprintDesign(be, def);
        this.original = be.construction();
        this.start = be.getLevel().getGameTime();
        // A retrofit starts with the ports and modules actually fitted, unless a draft was applied earlier.
        if (!design.custom()) {
            var t = design.transform(be);
            for (var c : design.cells()) if (BlueprintDesign.selectable(c.matcher())) {
                BlockPos p = t.apply(be.getBlockPos(), c.x(), c.y(), c.z());
                if (be.getLevel().isLoaded(p)) design.choose(c, be.getLevel().getBlockState(p).getBlock());
            }
        }
    }

    public record Sheet(CompoundTag data) implements CustomPacketPayload {
        public static final Type<Sheet> TYPE = new Type<>(MiConstants.id("blueprint_sheet"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Sheet> CODEC =
                StreamCodec.composite(ByteBufCodecs.COMPOUND_TAG, Sheet::data, Sheet::new);
        @Override public Type<Sheet> type() { return TYPE; }
    }

    public record Edit(long token, int action, int index) implements CustomPacketPayload {
        public static final Type<Edit> TYPE = new Type<>(MiConstants.id("blueprint_edit"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Edit> CODEC = StreamCodec.of(
                (buf, p) -> buf.writeLong(p.token).writeByte(p.action).writeInt(p.index),
                buf -> new Edit(buf.readLong(), buf.readUnsignedByte(), buf.readInt()));
        @Override public Type<Edit> type() { return TYPE; }
    }

    public static void init() {
        MiPlatform.get().registerClientbound(Sheet.TYPE, Sheet.CODEC);
        MiPlatform.get().registerServerbound(Edit.TYPE, Edit.CODEC, BlueprintEditor::edit);
        MiPlatform.get().events().onServerStopped(server -> {
            OPEN.clear();
            BlueprintItem.clearProjects();
        });
    }

    private static boolean canEdit(ServerPlayer player, ControllerBlockEntity be) {
        return be != null && !be.isRemoved() && be.getLevel() == player.level() && player.isHolding(MiMultiblock.BLUEPRINT.get())
                && !player.isSpectator() && player.mayBuild() && be.getBlockPos().closerToCenterThan(player.position(), 8)
                && player.level().isLoaded(be.getBlockPos()) && player.level().getBlockEntity(be.getBlockPos()) == be
                && player.level().mayInteract(player, be.getBlockPos());
    }

    public static void open(ServerPlayer player, BlockPos pos) {
        if (!(player.level().getBlockEntity(pos) instanceof ControllerBlockEntity be) || !canEdit(player, be)) return;
        var def = BlueprintPlan.definitionFor(be).orElse(null);
        if (def == null) return;
        var editor = new BlueprintEditor(be, def);
        OPEN.put(player, editor);
        editor.reply(player, be, true);
    }

    private static void edit(Edit edit, ServerPlayer player) {
        var editor = OPEN.get(player);
        if (editor == null || editor.token != edit.token) return;
        if (edit.action == CANCEL) {
            OPEN.remove(player);
            return;
        }
        var be = editor.target.get();
        long now = player.level().getGameTime();
        if (!canEdit(player, be) || now - editor.start > 12000 || BlueprintPlan.definitionFor(be).orElse(null) != editor.def
                || !be.construction().equals(editor.original)) {
            OPEN.remove(player);
            player.displayClientMessage(Component.translatable("mi.plan.stale"), false);
            return;
        }
        if (edit.action == APPLY || edit.action == RESET) {
            OPEN.remove(player);
            be.construction(edit.action == APPLY ? editor.design.save() : new CompoundTag());
            BlueprintItem.project(player, be.getBlockPos());
            return;
        }
        if (editor.last != now) { editor.last = now; editor.requests = 0; }
        if (++editor.requests > 4) return;
        switch (edit.action) {
            case PREV, NEXT -> editor.design.resize(edit.index, edit.action == NEXT ? 1 : -1);
            case MIRROR -> editor.design.mirror();
            case FORWARD, BACKWARD -> {
                var cells = editor.design.cells();
                if (edit.index < 0 || edit.index >= cells.size()) return;
                var c = cells.get(edit.index);
                if (!BlueprintDesign.selectable(c.matcher())) return;
                var list = editor.options.computeIfAbsent(c.matcher(), BlueprintDesign::alternatives);
                int at = list.indexOf(editor.design.chosen(c)) + 1;
                int i = Math.floorMod(at + (edit.action == FORWARD ? 1 : -1), list.size() + 1);
                editor.design.choose(c, i == 0 ? null : list.get(i - 1));
            }
            default -> { return; }
        }
        editor.reply(player, be, false);
    }

    private void reply(ServerPlayer player, ControllerBlockEntity be, boolean open) {
        if (design.cells().size() > 4096) {
            player.displayClientMessage(Component.translatable("mi.plan.limit"), false);
            return;
        }
        var tag = preview(be, def, design);
        tag.putLong("token", token);
        tag.putBoolean("open", open);
        MiPlatform.get().sendToPlayer(player, new Sheet(tag));
    }

    public static CompoundTag preview(ControllerBlockEntity be, StructureDefinition def, BlueprintDesign design) {
        var tag = new CompoundTag();
        var t = design.transform(be);
        tag.putBoolean("mirror", t.mirror());
        tag.putBoolean("canMirror", def.allowMirror());
        tag.putIntArray("counts", design.counts());
        tag.putIntArray("min", def.defaultSegmentCounts());
        tag.putIntArray("max", def.segments().stream().mapToInt(s -> s.max()).toArray());
        tag.putString("block", def.controller().getDescriptionId());
        var entries = new ListTag();
        var members = new Long2ObjectOpenHashMap<BlockMatcher>();
        Map<BlockPos, BlockState> states = new HashMap<>();
        int index = -1;
        for (var c : design.cells()) {
            index++;
            if (c.matcher() instanceof BlockMatcher.Any) continue;
            var pos = t.apply(be.getBlockPos(), c.x(), c.y(), c.z());
            var expected = design.target(c, t);
            if (expected == null) expected = Blocks.AIR.defaultBlockState();
            var rel = pos.subtract(be.getBlockPos());
            members.put(pos.asLong(), c.matcher());
            states.put(pos, expected);
            var row = new CompoundTag();
            row.putInt("index", index);
            row.putLong("pos", rel.asLong());
            row.putInt("state", Block.getId(expected));
            boolean editable = BlueprintDesign.selectable(c.matcher());
            row.putBoolean("edit", editable);
            if (be.getLevel().isLoaded(pos)) {
                var actual = be.getLevel().getBlockState(pos);
                boolean fit = editable ? actual.is(expected.getBlock()) : c.matcher().test(actual, t);
                row.putBoolean("ok", fit);
                row.putBoolean("obstacle", !fit && !actual.isAir());
            }
            entries.add(row);
        }
        tag.put("cells", entries);
        ListTag warnings = new ListTag();
        var summary = StructureMatcher.summarize(states::get, def, members);
        for (var error : summary.errors()) warnings.add(StringTag.valueOf(error.expected() + " (" + error.actual() + ")"));
        tag.put("warnings", warnings);
        return tag;
    }
}
