package io.github.muxue1230.mi.energy;

/**
 * Four-wire AC feeder. Voltage is line-to-line RMS. A tap of 0 is a balanced three-phase load,
 * 1, 2 and 3 connect one phase to neutral. Positive var is inductive. The neutral carries the
 * vector sum of the three line currents, never the sum of their magnitudes.
 */
public final class ThreePhase {
    private static final double ROOT3 = Math.sqrt(3);
    private double pa, pb, pc, qa, qb, qc;

    public void reset() { pa = pb = pc = qa = qb = qc = 0; }

    public void add(int tap, double watts, double vars) {
        if (tap < 0 || tap > 3 || !Double.isFinite(watts) || !Double.isFinite(vars) || watts < 0)
            throw new IllegalArgumentException("Invalid AC load");
        switch (tap) {
            case 1 -> { pa += watts; qa += vars; }
            case 2 -> { pb += watts; qb += vars; }
            case 3 -> { pc += watts; qc += vars; }
            default -> {
                pa += watts / 3; pb += watts / 3; pc += watts / 3;
                qa += vars / 3; qb += vars / 3; qc += vars / 3;
            }
        }
    }

    public record Reading(double p, double q, double va, double pf, double a, double b, double c,
                          double neutral, double imbalance, double thermalVA, double copperFactor) {
        public static final Reading ZERO = new Reading(0, 0, 0, 1, 0, 0, 0, 0, 0, 0, 1);
    }

    /** Real and quadrature component of a phase or neutral phasor, in VA before division by phase voltage. */
    public static double component(int tap, double watts, double vars, int index) {
        if (index < 6) {
            double v = index % 2 == 0 ? watts : vars;
            return tap == 0 ? v / 3 : index / 2 + 1 == tap ? v : 0;
        }
        return switch (tap) {
            case 1 -> index == 6 ? watts : -vars;
            case 2 -> index == 6 ? (-watts - ROOT3 * vars) / 2 : (vars - ROOT3 * watts) / 2;
            case 3 -> index == 6 ? (-watts + ROOT3 * vars) / 2 : (vars + ROOT3 * watts) / 2;
            default -> 0;
        };
    }

    public Reading read(double voltage) {
        if (!(voltage > 0) || !Double.isFinite(voltage)) throw new IllegalArgumentException("Line voltage");
        double p = pa + pb + pc, q = qa + qb + qc;
        double k = ROOT3 / voltage;
        double a = k * Math.hypot(pa, qa), b = k * Math.hypot(pb, qb), c = k * Math.hypot(pc, qc);
        double va = (a + b + c) / k;
        if (va < 1e-9) return Reading.ZERO;
        double nx = pa - (pb + pc) * .5 + (qc - qb) * ROOT3 * .5;
        double ny = -qa + (qb + qc) * .5 + (pc - pb) * ROOT3 * .5;
        double neutral = k * Math.hypot(nx, ny);
        double mean = (a + b + c) / 3;
        double peak = Math.max(a, Math.max(b, c));
        double deviation = Math.max(peak - mean, mean - Math.min(a, Math.min(b, c))) / mean;
        // Normalize to the original balanced unity-PF P²R / V² model.
        double factor = p > 0 ? (a*a + b*b + c*c + neutral*neutral) * voltage * voltage / (p*p) : 1;
        return new Reading(p, q, va, Math.min(1, p / va), a, b, c, neutral, deviation,
                Math.max(peak, neutral) * ROOT3 * voltage, Math.max(1, factor));
    }
}
