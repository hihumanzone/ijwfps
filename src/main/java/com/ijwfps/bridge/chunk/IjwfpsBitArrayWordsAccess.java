package com.ijwfps.bridge.chunk;

/**
 * Read-only accessor exposing the backing {@code long[]} array of Sodium's {@code BitArray}
 * for zero-allocation {@code DirectionalVisGraph} scratch copying (RFC-020).
 */
public interface IjwfpsBitArrayWordsAccess {
    long[] ijwfps$words();
}
