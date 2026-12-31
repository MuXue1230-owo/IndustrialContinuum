package io.github.muxue1230.mi.api.port;

import io.github.muxue1230.mi.api.energy.EnergyMedium;
import io.github.muxue1230.mi.api.energy.EnergyPort;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

/**
 * 通过 {@link io.github.muxue1230.mi.api.MiApi#ports()} 在服务器主线程查询当前设备的 MI 端口。
 * side 为目标设备朝外的接触面。未加载、接口不匹配或该面封闭时返回 null，不加载区块。
 * 仅在当前操作内使用返回值，不跨刻保留。插入和取出都以实际执行结果为准。
 * 普通容器请使用库存 API。线路、管段和设备端点是不同的方块。
 * @since 0.10.0
 */
@ApiStatus.Experimental
public interface PortApi {
    /** 直接传输前由调用方核对双方的电压与电流类型。轴端可通过 EnergyPort.Rotary 传递转速。 */
    @Nullable EnergyPort energy(ServerLevel level, BlockPos pos, EnergyMedium medium, Direction side);

    @Nullable ItemEndpoint item(ServerLevel level, BlockPos pos, Direction side);

    @Nullable FluidEndpoint fluid(ServerLevel level, BlockPos pos, Direction side);
}
