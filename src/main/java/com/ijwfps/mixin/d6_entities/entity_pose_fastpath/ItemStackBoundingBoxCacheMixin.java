package com.ijwfps.mixin.d6_entities.entity_pose_fastpath;

import com.ijwfps.engine.entity.ItemBoundingBoxCache;
import java.util.function.Supplier;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.resources.model.cuboid.ItemTransform;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.phys.AABB;
import org.joml.Matrix4fc;
import org.joml.Vector3fc;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Caches single-layer identity-transform {@link ItemStackRenderState#getModelBoundingBox()}
 * results by {@code (extents[], ItemTransform, leftHand)} identity ({@code V5-RFC-013}),
 * eliminating per-frame {@code Vector3f.mulPosition} + {@code PoseStack.Pose} + {@code AABB.Builder}
 * churn for dropped {@code ItemEntity} renders ({@code 3.66%} Tier-H Render CPU).
 */
@Mixin(ItemStackRenderState.class)
public abstract class ItemStackBoundingBoxCacheMixin {
    @Shadow
    ItemDisplayContext displayContext;

    @Shadow
    private int activeLayerCount;

    @Shadow
    private AABB cachedModelBoundingBox;

    @Shadow
    private ItemStackRenderState.LayerRenderState[] layers;

    @Inject(method = "getModelBoundingBox", at = @At("HEAD"), cancellable = true)
    private void ijwfps$lookupCachedItemBoundingBox(CallbackInfoReturnable<AABB> cir) {
        if (this.cachedModelBoundingBox != null || this.activeLayerCount != 1) {
            return;
        }
        ItemStackRenderState.LayerRenderState layer = this.layers[0];
        if (layer == null || (layer.localTransform.properties() & Matrix4fc.PROPERTY_IDENTITY) == 0) {
            return;
        }
        Supplier<Vector3fc[]> extSup = layer.extents;
        if (extSup == null || extSup == ItemStackRenderState.LayerRenderState.NO_EXTENTS_SUPPLIER) {
            return;
        }
        Vector3fc[] extents = extSup.get();
        ItemTransform transform = layer.itemTransform;
        if (extents == null || extents.length == 0 || transform == null) {
            return;
        }
        AABB hit = ItemBoundingBoxCache.get(extents, transform, this.displayContext.leftHand());
        if (hit != null) {
            this.cachedModelBoundingBox = hit;
            cir.setReturnValue(hit);
        }
    }

    @Inject(method = "getModelBoundingBox", at = @At("RETURN"))
    private void ijwfps$storeCachedItemBoundingBox(CallbackInfoReturnable<AABB> cir) {
        AABB computed = cir.getReturnValue();
        if (computed == null || this.activeLayerCount != 1) {
            return;
        }
        ItemStackRenderState.LayerRenderState layer = this.layers[0];
        if (layer == null || (layer.localTransform.properties() & Matrix4fc.PROPERTY_IDENTITY) == 0) {
            return;
        }
        Supplier<Vector3fc[]> extSup = layer.extents;
        if (extSup == null || extSup == ItemStackRenderState.LayerRenderState.NO_EXTENTS_SUPPLIER) {
            return;
        }
        Vector3fc[] extents = extSup.get();
        ItemTransform transform = layer.itemTransform;
        if (extents != null && extents.length > 0 && transform != null) {
            ItemBoundingBoxCache.put(extents, transform, this.displayContext.leftHand(), computed);
        }
    }
}
