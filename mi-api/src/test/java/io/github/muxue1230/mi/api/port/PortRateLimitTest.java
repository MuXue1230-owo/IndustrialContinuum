package io.github.muxue1230.mi.api.port;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class PortRateLimitTest {
    @Test void oneSecondBurstSaturatesAcrossTheSignedOverflowBoundary() {
        long last = Long.MAX_VALUE / 20;
        assertEquals(last * 20, PortRateLimit.perTick(last).burst());
        assertEquals(Long.MAX_VALUE, PortRateLimit.perTick(last + 1).burst());
        assertFalse(PortRateLimit.perTick(last + 1).unlimited());
        assertSame(PortRateLimit.UNLIMITED, PortRateLimit.perTick(Long.MAX_VALUE));
        assertThrows(IllegalArgumentException.class, () -> PortRateLimit.perTick(0));
    }

    @Test void refillNeverWrapsOrChargesSimulatedTransfers() {
        var bucket = new TokenBucket(new PortRateLimit(Long.MAX_VALUE / 2 + 1, Long.MAX_VALUE));
        assertEquals(Long.MAX_VALUE, bucket.available(0));
        assertEquals(1, bucket.take(1, 0));
        assertEquals(Long.MAX_VALUE, bucket.available(1));
        assertEquals(Long.MAX_VALUE, bucket.take(Long.MAX_VALUE, 1));
        assertEquals(0, bucket.available(1));
        assertEquals(Long.MAX_VALUE, bucket.available(3));
        assertEquals(Long.MAX_VALUE, bucket.take(Long.MAX_VALUE, 3));
        assertEquals(Long.MAX_VALUE, bucket.available(Long.MAX_VALUE));
    }

    @Test void cappedBucketSharesOneBudgetAcrossMultipleOperationsInATick() {
        var bucket = new TokenBucket(new PortRateLimit(2, 5));
        assertEquals(4, bucket.take(4, 4));
        assertEquals(1, bucket.available(4));
        assertEquals(1, bucket.take(16, 4));
        assertEquals(0, bucket.take(16, 4));
        assertEquals(2, bucket.available(5));
        assertEquals(2, bucket.available(5));
        assertEquals(5, bucket.available(10));
    }
}
