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
