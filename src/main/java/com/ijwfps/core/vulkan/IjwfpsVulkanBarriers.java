package com.ijwfps.core.vulkan;

import com.ijwfps.IjwfpsConfig;
import org.lwjgl.vulkan.KHRSynchronization2;

/**
 * Spec-compliant Vulkan Synchronization2 producer/consumer pipeline stage and access masks for
 * {@code VulkanCommandEncoder} and {@code VulkanTransientMemory}.
 *
 * <p>Avoids blanket {@code ALL_COMMANDS} / {@code ALL_GRAPHICS} pipeline stalls while covering
 * indirect draws (Sodium), transfer write-after-write ordering, render-pass read-stage WAR
 * execution ordering, and texture-to-buffer readback WAR ordering.
 */
public final class IjwfpsVulkanBarriers {
    public static final long TRANSFER_SRC_STAGE = KHRSynchronization2.VK_PIPELINE_STAGE_2_TRANSFER_BIT_KHR;
    public static final long TRANSFER_SRC_ACCESS = KHRSynchronization2.VK_ACCESS_2_TRANSFER_WRITE_BIT_KHR;

    public static final long RENDER_PASS_SRC_STAGE =
            KHRSynchronization2.VK_PIPELINE_STAGE_2_DRAW_INDIRECT_BIT_KHR
                    | KHRSynchronization2.VK_PIPELINE_STAGE_2_INDEX_INPUT_BIT_KHR
                    | KHRSynchronization2.VK_PIPELINE_STAGE_2_VERTEX_ATTRIBUTE_INPUT_BIT_KHR
                    | KHRSynchronization2.VK_PIPELINE_STAGE_2_VERTEX_SHADER_BIT_KHR
                    | KHRSynchronization2.VK_PIPELINE_STAGE_2_FRAGMENT_SHADER_BIT_KHR
                    | KHRSynchronization2.VK_PIPELINE_STAGE_2_EARLY_FRAGMENT_TESTS_BIT_KHR
                    | KHRSynchronization2.VK_PIPELINE_STAGE_2_LATE_FRAGMENT_TESTS_BIT_KHR
                    | KHRSynchronization2.VK_PIPELINE_STAGE_2_COLOR_ATTACHMENT_OUTPUT_BIT_KHR;

    public static final long RENDER_PASS_SRC_ACCESS =
            KHRSynchronization2.VK_ACCESS_2_COLOR_ATTACHMENT_WRITE_BIT_KHR
                    | KHRSynchronization2.VK_ACCESS_2_DEPTH_STENCIL_ATTACHMENT_WRITE_BIT_KHR
                    | KHRSynchronization2.VK_ACCESS_2_SHADER_WRITE_BIT_KHR;

    private static final boolean IRIS_LOADED = detectIrisLoaded();

    private static final long COMPUTE_EXTRA_STAGE =
            IRIS_LOADED ? KHRSynchronization2.VK_PIPELINE_STAGE_2_COMPUTE_SHADER_BIT_KHR : 0L;
    private static final long COMPUTE_EXTRA_ACCESS = IRIS_LOADED
            ? (KHRSynchronization2.VK_ACCESS_2_SHADER_READ_BIT_KHR
                    | KHRSynchronization2.VK_ACCESS_2_SHADER_WRITE_BIT_KHR)
            : 0L;

    public static final long BUFFER_DST_STAGE =
            KHRSynchronization2.VK_PIPELINE_STAGE_2_DRAW_INDIRECT_BIT_KHR
                    | KHRSynchronization2.VK_PIPELINE_STAGE_2_INDEX_INPUT_BIT_KHR
                    | KHRSynchronization2.VK_PIPELINE_STAGE_2_VERTEX_ATTRIBUTE_INPUT_BIT_KHR
                    | KHRSynchronization2.VK_PIPELINE_STAGE_2_VERTEX_SHADER_BIT_KHR
                    | KHRSynchronization2.VK_PIPELINE_STAGE_2_FRAGMENT_SHADER_BIT_KHR
                    | KHRSynchronization2.VK_PIPELINE_STAGE_2_TRANSFER_BIT_KHR
                    | COMPUTE_EXTRA_STAGE;

    public static final long BUFFER_DST_ACCESS =
            KHRSynchronization2.VK_ACCESS_2_INDIRECT_COMMAND_READ_BIT_KHR
                    | KHRSynchronization2.VK_ACCESS_2_INDEX_READ_BIT_KHR
                    | KHRSynchronization2.VK_ACCESS_2_VERTEX_ATTRIBUTE_READ_BIT_KHR
                    | KHRSynchronization2.VK_ACCESS_2_UNIFORM_READ_BIT_KHR
                    | KHRSynchronization2.VK_ACCESS_2_SHADER_READ_BIT_KHR
                    | KHRSynchronization2.VK_ACCESS_2_TRANSFER_READ_BIT_KHR
                    | KHRSynchronization2.VK_ACCESS_2_TRANSFER_WRITE_BIT_KHR
                    | COMPUTE_EXTRA_ACCESS;

    public static final long TEXTURE_DST_STAGE =
            KHRSynchronization2.VK_PIPELINE_STAGE_2_VERTEX_SHADER_BIT_KHR
                    | KHRSynchronization2.VK_PIPELINE_STAGE_2_FRAGMENT_SHADER_BIT_KHR
                    | KHRSynchronization2.VK_PIPELINE_STAGE_2_EARLY_FRAGMENT_TESTS_BIT_KHR
                    | KHRSynchronization2.VK_PIPELINE_STAGE_2_LATE_FRAGMENT_TESTS_BIT_KHR
                    | KHRSynchronization2.VK_PIPELINE_STAGE_2_COLOR_ATTACHMENT_OUTPUT_BIT_KHR
                    | KHRSynchronization2.VK_PIPELINE_STAGE_2_TRANSFER_BIT_KHR
                    | COMPUTE_EXTRA_STAGE;

    public static final long TEXTURE_DST_ACCESS =
            KHRSynchronization2.VK_ACCESS_2_SHADER_SAMPLED_READ_BIT_KHR
                    | KHRSynchronization2.VK_ACCESS_2_INPUT_ATTACHMENT_READ_BIT_KHR
                    | KHRSynchronization2.VK_ACCESS_2_COLOR_ATTACHMENT_READ_BIT_KHR
                    | KHRSynchronization2.VK_ACCESS_2_COLOR_ATTACHMENT_WRITE_BIT_KHR
                    | KHRSynchronization2.VK_ACCESS_2_DEPTH_STENCIL_ATTACHMENT_READ_BIT_KHR
                    | KHRSynchronization2.VK_ACCESS_2_DEPTH_STENCIL_ATTACHMENT_WRITE_BIT_KHR
                    | KHRSynchronization2.VK_ACCESS_2_TRANSFER_READ_BIT_KHR
                    | KHRSynchronization2.VK_ACCESS_2_TRANSFER_WRITE_BIT_KHR
                    | COMPUTE_EXTRA_ACCESS;

    public static final long RENDER_PASS_DST_STAGE =
            BUFFER_DST_STAGE | TEXTURE_DST_STAGE;

    public static final long RENDER_PASS_DST_ACCESS =
            BUFFER_DST_ACCESS | TEXTURE_DST_ACCESS;

    public static final long READBACK_DST_STAGE =
            KHRSynchronization2.VK_PIPELINE_STAGE_2_HOST_BIT_KHR
                    | KHRSynchronization2.VK_PIPELINE_STAGE_2_TRANSFER_BIT_KHR
                    | KHRSynchronization2.VK_PIPELINE_STAGE_2_EARLY_FRAGMENT_TESTS_BIT_KHR
                    | KHRSynchronization2.VK_PIPELINE_STAGE_2_LATE_FRAGMENT_TESTS_BIT_KHR
                    | KHRSynchronization2.VK_PIPELINE_STAGE_2_COLOR_ATTACHMENT_OUTPUT_BIT_KHR;

    public static final long READBACK_DST_ACCESS =
            KHRSynchronization2.VK_ACCESS_2_HOST_READ_BIT_KHR
                    | KHRSynchronization2.VK_ACCESS_2_TRANSFER_READ_BIT_KHR
                    | KHRSynchronization2.VK_ACCESS_2_TRANSFER_WRITE_BIT_KHR
                    | KHRSynchronization2.VK_ACCESS_2_COLOR_ATTACHMENT_WRITE_BIT_KHR
                    | KHRSynchronization2.VK_ACCESS_2_DEPTH_STENCIL_ATTACHMENT_WRITE_BIT_KHR;

    private static boolean detectIrisLoaded() {
        try {
            return IjwfpsConfig.IRIS_LOADED;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private IjwfpsVulkanBarriers() {}
}
