package com.ijwfps.mixin.render;

import com.ijwfps.core.render.ClientLevelLightEpoch;
import com.ijwfps.core.render.RenderThreadStack;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.core.BlockPos;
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
    private long ijwfps$cachedLightBlockKey;

    @Unique
    private long ijwfps$cachedLightEpoch = -1L;

    @Unique
    private int ijwfps$cachedLightValue;

    /**
     * @author IJWFPS
     * @reason Caches block light coordinates per (blockPos, ClientLevelLightEpoch) and uses a reusable MutableBlockPos.
     */
    @Overwrite
    protected int getLightCoords(float partialTick) {
        int bx = Mth.floor(this.x);
        int by = Mth.floor(this.y);
        int bz = Mth.floor(this.z);
        long blockKey = BlockPos.asLong(bx, by, bz);
        if (this.level instanceof ClientLevelLightEpoch epochSource) {
            long epoch = epochSource.ijwfps$lightEpoch();
            if (this.ijwfps$cachedLightEpoch == epoch && this.ijwfps$cachedLightBlockKey == blockKey) {
                return this.ijwfps$cachedLightValue;
            }
            BlockPos.MutableBlockPos pos = RenderThreadStack.acquireMutableBlockPos().set(bx, by, bz);
            int value = this.level.hasChunkAt(pos) ? LightCoordsUtil.getLightCoords(this.level, pos) : LightCoordsUtil.FULL_SKY;
            this.ijwfps$cachedLightBlockKey = blockKey;
            this.ijwfps$cachedLightEpoch = epoch;
            this.ijwfps$cachedLightValue = value;
            return value;
        }
        BlockPos.MutableBlockPos pos = RenderThreadStack.acquireMutableBlockPos().set(bx, by, bz);
        return this.level.hasChunkAt(pos) ? LightCoordsUtil.getLightCoords(this.level, pos) : LightCoordsUtil.FULL_SKY;
    }
}
