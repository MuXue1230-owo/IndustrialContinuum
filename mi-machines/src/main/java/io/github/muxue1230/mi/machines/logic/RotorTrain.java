package io.github.muxue1230.mi.machines.logic;

import io.github.muxue1230.mi.api.multiblock.StructureContext;
import io.github.muxue1230.mi.machines.MiBlocks;

/** All rotors count, including the two generator-end shafts. Re-sampled on formation and resume. */
record RotorTrain(double iron, double balanced) {
    static final RotorTrain STANDARD = new RotorTrain(0, 0);

    static RotorTrain inspect(StructureContext ctx) {
        int iron = ctx.memberCount(MiBlocks.IRON_TURBINE_ROTOR.get());
        int steel = ctx.memberCount(MiBlocks.TURBINE_ROTOR.get());
        int balanced = ctx.memberCount(MiBlocks.PRECISION_TURBINE_ROTOR.get());
        double total = iron + steel + balanced;
        return total == 0 ? STANDARD : new RotorTrain(iron / total, balanced / total);
    }

    double multiplier() { return 1 + .08 * balanced; }
    boolean supercritical() { return balanced == 1; }
}
