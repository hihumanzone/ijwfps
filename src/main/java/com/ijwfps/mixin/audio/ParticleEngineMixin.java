package com.ijwfps.mixin.audio;

import java.util.Iterator;
import java.util.Map;
import java.util.Queue;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.client.particle.ParticleGroup;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.TrackingEmitter;
import net.minecraft.core.particles.ParticleLimit;
import net.minecraft.util.profiling.Profiler;
import net.minecraft.util.profiling.ProfilerFiller;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;

/**
 * Removes temporary {@code ArrayList} allocation during tracking emitter expiration and lambda overhead
 * in {@code ParticleEngine.tick()}.
 */
@Mixin(ParticleEngine.class)
public abstract class ParticleEngineMixin {
    @Shadow
    @Final
    private Map<ParticleRenderType, ParticleGroup<?>> particles;

    @Shadow
    @Final
    private Queue<TrackingEmitter> trackingEmitters;

    @Shadow
    @Final
    private Queue<Particle> particlesToAdd;

    @Shadow
    protected abstract ParticleGroup<?> createParticleGroup(ParticleRenderType type);

    @Shadow
    protected abstract void updateCount(ParticleLimit limit, int delta);

    /**
     * @author IJWFPS
     * @reason Removes ArrayList + removeAll overhead on TrackingEmitters and computeIfAbsent lambda on particlesToAdd.
     */
    @Overwrite
    public void tick() {
        ProfilerFiller profiler = Profiler.get();
        for (Map.Entry<ParticleRenderType, ParticleGroup<?>> entry : this.particles.entrySet()) {
            profiler.push(entry.getKey().name());
            entry.getValue().tickParticles();
            profiler.pop();
        }
        if (!this.trackingEmitters.isEmpty()) {
            Iterator<TrackingEmitter> iter = this.trackingEmitters.iterator();
            while (iter.hasNext()) {
                TrackingEmitter emitter = iter.next();
                emitter.tick();
                if (!emitter.isAlive()) {
                    iter.remove();
                }
            }
        }
        if (!this.particlesToAdd.isEmpty()) {
            Particle particle;
            while ((particle = this.particlesToAdd.poll()) != null) {
                ParticleRenderType renderType = particle.getGroup();
                ParticleGroup<?> group = this.particles.get(renderType);
                if (group == null) {
                    group = this.createParticleGroup(renderType);
                    this.particles.put(renderType, group);
                }
                if (!group.add(particle)) {
                    var optLimit = particle.getParticleLimit();
                    if (optLimit.isPresent()) {
                        this.updateCount(optLimit.get(), -1);
                    }
                }
            }
        }
    }
}
