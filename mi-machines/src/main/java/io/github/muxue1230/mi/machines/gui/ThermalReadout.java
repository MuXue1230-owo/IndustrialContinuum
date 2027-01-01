package io.github.muxue1230.mi.machines.gui;

import io.github.muxue1230.mi.core.config.MiClientConfig;
import io.github.muxue1230.mi.machines.logic.ProcessMachineLogic;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import org.jetbrains.annotations.Nullable;

/** Render the existing facility snapshot. A hot, empty furnace has no running recipe. */
public final class ThermalReadout {
    private ThermalReadout() {}

    public static @Nullable MutableComponent statusLine(CompoundTag snapshot) {
        String reason = snapshot.getString("reason");
        boolean holding = snapshot.getBoolean("at_setpoint");
        if (!"blocked".equals(snapshot.getString("status"))
                || (!holding && !ProcessMachineLogic.PREHEATING.translationKey().equals(reason))) return null;
        boolean paused = false;
        var line = Component.translatable(reason);
        double c = Double.NaN, target = Double.NaN, heat = Double.NaN;
        for (var tag : snapshot.getList("dp", Tag.TAG_COMPOUND)) {
            var row = (CompoundTag) tag;
            switch (row.getString("k")) {
                case "temperature" -> c = row.getDouble("n");
                case "sp" -> target = row.getDouble("n");
                case "quota" -> paused = row.getDouble("n") == 0;
                case "heat" -> heat = row.getDouble("n");
            }
        }
        // A dual-furnace plant has separate coil and tower readings, no single temperature.
        if (!Double.isFinite(c)) return line;
        if (holding) return Component.translatable(paused ? "mi.gui.hold_paused" : "mi.gui.hold_ready",
                MiClientConfig.temperature(c, 0));
        boolean thermostat = heat < 0 && Double.isFinite(target);
        line.append(" · ").append(MiClientConfig.temperature(c, 0, !thermostat));
        if (thermostat) return line.append(" → ").append(MiClientConfig.temperature(target, 0));
        if (heat >= 0 && Double.isFinite(heat)) line.append(" · " + Math.round(heat) + "%");
        return line;
    }

    public static String value(CompoundTag row) {
        String key = row.getString("k");
        if (("heat".equals(key) || "tower_heat".equals(key)) && row.contains("n")) {
            double n = row.getDouble("n");
            if (n == -1) return Component.translatable("mi.gui.heat_auto").getString();
            if (n >= 0 && n <= 100) return Math.round(n) + "%";
        }
        return row.getString("v");
    }
}
