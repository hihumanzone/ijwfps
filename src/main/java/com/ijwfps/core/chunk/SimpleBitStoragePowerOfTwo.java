package com.ijwfps.core.chunk;

/**
 * Power-of-2 bit-width specialization for {@code SimpleBitStorage}, replacing 64-bit unsigned
 * divide-by-multiplication magic math with single-cycle shifts and masks for {@code bits} in
 * {@code {1, 2, 4, 8, 16, 32}}.
 */
public final class SimpleBitStoragePowerOfTwo {
    private SimpleBitStoragePowerOfTwo() {}

    /**
     * Returns {@code log2(bits)} in {@code [0..5]} when {@code bits} is an exact power of 2 in
     * {@code [1..32]}, or {@code -1} otherwise.
     */
    public static int powerOfTwoShift(int bits) {
        return Integer.bitCount(bits) == 1 && bits >= 1 && bits <= 32
                ? Integer.numberOfTrailingZeros(bits)
                : -1;
    }

    /**
     * Returns {@code log2(valuesPerLong) = 6 - log2(bits)} for {@code cellIndex = index >>> cellShift},
     * or {@code -1} when {@code bits} is not a power of 2 in {@code [1..32]}.
     */
    public static int cellShift(int bits) {
        int bitsShift = powerOfTwoShift(bits);
        return bitsShift >= 0 ? (6 - bitsShift) : -1;
    }

    public static int get(long[] data, int index, int bitsShift, long mask) {
        int cellShift = 6 - bitsShift;
        int cellIndex = index >>> cellShift;
        int bitIndex = (index & ((1 << cellShift) - 1)) << bitsShift;
        return (int) ((data[cellIndex] >>> bitIndex) & mask);
    }

    public static void set(long[] data, int index, int value, int bitsShift, long mask) {
        int cellShift = 6 - bitsShift;
        int cellIndex = index >>> cellShift;
        int bitIndex = (index & ((1 << cellShift) - 1)) << bitsShift;
        long cellValue = data[cellIndex];
        data[cellIndex] = (cellValue & ~(mask << bitIndex)) | ((value & mask) << bitIndex);
    }

    public static int getAndSet(long[] data, int index, int value, int bitsShift, long mask) {
        int cellShift = 6 - bitsShift;
        int cellIndex = index >>> cellShift;
        int bitIndex = (index & ((1 << cellShift) - 1)) << bitsShift;
        long cellValue = data[cellIndex];
        int oldValue = (int) ((cellValue >>> bitIndex) & mask);
        data[cellIndex] = (cellValue & ~(mask << bitIndex)) | ((value & mask) << bitIndex);
        return oldValue;
    }
}
