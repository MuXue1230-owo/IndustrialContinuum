package io.github.muxue1230.mi.machines.module;

import io.github.muxue1230.mi.api.MiConstants;
import io.github.muxue1230.mi.core.block.BlockProfile;
import io.github.muxue1230.mi.api.capability.StructureCapability;
import io.github.muxue1230.mi.machines.MiBlocks;
import io.github.muxue1230.mi.machines.anim.Spin;
import io.github.muxue1230.mi.machines.anim.Spinning;
import io.github.muxue1230.mi.multiblock.block.MiBlockStateProperties;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

import java.util.Map;

/**
 * 带动画的模块（车、铣、钻、磨床和搅拌器）：方块模型是机床本体，刀具 / 卡盘 / 砂轮 / 桨叶是单独的部件模型，
 * 所在结构运行时（方块状态 active）由客户端渲染器按 {@link #rpm()} 转。方块实体只在客户端记相位，不存数据、不 tick。
 */
public class AnimatedModuleBlock extends MachineModuleBlock implements EntityBlock {
    private final float rpm;
    private final VoxelShape body;

    public AnimatedModuleBlock(Properties properties, ResourceLocation type, Map<StructureCapability, Long> capabilities, float rpm) {
        super(properties.noOcclusion(), type, capabilities);
        this.body = tooling(type);
        this.rpm = rpm;
    }

    /** The server uses a stable envelope for each spindle, table and impeller, even when stopped. */
    private static VoxelShape tooling(ResourceLocation type) {
        if (!type.getNamespace().equals(MiConstants.MOD_ID)) return Shapes.block();
        return switch (type.getPath()) {
            case "lathe" -> BlockProfile.union(
                    box(0, 0, 3, 16, 3, 13), box(1, 3, 5, 15, 4, 11), box(0, 4, 3, 5, 14, 13),
                    box(1, 9, 2.4, 4, 12.5, 3), box(12, 4, 5.5, 15, 11, 10.5),
                    box(10.4, 8.2, 7.2, 12, 9.8, 8.8), box(6, 4, 9.6, 10.5, 7, 13),
                    box(7.2, 7, 9.6, 9.2, 8.6, 12), box(7.8, 8.6, 9.3, 8.6, 9.2, 11.5),
                    BlockProfile.disk(Direction.Axis.X, 5, 7, 9, 8, 3.2),
                    BlockProfile.disk(Direction.Axis.X, 7, 7.8, 9, 8, 2.8),
                    box(7, 7.9, 6.9, 10.6, 10.1, 9.1));
            case "milling_machine" -> BlockProfile.union(
                    box(1, 0, 1, 15, 2, 15), box(4, 2, 10, 12, 16, 15), box(4, 2, 2, 12, 5, 10),
                    box(4, 11, 3.5, 12, 16, 10), box(6.5, 10.5, 5.5, 9.5, 11, 8.5),
                    box(7.5, 11.75, 2.9, 11.5, 15.25, 3.5),
                    // The table travels four pixels horizontally.
                    box(0, 5, 2.5, 16, 6.5, 9.5), box(4, 6.5, 4.6, 12, 7.5, 8.8), box(5, 7.5, 6, 11, 9, 8),
                    box(7.2, 9, 6.2, 8.8, 10.5, 7.8));
            case "drill_press" -> BlockProfile.union(
                    box(2, 0, 2, 14, 1.5, 14), box(6.5, 1.5, 11, 9.5, 15, 14), box(4, 6, 3, 12, 7, 11),
                    box(6.5, 6, 11, 9.5, 7, 12), box(4, 11, 3, 12, 15.5, 14), box(6, 11.5, 2.4, 10, 15, 3),
                    box(5.5, 12, 14, 10.5, 15, 16), box(7, 9.5, 6, 9, 11, 8),
                    box(12, 11.8, 6.6, 14.6, 12.4, 7.2), box(6, 7, 5, 10, 8, 9),
                    box(7.2, 8.6, 6.2, 8.8, 9.5, 7.8), box(7.6, 8, 6.6, 8.4, 8.6, 7.4));
            case "grinder" -> BlockProfile.union(
                    box(4, 0, 4, 12, 1.5, 12), box(6.5, 1.5, 6.5, 9.5, 5, 9.5),
                    box(4.5, 5, 5, 11.5, 12, 11), box(5.5, 4.5, 5.5, 10.5, 12.5, 10.5),
                    box(6, 7, 4.4, 10, 10.5, 5), box(0.4, 8.5, 3.4, 4, 13.6, 12.6),
                    box(12, 8.5, 3.4, 15.6, 13.6, 12.6), box(0.8, 6.6, 1.2, 3.6, 7.2, 3.6),
                    box(12.4, 6.6, 1.2, 15.2, 7.2, 3.6), box(0.6, 8, 7.5, 15.4, 9, 8.5),
                    BlockProfile.disk(Direction.Axis.X, 1, 3.4, 8.5, 8, 4),
                    BlockProfile.disk(Direction.Axis.X, 12.6, 15, 8.5, 8, 4));
            case "agitator" -> BlockProfile.union(
                    box(1, 12, 1, 15, 13, 15), box(6, 9.5, 0.4, 10, 13, 1), box(4, 13, 4, 12, 14, 12),
                    box(5, 14, 5, 11, 16, 11), box(6, 0, 6, 10, 1.5, 10),
                    box(6.8, 1.5, 6.8, 9.2, 2.2, 9.2), box(1, 0, 1, 2, 12, 2), box(14, 0, 1, 15, 12, 2),
                    box(1, 0, 14, 2, 12, 15), box(14, 0, 14, 15, 12, 15), box(1, 0, 1, 15, 0.6, 2),
                    box(1, 0, 14, 15, 0.6, 15), box(1, 0, 2, 2, 0.6, 14), box(14, 0, 2, 15, 0.6, 14),
                    box(7.3, 2.2, 7.3, 8.7, 12, 8.7),
                    BlockProfile.disk(Direction.Axis.Y, 3, 5.4, 8, 8, 5.2),
                    BlockProfile.disk(Direction.Axis.Y, 7.4, 9.2, 8, 8, 3.8));
            default -> Shapes.block();
        };
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return body;
    }

    /** 结构运行时部件的转速（动画用）。 */
    public float rpm() {
        return rpm;
    }

    @Override
    public @Nullable BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new ModuleBlockEntity(pos, state);
    }

    public static class ModuleBlockEntity extends BlockEntity implements Spinning {
        private final Spin spin = new Spin();

        public ModuleBlockEntity(BlockPos pos, BlockState state) {
            super(MiBlocks.ANIMATED_MODULE_ENTITY.get(), pos, state);
        }

        @Override
        public Spin spin() {
            return spin;
        }

        @Override
        public float animRpm() {
            BlockState s = getBlockState();
            return s.getBlock() instanceof AnimatedModuleBlock b && s.hasProperty(MiBlockStateProperties.ACTIVE)
                    && s.getValue(MiBlockStateProperties.ACTIVE) ? b.rpm() : 0;
        }
    }
}
