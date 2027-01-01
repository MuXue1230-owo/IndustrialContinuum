package io.github.muxue1230.mi.logistics.pipe;

import io.github.muxue1230.mi.api.MiConstants;
import io.github.muxue1230.mi.api.unit.Temperature;
import io.github.muxue1230.mi.core.block.BlockProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * 流体管道（主规格 5.2）：按材料分等级，决定耐温和流量。管道向六个方向连接管道与流体设备，
 * 不同等级的管道可以互连，网络的流量取最低一级、耐温按每格分别判定。
 * 超出耐温上限的管道烧穿（方块损毁），流体留在源头。
 * 腐蚀性流体（硫酸、氯气……）流过不耐腐蚀的管道时逐级腐蚀（{@link #CORROSION} 0–3），第 3 级之后再腐蚀就泄漏损毁；
 * 耐火内衬管耐腐蚀。
 */
public class PipeBlock extends Block {
    private static final TagKey<Block> SUPPORTS = TagKey.create(Registries.BLOCK, MiConstants.id("pipe_supports"));
    public static final BooleanProperty SADDLE = BooleanProperty.create("saddle");
    private static final VoxelShape ARM = BlockProfile.union(box(5, 5, 0, 11, 11, 5), box(4, 4, 0, 12, 12, 1));
    private static final VoxelShape HUB = box(5, 5, 5, 11, 11, 11);
    private static final BlockProfile SHAPE = BlockProfile.connections(HUB, ARM);
    private static final BlockProfile ON_RACK = BlockProfile.connections(BlockProfile.union(HUB,
            box(3, 0, 3, 13, 1, 13), box(5, 1, 5, 11, 3, 11), box(4, 3, 4, 12, 5, 12)), ARM);
    /** 六个方向的外观连接（纯外观：网络连通按方块类型判断，不读这些属性）。 */
    public static final java.util.Map<net.minecraft.core.Direction, net.minecraft.world.level.block.state.properties.BooleanProperty> SIDES =
            net.minecraft.world.level.block.PipeBlock.PROPERTY_BY_DIRECTION;

    private final int maxTemperature;
    private final long mbPerSecond;
    private final double lossPerBlock;
    private final long maxPressure;
    private final boolean corrosionResistant;
    /** 腐蚀等级 0–3。 */
    public static final net.minecraft.world.level.block.state.properties.IntegerProperty CORROSION =
            net.minecraft.world.level.block.state.properties.IntegerProperty.create("corrosion", 0, 3);

    /**
     * @param maxCelsius   耐温上限 °C
     * @param mbPerSecond  流量上限 mB/s
     * @param lossPerBlock 每格散热系数 W/K（内衬、保温管更小）
     * @param maxBar       耐压上限 bar（绝对压力）
     */
    public PipeBlock(Properties properties, double maxCelsius, long mbPerSecond, double lossPerBlock, double maxBar) {
        this(properties, maxCelsius, mbPerSecond, lossPerBlock, maxBar, false);
    }

    /** @param corrosionResistant 耐腐蚀（内衬） */
    public PipeBlock(Properties properties, double maxCelsius, long mbPerSecond, double lossPerBlock, double maxBar, boolean corrosionResistant) {
        super(properties);
        this.corrosionResistant = corrosionResistant;
        this.maxPressure = io.github.muxue1230.mi.api.unit.Units.bar(maxBar);
        this.maxTemperature = Temperature.ofCelsius(maxCelsius);
        this.mbPerSecond = mbPerSecond;
        this.lossPerBlock = lossPerBlock;
        BlockState s = stateDefinition.any();
        for (var p : SIDES.values()) s = s.setValue(p, false);
        registerDefaultState(s.setValue(CORROSION, 0).setValue(SADDLE, false));
    }

    @Override
    protected void createBlockStateDefinition(net.minecraft.world.level.block.state.StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(SIDES.values().toArray(new net.minecraft.world.level.block.state.properties.Property<?>[0]));
        builder.add(CORROSION, SADDLE);
    }

    /** 外观上连向管道、阀门和任何带方块实体的设备（端口、泵……）。 */
    public static boolean visuallyConnects(BlockState neighbor) {
        return neighbor.getBlock() instanceof PipeBlock || neighbor.getBlock() instanceof ValveBlock || BlockProfile.visualPort(neighbor);
    }

    public static BlockState connected(BlockState state, net.minecraft.world.level.LevelReader level, BlockPos pos) {
        for (var dir : SIDES.keySet()) state = withNeighbor(state, dir, level.getBlockState(pos.relative(dir)));
        return state;
    }

    @Override
    public BlockState getStateForPlacement(net.minecraft.world.item.context.BlockPlaceContext ctx) {
        return connected(defaultBlockState(), ctx.getLevel(), ctx.getClickedPos());
    }

    @Override
    protected BlockState updateShape(BlockState state, net.minecraft.core.Direction dir, BlockState neighbor,
                                     net.minecraft.world.level.LevelAccessor level, BlockPos pos, BlockPos neighborPos) {
        return withNeighbor(state, dir, neighbor);
    }

    private static BlockState withNeighbor(BlockState state, Direction dir, BlockState neighbor) {
        boolean arm = visuallyConnects(neighbor);
        if (dir == Direction.DOWN) state = state.setValue(SADDLE, !arm && neighbor.is(SUPPORTS));
        return state.setValue(SIDES.get(dir), arm);
    }

    public int maxTemperature() {
        return maxTemperature;
    }

    public long maxPressure() {
        return maxPressure;
    }

    public long mbPerSecond() {
        return mbPerSecond;
    }

    public double lossPerBlock() {
        return lossPerBlock;
    }

    public boolean corrosionResistant() {
        return corrosionResistant;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return (state.getValue(SADDLE) ? ON_RACK : SHAPE).shape(state);
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return BlockProfile.transformConnections(state, rotation, Mirror.NONE);
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return BlockProfile.transformConnections(state, Rotation.NONE, mirror);
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moving) {
        super.onPlace(state, level, pos, old, moving);
        if (level instanceof ServerLevel sl && !old.is(state.getBlock())) FluidNetworks.get(sl).invalidate(pos);
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moving) {
        if (level instanceof ServerLevel sl && !newState.is(state.getBlock())) FluidNetworks.get(sl).invalidate(pos);
        super.onRemove(state, level, pos, newState, moving);
    }
}
