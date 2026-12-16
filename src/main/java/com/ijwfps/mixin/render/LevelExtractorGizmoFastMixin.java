package com.ijwfps.mixin.render;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.renderer.extract.LevelExtractor;
import net.minecraft.gizmos.SimpleGizmoCollector;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;

/**
 * Replaces per-frame {@code Stream.filter(...).toList()} allocation in
 * {@link LevelExtractor#filterGizmos} with a zero-allocation fast return when empty or unfiltered.
 */
@Mixin(LevelExtractor.class)
public abstract class LevelExtractorGizmoFastMixin {
    /**
     * @author IJWFPS
     * @reason Avoid Stream allocation every frame on LevelExtractor.extractGizmos().
     */
    @Overwrite
    private static List<SimpleGizmoCollector.GizmoInstance> filterGizmos(
            List<SimpleGizmoCollector.GizmoInstance> gizmos, boolean showEntityHitboxes) {
        if (showEntityHitboxes) {
            return gizmos;
        }
        int n = gizmos.size();
        if (n == 0) {
            return List.of();
        }
        List<SimpleGizmoCollector.GizmoInstance> filtered = null;
        for (int i = 0; i < n; i++) {
            SimpleGizmoCollector.GizmoInstance gizmo = gizmos.get(i);
            if (gizmo.isWithEntityHitboxes()) {
                if (filtered == null) {
                    filtered = new ArrayList<>(n - 1);
                    for (int j = 0; j < i; j++) {
                        filtered.add(gizmos.get(j));
                    }
                }
            } else if (filtered != null) {
                filtered.add(gizmo);
            }
        }
        return filtered != null ? filtered : gizmos;
    }
}
