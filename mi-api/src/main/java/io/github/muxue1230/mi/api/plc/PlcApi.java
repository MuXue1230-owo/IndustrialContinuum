package io.github.muxue1230.mi.api.plc;

import io.github.muxue1230.mi.api.Subscription;
import io.github.muxue1230.mi.api.unit.Units;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.ApiStatus;

import java.util.Collection;
import java.util.Optional;
import java.util.function.Consumer;

/**
 * PLC 指令注册表与预算参数。由 {@code MiApi.plc()} 取得。扫描周期与每周期预算是服务端配置项，
 * 指令实现按这里读取，不要写死。
 */
@ApiStatus.Experimental
public interface PlcApi {
    /** 注册指令；同 id 重复注册抛出 IllegalStateException。 */
    void registerCommand(PlcCommand command);

    /** Register a mailbox command with argument types, its ISA fee and the kind of world effect. */
    default void registerCall(PlcCommand command) { registerCommand(command); }

    Optional<PlcCommand> command(ResourceLocation id);

    Collection<PlcCommand> commands();

    /**
     * 在服务器主线程推送已发生的事件，不执行玩家程序。返回是否已分发（不保证有接收端）。
     * 旧实现或非服务器主线程调用返回 false。仓储模组只需调用 StorageApi.fire，不要重复推送。
     * @since 0.9.0
     */
    default boolean postEvent(PlcEvent event) { return false; }

    /**
     * 订阅所有维度的设备事件。注册方按 level 和 source 过滤，卸载时关闭句柄。
     * 分发期间增删订阅从下一次事件生效。旧实现可以不支持。
     * @since 0.9.0
     */
    default Subscription subscribe(Consumer<PlcEvent> listener) {
        throw new UnsupportedOperationException("PLC events not supported");
    }

    /** 扫描周期（tick），默认 10。 */
    int scanPeriodTicks();

    /** 每台 PLC 每扫描周期的预算单位，默认 1024。 */
    int budgetPerScan();

    /** 库存类查询的计费：扫描的槽位 / 库位数 ÷ 64，向上取整，至少 1。 */
    static int inventoryCost(long slotsScanned) {
        return (int) Math.max(1, Math.min(Integer.MAX_VALUE, Units.standardStacks(slotsScanned)));
    }
}
