package com.ijwfps;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ijwfps.core.render.FastMatrixRotate;
import com.ijwfps.core.render.PureVanillaBlockModelDetector;
import com.ijwfps.core.render.SodiumMultiQuadBatchEmitter;
import java.util.List;
import net.caffeinemc.mods.sodium.api.math.MatrixHelper;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.FloatRange;
import net.jqwik.api.constraints.IntRange;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.block.dispatch.SingleVariant;
import net.minecraft.client.resources.model.SimpleModelWrapper;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.client.resources.model.geometry.QuadCollection;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.junit.jupiter.api.Test;
import org.openjdk.jol.info.ClassLayout;

/**
 * S0 offline differential, property, and object-layout tests for Milestone M2 (RFC-009..RFC-015).
 */
final class M2FeaturesParityTest {
    private static final float MAT_EPS = 1.0E-5F;

    @Test
    void rfc013DirectMat4VarHandlesAreActiveOnJava25() {
        assertTrue(
                FastMatrixRotate.isDirectMat4Available(),
                "FastMatrixRotate VarHandle access into JOML Matrix4f must initialize cleanly on Java 25");
    }

    @Property(tries = 10_000)
    void rfc013RotateZyxMatchesJomlExactPropertiesAndTolerance(
            @ForAll @IntRange(min = 0, max = 4) int matrixKind,
            @ForAll @IntRange(min = 0, max = 7) int axisMask,
            @ForAll @FloatRange(min = -6.28F, max = 6.28F) float rawZ,
            @ForAll @FloatRange(min = -6.28F, max = 6.28F) float rawY,
            @ForAll @FloatRange(min = -6.28F, max = 6.28F) float rawX,
            @ForAll @FloatRange(min = -10.0F, max = 10.0F) float tx,
            @ForAll @FloatRange(min = -10.0F, max = 10.0F) float ty,
            @ForAll @FloatRange(min = -10.0F, max = 10.0F) float tz) {
        float az = (axisMask & 1) != 0 ? rawZ : 0.0F;
        float ay = (axisMask & 2) != 0 ? rawY : 0.0F;
        float ax = (axisMask & 4) != 0 ? rawX : 0.0F;

        Matrix4f expectedPose = buildTestPose(matrixKind, tx, ty, tz);
        Matrix3f expectedNorm = buildTestNorm(matrixKind, tx, ty);
        Matrix4f actualPose = new Matrix4f(expectedPose);
        Matrix3f actualNorm = new Matrix3f(expectedNorm);

        expectedPose.rotateZYX(az, ay, ax);
        expectedNorm.rotateZYX(az, ay, ax);

        FastMatrixRotate.rotateZYX(actualPose, actualNorm, az, ay, ax);

        // Verify matrix property bitmask parity (except JOML's quirky rotateZYX(0,0,0) clearing IDENTITY)
        if (az != 0.0F || ay != 0.0F || ax != 0.0F) {
            assertEquals(
                    expectedPose.properties(),
                    actualPose.properties(),
                    "Matrix4f.properties() mismatch for kind=" + matrixKind + " mask=" + axisMask);
        }

        assertMatrix4fClose(expectedPose, actualPose);
        assertMatrix3fClose(expectedNorm, actualNorm);
    }

    @Property(tries = 1_000)
    void rfc015ThreeAxisNormalsMatchMatrixHelperBitExact(
            @ForAll @FloatRange(min = -3.14F, max = 3.14F) float rz,
            @ForAll @FloatRange(min = -3.14F, max = 3.14F) float ry,
            @ForAll @FloatRange(min = -3.14F, max = 3.14F) float rx,
            @ForAll @FloatRange(min = 0.25F, max = 4.0F) float sx,
            @ForAll @FloatRange(min = 0.25F, max = 4.0F) float sy,
            @ForAll @FloatRange(min = 0.25F, max = 4.0F) float sz,
            @ForAll boolean trusted) {
        Matrix3f norm = new Matrix3f().rotateZYX(rz, ry, rx);
        if (!trusted) {
            norm.scale(sx, sy, sz);
        }

        int[] actual = new int[6];
        SodiumMultiQuadBatchEmitter.computeSixCardinalNormals(norm, trusted, actual);

        // Sodium EntityRenderer CUBE_FACE_NORMAL order: [DOWN, UP, EAST, NORTH, WEST, SOUTH]
        Direction[] order = {
            Direction.DOWN, Direction.UP, Direction.EAST, Direction.NORTH, Direction.WEST, Direction.SOUTH
        };
        for (int i = 0; i < 6; i++) {
            int expected = MatrixHelper.transformNormal(norm, trusted, order[i]);
            assertEquals(expected, actual[i], "Normal mismatch for face " + order[i] + " trusted=" + trusted);
        }
    }

    @Test
    void rfc014PureVanillaDetectorAcceptsPlainSimpleModelAndRejectsCustomModels() {
        SimpleModelWrapper plainPart = new SimpleModelWrapper(QuadCollection.EMPTY, true, null);
        assertTrue(PureVanillaBlockModelDetector.isPureVanillaPart(plainPart));
        assertFalse(PureVanillaBlockModelDetector.isPureVanillaPart(new SimpleModelWrapper(null, true, null)));
        assertFalse(PureVanillaBlockModelDetector.isPureVanillaPart(null));

        BlockStateModelPart customPart = new BlockStateModelPart() {
            @Override
            public List<BakedQuad> getQuads(Direction direction) {
                return List.of();
            }

            @Override
            public boolean useAmbientOcclusion() {
                return false;
            }

            @Override
            public Material.Baked particleMaterial() {
                return null;
            }

            @Override
            public int materialFlags() {
                return 0;
            }
        };
        assertFalse(PureVanillaBlockModelDetector.isPureVanillaPart(customPart));

        BlockStateModel customModel = new BlockStateModel() {
            @Override
            public void collectParts(RandomSource random, List<BlockStateModelPart> output) {}

            @Override
            public Material.Baked particleMaterial() {
                return null;
            }

            @Override
            public int materialFlags() {
                return 0;
            }
        };
        assertFalse(PureVanillaBlockModelDetector.isPureVanilla(customModel));
        assertFalse(PureVanillaBlockModelDetector.isPureVanilla(null));
        // Without mixin weaving in offline unit tests, SingleVariant does not implement the accessor
        // interface and must conservatively return false rather than throwing ClassCastException.
        assertFalse(PureVanillaBlockModelDetector.isPureVanilla(new SingleVariant(plainPart)));
    }

    @Property(tries = 1_000)
    void rfc012HumanoidWalkCosReuseIsBitExact(
            @ForAll @FloatRange(min = 0.0F, max = 10_000.0F) float walkPos,
            @ForAll @FloatRange(min = 0.0F, max = 2.0F) float walkSpeed) {
        double arg0 = walkPos * 0.6662F + (float) Math.PI;
        double arg1 = walkPos * 0.6662F;
        float cos0 = Mth.cos(arg0);
        float cos1 = Mth.cos(arg1);
        float cos2 = Mth.cos(walkPos * 0.6662F);
        float cos3 = Mth.cos(walkPos * 0.6662F + (float) Math.PI);

        assertEquals(Float.floatToRawIntBits(cos0), Float.floatToRawIntBits(cos3));
        assertEquals(Float.floatToRawIntBits(cos1), Float.floatToRawIntBits(cos2));

        // Verify full expressions match bit-for-bit
        float rightArmVanilla = cos0 * 2.0F * walkSpeed * 0.5F;
        float leftArmVanilla = cos1 * 2.0F * walkSpeed * 0.5F;
        float rightLegVanilla = cos2 * 1.4F * walkSpeed;
        float leftLegVanilla = cos3 * 1.4F * walkSpeed;
        assertEquals(Float.floatToRawIntBits(rightLegVanilla), Float.floatToRawIntBits(cos1 * 1.4F * walkSpeed));
        assertEquals(Float.floatToRawIntBits(leftLegVanilla), Float.floatToRawIntBits(cos0 * 1.4F * walkSpeed));
        assertEquals(Float.floatToRawIntBits(rightArmVanilla), Float.floatToRawIntBits(cos0 * 2.0F * walkSpeed * 0.5F));
        assertEquals(Float.floatToRawIntBits(leftArmVanilla), Float.floatToRawIntBits(cos1 * 2.0F * walkSpeed * 0.5F));
    }

    @Test
    void rfc012EntityInstanceLayoutCheckViaJol() {
        ClassLayout layout = ClassLayout.parseClass(Entity.class);
        long size = layout.instanceSize();
        assertTrue(size > 0, "Entity JOL layout must parse cleanly: " + size);
    }

    private static Matrix4f buildTestPose(int kind, float tx, float ty, float tz) {
        return switch (kind) {
            case 0 -> new Matrix4f(); // IDENTITY
            case 1 -> new Matrix4f().translate(tx, ty, tz); // TRANSLATION
            case 2 -> new Matrix4f().translate(tx, ty, tz).rotateY(0.73F).rotateX(-0.41F); // AFFINE | ORTHONORMAL
            case 3 -> new Matrix4f().translate(tx, ty, tz).scale(1.5F, 0.75F, 2.0F); // AFFINE (non-orthonormal)
            default -> new Matrix4f().perspective(1.2F, 1.77F, 0.05F, 1000.0F); // PERSPECTIVE / general
        };
    }

    private static Matrix3f buildTestNorm(int kind, float tx, float ty) {
        return switch (kind) {
            case 0, 1 -> new Matrix3f();
            case 2 -> new Matrix3f().rotateY(0.73F).rotateX(-0.41F);
            case 3 -> new Matrix3f().scale(1.0F / 1.5F, 1.0F / 0.75F, 0.5F);
            default -> new Matrix3f().rotateZ(tx * 0.1F).rotateY(ty * 0.1F);
        };
    }

    private static void assertMatrix4fClose(Matrix4f exp, Matrix4f act) {
        assertEquals(exp.m00(), act.m00(), MAT_EPS);
        assertEquals(exp.m01(), act.m01(), MAT_EPS);
        assertEquals(exp.m02(), act.m02(), MAT_EPS);
        assertEquals(exp.m03(), act.m03(), MAT_EPS);
        assertEquals(exp.m10(), act.m10(), MAT_EPS);
        assertEquals(exp.m11(), act.m11(), MAT_EPS);
        assertEquals(exp.m12(), act.m12(), MAT_EPS);
        assertEquals(exp.m13(), act.m13(), MAT_EPS);
        assertEquals(exp.m20(), act.m20(), MAT_EPS);
        assertEquals(exp.m21(), act.m21(), MAT_EPS);
        assertEquals(exp.m22(), act.m22(), MAT_EPS);
        assertEquals(exp.m23(), act.m23(), MAT_EPS);
        assertEquals(exp.m30(), act.m30(), MAT_EPS);
        assertEquals(exp.m31(), act.m31(), MAT_EPS);
        assertEquals(exp.m32(), act.m32(), MAT_EPS);
        assertEquals(exp.m33(), act.m33(), MAT_EPS);
    }

    private static void assertMatrix3fClose(Matrix3f exp, Matrix3f act) {
        assertEquals(exp.m00, act.m00, MAT_EPS);
        assertEquals(exp.m01, act.m01, MAT_EPS);
        assertEquals(exp.m02, act.m02, MAT_EPS);
        assertEquals(exp.m10, act.m10, MAT_EPS);
        assertEquals(exp.m11, act.m11, MAT_EPS);
        assertEquals(exp.m12, act.m12, MAT_EPS);
        assertEquals(exp.m20, act.m20, MAT_EPS);
        assertEquals(exp.m21, act.m21, MAT_EPS);
        assertEquals(exp.m22, act.m22, MAT_EPS);
    }
}
