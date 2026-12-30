package com.ijwfps.mixin.d6_entities.entityculling_arbiter;

import com.ijwfps.bridge.v5.WindowsThreadQoS;
import com.ijwfps.core.v5.ThreadBudgetPolicy;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Lowers EntityCulling's {@code CullThread} priority + enables Windows EcoQoS, and extends idle
 * sleep delay on low-core CPUs when the camera has not moved (V5-RFC-001 / V5-RFC-002).
 */
@Pseudo
@Mixin(targets = "dev.tr7zw.entityculling.CullTask", remap = false)
public abstract class EntityCullingTaskArbiterMixin {
    @Unique
    private double ijwfps$lastCamX = Double.NaN;

    @Unique
    private double ijwfps$lastCamY = Double.NaN;

    @Unique
    private double ijwfps$lastCamZ = Double.NaN;

    @Inject(method = "run", at = @At("HEAD"))
    private void ijwfps$lowerCullThreadPriority(CallbackInfo ci) {
        int cpus = Runtime.getRuntime().availableProcessors();
        if (!ThreadBudgetPolicy.shouldArbitrateSystem(cpus)) {
            return;
        }
        Thread.currentThread().setPriority(ThreadBudgetPolicy.backgroundWorkerPriority(cpus));
        if (ThreadBudgetPolicy.shouldEnableWorkerEcoQoS(cpus)) {
            WindowsThreadQoS.enableEcoQoSForCurrentThread();
        }
    }

    @ModifyArg(method = "run", at = @At(value = "INVOKE", target = "Ljava/lang/Thread;sleep(J)V"), index = 0)
    private long ijwfps$adjustStationaryCullSleep(long configuredDelayMs) {
        int cpus = Runtime.getRuntime().availableProcessors();
        if (!ThreadBudgetPolicy.isLowCoreSystem(cpus)) {
            return configuredDelayMs;
        }
        boolean cameraMoved = true;
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.gameRenderer != null && mc.gameRenderer.mainCamera() != null) {
            Vec3 pos = mc.gameRenderer.mainCamera().position();
            if (pos != null) {
                cameraMoved =
                        pos.x != this.ijwfps$lastCamX || pos.y != this.ijwfps$lastCamY || pos.z != this.ijwfps$lastCamZ;
                this.ijwfps$lastCamX = pos.x;
                this.ijwfps$lastCamY = pos.y;
                this.ijwfps$lastCamZ = pos.z;
            }
        }
        return ThreadBudgetPolicy.entityCullSleepDelayMs(cpus, configuredDelayMs, cameraMoved);
    }
}
