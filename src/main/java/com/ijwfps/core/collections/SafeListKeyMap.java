package com.ijwfps.core.collections;

import it.unimi.dsi.fastutil.objects.Object2ObjectFunction;
import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/**
 * FastUtil open-hash map that snapshots mutable {@link List} keys on insertion only, keeping
 * cache-hit lookups zero-allocation while preventing key aliasing when pooled
 * {@code TrackingItemStackRenderState} lists are cleared at end-of-frame.
 */
public final class SafeListKeyMap<V> extends Object2ObjectOpenHashMap<Object, V> {
    private static final long serialVersionUID = 1L;

    public static Object snapshotKeyIfList(Object key) {
        return (key instanceof List<?> list) ? new ArrayList<>(list) : key;
    }

    @Override
    public V put(Object key, V value) {
        if (!this.containsKey(key)) {
            return super.put(snapshotKeyIfList(key), value);
        }
        return super.put(key, value);
    }

    @Override
    public V putIfAbsent(Object key, V value) {
        V existing = this.get(key);
        if (existing != null) {
            return existing;
        }
        return super.putIfAbsent(snapshotKeyIfList(key), value);
    }

    @Override
    public V computeIfAbsent(Object key, Function<? super Object, ? extends V> mappingFunction) {
        V existing = this.get(key);
        if (existing != null) {
            return existing;
        }
        Object safeKey = snapshotKeyIfList(key);
        V created = mappingFunction.apply(safeKey);
        if (created != null) {
            super.put(safeKey, created);
        }
        return created;
    }

    @Override
    public V computeIfAbsent(Object key, Object2ObjectFunction<? super Object, ? extends V> mappingFunction) {
        V existing = this.get(key);
        if (existing != null) {
            return existing;
        }
        Object safeKey = snapshotKeyIfList(key);
        if (!mappingFunction.containsKey(safeKey)) {
            return this.defaultReturnValue();
        }
        V created = mappingFunction.get(safeKey);
        super.put(safeKey, created);
        return created;
    }
}
