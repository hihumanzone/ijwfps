package com.ijwfps.core.render;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.Arrays;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.entity.state.ArmorStandRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;

/**
 * Bounded G1GC-friendly frame arena for Render-thread transient math ({@code PoseStack.Pose},
 * {@code Matrix4f}), pooled {@code IjwfpsMutableGlyph} instances, and high-churn
 * {@code ArmorStandRenderState} objects ({@code V3-B3}, {@code V3-B6}).
 *
 * <p>Strictly scoped to the active {@code Minecraft.renderFrame} on the Render thread: any off-thread
 * or overflowing call falls back cleanly to standard fresh object allocation, and object references
 * held in pooled glyphs / render states are cleared immediately at frame end.
 */
public final class IjwfpsRenderFrameArena {
    public static final int MAX_POOLED_POSES = 4096;
    public static final int MAX_POOLED_MAT4 = 4096;
    public static final int MAX_POOLED_GLYPHS = 8192;
    public static final int MAX_POOLED_ARMOR_STANDS = 1024;
    private static final int SHRINK_LOW_WATERMARK_FRAMES = 300;
    private static final int FULL_BRIGHT_LIGHT = 15728880;

    private static volatile Thread renderThread;
    private static boolean inFrame;

    private static PoseStack.Pose[] poseSlab = new PoseStack.Pose[128];
    private static int poseCount = 0;
    private static int poseCursor = 0;
    private static int lowPoseFrames = 0;

    private static Matrix4f[] mat4Slab = new Matrix4f[128];
    private static int mat4Count = 0;
    private static int mat4Cursor = 0;
    private static int lowMat4Frames = 0;

    private static IjwfpsMutableGlyph[] glyphSlab = new IjwfpsMutableGlyph[256];
    private static int glyphCount = 0;
    private static int glyphCursor = 0;
    private static int lowGlyphFrames = 0;

    private static ArmorStandRenderState[] armorStandSlab = new ArmorStandRenderState[64];
    private static int armorStandCount = 0;
    private static int armorStandCursor = 0;
    private static int lowArmorStandFrames = 0;

    private IjwfpsRenderFrameArena() {}

    public static void beginFrame() {
        renderThread = Thread.currentThread();
        inFrame = true;
        poseCursor = 0;
        mat4Cursor = 0;
        glyphCursor = 0;
        armorStandCursor = 0;
    }

    public static void endFrame() {
        if (Thread.currentThread() != renderThread) {
            return;
        }
        inFrame = false;

        int usedGlyphs = glyphCursor;
        for (int i = 0; i < usedGlyphs; i++) {
            glyphSlab[i].clearRefs();
        }

        int usedStands = armorStandCursor;
        for (int i = 0; i < usedStands; i++) {
            resetArmorStandState(armorStandSlab[i]);
        }

        if (poseSlab.length > 128 && poseCursor < (poseSlab.length >>> 2)) {
            if (++lowPoseFrames >= SHRINK_LOW_WATERMARK_FRAMES) {
                int target = Math.max(128, Integer.highestOneBit(Math.max(128, poseCursor)) << 2);
                if (target < poseSlab.length) {
                    poseSlab = Arrays.copyOf(poseSlab, target);
                    poseCount = Math.min(poseCount, target);
                }
                lowPoseFrames = 0;
            }
        } else {
            lowPoseFrames = 0;
        }

        if (mat4Slab.length > 128 && mat4Cursor < (mat4Slab.length >>> 2)) {
            if (++lowMat4Frames >= SHRINK_LOW_WATERMARK_FRAMES) {
                int target = Math.max(128, Integer.highestOneBit(Math.max(128, mat4Cursor)) << 2);
                if (target < mat4Slab.length) {
                    mat4Slab = Arrays.copyOf(mat4Slab, target);
                    mat4Count = Math.min(mat4Count, target);
                }
                lowMat4Frames = 0;
            }
        } else {
            lowMat4Frames = 0;
        }

        if (glyphSlab.length > 256 && usedGlyphs < (glyphSlab.length >>> 2)) {
            if (++lowGlyphFrames >= SHRINK_LOW_WATERMARK_FRAMES) {
                int target = Math.max(256, Integer.highestOneBit(Math.max(256, usedGlyphs)) << 2);
                if (target < glyphSlab.length) {
                    glyphSlab = Arrays.copyOf(glyphSlab, target);
                    glyphCount = Math.min(glyphCount, target);
                }
                lowGlyphFrames = 0;
            }
        } else {
            lowGlyphFrames = 0;
        }

        if (armorStandSlab.length > 64 && usedStands < (armorStandSlab.length >>> 2)) {
            if (++lowArmorStandFrames >= SHRINK_LOW_WATERMARK_FRAMES) {
                int target = Math.max(64, Integer.highestOneBit(Math.max(64, usedStands)) << 2);
                if (target < armorStandSlab.length) {
                    armorStandSlab = Arrays.copyOf(armorStandSlab, target);
                    armorStandCount = Math.min(armorStandCount, target);
                }
                lowArmorStandFrames = 0;
            }
        } else {
            lowArmorStandFrames = 0;
        }

        poseCursor = 0;
        mat4Cursor = 0;
        glyphCursor = 0;
        armorStandCursor = 0;
    }

    public static boolean isInFrame() {
        return inFrame && Thread.currentThread() == renderThread;
    }

    public static PoseStack.Pose copyPosePooled(PoseStack.Pose src) {
        if (!inFrame || Thread.currentThread() != renderThread || poseCursor >= MAX_POOLED_POSES) {
            return src.copy();
        }
        int idx = poseCursor++;
        if (idx >= poseSlab.length) {
            int nextCap = Math.min(MAX_POOLED_POSES, poseSlab.length << 1);
            poseSlab = Arrays.copyOf(poseSlab, nextCap);
        }
        PoseStack.Pose slot = poseSlab[idx];
        if (slot == null) {
            slot = new PoseStack().last();
            poseSlab[idx] = slot;
            if (idx >= poseCount) {
                poseCount = idx + 1;
            }
        }
        slot.set(src);
        return slot;
    }

    public static Matrix4f copyMatrix4fPooled(Matrix4fc src) {
        if (!inFrame || Thread.currentThread() != renderThread || mat4Cursor >= MAX_POOLED_MAT4) {
            return new Matrix4f(src);
        }
        int idx = mat4Cursor++;
        if (idx >= mat4Slab.length) {
            int nextCap = Math.min(MAX_POOLED_MAT4, mat4Slab.length << 1);
            mat4Slab = Arrays.copyOf(mat4Slab, nextCap);
        }
        Matrix4f slot = mat4Slab[idx];
        if (slot == null) {
            slot = new Matrix4f(src);
            mat4Slab[idx] = slot;
            if (idx >= mat4Count) {
                mat4Count = idx + 1;
            }
        } else {
            slot.set(src);
        }
        return slot;
    }

    public static IjwfpsMutableGlyph acquireGlyphOrNull() {
        if (!inFrame || Thread.currentThread() != renderThread || glyphCursor >= MAX_POOLED_GLYPHS) {
            return null;
        }
        int idx = glyphCursor++;
        if (idx >= glyphSlab.length) {
            int nextCap = Math.min(MAX_POOLED_GLYPHS, glyphSlab.length << 1);
            glyphSlab = Arrays.copyOf(glyphSlab, nextCap);
        }
        IjwfpsMutableGlyph slot = glyphSlab[idx];
        if (slot == null) {
            slot = new IjwfpsMutableGlyph();
            glyphSlab[idx] = slot;
            if (idx >= glyphCount) {
                glyphCount = idx + 1;
            }
        }
        return slot;
    }

    public static ArmorStandRenderState acquireArmorStandState() {
        if (!inFrame || Thread.currentThread() != renderThread || armorStandCursor >= MAX_POOLED_ARMOR_STANDS) {
            return new ArmorStandRenderState();
        }
        int idx = armorStandCursor++;
        if (idx >= armorStandSlab.length) {
            int nextCap = Math.min(MAX_POOLED_ARMOR_STANDS, armorStandSlab.length << 1);
            armorStandSlab = Arrays.copyOf(armorStandSlab, nextCap);
        }
        ArmorStandRenderState slot = armorStandSlab[idx];
        if (slot == null) {
            slot = new ArmorStandRenderState();
            armorStandSlab[idx] = slot;
            if (idx >= armorStandCount) {
                armorStandCount = idx + 1;
            }
        }
        return slot;
    }

    /**
     * Restores every field across the {@code EntityRenderState -> LivingEntityRenderState ->
     * ArmedEntityRenderState -> HumanoidRenderState -> ArmorStandRenderState} hierarchy to its exact
     * constructor default values.
     */
    public static void resetArmorStandState(ArmorStandRenderState s) {
        s.entityType = null;
        s.x = 0.0;
        s.y = 0.0;
        s.z = 0.0;
        s.ageInTicks = 0.0F;
        s.boundingBoxWidth = 0.0F;
        s.boundingBoxHeight = 0.0F;
        s.eyeHeight = 0.0F;
        s.distanceToCameraSq = 0.0;
        s.isInvisible = false;
        s.isDiscrete = false;
        s.displayFireAnimation = false;
        s.lightCoords = FULL_BRIGHT_LIGHT;
        s.outlineColor = 0;
        s.passengerOffset = null;
        s.nameTag = null;
        s.scoreText = null;
        s.nameTagAttachment = null;
        s.leashStates = null;
        s.shadowRadius = 0.0F;
        s.shadowPieces.clear();

        LivingEntityRenderState living = s;
        living.bodyRot = 0.0F;
        living.yRot = 0.0F;
        living.xRot = 0.0F;
        living.deathTime = 0.0F;
        living.walkAnimationPos = 0.0F;
        living.walkAnimationSpeed = 0.0F;
        living.scale = 1.0F;
        living.ageScale = 1.0F;
        living.ticksSinceKineticHitFeedback = 0.0F;
        living.isUpsideDown = false;
        living.isFullyFrozen = false;
        living.isBaby = false;
        living.isInWater = false;
        living.isAutoSpinAttack = false;
        living.hasRedOverlay = false;
        living.isInvisibleToPlayer = false;
        living.bedOrientation = null;
        living.pose = Pose.STANDING;
        living.headItem.clear();
        living.wornHeadAnimationPos = 0.0F;
        living.wornHeadType = null;
        living.wornHeadProfile = null;

        net.minecraft.client.renderer.entity.state.ArmedEntityRenderState armed = s;
        armed.mainArm = HumanoidArm.RIGHT;
        armed.rightArmPose = HumanoidModel.ArmPose.EMPTY;
        armed.rightHandItemState.clear();
        armed.rightHandItemStack = ItemStack.EMPTY;
        armed.leftArmPose = HumanoidModel.ArmPose.EMPTY;
        armed.leftHandItemState.clear();
        armed.leftHandItemStack = ItemStack.EMPTY;
        armed.currentSwing = null;
        armed.swingAnimation = 0.0F;

        s.swimAmount = 0.0F;
        s.speedValue = 1.0F;
        s.maxCrossbowChargeDuration = 0.0F;
        s.ticksUsingItem = 0.0F;
        s.useItemHand = InteractionHand.MAIN_HAND;
        s.isCrouching = false;
        s.isFallFlying = false;
        s.isVisuallySwimming = false;
        s.isPassenger = false;
        s.isUsingItem = false;
        s.elytraRotX = 0.0F;
        s.elytraRotY = 0.0F;
        s.elytraRotZ = 0.0F;
        s.headEquipment = ItemStack.EMPTY;
        s.chestEquipment = ItemStack.EMPTY;
        s.legsEquipment = ItemStack.EMPTY;
        s.feetEquipment = ItemStack.EMPTY;

        s.yRot = 0.0F;
        s.wiggle = 0.0F;
        s.isMarker = false;
        s.isSmall = false;
        s.showArms = false;
        s.showBasePlate = true;
        s.headPose = ArmorStand.DEFAULT_HEAD_POSE;
        s.bodyPose = ArmorStand.DEFAULT_BODY_POSE;
        s.leftArmPose = ArmorStand.DEFAULT_LEFT_ARM_POSE;
        s.rightArmPose = ArmorStand.DEFAULT_RIGHT_ARM_POSE;
        s.leftLegPose = ArmorStand.DEFAULT_LEFT_LEG_POSE;
        s.rightLegPose = ArmorStand.DEFAULT_RIGHT_LEG_POSE;
    }

    public static void clearForTest() {
        inFrame = false;
        poseSlab = new PoseStack.Pose[128];
        poseCount = 0;
        poseCursor = 0;
        mat4Slab = new Matrix4f[128];
        mat4Count = 0;
        mat4Cursor = 0;
        glyphSlab = new IjwfpsMutableGlyph[256];
        glyphCount = 0;
        glyphCursor = 0;
        armorStandSlab = new ArmorStandRenderState[64];
        armorStandCount = 0;
        armorStandCursor = 0;
    }

    public static int pooledPoseCountForTest() {
        return poseCount;
    }

    public static int pooledGlyphCountForTest() {
        return glyphCount;
    }

    public static int pooledArmorStandCountForTest() {
        return armorStandCount;
    }
}
