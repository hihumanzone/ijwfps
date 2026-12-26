package com.ijwfps.mixin.d10_world.paletted_container;

import com.ijwfps.bridge.chunk.IjwfpsBitStorageRawAccess;
import com.ijwfps.bridge.chunk.IjwfpsPalettedContainerAccess;
import com.ijwfps.core.chunk.PalettedSubBoxUnpacker;
import java.util.Arrays;
import net.minecraft.util.BitStorage;
import net.minecraft.util.ZeroBitStorage;
import net.minecraft.world.level.chunk.Palette;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.chunk.Strategy;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Specializes {@link PalettedContainer#get(int, int, int)} with cached shift indexing ({@code bitsPerAxis})
 * and a fast single-value {@link ZeroBitStorage} check, plus uniform detection and sequential sub-box
 * unpacking without altering Lithium locking semantics.
 */
@Mixin(PalettedContainer.class)
public abstract class PalettedContainerFastMixin<T> implements IjwfpsPalettedContainerAccess<T> {
    @Shadow
    private volatile PalettedContainer.Data<T> data;

    @Shadow
    @Final
    private Strategy<T> strategy;

    @Unique
    private int ijwfps$bitsPerAxis;

    @Inject(method = "<init>*", at = @At("RETURN"))
    private void ijwfps$cacheBitsPerAxis(CallbackInfo ci) {
        this.ijwfps$bitsPerAxis = this.strategy.bitsPerAxis;
    }

    /**
     * @author IJWFPS
     * @reason Inline shift index computation and bypass virtual ZeroBitStorage dispatch on get(x, y, z).
     */
    @Overwrite
    public T get(int x, int y, int z) {
        int bpa = this.ijwfps$bitsPerAxis;
        int index = bpa == 4 ? ((y << 8) | (z << 4) | x) : (((y << bpa) | z) << bpa | x);
        PalettedContainer.Data<T> current = this.data;
        BitStorage storage = current.storage();
        if (storage instanceof ZeroBitStorage) {
            return current.palette().valueFor(0);
        }
        return current.palette().valueFor(storage.get(index));
    }

    /**
     * @author IJWFPS
     * @reason Fast ZeroBitStorage check before BitStorage.get(index).
     */
    @Overwrite
    protected T get(int index) {
        PalettedContainer.Data<T> current = this.data;
        BitStorage storage = current.storage();
        if (storage instanceof ZeroBitStorage) {
            return current.palette().valueFor(0);
        }
        return current.palette().valueFor(storage.get(index));
    }

    @Override
    public @Nullable T ijwfps$tryGetSingleValue() {
        PalettedContainer.Data<T> current = this.data;
        if (current != null && current.storage() instanceof ZeroBitStorage) {
            try {
                return current.palette().valueFor(0);
            } catch (IllegalStateException ignored) {
                return null;
            }
        }
        return null;
    }

    @Override
    public Strategy<T> ijwfps$strategy() {
        return this.strategy;
    }

    @Override
    public void ijwfps$unpackSubBox(T[] values, int minX, int minY, int minZ, int maxX, int maxY, int maxZ) {
        Strategy<T> s = this.strategy;
        if (values.length != s.entryCount()) {
            throw new IllegalArgumentException("Array is wrong size");
        }
        PalettedContainer.Data<T> current = this.data;
        if (current == null) {
            throw new IllegalStateException("PalettedContainer must have data");
        }
        BitStorage storage = current.storage();
        Palette<T> palette = current.palette();

        if (storage instanceof ZeroBitStorage) {
            T val = palette.valueFor(0);
            int endX = maxX + 1;
            if (s.countPerAxis() == 16) {
                for (int y = minY; y <= maxY; y++) {
                    int yBase = y << 8;
                    for (int z = minZ; z <= maxZ; z++) {
                        int row = yBase | (z << 4);
                        Arrays.fill(values, row + minX, row + endX, val);
                    }
                }
                return;
            }
            for (int y = minY; y <= maxY; y++) {
                for (int z = minZ; z <= maxZ; z++) {
                    for (int x = minX; x <= maxX; x++) {
                        values[s.getIndex(x, y, z)] = val;
                    }
                }
            }
            return;
        }

        if (s.countPerAxis() == 16) {
            if (storage instanceof IjwfpsBitStorageRawAccess rawAccess) {
                PalettedSubBoxUnpacker.unpackSubBox16(rawAccess, palette, values, minX, minY, minZ, maxX, maxY, maxZ);
                return;
            }
            for (int y = minY; y <= maxY; y++) {
                int yBase = y << 8;
                for (int z = minZ; z <= maxZ; z++) {
                    int row = yBase | (z << 4);
                    for (int x = minX; x <= maxX; x++) {
                        int idx = row | x;
                        values[idx] = palette.valueFor(storage.get(idx));
                    }
                }
            }
            return;
        }

        for (int y = minY; y <= maxY; y++) {
            for (int z = minZ; z <= maxZ; z++) {
                for (int x = minX; x <= maxX; x++) {
                    int idx = s.getIndex(x, y, z);
                    values[idx] = palette.valueFor(storage.get(idx));
                }
            }
        }
    }
}
