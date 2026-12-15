package com.ijwfps.core.chunk;

import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Zero-allocation thread-local 2-way identity cache for {@code (thisShape, sideShape)} occlusion
 * checks, replacing per-lookup {@code Block.ShapePairKey} record allocations and
 * {@code Object2ByteLinkedOpenHashMap} probing.
 */
public final class IjwfpsShapePairCache {
    private static final int BUCKETS = 128;
    private static final int MASK = BUCKETS - 1;
    private static final ThreadLocal<IjwfpsShapePairCache> LOCAL =
            ThreadLocal.withInitial(IjwfpsShapePairCache::new);

    private final VoxelShape[] k1A = new VoxelShape[BUCKETS];
    private final VoxelShape[] k2A = new VoxelShape[BUCKETS];
    private final boolean[] valA = new boolean[BUCKETS];

    private final VoxelShape[] k1B = new VoxelShape[BUCKETS];
    private final VoxelShape[] k2B = new VoxelShape[BUCKETS];
    private final boolean[] valB = new boolean[BUCKETS];

    private final boolean[] nextSlotB = new boolean[BUCKETS];

    public static boolean shouldDrawFace(VoxelShape thisShape, VoxelShape sideShape) {
        if (thisShape == sideShape) {
            return false;
        }
        return LOCAL.get().lookupOrCompute(thisShape, sideShape);
    }

    public boolean lookupOrCompute(VoxelShape thisShape, VoxelShape sideShape) {
        int h = (System.identityHashCode(thisShape) * 0x9E3779B1) ^ System.identityHashCode(sideShape);
        h ^= (h >>> 16);
        int idx = h & MASK;

        if (this.k1A[idx] == thisShape && this.k2A[idx] == sideShape) {
            return this.valA[idx];
        }
        if (this.k1B[idx] == thisShape && this.k2B[idx] == sideShape) {
            return this.valB[idx];
        }

        boolean draw = Shapes.joinIsNotEmpty(thisShape, sideShape, BooleanOp.ONLY_FIRST);
        if (this.nextSlotB[idx]) {
            this.k1B[idx] = thisShape;
            this.k2B[idx] = sideShape;
            this.valB[idx] = draw;
            this.nextSlotB[idx] = false;
        } else {
            this.k1A[idx] = thisShape;
            this.k2A[idx] = sideShape;
            this.valA[idx] = draw;
            this.nextSlotB[idx] = true;
        }
        return draw;
    }
}
