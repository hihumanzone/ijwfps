package com.ijwfps.mixin.compat.sodium;

import com.ijwfps.core.render.DirectBufferBuilderAccess;
import com.ijwfps.core.render.RenderThreadStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.caffeinemc.mods.sodium.api.util.ColorARGB;
import net.caffeinemc.mods.sodium.api.vertex.buffer.VertexBufferWriter;
import net.caffeinemc.mods.sodium.api.vertex.format.common.ParticleVertex;
import net.caffeinemc.mods.sodium.client.render.vertex.VertexConsumerUtils;
import net.minecraft.client.renderer.state.level.QuadParticleRenderState;
import org.joml.Quaternionf;
import org.lwjgl.system.MemoryStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

/**
 * Overwrites {@link QuadParticleRenderState#renderRotatedQuad} at priority 1100 (superseding
 * Sodium's cancellable {@code @Inject} in {@code QuadParticleRenderStateMixin}) to eliminate
 * ~1.46 GB / 15s {@code CallbackInfo} allocations while computing the two rotated basis vectors
 * once per quad and writing directly into {@code ByteBufferBuilder} when possible.
 */
@Mixin(value = QuadParticleRenderState.class, priority = 1100)
public abstract class SodiumQuadParticleRenderFastMixin {
    @Shadow
    private void renderVertex(
            VertexConsumer builder,
            Quaternionf rotation,
            float x,
            float y,
            float z,
            float nx,
            float ny,
            float scale,
            float u,
            float v,
            int color,
            int lightCoords) {}

    /**
     * @author IJWFPS
     * @reason Eliminate per-particle CallbackInfo and MemoryStack.stackPush() overhead.
     */
    @Overwrite
    protected void renderRotatedQuad(
            VertexConsumer builder,
            float x,
            float y,
            float z,
            float xRot,
            float yRot,
            float zRot,
            float wRot,
            float scale,
            float u0,
            float u1,
            float v0,
            float v1,
            int color,
            int lightCoords) {
        VertexBufferWriter writer = VertexConsumerUtils.convertOrLog(builder);
        if (writer == null) {
            Quaternionf rotation = new Quaternionf(xRot, yRot, zRot, wRot);
            this.renderVertex(builder, rotation, x, y, z, 1.0F, -1.0F, scale, u1, v1, color, lightCoords);
            this.renderVertex(builder, rotation, x, y, z, 1.0F, 1.0F, scale, u1, v0, color, lightCoords);
            this.renderVertex(builder, rotation, x, y, z, -1.0F, 1.0F, scale, u0, v0, color, lightCoords);
            this.renderVertex(builder, rotation, x, y, z, -1.0F, -1.0F, scale, u0, v1, color, lightCoords);
            return;
        }

        // Compute rotated X and Y basis vectors scaled by particle size (exact JOML norm-invariant form)
        float xx = xRot * xRot;
        float yy = yRot * yRot;
        float zz = zRot * zRot;
        float ww = wRot * wRot;
        float xy = xRot * yRot;
        float xz = xRot * zRot;
        float yz = yRot * zRot;
        float wx = wRot * xRot;
        float wy = wRot * yRot;
        float wz = wRot * zRot;
        float s = scale / (xx + yy + zz + ww);

        float ax = (ww + xx - yy - zz) * s;
        float ay = 2.0F * (xy + wz) * s;
        float az = 2.0F * (xz - wy) * s;

        float bx = 2.0F * (xy - wz) * s;
        float by = (ww - xx + yy - zz) * s;
        float bz = 2.0F * (yz + wx) * s;

        int abgr = ColorARGB.toABGR(color);

        if (writer instanceof DirectBufferBuilderAccess direct) {
            long directPtr = direct.ijwfps$reserveRawDirect(4, ParticleVertex.FORMAT);
            if (directPtr != 0L) {
                ijwfps$writeParticleQuad(directPtr, x, y, z, ax, ay, az, bx, by, bz, u0, u1, v0, v1, abgr, lightCoords);
                return;
            }
        }

        MemoryStack stack = RenderThreadStack.acquireStack();
        int sp = stack.getPointer();
        try {
            long ptr = stack.nmalloc(16, 112);
            ijwfps$writeParticleQuad(ptr, x, y, z, ax, ay, az, bx, by, bz, u0, u1, v0, v1, abgr, lightCoords);
            writer.sodium$push(stack, ptr, 4, ParticleVertex.FORMAT);
        } finally {
            stack.setPointer(sp);
        }
    }

    @Unique
    private static void ijwfps$writeParticleQuad(
            long ptr,
            float x,
            float y,
            float z,
            float ax,
            float ay,
            float az,
            float bx,
            float by,
            float bz,
            float u0,
            float u1,
            float v0,
            float v1,
            int abgr,
            int light) {
        ParticleVertex.put(ptr, x + ax - bx, y + ay - by, z + az - bz, u1, v1, abgr, light);
        ParticleVertex.put(ptr + 28L, x + ax + bx, y + ay + by, z + az + bz, u1, v0, abgr, light);
        ParticleVertex.put(ptr + 56L, x - ax + bx, y - ay + by, z - az + bz, u0, v0, abgr, light);
        ParticleVertex.put(ptr + 84L, x - ax - bx, y - ay - by, z - az - bz, u0, v1, abgr, light);
    }
}
