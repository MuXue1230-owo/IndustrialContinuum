package io.github.muxue1230.mi.machines.research;

import static io.github.muxue1230.mi.machines.research.Experiment.Metric.*;
import static io.github.muxue1230.mi.machines.research.IndustrialTrials.limit;
import static io.github.muxue1230.mi.machines.research.Prototype.Mode.FAST;

/** Discrete scaled loads used for both free replays and destructive scale-up trials.
 * First probe is delivered output at shutdown. The other three are peak limits.
 * Every limit is on a visible channel, including the cost of the selected equipment. */
final class PilotTrials {
    private PilotTrials() {}

    static Experiment run(Experiment e) {
        var p = e.design();
        int[] d = new int[6];
        for (int i = 0; i < d.length; i++) d[i] = p.dial(i);
        int n = e.mode() == FAST ? 9 : 12;
        switch (p.subject()) {
            case LINING -> lining(e, n, d[0], d[1], d[2], d[3], d[4], d[5]);
            case ROTOR -> rotor(e, n, d[0], d[1], d[2], d[3], d[4], d[5]);
            case BOILER -> boiler(e, n, d[0], d[1], d[2], d[3], d[4], d[5]);
            case CASCADE -> cascade(e, n, d[0], d[1], d[2], d[3], d[4], d[5]);
            case PURIFIER -> purifier(e, n, d[0], d[1], d[2], d[3], d[4], d[5]);
            case INSERT -> insert(e, n, d[0], d[1], d[2], d[3], d[4], d[5]);
            case OVERLAY -> overlay(e, n, d[0], d[1], d[2], d[3], d[4], d[5]);
            case TAPE -> tape(e, n, d[0], d[1], d[2], d[3], d[4], d[5]);
            default -> throw new IllegalArgumentException("Not a pilot trial");
        }
        return e;
    }

    /** A heavy face protects the shell but needs time to soak. A relief joint trades
     * expansion stress against conducted heat. Opening the door is a fixed disturbance. */
    private static void lining(Experiment e, int n, int start, int run, int split, int face, int fibre, int joint) {
        int wall = 0, shell = 0, useful = 0;
        for (int t = 1; t <= n; t++) {
            int flame = 5 * (t <= split ? start : run) - (t == 6 ? 10 : 0);
            int delta = flame - wall;
            int shock = Math.max(0, Math.abs(delta) + face - 3 * joint);
            wall += Math.round((float) delta / (1 + face));
            int leak = Math.max(0, wall / 3 - 2 * fibre + joint);
            shell = Math.max(0, shell + leak - 2);
            useful += Math.max(0, wall - leak);
            e.frame(flame, wall, useful, shock, shell, 3 * face + 2 * fibre + joint);
        }
        limit(e, 0, HEAT_IN, 210, 210, 191);
        limit(e, 1, SPALL, 24, 21, 26);
        limit(e, 2, SKIN, 8, 6, 3);
        limit(e, 3, LINER_MASS, 16, 10, 14);
    }

    private static final int[] X = {1, 0, -1, 0}, Y = {0, 1, 0, -1};
    /** Two correction planes. Equal and opposite residuals can still excite a rocking couple.
     * A short load rejection happens exactly at the critical speed. */
    private static void rotor(Experiment e, int n, int a, int b, int alpha, int beta, int pitch, int bleed) {
        int x = 3 + a * X[alpha], y = a * Y[alpha];
        int u = b * X[beta], v = -2 + b * Y[beta];
        int staticLoad = Math.abs(x + u) + Math.abs(y + v);
        int rocking = Math.abs(x - u) + Math.abs(y - v);
        int spin = 0, work = 0;
        for (int t = 1; t <= n; t++) {
            int load = t == 5 || t == 6 ? 1 : 5;
            int relief = spin > 6 ? bleed : 0;
            spin = Math.max(0, spin + pitch - load - relief);
            int vibration = (t == 5 ? 3 : 1) * staticLoad + (t == 6 ? 2 : 1) * rocking + spin / 4;
            work += Math.max(0, 2 * pitch - relief - (load == 1 ? 4 : 0));
            e.frame(staticLoad, rocking, work, vibration, spin, a + b + bleed + pitch);
        }
        limit(e, 0, SHAFT_WORK, 105, 106, 91);
        limit(e, 1, VIBRATION, 18, 12, 13);
        limit(e, 2, OVERRUN, 11, 10, 16);
        limit(e, 3, TRIM_MASS, 10, 9, 13);
    }

    /** Once-through coil. Fire preheats the wet inventory, a ramp in demand drains
     * the separator and surplus heat after dry-out stays on the tube wall. */
    private static void boiler(Experiment e, int n, int start, int run, int split, int fire, int recovery, int bypass) {
        int film = 3, hot = 0, steam = 0, plenum = 3, fuel = 0;
        for (int t = 1; t <= n; t++) {
            int feed = t <= split ? start : run;
            film += feed;
            int duty = fire + (t >= 4 ? recovery : 0) - (t <= 2 ? 2 : 0);
            int made = Math.min(film, Math.max(0, duty - (film > 12 ? 2 : 0)));
            film -= made;
            hot = Math.max(0, hot + duty - made - Math.min(film, 2));
            plenum += made - (t <= 4 ? 4 : 6);
            int relief = Math.clamp(plenum - 5, 0, bypass);
            plenum -= relief;
            steam += made - relief;
            fuel += fire + (t <= 3 ? 2 * recovery + bypass : 0);
            e.frame(film, plenum, steam, hot + (film == 0 ? 2 : 0),
                    Math.max(Math.abs(plenum - 3), Math.max(0, film - 5)), fuel);
        }
        limit(e, 0, STEAM, 64, 62, 51);
        limit(e, 1, DRYOUT, 7, 3, 5);
        limit(e, 2, SURGE, 6, 6, 7);
        limit(e, 3, FIRING, 89, 69, 76);
    }

    /** Cold stage and sink compressor share an intermediate receiver. Ambient load
     * spikes when the hot condenser cannot clear its previous charge. */
    private static void cascade(Experiment e, int n, int low, int high, int fan, int trim, int receiver, int valve) {
        int tank = 1, hot = 0, cold = 0, energy = 0;
        for (int t = 1; t <= n; t++) {
            int weather = t >= 4 && t <= 7 ? 2 : 0;
            int boost = hot > 4 ? trim : 0;
            int moved = Math.max(0, low - (tank > 2 * receiver ? valve : 0));
            tank += moved;
            int drain = Math.min(tank, Math.max(0, high - (hot > 8 ? 2 : 0)));
            tank -= drain;
            hot = Math.max(0, hot + drain + weather - 2 * fan - boost);
            cold += drain;
            energy += low + high + fan + boost + (t == 1 ? 3 * receiver + 2 * valve : 0);
            e.frame(moved, drain, cold, 2 * tank / receiver, hot, energy);
        }
        limit(e, 0, COLD, 55, 54, 52);
        limit(e, 1, HEAD, 4, 5, 4);
        limit(e, 2, LIFT, 5, 5, 6);
        limit(e, 3, DRIVE, 182, 165, 151);
    }

    /** Twin adsorption beds swap duty. Purge is paid from the clean stream only
     * while the off-line bed is regenerating. */
    private static void purifier(Experiment e, int n, int cycle, int rinse, int bed, int flow, int guard, int phase) {
        int[] load = {0, 0};
        int clean = 0, used = 0;
        for (int t = 0; t < n; t++) {
            int i = ((t + phase) / cycle) % 2;
            int dirt = flow - 3 + (t == 3 || t == 8 ? 3 : 0);
            load[i] += dirt;
            int purge = Math.min(rinse, (load[1 - i] + 1) / 2);
            load[1 - i] = Math.max(0, load[1 - i] - 2 * purge);
            int escape = Math.max(0, load[i] - 3 * bed - guard);
            int resistance = bed * flow + 2 * guard + load[i] / 2;
            clean += Math.max(0, flow - purge - escape);
            used += purge + (t == 0 ? 2 * bed + 3 * guard : 0);
            e.frame(load[0], load[1], clean, escape, resistance, used);
        }
        limit(e, 0, CLEAN_GAS, 48, 46, 46);
        limit(e, 1, BREAKTHROUGH, 3, 2, 2);
        limit(e, 2, DRAG, 37, 32, 40);
        limit(e, 3, PURGE, 25, 17, 24);
    }

    /** Rough stock, an interrupted cut and a thin finish. Edge radius spreads peak
     * force but increases friction. Retained swarf is recut on the next stroke. */
    private static void insert(Experiment e, int n, int rough, int finish, int split, int edge, int coolant, int flush) {
        int chips = 0, heat = 0, stock = 0;
        for (int t = 1; t <= n; t++) {
            int feed = t <= split ? rough : finish;
            int hit = t == 4 || t == 5 ? 2 : 0;
            int force = 2 * feed + hit + chips + (t > 7 ? feed : 0) - 2 * edge;
            chips = Math.max(0, chips + feed + hit - 2 * flush);
            heat = Math.max(0, heat + feed + edge + chips / 2 - 2 * coolant - 1);
            stock += feed;
            e.frame(feed, chips, stock, force, heat, 3 * edge + 2 * coolant + flush);
        }
        limit(e, 0, REMOVAL, 54, 52, 51);
        limit(e, 1, CHIP_LOAD, 12, 11, 12);
        limit(e, 2, EDGE_HEAT, 16, 12, 16);
        limit(e, 3, TOOL_COST, 19, 14, 20);
    }

    /** Field stitching. A warm stage drifts, a short alignment stop bleeds off
     * some of the drift. Faster scans need more exposure per field. */
    private static void overlay(Experiment e, int n, int start, int run, int split, int lamp, int trim, int purge) {
        int drift = 0, prints = 0, energy = 0;
        for (int t = 1; t <= n; t++) {
            int speed = t <= split ? start : run;
            int dose = lamp - (t == 3 || t == 7 ? 1 : 0);
            int error = Math.abs(dose - speed);
            if (t == split + 1) drift /= 2;
            drift += speed + (t > 6 ? 1 : 0) - trim - purge;
            int offset = Math.abs(drift) + (t == split + 1 ? Math.abs(start - run) : 0);
            prints += Math.max(0, speed - (error >= 2 ? 2 : 0));
            energy += lamp + purge + (t == 1 ? 4 * trim : 0);
            e.frame(drift, dose, prints, offset, error, energy);
        }
        limit(e, 0, PRINTS, 50, 50, 47);
        limit(e, 1, OFFSET, 9, 8, 7);
        limit(e, 2, DOSE_ERROR, 2, 2, 1);
        limit(e, 3, EXPOSURE, 110, 87, 88);
    }

    /** A thin coating heats under test current. Tension peaks as a splice passes
     * the rolls. Copper stabilizer conducts heat away but increases winding strain. */
    private static void tape(Experiment e, int n, int speed, int current, int cooling, int slack, int copper, int phase) {
        int heat = 0, length = 0, cost = 0;
        for (int t = 1; t <= n; t++) {
            int splice = (t + phase) % 5 == 0 ? 3 : 0;
            int surge = t == 5 || t == 10 ? 4 : 0;
            int deficit = Math.max(0, speed + splice / 2 - current);
            int tension = 2 * speed + copper + splice - 2 * slack + (surge > 0 ? 2 : 0);
            heat = Math.max(0, heat + speed + 3 * deficit + surge - cooling - copper);
            length += Math.max(0, speed - deficit - (slack >= 3 && splice == 0 ? 1 : 0));
            cost += current + copper + (t == 1 ? 2 * cooling + slack : 0);
            e.frame(tension, deficit, length, tension, heat, cost);
        }
        limit(e, 0, LENGTH, 48, 46, 49);
        limit(e, 1, STRAIN, 13, 11, 15);
        limit(e, 2, QUENCH, 10, 8, 7);
        limit(e, 3, COATING, 111, 93, 100);
    }
}
