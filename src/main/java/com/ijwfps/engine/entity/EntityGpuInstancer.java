package com.ijwfps.engine.entity;

import com.ijwfps.IjwfpsConfig;
import com.ijwfps.bridge.v5.IjwfpsInstancedPartAccess;
import com.ijwfps.bridge.v5.OnDiskCrashSentinel;
import com.ijwfps.bridge.v5.SwitchPointCircuitBreaker;
import com.ijwfps.registry.IjwfpsRuntime;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.device.DeviceInfo;
import com.mojang.renderpearl.api.device.GpuDevice;
import com.mojang.renderpearl.api.pipeline.CompiledRenderPipeline;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import it.unimi.dsi.fastutil.objects.Reference2IntOpenHashMap;
import it.unimi.dsi.fastutil.objects.Reference2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.objects.ReferenceOpenHashSet;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.nio.ByteBuffer;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.oit.OitStage;
import net.minecraft.client.renderer.rendertype.PreparedRenderType;
import net.minecraft.client.renderer.rendertype.RenderType;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.jspecify.annotations.Nullable;
import org.lwjgl.system.MemoryUtil;

/**
 * Hardware-instanced {@link ModelPart} renderer using RenderPearl 26.4.1's native dual-binding
 * {@code VertexFormat} ({@code stepRate = 0} static part atlas + {@code stepRate = 1} 64 B/instance
 * transform stream) ({@code V5-RFC-015}, {@code render.entity_gpu_part_instancing}).
 *
 * <p>All seven R5 safety invariants are enforced at runtime:
 * <ol>
 *   <li>Feature toggle + {@link SwitchPointCircuitBreaker} fail-safe fallback.</li>
 *   <li>{@link OnDiskCrashSentinel} automatic quarantine after any unclean crash.</li>
 *   <li>Vulkan-only backend gating (clean no-op on OpenGL fallback) + {@code nonZeroFirstInstance}
 *       capability branching.</li>
 *   <li>Automatic yield when Iris shader packs or shadow passes are active.</li>
 *   <li>Automatic yield when any resource pack overrides vanilla entity core shaders/includes.</li>
 *   <li>Opaque/cutout-only gating with per-entity {@code overlaidStates} exclusion so coplanar
 *       {@code EQUAL}/{@code GEQUAL}, decal, or blended overlays never split across CPU vs GPU math.</li>
 *   <li>Zero transfers inside {@code RenderPass} and deterministic {@code GpuBuffer.close()} on
 *       reload, level unload, and shutdown.</li>
 * </ol>
 */
public final class EntityGpuInstancer {
    public static final String FEATURE_ID = "render.entity_gpu_part_instancing";
    private static final int MIN_SUBMITS_PER_RT = 4;
    private static final int INSTANCE_STRIDE = InstancedEntityPipelines.INSTANCE_STRIDE_BYTES;

    private static final SwitchPointCircuitBreaker BREAKER = new SwitchPointCircuitBreaker(FEATURE_ID);
    private static final MethodHandle BREAKER_ACTIVE = BREAKER.isEnabledHandle();
    private static final boolean FEATURE_ENABLED = resolveFeatureEnabled();
    private static final @Nullable OnDiskCrashSentinel CRASH_SENTINEL = initCrashSentinel();

    private static final @Nullable MethodHandle IRIS_IN_USE;
    private static final @Nullable MethodHandle IRIS_SHADOW_PASS;

    static {
        MethodHandle inUse = null;
        MethodHandle shadowPass = null;
        try {
            Class<?> apiClass = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
            MethodHandles.Lookup lookup = MethodHandles.publicLookup();
            Object instance = lookup.findStatic(apiClass, "getInstance", MethodType.methodType(apiClass))
                    .invoke();
            inUse = lookup.findVirtual(apiClass, "isShaderPackInUse", MethodType.methodType(boolean.class))
                    .bindTo(instance);
            shadowPass = lookup.findVirtual(apiClass, "isRenderingShadowPass", MethodType.methodType(boolean.class))
                    .bindTo(instance);
        } catch (Throwable ignored) {
            // Iris absent or API unavailable: zero shader pack conflict.
        }
        IRIS_IN_USE = inUse;
        IRIS_SHADOW_PASS = shadowPass;
        EntityCacheLifecycle.registerInvalidationListener(EntityGpuInstancer::invalidateGpuResources);
    }

    private static final StaticPartMeshAtlas ATLAS = new StaticPartMeshAtlas();

    private static int backendState; // 0 = unknown, 1 = vulkan ok, -1 = unsupported (e.g. OpenGL)
    private static boolean nonZeroFirstInstance;
    private static boolean currentGroupStrictlyOrdered;
    private static boolean loggedFirstActivation;

    // Reusable zero-alloc per-group scratch structures (Render thread only)
    private static final ReferenceOpenHashSet<Object> OVERLAID_STATES = new ReferenceOpenHashSet<>(32);
    private static final Reference2IntOpenHashMap<RenderType> RT_COUNTS = new Reference2IntOpenHashMap<>(32);
    private static final Reference2ObjectOpenHashMap<RenderType, RtWorkBucket> RT_WORK_MAP =
            new Reference2ObjectOpenHashMap<>(32);
    private static final List<RtWorkBucket> ACTIVE_RT_BUCKETS = new ArrayList<>(32);
    private static final List<RtWorkBucket> RT_BUCKET_POOL = new ArrayList<>(32);
    private static final List<PartWorkBucket> PART_BUCKET_POOL = new ArrayList<>(128);
    private static int rtPoolCursor;
    private static int partPoolCursor;
    private static boolean[] instancedMask = new boolean[256];

    // Per-frame prepared groups aligned 1:1 with RenderTypeFeatureRenderer.groups indices
    private static final List<@Nullable CompiledGroup> PREPARED_GROUPS = new ArrayList<>(8);

    private EntityGpuInstancer() {}

    private static boolean resolveFeatureEnabled() {
        var res = IjwfpsRuntime.resolution();
        return res == null || res.isFeatureEnabled(FEATURE_ID);
    }

    private static @Nullable OnDiskCrashSentinel initCrashSentinel() {
        if (!FEATURE_ENABLED) {
            return null;
        }
        try {
            Path dir =
                    FabricLoader.getInstance().getConfigDir().resolve("ijwfps").resolve("sentinels");
            OnDiskCrashSentinel sentinel = new OnDiskCrashSentinel(dir, Long.toHexString(System.nanoTime()));
            if (sentinel.isQuarantined(FEATURE_ID)) {
                BREAKER.trip("quarantined by OnDiskCrashSentinel after previous unclean shutdown");
                IjwfpsConfig.LOGGER.warn(
                        "IJWFPS quarantined {} due to an unclean prior shutdown; using CPU entity path.", FEATURE_ID);
            }
            return sentinel;
        } catch (Throwable ignored) {
            return null;
        }
    }

    /** Converts ARGB ({@code 0xAARRGGBB}) to little-endian ABGR ({@code 0xAABBGGRR}) for {@code RGBA8_UNORM}. */
    public static int argbToAbgr(int argb) {
        return (argb & 0xFF00FF00) | ((argb & 0x00FF0000) >>> 16) | ((argb & 0x000000FF) << 16);
    }

    public static void setCurrentGroupStrictlyOrdered(boolean strictlyOrdered) {
        currentGroupStrictlyOrdered = strictlyOrdered;
    }

    public static boolean isActive() {
        if (!FEATURE_ENABLED || !InstancedEntityPipelines.areVanillaEntityShadersIntact()) {
            return false;
        }
        try {
            if (!(boolean) BREAKER_ACTIVE.invokeExact()) {
                return false;
            }
        } catch (Throwable t) {
            return false;
        }
        if (isIrisBlocking()) {
            return false;
        }
        int bs = backendState;
        if (bs == 0) {
            bs = probeBackendCapabilities();
            backendState = bs;
        }
        return bs > 0;
    }

    private static boolean isIrisBlocking() {
        if (IRIS_IN_USE != null) {
            try {
                if ((boolean) IRIS_IN_USE.invokeExact() || (boolean) IRIS_SHADOW_PASS.invokeExact()) {
                    return true;
                }
            } catch (Throwable ignored) {
                return true;
            }
        }
        return false;
    }

    private static int probeBackendCapabilities() {
        try {
            GpuDevice dev = RenderSystem.tryGetDevice();
            if (dev == null) {
                return 0;
            }
            DeviceInfo info = dev.getDeviceInfo();
            String name = info.backendName();
            if (name == null || !name.toLowerCase(Locale.ROOT).contains("vulkan")) {
                return -1;
            }
            nonZeroFirstInstance = info.features().nonZeroFirstInstance();
            return 1;
        } catch (Throwable t) {
            tripBreaker("backend capability probe failed", t);
            return -1;
        }
    }

    public static void tripBreaker(String reason, @Nullable Throwable cause) {
        if (BREAKER.trip(reason)) {
            invalidateGpuResources();
            if (CRASH_SENTINEL != null) {
                CRASH_SENTINEL.disarm(FEATURE_ID);
            }
            IjwfpsConfig.LOGGER.warn(
                    "IJWFPS tripped {} circuit breaker ({}); falling back to CPU entity emission", FEATURE_ID, cause);
        }
    }

    /** Deterministically releases GPU buffers and clears pipeline caches on reload or world change. */
    public static void invalidateGpuResources() {
        PREPARED_GROUPS.clear();
        ATLAS.close();
        InstancedEntityPipelines.clearCache();
        backendState = 0;
    }

    /** Called on clean {@code ShaderManager.close()} shutdown to free VRAM and clear the crash sentinel. */
    public static void shutdown() {
        invalidateGpuResources();
        if (CRASH_SENTINEL != null) {
            CRASH_SENTINEL.disarm(FEATURE_ID);
        }
    }

    /**
     * Processes one {@code ModelFeatureRenderer} group strictly OUTSIDE any {@code RenderPass}.
     * Eligible batched submits are staged for GPU instancing; all other submits are forwarded to
     * {@code cpuFallback} (vanilla {@code prepareModel}).
     *
     * @return {@code true} if this method handled the entire {@code submits} list;
     *         {@code false} to let vanilla {@code buildGroup} execute unmodified.
     */
    public static boolean processGroup(
            int groupIndex,
            PoseStack poseStack,
            List<ModelFeatureRenderer.Submit<?>> submits,
            Consumer<ModelFeatureRenderer.Submit<?>> cpuFallback) {
        ensureGroupSlot(groupIndex, null);
        if (currentGroupStrictlyOrdered || submits.size() < MIN_SUBMITS_PER_RT || !isActive()) {
            return false;
        }

        try {
            OVERLAID_STATES.clear();
            RT_COUNTS.clear();
            boolean anyBatchable = false;

            int submitCount = submits.size();
            for (int i = 0; i < submitCount; i++) {
                ModelFeatureRenderer.Submit<?> s = submits.get(i);
                RenderType rt = s.renderType();
                if (s.sheetedDecalPose() != null
                        || s.uvMapping() != null
                        || !isEligibleRenderType(rt)
                        || (s.pose().pose().properties() & Matrix4fc.PROPERTY_AFFINE) == 0) {
                    if (s.state() != null) {
                        OVERLAID_STATES.add(s.state());
                    }
                    continue;
                }
                int cnt = RT_COUNTS.addTo(rt, 1) + 1;
                if (cnt >= MIN_SUBMITS_PER_RT) {
                    anyBatchable = true;
                }
            }

            if (!anyBatchable) {
                return false;
            }

            resetWorkPools();
            if (instancedMask.length < submitCount) {
                instancedMask = new boolean[Math.max(submitCount, instancedMask.length << 1)];
            }
            boolean[] mask = instancedMask;
            int totalInstances = 0;
            int maxPartQuads = 0;

            for (int i = 0; i < submitCount; i++) {
                mask[i] = false;
                ModelFeatureRenderer.Submit<?> s = submits.get(i);
                RenderType rt = s.renderType();
                if (s.sheetedDecalPose() != null
                        || s.uvMapping() != null
                        || (s.state() != null && OVERLAID_STATES.contains(s.state()))
                        || RT_COUNTS.getInt(rt) < MIN_SUBMITS_PER_RT) {
                    continue;
                }

                RenderPipeline instPipeline = InstancedEntityPipelines.getOrCreateInstanced(rt.nonOitPipeline);
                if (instPipeline == null) {
                    continue;
                }

                Model<?> model = s.model();
                if (!ensureModelTreeStaged(model.root())) {
                    continue;
                }

                RtWorkBucket rtBucket = acquireRtBucket(rt, instPipeline);
                poseStack.last().set(s.pose());
                setupModelAnimUnchecked(model, s.state());
                int abgr = argbToAbgr(s.tintedColor());
                int added =
                        collectModelParts(model.root(), poseStack, rtBucket, abgr, s.overlayCoords(), s.lightCoords());
                mask[i] = true;
                totalInstances += added;
                if (rtBucket.maxQuads > maxPartQuads) {
                    maxPartQuads = rtBucket.maxQuads;
                }
            }

            if (totalInstances == 0 || maxPartQuads == 0) {
                return false;
            }

            if (CRASH_SENTINEL != null) {
                CRASH_SENTINEL.arm(FEATURE_ID);
            }

            CompiledGroup compiled = uploadGroup(totalInstances, maxPartQuads);
            if (compiled == null) {
                return false;
            }
            ensureGroupSlot(groupIndex, compiled);

            // Only emit non-instanced submits AFTER GPU upload succeeds so errors never duplicate draws
            for (int i = 0; i < submitCount; i++) {
                if (!mask[i]) {
                    cpuFallback.accept(submits.get(i));
                }
            }
            return true;
        } catch (Throwable t) {
            tripBreaker("processGroup failure", t);
            return false;
        }
    }

    @SuppressWarnings("unchecked")
    private static <S> void setupModelAnimUnchecked(Model<? super S> model, Object state) {
        model.setupAnim((S) state);
    }

    private static boolean isEligibleRenderType(RenderType rt) {
        if (rt.hasBlending()
                || rt.sortOnUpload()
                || rt.primitiveTopology() != PrimitiveTopology.QUADS
                || !DefaultVertexFormat.ENTITY.equals(rt.format())) {
            return false;
        }
        return InstancedEntityPipelines.getOrCreateInstanced(rt.nonOitPipeline) != null;
    }

    private static IjwfpsInstancedPartAccess partAccess(Object part) {
        return (IjwfpsInstancedPartAccess) part;
    }

    private static boolean ensureModelTreeStaged(ModelPart part) {
        IjwfpsInstancedPartAccess access = partAccess(part);
        if (!ATLAS.ensurePartStaged(part, access)) {
            return false;
        }
        ModelPart[] children = access.ijwfps$getInstancedChildrenArray();
        for (int i = 0; i < children.length; i++) {
            if (!ensureModelTreeStaged(children[i])) {
                return false;
            }
        }
        return true;
    }

    private static int collectModelParts(
            ModelPart part, PoseStack poseStack, RtWorkBucket rtBucket, int abgr, int overlay, int light) {
        if (!part.visible) {
            return 0;
        }
        IjwfpsInstancedPartAccess access = partAccess(part);
        ModelPart[] children = access.ijwfps$getInstancedChildrenArray();
        int quadCount = part.skipDraw ? 0 : access.ijwfps$getInstancedQuadCount();
        if (quadCount <= 0 && children.length == 0) {
            return 0;
        }

        int added = 0;
        poseStack.pushPose();
        part.translateAndRotate(poseStack);
        if (quadCount > 0) {
            PoseStack.Pose pose = poseStack.last();
            PartWorkBucket pb = rtBucket.getOrAddPart(part, access.ijwfps$getInstancedBaseVertex(), quadCount);
            pb.append(pose.pose(), abgr, overlay, light, pose.trustedNormals ? 1 : 0);
            if (quadCount > rtBucket.maxQuads) {
                rtBucket.maxQuads = quadCount;
            }
            added = 1;
        }
        for (int i = 0; i < children.length; i++) {
            added += collectModelParts(children[i], poseStack, rtBucket, abgr, overlay, light);
        }
        poseStack.popPose();
        return added;
    }

    private static @Nullable CompiledGroup uploadGroup(int totalInstances, int maxPartQuads) {
        CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder();
        if (!ATLAS.flushPendingUploads(encoder)) {
            return null;
        }
        GpuBufferSlice atlasSlice = ATLAS.fullSlice();
        if (atlasSlice == null) {
            return null;
        }

        // Ensure sequential quad index buffer has storage BEFORE any RenderPass opens
        RenderSystem.AutoStorageIndexBuffer seqBuf = RenderSystem.getSequentialBuffer(PrimitiveTopology.QUADS);
        GpuBuffer indexBuffer = seqBuf.getBuffer(maxPartQuads * 6);

        long totalBytes = (long) totalInstances * INSTANCE_STRIDE;
        GpuBufferSlice.MappedView mapped =
                encoder.transientMemory().allocateGpuMapped(totalBytes, 16L, GpuBuffer.USAGE_VERTEX);
        GpuBufferSlice instanceSlice = mapped.slice();
        try {
            ByteBuffer bb = mapped.data();
            long dst = MemoryUtil.memAddress(bb);
            int rtCount = ACTIVE_RT_BUCKETS.size();
            CompiledRtBatch[] rtBatches = new CompiledRtBatch[rtCount];
            int cursorInst = 0;

            for (int r = 0; r < rtCount; r++) {
                RtWorkBucket rwb = ACTIVE_RT_BUCKETS.get(r);
                int pCount = rwb.partList.size();
                CompiledPartDraw[] partDraws = new CompiledPartDraw[pCount];
                for (int p = 0; p < pCount; p++) {
                    PartWorkBucket pwb = rwb.partList.get(p);
                    int instCnt = pwb.count;
                    dst = writeInstancesNative(dst, pwb.poseFloats, pwb.metaInts, instCnt);
                    partDraws[p] = new CompiledPartDraw(pwb.baseVertex, pwb.quadCount * 6, cursorInst, instCnt);
                    cursorInst += instCnt;
                }
                rtBatches[r] = new CompiledRtBatch(rwb.renderType.prepare(), rwb.instancedPipeline, partDraws);
            }
            return new CompiledGroup(atlasSlice, instanceSlice, indexBuffer, seqBuf.type(), rtBatches);
        } finally {
            mapped.close();
        }
    }

    private static long writeInstancesNative(long dst, float[] pose, int[] meta, int count) {
        for (int i = 0; i < count; i++) {
            int f = i * 12;
            int m = i << 2;
            MemoryUtil.memPutFloat(dst, pose[f]);
            MemoryUtil.memPutFloat(dst + 4L, pose[f + 1]);
            MemoryUtil.memPutFloat(dst + 8L, pose[f + 2]);
            MemoryUtil.memPutFloat(dst + 12L, pose[f + 3]);
            MemoryUtil.memPutFloat(dst + 16L, pose[f + 4]);
            MemoryUtil.memPutFloat(dst + 20L, pose[f + 5]);
            MemoryUtil.memPutFloat(dst + 24L, pose[f + 6]);
            MemoryUtil.memPutFloat(dst + 28L, pose[f + 7]);
            MemoryUtil.memPutFloat(dst + 32L, pose[f + 8]);
            MemoryUtil.memPutFloat(dst + 36L, pose[f + 9]);
            MemoryUtil.memPutFloat(dst + 40L, pose[f + 10]);
            MemoryUtil.memPutFloat(dst + 44L, pose[f + 11]);
            MemoryUtil.memPutInt(dst + 48L, meta[m]);
            MemoryUtil.memPutInt(dst + 52L, meta[m + 1]);
            MemoryUtil.memPutInt(dst + 56L, meta[m + 2]);
            MemoryUtil.memPutInt(dst + 60L, meta[m + 3]);
            dst += INSTANCE_STRIDE;
        }
        return dst;
    }

    /** Executes all prepared instanced batches for {@code groupIndex} inside the active {@code RenderPass}. */
    public static void executeGroup(int groupIndex, @Nullable OitStage oitStage, RenderPass pass) {
        if (oitStage != null || groupIndex < 0 || groupIndex >= PREPARED_GROUPS.size()) {
            return;
        }
        CompiledGroup group = PREPARED_GROUPS.get(groupIndex);
        if (group == null) {
            return;
        }
        try {
            CompiledRtBatch[] rtBatches = group.rtBatches;
            for (int r = 0; r < rtBatches.length; r++) {
                CompiledRtBatch batch = rtBatches[r];
                CompiledRenderPipeline compiled =
                        RenderSystem.getCompiledPipeline(batch.instancedPipeline, pass.activeSubpass());
                pass.setPipeline(compiled);
                RenderSystem.bindDefaultUniforms(pass);
                pass.setUniform("DynamicTransforms", batch.preparedRt.dynamicTransforms());
                pass.setVertexBuffer(0, group.atlasSlice);
                if (nonZeroFirstInstance) {
                    pass.setVertexBuffer(1, group.instanceSlice);
                }
                List<PreparedRenderType.Texture> textures = batch.preparedRt.textures();
                for (int t = 0, tn = textures.size(); t < tn; t++) {
                    PreparedRenderType.Texture tex = textures.get(t);
                    pass.setUniform(tex.name(), tex.textureView(), tex.sampler());
                }
                pass.setIndexBuffer(group.indexBuffer, group.indexType);

                CompiledPartDraw[] parts = batch.partDraws;
                for (int p = 0; p < parts.length; p++) {
                    CompiledPartDraw d = parts[p];
                    if (nonZeroFirstInstance) {
                        pass.drawIndexed(d.indexCount, d.instanceCount, 0, d.baseVertex, d.firstInstance);
                    } else {
                        long off = (long) d.firstInstance * INSTANCE_STRIDE;
                        long len = (long) d.instanceCount * INSTANCE_STRIDE;
                        pass.setVertexBuffer(1, group.instanceSlice.slice(off, len));
                        pass.drawIndexed(d.indexCount, d.instanceCount, 0, d.baseVertex, 0);
                    }
                }
            }
            if (!loggedFirstActivation) {
                loggedFirstActivation = true;
                IjwfpsConfig.LOGGER.info(
                        "IJWFPS {} active (nonZeroFirstInstance={}, rtBatches={})",
                        FEATURE_ID,
                        nonZeroFirstInstance,
                        rtBatches.length);
            }
        } catch (Throwable t) {
            tripBreaker("executeGroup draw failure", t);
        }
    }

    public static void finishExecute() {
        PREPARED_GROUPS.clear();
    }

    private static void ensureGroupSlot(int idx, @Nullable CompiledGroup group) {
        while (PREPARED_GROUPS.size() <= idx) {
            PREPARED_GROUPS.add(null);
        }
        PREPARED_GROUPS.set(idx, group);
    }

    private static void resetWorkPools() {
        RT_WORK_MAP.clear();
        ACTIVE_RT_BUCKETS.clear();
        rtPoolCursor = 0;
        partPoolCursor = 0;
    }

    private static RtWorkBucket acquireRtBucket(RenderType rt, RenderPipeline instPipeline) {
        RtWorkBucket bucket = RT_WORK_MAP.get(rt);
        if (bucket != null) {
            return bucket;
        }
        if (rtPoolCursor < RT_BUCKET_POOL.size()) {
            bucket = RT_BUCKET_POOL.get(rtPoolCursor++);
        } else {
            bucket = new RtWorkBucket();
            RT_BUCKET_POOL.add(bucket);
            rtPoolCursor++;
        }
        bucket.reset(rt, instPipeline);
        RT_WORK_MAP.put(rt, bucket);
        ACTIVE_RT_BUCKETS.add(bucket);
        return bucket;
    }

    private static PartWorkBucket acquirePartBucket(int baseVertex, int quadCount) {
        PartWorkBucket pb;
        if (partPoolCursor < PART_BUCKET_POOL.size()) {
            pb = PART_BUCKET_POOL.get(partPoolCursor++);
        } else {
            pb = new PartWorkBucket();
            PART_BUCKET_POOL.add(pb);
            partPoolCursor++;
        }
        pb.reset(baseVertex, quadCount);
        return pb;
    }

    private static final class RtWorkBucket {
        RenderType renderType;
        RenderPipeline instancedPipeline;
        int maxQuads;
        final Reference2ObjectOpenHashMap<ModelPart, PartWorkBucket> partMap = new Reference2ObjectOpenHashMap<>(16);
        final List<PartWorkBucket> partList = new ArrayList<>(16);

        void reset(RenderType rt, RenderPipeline pipeline) {
            this.renderType = rt;
            this.instancedPipeline = pipeline;
            this.maxQuads = 0;
            this.partMap.clear();
            this.partList.clear();
        }

        PartWorkBucket getOrAddPart(ModelPart part, int baseVertex, int quadCount) {
            PartWorkBucket pb = this.partMap.get(part);
            if (pb == null) {
                pb = acquirePartBucket(baseVertex, quadCount);
                this.partMap.put(part, pb);
                this.partList.add(pb);
            }
            return pb;
        }
    }

    private static final class PartWorkBucket {
        int baseVertex;
        int quadCount;
        int count;
        float[] poseFloats = new float[16 * 12];
        int[] metaInts = new int[16 * 4];

        void reset(int baseVertex, int quadCount) {
            this.baseVertex = baseVertex;
            this.quadCount = quadCount;
            this.count = 0;
        }

        void append(Matrix4f m, int abgr, int overlay, int light, int flags) {
            int idx = this.count;
            int f = idx * 12;
            if (f + 12 > this.poseFloats.length) {
                this.poseFloats = Arrays.copyOf(this.poseFloats, this.poseFloats.length << 1);
                this.metaInts = Arrays.copyOf(this.metaInts, this.metaInts.length << 1);
            }
            float[] pf = this.poseFloats;
            // Row 0 = (m00, m10, m20, m30), Row 1 = (m01, m11, m21, m31), Row 2 = (m02, m12, m22, m32)
            pf[f] = m.m00();
            pf[f + 1] = m.m10();
            pf[f + 2] = m.m20();
            pf[f + 3] = m.m30();
            pf[f + 4] = m.m01();
            pf[f + 5] = m.m11();
            pf[f + 6] = m.m21();
            pf[f + 7] = m.m31();
            pf[f + 8] = m.m02();
            pf[f + 9] = m.m12();
            pf[f + 10] = m.m22();
            pf[f + 11] = m.m32();
            int mi = idx << 2;
            int[] mt = this.metaInts;
            mt[mi] = abgr;
            mt[mi + 1] = overlay;
            mt[mi + 2] = light;
            mt[mi + 3] = flags;
            this.count = idx + 1;
        }
    }

    private record CompiledPartDraw(int baseVertex, int indexCount, int firstInstance, int instanceCount) {}

    private record CompiledRtBatch(
            PreparedRenderType preparedRt, RenderPipeline instancedPipeline, CompiledPartDraw[] partDraws) {}

    private record CompiledGroup(
            GpuBufferSlice atlasSlice,
            GpuBufferSlice instanceSlice,
            GpuBuffer indexBuffer,
            com.mojang.renderpearl.api.pipeline.IndexType indexType,
            CompiledRtBatch[] rtBatches) {}
}
