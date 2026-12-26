package com.ijwfps.bridge.render;

/**
 * Exposes a fast monotonic epoch counter on {@code ClientLevel} bumped whenever any client
 * block state, light section, or chunk light state mutates, allowing particles to cache
 * resolved packed light coordinates with 1:1 vanilla parity.
 */
public interface ClientLevelLightEpoch {
    long ijwfps$lightEpoch();

    void ijwfps$bumpLightEpoch();
}
