package com.ijwfps.engine.entity;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.pipeline.BindGroupLayout;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.CompareOp;
import com.mojang.renderpearl.api.pipeline.DepthStencilState;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.pipeline.ShaderType;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.client.renderer.ShaderDefines;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import org.jspecify.annotations.Nullable;

/**
 * Dual-binding {@link VertexFormat} definitions, vanilla entity core-shader integrity verification,
 * and cloned {@link RenderPipeline} registry for {@code V5-RFC-015}
 * ({@code render.entity_gpu_part_instancing}).
 *
 * <p>Reuses {@code minecraft:core/entity.fsh} verbatim with {@code ijwfps:core/entity_instanced.vsh},
 * preserving every vanilla define ({@code ALPHA_CUTOUT}, {@code PER_FACE_LIGHTING},
 * {@code NO_CARDINAL_LIGHTING}, {@code NO_OVERLAY}, {@code EMISSIVE}, {@code GLINT}, etc.).
 */
public final class InstancedEntityPipelines {
    public static final int INSTANCE_STRIDE_BYTES = 64;

    public static final Identifier INSTANCED_ENTITY_VSH =
            Identifier.fromNamespaceAndPath("ijwfps", "core/entity_instanced");
    private static final Identifier VANILLA_ENTITY_VSH = Identifier.withDefaultNamespace("core/entity");
    private static final Identifier VANILLA_ENTITY_FSH = Identifier.withDefaultNamespace("core/entity");

    private static final Identifier[] VERIFIED_VANILLA_SHADERS = {
        Identifier.withDefaultNamespace("shaders/core/entity.vsh"),
        Identifier.withDefaultNamespace("shaders/core/entity.fsh"),
        Identifier.withDefaultNamespace("shaders/include/light.glsl"),
        Identifier.withDefaultNamespace("shaders/include/fog.glsl"),
        Identifier.withDefaultNamespace("shaders/include/dynamictransforms.glsl"),
        Identifier.withDefaultNamespace("shaders/include/projection.glsl"),
        Identifier.withDefaultNamespace("shaders/include/sample_lightmap.glsl")
    };

    /** Slot 0 (stepRate = 0, 24 B/vertex): static local-space ModelPart geometry. */
    public static final VertexFormat MODEL_PART_VERTEX_FORMAT = VertexFormat.builder(0)
            .addAttribute("LocalPos", GpuFormat.RGB32_FLOAT)
            .addAttribute("UV0", GpuFormat.RG32_FLOAT)
            .addAttribute("LocalNormal", GpuFormat.RGBA8_SNORM)
            .build();

    /** Slot 1 (stepRate = 1, 64 B/instance): per-instance affine 3x4 pose + material attributes. */
    public static final VertexFormat INSTANCE_VERTEX_FORMAT = VertexFormat.builder(1)
            .addAttribute("InstRow0", GpuFormat.RGBA32_FLOAT)
            .addAttribute("InstRow1", GpuFormat.RGBA32_FLOAT)
            .addAttribute("InstRow2", GpuFormat.RGBA32_FLOAT)
            .addAttribute("Color", GpuFormat.RGBA8_UNORM)
            .addAttribute("UV1", GpuFormat.RG16_SINT)
            .addAttribute("UV2", GpuFormat.RG16_SINT)
            .addAttribute("InstFlags", GpuFormat.R32_UINT)
            .build();

    private static final Map<RenderPipeline, @Nullable RenderPipeline> PIPELINE_MAP = new IdentityHashMap<>();
    private static volatile boolean vanillaEntityShadersIntact = true;
    private static volatile boolean instancedShaderPresent = true;

    private InstancedEntityPipelines() {}

    public static boolean areVanillaEntityShadersIntact() {
        return vanillaEntityShadersIntact && instancedShaderPresent;
    }

    /**
     * Verifies on every resource load/reload that no resource pack overrode vanilla entity core
     * shaders or includes, and that {@code ijwfps:shaders/core/entity_instanced.vsh} is loaded.
     */
    public static void validateResources(ResourceManager resourceManager) {
        boolean intact = true;
        for (Identifier id : VERIFIED_VANILLA_SHADERS) {
            Optional<Resource> res = resourceManager.getResource(id);
            if (res.isEmpty() || !"vanilla".equals(res.get().sourcePackId())) {
                intact = false;
                break;
            }
        }
        Optional<Resource> instVsh = resourceManager.getResource(
                Identifier.fromNamespaceAndPath("ijwfps", "shaders/core/entity_instanced.vsh"));
        vanillaEntityShadersIntact = intact;
        instancedShaderPresent = instVsh.isPresent();
    }

    public static void clearCache() {
        PIPELINE_MAP.clear();
    }

    /**
     * Returns the instanced twin of {@code base} if {@code base} is a safe opaque/cutout vanilla
     * entity pipeline, or {@code null} if it must remain on the CPU path.
     */
    public static @Nullable RenderPipeline getOrCreateInstanced(@Nullable RenderPipeline base) {
        if (base == null) {
            return null;
        }
        if (PIPELINE_MAP.containsKey(base)) {
            return PIPELINE_MAP.get(base);
        }
        RenderPipeline built = buildInstancedTwin(base);
        PIPELINE_MAP.put(base, built);
        return built;
    }

    private static @Nullable RenderPipeline buildInstancedTwin(RenderPipeline base) {
        if (base.getPrimitiveTopology() != PrimitiveTopology.QUADS) {
            return null;
        }
        List<VertexFormat> bindings = base.getVertexFormatBindings();
        if (bindings.isEmpty() || !DefaultVertexFormat.ENTITY.equals(bindings.get(0))) {
            return null;
        }
        for (int i = 1; i < bindings.size(); i++) {
            if (bindings.get(i) != null) {
                return null;
            }
        }
        Map<ShaderType, Identifier> shaders = base.getShaders();
        if (!VANILLA_ENTITY_VSH.equals(shaders.get(ShaderType.VERTEX))
                || !VANILLA_ENTITY_FSH.equals(shaders.get(ShaderType.FRAGMENT))) {
            return null;
        }
        DepthStencilState dss = base.getDepthStencilState();
        if (dss == null || !dss.writeDepth()) {
            return null;
        }
        CompareOp op = dss.depthTest();
        // RenderPearl 26.4.1 uses Reverse-Z (GREATER_THAN_OR_EQUAL is normal opaque DepthStencilState.DEFAULT).
        // Only exclude coplanar EQUAL overlay passes (handled by overlaidStates CPU fallback).
        if (op == CompareOp.EQUAL) {
            return null;
        }
        List<ColorTargetState> colorTargets = base.getColorTargetStates();
        if (colorTargets.isEmpty()) {
            return null;
        }

        Identifier loc = Identifier.fromNamespaceAndPath(
                "ijwfps", "instanced_" + base.getLocation().getPath().replace('/', '_'));
        RenderPipeline.Builder builder = RenderPipeline.builder()
                .withLocation(loc)
                .withVertexShader(INSTANCED_ENTITY_VSH)
                .withFragmentShader(VANILLA_ENTITY_FSH)
                .withPrimitiveTopology(PrimitiveTopology.QUADS)
                .withVertexBinding(0, MODEL_PART_VERTEX_FORMAT)
                .withVertexBinding(1, INSTANCE_VERTEX_FORMAT)
                .withPolygonMode(base.getPolygonMode())
                .withCull(base.isCull())
                .withDepthStencilState(dss)
                .withPushConstantSize(base.pushConstantSize());

        for (BindGroupLayout bgl : base.getBindGroupLayouts()) {
            builder.withBindGroupLayout(bgl);
        }
        for (int i = 0; i < colorTargets.size(); i++) {
            ColorTargetState cts = colorTargets.get(i);
            if (cts != null) {
                builder.withColorTargetState(i, cts);
            } else {
                builder.withUnusedColorTargetState(i);
            }
        }
        ShaderDefines defines = base.getShaderDefines();
        for (String flag : defines.flags()) {
            if (flag.startsWith("OIT_")) {
                return null;
            }
            builder.withShaderDefine(flag);
        }
        for (Map.Entry<String, String> entry : defines.values().entrySet()) {
            String key = entry.getKey();
            String val = entry.getValue();
            if (!applyNumericDefine(builder, key, val)) {
                return null;
            }
        }
        return builder.build();
    }

    private static boolean applyNumericDefine(RenderPipeline.Builder builder, String key, String val) {
        try {
            builder.withShaderDefine(key, Integer.parseInt(val));
            return true;
        } catch (NumberFormatException ignored) {
        }
        try {
            builder.withShaderDefine(key, Float.parseFloat(val));
            return true;
        } catch (NumberFormatException ignored) {
            return false;
        }
    }
}
