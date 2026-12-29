package io.github.muxue1230.mi.api.plc;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import org.jetbrains.annotations.ApiStatus;

import java.util.Objects;

/**
 * 一次设备事件。服务器主线程同步分发。程序按信息网络上的设备标签订阅，不能直接访问世界对象。
 * code 是设备协议定义的正整数，0 表示无事件，1、2 保留给入出库。value 是有符号 32 位数。
 * itemId 与 mi:item_id 同口径，仅本次运行有效，非物品事件为 0。
 * @since 0.9.0
 */
@ApiStatus.Experimental
public record PlcEvent(ServerLevel level, BlockPos source, int code, int value, int itemId) {
    public static final int STORE = 1;
    public static final int RETRIEVE = 2;

    public PlcEvent {
        Objects.requireNonNull(level);
        source = source.immutable();
        if (code <= 0 || itemId < 0) throw new IllegalArgumentException("Invalid event code or item ID");
    }

    public PlcEvent(ServerLevel level, BlockPos source, int code, int value) {
        this(level, source, code, value, 0);
    }
}
