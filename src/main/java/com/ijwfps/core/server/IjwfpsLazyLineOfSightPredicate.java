package com.ijwfps.core.server;

import it.unimi.dsi.fastutil.objects.Object2ByteOpenHashMap;
import java.util.function.Predicate;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.sensing.Sensor;

/**
 * Lazy line-of-sight memoizer for {@link net.minecraft.world.entity.ai.memory.NearestVisibleLivingEntities}
 * (RFC-026).
 *
 * <p>Avoids allocating any hash map when 0 or 1 distinct targets are queried before the sensor
 * refreshes, and uses a single-probe {@link Object2ByteOpenHashMap} ({@code 0 = absent, 1 = false,
 * 2 = true}) with zero capturing lambda allocations when 2+ distinct targets are queried.
 */
public final class IjwfpsLazyLineOfSightPredicate implements Predicate<LivingEntity> {
    private static final byte VAL_FALSE = 1;
    private static final byte VAL_TRUE = 2;

    private final ServerLevel level;
    private final LivingEntity body;
    private final int expectedSize;

    private LivingEntity firstTarget;
    private boolean firstResult;
    private Object2ByteOpenHashMap<LivingEntity> cache;

    public IjwfpsLazyLineOfSightPredicate(ServerLevel level, LivingEntity body, int expectedSize) {
        this.level = level;
        this.body = body;
        this.expectedSize = expectedSize;
    }

    @Override
    public boolean test(LivingEntity target) {
        Object2ByteOpenHashMap<LivingEntity> map = this.cache;
        if (map != null) {
            byte cached = map.getByte(target);
            if (cached != 0) {
                return cached == VAL_TRUE;
            }
            boolean result = Sensor.isEntityTargetable(this.level, this.body, target);
            map.put(target, result ? VAL_TRUE : VAL_FALSE);
            return result;
        }
        LivingEntity first = this.firstTarget;
        if (first == null) {
            boolean result = Sensor.isEntityTargetable(this.level, this.body, target);
            this.firstTarget = target;
            this.firstResult = result;
            return result;
        }
        if (first == target || first.equals(target)) {
            return this.firstResult;
        }
        int initCap = Math.min(Math.max(this.expectedSize, 4), 16);
        map = new Object2ByteOpenHashMap<>(initCap);
        map.put(first, this.firstResult ? VAL_TRUE : VAL_FALSE);
        boolean result = Sensor.isEntityTargetable(this.level, this.body, target);
        map.put(target, result ? VAL_TRUE : VAL_FALSE);
        this.cache = map;
        this.firstTarget = null;
        return result;
    }
}
