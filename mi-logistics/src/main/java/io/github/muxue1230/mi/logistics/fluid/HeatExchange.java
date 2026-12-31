package io.github.muxue1230.mi.logistics.fluid;

/**
 * One counter-flow pass, temperatures in 0.1 K and heat capacities in J/K per batch.
 * The debited stream rounds away from zero and the credited one rounds down.
 * Sub-step leftovers dissipate, so circulating a pair of buckets cannot create heat.
 */
public final class HeatExchange {
    private HeatExchange() {}

    public record Pass(int source, int sink, long electrical, double removed, double delivered) {
        public boolean transferred() { return removed > 0 && delivered > 0; }
    }

    private static Pass idle(int source, int sink) { return new Pass(source, sink, 0, 0, 0); }

    public static Pass passive(int hot, int cold, double hotCapacity, double coldCapacity,
                               int floor, int ceiling, double effectiveness, double rating) {
        if (hot <= cold || hot <= floor || cold >= ceiling || hotCapacity <= 0 || coldCapacity <= 0
                || !(effectiveness > 0) || !(rating > 0)) return idle(hot, cold);
        double limit = Math.min(Math.min(hotCapacity * (hot - floor), coldCapacity * (ceiling - cold)) / 10, rating);
        double q = Math.min(limit, Math.min(hotCapacity, coldCapacity) * (hot - cold) / 10 * Math.min(effectiveness, 1));
        int rise = (int) Math.floor(10 * q / coldCapacity);
        if (rise < 1) return idle(hot, cold);
        int fall = (int) Math.ceil(rise * coldCapacity / hotCapacity);
        if (fall < 1 || hot - fall < floor || hot - fall < cold || cold + rise > Math.min(hot, ceiling)) return idle(hot, cold);
        return new Pass(hot - fall, cold + rise, 0, fall * hotCapacity / 10, rise * coldCapacity / 10);
    }

    /** Compressor work and extracted heat both go to the hot side. Lift increases electrical cost. */
    public static Pass pump(int cold, int hot, double coldCapacity, double hotCapacity,
                            int target, int ceiling, long budget) {
        return pump(cold, hot, coldCapacity, hotCapacity, target, ceiling, budget, false);
    }

    /** Intercooling in a two-stage compressor reduces work at high temperature lifts. */
    public static Pass pump(int cold, int hot, double coldCapacity, double hotCapacity,
                            int target, int ceiling, long budget, boolean cascade) {
        if (target < 1 || cold <= target || hot >= ceiling || coldCapacity <= 0 || hotCapacity <= 0 || budget <= 0)
            return idle(cold, hot);
        double lift = Math.max(100, hot - target + 120);
        double cop = Math.clamp((cascade ? .42 : .34) * target / lift, .5, cascade ? 6 : 5);
        double q = Math.min((cold - target) * coldCapacity / 10, budget * cop);
        q = Math.min(q, Math.max(0, (ceiling - hot) * hotCapacity / 10 - 1) / (1 + 1 / cop));
        int fall = (int) Math.floor(q * 10 / coldCapacity);
        if (fall <= 0) return idle(cold, hot);
        double removed = fall * coldCapacity / 10;
        long work = (long) Math.ceil(removed / cop);
        int rise = (int) Math.floor((removed + work) * 10 / hotCapacity);
        if (work <= 0 || work > budget || rise < 1 || hot + rise > ceiling || cold - fall < target) return idle(cold, hot);
        return new Pass(cold - fall, hot + rise, work, removed, rise * hotCapacity / 10);
    }
}
