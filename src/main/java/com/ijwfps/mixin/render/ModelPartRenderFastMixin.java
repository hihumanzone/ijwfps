package com.ijwfps.mixin.render;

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
 * Eliminates {@code Object2ObjectArrayMap$ValuesCollection$1} and {@code ImmutableCollections$ListItr}
 * iterator heap allocations on every {@link ModelPart#render} and {@link ModelPart#compile} call
 * by caching both child parts and cubes in flat arrays.
 */
@Mixin(ModelPart.class)
public abstract class ModelPartRenderFastMixin {
    @Unique
    private static final ModelPart[] IJWFPS_NO_CHILDREN = new ModelPart[0];

    @Unique
    private static final ModelPart.Cube[] IJWFPS_NO_CUBES = new ModelPart.Cube[0];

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

    @Shadow
    public abstract void translateAndRotate(PoseStack poseStack);

    @Unique
    private ModelPart[] ijwfps$childArray;

    @Unique
    private Map<String, ModelPart> ijwfps$cachedChildrenMap;

    @Unique
    private int ijwfps$cachedChildCount = -1;

    @Unique
    private ModelPart.Cube[] ijwfps$cubesArray;

    @Unique
    private int ijwfps$cachedCubeCount = -1;

    /**
     * @author IJWFPS
     * @reason Iterates cached child array instead of allocating map value iterators and avoids {@code CallbackInfo}.
     */
    @Overwrite
    public void render(
            PoseStack poseStack,
            VertexConsumer buffer,
            int packedLight,
            int packedOverlay,
            int color) {
        if (!this.visible) {
            return;
        }
        int childCount = this.children.size();
        int cubeCount = this.cubes.size();
        if (childCount == 0 && cubeCount == 0) {
            return;
        }
        poseStack.pushPose();
        this.translateAndRotate(poseStack);
        if (!this.skipDraw && cubeCount > 0) {
            this.compile(poseStack.last(), buffer, packedLight, packedOverlay, color);
        }
        if (childCount > 0) {
            ModelPart[] childrenArr = this.ijwfps$childArray;
            if (childrenArr == null
                    || this.ijwfps$cachedChildCount != childCount
                    || this.ijwfps$cachedChildrenMap != this.children) {
                childrenArr = this.children.values().toArray(IJWFPS_NO_CHILDREN);
                this.ijwfps$childArray = childrenArr;
                this.ijwfps$cachedChildrenMap = this.children;
                this.ijwfps$cachedChildCount = childrenArr.length;
            }
            for (int i = 0; i < childrenArr.length; i++) {
                childrenArr[i].render(poseStack, buffer, packedLight, packedOverlay, color);
            }
        }
        poseStack.popPose();
    }

    /**
     * @author IJWFPS
     * @reason Iterates cached Cube[] array without allocating ImmutableCollections$ListItr per ModelPart compile.
     */
    @Overwrite
    private void compile(
            PoseStack.Pose pose, VertexConsumer buffer, int lightCoords, int overlayCoords, int color) {
        int cubeCount = this.cubes.size();
        if (cubeCount == 0) {
            return;
        }
        ModelPart.Cube[] cubesArr = this.ijwfps$cubesArray;
        if (cubesArr == null || this.ijwfps$cachedCubeCount != cubeCount) {
            cubesArr = this.cubes.toArray(IJWFPS_NO_CUBES);
            this.ijwfps$cubesArray = cubesArr;
            this.ijwfps$cachedCubeCount = cubesArr.length;
        }
        for (int i = 0; i < cubesArr.length; i++) {
            cubesArr[i].compile(pose, buffer, lightCoords, overlayCoords, color);
        }
    }
}
