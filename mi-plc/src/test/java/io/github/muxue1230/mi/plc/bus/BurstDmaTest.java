package io.github.muxue1230.mi.plc.bus;

import io.github.muxue1230.mi.plc.peripheral.ExpansionWindow;
import io.github.muxue1230.mi.plc.peripheral.InterruptController;
import io.github.muxue1230.mi.plc.peripheral.Spi;
import io.github.muxue1230.mi.plc.peripheral.SpiMedia;
import io.github.muxue1230.mi.plc.peripheral.SpiNic;
import org.junit.jupiter.api.Test;

import static io.github.muxue1230.mi.plc.bus.BoardBridge.*;
import static io.github.muxue1230.mi.plc.bus.BoardBridgeTest.*;
import static io.github.muxue1230.mi.plc.bus.MemoryBus.Access.WRITE;
import static io.github.muxue1230.mi.plc.peripheral.SpiMedia.*;
import static org.junit.jupiter.api.Assertions.*;

class BurstDmaTest {
    private final MemoryBus b = board();
    private final InterruptController irq = new InterruptController();
    private final Spi.Pins pins = new Spi.Pins(4, 1024, 0, 0, 0);
    private final Spi.Slave chip = new Spi.Slave();
    private final ExpansionWindow card = new ExpansionWindow(b, irq, 1, Spi.card("mi:spi_media_card", Spi.MEDIA));

    BurstDmaTest() { b.bridge().connect(irq::latch, 65536, 32); }

    private void begin(int mode, int src, int dst, int n) {
        b.write(SRC, 4, src);
        b.write(DST, 4, dst);
        b.write(DMA, 4, mode << 16 | n);
        b.write(GO, 4, 1);
    }

    @Test void dmaUsesTheSlotDomainAndPinsBothRxPagesBeforePost() {
        int count = SECTOR_BYTES + 2;
        map(b, SPI1, 0xb800, 0, 0x8001, 0x9002, 0xa002);
        b.write(0x8000, 2, SpiMedia.WRITE | 37);
        for (int i = 0; i < SECTOR_BYTES; i++) b.write(0x8002 + i * 2, 2, BYTE | i << 8 | i);
        b.write(0x8102, 2, SEAL | 37);
        begin(SPI1_BURST, 0, 0x1ffe, 2 * count);
        assertEquals(DMA_BUSY, b.read(GO, 4));
        assertEquals(count * Spi.CLOCKS + count + 1, b.estimate(GO, 4, WRITE));
        assertEquals(count, card.pendingFrames());
        assertTrue(card.pending(Spi.TX));
        assertEquals(0, irq.pending());
        assertFalse(chip.media().dirty());
        // Neither source edits nor second-page remaps after GO change an issued burst.
        b.write(0x8000, 2, 0);
        b.write(0xb808, 4, 0xb002);
        assertEquals(37, chip.commit(card, Spi.MEDIA, pins, 2));
        assertEquals(count, chip.lastFrames());
        assertEquals(DMA_DONE, b.read(GO, 4));
        assertEquals(1 << IRQ_DMA, irq.pending());
        assertEquals(37, b.read(0x9ffe, 2));
        assertEquals(1, b.read(0xa000, 2));
        assertEquals(37, b.read(0xa100, 2));
        assertEquals(0, b.read(0xb000, 2));
        assertTrue(chip.media().dirty());
        assertEquals(37, chip.media().transfer(READ + 37, 3));
        assertEquals(0x7f7e, chip.media().transfer(WORD + 63, 3));
        assertEquals(0, card.pendingFrames());
        assertNull(chip.commit(card, Spi.MEDIA, pins, 3));
        assertEquals(0, chip.lastFrames());
    }

    @Test void rejectedSecondPageRomAndInvalidLengthsNeverReachADevice() {
        map(b, SPI1, 0xb800, 0, 0x8001, 0x9002, 0xa001);
        b.write(0x8000, 2, ALARM + 20);
        b.write(0x9ffe, 2, 0x1234);
        begin(SPI1_BURST, 0, 0x1ffe, 4);
        assertEquals(0x2000, b.read(FAULT_ADDR, 4));
        assertEquals((SPI1 << 16) | (WRITABLE << 8) | RIGHTS, b.read(FAULT_INFO, 4));
        assertEquals(0x1234, b.read(0x9ffe, 2));
        assertEquals(1 << IRQ_IO_FAULT, irq.pending());
        b.write(MMU + STRIDE * SPI1 + 8, 4, 0);
        b.mount(MAIN, new byte[]{5, 6});
        for (int n : new int[]{0, 3, BURST_BYTES + 2, 2}) {
            begin(SPI1_BURST, 0x8000, n == 2 ? MAIN : 0x8100, n);
            assertEquals(DMA_FAULT, b.read(GO, 4));
            assertNull(chip.commit(card, Spi.MEDIA, pins, 0));
        }
        byte[] chipBytes = new byte[2];
        b.deviceRead(SPI1, MAIN, chipBytes);
        assertArrayEquals(new byte[]{5, 6}, chipBytes);
        assertFalse(chip.media().poll(50));
        begin(SPI0_BURST, 0x8000, 0x8100, 2);
        assertEquals(DMA_FAULT, b.read(GO, 4));
    }

    @Test void malformedWordsStopBeforeSideEffectsAndInvalidatedWorkersDoNotRepeatWrites() {
        b.write(0x8000, 2, INFO);
        b.write(0x8002, 2, 0x1fff);
        b.write(0x8004, 2, ALARM + 10);
        begin(SPI1_BURST, 0x8000, 0x8000, 6);
        assertEquals(-1, chip.commit(card, Spi.MEDIA, pins, 10));
        assertEquals(DMA_REJECTED, b.read(GO, 4));
        assertEquals(2, chip.lastFrames());
        assertEquals(SECTORS, b.read(0x8000, 2));
        assertEquals(-1, b.read(0x8002, 4));
        assertFalse(chip.media().poll(100));
        assertEquals(Spi.ERROR, b.read(Region.EXT_1.base + Spi.STATUS, 2));
        b.write(0x8000, 2, ALARM + 10);
        begin(SPI1_BURST, 0x8000, 0x9000, 2);
        b.copyBanksFrom(board());
        assertFalse(card.pending(Spi.TX));
        assertNull(chip.commit(card, Spi.MEDIA, pins, 0));
        assertFalse(chip.media().poll(100));
    }

    @Test void alarmEdgeSharesW1cStatusButDoesNotRepeatOrSendAnyCommand() {
        int x = Region.EXT_1.base;
        b.write(x + Spi.IRQ_ENABLE, 2, 1);
        b.write(x + Spi.TX, 2, ALARM + 7);
        begin(SPI1_BURST, 0x8000, 0x8100, 2);
        assertEquals(DMA_FAULT, b.read(GO, 4));
        assertEquals(7, chip.commit(card, Spi.MEDIA, pins, 10));
        irq.clear(0xffff);
        assertNull(chip.commit(card, Spi.MEDIA, pins, 16));
        assertEquals(0, irq.pending());
        assertNull(chip.commit(card, Spi.MEDIA, pins, 18));
        assertEquals(1 << 11, irq.pending());
        assertEquals(Spi.READY | Spi.ALARM, b.read(x + Spi.STATUS, 2));
        b.write(x + Spi.STATUS, 2, Spi.ALARM);
        irq.clear(0xffff);
        assertNull(chip.commit(card, Spi.MEDIA, pins, 19));
        assertEquals(0, irq.pending());
        assertEquals(Spi.READY, b.read(x + Spi.STATUS, 2));
    }

    @Test void oneApprovedBurstClocksAnEntirePacketAtThePairedNic() {
        var window = new ExpansionWindow(b, irq, 0, Spi.card("mi:network_card", Spi.NETWORK));
        var receiver = new SpiNic();
        receiver.transfer(SpiNic.ADDRESS + 2, null);
        receiver.transfer(SpiNic.PEER + 1, null);
        var sender = new Spi.Slave(receiver::receive);
        b.write(0x8000, 2, SpiNic.ADDRESS + 1);
        b.write(0x8002, 2, SpiNic.PEER + 2);
        for (int i = 0; i < SpiNic.MTU; i++) b.write(0x8004 + i * 2, 2, SpiNic.PUSH | i);
        b.write(0x8204, 2, SpiNic.SEND);
        begin(SPI0_BURST, 0x8000, 0x9000, 518);
        assertEquals(0, receiver.queued());
        assertEquals(SpiNic.MTU, sender.commit(window, Spi.NETWORK, pins, 5));
        assertEquals(SpiNic.MTU, b.read(0x9204, 2));
        for (int i = 0; i < SpiNic.MTU; i++) assertEquals(i, receiver.transfer(SpiNic.POP, null));
        assertEquals(0, receiver.queued());
        assertNull(sender.commit(window, Spi.NETWORK, pins, 6));
    }
}
