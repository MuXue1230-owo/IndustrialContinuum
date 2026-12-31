package io.github.muxue1230.mi.machines.power;

import io.github.muxue1230.mi.api.unit.FixedMath;

import java.util.List;

/**
 * A simulation on an add-on port does not reserve any joules. Collect its share before touching
 * consumers, then cap dispatch to real withdrawals plus committed native generation. The ticket
 * lasts one solve only. Rejected energy can go back to a bidirectional source, never to a new load.
 */
final class ExternalSupply {
    private final List<EnergyEndpoint> generators;
    private final long[] withdrawn;
    private long prepaid;
    private long nativeSupply;

    ExternalSupply(List<EnergyEndpoint> generators, long[] offers, long supply, long quote) {
        this.generators = generators;
        this.withdrawn = new long[offers.length];
        for (int i = 0; i < offers.length; i++) {
            long cap = Math.min(supply, offers[i]);
            long share = supply > 0 ? FixedMath.mulDiv(quote, cap, supply) : 0;
            var source = generators.get(i);
            if (EnergyEndpoints.external(source)) {
                if (share > 0) {
                    withdrawn[i] = source.extract(share);
                    prepaid += withdrawn[i];
                }
            } else nativeSupply = FixedMath.add(nativeSupply, offers[i]);
            quote -= share;
            supply -= cap;
        }
    }

    long capacity() { return FixedMath.add(prepaid, nativeSupply); }
    long nativeSupply() { return nativeSupply; }

    /** Return the outstanding charge on native generators, accounting for sinks that filled early. */
    long settle(long cost) {
        long extra = prepaid - cost;
        for (int i = withdrawn.length - 1; i >= 0 && extra > 0; i--) {
            if (withdrawn[i] > 0) extra -= EnergyEndpoints.refund(generators.get(i), Math.min(extra, withdrawn[i]));
        }
        return Math.max(0, cost - prepaid);
    }
}
