package com.ijwfps.v5.parity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * IJWFPS V5 Gate 0 — Seeded-Fault Mutation Tests ("Testing the Tests").
 *
 * <p>Deliberately injects concrete faults into every parity oracle (dropped dirty-flag
 * invalidation, hidden-input mutation, culling pop-in, draw-stream reorder/mutation, 1-LSB single
 * pixel corruption, and 1-of-109 dropped sound) and asserts 100% detection (0 undetected faults).
 */
final class SeededFaultMutationTest {
    @Test
    void paranoidDirtyHashOracleCatchesDroppedInvalidationAndHiddenInputs() {
        ParityOracles.ParanoidDirtyHashOracle oracle = new ParityOracles.ParanoidDirtyHashOracle();
        ParityOracles.RetainedInputSnapshot base =
                new ParityOracles.RetainedInputSnapshot("sign_text_v1", 0.5f, 10, 0, 1000L, false, 2, "en_us", 1);

        // Clean baseline & Δ=∅ (unchanged inputs + unchanged epoch -> PASS)
        assertNull(oracle.verify("sign:0,64,0", 1L, base));
        assertNull(oracle.verify("sign:0,64,0", 1L, base));

        // Clean invalidation (changed input + bumped epoch -> PASS)
        ParityOracles.RetainedInputSnapshot updatedText =
                new ParityOracles.RetainedInputSnapshot("sign_text_v2", 0.5f, 10, 0, 1000L, false, 2, "en_us", 1);
        assertNull(oracle.verify("sign:0,64,0", 2L, updatedText));

        // SEEDED FAULT 1A: Dropped dirty-flag invalidation on text content
        ParityOracles.RetainedInputSnapshot faultText = new ParityOracles.RetainedInputSnapshot(
                "sign_text_v3_FORGOT_DIRTY", 0.5f, 10, 0, 1000L, false, 2, "en_us", 1);
        String violationA = oracle.verify("sign:0,64,0", 2L, faultText);
        assertNotNull(violationA, "Seeded Fault 1A (dropped content dirty flag) MUST be caught!");
        assertTrue(violationA.contains("STALE_DIRTY_FLAG"));

        // SEEDED FAULT 1B: Hidden input changed (lightmap / GUI scale / glint time / sprite anim) without epoch bump
        oracle.verify("hud:scoreboard", 5L, base);
        ParityOracles.RetainedInputSnapshot faultHiddenLightmap =
                new ParityOracles.RetainedInputSnapshot("sign_text_v1", 0.5f, 11, 0, 1000L, false, 2, "en_us", 1);
        assertNotNull(
                oracle.verify("hud:scoreboard", 5L, faultHiddenLightmap),
                "Seeded Fault 1B (hidden lightmap change without epoch bump) MUST be caught!");

        oracle.verify("hud:tooltip", 7L, base);
        ParityOracles.RetainedInputSnapshot faultHiddenGuiScale =
                new ParityOracles.RetainedInputSnapshot("sign_text_v1", 0.5f, 10, 0, 1000L, false, 3, "en_us", 1);
        assertNotNull(
                oracle.verify("hud:tooltip", 7L, faultHiddenGuiScale),
                "Seeded Fault 1C (hidden guiScale change without epoch bump) MUST be caught!");
    }

    @Test
    void objectIdPopInOracleCatchesShrunkCullingBoundFault() {
        Set<Integer> visibleWithoutCulling = new LinkedHashSet<>(List.of(101, 102, 103, 104, 105));
        Set<Integer> cleanCulled = new LinkedHashSet<>(List.of(101, 102, 103, 104, 105, 106));

        // Conservative culling submitting a superset of visible objects -> PASS
        assertTrue(
                ParityOracles.verifyNoPopIn(visibleWithoutCulling, cleanCulled).passed());

        // SEEDED FAULT 2: Shrunk AABB culls visible entity #104 (e.g. beacon beam or nametag)
        Set<Integer> buggyCulled = new LinkedHashSet<>(List.of(101, 102, 103, 105, 106));
        ParityOracles.PopInResult res = ParityOracles.verifyNoPopIn(visibleWithoutCulling, buggyCulled);
        assertFalse(res.passed(), "Seeded Fault 2 (culled visible object ID) MUST be caught!");
        assertEquals(Set.of(104), res.missingVisibleIds());
    }

    @Test
    void drawStreamOracleCatchesReorderPipelineAndVertexFaults() {
        CanonicalDrawStream.DrawCommand cmd0 = new CanonicalDrawStream.DrawCommand(
                "main_opaque",
                "minecraft:pipeline/entity_cutout",
                "INT",
                Map.of("Sampler0", "minecraft:textures/entity/zombie.png"),
                Map.of("DynamicTransforms", CanonicalDrawStream.digestBytes(new byte[] {1, 2, 3, 4})),
                CanonicalDrawStream.ScissorRect.DISABLED,
                CanonicalDrawStream.DrawOp.DRAW_INDEXED,
                24,
                36,
                1,
                CanonicalDrawStream.digestFloatTuples(new float[] {0f, 0f, 0f, 1f, 0f, 0f, 1f, 1f, 0f}));
        CanonicalDrawStream.DrawCommand cmd1 = new CanonicalDrawStream.DrawCommand(
                "main_translucent",
                "minecraft:pipeline/glint",
                "INT",
                Map.of("Sampler0", "minecraft:textures/misc/enchanted_glint_entity.png"),
                Map.of("DynamicTransforms", CanonicalDrawStream.digestBytes(new byte[] {1, 2, 3, 4})),
                CanonicalDrawStream.ScissorRect.DISABLED,
                CanonicalDrawStream.DrawOp.DRAW_INDEXED,
                24,
                36,
                1,
                CanonicalDrawStream.digestFloatTuples(new float[] {0f, 0f, 0f, 1f, 0f, 0f, 1f, 1f, 0f}));

        CanonicalDrawStream baseline = new CanonicalDrawStream(List.of(cmd0, cmd1));
        assertTrue(CanonicalDrawStream.compareExact(baseline, new CanonicalDrawStream(List.of(cmd0, cmd1)))
                .exactMatch());

        // SEEDED FAULT 3A: Draw-order swap (breaks translucent / depth-equal glint)
        CanonicalDrawStream.DiffResult dOrder =
                CanonicalDrawStream.compareExact(baseline, new CanonicalDrawStream(List.of(cmd1, cmd0)));
        assertFalse(dOrder.exactMatch(), "Seeded Fault 3A (draw reorder) MUST be caught!");
        assertEquals(0, dOrder.divergenceIndex());

        // SEEDED FAULT 3B: Single vertex coordinate perturbed by 1 ULP
        CanonicalDrawStream.DrawCommand mutatedVertex = new CanonicalDrawStream.DrawCommand(
                cmd0.passLabel(),
                cmd0.pipeline(),
                cmd0.indexType(),
                cmd0.boundTextures(),
                cmd0.uniformDigests(),
                cmd0.scissor(),
                cmd0.drawOp(),
                cmd0.vertexCount(),
                cmd0.indexCount(),
                cmd0.instanceCount(),
                CanonicalDrawStream.digestFloatTuples(new float[] {0f, 0f, 0f, Math.nextUp(1f), 0f, 0f, 1f, 1f, 0f}));
        CanonicalDrawStream.DiffResult dVert =
                CanonicalDrawStream.compareExact(baseline, new CanonicalDrawStream(List.of(mutatedVertex, cmd1)));
        assertFalse(dVert.exactMatch(), "Seeded Fault 3B (1-ULP vertex mutation) MUST be caught!");
        assertEquals("vertexTupleDigestHex", dVert.field());
    }

    @Test
    void pixelExactOracleCatchesSinglePixelOneLsbFaultWithoutFlipWaiver() {
        // 128x128 RGB frame (16,384 pixels = 49,152 bytes)
        byte[] ref = new byte[128 * 128 * 3];
        Arrays.fill(ref, (byte) 120);
        byte[] cand = ref.clone();

        assertTrue(ParityOracles.comparePixelsExact(ref, cand).exactMatch());

        // SEEDED FAULT 4: Flip ONE channel of ONE pixel by 1 LSB (meanAbsDiff ~ 0.00002, perceptual FLIP ~ 0)
        cand[12345] = (byte) 121;
        ParityOracles.PixelDiffResult res = ParityOracles.comparePixelsExact(ref, cand);
        assertFalse(res.exactMatch(), "Seeded Fault 4 (1-pixel 1-LSB diff) MUST fail Class-C pixel-exact!");
        assertEquals(1, res.maxChannelDiff());
        assertEquals(1, res.differingPixels());
    }

    @Test
    void audioOracleCatchesSingleDroppedSoundOutOf109() {
        List<ParityOracles.AudioEvent> ref = new ArrayList<>(109);
        for (int i = 0; i < 109; i++) {
            ref.add(new ParityOracles.AudioEvent("minecraft:entity.player.attack.crit", true, true, 42, 0));
        }
        assertTrue(ParityOracles.verifyAudioDelivery(ref, ref).passed());

        // SEEDED FAULT 5: Drop 1 of 109 sound plays
        List<ParityOracles.AudioEvent> dropped = new ArrayList<>(ref.subList(0, 108));
        ParityOracles.AudioOracleResult res = ParityOracles.verifyAudioDelivery(ref, dropped);
        assertFalse(res.passed(), "Seeded Fault 5 (1 dropped sound) MUST be caught!");
        assertTrue(res.failureReason().contains("Missing audio plays"));
    }
}
