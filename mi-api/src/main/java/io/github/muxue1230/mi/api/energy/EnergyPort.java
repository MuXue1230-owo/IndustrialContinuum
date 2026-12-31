package io.github.muxue1230.mi.api.energy;

import net.minecraft.core.Direction;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

/**
 * MI 能源端口（多方块框架 6.1）。物品、流体和 FE 走加载器的通用能力；
 * 电压等级、介质这类 Core 特有语义通过本接口暴露，衍生模组（如 MI: Nuclear）直接经此接入电网与蒸汽网络。
 */
public interface EnergyPort {
    EnergyMedium medium();

    /** 电能端口的电压等级；其他介质为 null。 */
    @Nullable
    VoltageTier tier();

    /** 本 tick 最多还能接收的能量 J。 */
    long acceptable();

    /** 本 tick 最多还能输出的能量 J。 */
    long available();

    /** @return 实际接收的 J */
    long insert(long joules, boolean simulate);

    /** @return 实际取出的 J */
    long extract(long joules, boolean simulate);

    /** 电流类型（主规格 4.6）；默认交直流通用。0.5 新增。 */
    @org.jetbrains.annotations.ApiStatus.Experimental
    default CurrentType currentType() {
        return CurrentType.ANY;
    }

    /**
     * 分面设备。方向从设备朝外，返回 null 的面封闭。共享同一个端口的多个面应返回同一个实例。
     * 同时实现 EnergyPort 时优先使用分面规则。@since 0.10.0
     */
    @ApiStatus.Experimental
    interface Sided {
        @Nullable EnergyPort energyPort(Direction side);
    }

    /** 显式标识储能设备。空仓或满仓时仍参与先供负载、再用余量充电的调度。@since 0.10.0 */
    @ApiStatus.Experimental
    interface Storage extends EnergyPort {}

    /**
     * 可选的轴端。能量仍按焦耳结算，转速按 rpm、扭矩按 N·m、额定功率按 W。
     * 负载可在无能量转移的求解周期收到转速心跳。断轴后不再产生心跳。
     * @since 0.10.0
     */
    @ApiStatus.Experimental
    interface Rotary extends EnergyPort {
        @Override default EnergyMedium medium() { return EnergyMedium.MECHANICAL; }
        @Override default @Nullable VoltageTier tier() { return null; }
        default double rpm() { return 0; }
        default long ratedPower() { return Long.MAX_VALUE; }
        default double maxTorque() { return Double.POSITIVE_INFINITY; }
        default double loadTorque() { return 0; }
        default void onLoad(double torque) {}
        default void onRotation(double rpm) {}
    }
}
