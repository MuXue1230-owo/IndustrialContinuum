package io.github.muxue1230.mi.multiblock.blueprint;

/** 客户端当前显示的建造投影（由平台层的渲染代码读取）。 */
public final class BlueprintClient {
    private static volatile BlueprintPayload current;

    private BlueprintClient() {}

    private static net.minecraft.core.BlockPos port;
    private static java.lang.ref.WeakReference<net.minecraft.world.level.Level> markedLevel;
    private static long until;

    /** A short-lived local marker, independent of the active construction plan. */
    public static void mark(net.minecraft.world.level.Level level, net.minecraft.core.BlockPos pos) {
        port = pos.immutable();
        markedLevel = new java.lang.ref.WeakReference<>(level);
        until = level.getGameTime() + 200;
    }

    public static net.minecraft.core.BlockPos marked(net.minecraft.world.level.Level level) {
        return markedLevel != null && markedLevel.get() == level && level.getGameTime() < until ? port : null;
    }

    public static void accept(BlueprintPayload p) {
        current = p.total() < 0 ? null : p;
    }

    public static BlueprintPayload current() {
        return current;
    }
}
