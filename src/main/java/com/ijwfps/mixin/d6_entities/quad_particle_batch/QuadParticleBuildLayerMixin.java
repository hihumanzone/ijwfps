package com.ijwfps.mixin.d6_entities.quad_particle_batch;

import com.ijwfps.bridge.render.QuadParticleStorageAccess;
import com.ijwfps.core.render.QuadParticleBatchEmitter;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.Map;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.renderer.state.level.QuadParticleRenderState;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Intercepts {@link QuadParticleRenderState#buildLayer} to emit all quads in a particle layer in
 * one contiguous direct buffer reservation with quaternion basis caching, bypassing
 * {@code ParticleConsumer} lambdas, {@code renderRotatedQuad}, Sodium's per-particle
 * {@code @Inject(HEAD)} + {@code MemoryStack.stackPush()}, and {@code CallbackInfo} overhead.
 */
@Mixin(QuadParticleRenderState.class)
public abstract class QuadParticleBuildLayerMixin {
    @Shadow
    @Final
    private Map<SingleQuadParticle.Layer, ?> particles;

    @Inject(method = "buildLayer", at = @At("HEAD"), cancellable = true)
    private void ijwfps$buildLayerBatched(
            SingleQuadParticle.Layer layer, VertexConsumer bufferBuilder, CallbackInfo ci) {
        Object storage = this.particles.get(layer);
        if (storage == null) {
            ci.cancel();
            return;
        }
        if (storage instanceof QuadParticleStorageAccess access
                && QuadParticleBatchEmitter.tryEmitLayerDirect(access, bufferBuilder)) {
            ci.cancel();
        }
    }
}
