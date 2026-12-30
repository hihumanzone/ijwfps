package com.ijwfps.v5.parity;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

/**
 * GPU-independent Class-B Canonical Draw-Stream Differential Oracle for IJWFPS V5.
 *
 * <p>Captures an exact ordered sequence of RenderPearl draw commands (pass label, pipeline, index
 * type, canonically sorted textures and uniform digests, scissor rect, draw opcode, counts, and
 * canonical vertex-tuple digest) and compares baseline vs. candidate streams for 100% exact
 * structural equality independent of GPU driver floating-point rounding.
 */
public final class CanonicalDrawStream {
    public enum DrawOp {
        DRAW,
        DRAW_INDEXED,
        MULTI_DRAW,
        MULTI_DRAW_INDEXED,
        DRAW_INDIRECT,
        DRAW_INDEXED_INDIRECT,
        DRAW_MULTIPLE_INDEXED
    }

    public record ScissorRect(boolean enabled, int x, int y, int width, int height) {
        public static final ScissorRect DISABLED = new ScissorRect(false, 0, 0, 0, 0);
    }

    public record DrawCommand(
            String passLabel,
            String pipeline,
            String indexType,
            Map<String, String> boundTextures,
            Map<String, String> uniformDigests,
            ScissorRect scissor,
            DrawOp drawOp,
            int vertexCount,
            int indexCount,
            int instanceCount,
            String vertexTupleDigestHex) {
        public DrawCommand {
            passLabel = passLabel == null ? "" : passLabel;
            pipeline = pipeline == null ? "" : pipeline;
            indexType = indexType == null ? "NONE" : indexType;
            boundTextures =
                    boundTextures == null ? Map.of() : Collections.unmodifiableMap(new TreeMap<>(boundTextures));
            uniformDigests =
                    uniformDigests == null ? Map.of() : Collections.unmodifiableMap(new TreeMap<>(uniformDigests));
            scissor = scissor == null ? ScissorRect.DISABLED : scissor;
            drawOp = Objects.requireNonNull(drawOp, "drawOp");
            vertexTupleDigestHex = vertexTupleDigestHex == null ? "" : vertexTupleDigestHex;
        }
    }

    public record DiffResult(boolean exactMatch, int divergenceIndex, String field, String expected, String actual) {
        public static final DiffResult MATCH = new DiffResult(true, -1, "", "", "");
    }

    private final List<DrawCommand> commands;

    public CanonicalDrawStream(List<DrawCommand> commands) {
        this.commands = Collections.unmodifiableList(new ArrayList<>(commands));
    }

    public List<DrawCommand> commands() {
        return commands;
    }

    public int size() {
        return commands.size();
    }

    /** Computes a canonical SHA-256 hex digest of raw vertex/uniform byte payloads. */
    public static String digestBytes(byte[] bytes) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            md.update(bytes);
            return HexFormat.of().formatHex(md.digest());
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Computes a canonical SHA-256 hex digest over normalized float tuples (-0.0f normalized to +0.0f). */
    public static String digestFloatTuples(float[] tuples) {
        ByteBuffer bb = ByteBuffer.allocate(tuples.length * Float.BYTES).order(ByteOrder.LITTLE_ENDIAN);
        for (float f : tuples) {
            bb.putInt(Float.floatToRawIntBits(f == 0.0f ? 0.0f : f));
        }
        return digestBytes(bb.array());
    }

    /** Performs strict Class-B ordered comparison of two canonical draw streams. */
    public static DiffResult compareExact(CanonicalDrawStream baseline, CanonicalDrawStream candidate) {
        int min = Math.min(baseline.commands.size(), candidate.commands.size());
        for (int i = 0; i < min; i++) {
            DrawCommand a = baseline.commands.get(i);
            DrawCommand b = candidate.commands.get(i);
            if (!a.passLabel().equals(b.passLabel())) {
                return new DiffResult(false, i, "passLabel", a.passLabel(), b.passLabel());
            }
            if (!a.pipeline().equals(b.pipeline())) {
                return new DiffResult(false, i, "pipeline", a.pipeline(), b.pipeline());
            }
            if (!a.indexType().equals(b.indexType())) {
                return new DiffResult(false, i, "indexType", a.indexType(), b.indexType());
            }
            if (!a.boundTextures().equals(b.boundTextures())) {
                return new DiffResult(
                        false,
                        i,
                        "boundTextures",
                        a.boundTextures().toString(),
                        b.boundTextures().toString());
            }
            if (!a.uniformDigests().equals(b.uniformDigests())) {
                return new DiffResult(
                        false,
                        i,
                        "uniformDigests",
                        a.uniformDigests().toString(),
                        b.uniformDigests().toString());
            }
            if (!a.scissor().equals(b.scissor())) {
                return new DiffResult(
                        false, i, "scissor", a.scissor().toString(), b.scissor().toString());
            }
            if (a.drawOp() != b.drawOp()) {
                return new DiffResult(
                        false, i, "drawOp", a.drawOp().name(), b.drawOp().name());
            }
            if (a.vertexCount() != b.vertexCount()) {
                return new DiffResult(
                        false, i, "vertexCount", Integer.toString(a.vertexCount()), Integer.toString(b.vertexCount()));
            }
            if (a.indexCount() != b.indexCount()) {
                return new DiffResult(
                        false, i, "indexCount", Integer.toString(a.indexCount()), Integer.toString(b.indexCount()));
            }
            if (a.instanceCount() != b.instanceCount()) {
                return new DiffResult(
                        false,
                        i,
                        "instanceCount",
                        Integer.toString(a.instanceCount()),
                        Integer.toString(b.instanceCount()));
            }
            if (!a.vertexTupleDigestHex().equals(b.vertexTupleDigestHex())) {
                return new DiffResult(
                        false, i, "vertexTupleDigestHex", a.vertexTupleDigestHex(), b.vertexTupleDigestHex());
            }
        }
        if (baseline.commands.size() != candidate.commands.size()) {
            return new DiffResult(
                    false,
                    min,
                    "commandCount",
                    Integer.toString(baseline.commands.size()),
                    Integer.toString(candidate.commands.size()));
        }
        return DiffResult.MATCH;
    }
}
