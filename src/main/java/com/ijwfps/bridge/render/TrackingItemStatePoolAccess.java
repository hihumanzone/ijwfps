package com.ijwfps.bridge.render;

/**
 * Exposes full reset (including {@code modelIdentityElements}) on pooled
 * {@code TrackingItemStackRenderState} instances.
 */
public interface TrackingItemStatePoolAccess {
    void ijwfps$resetPooled();
}
