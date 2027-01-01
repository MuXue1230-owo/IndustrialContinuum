package io.github.muxue1230.mi.machines.blueprint;

import io.github.muxue1230.mi.multiblock.blueprint.BlueprintPlan;
import io.github.muxue1230.mi.multiblock.definition.BlockMatcher;
import io.github.muxue1230.mi.multiblock.item.BlueprintItem;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/** The same geometry drives the optional Ponder lesson, hand projection and paid builder. */
public final class FirstSteelPlanItem extends BlueprintItem {
    public FirstSteelPlanItem() { super(new Properties().stacksTo(1)); }

    private record Sheet(FactoryPlan plan, List<BlockPos> clearances) {}

    private static final class Print {
        static final Sheet SHEET = read();
    }

    public static FactoryPlan layout() { return Print.SHEET.plan(); }

    private static Sheet read() {
        // Only the fixed, bundled drawing. Never import an item tag, entity, inventory or world data.
        try (var in = FirstSteelPlanItem.class.getResourceAsStream("/assets/mi/ponder/build_first_steel.nbt")) {
            if (in == null) throw new IOException("Missing first steel drawing");
            CompoundTag root = NbtIo.readCompressed(in, NbtAccounter.create(1_048_576));
            var bounds = root.getList("size", Tag.TAG_INT);
            int width = bounds.getInt(0), height = bounds.getInt(1) - 1, depth = bounds.getInt(2);
            var palette = root.getList("palette", Tag.TAG_COMPOUND);
            var states = new ArrayList<BlockState>();
            for (int i = 0; i < palette.size(); i++)
                states.add(NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(), palette.getCompound(i)));
            var blocks = new ArrayList<FactoryPlan.Cell>();
            var air = new ArrayList<BlockPos>();
            var entries = root.getList("blocks", Tag.TAG_COMPOUND);
            for (int i = 0; i < entries.size(); i++) {
                CompoundTag b = entries.getCompound(i);
                var p = b.getList("pos", Tag.TAG_INT);
                int x = p.getInt(0), y = p.getInt(1) - 1, z = p.getInt(2);
                if (y == -1) continue; // The player chooses their own foundation.
                BlockState state = states.get(b.getInt("state"));
                if (state.isAir()) air.add(new BlockPos(x, y, z));
                else blocks.add(new FactoryPlan.Cell((y * depth + z) * width + x, state, new CompoundTag()));
            }
            return new Sheet(new FactoryPlan(width, height, depth, blocks), List.copyOf(air));
        } catch (IOException e) {
            throw new IllegalStateException("Invalid first steel drawing", e);
        }
    }

    private static Rotation rotation(Direction forward) {
        return switch (forward) {
            case SOUTH -> Rotation.NONE;
            case WEST -> Rotation.CLOCKWISE_90;
            case NORTH -> Rotation.CLOCKWISE_180;
            case EAST -> Rotation.COUNTERCLOCKWISE_90;
            default -> throw new IllegalArgumentException("Horizontal direction required");
        };
    }

    /** The clicked corner is always the near left corner from the builder's point of view. */
    private record View(Direction forward) implements Drawing {
        @Override
        public List<BlueprintPlan.Planned> inspect(ServerPlayer player, BlockPos corner) {
            var level = player.serverLevel();
            if (!corner.closerToCenterThan(player.position(), 64)) return List.of();
            var plan = layout();
            var right = forward.getClockWise();
            var extent = corner.relative(right, plan.width() - 1).relative(forward, plan.depth() - 1);
            var origin = new BlockPos(Math.min(corner.getX(), extent.getX()), corner.getY(),
                    Math.min(corner.getZ(), extent.getZ()));
            var turns = rotation(forward);
            var drawing = new ArrayList<BlueprintPlan.Planned>(plan.cells().size());
            for (var cell : plan.cells()) {
                var pos = plan.at(origin, cell, turns, false);
                var target = cell.oriented(turns, false);
                // Ordinary MI ports transfer on all six faces. Their front panel is a visual suggestion.
                boolean match = false;
                if (level.isLoaded(pos)) {
                    var installed = level.getBlockState(pos);
                    match = target.getBlock() instanceof io.github.muxue1230.mi.logistics.port.PortBlock
                            ? installed.is(target.getBlock()) : FactoryPlan.matches(installed, target);
                }
                drawing.add(new BlueprintPlan.Planned(pos, new BlockMatcher.BlockIs(target.getBlock()),
                        target, match, pos.getY() - corner.getY()));
            }
            // Empty fireboxes and module slots require no material. Flag an obstruction without
            // adding hundreds of air blocks to the construction count or clearing them automatically.
            for (var p : Print.SHEET.clearances()) {
                var pos = corner.relative(right, plan.width() - 1 - p.getX()).relative(forward, p.getZ()).above(p.getY());
                if (level.isLoaded(pos) && !level.getBlockState(pos).isAir())
                    drawing.add(new BlueprintPlan.Planned(pos, new BlockMatcher.Air(), null, false, p.getY()));
            }
            return drawing;
        }
    }

    @Override
    public InteractionResult useOn(UseOnContext ctx) {
        if (ctx.getPlayer() == null) return InteractionResult.PASS;
        var pos = ctx.getClickedPos();
        var be = ctx.getLevel().getBlockEntity(pos);
        if (!(be instanceof FactoryBuilderBlock.Builder) && ctx.getClickedFace() != Direction.UP)
            return InteractionResult.PASS;
        if (!(ctx.getPlayer() instanceof ServerPlayer sp)) return InteractionResult.SUCCESS;
        if (!FactoryPlan.accessible(sp.serverLevel(), sp, pos)) return InteractionResult.FAIL;
        if (be instanceof FactoryBuilderBlock.Builder station) {
            if (!station.loadPlan(sp, layout(), "")) return InteractionResult.FAIL;
            sp.displayClientMessage(Component.translatable("mi.factory.loaded", layout().cells().size()), true);
        } else {
            if (sp.serverLevel().isOutsideBuildHeight(pos.above(layout().height()))) {
                sp.displayClientMessage(Component.translatable("mi.steel_plan.height"), true);
                return InteractionResult.FAIL;
            }
            project(sp, pos.above(), new View(sp.getDirection()));
        }
        return InteractionResult.CONSUME;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.translatable("mi.steel_plan.place").withStyle(ChatFormatting.AQUA));
        lines.add(Component.translatable("mi.steel_plan.layer").withStyle(ChatFormatting.GRAY));
        lines.add(Component.translatable("mi.steel_plan.load").withStyle(ChatFormatting.GRAY));
    }
}
