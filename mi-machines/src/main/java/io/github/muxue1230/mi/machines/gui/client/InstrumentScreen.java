package io.github.muxue1230.mi.machines.gui.client;

import io.github.muxue1230.mi.machines.gui.InstrumentMenu;
import io.github.muxue1230.mi.multiblock.blueprint.BlueprintClient;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import java.util.ArrayDeque;
import java.util.Locale;

/** Two local traces in game ticks. No history is saved on the device or the server. */
final class InstrumentScreen extends AbstractContainerScreen<InstrumentMenu> {
    private static final int PAPER = 0xFFE0EBE8, MUTED = 0xFF9DAFAF, A = 0xFF80E9BF, B = 0xFFFFC46D;
    private final ArrayDeque<CompoundTag> samples = new ArrayDeque<>();
    private int channel, second = 1, window = 120;
    private boolean hold;
    private Button locate, page;
    private int start;

    InstrumentScreen(InstrumentMenu menu, Inventory inv, Component title) {
        super(menu, inv, title);
        imageWidth = 298;
        imageHeight = 210;
        inventoryLabelY = 500;
    }

    private static Component tr(String key, Object... args) {
        return Component.translatable("mi.probe." + key, args);
    }

    private Button button(int x, int w, Component text, Button.OnPress action) {
        return addRenderableWidget(Button.builder(text, action).bounds(leftPos + x, topPos + 182, w, 19).build());
    }

    @Override protected void init() {
        super.init();
        if (menu.scope()) {
            button(9, 34, Component.literal("A ›"), b -> channel = cycle(channel));
            button(45, 34, Component.literal("B ›"), b -> second = cycle(second));
            button(81, 53, Component.literal(window + " t"), b -> {
                window = window == 120 ? 40 : window == 40 ? 240 : 120;
                b.setMessage(Component.literal(window + " t"));
            });
            button(136, 65, tr(hold ? "resume" : "hold"), b -> {
                hold = !hold;
                if (!hold) samples.clear();
                b.setMessage(tr(hold ? "resume" : "hold"));
            });
        }
        if (!menu.scope()) page = button(9, 76, tr("more"), b -> start = start + 12 >= shown().getInt("n") ? 0 : start + 12);
        locate = button(204, 85, tr("pin"), b -> {
            if (minecraft.level != null && shown().contains("pin")) {
                BlueprintClient.mark(minecraft.level, BlockPos.of(shown().getLong("pin")));
                onClose();
            }
        });
        locate.active = false;
    }

    private int cycle(int n) { return (n + 1) % Math.max(1, shown().getInt("n")); }
    private CompoundTag shown() { return samples.isEmpty() ? menu.data() : samples.getLast(); }

    @Override protected void containerTick() {
        super.containerTick();
        var next = menu.data();
        if (!hold && !next.isEmpty() && (samples.isEmpty() || next.getLong("tick") != shown().getLong("tick"))) {
            samples.addLast(next);
            while (samples.size() > (menu.scope() ? 241 : 1)) samples.removeFirst();
        }
        locate.active = shown().contains("pin");
        if (page != null) {
            page.visible = shown().getInt("n") > 12;
            if (start >= shown().getInt("n")) start = 0;
        }
    }

    @Override protected void renderLabels(GuiGraphics g, int mx, int my) {}

    private String number(double value) {
        return String.format(Locale.ROOT, Math.abs(value) >= 100000 ? "%.3g" : Math.rint(value) == value ? "%.0f" : "%.2f", value);
    }

    private void text(GuiGraphics g, int x, int y, int width, String s, int color) {
        g.drawString(font, font.plainSubstrByWidth(s, width), leftPos + x, topPos + y, color, false);
    }

    private void value(GuiGraphics g, int i, int x, int y, int width, int color, String label) {
        var data = shown();
        if (i >= data.getInt("n")) return;
        String number = number(data.getDouble("v" + i)) + " " + data.getString("u" + i);
        int start = width - font.width(number);
        text(g, x, y, start - 3, label + tr("value." + data.getString("k" + i)).getString(), color);
        text(g, x + start, y, width, number, color);
    }

    @Override protected void renderBg(GuiGraphics g, float partial, int mx, int my) {
        int x = leftPos, y = topPos;
        g.fill(x, y, x + imageWidth, y + imageHeight, 0xFF263641);
        g.renderOutline(x, y, imageWidth, imageHeight, 0xFF687C83);
        g.fill(x + 5, y + 5, x + 293, y + 23, 0xFF15242B);
        text(g, 11, 10, 159, title.getString(), PAPER);
        String pos = menu.pos().toShortString();
        text(g, 285 - font.width(pos), 10, 136, pos, MUTED);
        var data = shown();
        if (data.isEmpty()) return;
        text(g, 11, 30, 277, tr("state." + data.getString("state")).getString(), B);
        if (menu.scope()) {
            int n = Math.max(1, data.getInt("n"));
            channel %= n;
            second %= n;
            String selected = data.getString("k" + channel);
            String other = data.getString("k" + second);
            value(g, channel, 12, 46, 274, A, "A  ");
            value(g, second, 12, 58, 274, B, "B  ");
            g.fill(x + 9, y + 71, x + 289, y + 154, 0xFF091920);
            for (int i = 0; i < 11; i++) g.vLine(x + 11 + i * 27, y + 72, y + 152, 0xFF19353C);
            for (int i = 0; i < 5; i++) g.hLine(x + 10, x + 287, y + 74 + i * 19, 0xFF19353C);
            g.hLine(x + 10, x + 287, y + 112, 0xFF41606A);
            trace(g, selected, A, 92);
            trace(g, other, B, 133);
            if (mx >= x + 11 && mx <= x + 286 && my >= y + 72 && my < y + 154) {
                long tick = data.getLong("tick") - window + Math.round((mx - x - 11) * window / 275.0);
                CompoundTag at = null;
                for (var sample : samples) if (sample.getLong("tick") <= tick) at = sample;
                if (at != null && tick - at.getLong("tick") <= 5) {
                    g.vLine(mx, y + 72, y + 153, PAPER);
                    String a = number(get(at, selected)) + " " + data.getString("u" + channel);
                    String b = number(get(at, other)) + " " + data.getString("u" + second);
                    text(g, 11, 163, 277, (at.getLong("tick") - data.getLong("tick")) + " t   A  " + a + "   B  " + b, PAPER);
                    return;
                }
            }
        } else {
            for (int i = 0; i < Math.min(12, data.getInt("n") - start); i++) {
                int dy = 46 + (i % 6) * 18, dx = i < 6 ? 10 : 151;
                g.fill(x + dx, y + dy, x + dx + 137, y + dy + 16, 0xFF162932);
                value(g, start + i, dx + 4, dy + 4, 129, i == 0 ? A : PAPER, "");
            }
        }
        String pin = data.contains("pin") ? tr("target", BlockPos.of(data.getLong("pin")).toShortString()).getString()
                : menu.scope() ? tr("scale").getString() : tr("live").getString();
        text(g, 11, 163, 277, pin, MUTED);
    }

    private double get(CompoundTag tag, String key) {
        for (int i = 0; i < tag.getInt("n"); i++) {
            if (tag.getString("k" + i).equals(key)) return tag.getDouble("v" + i);
        }
        return Double.NaN;
    }

    private void trace(GuiGraphics g, String key, int color, int center) {
        long first = shown().getLong("tick") - window;
        double range = 1;
        for (var tag : samples) {
            if (tag.getLong("tick") < first) continue;
            double v = get(tag, key);
            if (Double.isFinite(v)) range = Math.max(range, Math.abs(v));
        }
        int px = -1, py = 0;
        long prev = 0;
        for (var tag : samples) {
            long tick = tag.getLong("tick");
            if (tick < first) continue;
            double v = get(tag, key);
            if (!Double.isFinite(v)) { px = -1; continue; }
            int x = leftPos + 11 + (int) ((tick - first) * 275 / window);
            int y = topPos + center - (int) Math.round(v / range * 17);
            if (px >= 0 && tick - prev <= 5) {
                g.hLine(px, x, py, color);
                g.vLine(x, Math.min(py, y) - 1, Math.max(py, y) + 1, color);
            } else g.fill(x, y, x + 2, y + 2, color);
            px = x;
            py = y;
            prev = tick;
        }
    }
}
