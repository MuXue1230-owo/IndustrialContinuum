package io.github.muxue1230.mi.core.api;

import io.github.muxue1230.mi.api.Subscription;
import io.github.muxue1230.mi.api.plc.PlcApi;
import io.github.muxue1230.mi.api.plc.PlcCommand;
import io.github.muxue1230.mi.api.plc.PlcEvent;
import io.github.muxue1230.mi.core.MiCore;
import io.github.muxue1230.mi.core.config.MiServerConfig;
import net.minecraft.resources.ResourceLocation;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

/** {@link PlcApi} 的 Core 实现：指令注册表；预算参数读服务端配置。PLC 本体见 mi-machines 的 control.plc。 */
public final class PlcApiImpl implements PlcApi {
    public static final PlcApiImpl INSTANCE = new PlcApiImpl();
    private final Map<ResourceLocation, PlcCommand> commands = new ConcurrentHashMap<>();
    private final List<Consumer<PlcEvent>> listeners = new CopyOnWriteArrayList<>();

    private PlcApiImpl() {}

    @Override
    public void registerCommand(PlcCommand command) {
        if (commands.putIfAbsent(command.id(), command) != null) {
            throw new IllegalStateException("PLC 指令重复注册：" + command.id());
        }
    }

    @Override
    public Optional<PlcCommand> command(ResourceLocation id) {
        return Optional.ofNullable(commands.get(id));
    }

    @Override
    public Collection<PlcCommand> commands() {
        return List.copyOf(commands.values());
    }

    @Override
    public Subscription subscribe(Consumer<PlcEvent> listener) {
        Consumer<PlcEvent> registration = listener::accept;
        listeners.add(registration);
        return () -> listeners.remove(registration);
    }

    @Override
    public boolean postEvent(PlcEvent event) {
        if (!event.level().getServer().isSameThread()) return false;
        for (var listener : listeners) {
            try {
                listener.accept(event);
            } catch (RuntimeException e) {
                // A physical transfer has already committed. A subscriber cannot roll it back.
                MiCore.LOGGER.error("PLC event listener failed for {} at {}", event.code(), event.source(), e);
            }
        }
        return true;
    }

    @Override
    public int scanPeriodTicks() {
        return MiServerConfig.plcScanPeriodTicks;
    }

    @Override
    public int budgetPerScan() {
        return MiServerConfig.plcBudgetPerScan;
    }
}
