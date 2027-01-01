package io.github.muxue1230.mi.machines.power;

import io.github.muxue1230.mi.api.energy.EnergyMedium;
import io.github.muxue1230.mi.api.energy.VoltageTier;
import io.github.muxue1230.mi.core.block.BlockProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

/**
 * 线路方块（主规格 4.3）：电缆向六个方向连接同型号电缆与能源设备；传动轴只沿自己的轴向连接。
 * 放置和破坏时让网络失效重建，运行时不扫描。
 */
public class LineBlock extends ServiceBlock {
    private static final BlockProfile SHAFT = BlockProfile.pillar(BlockProfile.union(
            box(6, 0, 6, 10, 16, 10), box(5, 7, 5, 11, 9, 11)));
    private static final BlockProfile[] CABLES = {cable(6), cable(5), cable(4), cable(3)};
    private final BlockProfile profile;

    private static BlockProfile cable(int inset) {
        return BlockProfile.connections(box(inset, inset, inset, 16 - inset, 16 - inset, 16 - inset), arm(inset));
    }

    protected static VoxelShape arm(int inset) {
        return box(inset, inset, 0, 16 - inset, 16 - inset, inset);
    }

    protected static int inset(@Nullable VoltageTier tier) {
        if (tier == null) return 4; // insulated heat pipe
        return switch (tier) {
            case LV -> 6;
            case MV, HV -> 5;
            case EHV -> 4;
            case UHV -> 3;
        };
    }

    private final EnergyMedium medium;
    private final @Nullable VoltageTier tier;
    /** 每格电阻 Ω（电缆）。 */
    private final double ohmPerBlock;

    public LineBlock(Properties properties, EnergyMedium medium, @Nullable VoltageTier tier, double ohmPerBlock) {
        super(properties);
        this.medium = medium;
        this.tier = tier;
        this.profile = isShaft() ? SHAFT : CABLES[6 - inset(tier)];
        this.ohmPerBlock = ohmPerBlock;
        BlockState s = stateDefinition.any().setValue(BlockStateProperties.AXIS, Direction.Axis.Y).setValue(BlockStateProperties.POWERED, false);
        for (var p : SIDES.values()) s = s.setValue(p, false);
        registerDefaultState(s);
    }

    public boolean isShaft() {
        return medium.equals(EnergyMedium.MECHANICAL);
    }

    public EnergyMedium medium() {
        return medium;
    }

    public @Nullable VoltageTier tier() {
        return tier;
    }

    public double ohmPerBlock() {
        return ohmPerBlock;
    }

    /** 这格线路向 side 方向是否连通。 */
    public boolean connects(BlockState state, Direction side) {
        return !isShaft() || side.getAxis() == state.getValue(BlockStateProperties.AXIS);
    }

    /** 两格线路能否连成同一网络。 */
    public boolean sameLine(LineBlock other) {
        return other.medium.equals(medium) && other.tier == tier;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        // 构造时字段还没赋值：两种线路都带 axis 属性，电缆不使用它
        builder.add(BlockStateProperties.AXIS, BlockStateProperties.POWERED);
        builder.add(SIDES.values().toArray(new net.minecraft.world.level.block.state.properties.Property<?>[0]));
    }

    /** 电缆六个方向的外观连接（纯外观：网络连通由 {@link #connects} 和 {@link #sameLine} 决定）。 */
    public static final java.util.Map<Direction, net.minecraft.world.level.block.state.properties.BooleanProperty> SIDES =
            net.minecraft.world.level.block.PipeBlock.PROPERTY_BY_DIRECTION;

    private boolean visuallyConnects(BlockState neighbor) {
        if (neighbor.getBlock() instanceof LineBlock other) return sameLine(other);
        return BlockProfile.visualPort(neighbor);
    }

    private BlockState connected(BlockState state, net.minecraft.world.level.LevelReader level, BlockPos pos) {
        if (isShaft()) return state;
        for (var e : SIDES.entrySet()) state = state.setValue(e.getValue(), visuallyConnects(level.getBlockState(pos.relative(e.getKey()))));
        return state;
    }

    @Override
    protected BlockState updateShape(BlockState state, Direction dir, BlockState neighbor,
                                     net.minecraft.world.level.LevelAccessor level, BlockPos pos, BlockPos neighborPos) {
        // 边界上换了方块（设备放上或拆掉）：所在网络重查设备位置，不必整张网重建
        if (level instanceof ServerLevel sl && !(neighbor.getBlock() instanceof LineBlock)) LineNetworks.get(sl).boundaryChanged(pos);
        return isShaft() ? state : state.setValue(SIDES.get(dir), visuallyConnects(neighbor));
    }

    @Override
    public @Nullable BlockState getStateForPlacement(BlockPlaceContext ctx) {
        return connected(defaultBlockState().setValue(BlockStateProperties.AXIS, ctx.getClickedFace().getAxis()),
                ctx.getLevel(), ctx.getClickedPos());
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return isShaft() ? RotatedPillarBlock.rotatePillar(state, rotation)
                : BlockProfile.transformConnections(state, rotation, Mirror.NONE);
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return isShaft() ? state : BlockProfile.transformConnections(state, Rotation.NONE, mirror);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return profile.shape(state);
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moving) {
        super.onPlace(state, level, pos, old, moving);
        if (level instanceof ServerLevel sl && !old.is(state.getBlock())) {
            // 电缆直接接通两个带电的交流系统：非同期合闸（主规格 4.6）
            if (tier != null && medium.equals(io.github.muxue1230.mi.api.energy.EnergyMedium.ELECTRIC) && !(this instanceof BreakerBlock && state.getValue(BreakerBlock.OPEN))) {
                GridSync.Check c = GridSync.close(sl, pos);
                if (c != null && !c.ok()) io.github.muxue1230.mi.machines.effect.MachineEffects.burst(sl, pos, true);
                if (c != null && !c.ok()) sl.playSound(null, pos, net.minecraft.sounds.SoundEvents.GENERIC_EXPLODE.value(),
                        net.minecraft.sounds.SoundSource.BLOCKS, 0.8f, 0.7f);
            }
            LineNetworks.get(sl).invalidate(pos);
        }
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moving) {
        if (level instanceof ServerLevel sl && !newState.is(state.getBlock())) LineNetworks.get(sl).invalidate(pos);
        super.onRemove(state, level, pos, newState, moving);
    }
}
