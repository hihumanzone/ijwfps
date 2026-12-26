package com.ijwfps.core.worldgen;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.Arrays;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunkSection;
import org.jspecify.annotations.Nullable;

/**
 * Worker-thread-local reusable primitive buffers and compact 16-slot section cache for {@code OreFeature#doPlace},
 * eliminating per-vein {@code double[]}, {@code int[]}, {@code ImmutableCollections$ListItr}, and
 * {@code BulkSectionAccess} hash-map allocations.
 */
public final class OreFeatureScratch {
    public static final ThreadLocal<OreFeatureScratch> THREAD_LOCAL = ThreadLocal.withInitial(OreFeatureScratch::new);

    private static final int MAX_POOLED_DATA_LEN = 2048;
    private static final int MAX_POOLED_COL_LEN = 4096;
    private static final int INLINE_SECTION_CAP = 16;

    private double[] data = new double[512];
    private int[] columnMinY = new int[512];
    private int[] columnMaxY = new int[512];

    private final long[] cachedSectionKeys = new long[INLINE_SECTION_CAP];
    private final LevelChunkSection[] cachedSections = new LevelChunkSection[INLINE_SECTION_CAP];
    private int cachedSectionCount;
    private Long2ObjectOpenHashMap<LevelChunkSection> overflowSections;
    private long lastKey;
    private LevelChunkSection lastSection;
    private WorldGenLevel activeLevel;
    private final Function<BlockPos, BlockState> getBlockStateFn = this::getBlockState;

    private OreFeatureScratch() {}

    public Function<BlockPos, BlockState> getBlockStateFunction() {
        return this.getBlockStateFn;
    }

    public double[] acquireData(int requiredLen) {
        if (requiredLen > MAX_POOLED_DATA_LEN) {
            return new double[requiredLen];
        }
        if (this.data.length < requiredLen) {
            this.data = new double[requiredLen];
        }
        return this.data;
    }

    public int[] acquireColumnMinY(int requiredLen) {
        int[] arr;
        if (requiredLen > MAX_POOLED_COL_LEN) {
            arr = new int[requiredLen];
        } else {
            if (this.columnMinY.length < requiredLen) {
                this.columnMinY = new int[requiredLen];
            }
            arr = this.columnMinY;
        }
        Arrays.fill(arr, 0, requiredLen, Integer.MAX_VALUE);
        return arr;
    }

    public int[] acquireColumnMaxY(int requiredLen) {
        int[] arr;
        if (requiredLen > MAX_POOLED_COL_LEN) {
            arr = new int[requiredLen];
        } else {
            if (this.columnMaxY.length < requiredLen) {
                this.columnMaxY = new int[requiredLen];
            }
            arr = this.columnMaxY;
        }
        Arrays.fill(arr, 0, requiredLen, Integer.MIN_VALUE);
        return arr;
    }

    public void beginSections(WorldGenLevel level) {
        this.activeLevel = level;
        this.cachedSectionCount = 0;
        this.lastSection = null;
        this.lastKey = 0L;
        if (this.overflowSections != null) {
            this.overflowSections.clear();
        }
    }

    public @Nullable LevelChunkSection getSection(BlockPos pos) {
        WorldGenLevel level = this.activeLevel;
        int sectionIndex = level.getSectionIndex(pos.getY());
        if (sectionIndex < 0 || sectionIndex >= level.getSectionsCount()) {
            return null;
        }
        long key = SectionPos.asLong(pos);
        if (this.lastSection != null && this.lastKey == key) {
            return this.lastSection;
        }
        for (int i = 0, n = this.cachedSectionCount; i < n; i++) {
            if (this.cachedSectionKeys[i] == key) {
                LevelChunkSection hit = this.cachedSections[i];
                this.lastKey = key;
                this.lastSection = hit;
                return hit;
            }
        }
        if (this.overflowSections != null) {
            LevelChunkSection hit = this.overflowSections.get(key);
            if (hit != null) {
                this.lastKey = key;
                this.lastSection = hit;
                return hit;
            }
        }
        ChunkAccess chunk =
                level.getChunk(SectionPos.blockToSectionCoord(pos.getX()), SectionPos.blockToSectionCoord(pos.getZ()));
        LevelChunkSection section = chunk.getSection(sectionIndex);
        section.acquire();
        if (this.cachedSectionCount < INLINE_SECTION_CAP) {
            int idx = this.cachedSectionCount++;
            this.cachedSectionKeys[idx] = key;
            this.cachedSections[idx] = section;
        } else {
            if (this.overflowSections == null) {
                this.overflowSections = new Long2ObjectOpenHashMap<>();
            }
            this.overflowSections.put(key, section);
        }
        this.lastKey = key;
        this.lastSection = section;
        return section;
    }

    public BlockState getBlockState(BlockPos pos) {
        LevelChunkSection section = this.getSection(pos);
        if (section == null) {
            return Blocks.AIR.defaultBlockState();
        }
        return section.getBlockState(
                SectionPos.sectionRelative(pos.getX()),
                SectionPos.sectionRelative(pos.getY()),
                SectionPos.sectionRelative(pos.getZ()));
    }

    public void endSections() {
        for (int i = 0, n = this.cachedSectionCount; i < n; i++) {
            LevelChunkSection s = this.cachedSections[i];
            if (s != null) {
                s.release();
                this.cachedSections[i] = null;
            }
        }
        this.cachedSectionCount = 0;
        if (this.overflowSections != null && !this.overflowSections.isEmpty()) {
            for (LevelChunkSection s : this.overflowSections.values()) {
                s.release();
            }
            this.overflowSections.clear();
        }
        this.lastSection = null;
        this.lastKey = 0L;
        this.activeLevel = null;
    }
}
