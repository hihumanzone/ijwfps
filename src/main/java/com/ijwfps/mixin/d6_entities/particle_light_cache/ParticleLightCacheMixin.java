package com.ijwfps.mixin.d6_entities.particle_light_cache;

import com.ijwfps.bridge.render.ClientLevelLightEpoch;
import com.ijwfps.core.render.RenderThreadStack;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.Mth;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

/**
 * Eliminates per-frame {@code BlockPos.containing()} heap allocations and redundant world lighting
 * queries inside {@link Particle#getLightCoords(float)} by caching packed block light/sky coordinates
 * keyed by block coordinates and {@link ClientLevelLightEpoch}.
 */
@Mixin(Particle.class)
public abstract class ParticleLightCacheMixin {
    @Shadow
    @Final
    protected ClientLevel level;

    @Shadow
    protected double x;

    @Shadow
    protected double y;

    @Shadow
    protected double z;

    @Unique
    private int ijwfps$cachedBx = Integer.MIN_VALUE;

    @Unique
    private int ijwfps$cachedBy = Integer.MIN_VALUE;

    @Unique
    private int ijwfps$cachedBz = Integer.MIN_VALUE;

    @Unique
    private long ijwfps$cachedLightEpoch = -1L;

    @Unique
    private int ijwfps$cachedLightValue;

    /**
     * @author IJWFPS
     * @reason Caches block light coordinates per (block coords, ClientLevelLightEpoch) using MutableBlockPos.
     */
    @Overwrite
    protected int getLightCoords(float partialTick) {
        int bx = Mth.floor(this.x);
        int by = Mth.floor(this.y);
        int bz = Mth.floor(this.z);
        if (this.level instanceof ClientLevelLightEpoch epochSource) {
            long epoch = epochSource.ijwfps$lightEpoch();
            if (this.ijwfps$cachedLightEpoch == epoch
                    && this.ijwfps$cachedBx == bx
                    && this.ijwfps$cachedBy == by
                    && this.ijwfps$cachedBz == bz) {
                return this.ijwfps$cachedLightValue;
            }
            BlockPos.MutableBlockPos pos =
                    RenderThreadStack.acquireMutableBlockPos().set(bx, by, bz);
            int value = this.level.hasChunk(SectionPos.blockToSectionCoord(bx), SectionPos.blockToSectionCoord(bz))
                    ? LightCoordsUtil.getLightCoords(this.level, pos)
                    : LightCoordsUtil.FULL_SKY;
            this.ijwfps$cachedBx = bx;
            this.ijwfps$cachedBy = by;
            this.ijwfps$cachedBz = bz;
            this.ijwfps$cachedLightEpoch = epoch;
            this.ijwfps$cachedLightValue = value;
            return value;
        }
        BlockPos.MutableBlockPos pos =
                RenderThreadStack.acquireMutableBlockPos().set(bx, by, bz);
        return this.level.hasChunk(SectionPos.blockToSectionCoord(bx), SectionPos.blockToSectionCoord(bz))
                ? LightCoordsUtil.getLightCoords(this.level, pos)
                : LightCoordsUtil.FULL_SKY;
    }
}
