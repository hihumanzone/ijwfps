package com.ijwfps.mixin.d6_entities.sodium_vertex_serializer_cache;

import com.mojang.blaze3d.vertex.VertexFormat;
import java.util.Arrays;
import net.caffeinemc.mods.sodium.api.vertex.serializer.VertexSerializer;
import net.caffeinemc.mods.sodium.client.render.vertex.serializers.VertexSerializerRegistryImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Adds a lock-free 16-slot direct-mapped identity cache ahead of
 * {@link VertexSerializerRegistryImpl#find(long)} so multi-format entity/GUI scenes bypass
 * {@code StampedLock.readLock()} without 2-slot LRU thrashing, and invalidates cleanly on
 * {@link #registerSerializer}.
 */
@Mixin(value = VertexSerializerRegistryImpl.class, remap = false)
public abstract class SodiumVertexSerializerCacheMixin {
    @Unique
    private static final int CACHE_MASK = 15;

    @Unique
    private record CachedPair(VertexFormat src, VertexFormat dst, VertexSerializer serializer) {}

    @Unique
    private final CachedPair[] ijwfps$table = new CachedPair[16];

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

    @Inject(method = "registerSerializer", at = @At("RETURN"))
    private void ijwfps$invalidateOnRegister(
            VertexFormat srcFormat, VertexFormat dstFormat, VertexSerializer serializer, CallbackInfo ci) {
        Arrays.fill(this.ijwfps$table, null);
    }

    /**
     * @author IJWFPS
     * @reason Lock-free 16-slot direct-mapped identity cache before StampedLock lookup.
     */
    @Overwrite
    public VertexSerializer get(VertexFormat srcFormat, VertexFormat dstFormat) {
        int slot = ((System.identityHashCode(srcFormat) * 31) ^ System.identityHashCode(dstFormat)) & CACHE_MASK;
        CachedPair hit = this.ijwfps$table[slot];
        if (hit != null && hit.src == srcFormat && hit.dst == dstFormat) {
            return hit.serializer;
        }
        long identifier = createKey(srcFormat, dstFormat);
        VertexSerializer serializer = this.find(identifier);
        if (serializer == null) {
            serializer = this.create(identifier, srcFormat, dstFormat);
        }
        this.ijwfps$table[slot] = new CachedPair(srcFormat, dstFormat, serializer);
        return serializer;
    }
}
