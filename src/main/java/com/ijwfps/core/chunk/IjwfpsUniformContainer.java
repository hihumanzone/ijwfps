package com.ijwfps.core.chunk;

import java.util.Arrays;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Predicate;
import net.caffeinemc.mods.sodium.client.world.PalettedContainerROExtension;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.util.ZeroBitStorage;
import net.minecraft.world.level.chunk.Palette;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.chunk.PalettedContainerRO;
import net.minecraft.world.level.chunk.Strategy;
import org.jspecify.annotations.Nullable;

/**
 * Lightweight immutable snapshot for uniform {@link PalettedContainer} instances cloned for Sodium
 * chunk worker tasks, avoiding {@code ThreadingDetector}, {@code Semaphore}, {@code ReentrantLock},
 * and {@code ZeroBitStorage} allocations on sections with a single value.
 */
public final class IjwfpsUniformContainer<T>
        implements PalettedContainerRO<T>, PalettedContainerROExtension<T>, IjwfpsPalettedContainerAccess<T> {
    private final T value;
    private final Strategy<T> strategy;

    public IjwfpsUniformContainer(T value, Strategy<T> strategy) {
        this.value = Objects.requireNonNull(value, "Uniform container value must be non-null");
        this.strategy = Objects.requireNonNull(strategy, "Strategy must be non-null");
    }

    /**
     * Returns the uniform value if {@code container} is currently a single-value container, or
     * {@code fallbackIfNull} when {@code container == null}, or {@code null} when non-uniform.
     */
    @SuppressWarnings("unchecked")
    public static <T> @Nullable T tryGetUniformValue(@Nullable PalettedContainerRO<T> container, @Nullable T fallbackIfNull) {
        if (container == null) {
            return fallbackIfNull;
        }
        if (container instanceof IjwfpsPalettedContainerAccess<?> access) {
            return ((IjwfpsPalettedContainerAccess<T>) access).ijwfps$tryGetSingleValue();
        }
        return null;
    }

    @Override
    public T get(int x, int y, int z) {
        return this.value;
    }

    @Override
    public void getAll(Consumer<T> output) {
        int count = this.strategy.entryCount();
        for (int i = 0; i < count; i++) {
            output.accept(this.value);
        }
    }

    @Override
    public void write(FriendlyByteBuf buffer) {
        new PalettedContainer<>(this.value, this.strategy).write(buffer);
    }

    @Override
    public void count(PalettedContainer.CountConsumer<T> output) {
        output.accept(this.value, this.strategy.entryCount());
    }

    @Override
    public PalettedContainer<T> copy() {
        return new PalettedContainer<>(this.value, this.strategy);
    }

    @Override
    public PalettedContainer<T> recreate() {
        return new PalettedContainer<>(this.value, this.strategy);
    }

    @Override
    public PalettedContainer<T> recreate(T initialValue, int dataBits) {
        return new PalettedContainer<>(initialValue, this.strategy, dataBits);
    }

    @Override
    public PackedData<T> pack(Strategy<T> targetStrategy) {
        return new PalettedContainer<>(this.value, targetStrategy).pack(targetStrategy);
    }

    @Override
    public boolean maybeHas(Predicate<T> predicate) {
        return predicate.test(this.value);
    }

    @Override
    public void forEachInPalette(Consumer<T> output) {
        output.accept(this.value);
    }

    @Override
    public int getSerializedSize() {
        return new PalettedContainer<>(this.value, this.strategy).getSerializedSize();
    }

    @Override
    public int bitsPerEntry() {
        return 0;
    }

    @Override
    public void sodium$unpack(T[] values) {
        if (values.length != this.strategy.entryCount()) {
            throw new IllegalArgumentException("Array is wrong size");
        }
        Arrays.fill(values, this.value);
    }

    @Override
    public void sodium$unpack(T[] values, int minX, int minY, int minZ, int maxX, int maxY, int maxZ) {
        if (values.length != this.strategy.entryCount()) {
            throw new IllegalArgumentException("Array is wrong size");
        }
        ijwfps$unpackSubBox(values, minX, minY, minZ, maxX, maxY, maxZ);
    }

    @Override
    public PalettedContainerRO<T> sodium$copy() {
        return this;
    }

    @Override
    public T ijwfps$tryGetSingleValue() {
        return this.value;
    }

    @Override
    public Strategy<T> ijwfps$strategy() {
        return this.strategy;
    }

    @Override
    public void ijwfps$unpackSubBox(T[] values, int minX, int minY, int minZ, int maxX, int maxY, int maxZ) {
        Strategy<T> s = this.strategy;
        T v = this.value;
        int endX = maxX + 1;
        if (s.countPerAxis() == 16) {
            for (int y = minY; y <= maxY; y++) {
                int yBase = y << 8;
                for (int z = minZ; z <= maxZ; z++) {
                    int row = yBase | (z << 4);
                    Arrays.fill(values, row + minX, row + endX, v);
                }
            }
            return;
        }
        for (int y = minY; y <= maxY; y++) {
            for (int z = minZ; z <= maxZ; z++) {
                for (int x = minX; x <= maxX; x++) {
                    values[s.getIndex(x, y, z)] = v;
                }
            }
        }
    }

    /**
     * Checks whether a {@link net.minecraft.util.BitStorage} and {@link Palette} represent an
     * initialized uniform section without allocating.
     */
    public static <T> @Nullable T extractIfUniform(Object storage, Palette<T> palette) {
        if (storage instanceof ZeroBitStorage) {
            try {
                return palette.valueFor(0);
            } catch (IllegalStateException ignored) {
                return null;
            }
        }
        return null;
    }
}
