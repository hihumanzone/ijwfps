package com.ijwfps.bridge.render;

import org.joml.FrustumIntersection;
import org.joml.Matrix4f;

/**
 * Exposes read-only {@code Frustum} planes, matrix, camera coordinates, and zero-allocation
 * AABB visibility check for weather and particle culling.
 */
public interface FrustumFastAccess {
    Matrix4f ijwfps$matrix();

    FrustumIntersection ijwfps$intersection();

    double ijwfps$camX();

    double ijwfps$camY();

    double ijwfps$camZ();

    boolean ijwfps$isBoxVisible(double minX, double minY, double minZ, double maxX, double maxY, double maxZ);
}
