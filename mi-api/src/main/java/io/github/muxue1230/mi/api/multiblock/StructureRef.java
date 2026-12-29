package io.github.muxue1230.mi.api.multiblock;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.ApiStatus;

/**
 * 成员归属的值快照。structureId 是结构定义 ID，同一维度中不同实例由控制器位置区分。
 * 不持有区块、方块实体或业务逻辑。跨 tick 使用前应重新查询。
 * @since 0.9.0
 */
@ApiStatus.Experimental
public record StructureRef(ResourceLocation structureId, BlockPos controllerPos, StructureState state) {
    public StructureRef {
        controllerPos = controllerPos.immutable();
    }
}
