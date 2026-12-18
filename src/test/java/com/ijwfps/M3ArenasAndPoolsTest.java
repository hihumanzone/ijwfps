package com.ijwfps;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;

import com.ijwfps.core.render.IjwfpsRenderFrameArena;
import com.mojang.blaze3d.vertex.PoseStack;
import org.joml.Matrix4f;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

final class M3ArenasAndPoolsTest {
    @AfterEach
    void cleanup() {
        IjwfpsRenderFrameArena.clearForTest();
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

        IjwfpsRenderFrameArena.beginFrame();
        PoseStack.Pose reused = IjwfpsRenderFrameArena.copyPosePooled(srcStack.last());
        assertSame(p0, reused);
        assertSame(m0, IjwfpsRenderFrameArena.copyMatrix4fPooled(srcStack.last().pose()));
        IjwfpsRenderFrameArena.endFrame();

        // Idle frames must shrink oversized slabs back down cleanly
        for (int f = 0; f < 310; f++) {
            IjwfpsRenderFrameArena.beginFrame();
            IjwfpsRenderFrameArena.endFrame();
        }
        assertEquals(512, IjwfpsRenderFrameArena.pooledPoseCountForTest());
    }
}
