package com.ijwfps.mixin.d11_worldgen.ore_feature;

import com.ijwfps.core.worldgen.OreFeatureScratch;
import java.util.List;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.feature.AbstractOreFeature;
import net.minecraft.world.level.levelgen.feature.BlockReplacement;
import net.minecraft.world.level.levelgen.feature.OreFeature;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;

/**
 * Eliminates per-vein heap {@code double[]}, {@code int[]}, {@code ImmutableCollections$ListItr},
 * and {@code BulkSectionAccess} hash-map allocations inside {@link OreFeature#doPlace}.
 */
@Mixin(OreFeature.class)
public abstract class OreFeatureFastMixin extends AbstractOreFeature {
    protected OreFeatureFastMixin(List<BlockReplacement> targetStates, int size, float discardChanceOnAirExposure) {
        super(targetStates, size, discardChanceOnAirExposure);
    }

    /**
     * @author IJWFPS
     * @reason Reuse worker-thread scratch arrays, avoid list iterator churn, and pool section lookups.
     */
    @Overwrite
    protected boolean doPlace(
            WorldGenLevel level,
            RandomSource random,
            double x0,
            double x1,
            double z0,
            double z1,
            double y0,
            double y1,
            int xStart,
            int zStart,
            int sizeXZ) {
        int placed = 0;
        BlockPos.MutableBlockPos orePos = new BlockPos.MutableBlockPos();
        OreFeatureScratch scratch = OreFeatureScratch.THREAD_LOCAL.get();
        int count = this.size;
        double[] data = scratch.acquireData(count * 4);
        double maxRadius = 0.0;

        for (int i = 0; i < count; i++) {
            float step = (float) i / count;
            double xx = Mth.lerp(step, x0, x1);
            double yy = Mth.lerp(step, y0, y1);
            double zz = Mth.lerp(step, z0, z1);
            double ss = random.nextDouble() * count / 16.0;
            double r = ((Mth.sin((float) Math.PI * step) + 1.0F) * ss + 1.0) / 2.0;
            int base = i * 4;
            data[base] = xx;
            data[base + 1] = yy;
            data[base + 2] = zz;
            data[base + 3] = r;
            maxRadius = Math.max(maxRadius, r);
        }

        double stepDist = Mth.length(x1 - x0, y1 - y0, z1 - z0) / count;

        for (int i = 0; i < count - 1; i++) {
            double radius = data[i * 4 + 3];
            if (!(radius <= 0.0)) {
                for (int j = i + 1; j < count; j++) {
                    double otherRadius = data[j * 4 + 3];
                    if (!(otherRadius <= 0.0)) {
                        double dist = (j - i) * stepDist;
                        double dr = radius - otherRadius;
                        if (dr * dr > dist * dist) {
                            if (!(dr > 0.0)) {
                                data[i * 4 + 3] = -1.0;
                                break;
                            }
                            data[j * 4 + 3] = -1.0;
                        }
                        if (dist > maxRadius) {
                            break;
                        }
                    }
                }
            }
        }

        int lowestAllowedY = level.getMinY();
        int highestAllowedY = level.getMaxY();
        int gridMaxX = xStart + sizeXZ - 1;
        int gridMaxZ = zStart + sizeXZ - 1;
        int colLen = sizeXZ * sizeXZ;
        int[] columnMinY = scratch.acquireColumnMinY(colLen);
        int[] columnMaxY = scratch.acquireColumnMaxY(colLen);
        int touchedMinX = sizeXZ;
        int touchedMaxX = -1;
        int touchedMinZ = sizeXZ;
        int touchedMaxZ = -1;

        for (int i = 0; i < count; i++) {
            int base = i * 4;
            double r = data[base + 3];
            if (!(r < 0.0)) {
                double rSq = Mth.square(r);
                double xx = data[base];
                double yy = data[base + 1];
                double zz = data[base + 2];
                int xMin = Math.max(Mth.floor(xx - r), xStart);
                int zMin = Math.max(Mth.floor(zz - r), zStart);
                int xMax = Math.clamp(Mth.floor(xx + r), xMin, gridMaxX);
                int zMax = Math.clamp(Mth.floor(zz + r), zMin, gridMaxZ);
                touchedMinX = Math.min(touchedMinX, xMin - xStart);
                touchedMaxX = Math.max(touchedMaxX, xMax - xStart);
                touchedMinZ = Math.min(touchedMinZ, zMin - zStart);
                touchedMaxZ = Math.max(touchedMaxZ, zMax - zStart);

                for (int x = xMin; x <= xMax; x++) {
                    double dx = x + 0.5 - xx;
                    double remainingAfterXSqr = rSq - dx * dx;
                    if (!(remainingAfterXSqr <= 0.0)) {
                        int rowOffset = (x - xStart) * sizeXZ - zStart;
                        for (int z = zMin; z <= zMax; z++) {
                            double dz = z + 0.5 - zz;
                            double remainingSqr = remainingAfterXSqr - dz * dz;
                            if (!(remainingSqr <= 0.0)) {
                                double halfSpan = Math.sqrt(remainingSqr);
                                int yLow = Math.max(Mth.floor(yy - 0.5 - halfSpan) + 1, lowestAllowedY);
                                int yHigh = Math.min(Mth.ceil(yy - 0.5 + halfSpan) - 1, highestAllowedY);
                                if (yLow <= yHigh) {
                                    int index = rowOffset + z;
                                    columnMinY[index] = Math.min(columnMinY[index], yLow);
                                    columnMaxY[index] = Math.max(columnMaxY[index], yHigh);
                                }
                            }
                        }
                    }
                }
            }
        }

        List<BlockReplacement> targets = this.targetStates;
        int targetCount = targets.size();
        boolean checkAir = this.discardChanceOnAirExposure > 0.0F;
        Function<BlockPos, BlockState> getBlockState = checkAir ? scratch.getBlockStateFunction() : null;
        scratch.beginSections(level);
        try {
            int activeSectionX = Integer.MIN_VALUE;
            int activeSectionY = Integer.MIN_VALUE;
            int activeSectionZ = Integer.MIN_VALUE;
            LevelChunkSection section = null;

            for (int gridX = touchedMinX; gridX <= touchedMaxX; gridX++) {
                int x = xStart + gridX;
                int sectionRelativeX = SectionPos.sectionRelative(x);
                int sectionX = SectionPos.blockToSectionCoord(x);
                int rowOffset = gridX * sizeXZ;

                for (int gridZ = touchedMinZ; gridZ <= touchedMaxZ; gridZ++) {
                    int index = rowOffset + gridZ;
                    int yMin = columnMinY[index];
                    if (yMin != Integer.MAX_VALUE) {
                        int yMax = columnMaxY[index];
                        int z = zStart + gridZ;
                        int sectionRelativeZ = SectionPos.sectionRelative(z);
                        int sectionZ = SectionPos.blockToSectionCoord(z);
                        boolean canWriteWholeColumn = level.ensureCanWrite(orePos.set(x, yMin, z))
                                && (yMax == yMin || level.ensureCanWrite(orePos.set(x, yMax, z)));

                        for (int y = yMin; y <= yMax; y++) {
                            orePos.setY(y);
                            if (canWriteWholeColumn || level.ensureCanWrite(orePos)) {
                                int sectionY = SectionPos.blockToSectionCoord(y);
                                if (sectionX != activeSectionX
                                        || sectionY != activeSectionY
                                        || sectionZ != activeSectionZ) {
                                    section = scratch.getSection(orePos);
                                    activeSectionX = sectionX;
                                    activeSectionY = sectionY;
                                    activeSectionZ = sectionZ;
                                }

                                if (section != null) {
                                    int sectionRelativeY = SectionPos.sectionRelative(y);
                                    BlockState blockState =
                                            section.getBlockState(sectionRelativeX, sectionRelativeY, sectionRelativeZ);

                                    for (int t = 0; t < targetCount; t++) {
                                        BlockReplacement targetState = targets.get(t);
                                        if (targetState.target().test(blockState, orePos, random)) {
                                            if (!checkAir || this.checkAirExposure(getBlockState, random, orePos)) {
                                                section.setBlockState(
                                                        sectionRelativeX,
                                                        sectionRelativeY,
                                                        sectionRelativeZ,
                                                        targetState.state(),
                                                        false);
                                                placed++;
                                            }
                                            break;
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        } finally {
            scratch.endSections();
        }

        return placed > 0;
    }
}
