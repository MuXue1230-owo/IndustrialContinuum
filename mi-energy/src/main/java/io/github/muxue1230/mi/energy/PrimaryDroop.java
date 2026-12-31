package io.github.muxue1230.mi.energy;

/**
 * Steady-state parallel governors for one isolated AC bus. At the operating
 * frequency, each source follows its own no-load speed and full-load drop.
 * All energy quantities refer to the same grid solve, including line losses.
 */
public final class PrimaryDroop {
    private PrimaryDroop() {}

    public record Unit(long ratedJ, long availableJ, double noLoadHz, double dropHz) {
        public Unit {
            if (ratedJ < 1 || availableJ < 0 || !Double.isFinite(noLoadHz) || !Double.isFinite(dropHz)
                    || dropHz <= 0 || dropHz >= noLoadHz) throw new IllegalArgumentException("Invalid governor curve");
        }
        public long capacity() { return Math.min(ratedJ, availableJ); }
        private double at(double hz) {
            return Math.clamp((noLoadHz - hz) / dropHz * ratedJ, 0, (double) capacity());
        }
    }

    public record Point(double frequency, long delivered, long[] shares) {}

    public static Point solve(Unit[] units, long request) {
        double low = Double.POSITIVE_INFINITY, high = 0;
        long supply = 0;
        for (var unit : units) {
            if (unit.capacity() == 0) continue;
            low = Math.min(low, unit.noLoadHz - unit.dropHz);
            high = Math.max(high, unit.noLoadHz);
            supply = io.github.muxue1230.mi.api.unit.FixedMath.add(supply, unit.capacity());
        }
        long total = Math.clamp(request, 0L, supply);
        long[] shares = new long[units.length];
        if (total == 0) return new Point(high, 0, shares);
        // The sum is monotone, including at a stop or when a port is short of fuel.
        // Keep high on the short side, then pay only whole joules.
        for (int i = 0; i < 42; i++) {
            double hz = (low + high) * .5;
            double produced = 0;
            for (var u : units) produced += u.at(hz);
            if (produced >= total) low = hz;
            else high = hz;
        }
        long left = total;
        double carry = 0;
        for (int i = 0; i < units.length; i++) {
            double part = units[i].at(high) + carry;
            shares[i] = Math.min(left, Math.min(units[i].capacity(), Math.round(part)));
            left -= shares[i];
            carry = part - shares[i];
        }
        // Defend against precision loss above the integer range of a double.
        for (int i = 0; left > 0 && i < units.length; i++) {
            long extra = Math.min(left, units[i].capacity() - shares[i]);
            shares[i] += extra;
            left -= extra;
        }
        return new Point(high, total, shares);
    }
}
