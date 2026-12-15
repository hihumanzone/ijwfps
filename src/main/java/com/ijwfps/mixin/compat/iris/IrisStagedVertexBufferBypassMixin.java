package com.ijwfps.mixin.compat.iris;

import com.ijwfps.core.render.IjwfpsStagedBufferFast;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import java.util.Objects;
import net.irisshaders.iris.Iris;
import net.minecraft.client.renderer.StagedVertexBuffer;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/**
 * Exposes {@link IjwfpsStagedBufferFast#ijwfps$getVertexBuilderFast} on {@link StagedVertexBuffer}
 * without wrapping {@code getVertexBuilder} in a MixinExtras {@code @WrapMethod}, eliminating
 * {@code DirectMethodHandle.allocateInstance} / {@code Object[]} churn whenever no shader pack is active.
 */
@Mixin(value = StagedVertexBuffer.class)
public abstract class IrisStagedVertexBufferBypassMixin implements IjwfpsStagedBufferFast {
    @Shadow
    @Final
    private ByteBufferBuilder stagingBuffer;

    @Shadow
    private StagedVertexBuffer.@Nullable Draw lastBuildingDraw;

    @Shadow
    private @Nullable BufferBuilder lastVertexBuilder;

    @Shadow
    private @Nullable GpuBuffer currentVertexBuffer;

    @Shadow
    private void finishLastVertexBuilder() {}

    @Shadow
    public abstract VertexConsumer getVertexBuilder(StagedVertexBuffer.Draw draw);

    @Override
    public VertexConsumer ijwfps$getVertexBuilderFast(StagedVertexBuffer.Draw draw) {
        if (!Iris.isPackInUseQuick()) {
            if (this.currentVertexBuffer != null) {
                throw new IllegalStateException("Cannot append draw after upload");
            }
            if (this.lastBuildingDraw == draw) {
                return Objects.requireNonNull(this.lastVertexBuilder);
            }
            this.finishLastVertexBuilder();
            this.lastBuildingDraw = draw;
            BufferBuilder builder = new BufferBuilder(this.stagingBuffer, draw.primitiveTopology, draw.format);
            this.lastVertexBuilder = builder;
            return builder;
        }
        return this.getVertexBuilder(draw);
    }
}
