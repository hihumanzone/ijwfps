package com.ijwfps.bridge.render;

/**
 * Primitive SoA weather column storage attached to {@code WeatherRenderState}, avoiding
 * per-frame {@code ColumnInstance} record allocations while keeping vanilla {@code rainColumns}
 * and {@code snowColumns} lists untouched for fallback paths.
 */
public interface WeatherRenderStateFastAccess {
    boolean ijwfps$useFastColumns();

    void ijwfps$setUseFastColumns(boolean useFast);

    int ijwfps$fastRainCount();

    int ijwfps$fastSnowCount();

    int ijwfps$effectiveRainCount();

    int ijwfps$effectiveSnowCount();

    void ijwfps$beginFastColumns(int maxRain, int maxSnow);

    void ijwfps$addFastRain(int x, int z, int bottomY, int topY, float vOffset, int lightCoords);

    void ijwfps$addFastSnow(int x, int z, int bottomY, int topY, float uOffset, float vOffset, int lightCoords);

    int[] ijwfps$rainX();

    int[] ijwfps$rainZ();

    int[] ijwfps$rainBottomY();

    int[] ijwfps$rainTopY();

    float[] ijwfps$rainVOffset();

    int[] ijwfps$rainLight();

    int[] ijwfps$snowX();

    int[] ijwfps$snowZ();

    int[] ijwfps$snowBottomY();

    int[] ijwfps$snowTopY();

    float[] ijwfps$snowUOffset();

    float[] ijwfps$snowVOffset();

    int[] ijwfps$snowLight();
}
