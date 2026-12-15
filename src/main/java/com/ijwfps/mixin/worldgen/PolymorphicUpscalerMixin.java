package com.ijwfps.mixin.worldgen;

import com.ijwfps.core.noise.UpscalerScratch;
import net.minecraft.world.level.levelgen.densityfunction.DensityBuffer;
import net.minecraft.world.level.levelgen.densityfunction.DensityVolume;
import net.minecraft.world.level.levelgen.densityfunction.op.upscale.PolymorphicUpscaler;
import net.minecraft.world.level.levelgen.densityfunction.op.upscale.UpscaleFunction;
import net.minecraft.world.level.levelgen.densityfunction.op.upscale.Upscaler;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Eliminates per-call float[] heap allocations in {@link PolymorphicUpscaler#doUpscale}
 * and writes linear/nearest Y spans directly into backing {@code float[]} buffers.
 */
@Mixin(PolymorphicUpscaler.class)
public abstract class PolymorphicUpscalerMixin {
    @Shadow @Final private UpscaleFunction.Mode modeX;
    @Shadow @Final private UpscaleFunction.Mode modeY;
    @Shadow @Final private UpscaleFunction.Mode modeZ;
    @Shadow @Final private int sampleCountX;
    @Shadow @Final private int sampleCountY;
    @Shadow @Final private int sampleCountZ;
    @Shadow @Final private int sampleStrideY;
    @Shadow @Final private int sampleStrideZ;
    @Shadow @Final private int sampleStrideX;
    @Shadow @Final private int cellSizeX;
    @Shadow @Final private int cellSizeY;
    @Shadow @Final private int cellSizeZ;
    @Shadow @Final private float cellSizeYInv;
    @Shadow @Final private float cellSizeZInv;
    @Shadow @Final private Upscaler.Coefficients[] coefficientsX;
    @Shadow @Final private Upscaler.Coefficients[] coefficientsY;
    @Shadow @Final private Upscaler.Coefficients[] coefficientsZ;

    @Inject(method = "doUpscale", at = @At("HEAD"), cancellable = true)
    private void ijwfps$doUpscaleFast(
            Upscaler.AxisPlan planX,
            Upscaler.AxisPlan planY,
            Upscaler.AxisPlan planZ,
            DensityBuffer output,
            DensityVolume outputVolume,
            DensityBuffer input,
            DensityVolume inputVolume,
            CallbackInfo ci
    ) {
        if (planX.mode() != this.modeX
                || planY.mode() != this.modeY
                || planZ.mode() != this.modeZ
                || planX.cellSize() != this.cellSizeX
                || planY.cellSize() != this.cellSizeY
                || planZ.cellSize() != this.cellSizeZ) {
            throw new IllegalArgumentException(
                    "Invalid plans (" + planX + ", " + planY + ", " + planZ + ") for upscaler " + this
            );
        }

        final UpscalerScratch scratch = UpscalerScratch.get();
        final float[] samples = scratch.samples(this.sampleCountX * this.sampleCountY * this.sampleCountZ);
        final float[] valuesX = scratch.valuesX(this.sampleStrideX);
        final float[] valuesZ = scratch.valuesZ(this.sampleStrideZ);

        final float[] inputArr = input.asArrayUnsafe();
        final float[] outputArr = output.asArrayUnsafe();
        final int inSizeX = inputVolume.sizeX();
        final int inSizeY = inputVolume.sizeY();
        final int inSizeZ = inputVolume.sizeZ();
        final int maxInX = inSizeX - 1;
        final int maxInY = inSizeY - 1;
        final int maxInZ = inSizeZ - 1;

        final int countOutZ = planZ.cellOutputCount();
        final int countOutX = planX.cellOutputCount();
        final int countOutY = planY.cellOutputCount();
        final int minCellOutZ = planZ.minCellOutput();
        final int minCellOutX = planX.minCellOutput();
        final int minCellOutY = planY.minCellOutput();

        for (int cellZ = 0; cellZ < countOutZ; cellZ++) {
            int outZ = minCellOutZ + cellZ * this.cellSizeZ;
            for (int cellX = 0; cellX < countOutX; cellX++) {
                int outX = minCellOutX + cellX * this.cellSizeX;

                for (int sx = 0; sx < this.sampleCountX; sx++) {
                    int ix = Math.min(cellX + sx, maxInX);
                    for (int sz = 0; sz < this.sampleCountZ; sz++) {
                        int iz = Math.min(cellZ + sz, maxInZ);
                        int baseDst = sx * this.sampleStrideX + sz * this.sampleStrideZ;
                        int baseSrc = (ix * inSizeZ + iz) * inSizeY;
                        for (int sy = 0; sy < this.sampleCountY; sy++) {
                            int iy = Math.min(sy, maxInY);
                            samples[baseDst + sy * this.sampleStrideY] = inputArr[baseSrc + iy];
                        }
                    }
                }

                this.ijwfps$fillCell(outputArr, outputVolume, outX, minCellOutY, outZ, samples, valuesX, valuesZ);

                final int lastY = this.sampleCountY - 1;
                final int sStrideY = this.sampleStrideY;
                for (int cellY = 1; cellY < countOutY; cellY++) {
                    int outY = minCellOutY + cellY * this.cellSizeY;
                    int iy = Math.min(cellY + lastY, maxInY);

                    for (int sx = 0; sx < this.sampleCountX; sx++) {
                        int ix = Math.min(cellX + sx, maxInX);
                        for (int sz = 0; sz < this.sampleCountZ; sz++) {
                            int iz = Math.min(cellZ + sz, maxInZ);
                            int base = sx * this.sampleStrideX + sz * this.sampleStrideZ;
                            for (int sy = 1; sy < this.sampleCountY; sy++) {
                                int dstPos = base + sy * sStrideY;
                                samples[dstPos - sStrideY] = samples[dstPos];
                            }
                            samples[base + lastY * sStrideY] = inputArr[(ix * inSizeZ + iz) * inSizeY + iy];
                        }
                    }

                    this.ijwfps$fillCell(outputArr, outputVolume, outX, outY, outZ, samples, valuesX, valuesZ);
                }
            }
        }
        ci.cancel();
    }

    @Unique
    private void ijwfps$fillCell(
            float[] out,
            DensityVolume outputVolume,
            int cellX,
            int cellY,
            int cellZ,
            float[] samples,
            float[] valuesX,
            float[] valuesZ
    ) {
        int minX = this.cellSizeX == 1 ? 0 : Math.max(0, -cellX);
        int minY = this.cellSizeY == 1 ? 0 : Math.max(0, -cellY);
        int minZ = this.cellSizeZ == 1 ? 0 : Math.max(0, -cellZ);
        int maxX = this.cellSizeX == 1 ? 0 : Math.min(this.cellSizeX, outputVolume.sizeX() - cellX) - 1;
        int maxY = this.cellSizeY == 1 ? 0 : Math.min(this.cellSizeY, outputVolume.sizeY() - cellY) - 1;
        int maxZ = this.cellSizeZ == 1 ? 0 : Math.min(this.cellSizeZ, outputVolume.sizeZ() - cellZ) - 1;

        int strideX = outputVolume.strideX();
        int strideZ = outputVolume.strideZ();
        int baseIdx = outputVolume.indexUnchecked(cellX + minX, cellY + minY, cellZ + minZ);

        for (int x = minX; x <= maxX; x++) {
            Upscaler.Coefficients cx = this.coefficientsX[x];
            for (int i = 0; i < this.sampleStrideX; i++) {
                valuesX[i] = cx.multiply(samples, i, this.sampleStrideX);
            }
            this.ijwfps$fillCellZy(out, valuesX, valuesZ, minZ, maxZ, minY, maxY, baseIdx, strideZ);
            baseIdx += strideX;
        }
    }

    @Unique
    private void ijwfps$fillCellZy(
            float[] out,
            float[] valuesX,
            float[] valuesZ,
            int minZ,
            int maxZ,
            int minY,
            int maxY,
            int baseIdx,
            int strideZ
    ) {
        if (this.modeZ == UpscaleFunction.Mode.INTERPOLATE_LINEAR
                && this.modeY == UpscaleFunction.Mode.NEAREST_NEIGHBOR) {
            float v0 = valuesX[0];
            float step = (valuesX[1] - v0) * this.cellSizeZInv;
            for (int z = minZ; z <= maxZ; z++) {
                float val = v0 + step * (float) z;
                for (int y = minY, idx = baseIdx; y <= maxY; y++, idx++) {
                    out[idx] = val;
                }
                baseIdx += strideZ;
            }
            return;
        }

        for (int z = minZ; z <= maxZ; z++) {
            Upscaler.Coefficients cz = this.coefficientsZ[z];
            for (int i = 0; i < this.sampleStrideZ; i++) {
                valuesZ[i] = cz.multiply(valuesX, i, this.sampleStrideZ);
            }
            this.ijwfps$fillCellY(out, valuesZ, minY, maxY, baseIdx);
            baseIdx += strideZ;
        }
    }

    @Unique
    private void ijwfps$fillCellY(float[] out, float[] valuesZ, int minY, int maxY, int baseIdx) {
        if (this.modeY == UpscaleFunction.Mode.NEAREST_NEIGHBOR) {
            float v = valuesZ[0];
            for (int y = minY; y <= maxY; y++) {
                out[baseIdx++] = v;
            }
        } else if (this.modeY == UpscaleFunction.Mode.INTERPOLATE_LINEAR) {
            float v0 = valuesZ[0];
            float step = (valuesZ[this.sampleStrideY] - v0) * this.cellSizeYInv;
            for (int y = minY; y <= maxY; y++) {
                out[baseIdx++] = v0 + step * (float) y;
            }
        } else {
            for (int y = minY; y <= maxY; y++) {
                out[baseIdx++] = this.coefficientsY[y].multiply(valuesZ, 0, this.sampleStrideY);
            }
        }
    }
}
