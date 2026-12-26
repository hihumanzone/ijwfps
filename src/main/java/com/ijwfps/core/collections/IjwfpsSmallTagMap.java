package com.ijwfps.core.collections;

import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import java.util.AbstractCollection;
import java.util.AbstractSet;
import java.util.Arrays;
import java.util.Collection;
import java.util.Iterator;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.Set;
import java.util.function.BiConsumer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;

/**
 * Lazy inline small-map implementation replacing eager 32-slot FastUtil hash arrays inside
 * Lithium-patched {@link CompoundTag} instances. Stores 0 bytes of arrays when empty, compact
 * parallel arrays for up to 4 entries, and promotes transparently to {@link Object2ObjectOpenHashMap}
 * when a 5th distinct key is inserted.
 */
public final class IjwfpsSmallTagMap implements Map<String, Tag> {
    private static final int INLINE_CAPACITY = 4;

    private String[] keys;
    private Tag[] values;
    private int size;
    private Object2ObjectOpenHashMap<String, Tag> promoted;

    public IjwfpsSmallTagMap() {}

    private IjwfpsSmallTagMap(int initialCapacity) {
        if (initialCapacity > INLINE_CAPACITY) {
            this.promoted = new Object2ObjectOpenHashMap<>(initialCapacity, 0.75F);
        } else if (initialCapacity > 0) {
            this.keys = new String[INLINE_CAPACITY];
            this.values = new Tag[INLINE_CAPACITY];
        }
    }

    public static Map<String, Tag> shallowCopy(Map<String, Tag> source) {
        if (source == null || source.isEmpty()) {
            return new IjwfpsSmallTagMap();
        }
        int sz = source.size();
        if (source instanceof IjwfpsSmallTagMap small) {
            if (small.promoted != null) {
                if (sz <= INLINE_CAPACITY) {
                    IjwfpsSmallTagMap copy = new IjwfpsSmallTagMap(sz);
                    int i = 0;
                    for (Entry<String, Tag> e : small.promoted.entrySet()) {
                        copy.keys[i] = e.getKey();
                        copy.values[i] = e.getValue();
                        i++;
                    }
                    copy.size = i;
                    return copy;
                }
                return new Object2ObjectOpenHashMap<>(small.promoted);
            }
            IjwfpsSmallTagMap copy = new IjwfpsSmallTagMap(sz);
            if (sz > 0) {
                System.arraycopy(small.keys, 0, copy.keys, 0, sz);
                System.arraycopy(small.values, 0, copy.values, 0, sz);
                copy.size = sz;
            }
            return copy;
        }
        if (sz <= INLINE_CAPACITY) {
            IjwfpsSmallTagMap copy = new IjwfpsSmallTagMap(sz);
            for (Entry<String, Tag> e : source.entrySet()) {
                copy.put(e.getKey(), e.getValue());
            }
            return copy;
        }
        return new Object2ObjectOpenHashMap<>(source);
    }

    public static Map<String, Tag> deepCopyTags(Map<String, Tag> source) {
        if (source == null || source.isEmpty()) {
            return new IjwfpsSmallTagMap();
        }
        int sz = source.size();
        if (source instanceof IjwfpsSmallTagMap small) {
            if (small.promoted != null) {
                if (sz <= INLINE_CAPACITY) {
                    IjwfpsSmallTagMap copy = new IjwfpsSmallTagMap(sz);
                    int i = 0;
                    for (Entry<String, Tag> e : small.promoted.entrySet()) {
                        copy.keys[i] = e.getKey();
                        copy.values[i] = e.getValue().copy();
                        i++;
                    }
                    copy.size = i;
                    return copy;
                }
                Object2ObjectOpenHashMap<String, Tag> copy = new Object2ObjectOpenHashMap<>(sz, 0.75F);
                small.promoted.forEach((k, v) -> copy.put(k, v.copy()));
                return copy;
            }
            IjwfpsSmallTagMap copy = new IjwfpsSmallTagMap(sz);
            for (int i = 0; i < sz; i++) {
                copy.keys[i] = small.keys[i];
                copy.values[i] = small.values[i].copy();
            }
            copy.size = sz;
            return copy;
        }
        if (sz <= INLINE_CAPACITY) {
            IjwfpsSmallTagMap copy = new IjwfpsSmallTagMap(sz);
            int i = 0;
            for (Entry<String, Tag> e : source.entrySet()) {
                copy.keys[i] = e.getKey();
                copy.values[i] = e.getValue().copy();
                i++;
            }
            copy.size = i;
            return copy;
        }
        Object2ObjectOpenHashMap<String, Tag> copy = new Object2ObjectOpenHashMap<>(sz, 0.75F);
        source.forEach((k, v) -> copy.put(k, v.copy()));
        return copy;
    }

    private int indexOfKey(Object key) {
        if (key == null || this.keys == null) {
            return -1;
        }
        String[] ks = this.keys;
        int n = this.size;
        for (int i = 0; i < n; i++) {
            String k = ks[i];
            if (k == key || k.equals(key)) {
                return i;
            }
        }
        return -1;
    }

    @Override
    public int size() {
        return this.promoted != null ? this.promoted.size() : this.size;
    }

    @Override
    public boolean isEmpty() {
        return this.promoted != null ? this.promoted.isEmpty() : this.size == 0;
    }

    @Override
    public boolean containsKey(Object key) {
        if (this.promoted != null) {
            return this.promoted.containsKey(key);
        }
        return this.indexOfKey(key) >= 0;
    }

    @Override
    public boolean containsValue(Object value) {
        if (this.promoted != null) {
            return this.promoted.containsValue(value);
        }
        if (value == null || this.values == null) {
            return false;
        }
        Tag[] vs = this.values;
        int n = this.size;
        for (int i = 0; i < n; i++) {
            if (value.equals(vs[i])) {
                return true;
            }
        }
        return false;
    }

    @Override
    public Tag get(Object key) {
        if (this.promoted != null) {
            return this.promoted.get(key);
        }
        int idx = this.indexOfKey(key);
        return idx >= 0 ? this.values[idx] : null;
    }

    @Override
    public Tag put(String key, Tag value) {
        Objects.requireNonNull(key, "CompoundTag key cannot be null");
        Objects.requireNonNull(value, "CompoundTag value cannot be null");
        if (this.promoted != null) {
            return this.promoted.put(key, value);
        }
        int idx = this.indexOfKey(key);
        if (idx >= 0) {
            Tag prev = this.values[idx];
            this.values[idx] = value;
            return prev;
        }
        if (this.size < INLINE_CAPACITY) {
            if (this.keys == null) {
                this.keys = new String[INLINE_CAPACITY];
                this.values = new Tag[INLINE_CAPACITY];
            }
            int pos = this.size++;
            this.keys[pos] = key;
            this.values[pos] = value;
            return null;
        }
        this.promoteAndPut(key, value);
        return null;
    }

    private void promoteAndPut(String extraKey, Tag extraValue) {
        Object2ObjectOpenHashMap<String, Tag> map = new Object2ObjectOpenHashMap<>(8, 0.75F);
        for (int i = 0; i < this.size; i++) {
            map.put(this.keys[i], this.values[i]);
        }
        map.put(extraKey, extraValue);
        this.keys = null;
        this.values = null;
        this.size = 0;
        this.promoted = map;
    }

    @Override
    public Tag remove(Object key) {
        if (this.promoted != null) {
            return this.promoted.remove(key);
        }
        int idx = this.indexOfKey(key);
        if (idx < 0) {
            return null;
        }
        Tag removed = this.values[idx];
        this.removeAt(idx);
        return removed;
    }

    @Override
    public void putAll(Map<? extends String, ? extends Tag> m) {
        if (m.isEmpty()) {
            return;
        }
        for (Entry<? extends String, ? extends Tag> entry : m.entrySet()) {
            this.put(entry.getKey(), entry.getValue());
        }
    }

    @Override
    public void clear() {
        if (this.promoted != null) {
            this.promoted.clear();
            return;
        }
        if (this.keys != null) {
            Arrays.fill(this.keys, 0, this.size, null);
            Arrays.fill(this.values, 0, this.size, null);
        }
        this.size = 0;
    }

    @Override
    public void forEach(BiConsumer<? super String, ? super Tag> action) {
        Objects.requireNonNull(action);
        if (this.promoted != null) {
            this.promoted.forEach(action);
            return;
        }
        int n = this.size;
        String[] ks = this.keys;
        Tag[] vs = this.values;
        for (int i = 0; i < n; i++) {
            action.accept(ks[i], vs[i]);
        }
    }

    @Override
    public Set<String> keySet() {
        if (this.promoted != null) {
            return this.promoted.keySet();
        }
        return new AbstractSet<>() {
            @Override
            public Iterator<String> iterator() {
                return IjwfpsSmallTagMap.this.promoted != null
                        ? IjwfpsSmallTagMap.this.promoted.keySet().iterator()
                        : new KeyIterator();
            }

            @Override
            public int size() {
                return IjwfpsSmallTagMap.this.size();
            }

            @Override
            public boolean contains(Object k) {
                return IjwfpsSmallTagMap.this.containsKey(k);
            }

            @Override
            public boolean remove(Object k) {
                return IjwfpsSmallTagMap.this.remove(k) != null;
            }

            @Override
            public void clear() {
                IjwfpsSmallTagMap.this.clear();
            }
        };
    }

    @Override
    public Collection<Tag> values() {
        if (this.promoted != null) {
            return this.promoted.values();
        }
        return new AbstractCollection<>() {
            @Override
            public Iterator<Tag> iterator() {
                return IjwfpsSmallTagMap.this.promoted != null
                        ? IjwfpsSmallTagMap.this.promoted.values().iterator()
                        : new ValueIterator();
            }

            @Override
            public int size() {
                return IjwfpsSmallTagMap.this.size();
            }

            @Override
            public boolean contains(Object v) {
                return IjwfpsSmallTagMap.this.containsValue(v);
            }

            @Override
            public void clear() {
                IjwfpsSmallTagMap.this.clear();
            }
        };
    }

    @Override
    public Set<Entry<String, Tag>> entrySet() {
        if (this.promoted != null) {
            return this.promoted.entrySet();
        }
        return new AbstractSet<>() {
            @Override
            public Iterator<Entry<String, Tag>> iterator() {
                return IjwfpsSmallTagMap.this.promoted != null
                        ? IjwfpsSmallTagMap.this.promoted.entrySet().iterator()
                        : new EntryIterator();
            }

            @Override
            public int size() {
                return IjwfpsSmallTagMap.this.size();
            }

            @Override
            public boolean contains(Object o) {
                if (IjwfpsSmallTagMap.this.promoted != null) {
                    return IjwfpsSmallTagMap.this.promoted.entrySet().contains(o);
                }
                if (!(o instanceof Entry<?, ?> entry)) {
                    return false;
                }
                int idx = IjwfpsSmallTagMap.this.indexOfKey(entry.getKey());
                return idx >= 0 && Objects.equals(IjwfpsSmallTagMap.this.values[idx], entry.getValue());
            }

            @Override
            public boolean remove(Object o) {
                if (IjwfpsSmallTagMap.this.promoted != null) {
                    return IjwfpsSmallTagMap.this.promoted.entrySet().remove(o);
                }
                if (!(o instanceof Entry<?, ?> entry)) {
                    return false;
                }
                int idx = IjwfpsSmallTagMap.this.indexOfKey(entry.getKey());
                if (idx >= 0 && Objects.equals(IjwfpsSmallTagMap.this.values[idx], entry.getValue())) {
                    IjwfpsSmallTagMap.this.removeAt(idx);
                    return true;
                }
                return false;
            }

            @Override
            public void clear() {
                IjwfpsSmallTagMap.this.clear();
            }
        };
    }

    private void removeAt(int idx) {
        int last = --this.size;
        if (idx != last) {
            this.keys[idx] = this.keys[last];
            this.values[idx] = this.values[last];
        }
        this.keys[last] = null;
        this.values[last] = null;
    }

    @Override
    public boolean equals(Object o) {
        if (o == this) {
            return true;
        }
        if (!(o instanceof Map<?, ?> other)) {
            return false;
        }
        if (this.promoted != null) {
            return this.promoted.equals(other);
        }
        if (other.size() != this.size) {
            return false;
        }
        try {
            for (int i = 0; i < this.size; i++) {
                String k = this.keys[i];
                Tag v = this.values[i];
                Object ov = other.get(k);
                if (!Objects.equals(v, ov)) {
                    return false;
                }
            }
        } catch (ClassCastException | NullPointerException unused) {
            return false;
        }
        return true;
    }

    @Override
    public int hashCode() {
        if (this.promoted != null) {
            return this.promoted.hashCode();
        }
        int h = 0;
        for (int i = 0; i < this.size; i++) {
            h += this.keys[i].hashCode() ^ this.values[i].hashCode();
        }
        return h;
    }

    @Override
    public String toString() {
        if (this.promoted != null) {
            return this.promoted.toString();
        }
        if (this.size == 0) {
            return "{}";
        }
        StringBuilder sb = new StringBuilder();
        sb.append('{');
        for (int i = 0; i < this.size; i++) {
            if (i > 0) {
                sb.append(", ");
            }
            sb.append(this.keys[i]).append('=').append(this.values[i]);
        }
        return sb.append('}').toString();
    }

    private final class KeyIterator implements Iterator<String> {
        private int cursor;
        private int lastRet = -1;

        @Override
        public boolean hasNext() {
            return this.cursor < IjwfpsSmallTagMap.this.size;
        }

        @Override
        public String next() {
            if (this.cursor >= IjwfpsSmallTagMap.this.size) {
                throw new NoSuchElementException();
            }
            this.lastRet = this.cursor++;
            return IjwfpsSmallTagMap.this.keys[this.lastRet];
        }

        @Override
        public void remove() {
            if (this.lastRet < 0) {
                throw new IllegalStateException();
            }
            IjwfpsSmallTagMap.this.removeAt(this.lastRet);
            this.cursor = this.lastRet;
            this.lastRet = -1;
        }
    }

    private final class ValueIterator implements Iterator<Tag> {
        private int cursor;
        private int lastRet = -1;

        @Override
        public boolean hasNext() {
            return this.cursor < IjwfpsSmallTagMap.this.size;
        }

        @Override
        public Tag next() {
            if (this.cursor >= IjwfpsSmallTagMap.this.size) {
                throw new NoSuchElementException();
            }
            this.lastRet = this.cursor++;
            return IjwfpsSmallTagMap.this.values[this.lastRet];
        }

        @Override
        public void remove() {
            if (this.lastRet < 0) {
                throw new IllegalStateException();
            }
            IjwfpsSmallTagMap.this.removeAt(this.lastRet);
            this.cursor = this.lastRet;
            this.lastRet = -1;
        }
    }

    private final class EntryIterator implements Iterator<Entry<String, Tag>> {
        private int cursor;
        private int lastRet = -1;

        @Override
        public boolean hasNext() {
            return this.cursor < IjwfpsSmallTagMap.this.size;
        }

        @Override
        public Entry<String, Tag> next() {
            if (this.cursor >= IjwfpsSmallTagMap.this.size) {
                throw new NoSuchElementException();
            }
            this.lastRet = this.cursor++;
            final String key = IjwfpsSmallTagMap.this.keys[this.lastRet];
            return new Entry<>() {
                @Override
                public String getKey() {
                    return key;
                }

                @Override
                public Tag getValue() {
                    return IjwfpsSmallTagMap.this.get(key);
                }

                @Override
                public Tag setValue(Tag value) {
                    Objects.requireNonNull(value);
                    return IjwfpsSmallTagMap.this.put(key, value);
                }

                @Override
                public boolean equals(Object obj) {
                    return obj instanceof Entry<?, ?> e
                            && Objects.equals(key, e.getKey())
                            && Objects.equals(this.getValue(), e.getValue());
                }

                @Override
                public int hashCode() {
                    return Objects.hashCode(key) ^ Objects.hashCode(this.getValue());
                }
            };
        }

        @Override
        public void remove() {
            if (this.lastRet < 0) {
                throw new IllegalStateException();
            }
            IjwfpsSmallTagMap.this.removeAt(this.lastRet);
            this.cursor = this.lastRet;
            this.lastRet = -1;
        }
    }
}
