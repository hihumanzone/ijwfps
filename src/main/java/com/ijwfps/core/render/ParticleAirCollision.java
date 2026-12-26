package com.ijwfps.core.render;

import java.lang.reflect.Method;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.core.SectionPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.phys.AABB;

/**
 * Sound, zero-allocation empty-collision check for {@link Particle#move(double, double, double)},
 * restoring a Lithium-equivalent air fast path on Minecraft 26.4's {@code CollisionContext}
 * overload of {@code Entity.collideBoundingBox}.
 *
 * <p>Soundness guarantee: returns {@code true} ONLY when every non-corner block inside the exact
 * {@code BlockCollisions} {@code Cursor3D} swept region is guaranteed to produce an empty collision
 * shape (empty air sections, air blocks, water/lava blocks, or outer-shell blocks that cannot
 * satisfy {@code hasLargeCollisionShape} / {@code MOVING_PISTON}). Any other block returns
 * {@code false}, delegating verbatim to vanilla {@code Entity.collideBoundingBox}.
 */
public final class ParticleAirCollision {
    private static final int MAX_SPAN = 4;

    private static final ClassValue<Boolean> USES_STANDARD_BB = new ClassValue<>() {
        @Override
        protected Boolean computeValue(Class<?> type) {
            return !overridesMethod(type, "getBoundingBox")
                    && !overridesMethod(type, "setBoundingBox", AABB.class)
                    && !overridesMethod(type, "setLocationFromBoundingbox");
        }
    };

    private ParticleAirCollision() {}

    public static boolean usesStandardBoundingBox(Class<?> particleClass) {
        return USES_STANDARD_BB.get(particleClass);
    }

    private static boolean overridesMethod(Class<?> type, String name, Class<?>... params) {
        Class<?> cur = type;
        while (cur != null && cur != Particle.class && cur != Object.class) {
            try {
                Method m = cur.getDeclaredMethod(name, params);
                if (m != null) {
                    return true;
                }
            } catch (NoSuchMethodException ignored) {
                // Keep walking superclass chain up to Particle.
            }
            cur = cur.getSuperclass();
        }
        return false;
    }

    /**
     * Pure geometric helper matching {@code BlockCollisions}'s {@code Cursor3D} bounds for unit
     * testing and runtime checks.
     */
    public static boolean hasNoBlockCollisions(
            ClientLevel level,
            double minX,
            double minY,
            double minZ,
            double maxX,
            double maxY,
            double maxZ,
            double xa,
            double ya,
            double za) {
        double sMinX = xa < 0.0 ? minX + xa : minX;
        double sMaxX = xa > 0.0 ? maxX + xa : maxX;
        double sMinY = ya < 0.0 ? minY + ya : minY;
        double sMaxY = ya > 0.0 ? maxY + ya : maxY;
        double sMinZ = za < 0.0 ? minZ + za : minZ;
        double sMaxZ = za > 0.0 ? maxZ + za : maxZ;

        int x0 = Mth.floor(sMinX - 1.0E-7) - 1;
        int x1 = Mth.floor(sMaxX + 1.0E-7) + 1;
        int y0 = Mth.floor(sMinY - 1.0E-7) - 1;
        int y1 = Mth.floor(sMaxY + 1.0E-7) + 1;
        int z0 = Mth.floor(sMinZ - 1.0E-7) - 1;
        int z1 = Mth.floor(sMaxZ + 1.0E-7) + 1;

        if (x1 - x0 > MAX_SPAN || y1 - y0 > MAX_SPAN || z1 - z0 > MAX_SPAN) {
            return false;
        }

        int worldMinY = level.getMinY();
        int worldMaxY = level.getMaxY();
        if (y1 < worldMinY || y0 > worldMaxY) {
            return true;
        }

        int clampedY0 = Math.max(y0, worldMinY);
        int clampedY1 = Math.min(y1, worldMaxY);

        int cx0 = SectionPos.blockToSectionCoord(x0);
        int cx1 = SectionPos.blockToSectionCoord(x1);
        int cz0 = SectionPos.blockToSectionCoord(z0);
        int cz1 = SectionPos.blockToSectionCoord(z1);

        for (int cz = cz0; cz <= cz1; cz++) {
            int chunkMinZ = Math.max(z0, cz << 4);
            int chunkMaxZ = Math.min(z1, (cz << 4) + 15);
            for (int cx = cx0; cx <= cx1; cx++) {
                BlockGetter chunkGetter = level.getChunkForCollisions(cx, cz);
                if (chunkGetter == null) {
                    continue;
                }
                if (!(chunkGetter instanceof LevelChunk chunk)) {
                    return false;
                }
                int chunkMinX = Math.max(x0, cx << 4);
                int chunkMaxX = Math.min(x1, (cx << 4) + 15);

                int sec0 = chunk.getSectionIndex(clampedY0);
                int sec1 = chunk.getSectionIndex(clampedY1);
                for (int secIdx = sec0; secIdx <= sec1; secIdx++) {
                    LevelChunkSection section = chunk.getSection(secIdx);
                    if (section.hasOnlyAir()) {
                        continue;
                    }
                    int secBaseY = chunk.getSectionYFromSectionIndex(secIdx) << 4;
                    int secMinY = Math.max(clampedY0, secBaseY);
                    int secMaxY = Math.min(clampedY1, secBaseY + 15);

                    for (int y = secMinY; y <= secMaxY; y++) {
                        int yEdge = (y == y0 || y == y1) ? 1 : 0;
                        int ly = y & 15;
                        for (int z = chunkMinZ; z <= chunkMaxZ; z++) {
                            int yzEdge = yEdge + ((z == z0 || z == z1) ? 1 : 0);
                            int lz = z & 15;
                            for (int x = chunkMinX; x <= chunkMaxX; x++) {
                                int faceType = yzEdge + ((x == x0 || x == x1) ? 1 : 0);
                                if (faceType == 3) {
                                    continue;
                                }
                                BlockState state = section.getBlockState(x & 15, ly, lz);
                                if (state.isAir()) {
                                    continue;
                                }
                                if (faceType == 1) {
                                    if (!state.hasLargeCollisionShape()) {
                                        continue;
                                    }
                                    return false;
                                }
                                if (faceType == 2) {
                                    if (!state.is(Blocks.MOVING_PISTON)) {
                                        continue;
                                    }
                                    return false;
                                }
                                // faceType == 0 (interior): only unconditionally collision-empty fluids pass;
                                // every other non-air block delegates verbatim to vanilla BlockCollisions.
                                if (state.getBlock() != Blocks.WATER && state.getBlock() != Blocks.LAVA) {
                                    return false;
                                }
                            }
                        }
                    }
                }
            }
        }
        return true;
    }
}
