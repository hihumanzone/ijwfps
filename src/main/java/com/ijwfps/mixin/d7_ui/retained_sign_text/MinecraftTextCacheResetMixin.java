package com.ijwfps.mixin.d7_ui.retained_sign_text;

import com.ijwfps.engine.text.RetainedTextQuadCache;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Clears {@link RetainedTextQuadCache} and frees its bounded native slab on every level load,
 * dimension change, or world disconnect ({@code V5-RFC-008}).
 */
@Mixin(Minecraft.class)
public abstract class MinecraftTextCacheResetMixin {
    @Inject(method = "updateLevelInEngines(Lnet/minecraft/client/multiplayer/ClientLevel;Z)V", at = @At("HEAD"))
    private void ijwfps$clearTextCacheOnLevelChange(@Nullable ClientLevel level, boolean stopSounds, CallbackInfo ci) {
        RetainedTextQuadCache.invalidateAll();
    }
}
