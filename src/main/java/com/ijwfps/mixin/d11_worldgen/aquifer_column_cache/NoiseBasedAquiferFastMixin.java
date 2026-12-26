package com.ijwfps.mixin.d11_worldgen.aquifer_column_cache;

import it.unimi.dsi.fastutil.longs.Long2IntMap;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.QuartPos;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Aquifer;
import net.minecraft.world.level.levelgen.NoiseColumn;
import net.minecraft.world.level.levelgen.PositionalRandomFactory;
import net.minecraft.world.level.levelgen.densityfunction.DensitySampler;
import org.apache.commons.lang3.mutable.MutableDouble;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Accelerates {@code Aquifer$NoiseBasedAquifer#computeSubstance} and {@code surfaceLevel} by:
 * <ul>
 *   <li>Caching the 12 surrounding aquifer cell indices, Y coordinates, and horizontal {@code dx²+dz²}
 *       distances for each {@code (blockX, blockZ, yAnchor)} column run (11/12 vertical hit rate),
 *       preserving exact vanilla {@code (x1=0..1, y1=-1..1, z1=0..1)} order and {@code >=} tie-breaking.
 *   <li>Reusing a single {@link MutableDouble} instance on the single-threaded per-chunk aquifer
 *       instead of allocating one per barrier check ({@code ~82 MiB/trial} eliminated).
 *   <li>Replacing boxed {@code Long2IntMap.computeIfAbsent} in {@code surfaceLevel} with primitive
 *       {@code get}/{@code put}.
 * </ul>
 * (RFC-033)
 */
@Mixin(targets = "net.minecraft.world.level.levelgen.Aquifer$NoiseBasedAquifer")
public abstract class NoiseBasedAquiferFastMixin {
    @Shadow
    @Final
    private static double FLOWING_UPDATE_SIMULARITY;

    @Shadow
    @Final
    private PositionalRandomFactory positionalRandomFactory;

    @Shadow
    @Final
    private long[] aquiferLocationCache;

    @Shadow
    @Final
    private Aquifer.FluidPicker globalFluidPicker;

    @Shadow
    private boolean shouldScheduleFluidUpdate;

    @Shadow
    @Final
    private int skipSamplingAboveY;

    @Shadow
    @Final
    private DensitySampler.Bound surfaceLevel;

    @Shadow
    @Final
    private Long2IntMap surfaceLevelCache;

    @Shadow
    private static int gridX(int blockX) {
        throw new AssertionError();
    }

    @Shadow
    private static int gridY(int blockY) {
        throw new AssertionError();
    }

    @Shadow
    private static int gridZ(int blockZ) {
        throw new AssertionError();
    }

    @Shadow
    private static int fromGridX(int gridX, int offset) {
        throw new AssertionError();
    }

    @Shadow
    private static int fromGridY(int gridY, int offset) {
        throw new AssertionError();
    }

    @Shadow
    private static int fromGridZ(int gridZ, int offset) {
        throw new AssertionError();
    }

    @Shadow
    private static double similarity(int distanceSqr1, int distanceSqr2) {
        throw new AssertionError();
    }

    @Shadow
    protected abstract int getIndex(int gridX, int gridY, int gridZ);

    @Shadow
    protected abstract Aquifer.FluidStatus getAquiferStatus(int index);

    @Shadow
    protected abstract double calculatePressure(
            int blockX,
            int blockY,
            int blockZ,
            MutableDouble barrierNoiseValue,
            Aquifer.FluidStatus statusClosest1,
            Aquifer.FluidStatus statusClosest2);

    @Unique
    private MutableDouble ijwfps$barrierNoiseScratch;

    @Unique
    private int ijwfps$cachedX;

    @Unique
    private int ijwfps$cachedZ;

    @Unique
    private int ijwfps$cachedYAnchor;

    @Unique
    private int[] ijwfps$cellIdx;

    @Unique
    private int[] ijwfps$cellLocY;

    @Unique
    private int[] ijwfps$cellXzDistSq;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void ijwfps$initAquiferScratch(CallbackInfo ci) {
        this.ijwfps$barrierNoiseScratch = new MutableDouble(Double.NaN);
        this.ijwfps$cachedX = Integer.MIN_VALUE;
        this.ijwfps$cachedZ = Integer.MIN_VALUE;
        this.ijwfps$cachedYAnchor = Integer.MIN_VALUE;
        this.ijwfps$cellIdx = new int[12];
        this.ijwfps$cellLocY = new int[12];
        this.ijwfps$cellXzDistSq = new int[12];
        this.surfaceLevelCache.defaultReturnValue(Integer.MIN_VALUE);
    }

    /**
     * @author IJWFPS
     * @reason Primitive Long2IntMap lookup eliminating Long/Integer boxing and capturing lambda per call.
     */
    @Overwrite
    private int surfaceLevel(int blockX, int blockZ) {
        int quantizedX = QuartPos.toBlock(QuartPos.fromBlock(blockX));
        int quantizedZ = QuartPos.toBlock(QuartPos.fromBlock(blockZ));
        long key = ChunkPos.pack(quantizedX, quantizedZ);
        int cached = this.surfaceLevelCache.get(key);
        if (cached != Integer.MIN_VALUE || this.surfaceLevelCache.containsKey(key)) {
            return cached;
        }
        int computed = Mth.floor(this.surfaceLevel.sampleValue(quantizedX, 0, quantizedZ));
        this.surfaceLevelCache.put(key, computed);
        return computed;
    }

    /**
     * @author IJWFPS
     * @reason Reuse 12-cell horizontal column data across vertical Y runs and avoid MutableDouble allocation.
     */
    @Overwrite
    public @Nullable BlockState computeSubstance(int blockX, int blockY, int blockZ, double density) {
        if (density > 0.0) {
            this.shouldScheduleFluidUpdate = false;
            return NoiseColumn.SOLID;
        }

        Aquifer.FluidStatus globalFluid = this.globalFluidPicker.computeFluid(blockX, blockY, blockZ);
        if (blockY > this.skipSamplingAboveY) {
            this.shouldScheduleFluidUpdate = false;
            return globalFluid.at(blockY);
        }

        if (globalFluid.at(blockY).is(Blocks.LAVA)) {
            this.shouldScheduleFluidUpdate = false;
            return SharedConstants.DEBUG_DISABLE_FLUID_GENERATION
                    ? Blocks.AIR.defaultBlockState()
                    : Blocks.LAVA.defaultBlockState();
        }

        int yAnchor = gridY(blockY + 1);
        int[] cellIdx = this.ijwfps$cellIdx;
        int[] cellLocY = this.ijwfps$cellLocY;
        int[] cellXzDistSq = this.ijwfps$cellXzDistSq;

        if (blockX != this.ijwfps$cachedX || blockZ != this.ijwfps$cachedZ || yAnchor != this.ijwfps$cachedYAnchor) {
            int xAnchor = gridX(blockX - 5);
            int zAnchor = gridZ(blockZ - 5);
            long[] locCache = this.aquiferLocationCache;
            int slot = 0;
            for (int x1 = 0; x1 <= 1; x1++) {
                int spacedGridX = xAnchor + x1;
                for (int y1 = -1; y1 <= 1; y1++) {
                    int spacedGridY = yAnchor + y1;
                    for (int z1 = 0; z1 <= 1; z1++) {
                        int spacedGridZ = zAnchor + z1;
                        int index = this.getIndex(spacedGridX, spacedGridY, spacedGridZ);
                        long location = locCache[index];
                        if (location == Long.MAX_VALUE) {
                            RandomSource random =
                                    this.positionalRandomFactory.at(spacedGridX, spacedGridY, spacedGridZ);
                            location = BlockPos.asLong(
                                    fromGridX(spacedGridX, random.nextInt(10)),
                                    fromGridY(spacedGridY, random.nextInt(9)),
                                    fromGridZ(spacedGridZ, random.nextInt(10)));
                            locCache[index] = location;
                        }
                        int dx = BlockPos.getX(location) - blockX;
                        int dz = BlockPos.getZ(location) - blockZ;
                        cellIdx[slot] = index;
                        cellLocY[slot] = BlockPos.getY(location);
                        cellXzDistSq[slot] = dx * dx + dz * dz;
                        slot++;
                    }
                }
            }
            this.ijwfps$cachedX = blockX;
            this.ijwfps$cachedZ = blockZ;
            this.ijwfps$cachedYAnchor = yAnchor;
        }

        int distanceSqr1 = Integer.MAX_VALUE;
        int distanceSqr2 = Integer.MAX_VALUE;
        int distanceSqr3 = Integer.MAX_VALUE;
        int distanceSqr4 = Integer.MAX_VALUE;
        int closestIndex1 = 0;
        int closestIndex2 = 0;
        int closestIndex3 = 0;
        int closestIndex4 = 0;

        for (int i = 0; i < 12; i++) {
            int dy = cellLocY[i] - blockY;
            int newDistance = cellXzDistSq[i] + dy * dy;
            if (distanceSqr1 >= newDistance) {
                closestIndex4 = closestIndex3;
                closestIndex3 = closestIndex2;
                closestIndex2 = closestIndex1;
                closestIndex1 = cellIdx[i];
                distanceSqr4 = distanceSqr3;
                distanceSqr3 = distanceSqr2;
                distanceSqr2 = distanceSqr1;
                distanceSqr1 = newDistance;
            } else if (distanceSqr2 >= newDistance) {
                closestIndex4 = closestIndex3;
                closestIndex3 = closestIndex2;
                closestIndex2 = cellIdx[i];
                distanceSqr4 = distanceSqr3;
                distanceSqr3 = distanceSqr2;
                distanceSqr2 = newDistance;
            } else if (distanceSqr3 >= newDistance) {
                closestIndex4 = closestIndex3;
                closestIndex3 = cellIdx[i];
                distanceSqr4 = distanceSqr3;
                distanceSqr3 = newDistance;
            } else if (distanceSqr4 >= newDistance) {
                closestIndex4 = cellIdx[i];
                distanceSqr4 = newDistance;
            }
        }

        Aquifer.FluidStatus closestStatus1 = this.getAquiferStatus(closestIndex1);
        double similarity12 = similarity(distanceSqr1, distanceSqr2);
        BlockState fluidState = closestStatus1.at(blockY);
        BlockState actualFluidState =
                SharedConstants.DEBUG_DISABLE_FLUID_GENERATION ? Blocks.AIR.defaultBlockState() : fluidState;
        if (similarity12 <= 0.0) {
            if (similarity12 >= FLOWING_UPDATE_SIMULARITY) {
                Aquifer.FluidStatus closestStatus2 = this.getAquiferStatus(closestIndex2);
                this.shouldScheduleFluidUpdate = !closestStatus1.equals(closestStatus2);
            } else {
                this.shouldScheduleFluidUpdate = false;
            }
            return actualFluidState;
        }

        if (fluidState.is(Blocks.WATER)
                && this.globalFluidPicker
                        .computeFluid(blockX, blockY - 1, blockZ)
                        .at(blockY - 1)
                        .is(Blocks.LAVA)) {
            this.shouldScheduleFluidUpdate = true;
            return actualFluidState;
        }

        MutableDouble barrierNoiseValue = this.ijwfps$barrierNoiseScratch;
        barrierNoiseValue.setValue(Double.NaN);
        Aquifer.FluidStatus closestStatus2 = this.getAquiferStatus(closestIndex2);
        double barrier12 = similarity12
                * this.calculatePressure(blockX, blockY, blockZ, barrierNoiseValue, closestStatus1, closestStatus2);
        if (density + barrier12 > 0.0) {
            this.shouldScheduleFluidUpdate = false;
            return NoiseColumn.SOLID;
        }

        Aquifer.FluidStatus closestStatus3 = this.getAquiferStatus(closestIndex3);
        double similarity13 = similarity(distanceSqr1, distanceSqr3);
        if (similarity13 > 0.0) {
            double barrier13 = similarity12
                    * similarity13
                    * this.calculatePressure(blockX, blockY, blockZ, barrierNoiseValue, closestStatus1, closestStatus3);
            if (density + barrier13 > 0.0) {
                this.shouldScheduleFluidUpdate = false;
                return NoiseColumn.SOLID;
            }
        }

        double similarity23 = similarity(distanceSqr2, distanceSqr3);
        if (similarity23 > 0.0) {
            double barrier23 = similarity12
                    * similarity23
                    * this.calculatePressure(blockX, blockY, blockZ, barrierNoiseValue, closestStatus2, closestStatus3);
            if (density + barrier23 > 0.0) {
                this.shouldScheduleFluidUpdate = false;
                return NoiseColumn.SOLID;
            }
        }

        boolean mayFlow12 = !closestStatus1.equals(closestStatus2);
        boolean mayFlow23 = similarity23 >= FLOWING_UPDATE_SIMULARITY && !closestStatus2.equals(closestStatus3);
        boolean mayFlow13 = similarity13 >= FLOWING_UPDATE_SIMULARITY && !closestStatus1.equals(closestStatus3);
        if (!mayFlow12 && !mayFlow23 && !mayFlow13) {
            this.shouldScheduleFluidUpdate = similarity13 >= FLOWING_UPDATE_SIMULARITY
                    && similarity(distanceSqr1, distanceSqr4) >= FLOWING_UPDATE_SIMULARITY
                    && !closestStatus1.equals(this.getAquiferStatus(closestIndex4));
        } else {
            this.shouldScheduleFluidUpdate = true;
        }
        return actualFluidState;
    }
}
