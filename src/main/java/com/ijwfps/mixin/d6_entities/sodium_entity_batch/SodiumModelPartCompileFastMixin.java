package com.ijwfps.mixin.d6_entities.sodium_entity_batch;

import com.ijwfps.bridge.render.DirectBufferBuilderAccess;
import com.ijwfps.bridge.render.IjwfpsSodiumCubeAccess;
import com.ijwfps.bridge.render.IjwfpsSodiumEntityBatch;
import com.ijwfps.core.render.RenderThreadStack;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.List;
import net.caffeinemc.mods.sodium.api.util.ColorARGB;
import net.caffeinemc.mods.sodium.api.vertex.buffer.VertexBufferWriter;
import net.caffeinemc.mods.sodium.api.vertex.format.common.EntityVertex;
import net.caffeinemc.mods.sodium.client.render.immediate.model.EntityRenderer;
import net.caffeinemc.mods.sodium.client.render.immediate.model.ModelCuboid;
import net.caffeinemc.mods.sodium.client.render.vertex.VertexConsumerUtils;
import net.minecraft.client.model.geom.ModelPart;
import org.lwjgl.system.MemoryStack;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

/**
 * Supersedes Sodium's {@code CubeMixin.onCompile} at {@link ModelPart#compile} level (priority
 * 1100), performing a single {@link VertexConsumerUtils#convertOrLog} resolution, single matrix
 * normal prep, and single batched {@code EntityVertex} reservation across every cuboid in the part.
 */
@Mixin(value = ModelPart.class, priority = 1100)
public abstract class SodiumModelPartCompileFastMixin {
    @Unique
    private static final ModelPart.Cube[] IJWFPS_NO_CUBES = new ModelPart.Cube[0];

    @Unique
    private static final int STACK_BATCH_MAX_BYTES = 8192;

    static {
        try {
            Class.forName(EntityRenderer.class.getName(), true, ModelPart.class.getClassLoader());
        } catch (Throwable ignored) {
        }
    }

    @Shadow
    @Final
    private List<ModelPart.Cube> cubes;

    @Unique
    private ModelPart.Cube[] ijwfps$sodiumCubes;

    @Unique
    private ModelCuboid[] ijwfps$cuboids;

    @Unique
    private int ijwfps$cachedCubeCount = -1;

    @Unique
    private int ijwfps$totalVisibleVertices;

    /**
     * @author IJWFPS
     * @reason Emit all visible cuboids in a ModelPart with 1 convertOrLog + 1 buffer reserve + 0 CubeMixin CallbackInfo.
     */
    @Overwrite
    private void compile(PoseStack.Pose pose, VertexConsumer buffer, int lightCoords, int overlayCoords, int color) {
        int cubeCount = this.cubes.size();
        if (cubeCount == 0) {
            return;
        }
        if (this.ijwfps$cachedCubeCount != cubeCount || this.ijwfps$sodiumCubes == null) {
            this.ijwfps$rebuildSodiumCubeCache(cubeCount);
        }
        int totalVerts = this.ijwfps$totalVisibleVertices;
        if (totalVerts == 0) {
            return;
        }

        VertexBufferWriter writer = VertexConsumerUtils.convertOrLog(buffer);
        if (writer == null) {
            ModelPart.Cube[] cubesArr = this.ijwfps$sodiumCubes;
            for (int i = 0; i < cubesArr.length; i++) {
                cubesArr[i].compile(pose, buffer, lightCoords, overlayCoords, color);
            }
            return;
        }

        IjwfpsSodiumEntityBatch.Emitter batch = IjwfpsSodiumEntityBatch.emitter();
        ModelCuboid[] cuboids = this.ijwfps$cuboids;
        if (batch == null || cuboids == null) {
            ModelPart.Cube[] cubesArr = this.ijwfps$sodiumCubes;
            for (int i = 0; i < cubesArr.length; i++) {
                cubesArr[i].compile(pose, buffer, lightCoords, overlayCoords, color);
            }
            return;
        }

        int abgr = ColorARGB.toABGR(color);
        if (writer instanceof DirectBufferBuilderAccess direct) {
            long directPtr = direct.ijwfps$reserveRawDirect(totalVerts, EntityVertex.FORMAT);
            if (directPtr != 0L) {
                batch.emitAll(directPtr, pose, cuboids, cuboids.length, abgr, overlayCoords, lightCoords);
                return;
            }
        }

        int bytes = totalVerts * 36;
        if (bytes <= STACK_BATCH_MAX_BYTES) {
            MemoryStack stack = RenderThreadStack.acquireStack();
            int sp = stack.getPointer();
            try {
                long mem = stack.nmalloc(64, bytes);
                batch.emitAll(mem, pose, cuboids, cuboids.length, abgr, overlayCoords, lightCoords);
                writer.sodium$push(stack, mem, totalVerts, EntityVertex.FORMAT);
                return;
            } finally {
                stack.setPointer(sp);
            }
        }

        for (int i = 0; i < cuboids.length; i++) {
            ModelCuboid cuboid = cuboids[i];
            if (cuboid != null) {
                EntityRenderer.renderCuboid(pose, writer, cuboid, lightCoords, overlayCoords, abgr);
            }
        }
    }

    @Unique
    private void ijwfps$rebuildSodiumCubeCache(int cubeCount) {
        ModelPart.Cube[] arr = this.cubes.toArray(IJWFPS_NO_CUBES);
        ModelCuboid[] cuboids = new ModelCuboid[arr.length];
        int totalVerts = 0;
        boolean allValid = true;
        for (int i = 0; i < arr.length; i++) {
            ModelPart.Cube cube = arr[i];
            if (!(cube instanceof IjwfpsSodiumCubeAccess cubeAccess)) {
                allValid = false;
                break;
            }
            ModelCuboid cuboid = cubeAccess.ijwfps$getSodiumCuboid();
            if (cuboid == null) {
                allValid = false;
                break;
            }
            int verts = 0;
            for (int f = 0; f < 6; f++) {
                if (cuboid.shouldDrawFace(f)) {
                    verts += 4;
                }
            }
            cuboids[i] = verts > 0 ? cuboid : null;
            totalVerts += verts;
        }
        this.ijwfps$sodiumCubes = arr;
        this.ijwfps$cuboids = allValid ? cuboids : null;
        this.ijwfps$totalVisibleVertices = allValid ? totalVerts : Math.max(arr.length, 1);
        this.ijwfps$cachedCubeCount = arr.length;
    }
}
