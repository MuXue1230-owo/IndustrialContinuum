package io.github.muxue1230.mi.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.muxue1230.mi.api.MiConstants;
import io.github.muxue1230.mi.multiblock.blueprint.BlueprintClient;
import io.github.muxue1230.mi.multiblock.blueprint.BlueprintPayload;
import io.github.muxue1230.mi.platform.MiPlatform;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;

/**
 * 建造投影的客户端显示：缺的格子画小号虚影方块和青色框，放错的格子画红框；
 * 准星对准放错或缺的格子时，动作栏写出应放什么、现在是什么（错误全息）。
 */
@EventBusSubscriber(modid = MiConstants.MOD_ID, value = Dist.CLIENT)
public final class BlueprintRenderer {
    private static final double MAX_DIST_SQ = 96 * 96;
    private static boolean handlerSet;

    private BlueprintRenderer() {}

    static void init() {
        if (handlerSet) return;
        handlerSet = true;
        MiPlatform.get().setClientHandler(BlueprintPayload.TYPE, BlueprintClient::accept);
        MiPlatform.get().setClientHandler(io.github.muxue1230.mi.multiblock.blueprint.BlueprintEditor.Sheet.TYPE,
                BlueprintScreen::receive);
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) return;
        BlueprintPayload p = BlueprintClient.current();
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        var port = BlueprintClient.marked(mc.level);
        boolean plan = p != null && holdingBlueprint(mc);
        if (!plan && port == null) return;
        Vec3 cam = event.getCamera().getPosition();
        PoseStack pose = event.getPoseStack();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        float pulse = 0.5f + 0.25f * (float) Math.sin((mc.level.getGameTime() + event.getPartialTick().getGameTimeDeltaPartialTick(false)) * 0.2);
        if (port != null && port.distToCenterSqr(cam) <= MAX_DIST_SQ) {
            var box = new AABB(port).inflate(0.018 + pulse * 0.03).move(-cam.x, -cam.y, -cam.z);
            LevelRenderer.renderLineBox(pose, buffers.getBuffer(RenderType.lines()), box, 1, 0.72f, 0.08f, 1);
            buffers.endBatch(RenderType.lines());
        }
        if (!plan) return;
        for (BlueprintPayload.Ghost g : p.ghosts()) {
            if (g.pos().distToCenterSqr(cam) > MAX_DIST_SQ) continue;
            BlockState now = mc.level.getBlockState(g.pos());
            boolean wrong = !now.isAir();
            pose.pushPose();
            pose.translate(g.pos().getX() - cam.x, g.pos().getY() - cam.y, g.pos().getZ() - cam.z);
            if (!wrong && g.stateId() != 0) {
                BlockState ghost = Block.stateById(g.stateId());
                pose.pushPose();
                pose.translate(0.25, 0.25, 0.25);
                pose.scale(0.5f, 0.5f, 0.5f);
                mc.getBlockRenderer().renderSingleBlock(ghost, pose, buffers, 0xF000F0, OverlayTexture.NO_OVERLAY);
                pose.popPose();
            }
            VertexConsumer lines = buffers.getBuffer(RenderType.lines());
            AABB box = new AABB(0.02, 0.02, 0.02, 0.98, 0.98, 0.98);
            if (wrong) LevelRenderer.renderLineBox(pose, lines, box, 1f, 0.15f, 0.15f, 1f);
            else LevelRenderer.renderLineBox(pose, lines, box, 0.3f, 0.85f, 1f, pulse);
            pose.popPose();
        }
        buffers.endBatch();
    }

    private static final int PER_PAGE = 4;
    private static int page;
    private static int pages;
    private static BlueprintPayload counted;

    @SubscribeEvent
    public static void scroll(net.neoforged.neoforge.client.event.InputEvent.MouseScrollingEvent event) {
        var mc = Minecraft.getInstance();
        if (mc.player == null || !mc.player.isShiftKeyDown() || mc.screen != null || mc.options.hideGui
                || !mc.player.getMainHandItem().is(io.github.muxue1230.mi.machines.MiItems.FIRST_STEEL_PLAN.get())
                || event.getScrollDeltaY() == 0) return;
        if (turnPage(event.getScrollDeltaY() < 0 ? 1 : -1)) event.setCanceled(true);
    }

    static boolean turnPage(int delta) {
        if (counted == null || counted != BlueprintClient.current() || pages <= 1) return false;
        page = Math.floorMod(page + delta, pages);
        rows = java.util.List.of();
        return true;
    }
    private static java.util.List<Component> rows = java.util.List.of();

    /** Count once per server update. The highlighted material list is for this slice, progress for the whole plan. */
    @SubscribeEvent
    public static void materials(RenderGuiEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        BlueprintPayload p = BlueprintClient.current();
        if (p == null || mc.player == null || mc.level == null || mc.screen != null || mc.options.hideGui
                || !mc.player.isHolding(io.github.muxue1230.mi.machines.MiItems.FIRST_STEEL_PLAN.get())
                || !mc.level.isLoaded(p.controller())) {
            counted = null;
            return;
        }
        if (counted != p || rows.isEmpty()) {
            if (counted == null || counted.layer() != p.layer() || !counted.controller().equals(p.controller())) page = 0;
            counted = p;
            var counts = new java.util.LinkedHashMap<Block, Integer>();
            int blocked = 0;
            for (var g : p.ghosts()) {
                if (g.wrong()) blocked++;
                if (g.stateId() != 0) counts.merge(Block.stateById(g.stateId()).getBlock(), 1, Integer::sum);
            }
            var entries = new java.util.ArrayList<Component>();
            Component layer = p.layer() < 0 ? Component.translatable("mi.steel_plan.all")
                    : Component.translatable("mi.steel_plan.slice", p.layer() + 1);
            entries.add(Component.translatable("mi.steel_plan.status", layer, p.done(), p.total()));
            if (blocked > 0) entries.add(Component.translatable("mi.steel_plan.blocked", blocked).withStyle(ChatFormatting.RED));
            pages = Math.max(1, Math.ceilDiv(counts.size(), PER_PAGE));
            page = Math.min(page, pages - 1);
            counts.entrySet().stream().sorted(java.util.Map.Entry.<Block, Integer>comparingByValue().reversed())
                    .skip((long) page * PER_PAGE).limit(PER_PAGE).forEach(e -> entries.add(Component.literal(e.getValue() + " × ").withStyle(ChatFormatting.AQUA)
                            .append(e.getKey().getName().withStyle(ChatFormatting.WHITE))));
            if (pages > 1) entries.add(Component.translatable("mi.steel_plan.more", page + 1, pages)
                    .withStyle(ChatFormatting.GRAY));
            if (p.ghosts().isEmpty()) entries.add(Component.translatable(p.done() == p.total() ?
                    "mi.steel_plan.ready" : "mi.steel_plan.next").withStyle(ChatFormatting.GREEN));
            rows = java.util.List.copyOf(entries);
        }
        var gui = event.getGuiGraphics();
        int width = Math.min(gui.guiWidth() - 26, rows.stream().mapToInt(mc.font::width).max().orElse(0));
        int x = 7, y = 7, step = mc.font.lineHeight + 3;
        gui.fill(x - 3, y - 3, x + width + 5, y + step * rows.size(), 0xC0121F2B);
        gui.fill(x - 3, y - 3, x - 1, y + step * rows.size(), 0xFF77CACC);
        for (var row : rows) {
            gui.drawString(mc.font, mc.font.width(row) <= width
                    ? row.getVisualOrderText() : net.minecraft.locale.Language.getInstance().getVisualOrder(mc.font.substrByWidth(row, width)),
                    x + 1, y, row == rows.getFirst() ? 0xFFEBBD : 0xFFFFFF);
            y += step;
        }
    }

    @SubscribeEvent
    public static void onLogout(net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent.LoggingOut event) {
        counted = null;
        rows = java.util.List.of();
        BlueprintClient.accept(BlueprintPayload.clear());
    }

    private static Component expected(BlueprintPayload.Ghost g) {
        if (g.stateId() == 0) return "minecraft:air".equals(g.expected()) ?
                Component.translatable("mi.steel_plan.air") : Component.literal(g.expected());
        var state = Block.stateById(g.stateId());
        if (state.getBlock() instanceof io.github.muxue1230.mi.logistics.port.PortBlock)
            return state.getBlock().getName();
        for (var prop : java.util.List.of(BlockStateProperties.HORIZONTAL_FACING, BlockStateProperties.FACING)) {
            if (state.hasProperty(prop))
                return Component.translatable("mi.steel_plan.facing", state.getBlock().getName(),
                        Component.translatable("mi.direction." + state.getValue(prop).getName()));
        }
        return state.getBlock().getName();
    }

    @SubscribeEvent
    public static void hologram(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        BlueprintPayload p = BlueprintClient.current();
        if (p == null || mc.level == null || mc.player == null || !holdingBlueprint(mc) || mc.level.getGameTime() % 5 != 0) return;
        HitResult hit = mc.hitResult;
        if (!(hit instanceof BlockHitResult bh) || hit.getType() != HitResult.Type.BLOCK) return;
        for (BlueprintPayload.Ghost g : p.ghosts()) {
            boolean target = g.pos().equals(bh.getBlockPos()) || g.pos().equals(bh.getBlockPos().relative(bh.getDirection()));
            if (!target) continue;
            Component expected = expected(g);
            BlockState now = mc.level.getBlockState(g.pos());
            Component msg = now.isAir()
                    ? Component.translatable("mi.blueprint.missing", expected).withStyle(ChatFormatting.AQUA)
                    : Component.translatable("mi.blueprint.wrong", expected, now.getBlock().getName()).withStyle(ChatFormatting.RED);
            mc.player.displayClientMessage(msg, true);
            return;
        }
    }

    private static boolean holdingBlueprint(Minecraft mc) {
        if (mc.player == null) return false;
        var factory = io.github.muxue1230.mi.machines.MiItems.FACTORY_BLUEPRINT.get();
        return mc.player.isHolding(s -> s.getItem() instanceof io.github.muxue1230.mi.multiblock.item.BlueprintItem || s.is(factory));
    }
}
