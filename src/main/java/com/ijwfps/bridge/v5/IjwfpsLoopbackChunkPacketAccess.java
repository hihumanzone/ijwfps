package com.ijwfps.bridge.v5;

import com.ijwfps.engine.net.SingleplayerChunkLoopback;
import org.jspecify.annotations.Nullable;

/**
 * Layer-2 bridge on {@code ClientboundLevelChunkPacketData} carrying an immutable server-thread
 * section snapshot for zero-wire singleplayer loopback ({@code V5-RFC-012}).
 */
public interface IjwfpsLoopbackChunkPacketAccess {
    SingleplayerChunkLoopback.SectionSnapshot @Nullable [] ijwfps$getLoopbackSections();

    void ijwfps$setLoopbackSections(SingleplayerChunkLoopback.SectionSnapshot @Nullable [] sections);
}
