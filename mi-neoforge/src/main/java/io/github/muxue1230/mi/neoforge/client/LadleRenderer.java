package io.github.muxue1230.mi.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.muxue1230.mi.machines.MiItems;
import io.github.muxue1230.mi.machines.transport.FreightDockBlock;
import io.github.muxue1230.mi.machines.transport.LadleView;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/** The same refractory well and metal surface under the hook and in its cradle. */
final class LadleRenderer implements BlockEntityRenderer<FreightDockBlock.Dock> {
    private static final ResourceLocation POOL = ResourceLocation.withDefaultNamespace("block/white_concrete_powder");
    private static final ResourceLocation CRUST = ResourceLocation.withDefaultNamespace("block/calcite");

    private final net.minecraft.world.item.ItemStack shell = MiItems.MOLTEN_LADLE.get().getDefaultInstance();

    @Override public void render(FreightDockBlock.Dock dock, float partial, PoseStack pose, MultiBufferSource buffers,
                                 int light, int overlay) {
        var view = dock.ladle();
        if (view.fill() < 0) return;
        pose.pushPose();
        pose.translate(.5, 11 / 16f, .5);
        pose.mulPose(com.mojang.math.Axis.YP.rotationDegrees(TransportRenderers.yaw(dock.getBlockState().getValue(BlockStateProperties.HORIZONTAL_FACING))));
        pose.scale(.75f, .75f, .75f);
        Minecraft.getInstance().getItemRenderer().renderStatic(shell,
                ItemDisplayContext.NONE, light, overlay, pose, buffers, dock.getLevel(), (int) dock.getBlockPos().asLong());
        surface(view, pose, buffers, light);
        pose.popPose();
    }

    static void surface(LadleView view, PoseStack stack, MultiBufferSource buffers, int light) {
        if (view.fill() <= 0) return;
        // The mouth spans pixels 3..13. Leave a little freeboard even at maximum charge.
        float y = (-4f + 8.5f * view.fill() / LadleView.LEVELS) / 16f;
        float r = 5 / 16f;
        float hot = view.heat() / (float) LadleView.HEAT_STEPS;
        int glow = Math.round(15 * Math.min(1, hot * 1.6f));
        int lit = LightTexture.pack(Math.max(glow, LightTexture.block(light)), LightTexture.sky(light));
        var sprite = Minecraft.getInstance().getTextureAtlas(InventoryMenu.BLOCK_ATLAS).apply(view.solid() ? CRUST : POOL);
        var pose = stack.last();
        var out = buffers.getBuffer(RenderType.solid());
        int core = tint(hot, view.solid());
        // Four cooler bands against the refractory, using a continuous patch of the same tile.
        int edge = tint(hot * .60f, view.solid());
        for (int i = 0; i < 4; i++) {
            corner(out, pose, sprite, i, r, y, 1f, edge, lit);
            corner(out, pose, sprite, i + 1, r, y, 1f, edge, lit);
            corner(out, pose, sprite, i + 1, r, y, .71f, core, lit);
            corner(out, pose, sprite, i, r, y, .71f, core, lit);
        }
        for (int i = 0; i < 4; i++) corner(out, pose, sprite, i, r, y, .71f, core, lit);
    }

    private static int tint(float hot, boolean solid) {
        // Solidification changes the surface without instantly losing all radiation.
        float scale = solid ? .70f : 1f;
        int r = Math.round(scale * Math.min(255, 105 + 420 * hot));
        int g = Math.round(scale * (108 * (1 - hot) + 230 * hot * hot));
        int b = Math.round(scale * (114 * (1 - hot) + 129 * hot * hot * hot));
        return 0xff000000 | r << 16 | g << 8 | b;
    }

    private static void corner(VertexConsumer out, PoseStack.Pose pose, net.minecraft.client.renderer.texture.TextureAtlasSprite sprite,
                               int index, float r, float y, float size, int color, int light) {
        float x = (index & 2) == 0 ? -size : size;
        float z = ((index + 1) & 2) == 0 ? -size : size;
        out.addVertex(pose, x * r, y, z * r).setColor(color)
                .setUv(sprite.getU((x + 1) * .5f), sprite.getV((z + 1) * .5f))
                .setLight(light).setNormal(pose, 0, 1, 0);
    }
}
