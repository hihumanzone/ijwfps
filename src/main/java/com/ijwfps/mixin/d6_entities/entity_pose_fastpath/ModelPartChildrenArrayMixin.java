package com.ijwfps.mixin.d6_entities.entity_pose_fastpath;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.List;
import java.util.Map;
import net.minecraft.client.model.geom.ModelPart;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

/**
 * Replaces per-call {@code children.values().iterator()} allocation inside {@link ModelPart#render}
 * with a cached flat {@code ModelPart[]} array (zero-length singleton on leaves), eliminating
 * iterator allocations and hash-map bucket traversal on every entity part ({@code V5-RFC-013}).
 */
@Mixin(ModelPart.class)
public abstract class ModelPartChildrenArrayMixin {
    @Unique
    private static final ModelPart[] IJWFPS_NO_CHILDREN = new ModelPart[0];

    @Shadow
    public boolean visible;

    @Shadow
    public boolean skipDraw;

    @Shadow
    @Final
    private List<ModelPart.Cube> cubes;

    @Shadow
    @Final
    private Map<String, ModelPart> children;

    @Unique
    private ModelPart[] ijwfps$childrenArray;

    @Unique
    private int ijwfps$cachedChildCount = -1;

    @Shadow
    public abstract void translateAndRotate(PoseStack poseStack);

    @Shadow
    protected abstract void compile(
            PoseStack.Pose pose, VertexConsumer buffer, int lightCoords, int overlayCoords, int color);

    /**
     * @author IJWFPS
     * @reason Flat cached ModelPart[] traversal avoiding children.values().iterator() on every leaf and node.
     */
    @Overwrite
    public void render(PoseStack poseStack, VertexConsumer buffer, int lightCoords, int overlayCoords, int color) {
        if (!this.visible) {
            return;
        }
        ModelPart[] kids = this.ijwfps$childrenArray;
        int childSize = this.children.size();
        if (kids == null || this.ijwfps$cachedChildCount != childSize) {
            kids = childSize == 0 ? IJWFPS_NO_CHILDREN : this.children.values().toArray(IJWFPS_NO_CHILDREN);
            this.ijwfps$childrenArray = kids;
            this.ijwfps$cachedChildCount = childSize;
        }
        if (this.cubes.isEmpty() && kids.length == 0) {
            return;
        }
        poseStack.pushPose();
        this.translateAndRotate(poseStack);
        if (!this.skipDraw) {
            this.compile(poseStack.last(), buffer, lightCoords, overlayCoords, color);
        }
        for (int i = 0; i < kids.length; i++) {
            kids[i].render(poseStack, buffer, lightCoords, overlayCoords, color);
        }
        poseStack.popPose();
    }
}
