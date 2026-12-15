package com.ijwfps.core.noise;

/**
 * Thread-local scratch arrays reused across {@code PolymorphicUpscaler.doUpscale} calls.
 */
public final class UpscalerScratch {
    private static final ThreadLocal<UpscalerScratch> HOLDER = ThreadLocal.withInitial(UpscalerScratch::new);

    private float[] samples = new float[256];
    private float[] valuesX = new float[64];
    private float[] valuesZ = new float[64];

    private UpscalerScratch() {}

    public static UpscalerScratch get() {
        return HOLDER.get();
    }

    public float[] samples(int minLen) {
        if (samples.length < minLen) {
            samples = new float[minLen];
        }
        return samples;
    }

    public float[] valuesX(int minLen) {
        if (valuesX.length < minLen) {
            valuesX = new float[minLen];
        }
        return valuesX;
    }

    public float[] valuesZ(int minLen) {
        if (valuesZ.length < minLen) {
            valuesZ = new float[minLen];
        }
        return valuesZ;
    }
}
