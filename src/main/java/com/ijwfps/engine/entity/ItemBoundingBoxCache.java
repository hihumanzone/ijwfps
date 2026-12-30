package com.ijwfps.engine.entity;

import net.minecraft.client.resources.model.cuboid.ItemTransform;
import net.minecraft.world.phys.AABB;
import org.joml.Vector3fc;
import org.jspecify.annotations.Nullable;

/**
 * Bounded render-thread identity cache for single-layer {@code ItemStackRenderState.getModelBoundingBox()}
 * ({@code V5-RFC-013}), eliminating per-frame {@code Vector3f.mulPosition} + {@code PoseStack.Pose}
 * + {@code AABB.Builder} churn for dropped {@code ItemEntity} renders (3.66% Tier-H Render CPU).
 */
public final class ItemBoundingBoxCache {
    private static final int SIZE = 256;
    private static final int MASK = SIZE - 1;

    private static final Vector3fc[][] KEY_EXTENTS = new Vector3fc[SIZE][];
    private static final @Nullable ItemTransform[] KEY_TRANSFORM = new ItemTransform[SIZE];
    private static final boolean[] KEY_LEFT_HAND = new boolean[SIZE];
    private static final @Nullable AABB[] VALUES = new AABB[SIZE];

    private ItemBoundingBoxCache() {}

    public static void invalidateAll() {
        for (int i = 0; i < SIZE; i++) {
            KEY_EXTENTS[i] = null;
            KEY_TRANSFORM[i] = null;
            VALUES[i] = null;
        }
    }

    private static int slot(Vector3fc[] extents, ItemTransform transform, boolean leftHand) {
        int h = System.identityHashCode(extents) * 31
                + System.identityHashCode(transform) * 17
                + (leftHand ? 1231 : 1237);
        return (h ^ (h >>> 16)) & MASK;
    }

    public static @Nullable AABB get(Vector3fc[] extents, ItemTransform transform, boolean leftHand) {
        int s = slot(extents, transform, leftHand);
        if (KEY_EXTENTS[s] == extents && KEY_TRANSFORM[s] == transform && KEY_LEFT_HAND[s] == leftHand) {
            return VALUES[s];
        }
        return null;
    }

    public static void put(Vector3fc[] extents, ItemTransform transform, boolean leftHand, AABB aabb) {
        int s = slot(extents, transform, leftHand);
        KEY_EXTENTS[s] = extents;
        KEY_TRANSFORM[s] = transform;
        KEY_LEFT_HAND[s] = leftHand;
        VALUES[s] = aabb;
    }
}
