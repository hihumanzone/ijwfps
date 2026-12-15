package com.ijwfps.mixin.compat.sodium;

import com.mojang.blaze3d.vertex.VertexFormat;
import net.caffeinemc.mods.sodium.api.vertex.serializer.VertexSerializer;
import net.caffeinemc.mods.sodium.client.render.vertex.serializers.VertexSerializerRegistryImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

/**
 * Adds a lock-free 2-entry volatile identity cache ahead of {@link VertexSerializerRegistryImpl#find(long)}
 * so consecutive {@code copySlow} format conversions bypass {@code StampedLock.readLock()} and
 * {@code Long2ReferenceOpenHashMap.get()} (8.9% Render CPU in {@code courtyard_stack_no_ijw}).
 */
@Mixin(value = VertexSerializerRegistryImpl.class, remap = false)
public abstract class SodiumVertexSerializerCacheMixin {
    @Unique
    private record CachedPair(VertexFormat src, VertexFormat dst, VertexSerializer serializer) {}

    @Unique
    private volatile CachedPair ijwfps$slot0;

    @Unique
    private volatile CachedPair ijwfps$slot1;

    @Shadow
    private VertexSerializer find(long identifier) {
        return null;
    }

    @Shadow
    private VertexSerializer create(long identifier, VertexFormat srcFormat, VertexFormat dstFormat) {
        return null;
    }

    @Shadow
    private static long createKey(VertexFormat a, VertexFormat b) {
        return 0L;
    }

    /**
     * @author IJWFPS
     * @reason Lock-free identity cache before StampedLock lookup.
     */
    @Overwrite
    public VertexSerializer get(VertexFormat srcFormat, VertexFormat dstFormat) {
        CachedPair s0 = this.ijwfps$slot0;
        if (s0 != null && s0.src == srcFormat && s0.dst == dstFormat) {
            return s0.serializer;
        }
        CachedPair s1 = this.ijwfps$slot1;
        if (s1 != null && s1.src == srcFormat && s1.dst == dstFormat) {
            this.ijwfps$slot1 = s0;
            this.ijwfps$slot0 = s1;
            return s1.serializer;
        }
        long identifier = createKey(srcFormat, dstFormat);
        VertexSerializer serializer = this.find(identifier);
        if (serializer == null) {
            serializer = this.create(identifier, srcFormat, dstFormat);
        }
        CachedPair next = new CachedPair(srcFormat, dstFormat, serializer);
        this.ijwfps$slot1 = s0;
        this.ijwfps$slot0 = next;
        return serializer;
    }
}
