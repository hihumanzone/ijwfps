package com.ijwfps.core.render;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.network.chat.Style;
import org.joml.Matrix4fc;

/**
 * Implemented by {@code SodiumBakedGlyphFastMixin} so pooled {@link IjwfpsMutableGlyph} instances
 * reuse the direct {@code V3-B1} glyph emission path without duplicating logic.
 */
public interface IjwfpsFastGlyphRenderBridge {
    void ijwfps$renderCharUnpacked(
            float x,
            float y,
            int color,
            int shadowColor,
            Style style,
            float boldOffset,
            float shadowOffset,
            Matrix4fc pose,
            VertexConsumer buffer,
            int packedLightCoords,
            boolean flat);
}
