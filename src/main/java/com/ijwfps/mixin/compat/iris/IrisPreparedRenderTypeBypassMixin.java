package com.ijwfps.mixin.compat.iris;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.RenderPass;
import java.util.List;
import java.util.function.Supplier;
import net.irisshaders.iris.Iris;
import net.minecraft.client.renderer.StagedVertexBuffer;
import net.minecraft.client.renderer.rendertype.PreparedRenderType;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

/**
 * Bypasses Iris's {@code iris$wrapBuffer} {@code @WrapMethod} and {@code ImmediateState.entityCutoutZOffset}
 * {@code ThreadLocal.set} on {@link PreparedRenderType#draw} when no shader pack is active,
 * while also avoiding lambda allocation and iterator churn over textures.
 */
@Mixin(value = PreparedRenderType.class, priority = 1100)
public abstract class IrisPreparedRenderTypeBypassMixin {
    @Shadow
    @Final
    private String name;

    @Shadow
    @Final
    private GpuBufferSlice dynamicTransforms;

    @Shadow
    @Final
    private List<PreparedRenderType.Texture> textures;

    @Unique
    private Supplier<String> ijwfps$debugLabelSupplier;

    @WrapMethod(method = "draw")
    private void ijwfps$fastDraw(
            StagedVertexBuffer.ExecuteInfo info,
            RenderPass renderPass,
            RenderPipeline renderPipeline,
            Operation<Void> original) {
        if (!Iris.isPackInUseQuick()) {
            Supplier<String> label = this.ijwfps$debugLabelSupplier;
            if (label == null) {
                String s = "Render Type " + this.name;
                label = () -> s;
                this.ijwfps$debugLabelSupplier = label;
            }
            renderPass.pushDebugGroup(label);
            GpuBuffer indexBuffer = info.indexBuffer();
            renderPass.setPipeline(RenderSystem.getCompiledPipeline(renderPipeline, renderPass.activeSubpass()));
            RenderSystem.bindDefaultUniforms(renderPass);
            renderPass.setUniform("DynamicTransforms", this.dynamicTransforms);
            renderPass.setVertexBuffer(0, info.vertexBuffer().slice());

            List<PreparedRenderType.Texture> texList = this.textures;
            for (int i = 0, n = texList.size(); i < n; i++) {
                PreparedRenderType.Texture tex = texList.get(i);
                renderPass.setUniform(tex.name(), tex.textureView(), tex.sampler());
            }

            renderPass.setIndexBuffer(indexBuffer, info.indexType());
            renderPass.drawIndexed(info.indexCount(), 1, info.firstIndex(), info.baseVertex(), 0);
            renderPass.popDebugGroup();
            return;
        }
        original.call(info, renderPass, renderPipeline);
    }
}
