package com.ijwfps.mixin.d4_render.weather_column_cache;

import com.ijwfps.bridge.render.WeatherRenderStateFastAccess;
import java.util.List;
import net.minecraft.client.renderer.WeatherEffectRenderer;
import net.minecraft.client.renderer.state.level.WeatherRenderState;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Adds reusable primitive SoA weather column arrays onto {@link WeatherRenderState}, eliminating
 * {@code ColumnInstance} record allocations while staying 100% compatible with vanilla fallback.
 */
@Mixin(WeatherRenderState.class)
public abstract class WeatherRenderStateFastMixin implements WeatherRenderStateFastAccess {
    @Shadow
    @Final
    public List<WeatherEffectRenderer.ColumnInstance> rainColumns;

    @Shadow
    @Final
    public List<WeatherEffectRenderer.ColumnInstance> snowColumns;

    @Unique
    private boolean ijwfps$useFastColumns;

    @Unique
    private int ijwfps$fastRainCount;

    @Unique
    private int ijwfps$fastSnowCount;

    @Unique
    private int[] ijwfps$rainX = new int[0];

    @Unique
    private int[] ijwfps$rainZ = new int[0];

    @Unique
    private int[] ijwfps$rainBottomY = new int[0];

    @Unique
    private int[] ijwfps$rainTopY = new int[0];

    @Unique
    private float[] ijwfps$rainVOffset = new float[0];

    @Unique
    private int[] ijwfps$rainLight = new int[0];

    @Unique
    private int[] ijwfps$snowX = new int[0];

    @Unique
    private int[] ijwfps$snowZ = new int[0];

    @Unique
    private int[] ijwfps$snowBottomY = new int[0];

    @Unique
    private int[] ijwfps$snowTopY = new int[0];

    @Unique
    private float[] ijwfps$snowUOffset = new float[0];

    @Unique
    private float[] ijwfps$snowVOffset = new float[0];

    @Unique
    private int[] ijwfps$snowLight = new int[0];

    @Inject(method = "reset", at = @At("HEAD"))
    private void ijwfps$resetFastColumns(CallbackInfo ci) {
        this.ijwfps$useFastColumns = false;
        this.ijwfps$fastRainCount = 0;
        this.ijwfps$fastSnowCount = 0;
    }

    @Override
    public boolean ijwfps$useFastColumns() {
        return this.ijwfps$useFastColumns;
    }

    @Override
    public void ijwfps$setUseFastColumns(boolean useFast) {
        this.ijwfps$useFastColumns = useFast;
    }

    @Override
    public int ijwfps$fastRainCount() {
        return this.ijwfps$fastRainCount;
    }

    @Override
    public int ijwfps$fastSnowCount() {
        return this.ijwfps$fastSnowCount;
    }

    @Override
    public int ijwfps$effectiveRainCount() {
        return this.ijwfps$useFastColumns ? this.ijwfps$fastRainCount : this.rainColumns.size();
    }

    @Override
    public int ijwfps$effectiveSnowCount() {
        return this.ijwfps$useFastColumns ? this.ijwfps$fastSnowCount : this.snowColumns.size();
    }

    @Override
    public void ijwfps$beginFastColumns(int maxRain, int maxSnow) {
        this.ijwfps$fastRainCount = 0;
        this.ijwfps$fastSnowCount = 0;
        if (this.ijwfps$rainX.length < maxRain) {
            int cap = Math.max(maxRain, 64);
            this.ijwfps$rainX = new int[cap];
            this.ijwfps$rainZ = new int[cap];
            this.ijwfps$rainBottomY = new int[cap];
            this.ijwfps$rainTopY = new int[cap];
            this.ijwfps$rainVOffset = new float[cap];
            this.ijwfps$rainLight = new int[cap];
        }
        if (this.ijwfps$snowX.length < maxSnow) {
            int cap = Math.max(maxSnow, 64);
            this.ijwfps$snowX = new int[cap];
            this.ijwfps$snowZ = new int[cap];
            this.ijwfps$snowBottomY = new int[cap];
            this.ijwfps$snowTopY = new int[cap];
            this.ijwfps$snowUOffset = new float[cap];
            this.ijwfps$snowVOffset = new float[cap];
            this.ijwfps$snowLight = new int[cap];
        }
    }

    @Override
    public void ijwfps$addFastRain(int x, int z, int bottomY, int topY, float vOffset, int lightCoords) {
        int i = this.ijwfps$fastRainCount++;
        this.ijwfps$rainX[i] = x;
        this.ijwfps$rainZ[i] = z;
        this.ijwfps$rainBottomY[i] = bottomY;
        this.ijwfps$rainTopY[i] = topY;
        this.ijwfps$rainVOffset[i] = vOffset;
        this.ijwfps$rainLight[i] = lightCoords;
    }

    @Override
    public void ijwfps$addFastSnow(int x, int z, int bottomY, int topY, float uOffset, float vOffset, int lightCoords) {
        int i = this.ijwfps$fastSnowCount++;
        this.ijwfps$snowX[i] = x;
        this.ijwfps$snowZ[i] = z;
        this.ijwfps$snowBottomY[i] = bottomY;
        this.ijwfps$snowTopY[i] = topY;
        this.ijwfps$snowUOffset[i] = uOffset;
        this.ijwfps$snowVOffset[i] = vOffset;
        this.ijwfps$snowLight[i] = lightCoords;
    }

    @Override
    public int[] ijwfps$rainX() {
        return this.ijwfps$rainX;
    }

    @Override
    public int[] ijwfps$rainZ() {
        return this.ijwfps$rainZ;
    }

    @Override
    public int[] ijwfps$rainBottomY() {
        return this.ijwfps$rainBottomY;
    }

    @Override
    public int[] ijwfps$rainTopY() {
        return this.ijwfps$rainTopY;
    }

    @Override
    public float[] ijwfps$rainVOffset() {
        return this.ijwfps$rainVOffset;
    }

    @Override
    public int[] ijwfps$rainLight() {
        return this.ijwfps$rainLight;
    }

    @Override
    public int[] ijwfps$snowX() {
        return this.ijwfps$snowX;
    }

    @Override
    public int[] ijwfps$snowZ() {
        return this.ijwfps$snowZ;
    }

    @Override
    public int[] ijwfps$snowBottomY() {
        return this.ijwfps$snowBottomY;
    }

    @Override
    public int[] ijwfps$snowTopY() {
        return this.ijwfps$snowTopY;
    }

    @Override
    public float[] ijwfps$snowUOffset() {
        return this.ijwfps$snowUOffset;
    }

    @Override
    public float[] ijwfps$snowVOffset() {
        return this.ijwfps$snowVOffset;
    }

    @Override
    public int[] ijwfps$snowLight() {
        return this.ijwfps$snowLight;
    }
}
