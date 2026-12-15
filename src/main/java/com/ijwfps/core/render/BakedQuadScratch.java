package com.ijwfps.core.render;

import org.joml.Vector3f;

/**
 * Reusable per-thread vector pair eliminating the 5 {@code Vector3f} heap allocations per quad inside
 * {@code VertexConsumer#putBakedQuad}.
 */
public final class BakedQuadScratch {
    public static final ThreadLocal<BakedQuadScratch> THREAD_LOCAL =
            ThreadLocal.withInitial(BakedQuadScratch::new);

    public final Vector3f normal = new Vector3f();
    public final Vector3f position = new Vector3f();

    private BakedQuadScratch() {}
}
