package com.ijwfps.jmh;

import com.ijwfps.core.render.FastMatrixRotate;
import com.ijwfps.core.render.SodiumMultiQuadBatchEmitter;
import java.util.SplittableRandom;
import java.util.concurrent.TimeUnit;
import net.caffeinemc.mods.sodium.api.math.MatrixHelper;
import net.minecraft.core.Direction;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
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
import org.openjdk.jmh.annotations.Warmup;

/**
 * S0 microbenchmarks for Milestone M2 hot inner loops (RFC-013 ZYX rotation and RFC-015 3-axis
 * cardinal normal transform).
 */
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.MICROSECONDS)
@Warmup(iterations = 2, time = 500, timeUnit = TimeUnit.MILLISECONDS)
@Measurement(iterations = 3, time = 500, timeUnit = TimeUnit.MILLISECONDS)
@Fork(1)
@State(Scope.Benchmark)
public class M2MicroBenchmarks {
    private static final int OPS = 1024;
    private static final Direction[] SODIUM_CUBE_ORDER = {
        Direction.DOWN, Direction.UP, Direction.EAST, Direction.NORTH, Direction.WEST, Direction.SOUTH
    };

    private float[] ax;
    private float[] ay;
    private float[] az;
    private Matrix4f basePose;
    private Matrix3f baseNorm;
    private Matrix4f pose;
    private Matrix3f norm;
    private Matrix3f[] normalPool;
    private int[] outNormals;

    @Setup(Level.Trial)
    public void setup() {
        SplittableRandom rng = new SplittableRandom(20261218L);
        this.ax = new float[OPS];
        this.ay = new float[OPS];
        this.az = new float[OPS];
        this.normalPool = new Matrix3f[OPS];
        // Realistic entity ModelPart distribution: 70% 1-axis, 20% 2-axis, 10% 3-axis
        for (int i = 0; i < OPS; i++) {
            int bucket = i % 10;
            if (bucket < 7) {
                this.ax[i] = (float) ((rng.nextDouble() - 0.5) * 2.0);
                this.ay[i] = 0.0F;
                this.az[i] = 0.0F;
            } else if (bucket < 9) {
                this.ax[i] = (float) ((rng.nextDouble() - 0.5) * 1.5);
                this.ay[i] = (float) ((rng.nextDouble() - 0.5) * 1.5);
                this.az[i] = 0.0F;
            } else {
                this.ax[i] = (float) ((rng.nextDouble() - 0.5) * 1.5);
                this.ay[i] = (float) ((rng.nextDouble() - 0.5) * 1.5);
                this.az[i] = (float) ((rng.nextDouble() - 0.5) * 0.8);
            }
            this.normalPool[i] = new Matrix3f()
                    .rotateZYX((float) (rng.nextDouble() * 6.28), (float) (rng.nextDouble() * 6.28), (float)
                            (rng.nextDouble() * 6.28));
        }
        this.basePose = new Matrix4f().translate(1.5F, 2.0F, -3.5F).rotateY(0.8F);
        this.baseNorm = new Matrix3f().rotateY(0.8F);
        this.pose = new Matrix4f();
        this.norm = new Matrix3f();
        this.outNormals = new int[6];
    }

    @Benchmark
    public float rfc013_baselineSodiumRotateZyx() {
        float acc = 0.0F;
        Matrix4f p = this.pose;
        Matrix3f n = this.norm;
        for (int i = 0; i < OPS; i++) {
            p.set(this.basePose);
            n.set(this.baseNorm);
            p.rotateZYX(this.az[i], this.ay[i], this.ax[i]);
            n.rotateZYX(this.az[i], this.ay[i], this.ax[i]);
            acc += p.m00() + n.m22;
        }
        return acc;
    }

    @Benchmark
    public float rfc013_ijwfpsFastMatrixRotateZyx() {
        float acc = 0.0F;
        Matrix4f p = this.pose;
        Matrix3f n = this.norm;
        for (int i = 0; i < OPS; i++) {
            p.set(this.basePose);
            n.set(this.baseNorm);
            FastMatrixRotate.rotateZYX(p, n, this.az[i], this.ay[i], this.ax[i]);
            acc += p.m00() + n.m22;
        }
        return acc;
    }

    @Benchmark
    public int rfc015_baselineSixCardinalNormals() {
        int acc = 0;
        int[] out = this.outNormals;
        for (int i = 0; i < OPS; i++) {
            Matrix3f m = this.normalPool[i];
            for (int f = 0; f < 6; f++) {
                out[f] = MatrixHelper.transformNormal(m, true, SODIUM_CUBE_ORDER[f]);
            }
            acc ^= out[0] ^ out[5];
        }
        return acc;
    }

    @Benchmark
    public int rfc015_ijwfpsThreeAxisCardinalNormals() {
        int acc = 0;
        int[] out = this.outNormals;
        for (int i = 0; i < OPS; i++) {
            SodiumMultiQuadBatchEmitter.computeSixCardinalNormals(this.normalPool[i], true, out);
            acc ^= out[0] ^ out[5];
        }
        return acc;
    }
}
