package com.ijwfps.core.io;

import com.ijwfps.bridge.chunk.IjwfpsPalettedContainerAccess;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.LongStream;
import net.minecraft.core.Holder;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.PalettedContainerRO;
import net.minecraft.world.level.chunk.Strategy;
import org.jspecify.annotations.Nullable;

/**
 * Direct NBT serializer for {@link PalettedContainerRO} block-state and biome sections backed by
 * an external ID-indexed read-only {@link Tag} cache (RFC-031).
 *
 * <p>Adds <strong>zero fields</strong> to {@link BlockState} (preserving FerriteCore's memory
 * layout) and derives every cached {@link Tag} lazily via {@link BlockState#CODEC} on first save,
 * guaranteeing 100% byte-for-byte parity with vanilla's NBT format (including MC 26.4
 * default-state {@link StringTag} vs non-default {@link CompoundTag} encoding and heterogeneous
 * {@link ListTag} wrapping).
 */
public final class DirectChunkSectionNbt {
    private static volatile Tag[] stateTagCache = new Tag[0];
    private static final ConcurrentHashMap<ResourceKey<Biome>, StringTag> BIOME_TAG_CACHE = new ConcurrentHashMap<>();

    private DirectChunkSectionNbt() {}

    /**
     * Returns the immutable cached NBT {@link Tag} for a registered {@link BlockState}, or
     * {@code null} if the state is unregistered or fails codec encoding (triggering vanilla codec
     * fallback).
     */
    public static @Nullable Tag getBlockStateTag(BlockState state) {
        int id = Block.BLOCK_STATE_REGISTRY.getId(state);
        if (id < 0) {
            return null;
        }
        Tag[] table = stateTagCache;
        if (id < table.length) {
            Tag cached = table[id];
            if (cached != null) {
                return cached;
            }
        }
        return computeAndCacheBlockStateTag(id, state);
    }

    private static @Nullable Tag computeAndCacheBlockStateTag(int id, BlockState state) {
        var encoded = BlockState.CODEC.encodeStart(NbtOps.INSTANCE, state);
        Tag tag = encoded.result().orElse(null);
        if (tag == null) {
            return null;
        }
        Tag[] table = stateTagCache;
        if (id >= table.length) {
            table = growCache(id);
        }
        table[id] = tag;
        return tag;
    }

    private static synchronized Tag[] growCache(int minId) {
        Tag[] current = stateTagCache;
        if (minId < current.length) {
            return current;
        }
        int newSize = Math.max(Block.BLOCK_STATE_REGISTRY.size(), minId + 1);
        Tag[] grown = new Tag[newSize];
        System.arraycopy(current, 0, grown, 0, current.length);
        stateTagCache = grown;
        return grown;
    }

    /**
     * Returns a cached {@link StringTag} for a registered {@link Holder}{@code <Biome>}, or
     * {@code null} for direct/unregistered holders (triggering vanilla codec fallback).
     */
    public static @Nullable StringTag getBiomeTag(Holder<Biome> holder) {
        Optional<ResourceKey<Biome>> keyOpt = holder.unwrapKey();
        if (keyOpt.isEmpty()) {
            return null;
        }
        ResourceKey<Biome> key = keyOpt.get();
        StringTag cached = BIOME_TAG_CACHE.get(key);
        if (cached != null) {
            return cached;
        }
        StringTag created = StringTag.valueOf(key.identifier().toString());
        StringTag prev = BIOME_TAG_CACHE.putIfAbsent(key, created);
        return prev != null ? prev : created;
    }

    /**
     * Encodes a block-state {@link PalettedContainerRO} directly into a {@link CompoundTag}
     * matching {@code PalettedContainer.codecRW(BlockState.CODEC, strategy, AIR)} byte-for-byte.
     * Returns {@code null} if any palette entry is unregistered so the caller falls back cleanly.
     */
    public static @Nullable CompoundTag encodeBlockStates(
            PalettedContainerRO<BlockState> container, Strategy<BlockState> strategy) {
        if (container instanceof IjwfpsPalettedContainerAccess<?> fast) {
            Object single = fast.ijwfps$tryGetSingleValue();
            if (single instanceof BlockState state) {
                Tag stateTag = getBlockStateTag(state);
                if (stateTag != null) {
                    ListTag paletteTag = new ListTag();
                    paletteTag.add(stateTag);
                    CompoundTag out = new CompoundTag();
                    out.put("palette", paletteTag);
                    return out;
                }
            }
        }
        PalettedContainerRO.PackedData<BlockState> packed = container.pack(strategy);
        List<BlockState> entries = packed.paletteEntries();
        int size = entries.size();
        ListTag paletteTag = new ListTag();
        for (int i = 0; i < size; i++) {
            Tag stateTag = getBlockStateTag(entries.get(i));
            if (stateTag == null) {
                return null;
            }
            paletteTag.add(stateTag);
        }
        CompoundTag out = new CompoundTag();
        out.put("palette", paletteTag);
        Optional<LongStream> storageOpt = packed.storage();
        if (storageOpt.isPresent()) {
            out.putLongArray("data", storageOpt.get().toArray());
        }
        return out;
    }

    /**
     * Encodes a biome or noise-biome {@link PalettedContainerRO} directly into a {@link CompoundTag}
     * matching {@code PalettedContainer.codecRO(biomeRegistry.holderByNameCodec(), strategy, ...)}
     * byte-for-byte. Returns {@code null} if any biome holder has no resource key.
     */
    @SuppressWarnings("unchecked")
    public static @Nullable CompoundTag encodeBiomes(
            PalettedContainerRO<Holder<Biome>> container, Strategy<Holder<Biome>> strategy) {
        if (container instanceof IjwfpsPalettedContainerAccess<?> fast) {
            Object single = fast.ijwfps$tryGetSingleValue();
            if (single instanceof Holder<?> rawHolder) {
                StringTag biomeTag = getBiomeTag((Holder<Biome>) rawHolder);
                if (biomeTag != null) {
                    ListTag paletteTag = new ListTag();
                    paletteTag.add(biomeTag);
                    CompoundTag out = new CompoundTag();
                    out.put("palette", paletteTag);
                    return out;
                }
            }
        }
        PalettedContainerRO.PackedData<Holder<Biome>> packed = container.pack(strategy);
        List<Holder<Biome>> entries = packed.paletteEntries();
        int size = entries.size();
        ListTag paletteTag = new ListTag();
        for (int i = 0; i < size; i++) {
            StringTag biomeTag = getBiomeTag(entries.get(i));
            if (biomeTag == null) {
                return null;
            }
            paletteTag.add(biomeTag);
        }
        CompoundTag out = new CompoundTag();
        out.put("palette", paletteTag);
        Optional<LongStream> storageOpt = packed.storage();
        if (storageOpt.isPresent()) {
            out.putLongArray("data", storageOpt.get().toArray());
        }
        return out;
    }
}
