package io.github.muxue1230.mi.plc.peripheral;

import java.util.Arrays;

/**
 * Socket-powered SPI sector controller with a world-tick clock. The medium is
 * removable. Only a complete, explicitly sealed sector changes the image.
 * Command and byte offset share the wire so that one lost frame aborts a write
 * instead of shifting the remaining bytes or consuming a later command as data.
 */
public final class SpiMedia {
    public static final int SECTORS = 256, SECTOR_BYTES = 128, CAPACITY = SECTORS * SECTOR_BYTES;
    public static final int ABORT = 1, INFO = 0x1000, READ = 0x2000, WRITE = 0x3000, SEAL = 0x4000;
    public static final int WORD = 0x5000, CLOCK = 0x6000, ALARM = 0x7000, BYTE = 0x8000;

    private final byte[] buffer = new byte[SECTOR_BYTES];
    private byte[] image;
    private boolean valid = true, dirty;
    private int selected = -1, writing = -1, next;
    private long latched, deadline;
    private boolean armed, fired;

    /** No on-card data means factory blank. Corrupt media still exposes the clock. */
    public void mount(byte[] bytes) {
        reset();
        valid = bytes != null && (bytes.length == 0 || bytes.length == CAPACITY);
        image = valid && bytes.length != 0 ? bytes.clone() : null;
        dirty = false;
    }

    public boolean valid() { return valid; }
    public boolean dirty() { return dirty; }
    public void synced() { dirty = false; }

    public byte[] image() {
        if (!valid) throw new IllegalStateException("SPI_MEDIA_INVALID");
        return image == null ? new byte[CAPACITY] : image.clone();
    }

    public void reset() {
        selected = -1;
        latched = deadline = 0;
        armed = fired = false;
        abort();
    }

    private void abort() {
        writing = -1;
        next = 0;
    }

    private int reject() {
        abort();
        return -1;
    }

    /** One edge per arm. The comparator uses game time, independent of daylight and the CPU oscillator. */
    public boolean poll(long now) {
        if (!armed || now < deadline) return false;
        armed = false;
        return fired = true;
    }

    public int transfer(int frame, long now) {
        if (frame < 0 || frame > 0xffff) return reject();
        if ((frame & BYTE) != 0) {
            if (writing < 0 || ((frame >>> 8) & 127) != next) return reject();
            buffer[next] = (byte) frame;
            return ++next;
        }
        int data = frame & 4095;
        if (frame == ABORT) {
            abort();
            return 0;
        }
        if (writing >= 0 && (frame & 0xf000) != SEAL) return reject();
        return switch (frame & 0xf000) {
            case 0 -> data == 0 ? Spi.MEDIA : -1;
            case INFO -> switch (data) {
                case 0 -> valid ? SECTORS : 0;
                case 1 -> SECTOR_BYTES;
                default -> -1;
            };
            case READ -> {
                selected = valid && data < SECTORS ? data : -1;
                yield selected;
            }
            case WRITE -> {
                if (!valid || data >= SECTORS) yield reject();
                next = 0;
                yield writing = data;
            }
            case SEAL -> {
                if (writing != data || next != SECTOR_BYTES) yield reject();
                int offset = data * SECTOR_BYTES;
                if (image == null) image = new byte[CAPACITY];
                if (!Arrays.equals(image, offset, offset + SECTOR_BYTES, buffer, 0, SECTOR_BYTES)) {
                    System.arraycopy(buffer, 0, image, offset, SECTOR_BYTES);
                    dirty = true;
                }
                abort();
                yield data;
            }
            case WORD -> {
                if (selected < 0 || data >= SECTOR_BYTES / 2) yield -1;
                int offset = selected * SECTOR_BYTES + data * 2;
                yield image == null ? 0 : (image[offset] & 255) | (image[offset + 1] & 255) << 8;
            }
            case CLOCK -> {
                if (data == 0) latched = now;
                if (data == 4) yield fired ? 2 : armed ? 1 : 0;
                yield data < 4 ? (int) (latched >>> (data * 16)) & 0xffff : -1;
            }
            case ALARM -> {
                if (now > Long.MAX_VALUE - data) yield -1;
                deadline = now + data;
                armed = data != 0;
                fired = false;
                yield data;
            }
            default -> -1;
        };
    }
}
