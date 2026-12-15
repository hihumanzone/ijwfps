package com.ijwfps.mixin.compat.sodium;

import com.ijwfps.core.chunk.IjwfpsBiomeSliceAccess;
import com.ijwfps.core.chunk.IjwfpsPalettedContainerAccess;
import com.ijwfps.core.chunk.IjwfpsUniformContainer;
import net.caffeinemc.mods.sodium.client.world.LevelSlice;
import net.caffeinemc.mods.sodium.client.world.PalettedContainerROExtension;
import net.caffeinemc.mods.sodium.client.world.biome.LevelBiomeSlice;
import net.caffeinemc.mods.sodium.client.world.cloned.ChunkRenderContext;
import net.caffeinemc.mods.sodium.client.world.cloned.ClonedChunkSection;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.Holder;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.chunk.PalettedContainerRO;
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
 * Eliminates up to 27 * 4,096 = 110,592 {@link Holder} biome array fills per chunk rebuild in
 * Sodium's {@link LevelBiomeSlice} when surrounding sections are uniform, and caches uniform
 * 3x3 horizontal biome planes for {@link LevelColorCache}.
 */
@Mixin(value = LevelBiomeSlice.class, remap = false)
public abstract class SodiumLevelBiomeSliceMixin implements IjwfpsBiomeSliceAccess {
    @Shadow
    @Final
    private Holder<Biome>[][] biomes;

    @Shadow
    private int blockX;

    @Shadow
    private int blockY;

    @Shadow
    private int blockZ;

    @SuppressWarnings("unchecked")
    @Unique
    private final Holder<Biome>[] ijwfps$uniformBiomes = new Holder[27];

    @Unique
    private final boolean[] ijwfps$uniformPlaneY = new boolean[3];

    @Unique
    private @Nullable Holder<Biome> ijwfps$singleGlobalBiome;

    @Unique
    private int ijwfps$blendRadius = 2;

    @Inject(method = "update", at = @At("HEAD"))
    private void ijwfps$captureBlendRadius(ClientLevel level, ChunkRenderContext context, CallbackInfo ci) {
        Integer r = Minecraft.getInstance().options.biomeBlendRadius().get();
        this.ijwfps$blendRadius = r != null ? Math.max(0, Math.min(r, 14)) : 2;
    }

    /**
     * @author IJWFPS
     * @reason Skip 4,096-element biome unpacking when section biome data is uniform or null, and
     * unpack only the needed neighbor border sub-box for mixed neighbor sections.
     */
    @Overwrite
    @SuppressWarnings("unchecked")
    private void copySectionBiomeData(
            ChunkRenderContext context, int sectionX, int sectionY, int sectionZ, Holder<Biome> defaultBiome) {
        int localIndex = LevelSlice.getLocalSectionIndex(sectionX, sectionY, sectionZ);
        ClonedChunkSection section = context.getSections()[localIndex];
        PalettedContainerRO<Holder<Biome>> biomeData = section.getBiomeData();
        Holder<Biome> uniform = IjwfpsUniformContainer.tryGetUniformValue(biomeData, defaultBiome);
        if (uniform != null) {
            this.ijwfps$uniformBiomes[localIndex] = uniform;
            return;
        }
        this.ijwfps$uniformBiomes[localIndex] = null;
        if ((sectionX != 1 || sectionY != 1 || sectionZ != 1)
                && biomeData instanceof IjwfpsPalettedContainerAccess<?> access) {
            int padXZ = 2 + this.ijwfps$blendRadius;
            int minX = sectionX == 0 ? Math.max(0, 16 - padXZ) : 0;
            int maxX = sectionX == 2 ? Math.min(15, padXZ - 1) : 15;
            int minY = sectionY == 0 ? 14 : 0;
            int maxY = sectionY == 2 ? 1 : 15;
            int minZ = sectionZ == 0 ? Math.max(0, 16 - padXZ) : 0;
            int maxZ = sectionZ == 2 ? Math.min(15, padXZ - 1) : 15;
            if (minX <= maxX && minY <= maxY && minZ <= maxZ) {
                ((IjwfpsPalettedContainerAccess<Holder<Biome>>) access)
                        .ijwfps$unpackSubBox(this.biomes[localIndex], minX, minY, minZ, maxX, maxY, maxZ);
            }
            return;
        }
        PalettedContainerROExtension.of(biomeData).sodium$unpack(this.biomes[localIndex]);
    }

    @Inject(method = "copyBiomeData", at = @At("RETURN"))
    private void ijwfps$summarizeUniformity(Level level, ChunkRenderContext context, CallbackInfo ci) {
        Holder<Biome> global = this.ijwfps$uniformBiomes[0];
        for (int sy = 0; sy < 3; sy++) {
            int base = sy * 9;
            boolean planeUniform = true;
            for (int i = 0; i < 9; i++) {
                Holder<Biome> b = this.ijwfps$uniformBiomes[base + i];
                if (b == null) {
                    planeUniform = false;
                    global = null;
                    break;
                }
                if (global != null && b != global && !global.equals(b)) {
                    global = null;
                }
            }
            this.ijwfps$uniformPlaneY[sy] = planeUniform;
        }
        this.ijwfps$singleGlobalBiome = global;
    }

    /**
     * @author IJWFPS
     * @reason Fast constant-biome return across uniform sections or uniform 3x3x3 neighborhood.
     */
    @Overwrite
    public Holder<Biome> getBiome(int blockX, int blockY, int blockZ) {
        Holder<Biome> global = this.ijwfps$singleGlobalBiome;
        if (global != null) {
            return global;
        }
        int relBlockX = blockX - this.blockX;
        int relBlockY = blockY - this.blockY;
        int relBlockZ = blockZ - this.blockZ;
        int sectionIdx = LevelSlice.getLocalSectionIndex(relBlockX >> 4, relBlockY >> 4, relBlockZ >> 4);
        Holder<Biome> uniform = this.ijwfps$uniformBiomes[sectionIdx];
        if (uniform != null) {
            return uniform;
        }
        return this.biomes[sectionIdx][LevelSlice.getLocalBlockIndex(relBlockX & 15, relBlockY & 15, relBlockZ & 15)];
    }

    @Override
    public @Nullable Holder<Biome> ijwfps$singleGlobalBiome() {
        return this.ijwfps$singleGlobalBiome;
    }

    @Override
    public boolean ijwfps$isUniformPlaneY(int sectionY) {
        return sectionY >= 0 && sectionY < 3 && this.ijwfps$uniformPlaneY[sectionY];
    }

    @Override
    public int ijwfps$blockY() {
        return this.blockY;
    }
}
