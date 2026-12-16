package com.ijwfps;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ijwfps.core.compat.sodium.SodiumTreeArrayPool;
import com.ijwfps.core.render.IjwfpsMutableGlyph;
import com.ijwfps.core.render.IjwfpsRenderFrameArena;
import com.ijwfps.core.worldgen.IjwfpsDensityFloatPool;
import com.mojang.blaze3d.vertex.PoseStack;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.List;
import net.minecraft.SharedConstants;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.entity.state.ArmedEntityRenderState;
import net.minecraft.client.renderer.entity.state.ArmorStandRenderState;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.core.Direction;
import net.minecraft.core.Rotations;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.SkullBlock;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

final class M3ArenasAndPoolsTest {
    @BeforeAll
    static void initMinecraftRegistries() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @AfterEach
    void cleanup() {
        IjwfpsRenderFrameArena.clearForTest();
        SodiumTreeArrayPool.clear();
        IjwfpsDensityFloatPool.clearAllForTest();
    }

    @Test
    void poseAndMatrixArenaReusesWithinFrameAndFallsBackOffThreadAndAtCap() throws Exception {
        IjwfpsRenderFrameArena.clearForTest();

        PoseStack srcStack = new PoseStack();
        srcStack.translate(1.5F, -2.25F, 8.0F);
        srcStack.scale(0.5F, 2.0F, 0.5F);
        PoseStack.Pose offFramePose = IjwfpsRenderFrameArena.copyPosePooled(srcStack.last());
        assertNotSame(srcStack.last(), offFramePose);
        assertEquals(0, IjwfpsRenderFrameArena.pooledPoseCountForTest());

        IjwfpsRenderFrameArena.beginFrame();
        PoseStack.Pose p0 = IjwfpsRenderFrameArena.copyPosePooled(srcStack.last());
        PoseStack.Pose p1 = IjwfpsRenderFrameArena.copyPosePooled(srcStack.last());
        Matrix4f m0 = IjwfpsRenderFrameArena.copyMatrix4fPooled(srcStack.last().pose());
        IjwfpsMutableGlyph g0 = IjwfpsRenderFrameArena.acquireGlyphOrNull();
        assertNotNull(g0);
        g0.set(1f, 2f, 0xFFFFFFFF, 0xFF000000, null, Style.EMPTY, 1f, 1f);
        assertNotSame(p0, p1);
        assertEquals(srcStack.last().pose(), p0.pose());
        assertEquals(srcStack.last().normal(), p0.normal());
        assertEquals(srcStack.last().pose(), m0);

        PoseStack.Pose[] offThread = new PoseStack.Pose[1];
        Thread other = new Thread(() -> offThread[0] = IjwfpsRenderFrameArena.copyPosePooled(srcStack.last()));
        other.start();
        other.join();
        assertNotSame(p0, offThread[0]);
        assertEquals(2, IjwfpsRenderFrameArena.pooledPoseCountForTest());

        for (int i = 2; i < IjwfpsRenderFrameArena.MAX_POOLED_POSES; i++) {
            IjwfpsRenderFrameArena.copyPosePooled(srcStack.last());
        }
        assertEquals(IjwfpsRenderFrameArena.MAX_POOLED_POSES, IjwfpsRenderFrameArena.pooledPoseCountForTest());
        PoseStack.Pose overflow = IjwfpsRenderFrameArena.copyPosePooled(srcStack.last());
        assertNotNull(overflow);
        assertEquals(IjwfpsRenderFrameArena.MAX_POOLED_POSES, IjwfpsRenderFrameArena.pooledPoseCountForTest());

        IjwfpsRenderFrameArena.endFrame();
        assertFalse(IjwfpsRenderFrameArena.isInFrame());
        assertNull(g0.style());

        IjwfpsRenderFrameArena.beginFrame();
        PoseStack.Pose reused = IjwfpsRenderFrameArena.copyPosePooled(srcStack.last());
        assertSame(p0, reused);
        assertSame(m0, IjwfpsRenderFrameArena.copyMatrix4fPooled(srcStack.last().pose()));
        assertSame(g0, IjwfpsRenderFrameArena.acquireGlyphOrNull());
        IjwfpsRenderFrameArena.endFrame();
    }

    @Test
    void armorStandRenderStateResetMatchesFreshInstanceAcrossAllFields() throws Exception {
        IjwfpsRenderFrameArena.beginFrame();
        ArmorStandRenderState dirty = IjwfpsRenderFrameArena.acquireArmorStandState();
        dirty.entityType = EntityTypes.ARMOR_STAND;
        dirty.x = 123.5;
        dirty.y = 64.0;
        dirty.z = -99.25;
        dirty.ageInTicks = 42.5F;
        dirty.boundingBoxWidth = 0.9F;
        dirty.boundingBoxHeight = 1.975F;
        dirty.eyeHeight = 1.7F;
        dirty.distanceToCameraSq = 250.0;
        dirty.isInvisible = true;
        dirty.isDiscrete = true;
        dirty.displayFireAnimation = true;
        dirty.lightCoords = 0x00F000F0;
        dirty.outlineColor = 0xFF00FF00;
        dirty.passengerOffset = new Vec3(0, 1, 0);
        dirty.nameTag = Component.literal("dirty");
        dirty.scoreText = Component.literal("99");
        dirty.nameTagAttachment = new Vec3(1, 2, 3);
        dirty.leashStates = List.of();
        dirty.shadowRadius = 0.75F;
        dirty.shadowPieces.add(new EntityRenderState.ShadowPiece(0F, 0F, 0F, null, 1F));

        LivingEntityRenderState living = dirty;
        living.bodyRot = 12F;
        living.yRot = 45F;
        living.xRot = -10F;
        living.deathTime = 3F;
        living.walkAnimationPos = 2F;
        living.walkAnimationSpeed = 0.8F;
        living.scale = 1.5F;
        living.ageScale = 0.5F;
        living.ticksSinceKineticHitFeedback = 9F;
        living.isUpsideDown = true;
        living.isFullyFrozen = true;
        living.isBaby = true;
        living.isInWater = true;
        living.isAutoSpinAttack = true;
        living.hasRedOverlay = true;
        living.isInvisibleToPlayer = true;
        living.bedOrientation = Direction.NORTH;
        living.pose = Pose.CROUCHING;
        living.headItem.newLayer();
        living.headItem.setAnimated();
        living.wornHeadAnimationPos = 7F;
        living.wornHeadType = SkullBlock.Types.SKELETON;

        ArmedEntityRenderState armed = dirty;
        armed.mainArm = HumanoidArm.LEFT;
        armed.rightArmPose = HumanoidModel.ArmPose.BOW_AND_ARROW;
        armed.rightHandItemStack = null;
        armed.leftArmPose = HumanoidModel.ArmPose.BLOCK;
        armed.leftHandItemStack = null;
        armed.swingAnimation = 0.5F;

        dirty.swimAmount = 0.4F;
        dirty.speedValue = 2.5F;
        dirty.maxCrossbowChargeDuration = 20F;
        dirty.ticksUsingItem = 4F;
        dirty.useItemHand = InteractionHand.OFF_HAND;
        dirty.isCrouching = true;
        dirty.isFallFlying = true;
        dirty.isVisuallySwimming = true;
        dirty.isPassenger = true;
        dirty.isUsingItem = true;
        dirty.elytraRotX = 1F;
        dirty.elytraRotY = 2F;
        dirty.elytraRotZ = 3F;
        dirty.headEquipment = null;
        dirty.chestEquipment = null;
        dirty.legsEquipment = null;
        dirty.feetEquipment = null;

        dirty.yRot = 77F;
        dirty.wiggle = 4F;
        dirty.isMarker = true;
        dirty.isSmall = true;
        dirty.showArms = true;
        dirty.showBasePlate = false;
        dirty.headPose = new Rotations(1, 2, 3);
        dirty.bodyPose = new Rotations(4, 5, 6);
        dirty.leftArmPose = new Rotations(7, 8, 9);
        dirty.rightArmPose = new Rotations(10, 11, 12);
        dirty.leftLegPose = new Rotations(13, 14, 15);
        dirty.rightLegPose = new Rotations(16, 17, 18);

        IjwfpsRenderFrameArena.endFrame();

        IjwfpsRenderFrameArena.beginFrame();
        ArmorStandRenderState recycled = IjwfpsRenderFrameArena.acquireArmorStandState();
        assertSame(dirty, recycled);
        ArmorStandRenderState fresh = new ArmorStandRenderState();

        for (Class<?> cls = ArmorStandRenderState.class; cls != Object.class; cls = cls.getSuperclass()) {
            for (Field f : cls.getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers())) {
                    continue;
                }
                f.setAccessible(true);
                Object expected = f.get(fresh);
                Object actual = f.get(recycled);
                if (f.getName().equals("shadowPieces")) {
                    assertEquals(0, ((List<?>) actual).size(), "shadowPieces must be empty");
                } else if (expected != null && expected.getClass().getSimpleName().equals("ItemStackRenderState")) {
                    // ItemStackRenderState#clear leaves empty activeLayerCount
                    assertTrue(((net.minecraft.client.renderer.item.ItemStackRenderState) actual).isEmpty());
                } else {
                    assertEquals(expected, actual, "Mismatch on " + cls.getSimpleName() + "." + f.getName());
                }
            }
        }
        IjwfpsRenderFrameArena.endFrame();
    }

    @Test
    void sodiumTreeArrayPoolZeroesArraysAndEnforcesCap() {
        SodiumTreeArrayPool.clear();
        long[] first = SodiumTreeArrayPool.acquire();
        assertEquals(SodiumTreeArrayPool.TREE_LONG_LENGTH, first.length);
        first[0] = 0xDEADBEEFL;
        first[4095] = 0xCAFEBABEL;
        SodiumTreeArrayPool.release(first);
        assertEquals(1, SodiumTreeArrayPool.pooledCountForTest());

        long[] reused = SodiumTreeArrayPool.acquire();
        assertSame(first, reused);
        assertEquals(0L, reused[0]);
        assertEquals(0L, reused[4095]);

        SodiumTreeArrayPool.release(new long[10]);
        SodiumTreeArrayPool.release(null);
        assertEquals(0, SodiumTreeArrayPool.pooledCountForTest());

        for (int i = 0; i < SodiumTreeArrayPool.MAX_POOLED_ARRAYS + 10; i++) {
            SodiumTreeArrayPool.release(new long[SodiumTreeArrayPool.TREE_LONG_LENGTH]);
        }
        assertEquals(SodiumTreeArrayPool.MAX_POOLED_ARRAYS, SodiumTreeArrayPool.pooledCountForTest());
    }

    @Test
    void densityFloatPoolScopingAndCrossThreadSharingRespectCaps() throws Exception {
        IjwfpsDensityFloatPool.clearAllForTest();

        float[] unpooled = IjwfpsDensityFloatPool.acquireSurfaceBufferArray(256);
        assertEquals(256, unpooled.length);

        IjwfpsDensityFloatPool.enterTerrainBuildScope();
        float[] s1 = IjwfpsDensityFloatPool.acquireSurfaceBufferArray(256);
        s1[0] = 42.5F;
        IjwfpsDensityFloatPool.exitTerrainBuildScope();
        IjwfpsDensityFloatPool.enterTerrainBuildScope();
        float[] s2 = IjwfpsDensityFloatPool.acquireSurfaceBufferArray(256);
        assertSame(s1, s2);
        assertEquals(0.0F, s2[0]);
        IjwfpsDensityFloatPool.exitTerrainBuildScope();

        float[] big = new float[2048];
        Thread serverGc = new Thread(() -> IjwfpsDensityFloatPool.releaseFloatArray(big));
        serverGc.start();
        serverGc.join();
        assertEquals(1, IjwfpsDensityFloatPool.sharedPoolCountForTest());

        assertTrue(IjwfpsDensityFloatPool.prepareNextFloatArray(2000));
        assertSame(big, IjwfpsDensityFloatPool.allocOrTakePending(2000));
        assertEquals(0, IjwfpsDensityFloatPool.sharedPoolCountForTest());

        IjwfpsDensityFloatPool.releaseFloatArray(new float[IjwfpsDensityFloatPool.MAX_FLOATS_PER_ARRAY + 1]);
        assertEquals(0, IjwfpsDensityFloatPool.sharedPoolCountForTest());
    }
}
