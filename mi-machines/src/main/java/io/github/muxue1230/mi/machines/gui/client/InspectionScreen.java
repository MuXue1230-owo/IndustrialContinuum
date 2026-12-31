package io.github.muxue1230.mi.machines.gui.client;

import io.github.muxue1230.mi.core.config.MiClientConfig;
import io.github.muxue1230.mi.machines.gui.FacilityMenu;
import io.github.muxue1230.mi.multiblock.blueprint.BlueprintClient;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

/** The original menu stays open, so the server owns the viewer, distance and current inventory. */
final class InspectionScreen extends Screen {
    private final FacilityScreen parent;
    private final FacilityMenu menu;
    private int x, y, w, h, visible, offset;
    private boolean ports;
    private Button prev, next, pin, auto, tab, feed;

    InspectionScreen(FacilityScreen parent) {
        super(tr("title"));
        this.parent = parent;
        this.menu = parent.getMenu();
    }

    private static Component tr(String key, Object... args) { return Component.translatable("mi.check." + key, args); }
    private CompoundTag report() { return menu.data().getCompound("inspection"); }
    private ListTag rows() { return report().getList(ports ? "ports" : "rows", Tag.TAG_COMPOUND); }
    private void send(int id) {
        if (minecraft.gameMode != null) minecraft.gameMode.handleInventoryButtonClick(menu.containerId, id);
    }

    private Button action(Component label, int dx, int dy, int length, Runnable act) {
        return addRenderableWidget(Button.builder(label, b -> act.run()).bounds(x + dx, y + dy, length, 16).build());
    }

    @Override protected void init() {
        w = Math.min(386, width - 12);
        h = Math.min(266, height - 12);
        x = (width - w) / 2;
        y = (height - h) / 2;
        visible = Math.max(1, (h - 90) / 15);
        prev = action(Component.literal("<"), 7, 23, 17, () -> browse(-1));
        next = action(Component.literal(">"), w - 24, 23, 17, () -> browse(1));
        feed = action(tr("hold"), 7, h - 23, 116,
                () -> send(report().getBoolean("hold") ? FacilityMenu.RESUME_FEED : FacilityMenu.HOLD_FEED));
        feed.visible = false;
        pin = action(tr("pin"), 7, h - 23, 74, () -> send(FacilityMenu.PIN));
        auto = action(tr("auto"), 84, h - 23, 64, () -> send(FacilityMenu.AUTO));
        tab = action(tr("ports"), w - 148, h - 23, 79, () -> { ports = !ports; offset = 0; });
        action(tr("back"), w - 66, h - 23, 59, this::onClose);
    }

    @Override public boolean isPauseScreen() { return false; }

    @Override public void tick() {
        if (minecraft.player == null || minecraft.player.containerMenu != menu) {
            minecraft.setScreen(null);
        } else if (!"formed".equals(menu.data().getString("state"))) onClose();
    }

    @Override public void onClose() {
        send(FacilityMenu.BACK);
        minecraft.setScreen(parent);
    }

    private void browse(int direction) {
        if (report().contains("knob")) {
            send(direction > 0 ? FacilityMenu.MORE : FacilityMenu.LESS);
            return;
        }
        if (ports || report().getInt("total") <= 1) return;
        offset = 0;
        send(direction > 0 ? FacilityMenu.NEXT : FacilityMenu.PREVIOUS);
    }

    @Override public boolean keyPressed(int key, int scan, int mods) {
        switch (key) {
            case GLFW.GLFW_KEY_D -> onClose();
            case GLFW.GLFW_KEY_LEFT -> browse(-1);
            case GLFW.GLFW_KEY_RIGHT -> browse(1);
            case GLFW.GLFW_KEY_PAGE_DOWN -> offset += visible;
            case GLFW.GLFW_KEY_PAGE_UP -> offset -= visible;
            default -> { return super.keyPressed(key, scan, mods); }
        }
        return true;
    }

    @Override public boolean mouseScrolled(double mx, double my, double dx, double dy) {
        offset -= (int) Math.signum(dy);
        return true;
    }

    private int rowAt(double mx, double my) {
        if (mx < x + 8 || mx >= x + w - 8 || my < y + 55 || my >= y + 55 + visible * 15) return -1;
        int index = offset + (int) (my - y - 55) / 15;
        return index >= rows().size() ? -1 : index;
    }

    @Override public boolean mouseClicked(double mx, double my, int button) {
        int i = rowAt(mx, my);
        if (ports && i >= 0 && button == 0 && minecraft.level != null) {
            BlueprintClient.mark(minecraft.level, BlockPos.of(rows().getCompound(i).getLong("pos")));
            minecraft.player.closeContainer();
            return true;
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override public void render(GuiGraphics g, int mx, int my, float partial) {
        var view = report();
        int count = view.getInt("total");
        if (!view.isEmpty() && count == 0) ports = true;
        boolean pinned = view.getInt("pin") > 0;
        boolean isPin = pinned && view.getInt("pin") == view.getInt("index");
        boolean tune = view.contains("knob");
        pin.visible = auto.visible = !ports && count > 0;
        feed.visible = ports && view.contains("in_flight");
        if (feed.visible) feed.setMessage(tr(view.getBoolean("hold") ? "resume" : "hold"));
        prev.visible = next.visible = tune || pin.visible;
        prev.active = tune ? view.getDouble("value") > 0 : count > 1;
        next.active = tune ? view.getDouble("value") < view.getDouble("max") : count > 1;
        prev.setMessage(Component.literal(tune ? "−" : "<"));
        next.setMessage(Component.literal(tune ? "+" : ">"));
        tab.active = count > 0;
        tab.setMessage(tr(ports ? "recipes" : "ports"));
        pin.active = !isPin;
        pin.setMessage(tr(isPin ? "pinned" : "pin"));
        auto.active = pinned;
        var list = rows();
        offset = Math.clamp(offset, 0, Math.max(0, list.size() - visible));
        GuiDraw.panel(g, x, y, w, h);
        g.drawString(font, title, x + 9, y + 9, GuiDraw.TEXT, false);
        String page = (list.isEmpty() ? 0 : offset + 1) + "–" + Math.min(offset + visible, list.size()) + " / " + list.size();
        g.drawString(font, page, x + w - 10 - font.width(page), y + 9, GuiDraw.TEXT, false);
        var heading = ports ? tr("locate").getString() : view.isEmpty() ? "…" :
                view.getInt("index") + "/" + count + "  " + view.getString("id");
        if (tune) {
            var key = view.getString("knob").toLowerCase(java.util.Locale.ROOT);
            String number = java.math.BigDecimal.valueOf(view.getDouble("value")).stripTrailingZeros().toPlainString();
            heading = tr(key, number).getString();
        }
        g.drawCenteredString(font, font.plainSubstrByWidth(heading, w - 54), x + w / 2, y + 27, 0xFFFFFFFF);
        String hint = ports ? tr("position").getString() :
                tr(view.getBoolean("current") ? "current" : "preview", view.getInt("batches")).getString()
                        + " · " + (pinned ? "#" + view.getInt("pin") : tr("auto").getString()) + " · " + view.getInt("duration") + " t";
        if (view.contains("in_flight")) hint = tr("in_flight", view.getInt("in_flight")).getString() + " · " +
                (ports ? tr("position").getString() : tr("ports_feed").getString() + " · " + view.getInt("duration") + " t");
        if (tune) hint = "REFLUX".equals(view.getString("knob"))
                ? tr("stages", view.getInt("stages"), view.getInt("active")).getString() : tr("governor").getString();
        g.drawString(font, font.plainSubstrByWidth(hint, w - 18), x + 10, y + 43, GuiDraw.TEXT, false);
        GuiDraw.inset(g, x + 7, y + 54, w - 14, visible * 15 + 2, 0xFF242923);
        int hover = rowAt(mx, my);
        String tip = null;
        for (int i = offset; i < Math.min(list.size(), offset + visible); i++) {
            int ty = y + 55 + (i - offset) * 15;
            var row = list.getCompound(i);
            boolean ok = ports || row.getBoolean("ok");
            if (hover == i || (i & 1) == 1)
                g.fill(x + 8, ty, x + w - 8, ty + 15, hover == i ? 0xFF495648 : 0xFF30372F);
            String name, value;
            if (ports) {
                name = Component.translatable(row.getString("block")).getString();
                value = BlockPos.of(row.getLong("pos")).toShortString();
            } else {
                var label = Component.Serializer.fromJson(row.getString("name"), minecraft.level.registryAccess());
                name = label == null ? "?" : label.getString();
                value = MiClientConfig.convertUnits(row.getString("v"));
            }
            int ink = ports ? 0xFFABDEFF : ok ? 0xFFAFF1A4 : 0xFFFFAB87;
            String fit = font.plainSubstrByWidth(value, w * 3 / 5);
            int vx = x + w - 13 - font.width(fit);
            g.drawString(font, ports ? "◆" : ok ? "✓" : "!", x + 12, ty + 3, ink, false);
            g.drawString(font, font.plainSubstrByWidth(name, vx - x - 29), x + 24, ty + 3, 0xFFF2F3EA, false);
            g.drawString(font, fit, vx, ty + 3, ink, false);
            if (hover == i) tip = name + "  " + value;
        }
        if (list.size() > visible) {
            int line = visible * 15;
            int sy = y + 55 + line * offset / list.size();
            g.fill(x + w - 10, sy, x + w - 8, sy + line * visible / list.size(), GuiDraw.LIGHT);
        }
        super.render(g, mx, my, partial);
        if (tip != null) g.renderTooltip(font, Component.literal(tip), mx, my);
        else if (my >= y + 23 && my < y + 39 && mx >= x + 24 && mx < x + w - 24)
            g.renderTooltip(font, Component.literal(heading), mx, my);
    }

    @Override public void renderBackground(GuiGraphics g, int mx, int my, float partial) {}
}
