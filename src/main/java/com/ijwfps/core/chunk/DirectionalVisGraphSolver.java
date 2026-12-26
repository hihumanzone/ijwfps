package com.ijwfps.core.chunk;

import net.minecraft.client.renderer.chunk.VisibilitySet;
import net.minecraft.core.Direction;

/**
 * Zero-allocation, early-exit solver for Sodium's {@code DirectionalVisGraph} (RFC-020).
 *
 * <p>Eliminates per-section {@code 12× BitArray.copy()} + {@code 4× (short[48] + byte[48])}
 * allocations (~6.3 KiB/section) via worker-local primitive scratch arrays, fixes Sodium's dead
 * {@code GraphDirectionSet.of(~allowedDirs)} early-exit bug so DFS stops as soon as all 3 exit
 * faces are reached (both within a component and across the start face), and populates the
 * resulting {@link VisibilitySet} once per direction set.
 */
public final class DirectionalVisGraphSolver {
    private static final int WORDS = 64; // 4096 bits
    private static final int STACK_SIZE = 48;
    private static final long ALL_36_BITS = (1L << 36) - 1L;
    // Matches GraphDirection.ENUMS: [0]=DOWN, [1]=UP, [2]=NORTH, [3]=SOUTH, [4]=WEST, [5]=EAST
    // which is identical to Direction.ordinal()!
    private static final Direction[] GRAPH_ENUMS = {
        Direction.DOWN, Direction.UP, Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST
    };

    private static final ThreadLocal<Scratch> SCRATCH = ThreadLocal.withInitial(Scratch::new);

    private DirectionalVisGraphSolver() {}

    public static VisibilitySet resolveWithDirections(long[] blocksWords, int allowedDirs) {
        VisibilitySet visSet = new VisibilitySet();
        long bits = computeVisibilityBits(blocksWords, allowedDirs);
        applyBits(visSet, bits);
        return visSet;
    }

    /**
     * Pure solver returning the 36-bit {@link VisibilitySet} bitmask (bit {@code a + b * 6} for
     * direction ordinals {@code a, b}), directly testable in S0 differential {@code jqwik} tests.
     */
    public static long computeVisibilityBits(long[] blocksWords, int allowedDirs) {
        Scratch scratch = SCRATCH.get();
        long[] visited = scratch.visited;
        short[] queue = scratch.queue;
        byte[] dirs = scratch.dirs;

        long visBits = 0L;
        int startDirs = (~allowedDirs) & 63;

        for (int s = 0; s < 3; s++) {
            int startDir = Integer.numberOfTrailingZeros(startDirs);
            startDirs &= ~(1 << startDir);

            int minX = 0, minY = 0, minZ = 0;
            int maxX = 15, maxY = 15, maxZ = 15;
            switch (startDir) {
                case 0 -> maxY = 0; // DOWN
                case 1 -> minY = 15; // UP
                case 2 -> maxZ = 0; // NORTH
                case 3 -> minZ = 15; // SOUTH
                case 4 -> maxX = 0; // WEST
                case 5 -> minX = 15; // EAST
                default -> {}
            }

            System.arraycopy(blocksWords, 0, visited, 0, WORDS);
            int faceReached = 0;
            boolean foundAnyAir = false;

            faceLoop:
            for (int x = minX; x <= maxX; x++) {
                for (int y = minY; y <= maxY; y++) {
                    int xyBase = x | (y << 8);
                    for (int z = minZ; z <= maxZ; z++) {
                        int pos = xyBase | (z << 4);
                        int wIdx = pos >>> 6;
                        long bit = 1L << (pos & 63);
                        long w = visited[wIdx];
                        if ((w & bit) == 0L) {
                            visited[wIdx] = w | bit;
                            foundAnyAir = true;
                            faceReached = searchInto(visited, queue, dirs, allowedDirs, pos, faceReached);
                            if (faceReached == allowedDirs) {
                                break faceLoop;
                            }
                        }
                    }
                }
            }

            if (foundAnyAir) {
                int mask = faceReached | (1 << startDir);
                int rowShift = startDir * 6;
                for (int m = mask; m != 0; m &= m - 1) {
                    int exitDir = Integer.numberOfTrailingZeros(m);
                    visBits |= (1L << (startDir + exitDir * 6)) | (1L << (exitDir + rowShift));
                }
            }
        }
        return visBits;
    }

    private static int searchInto(
            long[] visited, short[] queue, byte[] dirs, int allowedDirs, int startPos, int reached) {
        int stackPtr = 1;
        queue[0] = (short) startPos;
        dirs[0] = (byte) allowedDirs;

        while (stackPtr > 0) {
            int top = stackPtr - 1;
            int remDirs = dirs[top] & 0xFF;
            if (remDirs == 0) {
                stackPtr--;
                continue;
            }
            int dir = Integer.numberOfTrailingZeros(remDirs);
            dirs[top] = (byte) (remDirs & ~(1 << dir));
            int curPos = queue[top] & 0xFFFF;

            int nextPos;
            boolean exited;
            switch (dir) {
                case 0 -> { // DOWN (-Y)
                    nextPos = curPos - 256;
                    exited = (nextPos & 3840) == 3840;
                }
                case 1 -> { // UP (+Y)
                    nextPos = curPos + 256;
                    exited = (nextPos & 3840) == 0;
                }
                case 2 -> { // NORTH (-Z)
                    nextPos = curPos - 16;
                    exited = (nextPos & 240) == 240;
                }
                case 3 -> { // SOUTH (+Z)
                    nextPos = curPos + 16;
                    exited = (nextPos & 240) == 0;
                }
                case 4 -> { // WEST (-X)
                    nextPos = curPos - 1;
                    exited = (nextPos & 15) == 15;
                }
                case 5 -> { // EAST (+X)
                    nextPos = curPos + 1;
                    exited = (nextPos & 15) == 0;
                }
                default -> throw new IllegalStateException("Unexpected value: " + dir);
            }

            if (exited) {
                reached |= 1 << dir;
                if (reached == allowedDirs) {
                    return reached;
                }
            } else {
                int wIdx = nextPos >>> 6;
                long bit = 1L << (nextPos & 63);
                long w = visited[wIdx];
                if ((w & bit) == 0L) {
                    visited[wIdx] = w | bit;
                    queue[stackPtr] = (short) nextPos;
                    dirs[stackPtr] = (byte) allowedDirs;
                    stackPtr++;
                }
            }
        }
        return reached;
    }

    private static void applyBits(VisibilitySet visSet, long bits) {
        if (bits == 0L) {
            return;
        }
        if (bits == ALL_36_BITS) {
            visSet.setAll(true);
            return;
        }
        for (int a = 0; a < 6; a++) {
            int row = (int) ((bits >>> (a * 6)) & 63L);
            if (row == 0) {
                continue;
            }
            Direction da = GRAPH_ENUMS[a];
            for (int m = row >>> a; m != 0; m &= m - 1) {
                int b = a + Integer.numberOfTrailingZeros(m);
                visSet.set(da, GRAPH_ENUMS[b], true);
            }
        }
    }

    private static final class Scratch {
        final long[] visited = new long[WORDS];
        final short[] queue = new short[STACK_SIZE];
        final byte[] dirs = new byte[STACK_SIZE];
    }
}
