package com.ijwfps.mixin.render;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import net.minecraft.client.renderer.SubmitNodeCollection;
import net.minecraft.client.renderer.SubmitNodeStorage;
import net.minecraft.client.renderer.feature.FeatureFrameContext;
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher;
import net.minecraft.client.renderer.feature.phase.FeatureRenderPhase;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Caches {@code hasAnyOutline}, {@code hasAnyWaterMask}, and {@code hasAnySeeThrough} within a prepared frame,
 * eliminating {@code List.of()}, {@code Boolean} boxing, and {@code CallbackInfoReturnable} allocations.
 */
@Mixin(FeatureRenderDispatcher.PreparedFrame.class)
public abstract class FeatureRenderDispatcherPreparedFrameMixin {
    @Shadow
    private SubmitNodeStorage submitNodeStorage;

    @Shadow
    @Final
    private Map<FeatureRenderPhase<?>, List<?>> groupsByPhase;

    @Unique
    private byte ijwfps$outlineCached = -1;

    @Unique
    private byte ijwfps$waterMaskCached = -1;

    @Unique
    private byte ijwfps$seeThroughCached = -1;

    @Inject(method = "begin", at = @At("HEAD"))
    private void ijwfps$resetPhaseFlagsOnBegin(
            FeatureFrameContext context,
            SubmitNodeStorage storage,
            CallbackInfoReturnable<FeatureRenderDispatcher.PreparedFrame> cir) {
        this.ijwfps$outlineCached = -1;
        this.ijwfps$waterMaskCached = -1;
        this.ijwfps$seeThroughCached = -1;
    }

    @Inject(method = "close", at = @At("HEAD"))
    private void ijwfps$resetPhaseFlagsOnClose(CallbackInfo ci) {
        this.ijwfps$outlineCached = -1;
        this.ijwfps$waterMaskCached = -1;
        this.ijwfps$seeThroughCached = -1;
    }

    /**
     * @author IJWFPS
     * @reason Caches outline presence within frame without List.of(), Boolean boxing, or CIR allocation.
     */
    @Overwrite
    public boolean hasAnyOutline() {
        byte cached = this.ijwfps$outlineCached;
        if (cached >= 0) {
            return cached == 1;
        }
        SubmitNodeStorage storage = Objects.requireNonNull(this.submitNodeStorage);
        boolean found = false;
        for (SubmitNodeCollection col : storage.getSubmitsPerOrder().values()) {
            List<?> groups = this.groupsByPhase.get(col.outline);
            if (groups != null && !groups.isEmpty()) {
                found = true;
                break;
            }
        }
        this.ijwfps$outlineCached = (byte) (found ? 1 : 0);
        return found;
    }

    /**
     * @author IJWFPS
     * @reason Caches water mask presence within frame without List.of(), Boolean boxing, or CIR allocation.
     */
    @Overwrite
    public boolean hasAnyWaterMask() {
        byte cached = this.ijwfps$waterMaskCached;
        if (cached >= 0) {
            return cached == 1;
        }
        SubmitNodeStorage storage = Objects.requireNonNull(this.submitNodeStorage);
        boolean found = false;
        for (SubmitNodeCollection col : storage.getSubmitsPerOrder().values()) {
            List<?> groups = this.groupsByPhase.get(col.waterMask);
            if (groups != null && !groups.isEmpty()) {
                found = true;
                break;
            }
        }
        this.ijwfps$waterMaskCached = (byte) (found ? 1 : 0);
        return found;
    }

    /**
     * @author IJWFPS
     * @reason Caches see-through presence within frame without List.of(), Boolean boxing, or CIR allocation.
     */
    @Overwrite
    public boolean hasAnySeeThrough() {
        byte cached = this.ijwfps$seeThroughCached;
        if (cached >= 0) {
            return cached == 1;
        }
        SubmitNodeStorage storage = Objects.requireNonNull(this.submitNodeStorage);
        List<?> groups = this.groupsByPhase.get(storage.seeThrough());
        boolean found = groups != null && !groups.isEmpty();
        this.ijwfps$seeThroughCached = (byte) (found ? 1 : 0);
        return found;
    }
}
