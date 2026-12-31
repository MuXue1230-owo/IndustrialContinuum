package io.github.muxue1230.mi.plc.peripheral;

import org.junit.jupiter.api.Test;

import static io.github.muxue1230.mi.plc.peripheral.SpiMedia.*;
import static org.junit.jupiter.api.Assertions.*;

class SpiMediaTest {
    private static void payload(SpiMedia card, int sector, int size, int xor) {
        assertEquals(sector, card.transfer(WRITE | sector, 0));
        for (int i = 0; i < size; i++)
            assertEquals(i + 1, card.transfer(BYTE | i << 8 | (i ^ xor), 0));
    }

    @Test void onlyCompleteMatchedSectorsSurviveRemoval() {
        var card = new SpiMedia();
        assertTrue(Spi.matches(Spi.card("mi:spi_media_card", Spi.MEDIA)));
        assertEquals(Spi.MEDIA, card.transfer(0, 0));
        assertEquals(SECTORS, card.transfer(INFO, 0));
        assertEquals(SECTOR_BYTES, card.transfer(INFO + 1, 0));
        assertEquals(-1, card.transfer(READ + SECTORS, 0));
        assertEquals(-1, card.transfer(WRITE + SECTORS, 0));
        assertEquals(-1, card.transfer(WORD, 0));
        for (int s = 0; s < SECTORS; s++) {
            payload(card, s, SECTOR_BYTES, s);
            assertEquals(s, card.transfer(SEAL | s, 0));
        }
        assertTrue(card.dirty());
        var image = card.image();
        card.mount(image);
        image[0] = -1;
        assertFalse(card.dirty());
        for (int s = 0; s < SECTORS; s++) {
            assertEquals(s, card.transfer(READ | s, 100));
            for (int i = 0; i < SECTOR_BYTES; i += 2)
                assertEquals((i ^ s) | ((i + 1) ^ s) << 8, card.transfer(WORD | (i / 2), 100));
        }
        assertEquals(-1, card.transfer(WORD | 64, 0));
        payload(card, 255, SECTOR_BYTES, 255);
        assertEquals(255, card.transfer(SEAL | 255, 0));
        assertFalse(card.dirty(), "Repeated data must not dirty the entire inventory");
    }

    @Test void everyTornWriteOffsetAndInvalidCommandPreservePriorContents() {
        var card = new SpiMedia();
        payload(card, 7, SECTOR_BYTES, 41);
        assertEquals(7, card.transfer(SEAL + 7, 0));
        var sealed = card.image();
        card.synced();
        for (int n = 0; n <= SECTOR_BYTES; n++) {
            payload(card, 7, n, 42);
            card.reset();
            assertEquals(-1, card.transfer(SEAL + 7, 0));
            payload(card, 7, n, 43);
            assertEquals(-1, card.transfer(n == SECTOR_BYTES ? SEAL + 8 : SEAL + 7, 0));
            assertFalse(card.dirty());
        }
        for (int unexpected : new int[]{BYTE | 0x200, BYTE | 0x400, READ, CLOCK, WRITE, 0}) {
            payload(card, 7, 3, 8);
            assertEquals(-1, card.transfer(unexpected, 0));
            assertEquals(-1, card.transfer(BYTE | 0x300, 0));
        }
        assertArrayEquals(sealed, card.image());
        card.mount(new byte[CAPACITY - 1]);
        assertFalse(card.valid());
        assertEquals(0, card.transfer(INFO, 0));
        assertEquals(-1, card.transfer(WRITE | 5, 0));
        assertEquals(300, card.transfer(CLOCK, 300));
        assertThrows(IllegalStateException.class, card::image);
    }

    @Test void latchedClockCrossesAWordRolloverAndComparatorIsOneShot() {
        var card = new SpiMedia();
        long tick = 0x1234_5678_9abc_ffffL;
        assertEquals(65535, card.transfer(CLOCK, tick));
        assertEquals(0x9abc, card.transfer(CLOCK + 1, tick + 1));
        assertEquals(0x5678, card.transfer(CLOCK + 2, tick + 2));
        assertEquals(0x1234, card.transfer(CLOCK + 3, tick + 3));
        assertEquals(10, card.transfer(ALARM | 10, tick));
        assertEquals(1, card.transfer(CLOCK + 4, tick));
        assertFalse(card.poll(tick + 9));
        assertTrue(card.poll(tick + 10));
        assertFalse(card.poll(tick + 11));
        assertEquals(2, card.transfer(CLOCK + 4, tick + 11));
        assertEquals(0, card.transfer(ALARM, tick + 11));
        assertEquals(0, card.transfer(CLOCK + 4, tick + 11));
        card.transfer(ALARM | 5, tick);
        card.reset();
        assertFalse(card.poll(tick + 5));
        assertEquals(4, card.transfer(CLOCK, tick + 5));
    }
}
