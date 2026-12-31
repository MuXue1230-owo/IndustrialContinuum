package io.github.muxue1230.mi.plc.bus;

import io.github.muxue1230.mi.plc.bios.BiosDisplay;
import io.github.muxue1230.mi.plc.peripheral.InterruptController;
import io.github.muxue1230.mi.plc.peripheral.Spi;
import io.github.muxue1230.mi.plc.peripheral.SpiVideo;
import org.junit.jupiter.api.Test;

import static io.github.muxue1230.mi.plc.bus.BoardBridge.*;
import static io.github.muxue1230.mi.plc.bus.BoardBridgeTest.*;
import static io.github.muxue1230.mi.plc.peripheral.SpiVideo.*;
import static org.junit.jupiter.api.Assertions.*;

class SpiVideoTest {
    @Test void stagingDoesNotShowTornAddressesAndOnlyFourLatchesSurviveAWarmLoad() {
        var c = new Spi.Slave();
        var v = c.video();
        assertEquals(Spi.VIDEO, v.transfer(0));
        assertEquals(0, v.size());
        v.transfer(LO | 0xabc);
        v.transfer(MID | 0x2a1);
        v.transfer(HI | 0x10);
        assertEquals(-1, v.transfer(HI | 0x200));
        assertEquals(-1, v.transfer(FLIP | 3));
        assertEquals(0, v.base());
        assertEquals(GBR, v.transfer(FLIP | GBR));
        assertEquals(BiosDisplay.COLOR_BYTES, v.size());
        assertEquals(0x102a1abc, v.base());
        v.transfer(MID | 1);
        assertEquals(0x102a1abc, v.base());
        int[] state = v.save();
        c.reset();
        assertEquals(OFF, v.mode());
        v.restore(state);
        assertEquals(0x102a1abc, v.base());
        v.transfer(FLIP | MONO);
        assertEquals(0x10001abc, v.base());
        v.restore(new int[]{1, 2, 3, 4});
        assertEquals(OFF, v.mode());
    }

    @Test void faultOnTheFinalPageBlanksOneHeadAndKeepsItsMasterAcrossWorkerSwap() {
        var bus = board();
        var worker = board();
        var irq = new InterruptController();
        var workerIrq = new InterruptController();
        bus.bridge().connect(irq::latch, 65536, 32);
        worker.bridge().connect(workerIrq::latch, 65536, 32);
        var a = new SpiVideo();
        var b = new SpiVideo();
        a.transfer(FLIP | MONO);
        b.transfer(FLIP | MONO);
        var planes = new byte[a.size()];
        bus.write(0x8000, 1, 0xa5);
        bus.write(0x807f, 1, 0x6b);
        map(bus, SPI0, 0xa000, 0, 0x8001, 0x8001, 0x8001, 0x8001, 0x8001, 0x8001, 0x8001, 0x8002);
        map(bus, SPI1, 0xb000, 0, 0x8001, 0x8001, 0x8001, 0x8001, 0x8001, 0x8001, 0x8001, 0x8001);
        worker.copyBanksFrom(bus);
        assertFalse(a.read(bus.bridge(), 0, planes));
        assertArrayEquals(new byte[BiosDisplay.BYTES], planes);
        assertEquals(FAULT | MONO, a.transfer(STATUS));
        assertEquals(1 << IRQ_IO_FAULT, irq.pending());
        worker.bridge().mergeScanout(bus.bridge());
        assertEquals(1 << IRQ_IO_FAULT, workerIrq.pending());
        assertEquals(0x30103, worker.read(FAULT_INFO, 4));
        assertEquals(0x7000, worker.read(FAULT_ADDR, 4));
        assertTrue(b.read(bus.bridge(), 1, planes));
        assertEquals(MONO, b.transfer(STATUS));
        assertEquals(0xa5, planes[0] & 255);
        assertEquals(0x6b, planes[planes.length - 1]);
        bus.write(0xa01c, 4, 0x8001);
        assertTrue(a.read(bus.bridge(), 0, planes));
        assertEquals(MONO, a.transfer(STATUS));
    }
}
