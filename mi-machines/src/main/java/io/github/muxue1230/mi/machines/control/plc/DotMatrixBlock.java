package io.github.muxue1230.mi.machines.control.plc;

import io.github.muxue1230.mi.core.block.BlockProfile;
import io.github.muxue1230.mi.machines.MiControl;
import io.github.muxue1230.mi.machines.control.plc.PlcBlock.PlcBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import org.jetbrains.annotations.Nullable;

import java.util.function.Consumer;

import static net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING;

/** A passive panel. No inventory, retained state, program or software renderer lives here. */
public final class DotMatrixBlock extends MatrixTileBlock implements EntityBlock {
    private static final BlockProfile BODY = BlockProfile.facing(
            box(2, 0, 3, 14, 1, 13), box(5, 1, 5, 11, 3, 11), box(0, 3, 1, 16, 15, 5),
            box(1, 4, 5, 15, 14, 11), box(3, 5, 11, 13, 13, 14), box(6, 7, 14, 10, 11, 16),
            box(0.5, 4.5, 0.5, 15.5, 13.5, 1), box(1, 5, 0.25, 15, 13, 0.5),
            box(1, 3.5, 0.5, 2.5, 4.25, 1), box(3.25, 3.5, 0.5, 4, 4.25, 1),
            box(4.5, 3.5, 0.5, 5.25, 4.25, 1), box(10, 3.5, 0.875, 11, 4, 1),
            box(11.5, 3.5, 0.875, 12.5, 4, 1), box(13, 3.5, 0.875, 14, 4, 1));

    static final int PERIOD = 4;
    public static Consumer<Panel> open = panel -> {};

    public DotMatrixBlock(Properties properties) { this(properties, false); }

    public DotMatrixBlock(Properties properties, boolean wall) {
        super(properties, wall ? RECEIVER : BODY);
    }

    @Override public Panel newBlockEntity(BlockPos pos, BlockState state) { return new Panel(pos, state); }

    @Override public <T extends BlockEntity> @Nullable BlockEntityTicker<T> getTicker(
            Level level, BlockState state, BlockEntityType<T> type) {
        if (level.isClientSide || type != MiControl.DOT_MATRIX_BLOCK_ENTITY.get()) return null;
        return (world, pos, block, entity) -> {
            if (entity instanceof Panel panel && world instanceof ServerLevel server) panel.tick(server);
        };
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                                         Player player, BlockHitResult hit) {
        if (!(level.getBlockEntity(pos) instanceof Panel panel)) return InteractionResult.PASS;
        boolean toggle = player.isShiftKeyDown() && player.getMainHandItem().isEmpty();
        if (level instanceof ServerLevel server) {
            var host = panel.controller(server);
            if (panel.layout(server) == 0) {
                player.displayClientMessage(Component.translatable("mi.matrix.rectangle"), true);
            } else if (host == null) {
                player.displayClientMessage(Component.translatable("mi.matrix.link"), true);
            } else if (toggle) {
                if (player.isSpectator() || !player.mayBuild() || !server.mayInteract(player, pos)
                        || !server.mayInteract(player, host.getBlockPos())) return InteractionResult.FAIL;
                host.setDebugEnabled(!host.debugEnabled());
                panel.sample(server, host);
                String status = panel.frame.direct()
                        ? (host.debugEnabled() ? "mi.matrix.pin_on" : "mi.matrix.pin_off")
                        : (host.debugEnabled() ? "mi.matrix.enabled" : "mi.matrix.disabled");
                player.displayClientMessage(Component.translatable(status), true);
            } else {
                panel.sample(server, host);
                if (!panel.frame.connected()) player.displayClientMessage(Component.translatable(
                        host.debugEnabled() ? "mi.matrix.signal" : "mi.matrix.disabled"), true);
            }
        } else if (!toggle && panel.frame.connected()) open.accept(panel);
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    public static final class Panel extends BlockEntity {
        private DisplayFrame frame = DisplayFrame.DARK;
        private @Nullable DisplayFrame previous;
        private long next;
        private boolean input;
        private int dimensions = 0x11;

        public boolean wall() { return getBlockState().is(MiControl.MATRIX_WALL.get()); }
        public int columns() { return dimensions >> 4; }
        public int rows() { return dimensions & 15; }
        public Direction right() { return getBlockState().getValue(HORIZONTAL_FACING).getCounterClockWise(); }

        private int layout(Level level) {
            return wall() ? measure(level, worldPosition, getBlockState().getValue(HORIZONTAL_FACING)) : 0x11;
        }

        public boolean inViewRange(net.minecraft.world.phys.Vec3 pos) {
            if (!wall()) return worldPosition.closerToCenterThan(pos, 8);
            if (dimensions == 0) return false;
            var far = worldPosition.relative(right(), columns() - 1).above(rows() - 1);
            return new net.minecraft.world.phys.AABB(worldPosition).minmax(new net.minecraft.world.phys.AABB(far))
                    .distanceToSqr(pos) < 64;
        }

        public boolean hasInput() { return input; }

        public Panel(BlockPos pos, BlockState state) {
            super(MiControl.DOT_MATRIX_BLOCK_ENTITY.get(), pos, state);
        }

        public DisplayFrame frame() { return frame; }

        /** Prefer the rear connector. A single other adjacent controller is unambiguous. */
        public @Nullable PlcBlockEntity controller(ServerLevel level) {
            var rear = getBlockState().getValue(HORIZONTAL_FACING).getOpposite();
            var behind = worldPosition.relative(rear);
            if (level.isLoaded(behind) && level.getBlockEntity(behind) instanceof PlcBlockEntity host) return host;
            PlcBlockEntity result = null;
            for (var face : Direction.values()) {
                if (face == rear) continue;
                var at = worldPosition.relative(face);
                if (level.isLoaded(at) && level.getBlockEntity(at) instanceof PlcBlockEntity host) {
                    if (result != null) return null;
                    result = host;
                }
            }
            return result;
        }

        private void tick(ServerLevel level) {
            if (level.getGameTime() >= next) sample(level, controller(level));
        }

        private void sample(ServerLevel level, @Nullable PlcBlockEntity host) {
            long now = level.getGameTime();
            next = now + PERIOD;
            int shape = layout(level);
            var scan = host == null || shape == 0 ? DisplayFrame.DARK
                    : host.scanout(level, worldPosition, getBlockState().getValue(HORIZONTAL_FACING), now);
            var rack = scan.connected() && host != null ? host.onlineRack(level) : null;
            boolean available = rack != null && rack.keyboard() != null;
            if (frame.same(scan) && input == available && dimensions == shape) return;
            input = available;
            previous = dimensions == shape ? frame : null;
            dimensions = shape;
            frame = scan;
            var state = getBlockState();
            level.sendBlockUpdated(worldPosition, state, state, Block.UPDATE_CLIENTS);
        }

        private CompoundTag packet(@Nullable DisplayFrame previous) {
            var data = frame.packet(previous);
            if (input) data.putBoolean("hid", true);
            if (wall()) data.putByte("wall", (byte) dimensions);
            return data;
        }

        @Override public CompoundTag getUpdateTag(HolderLookup.Provider registries) { return packet(null); }
        @Override public ClientboundBlockEntityDataPacket getUpdatePacket() {
            return ClientboundBlockEntityDataPacket.create(this, (entity, registries) -> packet(previous));
        }

        @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
            super.loadAdditional(tag, registries);
            if (level != null && level.isClientSide) {
                frame = frame.receive(tag);
                input = tag.getBoolean("hid");
                if (wall()) {
                    dimensions = tag.getByte("wall") & 255;
                    if (columns() < 1 || columns() > WIDTH || rows() < 1 || rows() > HEIGHT) {
                        dimensions = 0;
                        frame = DisplayFrame.DARK;
                        input = false;
                    }
                }
            }
        }
    }
}
