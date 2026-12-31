package io.github.muxue1230.mi.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.github.muxue1230.mi.machines.control.plc.DotMatrixBlock.Panel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;

/** A single texture and quad per receiver, even when the wall crosses a section edge. */
final class MatrixRenderer implements BlockEntityRenderer<Panel> {
    @Override public AABB getRenderBoundingBox(Panel panel) {
        var pos = panel.getBlockPos();
        if (!panel.wall() || panel.columns() == 0) return new AABB(pos);
        return new AABB(pos).minmax(new AABB(pos.relative(panel.right(), panel.columns() - 1).above(panel.rows() - 1)));
    }

    @Override public void render(Panel panel, float partialTick, PoseStack stack, MultiBufferSource buffers,
                                 int light, int overlay) {
        if (!panel.frame().connected()) return;
        var facing = panel.getBlockState().getValue(BlockStateProperties.HORIZONTAL_FACING);
        // The text pipeline samples full-bright RGB without the directional entity lighting.
        // Posed geometry and normal depth testing still keep the display behind obstructions.
        var vertices = buffers.getBuffer(RenderType.text(MatrixTexture.get(panel)));
        stack.pushPose();
        stack.translate(.5, .5, .5);
        stack.mulPose(Axis.YP.rotationDegrees(180 - facing.toYRot()));
        if (panel.wall()) {
            // The tile glass is flush at z=10/16. Centre the largest 16:9 image with a half-unit reveal.
            float width = Math.min(panel.columns() - 1 / 16f, (panel.rows() - 1 / 16f) * 16 / 9f);
            stack.translate((1 - panel.columns()) * .5, (panel.rows() - 1) * .5, 2 / 16.0 - .002);
            stack.scale(width, width, 1);
        } else {
            stack.translate(0, 1 / 16.0, -.486);
            stack.scale(.875f, .875f, 1);
        }
        var pose = stack.last();
        vertex(vertices, pose, 0, 0);
        vertex(vertices, pose, 0, 1);
        vertex(vertices, pose, 1, 1);
        vertex(vertices, pose, 1, 0);
        stack.popPose();
    }

    private static void vertex(VertexConsumer buffer, PoseStack.Pose pose, float u, float v) {
        buffer.addVertex(pose, .5f - u, (.5f - v) * .5625f, 0)
                .setColor(-1).setUv(u, v).setLight(LightTexture.FULL_BRIGHT);
    }
}
