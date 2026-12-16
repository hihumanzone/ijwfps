package com.ijwfps;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.ijwfps.core.render.VisibilitySetBits;
import java.util.BitSet;
import java.util.EnumSet;
import java.util.Random;
import net.minecraft.core.Direction;
import org.junit.jupiter.api.Test;

final class VisibilitySetParityTest {
    private static final Direction[] DIRS = Direction.values();
    private static final int FACINGS = DIRS.length;

    @Test
    void bitmaskMatchesVanillaBitSetAcrossAllSubsetsAndRandomSequences() {
        for (int mask = 0; mask < (1 << FACINGS); mask++) {
            EnumSet<Direction> set = EnumSet.noneOf(Direction.class);
            for (Direction d : DIRS) {
                if ((mask & (1 << d.ordinal())) != 0) {
                    set.add(d);
                }
            }
            BitSet ref = new BitSet(FACINGS * FACINGS);
            for (Direction d1 : set) {
                for (Direction d2 : set) {
                    ref.set(d1.ordinal() + d2.ordinal() * FACINGS, true);
                    ref.set(d2.ordinal() + d1.ordinal() * FACINGS, true);
                }
            }
            long bits = VisibilitySetBits.addAll(0L, set);
            assertParity(ref, bits);
        }

        Random rng = new Random(0xC0FFEE_264L);
        BitSet ref = new BitSet(FACINGS * FACINGS);
        long bits = 0L;
        for (int step = 0; step < 1000; step++) {
            int op = rng.nextInt(10);
            if (op == 0) {
                boolean v = rng.nextBoolean();
                ref.set(0, FACINGS * FACINGS, v);
                bits = VisibilitySetBits.setAll(v);
            } else if (op < 4) {
                EnumSet<Direction> subset = EnumSet.noneOf(Direction.class);
                for (Direction d : DIRS) {
                    if (rng.nextBoolean()) {
                        subset.add(d);
                    }
                }
                for (Direction d1 : subset) {
                    for (Direction d2 : subset) {
                        ref.set(d1.ordinal() + d2.ordinal() * FACINGS, true);
                        ref.set(d2.ordinal() + d1.ordinal() * FACINGS, true);
                    }
                }
                bits = VisibilitySetBits.addAll(bits, subset);
            } else {
                Direction d1 = DIRS[rng.nextInt(FACINGS)];
                Direction d2 = DIRS[rng.nextInt(FACINGS)];
                boolean v = rng.nextBoolean();
                ref.set(d1.ordinal() + d2.ordinal() * FACINGS, v);
                ref.set(d2.ordinal() + d1.ordinal() * FACINGS, v);
                bits = VisibilitySetBits.set(bits, d1, d2, v);
            }
            assertParity(ref, bits);
        }
    }

    private static void assertParity(BitSet ref, long bits) {
        for (Direction d1 : DIRS) {
            for (Direction d2 : DIRS) {
                boolean expected = ref.get(d1.ordinal() + d2.ordinal() * FACINGS);
                boolean actual = VisibilitySetBits.visibilityBetween(bits, d1, d2);
                assertEquals(expected, actual, "Mismatch for " + d1 + " -> " + d2);
            }
        }
    }
}
