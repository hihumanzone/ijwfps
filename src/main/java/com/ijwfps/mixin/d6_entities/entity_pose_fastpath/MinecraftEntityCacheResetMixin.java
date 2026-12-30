package com.ijwfps.mixin.d6_entities.entity_pose_fastpath;

import com.ijwfps.engine.entity.EntityCacheLifecycle;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Invalidates Milestone M5 entity caches ({@code ItemBoundingBoxCache}, {@code CardinalNormalCache},
 * {@code PoseMeshVertexCache}) on every level load/unload and resource pack reload
 * ({@code V5-RFC-013}/{@code 014}).
 */
@Mixin(Minecraft.class)
public abstract class MinecraftEntityCacheResetMixin {
    @Inject(method = "updateLevelInEngines(Lnet/minecraft/client/multiplayer/ClientLevel;Z)V", at = @At("HEAD"))
    private void ijwfps$clearEntityCachesOnLevelChange(
            @Nullable ClientLevel level, boolean stopSounds, CallbackInfo ci) {
        EntityCacheLifecycle.invalidateAll();
    }

    @Inject(method = "reloadResourcePacks()Ljava/util/concurrent/CompletableFuture;", at = @At("HEAD"))
    private void ijwfps$clearEntityCachesOnReload(CallbackInfoReturnable<CompletableFuture<Void>> cir) {
        EntityCacheLifecycle.invalidateAll();
    }
}
