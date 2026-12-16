package com.ijwfps.core.vulkan;

import com.mojang.renderpearl.backend.api.CommandEncoderBackend;

/**
 * Internal accessor exposing the wrapped backend encoder inside {@code FrontendCommandEncoder}.
 */
public interface FrontendEncoderAccess {
    CommandEncoderBackend ijwfps$backend();

    boolean ijwfps$isInRenderPass();
}
