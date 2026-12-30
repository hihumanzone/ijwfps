package com.ijwfps.engine.assets;

import com.ijwfps.IjwfpsConfig;
import com.ijwfps.bridge.v5.SwitchPointCircuitBreaker;
import com.ijwfps.registry.IjwfpsRuntime;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.textures.GpuTexture;
import java.lang.invoke.MethodHandle;
import java.lang.ref.Cleaner;
import java.lang.ref.WeakReference;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;
import org.lwjgl.system.MemoryUtil;

/**
 * Parallel mipmap generation, background-thread parallel static-sprite pre-packing, and
 * single-buffer direct atlas upload ({@code V5-RFC-011}, {@code boot.parallel_mipmaps_and_atlas_upload}).
 *
 * <ul>
 *   <li><b>Part A ({@code SpriteLoader.stitch}):</b> Fans out {@code SpriteContents.increaseMipLevel}
 *       across reload workers using dynamic work-stealing chunks (batch size 8), then immediately
 *       pre-packs all eligible static sprites for every mip level {@code 0..mipLevel} into one
 *       contiguous off-heap {@link PrepackedAtlas} buffer in parallel on the background reload
 *       workers (zero main-thread CPU blitting!).</li>
 *   <li><b>Part B ({@code TextureAtlas.uploadInitialContents}):</b> Consumes the pre-packed buffer
 *       on the main thread and issues exactly 1 {@link CommandEncoder#writeToTexture} per mip level,
 *       freeing the native buffer immediately in {@code finally} (with a {@link Cleaner} safety net
 *       against abandoned reloads). Falls back seamlessly to on-demand packing or vanilla GPU blit
 *       whenever any sprite is ineligible.</li>
 * </ul>
 */
public final class FastAtlasBuilder {
    private static final int MIN_PARALLEL_SPRITES = 16;
    private static final int WORK_STEAL_CHUNK = 8;
    private static final long MAX_PREPACK_BYTES = 128L * 1024L * 1024L; // 128 MiB safety cap

    private static final Cleaner CLEANER = Cleaner.create();
    private static final List<PrepackEntry> PREPACKED_CACHE = new ArrayList<>(16);

    private static final SwitchPointCircuitBreaker BREAKER =
            new SwitchPointCircuitBreaker("boot.parallel_mipmaps_and_atlas_upload");
    private static final MethodHandle BREAKER_ACTIVE = BREAKER.isEnabledHandle();
    private static final boolean FEATURE_ENABLED = resolveFeatureEnabled();

    private static final ClassValue<Boolean> SAFE_SPRITE_CLASS = new ClassValue<>() {
        @Override
        protected Boolean computeValue(Class<?> type) {
            return type == TextureAtlasSprite.class
                    || type.getName().equals("net.irisshaders.iris.pbr.texture.PBRTextureAtlasSprite");
        }
    };

    private static final ClassValue<Boolean> SAFE_CONTENTS_CLASS = new ClassValue<>() {
        @Override
        protected Boolean computeValue(Class<?> type) {
            return type == SpriteContents.class
                    || type.getName().equals("net.irisshaders.iris.pbr.loader.AtlasPBRLoader$PBRSpriteContents");
        }
    };

    private FastAtlasBuilder() {}

    private static boolean resolveFeatureEnabled() {
        var res = IjwfpsRuntime.resolution();
        return res == null || res.isFeatureEnabled("boot.parallel_mipmaps_and_atlas_upload");
    }

    public static boolean isEnabledAndActive() {
        if (!FEATURE_ENABLED) {
            return false;
        }
        try {
            return (boolean) BREAKER_ACTIVE.invokeExact();
        } catch (Throwable t) {
            return false;
        }
    }

    public static void tripBreaker(String reason, @Nullable Throwable cause) {
        if (BREAKER.trip(reason)) {
            IjwfpsConfig.LOGGER.warn(
                    "IJWFPS tripped boot.parallel_mipmaps_and_atlas_upload circuit breaker ({}); falling back to vanilla",
                    reason,
                    cause);
        }
    }

    // ==================== Background Pre-Packed Off-Heap Atlas ====================

    private static final class NativeFreeAction implements Runnable {
        private final AtomicLong address;

        NativeFreeAction(long addr) {
            this.address = new AtomicLong(addr);
        }

        long address() {
            return this.address.get();
        }

        @Override
        public void run() {
            long p = this.address.getAndSet(0L);
            if (p != 0L) {
                MemoryUtil.nmemFree(p);
            }
        }
    }

    /** Contiguous off-heap mip chain ({@code mip 0..maxMipLevel}) with deterministic + Cleaner free. */
    public static final class PrepackedAtlas {
        final int atlasWidth;
        final int atlasHeight;
        final int maxMipLevel;
        final int mipLevelCount;
        final int[] mipOffsets;
        final int[] mipSizes;
        final boolean emptyStatic;
        private final @Nullable NativeFreeAction freeAction;
        private final Cleaner.@Nullable Cleanable cleanable;

        private PrepackedAtlas(
                int atlasWidth,
                int atlasHeight,
                int maxMipLevel,
                int mipLevelCount,
                int[] mipOffsets,
                int[] mipSizes,
                boolean emptyStatic,
                long nativeAddress) {
            this.atlasWidth = atlasWidth;
            this.atlasHeight = atlasHeight;
            this.maxMipLevel = maxMipLevel;
            this.mipLevelCount = mipLevelCount;
            this.mipOffsets = mipOffsets;
            this.mipSizes = mipSizes;
            this.emptyStatic = emptyStatic;
            if (nativeAddress != 0L) {
                this.freeAction = new NativeFreeAction(nativeAddress);
                this.cleanable = CLEANER.register(this, this.freeAction);
            } else {
                this.freeAction = null;
                this.cleanable = null;
            }
        }

        static PrepackedAtlas empty(int atlasWidth, int atlasHeight, int maxMipLevel) {
            return new PrepackedAtlas(
                    atlasWidth, atlasHeight, maxMipLevel, maxMipLevel + 1, new int[0], new int[0], true, 0L);
        }

        static @Nullable PrepackedAtlas allocate(int atlasWidth, int atlasHeight, int maxMipLevel) {
            int count = maxMipLevel + 1;
            int[] offsets = new int[count];
            int[] sizes = new int[count];
            long total = 0L;
            for (int mip = 0; mip <= maxMipLevel; mip++) {
                int mw = atlasWidth >> mip;
                int mh = atlasHeight >> mip;
                long bytes = (long) mw * (long) mh * 4L;
                if (mw <= 0 || mh <= 0 || bytes <= 0L || total + bytes > MAX_PREPACK_BYTES) {
                    return null;
                }
                offsets[mip] = (int) total;
                sizes[mip] = (int) bytes;
                total += bytes;
            }
            // calloc returns OS-zeroed pages so zero separate memSet pass is needed!
            long addr = MemoryUtil.nmemCalloc(1L, total);
            if (addr == 0L) {
                return null;
            }
            return new PrepackedAtlas(atlasWidth, atlasHeight, maxMipLevel, count, offsets, sizes, false, addr);
        }

        public long address() {
            return this.freeAction != null ? this.freeAction.address() : 0L;
        }

        public void free() {
            if (this.cleanable != null) {
                this.cleanable.clean();
            }
        }
    }

    private static final class PrepackEntry {
        final WeakReference<Map<Identifier, TextureAtlasSprite>> regionsRef;
        final PrepackedAtlas prepack;

        PrepackEntry(Map<Identifier, TextureAtlasSprite> regions, PrepackedAtlas prepack) {
            this.regionsRef = new WeakReference<>(regions);
            this.prepack = prepack;
        }
    }

    private static void putPrepacked(Map<Identifier, TextureAtlasSprite> regions, PrepackedAtlas prepack) {
        synchronized (PREPACKED_CACHE) {
            Iterator<PrepackEntry> it = PREPACKED_CACHE.iterator();
            while (it.hasNext()) {
                PrepackEntry e = it.next();
                Map<Identifier, TextureAtlasSprite> k = e.regionsRef.get();
                if (k == null || k == regions) {
                    e.prepack.free();
                    it.remove();
                }
            }
            PREPACKED_CACHE.add(new PrepackEntry(regions, prepack));
        }
    }

    public static @Nullable PrepackedAtlas takePrepacked(@Nullable Map<Identifier, TextureAtlasSprite> regions) {
        if (regions == null) {
            return null;
        }
        synchronized (PREPACKED_CACHE) {
            Iterator<PrepackEntry> it = PREPACKED_CACHE.iterator();
            while (it.hasNext()) {
                PrepackEntry e = it.next();
                Map<Identifier, TextureAtlasSprite> k = e.regionsRef.get();
                if (k == null) {
                    e.prepack.free();
                    it.remove();
                } else if (k == regions) {
                    it.remove();
                    return e.prepack;
                }
            }
        }
        return null;
    }

    public static void discardPrepacked(@Nullable Map<Identifier, TextureAtlasSprite> regions) {
        PrepackedAtlas prepack = takePrepacked(regions);
        if (prepack != null) {
            prepack.free();
        }
    }

    // ==================== Part A: Parallel Mipmaps + Background Pre-Pack ====================

    /**
     * Replaces {@code SpriteLoader.stitch}'s single-task mipmap generation with parallel
     * work-stealing mipmaps followed immediately (still on the background reload {@code executor})
     * by parallel CPU packing of all eligible static sprites into a contiguous {@link PrepackedAtlas}.
     */
    public static @Nullable CompletableFuture<Void> parallelGenerateMipmapsAndPrepack(
            Map<Identifier, TextureAtlasSprite> regions,
            int atlasWidth,
            int atlasHeight,
            int mipLevel,
            Executor executor) {
        if (!isEnabledAndActive() || regions.isEmpty()) {
            return null;
        }
        int total = regions.size();
        TextureAtlasSprite[] sprites = regions.values().toArray(new TextureAtlasSprite[0]);
        int procs = Math.max(1, Runtime.getRuntime().availableProcessors());

        CompletableFuture<Void> mipDone;
        if (total >= MIN_PARALLEL_SPRITES && procs > 1) {
            int workerCount = Math.min(procs, Math.max(1, (total + WORK_STEAL_CHUNK - 1) / WORK_STEAL_CHUNK));
            AtomicInteger cursor = new AtomicInteger(0);
            CompletableFuture<?>[] mipFutures = new CompletableFuture<?>[workerCount];
            for (int w = 0; w < workerCount; w++) {
                mipFutures[w] = CompletableFuture.runAsync(
                        () -> {
                            int start;
                            while ((start = cursor.getAndAdd(WORK_STEAL_CHUNK)) < total) {
                                int end = Math.min(total, start + WORK_STEAL_CHUNK);
                                for (int i = start; i < end; i++) {
                                    sprites[i].contents().increaseMipLevel(mipLevel);
                                }
                            }
                        },
                        executor);
            }
            mipDone = CompletableFuture.allOf(mipFutures);
        } else {
            mipDone = CompletableFuture.runAsync(
                    () -> {
                        for (int i = 0; i < total; i++) {
                            sprites[i].contents().increaseMipLevel(mipLevel);
                        }
                    },
                    executor);
        }

        if (atlasWidth <= 0 || atlasHeight <= 0 || mipLevel < 0 || mipLevel > 15) {
            return mipDone;
        }
        int alignMask = (1 << mipLevel) - 1;
        if ((atlasWidth & alignMask) != 0 || (atlasHeight & alignMask) != 0) {
            return mipDone;
        }

        return mipDone.thenComposeAsync(
                ignored -> prepackStaticSpritesAsync(regions, sprites, atlasWidth, atlasHeight, mipLevel, executor),
                executor);
    }

    private static CompletableFuture<Void> prepackStaticSpritesAsync(
            Map<Identifier, TextureAtlasSprite> regions,
            TextureAtlasSprite[] sprites,
            int atlasWidth,
            int atlasHeight,
            int maxMipLevel,
            Executor executor) {
        if (!isEnabledAndActive()) {
            return CompletableFuture.completedFuture(null);
        }
        int mipLevelCount = maxMipLevel + 1;
        int alignMask = (1 << maxMipLevel) - 1;
        List<TextureAtlasSprite> staticList = new ArrayList<>(sprites.length);
        for (TextureAtlasSprite sprite : sprites) {
            if (!sprite.isAnimated()) {
                if (!isSpriteEligible(sprite, atlasWidth, atlasHeight, maxMipLevel, mipLevelCount, alignMask)) {
                    return CompletableFuture.completedFuture(null);
                }
                staticList.add(sprite);
            }
        }
        if (staticList.isEmpty()) {
            putPrepacked(regions, PrepackedAtlas.empty(atlasWidth, atlasHeight, maxMipLevel));
            return CompletableFuture.completedFuture(null);
        }

        PrepackedAtlas prepack = PrepackedAtlas.allocate(atlasWidth, atlasHeight, maxMipLevel);
        if (prepack == null) {
            return CompletableFuture.completedFuture(null);
        }

        TextureAtlasSprite[] staticArr = staticList.toArray(new TextureAtlasSprite[0]);
        int staticCount = staticArr.length;
        long baseAddr = prepack.address();
        int procs = Math.max(1, Runtime.getRuntime().availableProcessors());

        if (staticCount < MIN_PARALLEL_SPRITES || procs <= 1) {
            try {
                blitSpriteRange(staticArr, 0, staticCount, baseAddr, atlasWidth, maxMipLevel, prepack.mipOffsets);
                putPrepacked(regions, prepack);
            } catch (Throwable t) {
                prepack.free();
                tripBreaker("background prepack exception", t);
            }
            return CompletableFuture.completedFuture(null);
        }

        int workerCount = Math.min(procs, Math.max(1, (staticCount + WORK_STEAL_CHUNK - 1) / WORK_STEAL_CHUNK));
        AtomicInteger cursor = new AtomicInteger(0);
        CompletableFuture<?>[] blitFutures = new CompletableFuture<?>[workerCount];
        for (int w = 0; w < workerCount; w++) {
            blitFutures[w] = CompletableFuture.runAsync(
                    () -> {
                        int start;
                        while ((start = cursor.getAndAdd(WORK_STEAL_CHUNK)) < staticCount) {
                            int end = Math.min(staticCount, start + WORK_STEAL_CHUNK);
                            blitSpriteRange(
                                    staticArr, start, end, baseAddr, atlasWidth, maxMipLevel, prepack.mipOffsets);
                        }
                    },
                    executor);
        }
        return CompletableFuture.allOf(blitFutures).handle((v, err) -> {
            if (err != null) {
                prepack.free();
                tripBreaker("parallel background prepack exception", err);
            } else {
                putPrepacked(regions, prepack);
            }
            return null;
        });
    }

    private static void blitSpriteRange(
            TextureAtlasSprite[] sprites,
            int start,
            int end,
            long baseAddr,
            int atlasWidth,
            int maxMipLevel,
            int[] mipOffsets) {
        for (int i = start; i < end; i++) {
            TextureAtlasSprite sprite = sprites[i];
            SpriteContents contents = sprite.contents();
            int baseW = contents.width();
            int baseH = contents.height();
            int baseX = sprite.getX();
            int baseY = sprite.getY();
            int basePad = sprite.padding;
            NativeImage[] byMip = contents.byMipLevel;
            for (int mip = 0; mip <= maxMipLevel; mip++) {
                NativeImage img = byMip[mip];
                blitSpriteWithEdgeClamp(
                        img.pixels,
                        baseW >> mip,
                        baseH >> mip,
                        baseAddr + mipOffsets[mip],
                        atlasWidth >> mip,
                        baseX >> mip,
                        baseY >> mip,
                        basePad >> mip);
            }
        }
    }

    // ==================== Part B: Main-Thread Direct Upload ====================

    /**
     * Uploads a background-prepacked {@link PrepackedAtlas} with 1 {@code writeToTexture} per mip
     * level (zero CPU blitting on the main thread!) and frees its off-heap buffer immediately in
     * {@code finally}.
     */
    public static boolean tryUploadPrepacked(
            @Nullable GpuTexture gpuTexture,
            PrepackedAtlas prepack,
            int atlasWidth,
            int atlasHeight,
            int maxMipLevel,
            int mipLevelCount) {
        try {
            if (!isEnabledAndActive()
                    || gpuTexture == null
                    || gpuTexture.getFormat() != GpuFormat.RGBA8_UNORM
                    || (gpuTexture.usage() & GpuTexture.USAGE_COPY_DST) == 0
                    || prepack.atlasWidth != atlasWidth
                    || prepack.atlasHeight != atlasHeight
                    || prepack.maxMipLevel != maxMipLevel
                    || prepack.mipLevelCount != mipLevelCount) {
                return false;
            }
            if (prepack.emptyStatic) {
                return true;
            }
            long baseAddr = prepack.address();
            if (baseAddr == 0L) {
                return false;
            }
            CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder();
            for (int mip = 0; mip <= maxMipLevel; mip++) {
                int mipAtlasW = atlasWidth >> mip;
                int mipAtlasH = atlasHeight >> mip;
                ByteBuffer slice = MemoryUtil.memByteBuffer(baseAddr + prepack.mipOffsets[mip], prepack.mipSizes[mip]);
                encoder.writeToTexture(gpuTexture, slice, mip, 0, 0, 0, mipAtlasW, mipAtlasH);
            }
            return true;
        } catch (Throwable t) {
            tripBreaker("prepacked atlas upload exception", t);
            return false;
        } finally {
            prepack.free();
        }
    }

    /**
     * On-demand fallback when {@code uploadInitialContents()} runs without a prior
     * {@code SpriteLoader.stitch} prepack: packs into one reused off-heap buffer and uploads once
     * per mip level.
     */
    public static boolean tryUploadStaticSpritesDirect(
            @Nullable GpuTexture gpuTexture,
            List<TextureAtlasSprite> sprites,
            int atlasWidth,
            int atlasHeight,
            int maxMipLevel,
            int mipLevelCount) {
        if (!isEnabledAndActive()
                || gpuTexture == null
                || gpuTexture.getFormat() != GpuFormat.RGBA8_UNORM
                || (gpuTexture.usage() & GpuTexture.USAGE_COPY_DST) == 0
                || atlasWidth <= 0
                || atlasHeight <= 0
                || maxMipLevel < 0
                || maxMipLevel > 15
                || mipLevelCount != maxMipLevel + 1) {
            return false;
        }
        int alignMask = (1 << maxMipLevel) - 1;
        if ((atlasWidth & alignMask) != 0 || (atlasHeight & alignMask) != 0) {
            return false;
        }
        long mip0BytesLong = (long) atlasWidth * (long) atlasHeight * 4L;
        if (mip0BytesLong <= 0L || mip0BytesLong > Integer.MAX_VALUE) {
            return false;
        }

        List<TextureAtlasSprite> staticSprites = new ArrayList<>(sprites.size());
        for (int i = 0, n = sprites.size(); i < n; i++) {
            TextureAtlasSprite sprite = sprites.get(i);
            if (!sprite.isAnimated()) {
                if (!isSpriteEligible(sprite, atlasWidth, atlasHeight, maxMipLevel, mipLevelCount, alignMask)) {
                    return false;
                }
                staticSprites.add(sprite);
            }
        }
        if (staticSprites.isEmpty()) {
            return true;
        }

        ByteBuffer staging = null;
        try {
            staging = MemoryUtil.memAlloc((int) mip0BytesLong);
            long dstBase = MemoryUtil.memAddress(staging);
            CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder();

            for (int mip = 0; mip <= maxMipLevel; mip++) {
                int mipAtlasW = atlasWidth >> mip;
                int mipAtlasH = atlasHeight >> mip;
                int mipBytes = mipAtlasW * mipAtlasH * 4;
                MemoryUtil.memSet(dstBase, 0, mipBytes);

                for (int i = 0, n = staticSprites.size(); i < n; i++) {
                    TextureAtlasSprite sprite = staticSprites.get(i);
                    SpriteContents contents = sprite.contents();
                    NativeImage img = contents.byMipLevel[mip];
                    blitSpriteWithEdgeClamp(
                            img.pixels,
                            contents.width() >> mip,
                            contents.height() >> mip,
                            dstBase,
                            mipAtlasW,
                            sprite.getX() >> mip,
                            sprite.getY() >> mip,
                            sprite.padding >> mip);
                }

                ByteBuffer slice = MemoryUtil.memSlice(staging, 0, mipBytes);
                encoder.writeToTexture(gpuTexture, slice, mip, 0, 0, 0, mipAtlasW, mipAtlasH);
            }
            return true;
        } catch (Throwable t) {
            tripBreaker("direct atlas upload exception", t);
            return false;
        } finally {
            if (staging != null) {
                MemoryUtil.memFree(staging);
            }
        }
    }

    private static boolean isSpriteEligible(
            TextureAtlasSprite sprite,
            int atlasWidth,
            int atlasHeight,
            int maxMipLevel,
            int mipLevelCount,
            int alignMask) {
        if (!SAFE_SPRITE_CLASS.get(sprite.getClass())) {
            return false;
        }
        SpriteContents contents = sprite.contents();
        if (!SAFE_CONTENTS_CLASS.get(contents.getClass())) {
            return false;
        }
        int x = sprite.getX();
        int y = sprite.getY();
        int w = contents.width();
        int h = contents.height();
        int pad = sprite.padding;
        if (x < 0
                || y < 0
                || w <= 0
                || h <= 0
                || pad < 0
                || (x & alignMask) != 0
                || (y & alignMask) != 0
                || (w & alignMask) != 0
                || (h & alignMask) != 0
                || (pad & alignMask) != 0
                || x + w + (pad << 1) > atlasWidth
                || y + h + (pad << 1) > atlasHeight) {
            return false;
        }
        NativeImage[] mips = contents.byMipLevel;
        if (mips == null || mips.length < mipLevelCount) {
            return false;
        }
        for (int mip = 0; mip <= maxMipLevel; mip++) {
            NativeImage img = mips[mip];
            if (img == null
                    || img.format != NativeImage.Format.RGBA
                    || img.pixels == 0L
                    || img.getWidth() != (w >> mip)
                    || img.getHeight() != (h >> mip)) {
                return false;
            }
        }
        return true;
    }

    /**
     * Copies a {@code sw x sh} RGBA8 sprite into {@code dstBase} at {@code (dstX, dstY)} with
     * {@code pad}-pixel clamp-to-edge borders on all 4 sides, bit-exact to
     * {@code ANIMATE_SPRITE_BLIT} ({@code CLAMP_TO_EDGE + NEAREST}).
     */
    public static void blitSpriteWithEdgeClamp(
            long srcAddr, int sw, int sh, long dstBase, int dstStridePx, int dstX, int dstY, int pad) {
        long srcRowBytes = (long) sw * 4L;
        long dstStrideBytes = (long) dstStridePx * 4L;
        long dstXBytes = (long) dstX * 4L;
        long padBytes = (long) pad * 4L;

        // 1. Copy middle sh rows with left/right edge clamping
        for (int row = 0; row < sh; row++) {
            long srcRow = srcAddr + (long) row * srcRowBytes;
            long dstRow = dstBase + (long) (dstY + pad + row) * dstStrideBytes + dstXBytes;
            if (pad > 0) {
                int leftPx = MemoryUtil.memGetInt(srcRow);
                for (int p = 0; p < pad; p++) {
                    MemoryUtil.memPutInt(dstRow + (long) p * 4L, leftPx);
                }
            }
            MemoryUtil.memCopy(srcRow, dstRow + padBytes, srcRowBytes);
            if (pad > 0) {
                int rightPx = MemoryUtil.memGetInt(srcRow + srcRowBytes - 4L);
                long rightStart = dstRow + padBytes + srcRowBytes;
                for (int p = 0; p < pad; p++) {
                    MemoryUtil.memPutInt(rightStart + (long) p * 4L, rightPx);
                }
            }
        }

        // 2. Replicate clamped first and last rows into top/bottom padding borders
        if (pad > 0) {
            long paddedRowBytes = (long) (sw + (pad << 1)) * 4L;
            long firstPaddedRow = dstBase + (long) (dstY + pad) * dstStrideBytes + dstXBytes;
            for (int r = 0; r < pad; r++) {
                long topRow = dstBase + (long) (dstY + r) * dstStrideBytes + dstXBytes;
                MemoryUtil.memCopy(firstPaddedRow, topRow, paddedRowBytes);
            }
            long lastPaddedRow = dstBase + (long) (dstY + pad + sh - 1) * dstStrideBytes + dstXBytes;
            for (int r = 0; r < pad; r++) {
                long botRow = dstBase + (long) (dstY + pad + sh + r) * dstStrideBytes + dstXBytes;
                MemoryUtil.memCopy(lastPaddedRow, botRow, paddedRowBytes);
            }
        }
    }
}
