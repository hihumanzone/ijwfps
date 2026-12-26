package com.ijwfps.core.render;

import com.ijwfps.bridge.render.VanillaBlockModelAccess;
import java.util.List;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.block.dispatch.SingleVariant;
import net.minecraft.client.renderer.block.dispatch.WeightedVariants;
import net.minecraft.client.renderer.block.dispatch.multipart.MultiPartModel;
import net.minecraft.client.resources.model.SimpleModelWrapper;
import net.minecraft.client.resources.model.geometry.QuadCollection;
import net.minecraft.util.random.Weighted;

/**
 * Conservatively classifies whether a {@link BlockStateModel} graph consists exclusively of vanilla
 * {@link SingleVariant}, {@link WeightedVariants}, {@link MultiPartModel}, and
 * {@link SimpleModelWrapper} instances backed by plain {@link QuadCollection} (never FRAPI
 * {@code MeshQuadCollection} or modded custom {@code emitQuads} models).
 *
 * <p>Result is computed once per {@code BlockStateModelWrapper} instance and cached as a single
 * byte, eliminating per-frame {@code MutableMeshImpl} + {@code immutableCopy()} allocations on
 * vanilla item frames, block displays, minecarts, and falling blocks while preserving 100% parity
 * for all custom FRAPI models.
 */
public final class PureVanillaBlockModelDetector {
    private static final int MAX_DEPTH = 16;

    private PureVanillaBlockModelDetector() {}

    public static boolean isPureVanilla(BlockStateModel model) {
        return isPureVanilla(model, 0);
    }

    private static boolean isPureVanilla(BlockStateModel model, int depth) {
        if (model == null || depth > MAX_DEPTH) {
            return false;
        }
        Class<?> cls = model.getClass();
        if (cls == SingleVariant.class) {
            if (!(model instanceof VanillaBlockModelAccess.SingleVariantPartAccess access)) {
                return false;
            }
            return isPureVanillaPart(access.ijwfps$part());
        }
        if (cls == WeightedVariants.class) {
            if (!(model instanceof VanillaBlockModelAccess.WeightedVariantsListAccess access)) {
                return false;
            }
            List<Weighted<BlockStateModel>> entries =
                    access.ijwfps$weightedList().unwrap();
            for (int i = 0, n = entries.size(); i < n; i++) {
                if (!isPureVanilla(entries.get(i).value(), depth + 1)) {
                    return false;
                }
            }
            return true;
        }
        if (cls == MultiPartModel.class) {
            if (!(model instanceof VanillaBlockModelAccess.MultiPartModelAccess access)) {
                return false;
            }
            List<BlockStateModel> selected = access.ijwfps$selectedModels();
            if (selected == null) {
                return false;
            }
            for (int i = 0, n = selected.size(); i < n; i++) {
                if (!isPureVanilla(selected.get(i), depth + 1)) {
                    return false;
                }
            }
            return true;
        }
        // Any subclass or custom FRAPI BlockStateModel falls back conservatively to FRAPI setupMesh.
        return false;
    }

    public static boolean isPureVanillaPart(BlockStateModelPart part) {
        if (part == null || part.getClass() != SimpleModelWrapper.class) {
            return false;
        }
        QuadCollection quads = ((SimpleModelWrapper) part).quads();
        // Reject FRAPI MeshQuadCollection or any custom QuadCollection subclass!
        return quads != null && quads.getClass() == QuadCollection.class;
    }
}
