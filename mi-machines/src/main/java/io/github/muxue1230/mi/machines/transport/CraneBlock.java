package io.github.muxue1230.mi.machines.transport;

import io.github.muxue1230.mi.core.block.BlockProfile;
import io.github.muxue1230.mi.core.block.ProfiledBlock;
import io.github.muxue1230.mi.core.gui.GuiWriter;
import io.github.muxue1230.mi.machines.MiTransport;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/** The hook is the sole owner of a lifted carrier. A changed span cannot redirect an in-flight load. */
public final class CraneBlock extends HandlingBlock {
    private final boolean gantry;

    public CraneBlock(Properties props, boolean gantry) {
        super(props, BlockProfile.facing(box(0,11,0,16,16,16), box(1,5,1,15,11,15),
                box(4,3,4,12,5,12), box(0,6,2,1,10,14), box(15,6,2,16,10,14)));
        this.gantry = gantry;
    }
    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new Hoist(pos, state); }

    public static final class Rail extends ProfiledBlock {
        public Rail(Properties props) {
            super(props, BlockProfile.facing(box(2,12,0,14,16,16), box(4,7,0,12,12,16), box(1,5,0,15,7,16)));
            registerDefaultState(stateDefinition.any().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH));
        }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            builder.add(BlockStateProperties.HORIZONTAL_FACING);
        }
        @Override public BlockState getStateForPlacement(BlockPlaceContext ctx) {
            return defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, ctx.getHorizontalDirection());
        }
    }

    public static final class Hoist extends Drive {
        private final boolean gantry;
        private int span, time, homeDepth, farDepth, retry;
        private boolean returning, moving;
        private Direction track;
        private long syncTime;
        private ItemStack visual = ItemStack.EMPTY;
        private LadleView ladle = LadleView.ABSENT;

        public LadleView ladle() { return ladle; }

        public Hoist(BlockPos pos, BlockState state) {
            super(MiTransport.CRANE_ENTITY.get(), pos, state, 1);
            gantry = ((CraneBlock) state.getBlock()).gantry;
            track = facing();
        }
        @Override public boolean canPlaceItem(int i, ItemStack s) { return false; }
        @Override public net.minecraft.world.Container guiContainer() { return null; }
        private int maxSpan() { return gantry ? 48 : 16; }
        private int moveTicks() { return gantry ? 3 : 5; }
        private int depthLimit() { return gantry ? 8 : 5; }
        private int duration() { return span * moveTicks() + (homeDepth + farDepth) * 3; }

        private int findDock(ServerLevel sl, BlockPos pos) {
            for (int d = 1; d <= depthLimit(); d++) {
                var p = pos.below(d);
                if (!sl.isLoaded(p)) break;
                if (d >= 2 && sl.getBlockEntity(p) instanceof FreightDockBlock.Dock) return d;
                if (!sl.getBlockState(p).getCollisionShape(sl, p).isEmpty()) break;
            }
            return 0;
        }
        private boolean supported(ServerLevel sl, BlockPos top) {
            for (var d : new Direction[]{track.getClockWise(), track.getCounterClockWise()}) {
                var column = top.relative(d);
                int i = 0;
                for (; i <= depthLimit() + 1; i++) {
                    var p = column.below(i);
                    if (!sl.isLoaded(p)) return false;
                    var s = sl.getBlockState(p);
                    if (!s.is(MiTransport.GANTRY_LEG.get())) {
                        if (i < 2 || !s.isFaceSturdy(sl, p, Direction.UP)) return false;
                        break;
                    }
                }
                if (i > depthLimit() + 1) return false;
            }
            return true;
        }
        private boolean rail(ServerLevel sl, BlockPos p) {
            var s = sl.getBlockState(p);
            return s.is(MiTransport.CRANE_RAIL.get())
                    && s.getValue(BlockStateProperties.HORIZONTAL_FACING).getAxis() == track.getAxis();
        }
        private record Ends(FreightDockBlock.Dock home, FreightDockBlock.Dock far) {}

        private Ends inspect(ServerLevel sl) {
            boolean idle = !returning && time == 0 && isEmpty();
            if (idle) track = facing();
            if (track != facing()) return null;
            int n = 0;
            var end = worldPosition;
            while (n <= maxSpan()) {
                var next = end.relative(track);
                if (!sl.isLoaded(next)) return null;
                if (!rail(sl, next)) break;
                if (!sl.getBlockState(next.below()).getCollisionShape(sl, next.below()).isEmpty()) return null;
                end = next;
                n++;
            }
            if (n < 1 || n > maxSpan()) return null;
            int start = findDock(sl, worldPosition), finish = findDock(sl, end);
            if (start == 0 || finish == 0) return null;
            if (gantry && (!supported(sl, worldPosition) || !supported(sl, end))) return null;
            if (!idle && (n != span || start != homeDepth || finish != farDepth)) return null;
            span = n;
            homeDepth = start;
            farDepth = finish;
            return new Ends((FreightDockBlock.Dock) sl.getBlockEntity(worldPosition.below(start)),
                    (FreightDockBlock.Dock) sl.getBlockEntity(end.below(finish)));
        }

        private void sync() {
            if (level instanceof ServerLevel sl) {
                ladle = LadleView.of(getItem(0), sl.getGameTime());
                sl.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
            }
            setChanged();
        }
        private void pause(int code) {
            retry = 4;
            if (status != code || moving) {
                status = code;
                moving = false;
                sync();
            }
        }
        @Override protected void tick(ServerLevel sl) {
            // In a power cut the load can solidify while suspended. Motion packets have stopped.
            if (!moving && !isEmpty() && (sl.getGameTime() + worldPosition.asLong()) % 20 == 0) {
                var next = LadleView.of(getItem(0), sl.getGameTime());
                if (!next.equals(ladle)) {
                    ladle = next;
                    sl.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
                }
            }
            if (!enabled) { pause(0); return; }
            if (retry > 0) { retry--; return; }
            var ends = inspect(sl);
            if (ends == null) { pause(2); return; }
            int cost = isEmpty() && returning && time > 0 ? 35 : gantry ? 150 : 90;
            if (energy < cost) { pause(4); return; }
            var source = returning ? ends.far : ends.home;
            var dest = returning ? ends.home : ends.far;
            boolean picked = false;
            if (time == 0 && isEmpty()) {
                // Return light if a player or a second crane already collected the empty carrier.
                if (!returning || !source.getItem(0).isEmpty()) {
                    if (!source.ready()) { pause(1); return; }
                    if (!dest.canReceive(source.getItem(0))) { pause(3); return; }
                    var load = source.lift();
                    if (load.isEmpty()) { pause(1); return; }
                    setItem(0, load);
                    picked = true;
                }
            }
            if (time < duration()) {
                energy -= cost;
                time++;
                status = returning ? 6 : 5;
                boolean resume = !moving;
                moving = true;
                if (picked || resume || time % 10 == 0) sync();
                else setChanged();
            }
            if (time == duration()) {
                if (!isEmpty()) {
                    if (!dest.lower(getItem(0))) { pause(3); return; }
                    items.set(0, ItemStack.EMPTY);
                    moved++;
                }
                returning = !returning;
                time = 0;
                moving = false;
                status = 1;
                sync();
            }
        }

        @Override public double readControl(String field) {
            return switch (field) {
                case "SPAN" -> span;
                case "RETURN" -> returning ? 1 : 0;
                case "LOAD" -> isEmpty() ? 0 : 1;
                case "PROGRESS" -> duration() > 0 ? (double) time / duration() : 0;
                default -> super.readControl(field);
            };
        }
        @Override public void writeGui(GuiWriter out) {
            out.tab(tr("hook"));
            out.line(tr("hoist." + (enabled ? status : 0)));
            out.value(tr("span"), span + " / " + maxSpan() + " m");
            if (!isEmpty()) out.line(getItem(0).getHoverName());
            out.line(tr(gantry ? "legs" : "rails"));
            transitBar(out, readControl("PROGRESS"));
            out.tab(tr("drive"));
            controls(out);
        }

        public record Pose(Direction dir, float offset, float drop, ItemStack load) {}
        public Pose pose(float partial) {
            float elapsed = moving && level != null ? Math.clamp(level.getGameTime() - syncTime + partial, 0f, 10f) : 0;
            float t = Math.min(duration(), time + elapsed);
            if (returning) t = duration() - t;
            float x = Math.clamp((t - homeDepth * 3) / moveTicks(), 0f, (float) span);
            float y = Math.max(0, Math.max(homeDepth - t / 3, farDepth - (duration() - t) / 3));
            return new Pose(track, x, 0.45f + Math.max(0, y - 1.75f), visual);
        }
        private void motion(CompoundTag t) {
            t.putInt("span", span);
            t.putInt("home", homeDepth);
            t.putInt("far", farDepth);
            t.putInt("time", time);
            t.putInt("dir", track.ordinal());
            t.putBoolean("return", returning);
        }
        private void readMotion(CompoundTag t) {
            span = Math.clamp(t.getInt("span"), 0, maxSpan());
            homeDepth = Math.clamp(t.getInt("home"), 0, depthLimit());
            farDepth = Math.clamp(t.getInt("far"), 0, depthLimit());
            time = Math.clamp(t.getInt("time"), 0, duration());
            track = t.contains("dir") ? Direction.from3DDataValue(t.getInt("dir")) : facing();
            returning = t.getBoolean("return");
        }

        @Override public CompoundTag getUpdateTag(HolderLookup.Provider regs) {
            var t = new CompoundTag();
            motion(t);
            t.putBoolean("trolley", true);
            t.putBoolean("moving", moving);
            if (!isEmpty()) {
                t.putString("shell", BuiltInRegistries.ITEM.getKey(getItem(0).getItem()).toString());
                if (FreightItem.ladle(getItem(0))) LadleView.of(getItem(0), level == null ? 0 : level.getGameTime()).write(t);
            }
            return t;
        }
        @Override public ClientboundBlockEntityDataPacket getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
        @Override protected void saveAdditional(CompoundTag t, HolderLookup.Provider r) {
            super.saveAdditional(t, r);
            motion(t);
        }
        @Override protected void loadAdditional(CompoundTag t, HolderLookup.Provider r) {
            if (t.getBoolean("trolley") && (level == null || level.isClientSide)) {
                readMotion(t);
                moving = t.getBoolean("moving");
                syncTime = level == null ? 0 : level.getGameTime();
                ladle = LadleView.read(t);
                var id = ResourceLocation.tryParse(t.getString("shell"));
                visual = id == null ? ItemStack.EMPTY : BuiltInRegistries.ITEM.get(id).getDefaultInstance();
                return;
            }
            super.loadAdditional(t, r);
            if (!t.getBoolean(CONFIG_ONLY_KEY)) readMotion(t);
        }
    }
}
