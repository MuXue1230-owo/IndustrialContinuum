package io.github.muxue1230.mi.neoforge.client;

import io.github.muxue1230.mi.machines.gui.client.GuiDraw;
import io.github.muxue1230.mi.multiblock.blueprint.BlueprintEditor;
import io.github.muxue1230.mi.platform.MiPlatform;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.Block;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static io.github.muxue1230.mi.multiblock.blueprint.BlueprintEditor.*;

/** North-up slices. All edits are server-checked indices, never player-supplied block states. */
final class BlueprintScreen extends Screen {
    private record Cell(int index, BlockPos p, Block block, boolean editable, boolean done, boolean obstacle) {}
    private final List<Cell> cells = new ArrayList<>();
    private final List<Component> bill = new ArrayList<>();
    private CompoundTag sheet;
    private int x, y, w, h, split, scale, ox, oz, minY, maxY, layer, scroll, segment;
    private int[] counts;
    private Button group, mirror, less, more, below, above;
    private Component hover;

    private static Component tr(String key, Object... args) { return Component.translatable("mi.plan." + key, args); }

    static void receive(BlueprintEditor.Sheet packet) {
        var mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        var tag = packet.data();
        if (tag.getBoolean("open") && mc.screen == null) mc.setScreen(new BlueprintScreen(tag));
        else if (mc.screen instanceof BlueprintScreen screen && screen.sheet.getLong("token") == tag.getLong("token"))
            screen.refresh(tag);
    }

    private BlueprintScreen(CompoundTag sheet) {
        super(tr("title"));
        this.sheet = sheet;
    }

    private void send(int action, int index) {
        MiPlatform.get().sendToServer(new Edit(sheet.getLong("token"), action, index));
        if (action == APPLY || action == RESET || action == CANCEL) minecraft.setScreen(null);
    }

    private Button button(Component text, int dx, int dy, int ww, Runnable act) {
        return addRenderableWidget(Button.builder(text, b -> act.run()).bounds(x + dx, y + dy, ww, 16).build());
    }

    @Override protected void init() {
        w = Math.min(506, width - 10);
        h = Math.min(324, height - 10);
        x = (width - w) / 2;
        y = (height - h) / 2;
        split = w * 55 / 100;
        less = button(Component.literal("−"), 7, 23, 17, () -> send(PREV, segment));
        group = button(Component.empty(), 25, 23, 78, () -> segment = (segment + 1) % counts.length);
        more = button(Component.literal("+"), 104, 23, 17, () -> send(NEXT, segment));
        mirror = button(Component.empty(), 124, 23, 66, () -> send(MIRROR, 0));
        below = button(Component.literal("<"), w - 105, 23, 17, () -> layer--);
        above = button(Component.literal(">"), w - 24, 23, 17, () -> layer++);
        button(tr("reset"), 7, h - 23, 83, () -> send(RESET, 0));
        button(tr("cancel"), w - 164, h - 23, 64, this::onClose);
        button(tr("apply"), w - 97, h - 23, 90, () -> send(APPLY, 0));
        refresh(sheet);
    }

    private void refresh(CompoundTag tag) {
        sheet = tag;
        counts = tag.getIntArray("counts");
        int minX = 0, maxX = 0, minZ = 0, maxZ = 0;
        minY = maxY = 0;
        Map<Block, Integer> needed = new LinkedHashMap<>();
        cells.clear();
        bill.clear();
        var warnings = tag.getList("warnings", Tag.TAG_STRING);
        for (var warning : warnings) bill.add(Component.literal("! " + warning.getAsString()));
        int conflicts = 0;
        for (var value : tag.getList("cells", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) value;
            BlockPos p = BlockPos.of(c.getLong("pos"));
            Block block = Block.stateById(c.getInt("state")).getBlock();
            var cell = new Cell(c.getInt("index"), p, block, c.getBoolean("edit"), c.getBoolean("ok"), c.getBoolean("obstacle"));
            cells.add(cell);
            if (!cell.done && !block.defaultBlockState().isAir()) needed.merge(block, 1, Integer::sum);
            if (cell.obstacle) conflicts++;
            minX = Math.min(minX, p.getX()); maxX = Math.max(maxX, p.getX());
            minZ = Math.min(minZ, p.getZ()); maxZ = Math.max(maxZ, p.getZ());
            minY = Math.min(minY, p.getY()); maxY = Math.max(maxY, p.getY());
        }
        if (conflicts > 0) bill.add(tr("obstacles", conflicts));
        needed.forEach((b, n) -> bill.add(Component.literal(n + " × ").append(b.getName())));
        if (bill.isEmpty()) bill.add(tr("ready"));
        layer = Math.clamp(layer, minY, maxY);
        int cols = maxX - minX + 1, rows = maxZ - minZ + 1;
        scale = Math.max(1, Math.min(24, Math.min((split - 19) / cols, (h - 91) / rows)));
        ox = x + 9 + (split - 18 - cols * scale) / 2 - minX * scale;
        oz = y + 45 + (h - 90 - rows * scale) / 2 - minZ * scale;
    }

    @Override public boolean isPauseScreen() { return false; }
    @Override public void onClose() { send(CANCEL, 0); }

    private int px(Cell c) { return ox + c.p.getX() * scale; }
    private int py(Cell c) { return oz + c.p.getZ() * scale; }
    private boolean hit(Cell c, double mx, double my) {
        return c.p.getY() == layer && mx >= px(c) && mx < px(c) + scale && my >= py(c) && my < py(c) + scale;
    }

    @Override public boolean mouseClicked(double mx, double my, int b) {
        if (b == 0 || b == 1) for (var cell : cells) if (cell.editable && hit(cell, mx, my)) {
            send(b == 0 ? FORWARD : BACKWARD, cell.index);
            return true;
        }
        return super.mouseClicked(mx, my, b);
    }

    @Override public boolean mouseScrolled(double mx, double my, double dx, double dy) {
        if (mx < x + split) layer = Math.clamp(layer + (int) Math.signum(dy), minY, maxY);
        else scroll -= (int) Math.signum(dy);
        return true;
    }

    @Override public boolean keyPressed(int key, int scan, int mods) {
        if (key == GLFW.GLFW_KEY_PAGE_UP || key == GLFW.GLFW_KEY_PAGE_DOWN) {
            layer = Math.clamp(layer + (key == GLFW.GLFW_KEY_PAGE_UP ? 1 : -1), minY, maxY);
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    @Override public void render(GuiGraphics g, int mx, int my, float partial) {
        hover = null;
        layer = Math.clamp(layer, minY, maxY);
        below.active = layer > minY;
        above.active = layer < maxY;
        mirror.active = sheet.getBoolean("canMirror");
        mirror.setMessage(tr(sheet.getBoolean("mirror") ? "mirrored" : "mirror"));
        group.active = counts.length > 1;
        group.setMessage(counts.length == 0 ? tr("fixed") : tr("group", segment + 1, counts[segment]));
        less.active = counts.length > 0 && counts[segment] > sheet.getIntArray("min")[segment];
        more.active = counts.length > 0 && counts[segment] < sheet.getIntArray("max")[segment];
        GuiDraw.panel(g, x, y, w, h);
        g.drawString(font, font.plainSubstrByWidth(Component.translatable(sheet.getString("block")).getString(), split - 15),
                x + 8, y + 9, GuiDraw.TEXT, false);
        g.drawString(font, tr("missing"), x + split + 3, y + 9, GuiDraw.TEXT, false);
        g.drawCenteredString(font, "Y " + (layer - minY + 1) + "/" + (maxY - minY + 1), x + w - 56, y + 27, GuiDraw.LIGHT);
        GuiDraw.inset(g, x + 7, y + 43, split - 11, h - 86, 0xFF19344A);
        for (var cell : cells) {
            if (cell.p.getY() != layer) continue;
            int cx = px(cell), cy = py(cell);
            int color = cell.obstacle ? 0xFFA94333 : cell.done ? 0xFF34664A : cell.editable ? 0xFF4196AF : 0xFF4A5562;
            if (cell.block.defaultBlockState().isAir() && !cell.editable && !cell.obstacle) continue;
            g.fill(cx, cy, cx + scale, cy + scale, color);
            if (scale >= 5) g.fill(cx + 1, cy + 1, cx + scale - 1, cy + scale - 1, 0x55000000);
            if (cell.editable && scale > 3) g.fill(cx, cy, cx + scale, cy + 1, 0xFF65EBFF);
            if (scale >= 7) {
                g.pose().pushPose();
                g.pose().translate(cx + 1, cy + 1, 0);
                float s = (scale - 2) / 16f;
                g.pose().scale(s, s, 1);
                g.renderItem(cell.block.asItem().getDefaultInstance(), 0, 0);
                g.pose().popPose();
            }
            if (hit(cell, mx, my)) {
                hover = cell.block.getName().copy().append(" · " + cell.p.toShortString());
                if (cell.editable) hover = hover.copy().append(" · ").append(tr("cycle"));
            }
        }
        int rows = Math.max(1, (h - 86) / 12);
        scroll = Math.clamp(scroll, 0, Math.max(0, bill.size() - rows));
        for (int i = scroll; i < Math.min(bill.size(), scroll + rows); i++) {
            int ty = y + 46 + (i - scroll) * 12;
            String s = bill.get(i).getString();
            g.drawString(font, font.plainSubstrByWidth(s, w - split - 13), x + split + 3, ty,
                    s.startsWith("!") ? 0xFF972F18 : GuiDraw.TEXT, false);
            if (mx >= x + split && mx < x + w && my >= ty && my < ty + 12) hover = bill.get(i);
        }
        g.drawString(font, font.plainSubstrByWidth(tr("help").getString(), w - 17), x + 8, y + h - 37, GuiDraw.TEXT, false);
        super.render(g, mx, my, partial);
        if (hover != null) g.renderTooltip(font, hover, mx, my);
    }

    @Override public void renderBackground(GuiGraphics g, int mx, int my, float partial) {}
}
