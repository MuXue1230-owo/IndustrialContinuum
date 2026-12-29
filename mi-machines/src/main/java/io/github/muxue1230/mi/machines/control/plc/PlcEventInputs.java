package io.github.muxue1230.mi.machines.control.plc;

import io.github.muxue1230.mi.api.MiApi;
import io.github.muxue1230.mi.api.control.DataLabeled;
import io.github.muxue1230.mi.api.plc.PlcEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;

import java.util.IdentityHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Server-thread side of the event inputs. One bounded ring per observed device, independent
 * cursors per physical reader. No world, BE, item stack or Java callback enters a CPU job.
 */
public final class PlcEventInputs {
    static final int CAPACITY = 32;
    // A removed source must not keep the level alive, or donate messages to its replacement.
    private static final Map<BlockEntity, History> SOURCES = new WeakHashMap<>();
    private Map<History, Cursor> cursors;

    private record Message(int code, int value, int item) {}

    private static final class History {
        final Message[] ring = new Message[CAPACITY];
        long end;

        void append(PlcEvent event) {
            ring[(int) (end++ % CAPACITY)] = new Message(event.code(), event.value(), event.itemId());
        }
    }

    static void publish(PlcEvent event) {
        if (SOURCES.isEmpty()) return;
        ServerLevel level = event.level();
        var pos = event.source();
        if (!level.isInWorldBounds(pos) || !level.isLoaded(pos)) return;
        var source = level.getBlockEntity(pos);
        // A rack may announce the transfer from an indexed member instead of the controller.
        if (!(source instanceof DataLabeled)) {
            var ref = MiApi.structures().structureAt(level, pos);
            if (ref.isEmpty()) return;
            source = level.getBlockEntity(ref.get().controllerPos());
        }
        if (source == null || source.isRemoved()) return;
        var history = SOURCES.get(source);
        if (history != null) history.append(event);
    }

    static void clearSources() { SOURCES.clear(); }

    private static final class Cursor {
        long next;
        boolean sampled;
        int lost, depth;
        Message head;

        Cursor(History history) { next = history.end; } // Never replay pre-subscription events.

        void sample(History history) {
            if (sampled) return;
            sampled = true;
            long skipped = Math.max(0, history.end - CAPACITY - next);
            lost = (int) Math.min(skipped, Integer.MAX_VALUE);
            next += skipped;
            depth = (int) (history.end - next);
            head = depth == 0 ? null : history.ring[(int) (next % CAPACITY)];
        }
    }

    public static boolean isEventField(String field) {
        if (field == null || !field.regionMatches(true, 0, "MI_EVENT", 0, 8)) return false;
        return switch (field.toUpperCase(Locale.ROOT)) {
            case "MI_EVENT", "MI_EVENT_VALUE", "MI_EVENT_ITEM", "MI_EVENT_DEPTH", "MI_EVENT_LOST" -> true;
            default -> false;
        };
    }

    /** Called only for a resolved device on this reader's data network, once per requested field. */
    public double read(ServerLevel level, DataLabeled device, String field) {
        if (!(device instanceof BlockEntity be) || be.isRemoved() || be.getLevel() != level
                || !level.isLoaded(be.getBlockPos()) || level.getBlockEntity(be.getBlockPos()) != be)
            return Double.NaN;
        if (cursors == null) cursors = new IdentityHashMap<>();
        var source = SOURCES.computeIfAbsent(be, ignored -> new History());
        var cursor = cursors.computeIfAbsent(source, Cursor::new);
        cursor.sample(source);
        return switch (field.toUpperCase(Locale.ROOT)) {
            case "MI_EVENT" -> cursor.head == null ? 0 : cursor.head.code();
            case "MI_EVENT_VALUE" -> cursor.head == null ? 0 : cursor.head.value();
            case "MI_EVENT_ITEM" -> cursor.head == null ? 0 : cursor.head.item();
            case "MI_EVENT_DEPTH" -> cursor.depth;
            case "MI_EVENT_LOST" -> cursor.lost;
            default -> Double.NaN;
        };
    }

    /** One stable message per reader/source/scan, even if several fields or aliases read it. */
    public void commit() {
        if (cursors == null) return;
        var it = cursors.values().iterator();
        while (it.hasNext()) {
            var cursor = it.next();
            if (!cursor.sampled) {
                it.remove(); // Unplugged or unbound since the previous scan.
                continue;
            }
            if (cursor.head != null) cursor.next++;
            cursor.sampled = false;
            cursor.head = null;
        }
        if (cursors.isEmpty()) cursors = null;
    }

    public void reset() { cursors = null; }
}
