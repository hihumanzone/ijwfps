package com.ijwfps.mixin.d6_entities.entity_gpu_instancing;

import com.ijwfps.bridge.v5.IjwfpsInstancedPartAccess;
import java.util.Map;
import net.minecraft.client.model.geom.ModelPart;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

/**
 * Stores static {@code StaticPartMeshAtlas} slice coordinates and a cached flat child array on
 * {@link ModelPart} for {@code V5-RFC-015} ({@code render.entity_gpu_part_instancing}).
 */
@Mixin(ModelPart.class)
public abstract class ModelPartInstancedMeshMixin implements IjwfpsInstancedPartAccess {
    @Unique
    private static final ModelPart[] IJWFPS_EMPTY_CHILDREN = new ModelPart[0];

    @Shadow
    @Final
    private Map<String, ModelPart> children;

    @Unique
    private int ijwfps$instBaseVertex;

    @Unique
    private int ijwfps$instQuadCount;

    @Unique
    private int ijwfps$instAtlasEpoch;

    @Unique
    private @Nullable ModelPart[] ijwfps$instChildrenArray;

    @Unique
    private int ijwfps$instChildrenSize = -1;

    @Override
    public int ijwfps$getInstancedEpoch() {
        return this.ijwfps$instAtlasEpoch;
    }

    @Override
    public int ijwfps$getInstancedBaseVertex() {
        return this.ijwfps$instBaseVertex;
    }

    @Override
    public int ijwfps$getInstancedQuadCount() {
        return this.ijwfps$instQuadCount;
    }

    @Override
    public void ijwfps$setInstancedSlice(int baseVertex, int quadCount, int epoch) {
        this.ijwfps$instBaseVertex = baseVertex;
        this.ijwfps$instQuadCount = quadCount;
        this.ijwfps$instAtlasEpoch = epoch;
    }

    @Override
    public ModelPart[] ijwfps$getInstancedChildrenArray() {
        int size = this.children.size();
        ModelPart[] arr = this.ijwfps$instChildrenArray;
        if (arr == null || this.ijwfps$instChildrenSize != size) {
            arr = size == 0 ? IJWFPS_EMPTY_CHILDREN : this.children.values().toArray(IJWFPS_EMPTY_CHILDREN);
            this.ijwfps$instChildrenArray = arr;
            this.ijwfps$instChildrenSize = size;
        }
        return arr;
    }
}
