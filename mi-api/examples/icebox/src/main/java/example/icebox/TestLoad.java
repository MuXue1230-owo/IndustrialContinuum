package example.icebox;

import io.github.muxue1230.mi.api.control.ControlPoint;
import io.github.muxue1230.mi.api.energy.CurrentType;
import io.github.muxue1230.mi.api.energy.EnergyMedium;
import io.github.muxue1230.mi.api.energy.EnergyPort;
import io.github.muxue1230.mi.api.energy.VoltageTier;
import io.github.muxue1230.mi.api.machine.DataPointProvider;
import io.github.muxue1230.mi.api.machine.DataPointSink;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.function.Supplier;

/** A passive LV appliance. All three MI contracts here are from the published 0.8.0 API. */
final class TestLoad extends Block implements EntityBlock {
    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(Icebox.MOD_ID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(Icebox.MOD_ID);
    private static final DeferredRegister<BlockEntityType<?>> TYPES =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, Icebox.MOD_ID);
    private static final String ID = "test_load";
    private static final long CAPACITY = 1_000;
    private static final Supplier<TestLoad> BLOCK = BLOCKS.register(ID, TestLoad::new);
    private static final Supplier<BlockEntityType<Load>> TYPE =
            TYPES.register(ID, () -> BlockEntityType.Builder.of(Load::new, BLOCK.get()).build(null));

    static void register(IEventBus bus) {
        ITEMS.registerSimpleBlockItem(ID, BLOCK);
        BLOCKS.register(bus);
        ITEMS.register(bus);
        TYPES.register(bus);
    }

    private TestLoad() { super(Properties.of().strength(1.5f)); }

    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new Load(pos, state);
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                                         Player player, BlockHitResult hit) {
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof Load load) {
            player.displayClientMessage(Component.translatable("mi_icebox.charge",
                    load.label(), load.joules, CAPACITY, load.enabled ? 1 : 0), true);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    private static final class Load extends BlockEntity implements EnergyPort, ControlPoint, DataPointProvider {
        private long joules;
        private boolean enabled = true;
        private String label = "icebox";

        Load(BlockPos pos, BlockState state) { super(TYPE.get(), pos, state); }

        @Override public EnergyMedium medium() { return EnergyMedium.ELECTRIC; }
        @Override public VoltageTier tier() { return VoltageTier.LV; }
        @Override public CurrentType currentType() { return CurrentType.DC; }
        @Override public long acceptable() { return enabled ? CAPACITY - joules : 0; }
        @Override public long available() { return 0; }
        @Override public long extract(long amount, boolean simulate) { return 0; }

        @Override public long insert(long amount, boolean simulate) {
            long accepted = Math.clamp(amount, 0L, acceptable());
            if (!simulate && accepted > 0) {
                joules += accepted;
                setChanged();
            }
            return accepted;
        }

        @Override public String label() { return label; }
        @Override public void setLabel(String value) {
            label = value.isBlank() ? "icebox" : value.strip();
            setChanged();
        }

        @Override public void writeDataPoints(DataPointSink sink) {
            sink.put("joules", joules);
            sink.put("full", joules == CAPACITY);
        }

        @Override public double readControl(String field) {
            // NaN lets the PLC fall back to read-only data points, e.g. icebox.joules.
            return switch (field) {
                case "" -> joules;
                case "RUN" -> enabled ? 1 : 0;
                default -> Double.NaN;
            };
        }

        @Override public boolean writeControl(String field, double value) {
            if (!field.equals("RUN") || !Double.isFinite(value)) return false;
            boolean next = value != 0;
            if (enabled != next) {
                enabled = next;
                setChanged();
            }
            return true;
        }

        @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
            super.saveAdditional(tag, registries);
            tag.putLong("Joules", joules);
            tag.putBoolean("Enabled", enabled);
            tag.putString("Label", label);
        }

        @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
            super.loadAdditional(tag, registries);
            joules = Math.clamp(tag.getLong("Joules"), 0L, CAPACITY);
            enabled = !tag.contains("Enabled") || tag.getBoolean("Enabled");
            String saved = tag.getString("Label");
            label = saved.isBlank() ? "icebox" : saved;
        }
    }
}
