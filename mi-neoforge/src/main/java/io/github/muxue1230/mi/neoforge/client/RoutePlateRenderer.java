package io.github.muxue1230.mi.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import io.github.muxue1230.mi.api.MiConstants;
import io.github.muxue1230.mi.machines.RoutePlateBlock;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/** The lettering is painted on steel. Both the arrow and caption use the local light map. */
final class RoutePlateRenderer implements BlockEntityRenderer<RoutePlateBlock.Plate> {
    private static final RenderType ARROW = RenderType.text(MiConstants.id("textures/block/works_arrow.png"));
    private final Font font;

    RoutePlateRenderer(Font font) {
        this.font = font;
    }

    @Override public int getViewDistance() { return 32; }

    @Override public void render(RoutePlateBlock.Plate plate, float tick, PoseStack stack, MultiBufferSource buffers,
                                 int light, int overlay) {
        var state = plate.getBlockState();
        boolean wall = state.getValue(RoutePlateBlock.WALL);
        boolean arrow = plate.arrow() != 4;
        var text = plate.caption();
        if (!arrow && text.isEmpty()) return;

        stack.pushPose();
        stack.translate(.5, (wall ? 8.5 : 10.5) / 16, .5);
        stack.mulPose(Axis.YP.rotationDegrees(180 - state.getValue(BlockStateProperties.HORIZONTAL_FACING).toYRot()));
        stack.translate(0, 0, (wall ? 5 : -1) / 16.0 - .002);
        // 64 drawing units across, positive X to the reader's right, positive Y down.
        stack.scale(-1 / 64f, -1 / 64f, 1 / 64f);
        if (arrow) {
            stack.pushPose();
            stack.translate(text.isEmpty() ? 0 : -19, 0, 0);
            stack.mulPose(Axis.ZP.rotationDegrees(plate.arrow() * 90));
            float r = text.isEmpty() ? 14 : 8.5f;
            int ink = 0xff000000 | plate.ink().getTextureDiffuseColor();
            paint(stack, buffers, light, r + 1.5f, 0xffe6e7de);
            stack.translate(0, 0, -.07);
            paint(stack, buffers, light, r, ink);
            stack.popPose();
        }
        if (!text.isEmpty()) {
            stack.translate(arrow ? 10.5 : 0, 0, 0);
            float available = arrow ? 32 : 54;
            int width = font.width(text);
            if (width <= available * 1.5f) {
                float size = Math.min(1.55f, available / Math.max(1, width));
                stack.scale(size, size, size);
                font.drawInBatch(text, -width / 2f, -font.lineHeight / 2f, 0xfff0f0e7, false, stack.last().pose(),
                        buffers, Font.DisplayMode.NORMAL, 0, light);
            } else {
                int rows = Math.min(3, (int) Math.ceil(width / (available * 1.5f)));
                int wrap = Math.max((int) available, Math.ceilDiv(width, rows) + 2);
                // Do not split an otherwise legible word such as "Compressor".
                if (text.indexOf(' ') >= 0) {
                    for (String word : text.split(" ")) wrap = Math.max(wrap, Math.min((int) available * 2, font.width(word)));
                }
                var lines = font.split(net.minecraft.network.chat.Component.literal(text), wrap);
                int widest = 1;
                for (var line : lines) widest = Math.max(widest, font.width(line));
                int height = font.lineHeight * Math.max(1, lines.size());
                float size = Math.min(22f / height, available / widest);
                stack.scale(size, size, size);
                float y = -height / 2f;
                for (var line : lines) {
                    font.drawInBatch(line, -font.width(line) / 2f, y, 0xfff0f0e7, false, stack.last().pose(),
                            buffers, Font.DisplayMode.NORMAL, 0, light);
                    y += font.lineHeight;
                }
            }
        }
        stack.popPose();
    }

    private static void paint(PoseStack stack, MultiBufferSource buffers, int light, float r, int color) {
        var out = buffers.getBuffer(ARROW);
        var pose = stack.last();
        out.addVertex(pose, -r, -r, 0).setColor(color).setUv(0, 0).setLight(light);
        out.addVertex(pose, -r, r, 0).setColor(color).setUv(0, 1).setLight(light);
        out.addVertex(pose, r, r, 0).setColor(color).setUv(1, 1).setLight(light);
        out.addVertex(pose, r, -r, 0).setColor(color).setUv(1, 0).setLight(light);
    }
}
