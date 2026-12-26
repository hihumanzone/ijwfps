package com.ijwfps;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ijwfps.core.collections.IjwfpsSmallTagMap;
import java.util.Collection;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import org.junit.jupiter.api.Test;

final class CompoundTagSmallMapParityTest {
    @Test
    void matchesHashMapSemanticsAcrossPromotionAndCopies() {
        int[] counts = {0, 1, 2, 4, 5, 16, 64};
        for (int count : counts) {
            IjwfpsSmallTagMap small = new IjwfpsSmallTagMap();
            HashMap<String, Tag> ref = new HashMap<>();

            for (int i = 0; i < count; i++) {
                String key = "key_" + i;
                Tag val = IntTag.valueOf(i * 31);
                assertEquals(ref.put(key, val), small.put(key, val));
            }
            assertEquals(ref.size(), small.size());
            assertEquals(ref.isEmpty(), small.isEmpty());
            assertEquals(ref, small);
            assertEquals(small, ref);
            assertEquals(ref.hashCode(), small.hashCode());

            if (count > 0) {
                assertEquals(
                        ref.put("key_0", StringTag.valueOf("updated")),
                        small.put("key_0", StringTag.valueOf("updated")));
                assertEquals(ref.get("key_0"), small.get("key_0"));
                assertTrue(small.containsKey("key_0"));
                assertTrue(small.containsValue(StringTag.valueOf("updated")));
            }
            assertNull(small.get("missing"));

            Map<String, Tag> shallow = IjwfpsSmallTagMap.shallowCopy(small);
            Map<String, Tag> deep = IjwfpsSmallTagMap.deepCopyTags(small);
            assertEquals(ref, shallow);
            assertEquals(ref, deep);

            Map<String, Tag> collected = new HashMap<>();
            small.forEach(collected::put);
            assertEquals(ref, collected);

            Iterator<Map.Entry<String, Tag>> it = small.entrySet().iterator();
            while (it.hasNext()) {
                Map.Entry<String, Tag> e = it.next();
                if ("key_0".equals(e.getKey())) {
                    it.remove();
                    ref.remove("key_0");
                }
            }
            assertEquals(ref, small);
        }

        IjwfpsSmallTagMap cleared = new IjwfpsSmallTagMap();
        cleared.put("a", IntTag.valueOf(1));
        cleared.put("b", IntTag.valueOf(2));
        cleared.clear();
        assertTrue(cleared.isEmpty());
        assertFalse(cleared.containsKey("a"));
    }

    @Test
    void promotedMapShrunkBelowThresholdShallowCopiesWithoutNpeAndViewsTrackPromotion() {
        IjwfpsSmallTagMap map = new IjwfpsSmallTagMap();
        Set<String> keysBefore = map.keySet();
        Collection<Tag> valuesBefore = map.values();
        Set<Map.Entry<String, Tag>> entriesBefore = map.entrySet();

        for (int i = 0; i < 8; i++) {
            map.put("k" + i, IntTag.valueOf(i));
        }
        // Views acquired before promotion must delegate to promoted backing map
        assertEquals(8, keysBefore.size());
        assertEquals(8, valuesBefore.size());
        assertEquals(8, entriesBefore.size());
        assertTrue(keysBefore.contains("k7"));

        // Shrink promoted map down to 2 entries and verify shallowCopy succeeds cleanly
        for (int i = 2; i < 8; i++) {
            map.remove("k" + i);
        }
        assertEquals(2, map.size());
        Map<String, Tag> copy = IjwfpsSmallTagMap.shallowCopy(map);
        assertEquals(2, copy.size());
        assertEquals(IntTag.valueOf(0), copy.get("k0"));
        assertEquals(IntTag.valueOf(1), copy.get("k1"));
    }

    @Test
    void rejectsNullsInPutAllAndHandlesNonStringMapEqualsSafely() {
        IjwfpsSmallTagMap map = new IjwfpsSmallTagMap();
        map.put("a", IntTag.valueOf(1));

        HashMap<String, Tag> withNullVal = new HashMap<>();
        withNullVal.put("b", null);
        assertThrows(NullPointerException.class, () -> map.putAll(withNullVal));

        HashMap<Object, Object> foreign = new HashMap<>();
        foreign.put(123, "not-a-tag");
        assertFalse(map.equals(foreign));
    }

    @Test
    void deepCopyIsolatesNestedCompoundTags() {
        CompoundTag nested = new CompoundTag();
        nested.putInt("x", 42);
        IjwfpsSmallTagMap root = new IjwfpsSmallTagMap();
        root.put("nested", nested);

        Map<String, Tag> deep = IjwfpsSmallTagMap.deepCopyTags(root);
        nested.putInt("x", 999);
        assertEquals(42, ((CompoundTag) deep.get("nested")).getIntOr("x", -1));
    }
}
