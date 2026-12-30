package com.ijwfps.core.render;

import com.ijwfps.engine.entity.EntityFastPathConfig;
import com.mojang.blaze3d.vertex.PoseStack;
import org.joml.Math;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;

/**
 * Single-pass ZYX Euler rotation for {@link PoseStack.Pose}, computing trigonometric functions once
 * per non-zero axis and applying the resulting rotation to both {@link Matrix4f} and {@link Matrix3f}
 * simultaneously with zero-axis, 1-axis, and 2-axis ({@code angleZ == 0}) fast paths
 * ({@code RFC-013} + {@code V5-RFC-013}).
 *
 * <p>Uses direct {@link Matrix4f} setters + {@link Matrix4f#assume(int)} (eliminating {@code VarHandle}
 * bytecode bloat) and splits cold identity/non-affine branches so every hot method stays strictly
 * below HotSpot C2's {@code 325 B} {@code FreqInlineSize} limit.
 */
public final class FastMatrixRotate {
    private static final int PROP_PERSPECTIVE = Matrix4fc.PROPERTY_PERSPECTIVE;
    private static final int PROP_AFFINE = Matrix4fc.PROPERTY_AFFINE;
    private static final int PROP_IDENTITY = Matrix4fc.PROPERTY_IDENTITY;
    private static final int PROP_TRANSLATION = Matrix4fc.PROPERTY_TRANSLATION;
    private static final int PROP_ORTHONORMAL = Matrix4fc.PROPERTY_ORTHONORMAL;
    private static final int PROP_CLEAR_ON_ROT = ~(PROP_PERSPECTIVE | PROP_IDENTITY | PROP_TRANSLATION);
    private static final int PROP_PURE_ROTATION = PROP_AFFINE | PROP_ORTHONORMAL;

    private FastMatrixRotate() {}

    /** Always {@code true}: direct {@code Matrix4f} setters and {@code assume(int)} are standard public JOML API. */
    public static boolean isDirectMat4Available() {
        return true;
    }

    public static void rotateZYX(PoseStack.Pose matrices, float angleZ, float angleY, float angleX) {
        rotateZYX(matrices.pose(), matrices.normal(), angleZ, angleY, angleX);
    }

    /** Compact dispatch (&lt; 110 B) so HotSpot C2 inlines directly into {@code ModelPart.translateAndRotate}. */
    public static void rotateZYX(Matrix4f pose, Matrix3f normal, float angleZ, float angleY, float angleX) {
        if (angleZ == 0.0F) {
            if (angleY == 0.0F) {
                if (angleX != 0.0F) {
                    rotateXBoth(pose, normal, angleX);
                }
                return;
            }
            if (angleX == 0.0F) {
                rotateYBoth(pose, normal, angleY);
                return;
            }
            if (EntityFastPathConfig.isEnabled()) {
                rotateYXBoth(pose, normal, angleY, angleX);
                return;
            }
        } else if (angleY == 0.0F && angleX == 0.0F) {
            rotateZBoth(pose, normal, angleZ);
            return;
        }
        rotateGeneral3Axis(pose, normal, angleZ, angleY, angleX);
    }

    /** Dedicated 2-axis {@code Ry * Rx} path ({@code angleZ == 0} — every mob head &amp; yaw+pitch part). */
    private static void rotateYXBoth(Matrix4f p, Matrix3f n, float angleY, float angleX) {
        float sinX = Math.sin(angleX);
        float cosX = Math.cosFromSin(sinX, angleX);
        float sinY = Math.sin(angleY);
        float cosY = Math.cosFromSin(sinY, angleY);

        float r02 = -sinY;
        float r10 = sinY * sinX;
        float r12 = cosY * sinX;
        float r20 = sinY * cosX;
        float r21 = -sinX;
        float r22 = cosY * cosX;

        int props = p.properties();
        if ((props & PROP_AFFINE) != 0 && (props & (PROP_IDENTITY | PROP_TRANSLATION)) == 0) {
            applyMat4AffineZ0(p, props, cosY, r02, r10, cosX, r12, r20, r21, r22);
        } else {
            applyMat4Cold(p, props, cosY, 0.0F, r02, r10, cosX, r12, r20, r21, r22);
        }
        applyMat3Z0(n, cosY, r02, r10, cosX, r12, r20, r21, r22);
    }

    private static void rotateGeneral3Axis(Matrix4f pose, Matrix3f normal, float angleZ, float angleY, float angleX) {
        float sinX = angleX == 0.0F ? 0.0F : Math.sin(angleX);
        float cosX = angleX == 0.0F ? 1.0F : Math.cosFromSin(sinX, angleX);
        float sinY = angleY == 0.0F ? 0.0F : Math.sin(angleY);
        float cosY = angleY == 0.0F ? 1.0F : Math.cosFromSin(sinY, angleY);
        float sinZ = angleZ == 0.0F ? 0.0F : Math.sin(angleZ);
        float cosZ = angleZ == 0.0F ? 1.0F : Math.cosFromSin(sinZ, angleZ);

        float cosZSinY = cosZ * sinY;
        float sinZSinY = sinZ * sinY;

        float r00 = cosZ * cosY;
        float r01 = sinZ * cosY;
        float r02 = -sinY;
        float r10 = -sinZ * cosX + cosZSinY * sinX;
        float r11 = cosZ * cosX + sinZSinY * sinX;
        float r12 = cosY * sinX;
        float r20 = sinZ * sinX + cosZSinY * cosX;
        float r21 = -cosZ * sinX + sinZSinY * cosX;
        float r22 = cosY * cosX;

        int props = pose.properties();
        if ((props & PROP_AFFINE) != 0 && (props & (PROP_IDENTITY | PROP_TRANSLATION)) == 0) {
            applyMat4Affine(pose, props, r00, r01, r02, r10, r11, r12, r20, r21, r22);
        } else {
            applyMat4Cold(pose, props, r00, r01, r02, r10, r11, r12, r20, r21, r22);
        }
        applyMat3(normal, r00, r01, r02, r10, r11, r12, r20, r21, r22);
    }

    private static void rotateXBoth(Matrix4f p, Matrix3f n, float angleX) {
        float sinX = Math.sin(angleX);
        float cosX = Math.cosFromSin(sinX, angleX);
        float negSinX = -sinX;

        int props = p.properties();
        if ((props & PROP_AFFINE) != 0 && (props & (PROP_IDENTITY | PROP_TRANSLATION)) == 0) {
            float p10 = p.m10(), p11 = p.m11(), p12 = p.m12();
            float p20 = p.m20(), p21 = p.m21(), p22 = p.m22();
            p.m10(Math.fma(p10, cosX, p20 * sinX))
                    .m11(Math.fma(p11, cosX, p21 * sinX))
                    .m12(Math.fma(p12, cosX, p22 * sinX))
                    .m20(Math.fma(p10, negSinX, p20 * cosX))
                    .m21(Math.fma(p11, negSinX, p21 * cosX))
                    .m22(Math.fma(p12, negSinX, p22 * cosX))
                    .assume(props & PROP_CLEAR_ON_ROT);
        } else {
            rotateXCold(p, props, cosX, sinX, negSinX);
        }

        float n10 = n.m10, n11 = n.m11, n12 = n.m12;
        float n20 = n.m20, n21 = n.m21, n22 = n.m22;
        n.m10 = Math.fma(n10, cosX, n20 * sinX);
        n.m11 = Math.fma(n11, cosX, n21 * sinX);
        n.m12 = Math.fma(n12, cosX, n22 * sinX);
        n.m20 = Math.fma(n10, negSinX, n20 * cosX);
        n.m21 = Math.fma(n11, negSinX, n21 * cosX);
        n.m22 = Math.fma(n12, negSinX, n22 * cosX);
    }

    private static void rotateXCold(Matrix4f p, int props, float cosX, float sinX, float negSinX) {
        if ((props & (PROP_IDENTITY | PROP_TRANSLATION)) != 0) {
            p.m11(cosX).m12(sinX).m21(negSinX).m22(cosX).assume(PROP_PURE_ROTATION);
            return;
        }
        float p10 = p.m10(), p11 = p.m11(), p12 = p.m12(), p13 = p.m13();
        float p20 = p.m20(), p21 = p.m21(), p22 = p.m22(), p23 = p.m23();
        p.m10(Math.fma(p10, cosX, p20 * sinX))
                .m11(Math.fma(p11, cosX, p21 * sinX))
                .m12(Math.fma(p12, cosX, p22 * sinX))
                .m13(Math.fma(p13, cosX, p23 * sinX))
                .m20(Math.fma(p10, negSinX, p20 * cosX))
                .m21(Math.fma(p11, negSinX, p21 * cosX))
                .m22(Math.fma(p12, negSinX, p22 * cosX))
                .m23(Math.fma(p13, negSinX, p23 * cosX))
                .assume(props & PROP_CLEAR_ON_ROT);
    }

    private static void rotateYBoth(Matrix4f p, Matrix3f n, float angleY) {
        float sinY = Math.sin(angleY);
        float cosY = Math.cosFromSin(sinY, angleY);
        float negSinY = -sinY;

        int props = p.properties();
        if ((props & PROP_AFFINE) != 0 && (props & (PROP_IDENTITY | PROP_TRANSLATION)) == 0) {
            float p00 = p.m00(), p01 = p.m01(), p02 = p.m02();
            float p20 = p.m20(), p21 = p.m21(), p22 = p.m22();
            p.m00(Math.fma(p00, cosY, p20 * negSinY))
                    .m01(Math.fma(p01, cosY, p21 * negSinY))
                    .m02(Math.fma(p02, cosY, p22 * negSinY))
                    .m20(Math.fma(p00, sinY, p20 * cosY))
                    .m21(Math.fma(p01, sinY, p21 * cosY))
                    .m22(Math.fma(p02, sinY, p22 * cosY))
                    .assume(props & PROP_CLEAR_ON_ROT);
        } else {
            rotateYCold(p, props, cosY, sinY, negSinY);
        }

        float n00 = n.m00, n01 = n.m01, n02 = n.m02;
        float n20 = n.m20, n21 = n.m21, n22 = n.m22;
        n.m00 = Math.fma(n00, cosY, n20 * negSinY);
        n.m01 = Math.fma(n01, cosY, n21 * negSinY);
        n.m02 = Math.fma(n02, cosY, n22 * negSinY);
        n.m20 = Math.fma(n00, sinY, n20 * cosY);
        n.m21 = Math.fma(n01, sinY, n21 * cosY);
        n.m22 = Math.fma(n02, sinY, n22 * cosY);
    }

    private static void rotateYCold(Matrix4f p, int props, float cosY, float sinY, float negSinY) {
        if ((props & (PROP_IDENTITY | PROP_TRANSLATION)) != 0) {
            p.m00(cosY).m02(negSinY).m20(sinY).m22(cosY).assume(PROP_PURE_ROTATION);
            return;
        }
        float p00 = p.m00(), p01 = p.m01(), p02 = p.m02(), p03 = p.m03();
        float p20 = p.m20(), p21 = p.m21(), p22 = p.m22(), p23 = p.m23();
        p.m00(Math.fma(p00, cosY, p20 * negSinY))
                .m01(Math.fma(p01, cosY, p21 * negSinY))
                .m02(Math.fma(p02, cosY, p22 * negSinY))
                .m03(Math.fma(p03, cosY, p23 * negSinY))
                .m20(Math.fma(p00, sinY, p20 * cosY))
                .m21(Math.fma(p01, sinY, p21 * cosY))
                .m22(Math.fma(p02, sinY, p22 * cosY))
                .m23(Math.fma(p03, sinY, p23 * cosY))
                .assume(props & PROP_CLEAR_ON_ROT);
    }

    private static void rotateZBoth(Matrix4f p, Matrix3f n, float angleZ) {
        float sinZ = Math.sin(angleZ);
        float cosZ = Math.cosFromSin(sinZ, angleZ);
        float negSinZ = -sinZ;

        int props = p.properties();
        if ((props & PROP_AFFINE) != 0 && (props & (PROP_IDENTITY | PROP_TRANSLATION)) == 0) {
            float p00 = p.m00(), p01 = p.m01(), p02 = p.m02();
            float p10 = p.m10(), p11 = p.m11(), p12 = p.m12();
            p.m00(Math.fma(p00, cosZ, p10 * sinZ))
                    .m01(Math.fma(p01, cosZ, p11 * sinZ))
                    .m02(Math.fma(p02, cosZ, p12 * sinZ))
                    .m10(Math.fma(p00, negSinZ, p10 * cosZ))
                    .m11(Math.fma(p01, negSinZ, p11 * cosZ))
                    .m12(Math.fma(p02, negSinZ, p12 * cosZ))
                    .assume(props & PROP_CLEAR_ON_ROT);
        } else {
            rotateZCold(p, props, cosZ, sinZ, negSinZ);
        }

        float n00 = n.m00, n01 = n.m01, n02 = n.m02;
        float n10 = n.m10, n11 = n.m11, n12 = n.m12;
        n.m00 = Math.fma(n00, cosZ, n10 * sinZ);
        n.m01 = Math.fma(n01, cosZ, n11 * sinZ);
        n.m02 = Math.fma(n02, cosZ, n12 * sinZ);
        n.m10 = Math.fma(n00, negSinZ, n10 * cosZ);
        n.m11 = Math.fma(n01, negSinZ, n11 * cosZ);
        n.m12 = Math.fma(n02, negSinZ, n12 * cosZ);
    }

    private static void rotateZCold(Matrix4f p, int props, float cosZ, float sinZ, float negSinZ) {
        if ((props & (PROP_IDENTITY | PROP_TRANSLATION)) != 0) {
            p.m00(cosZ).m01(sinZ).m10(negSinZ).m11(cosZ).assume(PROP_PURE_ROTATION);
            return;
        }
        float p00 = p.m00(), p01 = p.m01(), p02 = p.m02(), p03 = p.m03();
        float p10 = p.m10(), p11 = p.m11(), p12 = p.m12(), p13 = p.m13();
        p.m00(Math.fma(p00, cosZ, p10 * sinZ))
                .m01(Math.fma(p01, cosZ, p11 * sinZ))
                .m02(Math.fma(p02, cosZ, p12 * sinZ))
                .m03(Math.fma(p03, cosZ, p13 * sinZ))
                .m10(Math.fma(p00, negSinZ, p10 * cosZ))
                .m11(Math.fma(p01, negSinZ, p11 * cosZ))
                .m12(Math.fma(p02, negSinZ, p12 * cosZ))
                .m13(Math.fma(p03, negSinZ, p13 * cosZ))
                .assume(props & PROP_CLEAR_ON_ROT);
    }

    private static void applyMat4AffineZ0(
            Matrix4f p,
            int props,
            float r00,
            float r02,
            float r10,
            float r11,
            float r12,
            float r20,
            float r21,
            float r22) {
        float p00 = p.m00(), p01 = p.m01(), p02 = p.m02();
        float p10 = p.m10(), p11 = p.m11(), p12 = p.m12();
        float p20 = p.m20(), p21 = p.m21(), p22 = p.m22();
        p.m00(Math.fma(p00, r00, p20 * r02))
                .m01(Math.fma(p01, r00, p21 * r02))
                .m02(Math.fma(p02, r00, p22 * r02))
                .m10(Math.fma(p00, r10, Math.fma(p10, r11, p20 * r12)))
                .m11(Math.fma(p01, r10, Math.fma(p11, r11, p21 * r12)))
                .m12(Math.fma(p02, r10, Math.fma(p12, r11, p22 * r12)))
                .m20(Math.fma(p00, r20, Math.fma(p10, r21, p20 * r22)))
                .m21(Math.fma(p01, r20, Math.fma(p11, r21, p21 * r22)))
                .m22(Math.fma(p02, r20, Math.fma(p12, r21, p22 * r22)))
                .assume(props & PROP_CLEAR_ON_ROT);
    }

    private static void applyMat3Z0(
            Matrix3f n, float r00, float r02, float r10, float r11, float r12, float r20, float r21, float r22) {
        float n00 = n.m00, n01 = n.m01, n02 = n.m02;
        float n10 = n.m10, n11 = n.m11, n12 = n.m12;
        float n20 = n.m20, n21 = n.m21, n22 = n.m22;
        n.m00 = Math.fma(n00, r00, n20 * r02);
        n.m01 = Math.fma(n01, r00, n21 * r02);
        n.m02 = Math.fma(n02, r00, n22 * r02);
        n.m10 = Math.fma(n00, r10, Math.fma(n10, r11, n20 * r12));
        n.m11 = Math.fma(n01, r10, Math.fma(n11, r11, n21 * r12));
        n.m12 = Math.fma(n02, r10, Math.fma(n12, r11, n22 * r12));
        n.m20 = Math.fma(n00, r20, Math.fma(n10, r21, n20 * r22));
        n.m21 = Math.fma(n01, r20, Math.fma(n11, r21, n21 * r22));
        n.m22 = Math.fma(n02, r20, Math.fma(n12, r21, n22 * r22));
    }

    private static void applyMat4Affine(
            Matrix4f p,
            int props,
            float r00,
            float r01,
            float r02,
            float r10,
            float r11,
            float r12,
            float r20,
            float r21,
            float r22) {
        float p00 = p.m00(), p01 = p.m01(), p02 = p.m02();
        float p10 = p.m10(), p11 = p.m11(), p12 = p.m12();
        float p20 = p.m20(), p21 = p.m21(), p22 = p.m22();
        p.m00(Math.fma(p00, r00, Math.fma(p10, r01, p20 * r02)))
                .m01(Math.fma(p01, r00, Math.fma(p11, r01, p21 * r02)))
                .m02(Math.fma(p02, r00, Math.fma(p12, r01, p22 * r02)))
                .m10(Math.fma(p00, r10, Math.fma(p10, r11, p20 * r12)))
                .m11(Math.fma(p01, r10, Math.fma(p11, r11, p21 * r12)))
                .m12(Math.fma(p02, r10, Math.fma(p12, r11, p22 * r12)))
                .m20(Math.fma(p00, r20, Math.fma(p10, r21, p20 * r22)))
                .m21(Math.fma(p01, r20, Math.fma(p11, r21, p21 * r22)))
                .m22(Math.fma(p02, r20, Math.fma(p12, r21, p22 * r22)))
                .assume(props & PROP_CLEAR_ON_ROT);
    }

    private static void applyMat4Cold(
            Matrix4f p,
            int props,
            float r00,
            float r01,
            float r02,
            float r10,
            float r11,
            float r12,
            float r20,
            float r21,
            float r22) {
        if ((props & (PROP_IDENTITY | PROP_TRANSLATION)) != 0) {
            p.m00(r00)
                    .m01(r01)
                    .m02(r02)
                    .m10(r10)
                    .m11(r11)
                    .m12(r12)
                    .m20(r20)
                    .m21(r21)
                    .m22(r22)
                    .assume(PROP_PURE_ROTATION);
            return;
        }
        float p03 = p.m03(), p13 = p.m13(), p23 = p.m23();
        applyMat4Affine(p, props, r00, r01, r02, r10, r11, r12, r20, r21, r22);
        p.m03(Math.fma(p03, r00, Math.fma(p13, r01, p23 * r02)))
                .m13(Math.fma(p03, r10, Math.fma(p13, r11, p23 * r12)))
                .m23(Math.fma(p03, r20, Math.fma(p13, r21, p23 * r22)))
                .assume(props & PROP_CLEAR_ON_ROT);
    }

    private static void applyMat3(
            Matrix3f n,
            float r00,
            float r01,
            float r02,
            float r10,
            float r11,
            float r12,
            float r20,
            float r21,
            float r22) {
        float n00 = n.m00, n01 = n.m01, n02 = n.m02;
        float n10 = n.m10, n11 = n.m11, n12 = n.m12;
        float n20 = n.m20, n21 = n.m21, n22 = n.m22;
        n.m00 = Math.fma(n00, r00, Math.fma(n10, r01, n20 * r02));
        n.m01 = Math.fma(n01, r00, Math.fma(n11, r01, n21 * r02));
        n.m02 = Math.fma(n02, r00, Math.fma(n12, r01, n22 * r02));
        n.m10 = Math.fma(n00, r10, Math.fma(n10, r11, n20 * r12));
        n.m11 = Math.fma(n01, r10, Math.fma(n11, r11, n21 * r12));
        n.m12 = Math.fma(n02, r10, Math.fma(n12, r11, n22 * r12));
        n.m20 = Math.fma(n00, r20, Math.fma(n10, r21, n20 * r22));
        n.m21 = Math.fma(n01, r20, Math.fma(n11, r21, n21 * r22));
        n.m22 = Math.fma(n02, r20, Math.fma(n12, r21, n22 * r22));
    }
}
