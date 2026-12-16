package com.ijwfps.core.vulkan;

/**
 * Bridge invoked by injected entry-point guards on {@code VulkanCommandEncoder} to execute
 * deferred wait-before-reuse submit preparation lazily.
 */
public interface IjwfpsEncoderPipelineAccess {
    void ijwfps$ensureSubmitBegun();
}
