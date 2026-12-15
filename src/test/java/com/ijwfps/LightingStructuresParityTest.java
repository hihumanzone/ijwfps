package com.ijwfps;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ijwfps.core.light.DirectChunkCache;
import com.ijwfps.core.light.DirectSectionCache;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.DataLayer;
import org.junit.jupiter.api.Test;

final class LightingStructuresParityTest {
    @Test
    void directSectionCacheHandlesCollisionsInvalidationAndMaxLong() {
        DirectSectionCache cache = new DirectSectionCache();
        DataLayer d1 = new DataLayer(5);
        DataLayer d2 = new DataLayer(9);

        long k1 = SectionPos.asLong(0, 4, 0);
        long kMissing = SectionPos.asLong(1, 2, 3);
        long maxKey = Long.MAX_VALUE;

        assertFalse(cache.hit(maxKey, DirectSectionCache.slot(maxKey)));
        cache.put(k1, d1);
        cache.put(maxKey, d2);
        cache.put(kMissing, null);
        assertSame(d2, cache.get(maxKey));
        assertTrue(cache.hit(kMissing, DirectSectionCache.slot(kMissing)));
        assertNull(cache.valueAt(DirectSectionCache.slot(kMissing)));

        cache.invalidate(maxKey);
        assertFalse(cache.hit(maxKey, DirectSectionCache.slot(maxKey)));
        assertNull(cache.get(maxKey));

        cache.put(k1, d1);
        assertSame(d1, cache.get(k1));
        cache.clear();
        assertNull(cache.get(k1));
        assertFalse(cache.hit(kMissing, DirectSectionCache.slot(kMissing)));
    }

    @Test
    void directChunkCachePreservesNullMissesAndClear() {
        DirectChunkCache cache = new DirectChunkCache();
        long posA = ChunkPos.pack(10, -7);
        int slotA = DirectChunkCache.slot(10, -7);

        assertFalse(cache.hit(posA, slotA));
        cache.put(posA, slotA, null);
        assertTrue(cache.hit(posA, slotA));
        assertNull(cache.chunkAt(slotA));

        cache.clear();
        assertFalse(cache.hit(posA, slotA));
    }
}
