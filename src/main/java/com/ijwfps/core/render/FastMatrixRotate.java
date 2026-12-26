package com.ijwfps.core.render;

import com.mojang.blaze3d.vertex.PoseStack;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import org.joml.Math;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;

/**
 * Single-pass ZYX Euler rotation for {@link PoseStack.Pose}, computing trigonometric functions once
 * per non-zero axis and applying the resulting rotation to both {@link Matrix4f} and {@link Matrix3f}
 * simultaneously with zero-angle 1-axis/2-axis fast paths.
 *
 * <p>Preserves exact JOML {@link Matrix4f#properties()} flags and falls back cleanly to standard
 * JOML axis/ZYX methods if direct {@link VarHandle} field access is unavailable.
 */
public final class FastMatrixRotate {
    private static final int PROP_PERSPECTIVE = Matrix4fc.PROPERTY_PERSPECTIVE;
    private static final int PROP_AFFINE = Matrix4fc.PROPERTY_AFFINE;
    private static final int PROP_IDENTITY = Matrix4fc.PROPERTY_IDENTITY;
    private static final int PROP_TRANSLATION = Matrix4fc.PROPERTY_TRANSLATION;
    private static final int PROP_ORTHONORMAL = Matrix4fc.PROPERTY_ORTHONORMAL;
    private static final int PROP_CLEAR_ON_ROT = ~(PROP_PERSPECTIVE | PROP_IDENTITY | PROP_TRANSLATION);
    private static final int PROP_PURE_ROTATION = PROP_AFFINE | PROP_ORTHONORMAL;

    private static final boolean DIRECT_MAT4;
    private static final VarHandle M00;
    private static final VarHandle M01;
    private static final VarHandle M02;
    private static final VarHandle M03;
    private static final VarHandle M10;
    private static final VarHandle M11;
    private static final VarHandle M12;
    private static final VarHandle M13;
    private static final VarHandle M20;
    private static final VarHandle M21;
    private static final VarHandle M22;
    private static final VarHandle M23;
    private static final VarHandle PROPS;

    static {
        boolean ok = false;
        VarHandle vh00 = null, vh01 = null, vh02 = null, vh03 = null;
        VarHandle vh10 = null, vh11 = null, vh12 = null, vh13 = null;
        VarHandle vh20 = null, vh21 = null, vh22 = null, vh23 = null;
        VarHandle vhProps = null;
        try {
            MethodHandles.Lookup lookup = MethodHandles.privateLookupIn(Matrix4f.class, MethodHandles.lookup());
            vh00 = lookup.findVarHandle(Matrix4f.class, "m00", float.class);
            vh01 = lookup.findVarHandle(Matrix4f.class, "m01", float.class);
            vh02 = lookup.findVarHandle(Matrix4f.class, "m02", float.class);
            vh03 = lookup.findVarHandle(Matrix4f.class, "m03", float.class);
            vh10 = lookup.findVarHandle(Matrix4f.class, "m10", float.class);
            vh11 = lookup.findVarHandle(Matrix4f.class, "m11", float.class);
            vh12 = lookup.findVarHandle(Matrix4f.class, "m12", float.class);
            vh13 = lookup.findVarHandle(Matrix4f.class, "m13", float.class);
            vh20 = lookup.findVarHandle(Matrix4f.class, "m20", float.class);
            vh21 = lookup.findVarHandle(Matrix4f.class, "m21", float.class);
            vh22 = lookup.findVarHandle(Matrix4f.class, "m22", float.class);
            vh23 = lookup.findVarHandle(Matrix4f.class, "m23", float.class);
            vhProps = lookup.findVarHandle(Matrix4f.class, "properties", int.class);
            ok = true;
        } catch (Throwable ignored) {
            ok = false;
        }
        DIRECT_MAT4 = ok;
        M00 = vh00;
        M01 = vh01;
        M02 = vh02;
        M03 = vh03;
        M10 = vh10;
        M11 = vh11;
        M12 = vh12;
        M13 = vh13;
        M20 = vh20;
        M21 = vh21;
        M22 = vh22;
        M23 = vh23;
        PROPS = vhProps;
    }

    private FastMatrixRotate() {}

    public static boolean isDirectMat4Available() {
        return DIRECT_MAT4;
    }

    public static void rotateZYX(PoseStack.Pose matrices, float angleZ, float angleY, float angleX) {
        rotateZYX(matrices.pose(), matrices.normal(), angleZ, angleY, angleX);
    }

    public static void rotateZYX(Matrix4f pose, Matrix3f normal, float angleZ, float angleY, float angleX) {
        if (angleZ == 0.0F && angleY == 0.0F && angleX == 0.0F) {
            return;
        }
        if (!DIRECT_MAT4) {
            rotateFallback(pose, normal, angleZ, angleY, angleX);
            return;
        }

        if (angleZ == 0.0F && angleY == 0.0F) {
            rotateXBoth(pose, normal, angleX);
            return;
        }
        if (angleZ == 0.0F && angleX == 0.0F) {
            rotateYBoth(pose, normal, angleY);
            return;
        }
        if (angleY == 0.0F && angleX == 0.0F) {
            rotateZBoth(pose, normal, angleZ);
            return;
        }

        float sinX, cosX;
        if (angleX == 0.0F) {
            sinX = 0.0F;
            cosX = 1.0F;
        } else {
            sinX = Math.sin(angleX);
            cosX = Math.cosFromSin(sinX, angleX);
        }

        float sinY, cosY;
        if (angleY == 0.0F) {
            sinY = 0.0F;
            cosY = 1.0F;
        } else {
            sinY = Math.sin(angleY);
            cosY = Math.cosFromSin(sinY, angleY);
        }

        float sinZ, cosZ;
        if (angleZ == 0.0F) {
            sinZ = 0.0F;
            cosZ = 1.0F;
        } else {
            sinZ = Math.sin(angleZ);
            cosZ = Math.cosFromSin(sinZ, angleZ);
        }

        float cosZSinY = cosZ * sinY;
        float sinZSinY = sinZ * sinY;

        // 3x3 rotation matrix R = Rz * Ry * Rx (column-major: rColRow)
        float r00 = cosZ * cosY;
        float r01 = sinZ * cosY;
        float r02 = -sinY;
        float r10 = -sinZ * cosX + cosZSinY * sinX;
        float r11 = cosZ * cosX + sinZSinY * sinX;
        float r12 = cosY * sinX;
        float r20 = sinZ * sinX + cosZSinY * cosX;
        float r21 = -cosZ * sinX + sinZSinY * cosX;
        float r22 = cosY * cosX;

        applyMat4(pose, r00, r01, r02, r10, r11, r12, r20, r21, r22);
        applyMat3(normal, r00, r01, r02, r10, r11, r12, r20, r21, r22);
    }

    private static void rotateXBoth(Matrix4f p, Matrix3f n, float angleX) {
        float sinX = Math.sin(angleX);
        float cosX = Math.cosFromSin(sinX, angleX);
        float negSinX = -sinX;

        int props = (int) PROPS.get(p);
        if ((props & (PROP_IDENTITY | PROP_TRANSLATION)) != 0) {
            M11.set(p, cosX);
            M12.set(p, sinX);
            M21.set(p, negSinX);
            M22.set(p, cosX);
            PROPS.set(p, PROP_PURE_ROTATION);
        } else if ((props & PROP_AFFINE) != 0) {
            float p10 = p.m10(), p11 = p.m11(), p12 = p.m12();
            float p20 = p.m20(), p21 = p.m21(), p22 = p.m22();
            M10.set(p, Math.fma(p10, cosX, p20 * sinX));
            M11.set(p, Math.fma(p11, cosX, p21 * sinX));
            M12.set(p, Math.fma(p12, cosX, p22 * sinX));
            M20.set(p, Math.fma(p10, negSinX, p20 * cosX));
            M21.set(p, Math.fma(p11, negSinX, p21 * cosX));
            M22.set(p, Math.fma(p12, negSinX, p22 * cosX));
            PROPS.set(p, props & PROP_CLEAR_ON_ROT);
        } else {
            rotateXGeneral(p, props, cosX, sinX, negSinX);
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

    private static void rotateXGeneral(Matrix4f p, int props, float cosX, float sinX, float negSinX) {
        float p10 = p.m10(), p11 = p.m11(), p12 = p.m12(), p13 = p.m13();
        float p20 = p.m20(), p21 = p.m21(), p22 = p.m22(), p23 = p.m23();
        M10.set(p, Math.fma(p10, cosX, p20 * sinX));
        M11.set(p, Math.fma(p11, cosX, p21 * sinX));
        M12.set(p, Math.fma(p12, cosX, p22 * sinX));
        M13.set(p, Math.fma(p13, cosX, p23 * sinX));
        M20.set(p, Math.fma(p10, negSinX, p20 * cosX));
        M21.set(p, Math.fma(p11, negSinX, p21 * cosX));
        M22.set(p, Math.fma(p12, negSinX, p22 * cosX));
        M23.set(p, Math.fma(p13, negSinX, p23 * cosX));
        PROPS.set(p, props & PROP_CLEAR_ON_ROT);
    }

    private static void rotateYBoth(Matrix4f p, Matrix3f n, float angleY) {
        float sinY = Math.sin(angleY);
        float cosY = Math.cosFromSin(sinY, angleY);
        float negSinY = -sinY;

        int props = (int) PROPS.get(p);
        if ((props & (PROP_IDENTITY | PROP_TRANSLATION)) != 0) {
            M00.set(p, cosY);
            M02.set(p, negSinY);
            M20.set(p, sinY);
            M22.set(p, cosY);
            PROPS.set(p, PROP_PURE_ROTATION);
        } else if ((props & PROP_AFFINE) != 0) {
            float p00 = p.m00(), p01 = p.m01(), p02 = p.m02();
            float p20 = p.m20(), p21 = p.m21(), p22 = p.m22();
            M00.set(p, Math.fma(p00, cosY, p20 * negSinY));
            M01.set(p, Math.fma(p01, cosY, p21 * negSinY));
            M02.set(p, Math.fma(p02, cosY, p22 * negSinY));
            M20.set(p, Math.fma(p00, sinY, p20 * cosY));
            M21.set(p, Math.fma(p01, sinY, p21 * cosY));
            M22.set(p, Math.fma(p02, sinY, p22 * cosY));
            PROPS.set(p, props & PROP_CLEAR_ON_ROT);
        } else {
            rotateYGeneral(p, props, cosY, sinY, negSinY);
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

    private static void rotateYGeneral(Matrix4f p, int props, float cosY, float sinY, float negSinY) {
        float p00 = p.m00(), p01 = p.m01(), p02 = p.m02(), p03 = p.m03();
        float p20 = p.m20(), p21 = p.m21(), p22 = p.m22(), p23 = p.m23();
        M00.set(p, Math.fma(p00, cosY, p20 * negSinY));
        M01.set(p, Math.fma(p01, cosY, p21 * negSinY));
        M02.set(p, Math.fma(p02, cosY, p22 * negSinY));
        M03.set(p, Math.fma(p03, cosY, p23 * negSinY));
        M20.set(p, Math.fma(p00, sinY, p20 * cosY));
        M21.set(p, Math.fma(p01, sinY, p21 * cosY));
        M22.set(p, Math.fma(p02, sinY, p22 * cosY));
        M23.set(p, Math.fma(p03, sinY, p23 * cosY));
        PROPS.set(p, props & PROP_CLEAR_ON_ROT);
    }

    private static void rotateZBoth(Matrix4f p, Matrix3f n, float angleZ) {
        float sinZ = Math.sin(angleZ);
        float cosZ = Math.cosFromSin(sinZ, angleZ);
        float negSinZ = -sinZ;

        int props = (int) PROPS.get(p);
        if ((props & (PROP_IDENTITY | PROP_TRANSLATION)) != 0) {
            M00.set(p, cosZ);
            M01.set(p, sinZ);
            M10.set(p, negSinZ);
            M11.set(p, cosZ);
            PROPS.set(p, PROP_PURE_ROTATION);
        } else if ((props & PROP_AFFINE) != 0) {
            float p00 = p.m00(), p01 = p.m01(), p02 = p.m02();
            float p10 = p.m10(), p11 = p.m11(), p12 = p.m12();
            M00.set(p, Math.fma(p00, cosZ, p10 * sinZ));
            M01.set(p, Math.fma(p01, cosZ, p11 * sinZ));
            M02.set(p, Math.fma(p02, cosZ, p12 * sinZ));
            M10.set(p, Math.fma(p00, negSinZ, p10 * cosZ));
            M11.set(p, Math.fma(p01, negSinZ, p11 * cosZ));
            M12.set(p, Math.fma(p02, negSinZ, p12 * cosZ));
            PROPS.set(p, props & PROP_CLEAR_ON_ROT);
        } else {
            rotateZGeneral(p, props, cosZ, sinZ, negSinZ);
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

    private static void rotateZGeneral(Matrix4f p, int props, float cosZ, float sinZ, float negSinZ) {
        float p00 = p.m00(), p01 = p.m01(), p02 = p.m02(), p03 = p.m03();
        float p10 = p.m10(), p11 = p.m11(), p12 = p.m12(), p13 = p.m13();
        M00.set(p, Math.fma(p00, cosZ, p10 * sinZ));
        M01.set(p, Math.fma(p01, cosZ, p11 * sinZ));
        M02.set(p, Math.fma(p02, cosZ, p12 * sinZ));
        M03.set(p, Math.fma(p03, cosZ, p13 * sinZ));
        M10.set(p, Math.fma(p00, negSinZ, p10 * cosZ));
        M11.set(p, Math.fma(p01, negSinZ, p11 * cosZ));
        M12.set(p, Math.fma(p02, negSinZ, p12 * cosZ));
        M13.set(p, Math.fma(p03, negSinZ, p13 * cosZ));
        PROPS.set(p, props & PROP_CLEAR_ON_ROT);
    }

    private static void applyMat4(
            Matrix4f p,
            float r00,
            float r01,
            float r02,
            float r10,
            float r11,
            float r12,
            float r20,
            float r21,
            float r22) {
        int props = (int) PROPS.get(p);
        if ((props & (PROP_IDENTITY | PROP_TRANSLATION)) != 0) {
            M00.set(p, r00);
            M01.set(p, r01);
            M02.set(p, r02);
            M10.set(p, r10);
            M11.set(p, r11);
            M12.set(p, r12);
            M20.set(p, r20);
            M21.set(p, r21);
            M22.set(p, r22);
            PROPS.set(p, PROP_PURE_ROTATION);
            return;
        }
        float p00 = p.m00(), p01 = p.m01(), p02 = p.m02();
        float p10 = p.m10(), p11 = p.m11(), p12 = p.m12();
        float p20 = p.m20(), p21 = p.m21(), p22 = p.m22();

        M00.set(p, Math.fma(p00, r00, Math.fma(p10, r01, p20 * r02)));
        M01.set(p, Math.fma(p01, r00, Math.fma(p11, r01, p21 * r02)));
        M02.set(p, Math.fma(p02, r00, Math.fma(p12, r01, p22 * r02)));
        M10.set(p, Math.fma(p00, r10, Math.fma(p10, r11, p20 * r12)));
        M11.set(p, Math.fma(p01, r10, Math.fma(p11, r11, p21 * r12)));
        M12.set(p, Math.fma(p02, r10, Math.fma(p12, r11, p22 * r12)));
        M20.set(p, Math.fma(p00, r20, Math.fma(p10, r21, p20 * r22)));
        M21.set(p, Math.fma(p01, r20, Math.fma(p11, r21, p21 * r22)));
        M22.set(p, Math.fma(p02, r20, Math.fma(p12, r21, p22 * r22)));

        if ((props & PROP_AFFINE) == 0) {
            applyMat4Row3(p, r00, r01, r02, r10, r11, r12, r20, r21, r22);
        }
        PROPS.set(p, props & PROP_CLEAR_ON_ROT);
    }

    private static void applyMat4Row3(
            Matrix4f p,
            float r00,
            float r01,
            float r02,
            float r10,
            float r11,
            float r12,
            float r20,
            float r21,
            float r22) {
        float p03 = p.m03(), p13 = p.m13(), p23 = p.m23();
        M03.set(p, Math.fma(p03, r00, Math.fma(p13, r01, p23 * r02)));
        M13.set(p, Math.fma(p03, r10, Math.fma(p13, r11, p23 * r12)));
        M23.set(p, Math.fma(p03, r20, Math.fma(p13, r21, p23 * r22)));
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

    private static void rotateFallback(Matrix4f pose, Matrix3f normal, float angleZ, float angleY, float angleX) {
        if (angleZ == 0.0F && angleY == 0.0F) {
            pose.rotateX(angleX);
            normal.rotateX(angleX);
        } else if (angleZ == 0.0F && angleX == 0.0F) {
            pose.rotateY(angleY);
            normal.rotateY(angleY);
        } else if (angleY == 0.0F && angleX == 0.0F) {
            pose.rotateZ(angleZ);
            normal.rotateZ(angleZ);
        } else {
            pose.rotateZYX(angleZ, angleY, angleX);
            normal.rotateZYX(angleZ, angleY, angleX);
        }
    }
}
