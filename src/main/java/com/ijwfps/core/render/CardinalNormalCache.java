package com.ijwfps.core.render;

import com.ijwfps.engine.entity.EntityCacheLifecycle;
import net.caffeinemc.mods.sodium.api.util.NormI8;
import org.joml.Matrix3f;

/**
 * Ultra-lightweight cardinal normal solver for the Render thread ({@code V5-RFC-013}).
 *
 * <p>When {@code trusted == true} (99.9% of entity limbs and items), computing 3 axis normals via
 * {@link NormI8#pack} + 3 {@link NormI8#flipPacked} takes ~15 cycles with zero branches, zero
 * hashing, and zero matrix-compare overhead. Only non-uniform scaled poses ({@code trusted == false},
 * requiring 3× {@code invsqrt}) consult a scalar 1-entry cache with zero array indexing.
 */
public final class CardinalNormalCache {
    // EntityRenderer CUBE_FACE_NORMAL order: [0:DOWN(-Y), 1:UP(+Y), 2:EAST(+X), 3:NORTH(-Z), 4:WEST(-X), 5:SOUTH(+Z)]
    private static final int[] ENTITY_NORMALS = new int[6];

    // ModelQuadFacing ordinal order: [0:POS_X, 1:POS_Y, 2:POS_Z, 3:NEG_X, 4:NEG_Y, 5:NEG_Z]
    private static final int[] QUAD_NORMALS = new int[6];

    // Scalar 1-entry cache for untrusted (non-uniformly scaled) normal matrices only
    private static float u00 = Float.NaN, u01, u02, u10, u11, u12, u20, u21, u22;
    private static final int[] UNTRUSTED_ENTITY = new int[6];
    private static final int[] UNTRUSTED_QUAD = new int[6];

    static {
        EntityCacheLifecycle.registerInvalidationListener(CardinalNormalCache::invalidateAll);
    }

    private CardinalNormalCache() {}

    public static void invalidateAll() {
        u00 = Float.NaN;
    }

    /**
     * Returns the 6-element packed normal array in Sodium {@code EntityRenderer} order
     * ({@code [DOWN, UP, EAST, NORTH, WEST, SOUTH]}). Kept strictly under 120 B for C2 inlining.
     */
    public static int[] syncEntityNormals(Matrix3f n, boolean trusted) {
        if (trusted) {
            int[] out = ENTITY_NORMALS;
            int up = NormI8.pack(n.m10, n.m11, n.m12);
            int east = NormI8.pack(n.m00, n.m01, n.m02);
            int south = NormI8.pack(n.m20, n.m21, n.m22);
            out[0] = NormI8.flipPacked(up);
            out[1] = up;
            out[2] = east;
            out[3] = NormI8.flipPacked(south);
            out[4] = NormI8.flipPacked(east);
            out[5] = south;
            return out;
        }
        return syncUntrustedEntity(n);
    }

    /**
     * Returns the 6-element packed normal array in Sodium {@code ModelQuadFacing} ordinal order
     * ({@code [POS_X, POS_Y, POS_Z, NEG_X, NEG_Y, NEG_Z]}). Kept strictly under 120 B for C2 inlining.
     */
    public static int[] syncQuadNormals(Matrix3f n, boolean trusted) {
        if (trusted) {
            int[] out = QUAD_NORMALS;
            int posX = NormI8.pack(n.m00, n.m01, n.m02);
            int posY = NormI8.pack(n.m10, n.m11, n.m12);
            int posZ = NormI8.pack(n.m20, n.m21, n.m22);
            out[0] = posX;
            out[1] = posY;
            out[2] = posZ;
            out[3] = NormI8.flipPacked(posX);
            out[4] = NormI8.flipPacked(posY);
            out[5] = NormI8.flipPacked(posZ);
            return out;
        }
        return syncUntrustedQuad(n);
    }

    private static int[] syncUntrustedEntity(Matrix3f n) {
        ensureUntrusted(n);
        return UNTRUSTED_ENTITY;
    }

    private static int[] syncUntrustedQuad(Matrix3f n) {
        ensureUntrusted(n);
        return UNTRUSTED_QUAD;
    }

    private static void ensureUntrusted(Matrix3f n) {
        float a00 = n.m00, a01 = n.m01, a02 = n.m02;
        float a10 = n.m10, a11 = n.m11, a12 = n.m12;
        float a20 = n.m20, a21 = n.m21, a22 = n.m22;
        if (a00 == u00
                && a01 == u01
                && a02 == u02
                && a10 == u10
                && a11 == u11
                && a12 == u12
                && a20 == u20
                && a21 == u21
                && a22 == u22) {
            return;
        }
        int posX = SodiumMultiQuadBatchEmitter.transformAxis(a00, a01, a02, false);
        int posY = SodiumMultiQuadBatchEmitter.transformAxis(a10, a11, a12, false);
        int posZ = SodiumMultiQuadBatchEmitter.transformAxis(a20, a21, a22, false);
        int negX = NormI8.flipPacked(posX);
        int negY = NormI8.flipPacked(posY);
        int negZ = NormI8.flipPacked(posZ);

        UNTRUSTED_ENTITY[0] = negY;
        UNTRUSTED_ENTITY[1] = posY;
        UNTRUSTED_ENTITY[2] = posX;
        UNTRUSTED_ENTITY[3] = negZ;
        UNTRUSTED_ENTITY[4] = negX;
        UNTRUSTED_ENTITY[5] = posZ;

        UNTRUSTED_QUAD[0] = posX;
        UNTRUSTED_QUAD[1] = posY;
        UNTRUSTED_QUAD[2] = posZ;
        UNTRUSTED_QUAD[3] = negX;
        UNTRUSTED_QUAD[4] = negY;
        UNTRUSTED_QUAD[5] = negZ;

        u00 = a00;
        u01 = a01;
        u02 = a02;
        u10 = a10;
        u11 = a11;
        u12 = a12;
        u20 = a20;
        u21 = a21;
        u22 = a22;
    }
}
