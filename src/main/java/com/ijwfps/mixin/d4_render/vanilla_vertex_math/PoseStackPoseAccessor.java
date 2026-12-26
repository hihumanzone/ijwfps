package com.ijwfps.mixin.d4_render.vanilla_vertex_math;

import com.mojang.blaze3d.vertex.PoseStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(PoseStack.Pose.class)
public interface PoseStackPoseAccessor {
    @Accessor("trustedNormals")
    boolean ijwfps$trustedNormals();
}
