package com.ijwfps.mixin.d4_render.direct_buffer_access;

import com.ijwfps.bridge.render.FrustumFastAccess;
import net.minecraft.client.renderer.culling.Frustum;
import org.joml.FrustumIntersection;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/**
 * Pure read-only bridge on {@link Frustum} exposing camera coordinates, projection-view matrix,
 * {@link FrustumIntersection}, and a zero-allocation box visibility test matching
 * {@link Frustum#isVisible}.
 */
@Mixin(Frustum.class)
public abstract class FrustumFastAccessMixin implements FrustumFastAccess {
    @Shadow
    @Final
    private FrustumIntersection intersection;

    @Shadow
    @Final
    private Matrix4f matrix;

    @Shadow
    private double camX;

    @Shadow
    private double camY;

    @Shadow
    private double camZ;

    @Override
    public Matrix4f ijwfps$matrix() {
        return this.matrix;
    }

    @Override
    public FrustumIntersection ijwfps$intersection() {
        return this.intersection;
    }

    @Override
    public double ijwfps$camX() {
        return this.camX;
    }

    @Override
    public double ijwfps$camY() {
        return this.camY;
    }

    @Override
    public double ijwfps$camZ() {
        return this.camZ;
    }

    @Override
    public boolean ijwfps$isBoxVisible(double minX, double minY, double minZ, double maxX, double maxY, double maxZ) {
        int res = this.intersection.intersectAab(
                (float) (minX - this.camX),
                (float) (minY - this.camY),
                (float) (minZ - this.camZ),
                (float) (maxX - this.camX),
                (float) (maxY - this.camY),
                (float) (maxZ - this.camZ));
        return res == -2 || res == -1;
    }
}
