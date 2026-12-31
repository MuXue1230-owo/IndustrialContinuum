package io.github.muxue1230.mi.energy;

import io.github.muxue1230.mi.energy.PrimaryDroop.Unit;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class PrimaryDroopTest {
    @Test void mixedRatingsDroopAndRedistributionAtPortCeiling() {
        var fast = new Unit(200_000, 200_000, 50, 1);
        var slow = new Unit(200_000, 200_000, 50, 2);
        var point = PrimaryDroop.solve(new Unit[]{fast, slow}, 150_000);
        assertEquals(49.5, point.frequency(), 1e-8);
        assertArrayEquals(new long[]{100_000, 50_000}, point.shares());
        var weak = new Unit(200_000, 15_000, 50, 1);
        point = PrimaryDroop.solve(new Unit[]{weak, slow}, 150_000);
        assertEquals(48.65, point.frequency(), 1e-8);
        assertArrayEquals(new long[]{15_000, 135_000}, point.shares());
        assertEquals(50, PrimaryDroop.solve(new Unit[]{fast, slow}, 0).frequency());
        assertEquals(0, PrimaryDroop.solve(new Unit[]{}, 300).frequency());
        assertThrows(IllegalArgumentException.class, () -> new Unit(20, 20, 60, 0));
    }

    @Test void aSixtyHertzUnitWithLowerSetpointWaitsForDemand() {
        Unit[] grid = {new Unit(600, 600, 60, 2.4), new Unit(300, 300, 59.4, 2.4)};
        assertArrayEquals(new long[]{100, 0}, PrimaryDroop.solve(grid, 100).shares());
        assertArrayEquals(new long[]{350, 100}, PrimaryDroop.solve(grid, 450).shares());
        assertArrayEquals(new long[]{600, 300}, PrimaryDroop.solve(grid, 9000).shares());
    }

    @Test void conserveEveryJouleUnderShortageEvenAtTinyLoads() {
        var random = new Random(97);
        for (int trial = 0; trial < 4000; trial++) {
            Unit[] grid = new Unit[1 + random.nextInt(25)];
            long total = 0;
            for (int i = 0; i < grid.length; i++) {
                grid[i] = new Unit(random.nextInt(1, 900_000), random.nextInt(0, 1_200_000),
                        49 + 2 * random.nextDouble(), 0.25 + random.nextDouble() * 5);
                total += grid[i].capacity();
            }
            long ask = trial % 5 == 0 ? 1 : random.nextLong(1, 2 * total + 2);
            var point = PrimaryDroop.solve(grid, ask);
            assertEquals(Math.min(ask, total), Arrays.stream(point.shares()).sum());
            for (int i = 0; i < grid.length; i++)
                assertTrue(point.shares()[i] >= 0 && point.shares()[i] <= grid[i].capacity());
            assertTrue(PrimaryDroop.solve(grid, ask / 2).frequency() >= point.frequency());
        }
    }
}
