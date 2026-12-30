package com.ijwfps.core.render;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexFormatElement;
import java.nio.ByteOrder;
import org.lwjgl.system.MemoryUtil;

/**
 * Validated direct-memory vertex writers for standard Minecraft 26.4 vertex formats
 * ({@code POSITION_TEX_LIGHTMAP_COLOR} for 3D world text, {@code POSITION_TEX_COLOR} for 2D GUI
 * text, and {@code PARTICLE} for quad particles and weather columns).
 *
 * <p>Validates byte order, stride, and every element offset at class initialization so any future
 * format change automatically disables direct raw writes and falls back cleanly to standard
 * {@code VertexConsumer} calls.
 */
public final class DirectVertexFormats {
    public static final int VERTEX_STRIDE_24 = 24;
    public static final int QUAD_BYTES_24 = 96;
    public static final int VERTEX_STRIDE_28 = 28;
    public static final int QUAD_BYTES_28 = 112;

    public static final boolean WORLD_GLYPH_FORMAT_VALID =
            validateWorldGlyphFormat(DefaultVertexFormat.POSITION_TEX_LIGHTMAP_COLOR);
    public static final boolean GUI_GLYPH_FORMAT_VALID = validateGuiGlyphFormat(DefaultVertexFormat.POSITION_TEX_COLOR);
    public static final boolean PARTICLE_FORMAT_VALID = validateParticleFormat(DefaultVertexFormat.PARTICLE);

    private DirectVertexFormats() {}

    private static int elementOffset(VertexFormat fmt, String semanticName) {
        VertexFormatElement el = fmt.getElement(semanticName);
        return el != null ? el.offset() : -1;
    }

    private static boolean validateWorldGlyphFormat(VertexFormat fmt) {
        return ByteOrder.nativeOrder() == ByteOrder.LITTLE_ENDIAN
                && fmt.getVertexSize() == VERTEX_STRIDE_28
                && elementOffset(fmt, DefaultVertexFormat.POSITION_SEMANTIC_NAME) == 0
                && elementOffset(fmt, DefaultVertexFormat.UV0_SEMANTIC_NAME) == 12
                && elementOffset(fmt, DefaultVertexFormat.UV2_SEMANTIC_NAME) == 20
                && elementOffset(fmt, DefaultVertexFormat.COLOR_SEMANTIC_NAME) == 24;
    }

    private static boolean validateGuiGlyphFormat(VertexFormat fmt) {
        return ByteOrder.nativeOrder() == ByteOrder.LITTLE_ENDIAN
                && fmt.getVertexSize() == VERTEX_STRIDE_24
                && elementOffset(fmt, DefaultVertexFormat.POSITION_SEMANTIC_NAME) == 0
                && elementOffset(fmt, DefaultVertexFormat.UV0_SEMANTIC_NAME) == 12
                && elementOffset(fmt, DefaultVertexFormat.COLOR_SEMANTIC_NAME) == 20;
    }

    private static boolean validateParticleFormat(VertexFormat fmt) {
        return ByteOrder.nativeOrder() == ByteOrder.LITTLE_ENDIAN
                && fmt.getVertexSize() == VERTEX_STRIDE_28
                && elementOffset(fmt, DefaultVertexFormat.POSITION_SEMANTIC_NAME) == 0
                && elementOffset(fmt, DefaultVertexFormat.UV0_SEMANTIC_NAME) == 12
                && elementOffset(fmt, DefaultVertexFormat.COLOR_SEMANTIC_NAME) == 20
                && elementOffset(fmt, DefaultVertexFormat.UV2_SEMANTIC_NAME) == 24;
    }

    public static int argbToAbgr(int argb) {
        return (argb & 0xFF00FF00) | ((argb & 0x00FF0000) >>> 16) | ((argb & 0x000000FF) << 16);
    }

    /** Writes a 28-byte {@code POSITION_TEX_LIGHTMAP_COLOR} vertex (3D world text). */
    public static void putWorldGlyphVertex(long ptr, float x, float y, float z, float u, float v, int light, int abgr) {
        MemoryUtil.memPutFloat(ptr, x);
        MemoryUtil.memPutFloat(ptr + 4L, y);
        MemoryUtil.memPutFloat(ptr + 8L, z);
        MemoryUtil.memPutFloat(ptr + 12L, u);
        MemoryUtil.memPutFloat(ptr + 16L, v);
        MemoryUtil.memPutInt(ptr + 20L, light);
        MemoryUtil.memPutInt(ptr + 24L, abgr);
    }

    /**
     * Writes an entire 112-byte 4-vertex {@code POSITION_TEX_LIGHTMAP_COLOR} quad with a pre-packed
     * little-endian {@code (light | (abgr << 32))} word, fusing 8 32-bit stores into 4 64-bit stores.
     */
    public static void putWorldGlyphQuadPacked(
            long ptr,
            float x0,
            float y0,
            float z0,
            float x1,
            float y1,
            float z1,
            float x2,
            float y2,
            float z2,
            float x3,
            float y3,
            float z3,
            float u0,
            float v0,
            float u1,
            float v1,
            long lightAbgr) {
        MemoryUtil.memPutFloat(ptr, x0);
        MemoryUtil.memPutFloat(ptr + 4L, y0);
        MemoryUtil.memPutFloat(ptr + 8L, z0);
        MemoryUtil.memPutFloat(ptr + 12L, u0);
        MemoryUtil.memPutFloat(ptr + 16L, v0);
        MemoryUtil.memPutLong(ptr + 20L, lightAbgr);

        MemoryUtil.memPutFloat(ptr + 28L, x1);
        MemoryUtil.memPutFloat(ptr + 32L, y1);
        MemoryUtil.memPutFloat(ptr + 36L, z1);
        MemoryUtil.memPutFloat(ptr + 40L, u0);
        MemoryUtil.memPutFloat(ptr + 44L, v1);
        MemoryUtil.memPutLong(ptr + 48L, lightAbgr);

        MemoryUtil.memPutFloat(ptr + 56L, x2);
        MemoryUtil.memPutFloat(ptr + 60L, y2);
        MemoryUtil.memPutFloat(ptr + 64L, z2);
        MemoryUtil.memPutFloat(ptr + 68L, u1);
        MemoryUtil.memPutFloat(ptr + 72L, v1);
        MemoryUtil.memPutLong(ptr + 76L, lightAbgr);

        MemoryUtil.memPutFloat(ptr + 84L, x3);
        MemoryUtil.memPutFloat(ptr + 88L, y3);
        MemoryUtil.memPutFloat(ptr + 92L, z3);
        MemoryUtil.memPutFloat(ptr + 96L, u1);
        MemoryUtil.memPutFloat(ptr + 100L, v0);
        MemoryUtil.memPutLong(ptr + 104L, lightAbgr);
    }

    /** Writes a 24-byte {@code POSITION_TEX_COLOR} vertex (2D GUI text). */
    public static void putGuiGlyphVertex(long ptr, float x, float y, float z, float u, float v, int abgr) {
        MemoryUtil.memPutFloat(ptr, x);
        MemoryUtil.memPutFloat(ptr + 4L, y);
        MemoryUtil.memPutFloat(ptr + 8L, z);
        MemoryUtil.memPutFloat(ptr + 12L, u);
        MemoryUtil.memPutFloat(ptr + 16L, v);
        MemoryUtil.memPutInt(ptr + 20L, abgr);
    }

    /** Writes a 28-byte {@code PARTICLE} vertex (particles and weather columns). */
    public static void putParticleVertex(long ptr, float x, float y, float z, float u, float v, int abgr, int light) {
        MemoryUtil.memPutFloat(ptr, x);
        MemoryUtil.memPutFloat(ptr + 4L, y);
        MemoryUtil.memPutFloat(ptr + 8L, z);
        MemoryUtil.memPutFloat(ptr + 12L, u);
        MemoryUtil.memPutFloat(ptr + 16L, v);
        MemoryUtil.memPutInt(ptr + 20L, abgr);
        MemoryUtil.memPutInt(ptr + 24L, light);
    }
}
