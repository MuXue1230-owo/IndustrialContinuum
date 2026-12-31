package io.github.muxue1230.mi.machines.power;

import io.github.muxue1230.mi.api.control.ControlPoint;
import io.github.muxue1230.mi.core.block.BlockProfile;
import io.github.muxue1230.mi.core.block.ProfiledBlock;
import io.github.muxue1230.mi.core.config.MiConfigurable;
import io.github.muxue1230.mi.core.gui.GuiDevice;
import io.github.muxue1230.mi.core.gui.GuiDevices;
import io.github.muxue1230.mi.core.gui.GuiWriter;
import io.github.muxue1230.mi.energy.ThreePhase;
import io.github.muxue1230.mi.machines.MiPower;
import io.github.muxue1230.mi.machines.control.DataNetwork;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

import java.util.Locale;

/** An AC distribution board clips to the cable below it, independent of adjacent feeders. */
public final class FeederBlock extends ProfiledBlock implements EntityBlock {
    public FeederBlock(Properties props) {
        super(props, BlockProfile.fixed(box(1, 0, 1, 15, 2, 15), box(1, 2, 2, 15, 15, 14),
                box(0, 15, 1, 16, 16, 15), box(3, 6, 1, 13, 14, 2), box(11, 3, 0, 13, 6, 2)));
    }

    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new Board(pos, state); }

    private void changed(Level level, BlockPos pos) {
        if (level instanceof ServerLevel sl) {
            DataNetwork.changed();
            LineNetworks.invalidateCached(sl, pos.below());
        }
    }

    @Override protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moving) {
        super.onPlace(state, level, pos, old, moving);
        if (!old.is(this)) changed(level, pos);
    }

    @Override protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moving) {
        if (!next.is(this)) changed(level, pos);
        super.onRemove(state, level, pos, next, moving);
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player p, BlockHitResult hit) {
        if (!level.isClientSide) GuiDevices.tryOpen(level, pos, p);
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    public static final class Board extends BlockEntity implements ControlPoint, GuiDevice, MiConfigurable {
        private static final String[] PHASES = {"ABC", "A", "B", "C"};
        private String label = "";
        private int phase, banks, delay;
        private boolean soft;
        private int testPulse;
        private int trip;
        private long measured = -1;
        private ThreePhase.Reading reading = ThreePhase.Reading.ZERO;

        public Board(BlockPos pos, BlockState state) { super(MiPower.FEEDER_ENTITY.get(), pos, state); }

        int phase() { return phase; }
        int banks() { return banks; }
        boolean soft() { return soft; }
        int delay() { return delay; }
        int testPulse() { return testPulse; }

        void signalTrip(int cause) {
            testPulse = 0;
            if (trip != cause) {
                trip = cause;
                setChanged();
            }
        }

        void sample(ThreePhase.Reading data, long tick) {
            if (tick - measured > 20) testPulse = 0;
            reading = data;
            measured = tick;
        }

        private boolean live() { return level != null && measured >= 0 && level.getGameTime() - measured <= 20; }

        @Override public String label() { return label.isEmpty() ? "feeder" : label; }

        @Override public void setLabel(String value) {
            label = value == null ? "" : value.trim();
            DataNetwork.changed();
            setChanged();
        }

        @Override public double readControl(String field) {
            var r = live() ? reading : ThreePhase.Reading.ZERO;
            return switch (field) {
                case "", "P", "POWER" -> r.p();
                case "Q" -> r.q();
                case "VA" -> r.va();
                case "PF" -> live() ? r.pf() : 0;
                case "IA" -> r.a();
                case "IB" -> r.b();
                case "IC" -> r.c();
                case "NEUTRAL" -> r.neutral();
                case "UNBAL" -> r.imbalance() * 100;
                case "PHASE" -> phase;
                case "CAP" -> banks;
                case "SOFT" -> soft ? 1 : 0;
                case "DELAY" -> delay;
                case "TRIP" -> trip;
                case "LIVE" -> live() ? 1 : 0;
                default -> Double.NaN;
            };
        }

        @Override public boolean writeControl(String field, double value) {
            if (!Double.isFinite(value)) return false;
            int n = (int) Math.clamp(Math.round(value), 0, 8);
            switch (field) {
                case "PHASE" -> phase = Math.min(3, n);
                case "CAP" -> banks = n;
                case "SOFT" -> soft = value > 0;
                case "DELAY" -> delay = Math.min(3, n);
                case "RESET" -> { if (value > 0) signalTrip(0); }
                default -> { return false; }
            }
            setChanged();
            return true;
        }

        private static Component tr(String key, Object... args) { return Component.translatable("mi.feeder." + key, args); }
        private static String fmt(String f, Object... args) { return String.format(Locale.ROOT, f, args); }

        @Override public void writeGui(GuiWriter out) {
            out.tab(tr("meter"));
            if (live()) {
                var r = reading;
                out.value(tr("power"), fmt("%.2f kW / %+.2f kvar", r.p()/1000, r.q()/1000));
                out.value(tr("pf"), fmt("%.3f / %.2f kVA", r.pf(), r.va()/1000));
                out.value(Component.literal("A / B / C"), fmt("%.2f / %.2f / %.2f A", r.a(), r.b(), r.c()));
                out.value(tr("neutral"), fmt("%.2f A / %.1f%%", r.neutral(), 100 * r.imbalance()));
            } else out.line(tr("offline"));
            out.line(tr("trip." + trip));
            out.editor(0, label, false, Component.translatable("mi.gui.label_hint"));
            out.tab(tr("settings"));
            out.button(0, tr("phase", PHASES[phase]));
            out.button(1, tr("cap", banks));
            out.button(2, tr(soft ? "soft" : "direct"));
            out.button(3, tr("delay", delay * LineNetworks.SOLVE_INTERVAL));
            out.tab(tr("relay"));
            out.line(tr("test_hint"));
            out.button(4, tr("earth"));
            out.button(5, tr("short"));
            out.button(6, tr("reset"));
            out.line(tr("trip." + trip));
        }

        @Override public boolean guiButton(ServerPlayer player, int id) {
            if (player.level() != level || player.isSpectator() || !player.mayBuild()
                    || !level.mayInteract(player, worldPosition)) return false;
            return switch (id) {
                case 0 -> writeControl("PHASE", (phase + 1) % 4);
                case 1 -> writeControl("CAP", (banks + 1) % 9);
                case 2 -> writeControl("SOFT", soft ? 0 : 1);
                case 3 -> writeControl("DELAY", (delay + 1) % 4);
                case 4, 5 -> {
                    if (!live() || testPulse != 0) yield false;
                    testPulse = id - 3;
                    yield true;
                }
                case 6 -> writeControl("RESET", 1);
                default -> false;
            };
        }

        @Override public boolean guiText(ServerPlayer p, int id, String text) {
            if (id != 0 || p.isSpectator() || !p.mayBuild() || !p.level().mayInteract(p, worldPosition)) return false;
            setLabel(text);
            return true;
        }

        @Override public void writeConfig(CompoundTag tag, HolderLookup.Provider registries) {
            tag.putString("label", label);
            tag.putInt("phase", phase);
            tag.putInt("banks", banks);
            tag.putInt("delay", delay);
            tag.putBoolean("soft", soft);
        }

        @Override public void readConfig(CompoundTag tag, HolderLookup.Provider registries) {
            label = tag.getString("label").trim();
            phase = Math.clamp(tag.getInt("phase"), 0, 3);
            banks = Math.clamp(tag.getInt("banks"), 0, 8);
            delay = Math.clamp(tag.getInt("delay"), 0, 3);
            soft = tag.getBoolean("soft");
            if (level != null) DataNetwork.changed();
        }

        @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
            super.saveAdditional(tag, registries);
            writeConfig(tag, registries);
            tag.putInt("trip", trip);
        }

        @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
            super.loadAdditional(tag, registries);
            readConfig(tag, registries);
            if (tag.getBoolean(CONFIG_ONLY_KEY)) return;
            trip = Math.clamp(tag.getInt("trip"), 0, 4);
            testPulse = 0;
            measured = -1;
        }
    }
}
