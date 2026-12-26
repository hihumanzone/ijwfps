package com.ijwfps.mixin.d11_worldgen.ore_vein_and_density_pool;

import com.ijwfps.bridge.worldgen.IjwfpsDensityGetterAccess;
import com.ijwfps.bridge.worldgen.IjwfpsMaterialRuleContextAccess;
import net.minecraft.world.level.levelgen.densityfunction.DensityBuffer;
import net.minecraft.world.level.levelgen.densityfunction.DensitySampler;
import net.minecraft.world.level.levelgen.densityfunction.DensityVolume;
import net.minecraft.world.level.levelgen.material.MaterialRuleContext;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Routes {@code MaterialRuleContext$PrefillableDensityGetter#prefillIfNeeded} through the parent
 * context's worker-thread {@link DensityBuffer} pool and exposes a fast positive-value scan for
 * lazy ore-vein short-circuiting (RFC-034).
 */
@Mixin(targets = "net.minecraft.world.level.levelgen.material.MaterialRuleContext$PrefillableDensityGetter")
public abstract class PrefillableDensityGetterPoolMixin implements IjwfpsDensityGetterAccess {
    @Shadow
    private @Nullable DensityBuffer prefillBuffer;

    @Shadow
    public abstract void prefillIfNeeded();

    @Unique
    private @Nullable MaterialRuleContext ijwfps$owner;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void ijwfps$captureOwner(
            MaterialRuleContext owner,
            DensitySampler.Bound sampler,
            boolean is2d,
            DensityVolume prefillVolume,
            CallbackInfo ci) {
        this.ijwfps$owner = owner;
    }

    @Redirect(
            method = "prefillIfNeeded",
            at =
                    @At(
                            value = "INVOKE",
                            target =
                                    "Lnet/minecraft/world/level/levelgen/densityfunction/DensityBuffer;createUnpooled(I)Lnet/minecraft/world/level/levelgen/densityfunction/DensityBuffer;"))
    private DensityBuffer ijwfps$poolPrefillBuffer(int size) {
        if ((Object) this.ijwfps$owner instanceof IjwfpsMaterialRuleContextAccess access) {
            return access.ijwfps$acquirePooledBuffer(size);
        }
        return DensityBuffer.createUnpooled(size);
    }

    @Override
    public boolean ijwfps$hasAnyPositivePrefilled() {
        DensityBuffer buf = this.prefillBuffer;
        if (buf == null) {
            return true;
        }
        float[] vals = buf.asArrayUnsafe();
        int n = buf.size();
        for (int i = 0; i < n; i++) {
            if (vals[i] > 0.0F) {
                return true;
            }
        }
        return false;
    }

    @Override
    public void ijwfps$ensurePrefilled() {
        if (this.prefillBuffer == null) {
            this.prefillIfNeeded();
        }
    }
}
