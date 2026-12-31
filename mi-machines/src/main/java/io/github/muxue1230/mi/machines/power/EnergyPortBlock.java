package io.github.muxue1230.mi.machines.power;

import io.github.muxue1230.mi.api.energy.EnergyMedium;
import io.github.muxue1230.mi.api.energy.VoltageTier;
import io.github.muxue1230.mi.api.multiblock.PortRole;
import io.github.muxue1230.mi.api.multiblock.PortType;
import io.github.muxue1230.mi.logistics.port.PortBlock;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

/** 能源口方块：介质 + 电压等级 + 缓冲容量（约 1 秒的额定功率）+ 方向（设施取用 CONSUME / 设施产出 PRODUCE）。 */
public class EnergyPortBlock extends PortBlock {
    private final EnergyMedium medium;
    private final @Nullable VoltageTier tier;
    private final long capacity;

    public EnergyPortBlock(Properties properties, PortType type, PortRole role, EnergyMedium medium, @Nullable VoltageTier tier, long capacity) {
        super(properties, type, role, EnergyPortBlockEntity::new);
        this.medium = medium;
        this.tier = tier;
        this.capacity = capacity;
    }

    // A full outlet can outlive the last generation event. A newly connected
    // line must see that stored charge even if its prime mover has gone idle.
    @Override public <T extends BlockEntity> @Nullable BlockEntityTicker<T> getTicker(
            Level level, BlockState state, BlockEntityType<T> type) {
        if (level.isClientSide || role() != PortRole.PRODUCE || medium.equals(EnergyMedium.MECHANICAL)) return null;
        return (l, pos, s, be) -> {
            if (be instanceof EnergyPortBlockEntity port && port.buffer().stored() > 0
                    && (l.getGameTime() + pos.asLong()) % LineNetworks.SOLVE_INTERVAL == 0)
                port.resumeOutput((ServerLevel) l);
        };
    }

    public EnergyMedium medium() {
        return medium;
    }

    public @Nullable VoltageTier tier() {
        return tier;
    }

    public long capacity() {
        return capacity;
    }
}
