package com.ijwfps;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ijwfps.core.collections.SafeListKeyMap;
import com.ijwfps.core.render.DirectVertexFormats;
import com.ijwfps.core.render.IjwfpsRenderFrameArena;
import com.ijwfps.core.render.ParticleAirCollision;
import com.ijwfps.core.render.QuadParticleBatchEmitter;
import com.ijwfps.core.render.TextFeatureFastEmitter;
import com.ijwfps.core.render.WeatherColumnCache;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.FloatRange;
import net.jqwik.api.constraints.IntRange;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.renderer.item.TrackingItemStackRenderState;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import net.minecraft.util.ARGB;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.AABB;
import org.joml.Matrix3x2f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;
import org.lwjgl.system.MemoryUtil;

/**
 * S0 offline differential and contract tests for Milestone M1 (RFC-001 through RFC-008).
 */
final class M1FeaturesParityTest {
    @Test
    void directVertexFormatsMatchMinecraft264Layouts() {
        assertTrue(
                DirectVertexFormats.WORLD_GLYPH_FORMAT_VALID,
                "POSITION_TEX_LIGHTMAP_COLOR layout (3D world text) must validate");
        assertTrue(DirectVertexFormats.GUI_GLYPH_FORMAT_VALID, "POSITION_TEX_COLOR layout (2D GUI text) must validate");
        assertTrue(DirectVertexFormats.PARTICLE_FORMAT_VALID, "PARTICLE layout must validate");
    }

    @Property(tries = 300)
    void rfc002Glyph2dTransformMatchesVanillaMatrix4f(
            @ForAll @FloatRange(min = -500.0F, max = 500.0F) float m00,
            @ForAll @FloatRange(min = -500.0F, max = 500.0F) float m01,
            @ForAll @FloatRange(min = -500.0F, max = 500.0F) float m10,
            @ForAll @FloatRange(min = -500.0F, max = 500.0F) float m11,
            @ForAll @FloatRange(min = -2000.0F, max = 2000.0F) float m20,
            @ForAll @FloatRange(min = -2000.0F, max = 2000.0F) float m21,
            @ForAll @FloatRange(min = -100.0F, max = 100.0F) float x,
            @ForAll @FloatRange(min = -100.0F, max = 100.0F) float y,
            @ForAll @FloatRange(min = -1.0F, max = 1.0F) float z) {
        Matrix3x2f pose2d = new Matrix3x2f(m00, m01, m10, m11, m20, m21);
        Matrix4f vanilla = new Matrix4f().mul(pose2d);
        Vector3f expected = vanilla.transformPosition(x, y, z, new Vector3f());

        float actualX = pose2d.m00() * x + pose2d.m10() * y + pose2d.m20();
        float actualY = pose2d.m01() * x + pose2d.m11() * y + pose2d.m21();
        float actualZ = z;

        assertEquals(expected.x, actualX, 1.0E-2F);
        assertEquals(expected.y, actualY, 1.0E-2F);
        assertEquals(expected.z, actualZ, 0.0F);
    }

    @Test
    void rfc003TextAndShadowColorMathMatchesVanilla() {
        Style plain = Style.EMPTY;
        Style red = Style.EMPTY.withColor(0xFF3344);
        Style customShadow = Style.EMPTY.withColor(0x112233).withShadowColor(0x80ABCDEF);

        assertEquals(0xCCFFFFFF, TextFeatureFastEmitter.computeTextColor(0xCCFFFFFF, plain.getColor()));
        assertEquals(0xCCFF3344, TextFeatureFastEmitter.computeTextColor(0xCCFFFFFF, red.getColor()));

        // dropShadow = true, no explicit shadow color
        assertEquals(
                ARGB.scaleRGB(0xFF112233, 0.25F), TextFeatureFastEmitter.computeShadowColor(red, 0xFF112233, true));
        assertEquals(0, TextFeatureFastEmitter.computeShadowColor(red, 0xFF112233, false));

        // Explicit shadow color with translucent text alpha (matches Font.PreparedTextBuilder.getShadowColor)
        int textColor = 0x80112233;
        float textAlpha = ARGB.alphaFloat(textColor);
        float shadowAlpha = ARGB.alphaFloat(0x80ABCDEF);
        int expectedShadow = ARGB.color(ARGB.as8BitChannel(textAlpha * shadowAlpha), 0x80ABCDEF);
        assertEquals(expectedShadow, TextFeatureFastEmitter.computeShadowColor(customShadow, textColor, false));

        // Opaque text alpha preserves shadow verbatim
        assertEquals(0x80ABCDEF, TextFeatureFastEmitter.computeShadowColor(customShadow, 0xFF112233, false));

        // Outline color with style.withColor(outlineColor) round-trips to exact outlineColor
        int outlineColor = 0x99F0E0D0;
        assertEquals(
                outlineColor, TextFeatureFastEmitter.computeTextColor(outlineColor, TextColor.fromRgb(outlineColor)));
    }

    @Test
    void rfc004SafeListKeyMapAndItemRenderStateArenaProtectAgainstMutation() {
        SafeListKeyMap<String> map = new SafeListKeyMap<>();
        List<Object> pooledKey = new ArrayList<>();
        pooledKey.add("minecraft:diamond_sword");
        pooledKey.add(null);
        pooledKey.add(42);

        String v1 = map.computeIfAbsent(pooledKey, k -> "slot_A");
        assertEquals("slot_A", v1);

        // Also test via java.util.Map interface (Function overload, matching GuiRenderer)
        java.util.Map<Object, String> asJavaMap = map;
        List<Object> pooledKey2 = new ArrayList<>();
        pooledKey2.add("minecraft:iron_pickaxe");
        assertEquals("slot_B", asJavaMap.computeIfAbsent(pooledKey2, k -> "slot_B"));
        pooledKey2.clear();
        assertEquals("slot_B", asJavaMap.get(List.of("minecraft:iron_pickaxe")));

        // Simulate end-of-frame reset clearing the pooled list
        pooledKey.clear();
        assertEquals(2, map.size());

        // Subsequent frame builds an equal list and must still hit "slot_A"
        List<Object> nextFrameKey = new ArrayList<>();
        nextFrameKey.add("minecraft:diamond_sword");
        nextFrameKey.add(null);
        nextFrameKey.add(42);
        assertEquals("slot_A", map.get(nextFrameKey));
        assertEquals("slot_A", map.computeIfAbsent(nextFrameKey, k -> "SHOULD_NOT_REPLACE"));

        // Verify frame arena bounds and off-frame fallback
        IjwfpsRenderFrameArena.clearForTest();
        TrackingItemStackRenderState offFrame = IjwfpsRenderFrameArena.acquireTrackingItemState();
        assertEquals(0, IjwfpsRenderFrameArena.pooledItemStateCountForTest());

        IjwfpsRenderFrameArena.beginFrame();
        TrackingItemStackRenderState s0 = IjwfpsRenderFrameArena.acquireTrackingItemState();
        TrackingItemStackRenderState s1 = IjwfpsRenderFrameArena.acquireTrackingItemState();
        assertNotSame(offFrame, s0);
        assertNotSame(s0, s1);
        assertEquals(2, IjwfpsRenderFrameArena.pooledItemStateCountForTest());
        IjwfpsRenderFrameArena.endFrame();

        IjwfpsRenderFrameArena.beginFrame();
        TrackingItemStackRenderState reused = IjwfpsRenderFrameArena.acquireTrackingItemState();
        assertSame(s0, reused);
        IjwfpsRenderFrameArena.endFrame();
        IjwfpsRenderFrameArena.clearForTest();
    }

    @Property(tries = 300)
    void rfc005WeatherColumnMathBitExactToVanilla(
            @ForAll @IntRange(min = -50000, max = 50000) int x,
            @ForAll @IntRange(min = -50000, max = 50000) int z,
            @ForAll @IntRange(min = 0, max = 1_000_000) int ticks,
            @ForAll @FloatRange(min = 0.0F, max = 1.0F) float partialTicks) {
        int seed = x * x * 3121 + x * 45238971 ^ z * z * 418711 + z * 13761;
        assertEquals(seed, WeatherColumnCache.computeColumnSeed(x, z));

        // Rain parity
        RandomSource rVanilla = RandomSource.create(seed);
        RandomSource rCache = RandomSource.create(seed);
        int wrappedTicks = (int) ((long) ticks & 131071L);
        int vanillaTickOff = x * x * 3121 + x * 45238971 + z * z * 418711 + z * 13761 & 0xFF;
        float vanillaRainSpeed = 3.0F + rVanilla.nextFloat();
        float vanillaRainV = (-(wrappedTicks + vanillaTickOff + partialTicks) / 32.0F * vanillaRainSpeed) % 32.0F;

        float cachedRainSpeed = 3.0F + rCache.nextFloat();
        float cachedRainV = WeatherColumnCache.computeRainVOffset(
                ticks, WeatherColumnCache.computeRainTickOffset(x, z), cachedRainSpeed, partialTicks);
        assertEquals(Float.floatToRawIntBits(vanillaRainV), Float.floatToRawIntBits(cachedRainV));

        // Snow parity
        rVanilla.setSeed(seed);
        rCache.setSeed(seed);
        float time = wrappedTicks + partialTicks;
        float vanillaSnowU = (float) (rVanilla.nextDouble() + time * 0.01F * (float) rVanilla.nextGaussian());
        float vanillaSnowV = -((float) ((long) ticks & 511L) + partialTicks) / 512.0F
                + (float) (rVanilla.nextDouble() + time * (float) rVanilla.nextGaussian() * 0.001F);

        double randU = rCache.nextDouble();
        float gaussU = (float) rCache.nextGaussian();
        double randV = rCache.nextDouble();
        float gaussV = (float) rCache.nextGaussian();
        float cachedSnowU = WeatherColumnCache.computeSnowUOffset(ticks, randU, gaussU, partialTicks);
        float cachedSnowV = WeatherColumnCache.computeSnowVOffset(ticks, randV, gaussV, partialTicks);
        assertEquals(Float.floatToRawIntBits(vanillaSnowU), Float.floatToRawIntBits(cachedSnowU));
        assertEquals(Float.floatToRawIntBits(vanillaSnowV), Float.floatToRawIntBits(cachedSnowV));
    }

    @Property(tries = 250)
    void rfc006QuadParticleBatchEmitterMatchesVanillaVertexOutput(
            @ForAll @FloatRange(min = -20.0F, max = 20.0F) float x,
            @ForAll @FloatRange(min = -20.0F, max = 20.0F) float y,
            @ForAll @FloatRange(min = -20.0F, max = 20.0F) float z,
            @ForAll @FloatRange(min = -3.14F, max = 3.14F) float yaw,
            @ForAll @FloatRange(min = -1.5F, max = 1.5F) float pitch,
            @ForAll @FloatRange(min = -3.14F, max = 3.14F) float roll,
            @ForAll @FloatRange(min = 0.05F, max = 2.0F) float scale) {
        Quaternionf q1 = new Quaternionf().rotationYXZ(yaw, pitch, 0.0F);
        Quaternionf q2 = new Quaternionf().rotationYXZ(yaw, pitch, roll);

        // 3 particles: #0 and #1 share q1 (exercises basis cache hit), #2 uses q2 (miss)
        float[] floats = new float[36];
        int[] ints = new int[6];
        Quaternionf[] quats = {q1, q1, q2};
        float[] scales = {scale, scale * 0.5F, scale * 1.25F};
        int[] colors = {0xFF112233, 0x80AABBCC, 0xFFEEDDCC};
        int[] lights = {0x00F000F0, 0x00A00040, 0x000000F0};

        for (int i = 0; i < 3; i++) {
            int fi = i * 12;
            floats[fi] = x + i;
            floats[fi + 1] = y - i * 0.5F;
            floats[fi + 2] = z + i * 0.25F;
            floats[fi + 3] = quats[i].x;
            floats[fi + 4] = quats[i].y;
            floats[fi + 5] = quats[i].z;
            floats[fi + 6] = quats[i].w;
            floats[fi + 7] = scales[i];
            floats[fi + 8] = 0.125F;
            floats[fi + 9] = 0.25F;
            floats[fi + 10] = 0.5F;
            floats[fi + 11] = 0.75F;
            ints[i * 2] = colors[i];
            ints[i * 2 + 1] = lights[i];
        }

        ByteBuffer buf = MemoryUtil.memAlloc(3 * DirectVertexFormats.QUAD_BYTES_28);
        try {
            long base = MemoryUtil.memAddress(buf);
            QuadParticleBatchEmitter.emitRawBatch(base, floats, ints, 3);

            float[][] corners = {{1.0F, -1.0F}, {1.0F, 1.0F}, {-1.0F, 1.0F}, {-1.0F, -1.0F}};
            float[][] uvs = {{0.25F, 0.75F}, {0.25F, 0.5F}, {0.125F, 0.5F}, {0.125F, 0.75F}};
            for (int i = 0; i < 3; i++) {
                int fi = i * 12;
                int expectedAbgr = DirectVertexFormats.argbToAbgr(colors[i]);
                for (int v = 0; v < 4; v++) {
                    long vp = base + (long) i * 112L + (long) v * 28L;
                    Vector3f expected = new Vector3f(corners[v][0], corners[v][1], 0.0F)
                            .rotate(quats[i])
                            .mul(scales[i])
                            .add(floats[fi], floats[fi + 1], floats[fi + 2]);
                    assertEquals(expected.x, MemoryUtil.memGetFloat(vp), 1.0E-4F);
                    assertEquals(expected.y, MemoryUtil.memGetFloat(vp + 4L), 1.0E-4F);
                    assertEquals(expected.z, MemoryUtil.memGetFloat(vp + 8L), 1.0E-4F);
                    assertEquals(uvs[v][0], MemoryUtil.memGetFloat(vp + 12L), 0.0F);
                    assertEquals(uvs[v][1], MemoryUtil.memGetFloat(vp + 16L), 0.0F);
                    assertEquals(expectedAbgr, MemoryUtil.memGetInt(vp + 20L));
                    assertEquals(lights[i], MemoryUtil.memGetInt(vp + 24L));
                }
            }
        } finally {
            MemoryUtil.memFree(buf);
        }
    }

    @Test
    void rfc008ParticleStandardBoundingBoxDetectorRecognizesOverrides() {
        assertTrue(ParticleAirCollision.usesStandardBoundingBox(StandardDummyParticle.class));
        assertFalse(ParticleAirCollision.usesStandardBoundingBox(CustomGetBbParticle.class));
        assertFalse(ParticleAirCollision.usesStandardBoundingBox(CustomSetBbParticle.class));
        assertFalse(ParticleAirCollision.usesStandardBoundingBox(CustomLocationParticle.class));
    }

    private abstract static class StandardDummyParticle extends Particle {
        protected StandardDummyParticle(ClientLevel level, double x, double y, double z) {
            super(level, x, y, z);
        }

        @Override
        public ParticleRenderType getGroup() {
            return ParticleRenderType.SINGLE_QUADS;
        }
    }

    private abstract static class CustomGetBbParticle extends StandardDummyParticle {
        protected CustomGetBbParticle(ClientLevel level, double x, double y, double z) {
            super(level, x, y, z);
        }

        @Override
        public AABB getBoundingBox() {
            return super.getBoundingBox();
        }
    }

    private abstract static class CustomSetBbParticle extends StandardDummyParticle {
        protected CustomSetBbParticle(ClientLevel level, double x, double y, double z) {
            super(level, x, y, z);
        }

        @Override
        public void setBoundingBox(AABB bb) {
            super.setBoundingBox(bb);
        }
    }

    private abstract static class CustomLocationParticle extends StandardDummyParticle {
        protected CustomLocationParticle(ClientLevel level, double x, double y, double z) {
            super(level, x, y, z);
        }

        @Override
        protected void setLocationFromBoundingbox() {
            super.setLocationFromBoundingbox();
        }
    }
}
