package com.ijwfps.jmh;

import com.ijwfps.core.render.DirectVertexFormats;
import com.ijwfps.core.render.QuadParticleBatchEmitter;
import java.nio.ByteBuffer;
import java.util.concurrent.TimeUnit;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.lwjgl.system.MemoryUtil;
import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.BenchmarkMode;
import org.openjdk.jmh.annotations.Fork;
import org.openjdk.jmh.annotations.Level;
import org.openjdk.jmh.annotations.Measurement;
import org.openjdk.jmh.annotations.Mode;
import org.openjdk.jmh.annotations.OutputTimeUnit;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.Setup;
import org.openjdk.jmh.annotations.State;
import org.openjdk.jmh.annotations.TearDown;
import org.openjdk.jmh.annotations.Warmup;

/**
 * S0 microbenchmarks for Milestone M1 hot inner loops (RFC-006 particle batching).
 */
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.MICROSECONDS)
@Warmup(iterations = 2, time = 500, timeUnit = TimeUnit.MILLISECONDS)
@Measurement(iterations = 3, time = 500, timeUnit = TimeUnit.MILLISECONDS)
@Fork(1)
@State(Scope.Benchmark)
public class M1MicroBenchmarks {
    private static final int PARTICLE_COUNT = 2048;

    private float[] floats;
    private int[] ints;
    private ByteBuffer outBuf;
    private long outAddr;

    @Setup(Level.Trial)
    public void setup() {
        this.floats = new float[PARTICLE_COUNT * 12];
        this.ints = new int[PARTICLE_COUNT * 2];
        Quaternionf camRot = new Quaternionf().rotationYXZ(0.75F, -0.3F, 0.0F);
        for (int i = 0; i < PARTICLE_COUNT; i++) {
            int fi = i * 12;
            this.floats[fi] = (i & 31) - 16.0F;
            this.floats[fi + 1] = ((i >>> 5) & 31) - 8.0F;
            this.floats[fi + 2] = -((i >>> 10) * 4.0F + 4.0F);
            this.floats[fi + 3] = camRot.x;
            this.floats[fi + 4] = camRot.y;
            this.floats[fi + 5] = camRot.z;
            this.floats[fi + 6] = camRot.w;
            this.floats[fi + 7] = 0.25F;
            this.floats[fi + 8] = 0.0F;
            this.floats[fi + 9] = 0.125F;
            this.floats[fi + 10] = 0.0F;
            this.floats[fi + 11] = 0.125F;
            this.ints[i * 2] = 0xFFFFFFFF;
            this.ints[i * 2 + 1] = 0x00F000F0;
        }
        this.outBuf = MemoryUtil.memAlloc(PARTICLE_COUNT * DirectVertexFormats.QUAD_BYTES_28);
        this.outAddr = MemoryUtil.memAddress(this.outBuf);
    }

    @TearDown(Level.Trial)
    public void tearDown() {
        if (this.outBuf != null) {
            MemoryUtil.memFree(this.outBuf);
            this.outBuf = null;
        }
    }

    @Benchmark
    public long rfc006_sodiumStylePerParticleRotate() {
        long ptr = this.outAddr;
        Quaternionf q = new Quaternionf();
        Vector3f v = new Vector3f();
        float[] f = this.floats;
        int[] iv = this.ints;
        for (int i = 0; i < PARTICLE_COUNT; i++) {
            int fi = i * 12;
            int ii = i << 1;
            float x = f[fi];
            float y = f[fi + 1];
            float z = f[fi + 2];
            q.set(f[fi + 3], f[fi + 4], f[fi + 5], f[fi + 6]);
            float scale = f[fi + 7];
            float u0 = f[fi + 8];
            float u1 = f[fi + 9];
            float v0 = f[fi + 10];
            float v1 = f[fi + 11];
            int abgr = DirectVertexFormats.argbToAbgr(iv[ii]);
            int light = iv[ii + 1];

            v.set(1.0F, -1.0F, 0.0F).rotate(q).mul(scale).add(x, y, z);
            DirectVertexFormats.putParticleVertex(ptr, v.x, v.y, v.z, u1, v1, abgr, light);
            v.set(1.0F, 1.0F, 0.0F).rotate(q).mul(scale).add(x, y, z);
            DirectVertexFormats.putParticleVertex(ptr + 28L, v.x, v.y, v.z, u1, v0, abgr, light);
            v.set(-1.0F, 1.0F, 0.0F).rotate(q).mul(scale).add(x, y, z);
            DirectVertexFormats.putParticleVertex(ptr + 56L, v.x, v.y, v.z, u0, v0, abgr, light);
            v.set(-1.0F, -1.0F, 0.0F).rotate(q).mul(scale).add(x, y, z);
            DirectVertexFormats.putParticleVertex(ptr + 84L, v.x, v.y, v.z, u0, v1, abgr, light);
            ptr += 112L;
        }
        return ptr;
    }

    @Benchmark
    public long rfc006_ijwfpsBatchedBasisCache() {
        QuadParticleBatchEmitter.emitRawBatch(this.outAddr, this.floats, this.ints, PARTICLE_COUNT);
        return this.outAddr + (long) PARTICLE_COUNT * 112L;
    }
}
