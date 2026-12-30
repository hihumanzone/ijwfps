package com.ijwfps.bridge.v5;

import com.ijwfps.IjwfpsConfig;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import org.jspecify.annotations.Nullable;

/**
 * Zero-allocation, reflection-free hot-path query for whether an Iris shader pack is currently
 * active. Returns {@code false} unconditionally when Iris is not installed, or delegates via a
 * {@code static final MethodHandle} to {@code net.irisshaders.iris.Iris.isPackInUseQuick()}.
 */
public final class IrisShaderStateBridge {
    private static final @Nullable MethodHandle IS_PACK_IN_USE = resolveHandle();

    private IrisShaderStateBridge() {}

    private static @Nullable MethodHandle resolveHandle() {
        if (!IjwfpsConfig.IRIS_LOADED) {
            return null;
        }
        try {
            Class<?> irisClass = Class.forName("net.irisshaders.iris.Iris");
            return MethodHandles.publicLookup()
                    .findStatic(irisClass, "isPackInUseQuick", MethodType.methodType(boolean.class));
        } catch (Throwable t) {
            IjwfpsConfig.LOGGER.warn(
                    "IJWFPS could not bind Iris.isPackInUseQuick(); assuming shaders active for safety", t);
            return MethodHandles.constant(boolean.class, Boolean.TRUE);
        }
    }

    public static boolean isShaderPackInUse() {
        MethodHandle mh = IS_PACK_IN_USE;
        if (mh == null) {
            return false;
        }
        try {
            return (boolean) mh.invokeExact();
        } catch (Throwable t) {
            return true;
        }
    }
}
