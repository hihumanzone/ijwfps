package com.ijwfps.mixin.d6_entities.entity_gpu_instancing;

import com.ijwfps.engine.entity.EntityGpuInstancer;
import com.ijwfps.engine.entity.InstancedEntityPipelines;
import net.minecraft.client.renderer.ShaderManager;
import net.minecraft.server.packs.resources.ResourceManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Validates vanilla entity core shader integrity on every resource load/reload and deterministically
 * releases {@link EntityGpuInstancer} GPU resources + crash sentinel on shutdown ({@code V5-RFC-015}).
 */
@Mixin(ShaderManager.class)
public abstract class ShaderManagerEntityInstancingMixin {
    @Inject(method = "loadConfigs", at = @At("HEAD"))
    private static void ijwfps$validateVanillaEntityShaders(
            ResourceManager resourceManager, CallbackInfoReturnable<?> cir) {
        InstancedEntityPipelines.validateResources(resourceManager);
    }

    @Inject(method = "apply", at = @At("HEAD"))
    private void ijwfps$resetInstancerOnShaderReload(CallbackInfo ci) {
        EntityGpuInstancer.invalidateGpuResources();
    }

    @Inject(method = "close", at = @At("HEAD"))
    private void ijwfps$shutdownEntityInstancer(CallbackInfo ci) {
        EntityGpuInstancer.shutdown();
    }
}
