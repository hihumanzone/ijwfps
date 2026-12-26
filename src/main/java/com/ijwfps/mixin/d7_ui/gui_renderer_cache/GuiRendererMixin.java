package com.ijwfps.mixin.d7_ui.gui_renderer_cache;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.pipeline.CompiledRenderPipeline;
import com.mojang.renderpearl.api.pipeline.RenderPassLayout;
import net.minecraft.client.gui.render.GuiRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Caches repeated {@code RenderSystem.getCompiledPipeline} lookups and {@code GpuBuffer.slice()} allocations
 * across consecutive batched elements within {@code GuiRenderer.executeDrawRange}.
 */
@Mixin(GuiRenderer.class)
public abstract class GuiRendererMixin {
    @Unique
    private RenderPipeline ijwfps$lastPipeline;

    @Unique
    private RenderPassLayout.Subpass ijwfps$lastSubpass;

    @Unique
    private CompiledRenderPipeline ijwfps$lastCompiledPipeline;

    @Unique
    private GpuBuffer ijwfps$lastVertexBuffer;

    @Unique
    private GpuBufferSlice ijwfps$lastVertexSlice;

    @Inject(
            method = "executeDrawRange",
            at = {@At("HEAD"), @At("RETURN")})
    private void ijwfps$clearDrawRangeCache(CallbackInfo ci) {
        this.ijwfps$lastPipeline = null;
        this.ijwfps$lastSubpass = null;
        this.ijwfps$lastCompiledPipeline = null;
        this.ijwfps$lastVertexBuffer = null;
        this.ijwfps$lastVertexSlice = null;
    }

    @Redirect(
            method = "executeDraw",
            at =
                    @At(
                            value = "INVOKE",
                            target =
                                    "Lcom/mojang/blaze3d/systems/RenderSystem;getCompiledPipeline(Lcom/mojang/blaze3d/pipeline/RenderPipeline;Lcom/mojang/renderpearl/api/pipeline/RenderPassLayout$Subpass;)Lcom/mojang/renderpearl/api/pipeline/CompiledRenderPipeline;"))
    private CompiledRenderPipeline ijwfps$cacheCompiledPipelineLookup(
            RenderPipeline pipeline, RenderPassLayout.Subpass subpass) {
        if (pipeline == this.ijwfps$lastPipeline
                && subpass == this.ijwfps$lastSubpass
                && this.ijwfps$lastCompiledPipeline != null) {
            return this.ijwfps$lastCompiledPipeline;
        }
        CompiledRenderPipeline compiled = RenderSystem.getCompiledPipeline(pipeline, subpass);
        this.ijwfps$lastPipeline = pipeline;
        this.ijwfps$lastSubpass = subpass;
        this.ijwfps$lastCompiledPipeline = compiled;
        return compiled;
    }

    @Redirect(
            method = "executeDraw",
            at =
                    @At(
                            value = "INVOKE",
                            target =
                                    "Lcom/mojang/renderpearl/api/buffers/GpuBuffer;slice()Lcom/mojang/renderpearl/api/buffers/GpuBufferSlice;"))
    private GpuBufferSlice ijwfps$cacheFullBufferSlice(GpuBuffer vertexBuffer) {
        if (vertexBuffer == this.ijwfps$lastVertexBuffer && this.ijwfps$lastVertexSlice != null) {
            return this.ijwfps$lastVertexSlice;
        }
        GpuBufferSlice slice = vertexBuffer.slice();
        this.ijwfps$lastVertexBuffer = vertexBuffer;
        this.ijwfps$lastVertexSlice = slice;
        return slice;
    }
}
