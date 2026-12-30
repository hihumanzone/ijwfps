package com.ijwfps.v5;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ijwfps.engine.assets.FastAtlasBuilder;
import com.ijwfps.engine.net.SingleplayerChunkLoopback;
import com.ijwfps.registry.ExternalOverrideReader;
import com.ijwfps.registry.FeatureRegistry;
import com.ijwfps.registry.FeatureResolver;
import com.ijwfps.registry.ModEnvironment;
import java.util.List;
import java.util.Map;
import java.util.Random;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.IntRange;
import net.minecraft.world.level.chunk.DataLayer;
import org.junit.jupiter.api.Test;
import org.lwjgl.system.MemoryUtil;

/**
 * S0 offline verification suite for Milestone M4 ({@code V5-RFC-011}, {@code V5-RFC-012}).
 */
final class M4EngineTests {

    @Property(tries = 100)
    void rfc011DirectAtlasBlitEdgeClampMatchesShaderReferenceBitForBit(
            @ForAll long seed,
            @ForAll @IntRange(min = 1, max = 24) int sw,
            @ForAll @IntRange(min = 1, max = 24) int sh,
            @ForAll @IntRange(min = 0, max = 8) int pad) {
        Random rng = new Random(seed);
        int dstX = rng.nextInt(12);
        int dstY = rng.nextInt(12);
        int paddedW = sw + (pad << 1);
        int paddedH = sh + (pad << 1);
        int atlasW = dstX + paddedW + rng.nextInt(8) + 1;
        int atlasH = dstY + paddedH + rng.nextInt(8) + 1;

        long srcAddr = MemoryUtil.nmemAlloc((long) sw * sh * 4L);
        long actualAtlas = MemoryUtil.nmemCalloc((long) atlasW * atlasH, 4L);
        long refAtlas = MemoryUtil.nmemCalloc((long) atlasW * atlasH, 4L);
        try {
            int[] srcPixels = new int[sw * sh];
            for (int i = 0; i < srcPixels.length; i++) {
                int px = rng.nextInt();
                srcPixels[i] = px;
                MemoryUtil.memPutInt(srcAddr + (long) i * 4L, px);
            }

            // Reference ANIMATE_SPRITE_BLIT CLAMP_TO_EDGE + NEAREST shader evaluation
            for (int dy = 0; dy < paddedH; dy++) {
                int sy = Math.clamp(dy - pad, 0, sh - 1);
                for (int dx = 0; dx < paddedW; dx++) {
                    int sx = Math.clamp(dx - pad, 0, sw - 1);
                    int px = srcPixels[sy * sw + sx];
                    long off = ((long) (dstY + dy) * atlasW + (dstX + dx)) * 4L;
                    MemoryUtil.memPutInt(refAtlas + off, px);
                }
            }

            FastAtlasBuilder.blitSpriteWithEdgeClamp(srcAddr, sw, sh, actualAtlas, atlasW, dstX, dstY, pad);

            long totalBytes = (long) atlasW * atlasH * 4L;
            for (long i = 0; i < totalBytes; i += 4L) {
                assertEquals(
                        MemoryUtil.memGetInt(refAtlas + i),
                        MemoryUtil.memGetInt(actualAtlas + i),
                        "RGBA mismatch at byte offset " + i);
            }
        } finally {
            MemoryUtil.nmemFree(srcAddr);
            MemoryUtil.nmemFree(actualAtlas);
            MemoryUtil.nmemFree(refAtlas);
        }
    }

    @Test
    void rfc011PrepackedAtlasTakeAndDiscardLifecycleIsSafe() {
        assertNull(FastAtlasBuilder.takePrepacked(null));
        FastAtlasBuilder.discardPrepacked(null);
    }

    @Test
    void rfc012LazyDataLayerByteListPreservesHomogeneousLayersAndMaterializesWireBytes() {
        DataLayer uniformSky15 = new DataLayer(15);
        byte[] customRaw = new byte[2048];
        for (int i = 0; i < customRaw.length; i++) {
            customRaw[i] = (byte) (i & 0xFF);
        }
        DataLayer mixed = new DataLayer(customRaw.clone());

        SingleplayerChunkLoopback.LazyDataLayerByteList list =
                new SingleplayerChunkLoopback.LazyDataLayerByteList(List.of(uniformSky15, mixed));
        assertEquals(2, list.size());

        // Direct loopback path must hand over exact DataLayer instances WITHOUT expanding uniformSky15!
        var iter = list.iterator();
        assertTrue(iter instanceof SingleplayerChunkLoopback.LazyLayerIterator);
        SingleplayerChunkLoopback.LazyLayerIterator lazy = (SingleplayerChunkLoopback.LazyLayerIterator) iter;
        DataLayer first = lazy.nextLayer();
        assertSame(uniformSky15, first);
        assertTrue(first.isDefinitelyHomogenous(), "Homogeneous sky=15 layer must not expand to byte[2048]!");
        assertSame(mixed, lazy.nextLayer());
        assertFalse(lazy.hasNext());

        // Lazy wire fallback via List.get(i) must produce exact 2048-byte 0xFF array!
        byte[] materializedSky = list.get(0);
        assertEquals(2048, materializedSky.length);
        for (byte b : materializedSky) {
            assertEquals((byte) 0xFF, b);
        }
        assertArrayEquals(customRaw, list.get(1));
    }

    @Test
    void m4FeaturesResolveCleanlyOnVanillaAndModdedStacks() {
        ModEnvironment vanilla = ModEnvironment.ofVersions(Map.of());
        FeatureResolver.ResolutionResult res = FeatureResolver.resolve(
                FeatureRegistry.all(), vanilla, ExternalOverrideReader.OverrideSet.EMPTY, (id, dom) -> false);
        assertTrue(res.isFeatureEnabled("boot.parallel_mipmaps_and_atlas_upload"));
        assertTrue(res.isFeatureEnabled("net.singleplayer_chunk_loopback"));
    }
}
