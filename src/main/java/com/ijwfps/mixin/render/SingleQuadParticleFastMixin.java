package com.ijwfps.mixin.render;

import com.ijwfps.core.render.RenderThreadStack;
import net.minecraft.client.Camera;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.renderer.state.level.QuadParticleRenderState;
import net.minecraft.util.Mth;
import org.joml.Quaternionf;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;

/**
 * Eliminates per-particle {@code new Quaternionf()} allocations in {@link SingleQuadParticle#extract}.
 */
@Mixin(SingleQuadParticle.class)
public abstract class SingleQuadParticleFastMixin {
    @Shadow
    protected float roll;

    @Shadow
    protected float oRoll;

    @Shadow
    public abstract SingleQuadParticle.FacingCameraMode getFacingCameraMode();

    @Shadow
    protected void extractRotatedQuad(
            QuadParticleRenderState renderState, Camera camera, Quaternionf rotation, float partialTickTime) {}

    /**
     * @author IJWFPS
     * @reason Reuses Render-thread scratch Quaternionf instead of allocating per particle every frame.
     */
    @Overwrite
    public void extract(QuadParticleRenderState particleTypeRenderState, Camera camera, float partialTickTime) {
        Quaternionf rotation = RenderThreadStack.acquireScratchQuat();
        rotation.identity();
        this.getFacingCameraMode().setRotation(rotation, camera, partialTickTime);
        if (this.roll != 0.0F) {
            rotation.rotateZ(Mth.lerp(partialTickTime, this.oRoll, this.roll));
        }
        this.extractRotatedQuad(particleTypeRenderState, camera, rotation, partialTickTime);
    }
}
