package com.ijwfps.core.vulkan;

import it.unimi.dsi.fastutil.HashCommon;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import java.nio.LongBuffer;
import java.util.function.LongConsumer;
import org.lwjgl.vulkan.VkFramebufferCreateInfo;

/**
 * Render-thread open-addressed {@code VkFramebuffer} cache keyed by render pass, attachment image views,
 * dimensions, and layers. Zero heap allocation occurs on cache hits; entries are automatically evicted
 * whenever any referenced attachment {@code VkImageView} is closed or on encoder teardown.
 */
public final class FramebufferCache {
    public static final int DEFAULT_MAX_ENTRIES = 512;

    private static final class Entry {
        final long renderPass;
        final int width;
        final int height;
        final int layers;
        final int hash;
        final long[] attachments;
        final long vkFramebuffer;
        boolean alive = true;
        long stamp;

        Entry(
                long renderPass,
                int width,
                int height,
                int layers,
                int hash,
                long[] attachments,
                long vkFramebuffer,
                long stamp) {
            this.renderPass = renderPass;
            this.width = width;
            this.height = height;
            this.layers = layers;
            this.hash = hash;
            this.attachments = attachments;
            this.vkFramebuffer = vkFramebuffer;
            this.stamp = stamp;
        }

        boolean matches(long renderPass, int width, int height, int layers, int hash, LongBuffer attBuf, int count) {
            if (!this.alive
                    || this.hash != hash
                    || this.renderPass != renderPass
                    || this.width != width
                    || this.height != height
                    || this.layers != layers
                    || this.attachments.length != count) {
                return false;
            }
            int base = attBuf.position();
            for (int i = 0; i < count; i++) {
                if (this.attachments[i] != attBuf.get(base + i)) {
                    return false;
                }
            }
            return true;
        }

        boolean matchesArray(long renderPass, int width, int height, int layers, int hash, long[] attArr, int count) {
            if (!this.alive
                    || this.hash != hash
                    || this.renderPass != renderPass
                    || this.width != width
                    || this.height != height
                    || this.layers != layers
                    || this.attachments.length != count) {
                return false;
            }
            for (int i = 0; i < count; i++) {
                if (this.attachments[i] != attArr[i]) {
                    return false;
                }
            }
            return true;
        }
    }

    private Entry[] table;
    private int mask;
    private int size;
    private int resizeThreshold;
    private long useCounter;
    private long seenInvalidationSeq;
    private final int maxEntries;
    private final Long2ObjectOpenHashMap<ObjectArrayList<Entry>> byView = new Long2ObjectOpenHashMap<>(64);
    private final LongConsumer deferredDestroyer;
    private final LongConsumer immediateDestroyer;

    public FramebufferCache(LongConsumer deferredDestroyer, LongConsumer immediateDestroyer) {
        this(DEFAULT_MAX_ENTRIES, deferredDestroyer, immediateDestroyer);
    }

    public FramebufferCache(int maxEntries, LongConsumer deferredDestroyer, LongConsumer immediateDestroyer) {
        this.maxEntries = Math.max(16, maxEntries);
        this.deferredDestroyer = deferredDestroyer;
        this.immediateDestroyer = immediateDestroyer;
        this.seenInvalidationSeq = FramebufferInvalidationBus.INSTANCE.currentSequence();
        int cap = 128;
        this.table = new Entry[cap];
        this.mask = cap - 1;
        this.resizeThreshold = (cap * 3) >>> 2;
    }

    /**
     * Replays any newly closed {@code VkImageView} handles published across any encoder/thread.
     * Single volatile load in the common case when no view has closed.
     */
    public void syncInvalidations() {
        FramebufferInvalidationBus bus = FramebufferInvalidationBus.INSTANCE;
        long seq = bus.currentSequence();
        if (seq != this.seenInvalidationSeq) {
            this.seenInvalidationSeq = bus.drainInto(this.seenInvalidationSeq, this);
        }
    }

    public static int computeHash(
            long renderPass, int width, int height, int layers, LongBuffer attachments, int count) {
        long h = HashCommon.mix(renderPass);
        h = HashCommon.mix(h ^ (((long) width << 32) | (height & 0xFFFFFFFFL)));
        h = HashCommon.mix(h ^ (((long) layers << 16) ^ count));
        int base = attachments != null ? attachments.position() : 0;
        for (int i = 0; i < count; i++) {
            h = HashCommon.mix(h ^ attachments.get(base + i));
        }
        return (int) (h ^ (h >>> 32));
    }

    public static int computeHash(long renderPass, int width, int height, int layers, long[] attachments, int count) {
        long h = HashCommon.mix(renderPass);
        h = HashCommon.mix(h ^ (((long) width << 32) | (height & 0xFFFFFFFFL)));
        h = HashCommon.mix(h ^ (((long) layers << 16) ^ count));
        for (int i = 0; i < count; i++) {
            h = HashCommon.mix(h ^ attachments[i]);
        }
        return (int) (h ^ (h >>> 32));
    }

    public long find(VkFramebufferCreateInfo info) {
        int count = info.attachmentCount();
        LongBuffer attBuf = info.pAttachments();
        if (count > 0 && attBuf == null) {
            return 0L;
        }
        return find(info.renderPass(), info.width(), info.height(), info.layers(), attBuf, count);
    }

    public long find(long renderPass, int width, int height, int layers, LongBuffer attachments, int count) {
        int hash = computeHash(renderPass, width, height, layers, attachments, count);
        int idx = hash & this.mask;
        while (true) {
            Entry e = this.table[idx];
            if (e == null) {
                return 0L;
            }
            if (e.matches(renderPass, width, height, layers, hash, attachments, count)) {
                e.stamp = ++this.useCounter;
                return e.vkFramebuffer;
            }
            idx = (idx + 1) & this.mask;
        }
    }

    public long findArray(long renderPass, int width, int height, int layers, long[] attachments, int count) {
        int hash = computeHash(renderPass, width, height, layers, attachments, count);
        int idx = hash & this.mask;
        while (true) {
            Entry e = this.table[idx];
            if (e == null) {
                return 0L;
            }
            if (e.matchesArray(renderPass, width, height, layers, hash, attachments, count)) {
                e.stamp = ++this.useCounter;
                return e.vkFramebuffer;
            }
            idx = (idx + 1) & this.mask;
        }
    }

    public void insert(VkFramebufferCreateInfo info, long vkFramebuffer) {
        if (vkFramebuffer == 0L) {
            return;
        }
        int count = info.attachmentCount();
        LongBuffer attBuf = info.pAttachments();
        long[] atts = new long[count];
        if (count > 0 && attBuf != null) {
            int base = attBuf.position();
            for (int i = 0; i < count; i++) {
                atts[i] = attBuf.get(base + i);
            }
        }
        insertRaw(info.renderPass(), info.width(), info.height(), info.layers(), atts, vkFramebuffer);
    }

    public void insertRaw(long renderPass, int width, int height, int layers, long[] attachments, long vkFramebuffer) {
        if (vkFramebuffer == 0L) {
            return;
        }
        if (this.size >= this.maxEntries) {
            evictOldest();
        }
        int hash = computeHash(renderPass, width, height, layers, attachments, attachments.length);
        int idx = hash & this.mask;
        while (this.table[idx] != null) {
            Entry existing = this.table[idx];
            if (existing.matchesArray(renderPass, width, height, layers, hash, attachments, attachments.length)) {
                if (existing.vkFramebuffer != vkFramebuffer) {
                    removeEntryFromMapOnly(idx);
                    existing.alive = false;
                    unregisterFromViews(existing);
                    this.deferredDestroyer.accept(existing.vkFramebuffer);
                    break;
                }
                return;
            }
            idx = (idx + 1) & this.mask;
        }
        Entry entry = new Entry(renderPass, width, height, layers, hash, attachments, vkFramebuffer, ++this.useCounter);
        insertEntryIntoTable(entry);
        for (long view : attachments) {
            if (view != 0L) {
                ObjectArrayList<Entry> list = this.byView.get(view);
                if (list == null) {
                    list = new ObjectArrayList<>(4);
                    this.byView.put(view, list);
                }
                list.add(entry);
            }
        }
    }

    /**
     * Evicts and schedules destruction for every cached framebuffer referencing {@code vkImageView}.
     */
    public void invalidateView(long vkImageView) {
        if (vkImageView == 0L) {
            return;
        }
        ObjectArrayList<Entry> list = this.byView.remove(vkImageView);
        if (list == null || list.isEmpty()) {
            return;
        }
        for (int i = 0, n = list.size(); i < n; i++) {
            Entry e = list.get(i);
            if (!e.alive) {
                continue;
            }
            e.alive = false;
            removeSpecificEntry(e);
            unregisterFromViewsExcept(e, vkImageView);
            this.deferredDestroyer.accept(e.vkFramebuffer);
        }
    }

    public void clearDeferred() {
        for (int i = 0; i < this.table.length; i++) {
            Entry e = this.table[i];
            if (e != null) {
                this.table[i] = null;
                if (e.alive) {
                    e.alive = false;
                    this.deferredDestroyer.accept(e.vkFramebuffer);
                }
            }
        }
        this.size = 0;
        this.byView.clear();
    }

    public void destroyAllImmediate() {
        for (int i = 0; i < this.table.length; i++) {
            Entry e = this.table[i];
            if (e != null) {
                this.table[i] = null;
                if (e.alive) {
                    e.alive = false;
                    this.immediateDestroyer.accept(e.vkFramebuffer);
                }
            }
        }
        this.size = 0;
        this.byView.clear();
    }

    public int size() {
        return this.size;
    }

    private void insertEntryIntoTable(Entry entry) {
        if (this.size + 1 >= this.resizeThreshold) {
            rehash(this.table.length << 1);
        }
        int idx = entry.hash & this.mask;
        while (this.table[idx] != null) {
            idx = (idx + 1) & this.mask;
        }
        this.table[idx] = entry;
        this.size++;
    }

    private void rehash(int newCap) {
        Entry[] old = this.table;
        this.table = new Entry[newCap];
        this.mask = newCap - 1;
        this.resizeThreshold = (newCap * 3) >>> 2;
        int oldSize = 0;
        for (Entry e : old) {
            if (e != null && e.alive) {
                int idx = e.hash & this.mask;
                while (this.table[idx] != null) {
                    idx = (idx + 1) & this.mask;
                }
                this.table[idx] = e;
                oldSize++;
            }
        }
        this.size = oldSize;
    }

    private void removeSpecificEntry(Entry target) {
        int idx = target.hash & this.mask;
        while (true) {
            Entry e = this.table[idx];
            if (e == null) {
                return;
            }
            if (e == target) {
                removeEntryFromMapOnly(idx);
                return;
            }
            idx = (idx + 1) & this.mask;
        }
    }

    private void removeEntryFromMapOnly(int removeIdx) {
        this.table[removeIdx] = null;
        this.size--;
        int cur = (removeIdx + 1) & this.mask;
        while (true) {
            Entry displaced = this.table[cur];
            if (displaced == null) {
                return;
            }
            this.table[cur] = null;
            int slot = displaced.hash & this.mask;
            while (this.table[slot] != null) {
                slot = (slot + 1) & this.mask;
            }
            this.table[slot] = displaced;
            cur = (cur + 1) & this.mask;
        }
    }

    private void evictOldest() {
        Entry oldest = null;
        int oldestIdx = -1;
        for (int i = 0; i < this.table.length; i++) {
            Entry e = this.table[i];
            if (e != null && e.alive && (oldest == null || e.stamp < oldest.stamp)) {
                oldest = e;
                oldestIdx = i;
            }
        }
        if (oldest != null) {
            oldest.alive = false;
            removeEntryFromMapOnly(oldestIdx);
            unregisterFromViews(oldest);
            this.deferredDestroyer.accept(oldest.vkFramebuffer);
        }
    }

    private void unregisterFromViews(Entry entry) {
        unregisterFromViewsExcept(entry, 0L);
    }

    private void unregisterFromViewsExcept(Entry entry, long alreadyRemovedView) {
        for (long view : entry.attachments) {
            if (view == 0L || view == alreadyRemovedView) {
                continue;
            }
            ObjectArrayList<Entry> list = this.byView.get(view);
            if (list != null) {
                for (int i = list.size() - 1; i >= 0; i--) {
                    if (list.get(i) == entry) {
                        int last = list.size() - 1;
                        if (i != last) {
                            list.set(i, list.get(last));
                        }
                        list.remove(last);
                    }
                }
                if (list.isEmpty()) {
                    this.byView.remove(view);
                }
            }
        }
    }
}
