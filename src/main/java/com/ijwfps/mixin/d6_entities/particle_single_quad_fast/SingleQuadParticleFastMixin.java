package com.ijwfps.mixin.d6_entities.particle_single_quad_fast;

import com.ijwfps.core.render.RenderThreadStack;
import net.minecraft.client.particle.SingleQuadParticle;
import org.joml.Quaternionf;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Eliminates per-particle {@code new Quaternionf()} heap allocations in
 * {@link SingleQuadParticle#extract} using a non-destructive {@code @Redirect} to a reusable
 * Render-thread scratch quaternion.
 */
@Mixin(SingleQuadParticle.class)
public abstract class SingleQuadParticleFastMixin {
    @Redirect(method = "extract", at = @At(value = "NEW", target = "()Lorg/joml/Quaternionf;", remap = false))
    private Quaternionf ijwfps$reuseScratchQuaternion() {
        return RenderThreadStack.acquireScratchQuat().identity();
    }
}
