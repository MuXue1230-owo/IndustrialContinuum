package io.github.muxue1230.mi.multiblock.item;

import io.github.muxue1230.mi.multiblock.block.ControllerBlock;
import io.github.muxue1230.mi.multiblock.block.ControllerBlockEntity;
import io.github.muxue1230.mi.multiblock.blueprint.BlueprintPayload;
import io.github.muxue1230.mi.multiblock.blueprint.BlueprintPlan;
import io.github.muxue1230.mi.multiblock.definition.StructureDefinition;
import io.github.muxue1230.mi.platform.MiPlatform;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 工程蓝图（框架规格 7.2）：右键控制器投影整个结构，缺的格子显示成小号的虚影方块，放错的格子画红框
 * （准星对准时动作栏写出应放什么、现在是什么）。右键空气逐层切换，潜行右键空气关闭投影。
 */
public class BlueprintItem extends Item {
    /** Printed plans supply geometry only. A projection never stores a player, world or block entity. */
    @FunctionalInterface
    protected interface Drawing {
        List<BlueprintPlan.Planned> inspect(ServerPlayer player, BlockPos origin);
    }

    private record Projection(ResourceKey<Level> dimension, BlockPos controller, int layer, Drawing drawing) {}

    private static final Map<UUID, Projection> ACTIVE = new ConcurrentHashMap<>();
    private record Delivery(BlueprintPayload packet, long tick) {}
    // Only live players retain the last packet. A reconnect or a new projection always sends a fresh copy.
    private static final Map<ServerPlayer, Delivery> DELIVERED = new java.util.WeakHashMap<>();
    static final int REFRESH = 10;
    // -1 is a real layer below a controller, e.g. the floor of a brick furnace.
    private static final int ALL = Integer.MIN_VALUE;

    public BlueprintItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResult useOn(UseOnContext ctx) {
        Level level = ctx.getLevel();
        if (!(level.getBlockState(ctx.getClickedPos()).getBlock() instanceof ControllerBlock)) return InteractionResult.PASS;
        if (level.isClientSide) return InteractionResult.SUCCESS;
        if (ctx.getPlayer() instanceof ServerPlayer sp) {
            if (sp.isSecondaryUseActive()) {
                io.github.muxue1230.mi.multiblock.blueprint.BlueprintEditor.open(sp, ctx.getClickedPos());
            } else project(sp, ctx.getClickedPos());
        }
        return InteractionResult.CONSUME;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (level.isClientSide) return InteractionResultHolder.success(stack);
        if (!(player instanceof ServerPlayer sp)) return InteractionResultHolder.pass(stack);
        Projection p = ACTIVE.get(sp.getUUID());
        if (p == null) return InteractionResultHolder.pass(stack);
        if (sp.isSecondaryUseActive()) {
            ACTIVE.remove(sp.getUUID());
            DELIVERED.remove(sp);
            MiPlatform.get().sendToPlayer(sp, BlueprintPayload.clear());
            sp.displayClientMessage(Component.translatable("mi.blueprint.cleared"), true);
            return InteractionResultHolder.consume(stack);
        }
        // 逐层：全部 → 最底层 → … → 最顶层 → 全部
        int[] range = layerRange(sp, p);
        int next = p.layer() == ALL ? range[0] : p.layer() + 1;
        if (next > range[1]) next = ALL;
        ACTIVE.put(sp.getUUID(), new Projection(p.dimension(), p.controller(), next, p.drawing()));
        sp.displayClientMessage(next == ALL ? Component.translatable("mi.blueprint.all_layers")
                : Component.translatable("mi.blueprint.layer", next - range[0] + 1, range[1] - range[0] + 1), true);
        send(sp, false);
        return InteractionResultHolder.consume(stack);
    }

    @Override
    public void inventoryTick(ItemStack stack, Level level, Entity entity, int slot, boolean selected) {
        if (level.isClientSide || !(entity instanceof ServerPlayer sp) || level.getGameTime() % REFRESH != 0) return;
        if (!selected && sp.getOffhandItem() != stack) return;
        if (!selected && sp.getMainHandItem().getItem() instanceof BlueprintItem) return;
        if (ACTIVE.containsKey(sp.getUUID())) send(sp, false);
    }

    private static int[] layerRange(ServerPlayer sp, Projection p) {
        int lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE;
        for (BlueprintPlan.Planned c : plan(sp, p)) {
            lo = Math.min(lo, c.layer());
            hi = Math.max(hi, c.layer());
        }
        return lo > hi ? new int[]{0, 0} : new int[]{lo, hi};
    }

    private static List<BlueprintPlan.Planned> plan(ServerPlayer sp, Projection p) {
        ServerLevel level = sp.serverLevel();
        if (!level.dimension().equals(p.dimension()) || !level.isLoaded(p.controller())) return List.of();
        if (p.drawing() != null) return p.drawing().inspect(sp, p.controller());
        if (!(level.getBlockEntity(p.controller()) instanceof ControllerBlockEntity be)) return List.of();
        StructureDefinition def = BlueprintPlan.definitionFor(be).orElse(null);
        return def == null ? List.of() : BlueprintPlan.plan(level, be, def);
    }

    public static void project(ServerPlayer sp, BlockPos pos) {
        project(sp, pos, null);
    }

    protected static void project(ServerPlayer sp, BlockPos pos, Drawing drawing) {
        ACTIVE.put(sp.getUUID(), new Projection(sp.level().dimension(), pos.immutable(), drawing == null ? ALL : 0, drawing));
        send(sp, true);
    }

    public static void clearProjects() {
        ACTIVE.clear();
        DELIVERED.clear();
    }

    /** 把投影发给玩家；控制器没了就关闭投影。 */
    static void send(ServerPlayer sp, boolean announce) {
        Projection p = ACTIVE.get(sp.getUUID());
        if (p == null) return;
        List<BlueprintPlan.Planned> cells = plan(sp, p);
        if (cells.isEmpty()) {
            ACTIVE.remove(sp.getUUID());
            DELIVERED.remove(sp);
            MiPlatform.get().sendToPlayer(sp, BlueprintPayload.clear());
            return;
        }
        int done = 0, total = cells.size();
        List<BlueprintPayload.Ghost> ghosts = new ArrayList<>();
        for (BlueprintPlan.Planned c : cells) {
            if (c.ok()) {
                done++;
                continue;
            }
            // Obstructed clearances are warnings on a printed plan, never building materials.
            if (p.drawing() != null && c.matcher() instanceof io.github.muxue1230.mi.multiblock.definition.BlockMatcher.Air)
                total--;
            if (p.layer() != ALL && c.layer() != p.layer()) continue;
            if (!sp.serverLevel().isLoaded(c.pos())) continue;
            boolean wrong = !sp.serverLevel().getBlockState(c.pos()).isAir();
            int id = c.suggestion() == null ? 0 : Block.getId(c.suggestion());
            if (ghosts.size() < 4096) ghosts.add(new BlueprintPayload.Ghost(c.pos(), id, wrong, c.matcher().describe()));
        }
        var packet = new BlueprintPayload(p.controller(), p.layer(), total, done, ghosts);
        long now = sp.serverLevel().getGameTime();
        var previous = DELIVERED.get(sp);
        if (!announce && previous != null && now >= previous.tick() && now - previous.tick() < 100
                && previous.packet().equals(packet)) return;
        MiPlatform.get().sendToPlayer(sp, packet);
        DELIVERED.put(sp, new Delivery(packet, now));
        if (announce) {
            sp.displayClientMessage(Component.translatable("mi.blueprint.projecting", done, total)
                    .withStyle(ChatFormatting.AQUA), true);
        }
    }
}
