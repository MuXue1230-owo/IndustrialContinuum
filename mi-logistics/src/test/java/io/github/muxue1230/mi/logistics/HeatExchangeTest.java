package io.github.muxue1230.mi.logistics;

import io.github.muxue1230.mi.logistics.fluid.HeatExchange;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class HeatExchangeTest {
    @Test void passiveAndDrivenPassesConserveEnergyAcrossUnequalFlows() {
        for (double source : new double[]{.125, 4.186, 33.5, 208.4, 5000}) {
            for (double sink : new double[]{.055, 5, 30.7, 418.6, 9000}) {
                for (int d = 1; d <= 2100; d += 7) {
                    var p = HeatExchange.passive(3000 + d, 3000, source, sink, 2800, 3600, .8, 17_000);
                    assertTrue(p.source() >= 3000 && p.sink() <= Math.min(3600, 3000 + d));
                    assertTrue(p.delivered() <= p.removed() + 1e-8);
                    assertEquals(0, p.electrical());
                    var r = HeatExchange.pump(3090, 2960 + d / 4, source, sink, 2580, 3630, d);
                    assertTrue(r.source() >= 2580 && r.sink() <= 3630);
                    assertTrue(r.electrical() >= 0 && r.electrical() <= d);
                    assertTrue(r.delivered() <= r.removed() + r.electrical() + 1e-8);
                    assertTrue(!r.transferred() || r.electrical() > 0);
                }
            }
        }
    }

    @Test void temperatureLiftMattersAndThereIsNoFreeCooling() {
        var mild = HeatExchange.pump(3050, 3100, 100, 400, 2810, 3650, 500);
        var deep = HeatExchange.pump(3050, 3450, 100, 400, 2500, 3650, 500);
        assertTrue(mild.removed() > deep.removed() && deep.removed() > 0);
        assertTrue(mild.electrical() <= 500 && mild.delivered() > mild.removed());
        assertFalse(HeatExchange.pump(3000, 3100, 100, 100, 2800, 3600, 0).transferred());
        assertFalse(HeatExchange.pump(3000, 3600, 100, 100, 2800, 3600, 4000).transferred());
        assertFalse(HeatExchange.passive(2999, 3000, 1, 1, 2900, 3300, .8, 1000).transferred());
    }

    @Test void noHeatCanAccumulateByRecirculation() {
        int a = 3600, b = 2732;
        for (int i = 0; i < 5000; i++) {
            var pass = HeatExchange.passive(a, b, 456, 31, 2732, 3600, .85, 1200);
            assertTrue(pass.source() * 456 + pass.sink() * 31 <= a * 456 + b * 31);
            a = pass.source();
            b = pass.sink();
        }
        assertTrue(b > 2732 && a < 3600);
    }
}
