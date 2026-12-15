package com.ijwfps.core.render;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.StagedVertexBuffer;

/**
 * Direct bypass entrypoint for {@code StagedVertexBuffer#getVertexBuilder} avoiding MixinExtras
 * {@code @WrapMethod} {@code DirectMethodHandle}/lambda allocations when Iris shaders are off.
 */
public interface IjwfpsStagedBufferFast {
    VertexConsumer ijwfps$getVertexBuilderFast(StagedVertexBuffer.Draw draw);
}
