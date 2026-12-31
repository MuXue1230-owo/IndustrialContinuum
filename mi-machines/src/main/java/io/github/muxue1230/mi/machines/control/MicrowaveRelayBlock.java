package io.github.muxue1230.mi.machines.control;

import io.github.muxue1230.mi.core.block.BlockProfile;
import io.github.muxue1230.mi.core.block.ProfiledBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.BlockHitResult;
import org.jetbrains.annotations.Nullable;

/**
 * 微波中继（规格 4.4 末影珍珠 = 高稳频率基准）：数据网络的无线一段。天线朝向放置时玩家看的方向，
 * 沿朝向 {@link #RANGE} 格内遇到的第一个朝向相反的微波中继就是对端，两端各自贴着的数据线缆连成一个数据网络。
 * 现实的微波中继要视距：中间任何一格不透光的方块（{@code canOcclude}）都会挡住，对端或中途所在区块没加载也连不上。
 * 不做量子纠缠通信（现实中纠缠不能传信息）。
 */
public class MicrowaveRelayBlock extends ProfiledBlock {
    private static final BlockProfile RELAY = BlockProfile.facing(
            box(1, 1, 14, 15, 15, 16), box(3, 3, 12, 13, 13, 14), box(2, 2, 9, 14, 14, 12),
            box(2, 2, 6, 14, 14, 9), box(4, 14, 4, 12, 16, 8), box(4, 0, 4, 12, 2, 8),
            box(0, 4, 4, 2, 12, 8), box(14, 4, 4, 16, 12, 8), box(2, 2, 4, 4, 4, 6),
            box(2, 12, 4, 4, 14, 6), box(12, 2, 4, 14, 4, 6), box(12, 12, 4, 14, 14, 6),
            box(7, 7, 2, 9, 9, 6), box(6, 6, 0, 10, 10, 2));
    private static final BlockProfile BRIDGE = BlockProfile.facing(
            box(1, 1, 14, 15, 15, 16), box(3, 3, 12, 13, 13, 14), box(2, 2, 9, 14, 14, 12),
            box(0, 0, 6, 16, 16, 9), box(1, 1, 4, 15, 15, 6), box(0, 0, 3, 3, 3, 4),
            box(0, 13, 3, 3, 16, 4), box(13, 0, 3, 16, 3, 4), box(13, 13, 3, 16, 16, 4));

    public static final int RANGE = 256;
    private final int rate;

    public MicrowaveRelayBlock(Properties properties) {
        this(properties, DataNetwork.BASE);
    }

    public MicrowaveRelayBlock(Properties properties, int rate) {
        super(properties, rate == DataNetwork.RADIO ? BRIDGE : RELAY);
        this.rate = rate;
        registerDefaultState(stateDefinition.any().setValue(BlockStateProperties.FACING, Direction.NORTH));
    }

    public int rate() { return rate; }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(BlockStateProperties.FACING);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        return defaultBlockState().setValue(BlockStateProperties.FACING, ctx.getNearestLookingDirection());
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moving) {
        super.onPlace(state, level, pos, old, moving);
        if (!old.is(state.getBlock()) || old.getValue(BlockStateProperties.FACING) != state.getValue(BlockStateProperties.FACING)) DataNetwork.changed();
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moving) {
        if (!newState.is(state.getBlock())) DataNetwork.changed();
        super.onRemove(state, level, pos, newState, moving);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!level.isClientSide && level instanceof ServerLevel sl) {
            BlockPos peer = peer(sl, pos, state);
            player.displayClientMessage(peer == null ? Component.translatable("mi.microwave.no_link", RANGE)
                    : Component.translatable("mi.microwave.linked", peer.getX(), peer.getY(), peer.getZ(), (int) Math.round(Math.sqrt(peer.distSqr(pos))))
                    .append(Component.translatable("mi.network.rate", Math.min(rate,
                            ((MicrowaveRelayBlock) sl.getBlockState(peer).getBlock()).rate()))), true);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    /** 对端微波中继的位置；超出距离、被挡住或区块没加载时为 null。 */
    public static @Nullable BlockPos peer(ServerLevel level, BlockPos pos, BlockState state) {
        if (!(state.getBlock() instanceof MicrowaveRelayBlock)) return null;
        Direction f = state.getValue(BlockStateProperties.FACING);
        BlockPos.MutableBlockPos m = pos.mutable();
        for (int i = 1; i <= RANGE; i++) {
            m.move(f);
            if (!level.isLoaded(m)) return null;
            BlockState s = level.getBlockState(m);
            if (s.getBlock() instanceof MicrowaveRelayBlock) {
                return s.getValue(BlockStateProperties.FACING) == f.getOpposite() ? m.immutable() : null;
            }
            if (s.canOcclude()) return null;
        }
        return null;
    }
}
