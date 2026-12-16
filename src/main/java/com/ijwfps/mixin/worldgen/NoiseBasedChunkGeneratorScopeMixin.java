package com.ijwfps.mixin.worldgen;

import com.ijwfps.core.worldgen.IjwfpsDensityFloatPool;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import java.util.Set;
import net.minecraft.core.Holder;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;

/**
 * Establishes strict per-chunk terrain-build scope for worker-thread surface {@code DensityBuffer}
 * reuse inside {@link NoiseBasedChunkGenerator#buildTerrain} ({@code V3-F1}).
 */
@Mixin(NoiseBasedChunkGenerator.class)
public abstract class NoiseBasedChunkGeneratorScopeMixin {
    @WrapMethod(
            method =
                    "buildTerrain(Lnet/minecraft/world/level/chunk/ChunkAccess;Lnet/minecraft/world/level/levelgen/blending/Blender;Lnet/minecraft/world/level/levelgen/RandomState;Lnet/minecraft/world/level/StructureManager;Lnet/minecraft/server/level/WorldGenRegion;Ljava/util/Set;Lnet/minecraft/world/level/levelgen/NoiseSettings;)Lnet/minecraft/world/level/chunk/ChunkAccess;")
    private ChunkAccess ijwfps$scopeSurfaceBufferPool(
            ChunkAccess chunk,
            Blender blender,
            RandomState randomState,
            StructureManager structureManager,
            @Nullable WorldGenRegion carverBiomeRegion,
            Set<Holder<Biome>> possibleBiomes,
            NoiseSettings noiseSettings,
            Operation<ChunkAccess> original) {
        IjwfpsDensityFloatPool.enterTerrainBuildScope();
        try {
            return original.call(
                    chunk, blender, randomState, structureManager, carverBiomeRegion, possibleBiomes, noiseSettings);
        } finally {
            IjwfpsDensityFloatPool.exitTerrainBuildScope();
        }
    }
}
