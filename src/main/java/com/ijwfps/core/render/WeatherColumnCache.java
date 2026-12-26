package com.ijwfps.core.render;

import com.ijwfps.bridge.render.ClientLevelLightEpoch;
import com.ijwfps.bridge.render.FrustumFastAccess;
import com.ijwfps.bridge.render.WeatherRenderStateFastAccess;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Field;
import java.nio.ByteBuffer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.state.level.WeatherRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.util.ARGB;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import org.lwjgl.system.MemoryUtil;

/**
 * L1-resident column grid cache and direct {@code ParticleVertex} emitter for
 * {@code WeatherEffectRenderer}.
 *
 * <p>Caches per-column heightmap, precipitation type, light coordinates, and deterministic RNG
 * parameters keyed by {@code (ClientLevel, cameraBlockX/Y/Z, radius, ClientLevelLightEpoch)}.
 * Preserves exact 1:1 parity with both Vanilla (when MoreCulling rain culling is disabled or
 * absent) and MoreCulling (when {@code MoreCulling.CONFIG.rainCulling} is active), using zero
 * {@code AABB}/{@code ColumnInstance} heap allocations and a persistent native staging buffer freed
 * on {@link #close()}.
 */
public final class WeatherColumnCache {
    private static final int MAX_SUPPORTED_RADIUS = 15;
    private static final int MAX_CELLS = (2 * MAX_SUPPORTED_RADIUS + 1) * (2 * MAX_SUPPORTED_RADIUS + 1);

    private @Nullable ClientLevel cachedLevel;
    private int cachedCamX;
    private int cachedCamY;
    private int cachedCamZ;
    private int cachedRadius = -1;
    private long cachedLightEpoch = Long.MIN_VALUE;
    private int cachedLevelHeight;

    private int rainCount;
    private final int[] rainX = new int[MAX_CELLS];
    private final int[] rainZ = new int[MAX_CELLS];
    private final int[] rainY0 = new int[MAX_CELLS];
    private final int[] rainY1 = new int[MAX_CELLS];
    private final int[] rainTerrainY = new int[MAX_CELLS];
    private final int[] rainLight = new int[MAX_CELLS];
    private final int[] rainTickOffset = new int[MAX_CELLS];
    private final float[] rainSpeed = new float[MAX_CELLS];

    private int snowCount;
    private final int[] snowX = new int[MAX_CELLS];
    private final int[] snowZ = new int[MAX_CELLS];
    private final int[] snowY0 = new int[MAX_CELLS];
    private final int[] snowY1 = new int[MAX_CELLS];
    private final int[] snowTerrainY = new int[MAX_CELLS];
    private final int[] snowLight = new int[MAX_CELLS];
    private final double[] snowRandU = new double[MAX_CELLS];
    private final float[] snowGaussU = new float[MAX_CELLS];
    private final double[] snowRandV = new double[MAX_CELLS];
    private final float[] snowGaussV = new float[MAX_CELLS];

    private @Nullable ByteBuffer nativeVertexBuffer;
    private int nativeVertexCapacity;

    public static float computeRainVOffset(long ticks, int tickOffset, float rainSpeed, float partialTicks) {
        int wrappedTicks = (int) (ticks & 131071L);
        float textureOffset = -(wrappedTicks + tickOffset + partialTicks) / 32.0F * rainSpeed;
        return textureOffset % 32.0F;
    }

    public static float computeSnowUOffset(long ticks, double randU, float gaussU, float partialTicks) {
        int wrappedTicks = (int) (ticks & 131071L);
        float time = wrappedTicks + partialTicks;
        return (float) (randU + time * 0.01F * gaussU);
    }

    public static float computeSnowVOffset(long ticks, double randV, float gaussV, float partialTicks) {
        int wrappedTicks = (int) (ticks & 131071L);
        float time = wrappedTicks + partialTicks;
        float v = (float) (randV + time * gaussV * 0.001F);
        float vOffset = -((float) (ticks & 511L) + partialTicks) / 512.0F;
        return vOffset + v;
    }

    public static int computeColumnSeed(int x, int z) {
        return x * x * 3121 + x * 45238971 ^ z * z * 418711 + z * 13761;
    }

    public static int computeRainTickOffset(int x, int z) {
        return (x * x * 3121 + x * 45238971 + z * z * 418711 + z * 13761) & 0xFF;
    }

    public boolean extractFast(ClientLevel level, float partialTicks, Vec3 cameraPos, WeatherRenderState renderState) {
        if (!(renderState instanceof WeatherRenderStateFastAccess fastState)) {
            return false;
        }
        renderState.intensity = level.getRainLevel(partialTicks);
        if (renderState.intensity <= 0.0F) {
            fastState.ijwfps$setUseFastColumns(false);
            return true;
        }
        int radius = Minecraft.getInstance().options.weatherRadius().get();
        if (radius < 0 || radius > MAX_SUPPORTED_RADIUS || !(level instanceof ClientLevelLightEpoch epochSource)) {
            fastState.ijwfps$setUseFastColumns(false);
            return false;
        }
        renderState.radius = radius;

        int camBlockX = Mth.floor(cameraPos.x);
        int camBlockY = Mth.floor(cameraPos.y);
        int camBlockZ = Mth.floor(cameraPos.z);
        long epoch = epochSource.ijwfps$lightEpoch();

        if (this.cachedLevel != level
                || this.cachedCamX != camBlockX
                || this.cachedCamY != camBlockY
                || this.cachedCamZ != camBlockZ
                || this.cachedRadius != radius
                || this.cachedLightEpoch != epoch) {
            this.rebuildGrid(level, camBlockX, camBlockY, camBlockZ, radius, epoch);
        }

        FrustumFastAccess cullFrustum = MoreCullingCompat.queryRainFrustum();
        long ticks = level.getGameTime();
        int levelHeight = this.cachedLevelHeight;

        fastState.ijwfps$beginFastColumns(this.rainCount, this.snowCount);

        int rCount = this.rainCount;
        for (int i = 0; i < rCount; i++) {
            int x = this.rainX[i];
            int z = this.rainZ[i];
            if (cullFrustum != null) {
                int terrainY = this.rainTerrainY[i];
                double minY = Math.min(terrainY, levelHeight);
                double maxY = Math.max(terrainY, levelHeight);
                if (!cullFrustum.ijwfps$isBoxVisible(x, minY, z, x + 1, maxY, z + 1)) {
                    continue;
                }
            }
            float vOff = computeRainVOffset(ticks, this.rainTickOffset[i], this.rainSpeed[i], partialTicks);
            fastState.ijwfps$addFastRain(x, z, this.rainY0[i], this.rainY1[i], vOff, this.rainLight[i]);
        }

        int sCount = this.snowCount;
        for (int i = 0; i < sCount; i++) {
            int x = this.snowX[i];
            int z = this.snowZ[i];
            if (cullFrustum != null) {
                int terrainY = this.snowTerrainY[i];
                double minY = Math.min(terrainY, levelHeight);
                double maxY = Math.max(terrainY, levelHeight);
                if (!cullFrustum.ijwfps$isBoxVisible(x, minY, z, x + 1, maxY, z + 1)) {
                    continue;
                }
            }
            float uOff = computeSnowUOffset(ticks, this.snowRandU[i], this.snowGaussU[i], partialTicks);
            float vOff = computeSnowVOffset(ticks, this.snowRandV[i], this.snowGaussV[i], partialTicks);
            fastState.ijwfps$addFastSnow(x, z, this.snowY0[i], this.snowY1[i], uOff, vOff, this.snowLight[i]);
        }

        fastState.ijwfps$setUseFastColumns(true);
        return true;
    }

    public @Nullable ByteBuffer buildVerticesDirect(
            Vec3 cameraPos, WeatherRenderState renderState, float[] columnSizeX, float[] columnSizeZ) {
        if (!DirectVertexFormats.PARTICLE_FORMAT_VALID
                || !(renderState instanceof WeatherRenderStateFastAccess fastState)
                || !fastState.ijwfps$useFastColumns()) {
            return null;
        }
        int rCount = fastState.ijwfps$fastRainCount();
        int sCount = fastState.ijwfps$fastSnowCount();
        int totalColumns = rCount + sCount;
        if (totalColumns <= 0) {
            return null;
        }
        int byteCount = totalColumns * DirectVertexFormats.QUAD_BYTES_28;
        ByteBuffer buf = this.ensureNativeBuffer(byteCount);
        long ptr = MemoryUtil.memAddress(buf);

        double camX = cameraPos.x;
        double camY = cameraPos.y;
        double camZ = cameraPos.z;
        int camFloorX = Mth.floor(camX);
        int camFloorZ = Mth.floor(camZ);
        float radiusSq = (float) (renderState.radius * renderState.radius);
        float intensity = renderState.intensity;

        if (rCount > 0) {
            int[] xs = fastState.ijwfps$rainX();
            int[] zs = fastState.ijwfps$rainZ();
            int[] y0s = fastState.ijwfps$rainBottomY();
            int[] y1s = fastState.ijwfps$rainTopY();
            float[] vOffs = fastState.ijwfps$rainVOffset();
            int[] lights = fastState.ijwfps$rainLight();
            for (int i = 0; i < rCount; i++) {
                ptr = writeColumnQuad(
                        ptr,
                        xs[i],
                        zs[i],
                        y0s[i],
                        y1s[i],
                        0.0F,
                        vOffs[i],
                        lights[i],
                        camX,
                        camY,
                        camZ,
                        camFloorX,
                        camFloorZ,
                        1.0F,
                        radiusSq,
                        intensity,
                        columnSizeX,
                        columnSizeZ);
            }
        }

        if (sCount > 0) {
            int[] xs = fastState.ijwfps$snowX();
            int[] zs = fastState.ijwfps$snowZ();
            int[] y0s = fastState.ijwfps$snowBottomY();
            int[] y1s = fastState.ijwfps$snowTopY();
            float[] uOffs = fastState.ijwfps$snowUOffset();
            float[] vOffs = fastState.ijwfps$snowVOffset();
            int[] lights = fastState.ijwfps$snowLight();
            for (int i = 0; i < sCount; i++) {
                ptr = writeColumnQuad(
                        ptr,
                        xs[i],
                        zs[i],
                        y0s[i],
                        y1s[i],
                        uOffs[i],
                        vOffs[i],
                        lights[i],
                        camX,
                        camY,
                        camZ,
                        camFloorX,
                        camFloorZ,
                        0.8F,
                        radiusSq,
                        intensity,
                        columnSizeX,
                        columnSizeZ);
            }
        }

        buf.position(0);
        buf.limit(byteCount);
        return buf;
    }

    private static long writeColumnQuad(
            long ptr,
            int colX,
            int colZ,
            int bottomY,
            int topY,
            float uOffset,
            float vOffset,
            int lightCoords,
            double camX,
            double camY,
            double camZ,
            int camFloorX,
            int camFloorZ,
            float maxAlpha,
            float radiusSq,
            float intensity,
            float[] columnSizeX,
            float[] columnSizeZ) {
        float relativeX = (float) (colX + 0.5 - camX);
        float relativeZ = (float) (colZ + 0.5 - camZ);
        float distanceSq = relativeX * relativeX + relativeZ * relativeZ;
        float alpha = Mth.lerp(Math.min(distanceSq / radiusSq, 1.0F), maxAlpha, 0.5F) * intensity;
        int abgr = DirectVertexFormats.argbToAbgr(ARGB.white(alpha));
        int index = (colZ - camFloorZ + 16) * 32 + (colX - camFloorX + 16);
        float halfSizeX = columnSizeX[index] * 0.5F;
        float halfSizeZ = columnSizeZ[index] * 0.5F;
        float x0 = relativeX - halfSizeX;
        float x1 = relativeX + halfSizeX;
        float y1 = (float) (topY - camY);
        float y0 = (float) (bottomY - camY);
        float z0 = relativeZ - halfSizeZ;
        float z1 = relativeZ + halfSizeZ;
        float u0 = uOffset;
        float u1 = uOffset + 1.0F;
        float v0 = bottomY * 0.25F + vOffset;
        float v1 = topY * 0.25F + vOffset;

        DirectVertexFormats.putParticleVertex(ptr, x0, y1, z0, u0, v0, abgr, lightCoords);
        DirectVertexFormats.putParticleVertex(ptr + 28L, x1, y1, z1, u1, v0, abgr, lightCoords);
        DirectVertexFormats.putParticleVertex(ptr + 56L, x1, y0, z1, u1, v1, abgr, lightCoords);
        DirectVertexFormats.putParticleVertex(ptr + 84L, x0, y0, z0, u0, v1, abgr, lightCoords);
        return ptr + 112L;
    }

    private void rebuildGrid(ClientLevel level, int camX, int camY, int camZ, int radius, long epoch) {
        this.cachedLevel = level;
        this.cachedCamX = camX;
        this.cachedCamY = camY;
        this.cachedCamZ = camZ;
        this.cachedRadius = radius;
        this.cachedLightEpoch = epoch;
        this.cachedLevelHeight = level.getHeight();
        this.rainCount = 0;
        this.snowCount = 0;

        BlockPos.MutableBlockPos mutablePos = RenderThreadStack.acquireMutableBlockPos();
        RandomSource random = RandomSource.createThreadLocalInstance();

        int minY = level.getMinY();
        int seaLevelPlus1 = level.getSeaLevel() + 1;
        int lastCx = Integer.MIN_VALUE;
        int lastCz = Integer.MIN_VALUE;
        LevelChunk lastChunk = null;

        int minZ = camZ - radius;
        int maxZ = camZ + radius;
        int minX = camX - radius;
        int maxX = camX + radius;

        for (int z = minZ; z <= maxZ; z++) {
            int cz = SectionPos.blockToSectionCoord(z);
            for (int x = minX; x <= maxX; x++) {
                int terrainHeight;
                if (x >= -30000000 && z >= -30000000 && x < 30000000 && z < 30000000) {
                    int cx = SectionPos.blockToSectionCoord(x);
                    if (cx != lastCx || cz != lastCz) {
                        lastCx = cx;
                        lastCz = cz;
                        lastChunk = level.hasChunk(cx, cz) ? level.getChunk(cx, cz) : null;
                    }
                    terrainHeight = lastChunk != null
                            ? lastChunk.getHeight(Heightmap.Types.MOTION_BLOCKING, x & 15, z & 15) + 1
                            : minY;
                } else {
                    terrainHeight = seaLevelPlus1;
                }

                int y0 = Math.max(camY - radius, terrainHeight);
                int y1 = Math.max(camY + radius, terrainHeight);
                if (y1 == y0) {
                    continue;
                }

                Biome.Precipitation precipitation = level.getPrecipitationAt(mutablePos.set(x, camY, z));
                if (precipitation == Biome.Precipitation.NONE) {
                    continue;
                }

                int seed = computeColumnSeed(x, z);
                random.setSeed(seed);
                int lightSampleY = Math.max(camY, terrainHeight);
                int lightCoords = LightCoordsUtil.getLightCoords(level, mutablePos.set(x, lightSampleY, z));

                if (precipitation == Biome.Precipitation.RAIN) {
                    int idx = this.rainCount++;
                    this.rainX[idx] = x;
                    this.rainZ[idx] = z;
                    this.rainY0[idx] = y0;
                    this.rainY1[idx] = y1;
                    this.rainTerrainY[idx] = terrainHeight;
                    this.rainLight[idx] = lightCoords;
                    this.rainTickOffset[idx] = computeRainTickOffset(x, z);
                    this.rainSpeed[idx] = 3.0F + random.nextFloat();
                } else if (precipitation == Biome.Precipitation.SNOW) {
                    int idx = this.snowCount++;
                    this.snowX[idx] = x;
                    this.snowZ[idx] = z;
                    this.snowY0[idx] = y0;
                    this.snowY1[idx] = y1;
                    this.snowTerrainY[idx] = terrainHeight;
                    this.snowLight[idx] = LightCoordsUtil.pack(
                            (LightCoordsUtil.block(lightCoords) * 3 + 15) / 4,
                            (LightCoordsUtil.sky(lightCoords) * 3 + 15) / 4);
                    this.snowRandU[idx] = random.nextDouble();
                    this.snowGaussU[idx] = (float) random.nextGaussian();
                    this.snowRandV[idx] = random.nextDouble();
                    this.snowGaussV[idx] = (float) random.nextGaussian();
                }
            }
        }
    }

    private ByteBuffer ensureNativeBuffer(int requiredBytes) {
        ByteBuffer buf = this.nativeVertexBuffer;
        if (buf == null || this.nativeVertexCapacity < requiredBytes) {
            if (buf != null) {
                MemoryUtil.memFree(buf);
            }
            int allocBytes = Math.max(requiredBytes, 16384);
            buf = MemoryUtil.memAlloc(allocBytes);
            this.nativeVertexBuffer = buf;
            this.nativeVertexCapacity = allocBytes;
        }
        return buf;
    }

    public void close() {
        this.cachedLevel = null;
        this.cachedRadius = -1;
        this.cachedLightEpoch = Long.MIN_VALUE;
        if (this.nativeVertexBuffer != null) {
            MemoryUtil.memFree(this.nativeVertexBuffer);
            this.nativeVertexBuffer = null;
            this.nativeVertexCapacity = 0;
        }
    }

    private static final class MoreCullingCompat {
        private static volatile boolean checked;
        private static @Nullable Object config;
        private static @Nullable MethodHandle rainGetter;
        private static @Nullable MethodHandle getFrustum;

        private static @Nullable FrustumFastAccess queryRainFrustum() {
            if (!checked) {
                init();
            }
            MethodHandle rg = rainGetter;
            MethodHandle gf = getFrustum;
            if (rg == null || gf == null) {
                return null;
            }
            try {
                if (!(boolean) rg.invokeExact(config)) {
                    return null;
                }
                Object extractor = Minecraft.getInstance().levelExtractor;
                if (extractor == null) {
                    return null;
                }
                Frustum frustum = (Frustum) gf.invokeExact(extractor);
                return (frustum instanceof FrustumFastAccess fast) ? fast : null;
            } catch (Throwable ignored) {
                return null;
            }
        }

        private static void init() {
            try {
                Class<?> moreCullingClass = Class.forName("ca.fxco.moreculling.MoreCulling");
                Object cfg = moreCullingClass.getField("CONFIG").get(null);
                Field rf = cfg.getClass().getField("rainCulling");
                MethodHandles.Lookup lookup = MethodHandles.publicLookup();
                MethodHandle rg = lookup.unreflectGetter(rf).asType(MethodType.methodType(boolean.class, Object.class));
                Class<?> extExtractor = Class.forName("ca.fxco.moreculling.api.renderers.ExtendedLevelExtractor");
                MethodHandle mh = lookup.findVirtual(
                                extExtractor, "moreculling$getFrustum", MethodType.methodType(Frustum.class))
                        .asType(MethodType.methodType(Frustum.class, Object.class));
                config = cfg;
                rainGetter = rg;
                getFrustum = mh;
            } catch (Throwable ignored) {
                config = null;
                rainGetter = null;
                getFrustum = null;
            } finally {
                checked = true;
            }
        }
    }
}
