package com.ijwfps.mixin.vulkan;

import com.ijwfps.core.vulkan.IjwfpsEncoderPipelineAccess;
import com.mojang.renderpearl.backend.vulkan.DescriptorPool;
import com.mojang.renderpearl.backend.vulkan.Destroyable;
import com.mojang.renderpearl.backend.vulkan.DestructionQueue;
import com.mojang.renderpearl.backend.vulkan.VulkanCommandEncoder;
import com.mojang.renderpearl.backend.vulkan.VulkanCommandPool;
import com.mojang.renderpearl.backend.vulkan.VulkanDevice;
import com.mojang.renderpearl.backend.vulkan.VulkanQueue;
import com.mojang.renderpearl.backend.vulkan.VulkanTransientMemory;
import com.mojang.renderpearl.backend.vulkan.VulkanUtils;
import com.mojang.renderpearl.backend.vulkan.checkpoints.CheckpointExtension;
import it.unimi.dsi.fastutil.objects.ReferenceList;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

/**
 * Expands {@code VulkanCommandEncoder} from 2 to 3 in-flight frame slots and replaces tail-of-submit
 * blocking {@code vkWaitSemaphores} with wait-before-reuse preparation ({@code V3-A1}).
 */
@Mixin(VulkanCommandEncoder.class)
public abstract class VulkanCommandEncoderPipelineMixin implements IjwfpsEncoderPipelineAccess {
    @Shadow
    @Final
    private static Logger LOGGER;

    @Shadow
    @Final
    private VulkanDevice device;

    @Shadow
    @Final
    private VulkanTransientMemory transientMemory;

    @Shadow
    @Final
    private long submitSemaphore;

    @Shadow
    private long currentSubmitIndex;

    @Shadow
    @Final
    private CheckpointExtension.CheckpointStorage checkpointStorage;

    @Shadow
    @Final
    private DestructionQueue<Destroyable> destroyQueue;

    @Shadow
    private VulkanQueue.Submission submissionBuilder;

    @Shadow
    @Final
    private ReferenceList<DescriptorPool> freeDescriptorPools;

    @Shadow
    private @Nullable DescriptorPool currentDescriptorPool;

    @Shadow
    private void endCommandBuffer() {
        throw new AssertionError();
    }

    @Shadow
    public void signalSemaphore(long vkSemaphore, long value, long stageMask) {
        throw new AssertionError();
    }

    @Shadow
    public void queueForDestroy(Destroyable destroyable) {
        throw new AssertionError();
    }

    @Shadow
    private boolean awaitSubmitCompletion(long submitIndex, long timeoutNS) {
        throw new AssertionError();
    }

    @Shadow
    private VulkanCommandPool currentCommandPool() {
        throw new AssertionError();
    }

    @Unique
    private boolean ijwfps$pendingNextSubmit = false;

    @ModifyConstant(method = "<init>", constant = @Constant(intValue = 2))
    private int ijwfps$expandInFlightInt(int constant) {
        return 3;
    }

    @ModifyConstant(method = "<init>", constant = @Constant(longValue = 2L))
    private long ijwfps$expandInitialSubmitIndex(long constant) {
        return 3L;
    }

    @ModifyConstant(method = "destroy", constant = @Constant(intValue = 2))
    private int ijwfps$expandDestroyPoolsInt(int constant) {
        return 3;
    }

    @ModifyConstant(method = "currentCommandPool", constant = @Constant(longValue = 2L))
    private long ijwfps$expandPoolModulo(long constant) {
        return 3L;
    }

    @Override
    public void ijwfps$ensureSubmitBegun() {
        if (!this.ijwfps$pendingNextSubmit) {
            return;
        }
        this.ijwfps$pendingNextSubmit = false;
        long waitTarget = this.currentSubmitIndex - 3L;
        if (!this.awaitSubmitCompletion(waitTarget, 5000000000L)) {
            LOGGER.warn("Timeout whilst waiting for submit completion; checking again!");
            if (!this.awaitSubmitCompletion(waitTarget, 1000000000L)) {
                List<CheckpointExtension.QueueCheckpoints> checkpoints =
                        this.device.checkpointExtension().retrieveCheckpoints(false);
                throw new IllegalStateException(
                        "6s timeout reached when waiting for VK semaphore: "
                                + VulkanUtils.formatCheckpoints(checkpoints));
            }
        }
        this.currentCommandPool().reset();
        this.destroyQueue.rotate();
        this.checkpointStorage.rotate();
        this.transientMemory.beginSubmit();
    }

    /**
     * @author IJWFPS
     * @reason Defer blocking wait-for-(N-3) until the next submit actually begins recording ({@code V3-A1}).
     */
    @Overwrite
    public void submit() {
        if (this.ijwfps$pendingNextSubmit) {
            this.ijwfps$ensureSubmitBegun();
        }
        this.endCommandBuffer();
        this.transientMemory.endSubmit();
        this.signalSemaphore(this.submitSemaphore, this.currentSubmitIndex, 65536L);
        if (this.currentDescriptorPool != null) {
            DescriptorPool oldPool = this.currentDescriptorPool;
            this.queueForDestroy(() -> {
                oldPool.reset();
                this.freeDescriptorPools.add(oldPool);
            });
        }

        this.currentDescriptorPool = null;
        this.submissionBuilder.close();
        this.submissionBuilder = this.device.graphicsQueue().beginSubmit();
        this.currentSubmitIndex++;
        this.awaitSubmitCompletion(this.currentSubmitIndex - 3L, 0L);
        this.ijwfps$pendingNextSubmit = true;
    }
}
