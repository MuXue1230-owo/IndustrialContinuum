package io.github.muxue1230.mi.machines;

import io.github.muxue1230.mi.core.block.BlockProfile;
import io.github.muxue1230.mi.core.block.ProfiledBlock;
import io.github.muxue1230.mi.core.config.MiConfigurable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.DyeItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;
import org.jetbrains.annotations.Nullable;

import static net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING;

/** Passive labelling, not a data address or a measurement of flow in a branch. No ticker. */
public final class RoutePlateBlock extends ProfiledBlock implements EntityBlock {
    public static final BooleanProperty WALL = BooleanProperty.create("wall");
    private static final BlockProfile MOUNT = BlockProfile.facing(
            box(0, 4, 13, 16, 13, 15), box(2, 6, 15, 14, 11, 16));
    private static final BlockProfile POST = BlockProfile.facing(
            box(0, 6, 7, 16, 15, 9), box(7, 1, 7, 9, 6, 9), box(4, 0, 5, 12, 1, 11));

    RoutePlateBlock(Properties props) {
        super(props, s -> (s.getValue(WALL) ? MOUNT : POST).shape(s));
        registerDefaultState(defaultBlockState().setValue(WALL, false));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(HORIZONTAL_FACING, WALL);
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        var side = context.getClickedFace();
        boolean wall = side.getAxis().isHorizontal();
        return defaultBlockState().setValue(WALL, wall).setValue(HORIZONTAL_FACING,
                wall ? side : context.getHorizontalDirection().getOpposite());
    }

    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new Plate(pos, state);
    }

    @Override public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity owner, ItemStack stack) {
        super.setPlacedBy(level, pos, state, owner, stack);
        if (!level.isClientSide && stack.has(DataComponents.CUSTOM_NAME) && level.getBlockEntity(pos) instanceof Plate plate)
            plate.inscribe(stack);
    }

    @Override protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                                        Player player, InteractionHand hand, BlockHitResult hit) {
        if (!(level.getBlockEntity(pos) instanceof Plate plate) || !player.mayBuild())
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        if (stack.getItem() instanceof DyeItem dye) {
            if (!level.isClientSide && plate.ink != dye.getDyeColor()) {
                plate.ink = dye.getDyeColor();
                plate.refresh();
                stack.consume(1, player);
            }
        } else if (stack.is(Items.NAME_TAG) && stack.has(DataComponents.CUSTOM_NAME)) {
            if (!level.isClientSide) plate.inscribe(stack);
        } else if (stack.is(Items.PAPER)) {
            if (!level.isClientSide && !plate.caption.isEmpty()) {
                plate.caption = "";
                plate.refresh();
            }
        } else return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        return ItemInteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                                         Player player, BlockHitResult hit) {
        if ((!player.mayBuild() && !player.isShiftKeyDown()) || !player.getMainHandItem().isEmpty()
                || !(level.getBlockEntity(pos) instanceof Plate plate)) return InteractionResult.PASS;
        if (!level.isClientSide && player.isShiftKeyDown()) {
            var symbol = switch (plate.arrow) {
                case 0 -> "→";
                case 1 -> "↓";
                case 2 -> "←";
                case 3 -> "↑";
                default -> "";
            };
            player.displayClientMessage(net.minecraft.network.chat.Component.literal((symbol + " " + plate.caption).strip()), true);
        } else if (!level.isClientSide) {
            plate.arrow = (plate.arrow + 1) % 5;
            plate.refresh();
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    public static final class Plate extends BlockEntity implements MiConfigurable {
        private DyeColor ink = DyeColor.YELLOW;
        private int arrow;
        private String caption = "";

        public Plate(BlockPos pos, BlockState state) {
            super(MiConstruction.PLATE_ENTITY.get(), pos, state);
        }

        public String caption() { return caption; }
        public DyeColor ink() { return ink; }
        /** Clockwise quarter turns from right, or 4 for the text-only face. */
        public int arrow() { return arrow; }

        private static String clean(String text) {
            var line = new StringBuilder();
            text.codePoints().filter(c -> c != 0xa7 && !Character.isISOControl(c)
                    && Character.getType(c) != Character.FORMAT && Character.getType(c) != Character.SURROGATE)
                    .limit(24).forEach(line::appendCodePoint);
            return line.toString().strip();
        }

        private void inscribe(ItemStack stack) {
            caption = clean(stack.getHoverName().getString());
            refresh();
        }

        private void refresh() {
            setChanged();
            if (level != null && !level.isClientSide)
                level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }

        @Override public void writeConfig(CompoundTag tag, HolderLookup.Provider registries) {
            tag.putString("caption", caption);
            tag.putInt("ink", ink.getId());
            tag.putInt("arrow", arrow);
        }

        private void readFace(CompoundTag tag) {
            caption = clean(tag.getString("caption"));
            ink = tag.contains("ink") ? DyeColor.byId(tag.getInt("ink")) : DyeColor.YELLOW;
            arrow = Math.clamp(tag.getInt("arrow"), 0, 4);
        }

        @Override public void readConfig(CompoundTag tag, HolderLookup.Provider registries) {
            readFace(tag);
            refresh();
        }

        @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
            super.saveAdditional(tag, registries);
            writeConfig(tag, registries);
        }

        @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
            super.loadAdditional(tag, registries);
            readFace(tag);
        }

        @Override public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
            var tag = new CompoundTag();
            writeConfig(tag, registries);
            return tag;
        }

        @Override public ClientboundBlockEntityDataPacket getUpdatePacket() {
            return ClientboundBlockEntityDataPacket.create(this);
        }
    }
}
