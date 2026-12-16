package com.ijwfps.core.vulkan;

import java.util.HashMap;

/**
 * Small Render-thread-local LIFO cache of cleared {@link HashMap} instances for
 * {@code FrontendRenderPass.uniforms}, avoiding ~150+ MB per-pass HashMap table churn.
 */
public final class IjwfpsUniformMapPool {
    private static final int MAX_POOLED = 4;

    @SuppressWarnings("unchecked")
    private static final ThreadLocal<HashMap<String, Object>[]> POOL =
            ThreadLocal.withInitial(() -> (HashMap<String, Object>[]) new HashMap<?, ?>[MAX_POOLED]);
    private static final ThreadLocal<int[]> TOP = ThreadLocal.withInitial(() -> new int[1]);

    private IjwfpsUniformMapPool() {}

    public static HashMap<String, Object> acquire() {
        int[] topArr = TOP.get();
        int top = topArr[0];
        if (top > 0) {
            HashMap<String, Object>[] stack = POOL.get();
            HashMap<String, Object> map = stack[--top];
            stack[top] = null;
            topArr[0] = top;
            return map;
        }
        return new HashMap<>(16);
    }

    public static void release(HashMap<String, Object> map) {
        if (map == null) {
            return;
        }
        map.clear();
        int[] topArr = TOP.get();
        int top = topArr[0];
        if (top < MAX_POOLED) {
            POOL.get()[top++] = map;
            topArr[0] = top;
        }
    }
}
