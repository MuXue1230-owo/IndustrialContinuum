package io.github.muxue1230.mi.machines.effect;

import io.github.muxue1230.mi.api.multiblock.StructureContext;
import io.github.muxue1230.mi.api.unit.Temperature;
import io.github.muxue1230.mi.multiblock.block.ControllerBlock;
import io.github.muxue1230.mi.multiblock.block.MiBlockStateProperties;
import io.github.muxue1230.mi.multiblock.world.StructureWorlds;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;

/** 具体设施的控制器：运行中按设施类型发光、冒粒子、出环境音（{@link MachineEffects}）。 */
public class MachineControllerBlock extends ControllerBlock {
    public static final IntegerProperty EMBERS = IntegerProperty.create("embers", 0, 3);
    private final MachineEffects.Kind kind;
    private final String name;

    public MachineControllerBlock(Properties properties, MachineEffects.Kind kind) {
        this(properties, kind, "");
    }

    /** name：控制器的注册名，用来挑这台设施专门的环境音。 */
    public MachineControllerBlock(Properties properties, MachineEffects.Kind kind, String name) {
        super(properties.lightLevel(s -> {
            if (s.getValue(MiBlockStateProperties.ACTIVE)) return kind.light;
            if (!s.hasProperty(EMBERS) || !s.getValue(MiBlockStateProperties.FORMED)) return 0;
            return s.getValue(EMBERS) * 4;
        }));
        this.kind = kind;
        this.name = name;
    }

    public static MachineControllerBlock create(Properties properties, String name) {
        return switch (name) {
            case "brick_furnace_controller", "blast_furnace_controller", "coke_oven_controller",
                 "heat_treatment_furnace_controller", "aluminum_smelter_controller" -> new Hearth(properties, name);
            default -> new MachineControllerBlock(properties, MachineEffects.of(name), name);
        };
    }

    private static final class Hearth extends MachineControllerBlock {
        Hearth(Properties properties, String name) {
            super(properties, MachineEffects.of(name), name);
            registerDefaultState(defaultBlockState().setValue(EMBERS, 0));
        }

        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            super.createBlockStateDefinition(builder);
            builder.add(EMBERS);
        }
    }

    /** The hot lining can radiate after shutdown. It does not count as an active machine. */
    public static int updateEmbers(StructureContext ctx, int temperature, int previous) {
        int band = temperature >= Temperature.ofCelsius(1100) ? 3 : temperature >= Temperature.ofCelsius(800) ? 2
                : temperature >= Temperature.ofCelsius(500) ? 1 : 0;
        if (previous == band) return band;
        var level = ctx.level();
        var pos = ctx.controllerPos();
        var state = level.getBlockState(pos);
        if (state.hasProperty(EMBERS) && state.getValue(EMBERS) != band) {
            var world = StructureWorlds.getIfPresent(level);
            if (world != null) world.runSuppressed(() -> level.setBlock(pos, state.setValue(EMBERS, band),
                    Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE));
        }
        return band;
    }

    public MachineEffects.Kind kind() {
        return kind;
    }

    public String machineName() { return name; }

    @Override protected boolean triggerEvent(BlockState state, Level level, BlockPos pos, int id, int param) {
        if (id == SteamPlume.VENT) return SteamPlume.event(state, level, pos, param);
        return super.triggerEvent(state, level, pos, id, param);
    }

    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        if (state.getValue(MiBlockStateProperties.ACTIVE)) {
            MachineEffects.animate(kind, name, level, pos, state.getValue(HorizontalDirectionalBlock.FACING), random);
        }
    }
}
