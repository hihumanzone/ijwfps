package com.ijwfps.mixin.vulkan;

import com.ijwfps.core.vulkan.IjwfpsUniformMapPool;
import com.mojang.renderpearl.api.pipeline.CompiledRenderPipeline;
import com.mojang.renderpearl.api.pipeline.RenderPassLayout;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import com.mojang.renderpearl.backend.api.RenderPassBackend;
import com.mojang.renderpearl.frontend.FrontendRenderPass;
import com.mojang.renderpearl.frontend.FrontendRenderPipeline;
import com.mojang.renderpearl.util.TextureViewAndSampler;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;

/**
 * Eliminates same-pipeline rebinds, lambda allocation inside {@code setPipeline}, duplicate
 * {@code TextureViewAndSampler} allocations, double HashMap lookups, and {@code CallbackInfo}
 * overhead in {@code FrontendRenderPass}.
 */
@Mixin(FrontendRenderPass.class)
public abstract class FrontendRenderPassMixin {
    @Shadow
    @Final
    private RenderPassBackend backend;

    @Shadow
    private @Nullable FrontendRenderPipeline boundPipeline;

    @Shadow
    @Final
    protected HashMap<String, Object> uniforms;

    @Shadow
    private boolean constantsPushed;

    @Shadow
    @Final
    private List<GpuTexture> attachmentTextures;

    @Shadow
    public abstract RenderPassLayout.Subpass activeSubpass();

    @org.spongepowered.asm.mixin.injection.Redirect(
            method = "<init>",
            at = @org.spongepowered.asm.mixin.injection.At(value = "NEW", target = "()Ljava/util/HashMap;", remap = false))
    private HashMap<String, Object> ijwfps$acquirePooledUniformMap() {
        return IjwfpsUniformMapPool.acquire();
    }

    @org.spongepowered.asm.mixin.injection.Inject(
            method = "close",
            at = @org.spongepowered.asm.mixin.injection.At("RETURN"))
    private void ijwfps$releasePooledUniformMap(org.spongepowered.asm.mixin.injection.callback.CallbackInfo ci) {
        IjwfpsUniformMapPool.release(this.uniforms);
    }

    /**
     * @author IJWFPS
     * @reason Skips redundant pipeline rebinds and syncs uniforms without BiConsumer lambda or CallbackInfo allocation.
     */
    @Overwrite
    public void setPipeline(CompiledRenderPipeline pipeline) {
        if (!(pipeline instanceof FrontendRenderPipeline frontendPipeline)) {
            throw new IllegalArgumentException("Pipeline must be instance of FrontendCompiledRenderPipeline");
        }
        RenderPassLayout.Subpass activeSubpass = this.activeSubpass();
        RenderPassLayout.Subpass expectedSubpass = frontendPipeline.subpass();
        if (!expectedSubpass.equals(activeSubpass)) {
            if (expectedSubpass.index() != activeSubpass.index()) {
                throw new IllegalStateException(
                        "Pipeline's subpass index " + expectedSubpass.index()
                                + " does not match the active subpass's index " + activeSubpass.index());
            }
            throw new IllegalArgumentException(
                    String.format(
                            Locale.ROOT,
                            "Pipeline was compiled for Subpass '%s' from RenderPassLayout '%s' which is not compatible with active Subpass '%s' from RenderPassLayout %s'",
                            expectedSubpass.name(),
                            expectedSubpass.renderPassLayout().name(),
                            activeSubpass.name(),
                            activeSubpass.renderPassLayout().name()));
        }
        this.constantsPushed = false;
        if (frontendPipeline == this.boundPipeline) {
            return;
        }
        this.boundPipeline = frontendPipeline;
        this.backend.setPipeline(frontendPipeline.backendRenderPipeline());
        Object2IntMap<String> indices = frontendPipeline.uniformIndices();
        for (Map.Entry<String, Object> entry : this.uniforms.entrySet()) {
            int uniformIndex = indices.getOrDefault(entry.getKey(), -1);
            if (uniformIndex != -1) {
                this.backend.setUniform(uniformIndex, entry.getValue());
            }
        }
    }

    /**
     * @author IJWFPS
     * @reason Skips TextureViewAndSampler allocation when the bound view and sampler are unchanged.
     */
    @Overwrite
    public void setUniform(String name, @Nullable GpuTextureView textureView, @Nullable GpuSampler sampler) {
        if (textureView != null && sampler != null) {
            if (this.attachmentTextures.contains(textureView.texture())) {
                throw new IllegalArgumentException(
                        "Texture that is a RenderPass attachment cannot be bound as a sampled texture");
            }
            Object current = this.uniforms.get(name);
            if (current instanceof TextureViewAndSampler prev
                    && prev.view() == textureView
                    && prev.sampler() == sampler) {
                return;
            }
            this.setUniform(name, new TextureViewAndSampler(textureView, sampler));
        } else {
            if (textureView != null || sampler != null) {
                throw new IllegalArgumentException("textureView and sampler must both or neither be null");
            }
            this.setUniform(name, (Object) null);
        }
    }

    /**
     * @author IJWFPS
     * @reason Performs a single HashMap mutation and skips unchanged uniform forwarding to backend.
     */
    @Overwrite
    private void setUniform(String name, @Nullable Object value) {
        Object prev = value == null ? this.uniforms.remove(name) : this.uniforms.put(name, value);
        if (value == null ? prev == null : (prev == value || Objects.equals(prev, value))) {
            return;
        }
        if (this.boundPipeline != null) {
            int uniformIndex = this.boundPipeline.uniformIndices().getOrDefault(name, -1);
            if (uniformIndex != -1) {
                this.backend.setUniform(uniformIndex, value);
            }
        }
    }
}
