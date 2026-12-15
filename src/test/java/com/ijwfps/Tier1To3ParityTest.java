package com.ijwfps;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ijwfps.core.chunk.IjwfpsShapePairCache;
import com.ijwfps.core.world.IjwfpsBlockUpdateUtil;
import java.util.Arrays;
import java.util.Random;
import net.minecraft.SharedConstants;
import net.minecraft.core.Direction;
import net.minecraft.core.IdMapper;
import net.minecraft.server.Bootstrap;
import net.minecraft.util.BitStorage;
import net.minecraft.util.SimpleBitStorage;
import net.minecraft.util.ZeroBitStorage;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.Palette;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.chunk.SingleValuePalette;
import net.minecraft.world.level.chunk.Strategy;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

final class Tier1To3ParityTest {
    @BeforeAll
    static void bootstrapMc() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void particleTwoBasisRotationMatchesJomlQuaternionRotateAcross1000Quaternions() {
        Random rng = new Random(0x2026_264L);
        Quaternionf q = new Quaternionf();
        Vector3f expected = new Vector3f();
        float[][] corners = {{1F, -1F}, {1F, 1F}, {-1F, 1F}, {-1F, -1F}};

        for (int i = 0; i < 1000; i++) {
            q.rotationYXZ(
                    rng.nextFloat() * 6.283185F,
                    (rng.nextFloat() - 0.5F) * 3.141592F,
                    rng.nextFloat() * 6.283185F);
            float scale = 0.05F + rng.nextFloat() * 2.5F;
            float cx = (rng.nextFloat() - 0.5F) * 200.0F;
            float cy = (rng.nextFloat() - 0.5F) * 200.0F;
            float cz = (rng.nextFloat() - 0.5F) * 200.0F;

            float x = q.x, y = q.y, z = q.z, w = q.w;
            float xx = x * x, yy = y * y, zz = z * z;
            float xy = x * y, xz = x * z, yz = y * z;
            float wx = w * x, wy = w * y, wz = w * z;

            float ax = (1.0F - 2.0F * (yy + zz)) * scale;
            float ay = 2.0F * (xy + wz) * scale;
            float az = 2.0F * (xz - wy) * scale;
            float bx = 2.0F * (xy - wz) * scale;
            float by = (1.0F - 2.0F * (xx + zz)) * scale;
            float bz = 2.0F * (yz + wx) * scale;

            for (float[] c : corners) {
                expected.set(c[0], c[1], 0.0F).rotate(q).mul(scale).add(cx, cy, cz);
                float px = cx + c[0] * ax + c[1] * bx;
                float py = cy + c[0] * ay + c[1] * by;
                float pz = cz + c[0] * az + c[1] * bz;
                assertEquals(expected.x, px, 1e-4F);
                assertEquals(expected.y, py, 1e-4F);
                assertEquals(expected.z, pz, 1e-4F);
            }
        }
    }

    @Test
    void sequentialRowSubBoxIndexingMatchesStrategyGetIndex() {
        IdMapper<String> registry = new IdMapper<>(16);
        registry.add("stone");
        registry.add("dirt");
        registry.add("sand");
        Strategy<String> strategy = Strategy.createForBlockStates(registry);
        assertEquals(16, strategy.countPerAxis());
        assertEquals(4096, strategy.entryCount());

        PalettedContainer<String> container = new PalettedContainer<>("stone", strategy);
        Random rng = new Random(99L);
        for (int i = 0; i < 400; i++) {
            int x = rng.nextInt(16);
            int y = rng.nextInt(16);
            int z = rng.nextInt(16);
            container.set(x, y, z, (i & 1) == 0 ? "dirt" : "sand");
        }

        int[][] boxes = {
            {0, 0, 0, 15, 0, 15},
            {14, 0, 0, 15, 15, 15},
            {0, 0, 14, 15, 15, 15},
            {3, 5, 7, 11, 13, 14}
        };
        String[] expected = new String[4096];
        String[] actual = new String[4096];
        for (int[] box : boxes) {
            Arrays.fill(expected, "sentinel");
            Arrays.fill(actual, "sentinel");
            for (int y = box[1]; y <= box[4]; y++) {
                int yBase = y << 8;
                for (int z = box[2]; z <= box[5]; z++) {
                    int row = yBase | (z << 4);
                    for (int x = box[0]; x <= box[3]; x++) {
                        int stratIdx = strategy.getIndex(x, y, z);
                        int rowIdx = row | x;
                        assertEquals(stratIdx, rowIdx);
                        expected[stratIdx] = container.get(x, y, z);
                        actual[rowIdx] = container.get(x, y, z);
                    }
                }
            }
            assertArrayEquals(expected, actual);
        }

        // Verify SingleValuePalette + ZeroBitStorage invariants used by uniform fast paths
        ZeroBitStorage zero = new ZeroBitStorage(4096);
        Palette<String> singlePalette = new SingleValuePalette<>(java.util.List.of("stone"));
        assertEquals(1, singlePalette.getSize());
        assertEquals("stone", singlePalette.valueFor(zero.get(0)));
        BitStorage mixed = new SimpleBitStorage(4, 4096);
        assertEquals(4, mixed.getBits());
    }

    @Test
    void shapePairCacheMatchesShapesJoinIsNotEmptyAcrossVanillaBlockShapes() {
        VoxelShape[] shapes = new VoxelShape[] {
            Shapes.empty(),
            Shapes.block(),
            Block.box(0, 0, 0, 16, 8, 16).getFaceShape(Direction.NORTH),
            Block.box(0, 8, 0, 16, 16, 16).getFaceShape(Direction.NORTH),
            Block.box(6, 0, 6, 10, 16, 10).getFaceShape(Direction.UP),
            Block.box(1, 0, 1, 15, 14, 15).getFaceShape(Direction.DOWN),
            Block.box(4, 0, 4, 12, 16, 12).getFaceShape(Direction.UP),
            Block.box(0, 0, 0, 8, 16, 8).getFaceShape(Direction.EAST)
        };
        IjwfpsShapePairCache cache = new IjwfpsShapePairCache();
        for (int pass = 0; pass < 3; pass++) {
            for (VoxelShape a : shapes) {
                for (VoxelShape b : shapes) {
                    if (a == Shapes.empty() || b == Shapes.empty()) {
                        continue;
                    }
                    boolean expected = Shapes.joinIsNotEmpty(a, b, BooleanOp.ONLY_FIRST);
                    boolean fast = (a == b) ? false : cache.lookupOrCompute(a, b);
                    assertEquals(expected, fast, "Mismatch on shape pair pass=" + pass);
                }
            }
        }
    }

    @Test
    void blockUpdateOptimizerIdentifiesDefaultVsOverriddenUpdateShapeBlocks() {
        assertTrue(IjwfpsBlockUpdateUtil.hasDefaultShapeUpdate(Blocks.AIR));
        assertTrue(IjwfpsBlockUpdateUtil.hasDefaultShapeUpdate(Blocks.CAVE_AIR));
        assertTrue(IjwfpsBlockUpdateUtil.hasDefaultShapeUpdate(Blocks.STONE));
        assertTrue(IjwfpsBlockUpdateUtil.hasDefaultShapeUpdate(Blocks.DIRT));
        assertTrue(IjwfpsBlockUpdateUtil.hasDefaultShapeUpdate(Blocks.OAK_PLANKS));

        assertFalse(IjwfpsBlockUpdateUtil.hasDefaultShapeUpdate(Blocks.REDSTONE_WIRE));
        assertFalse(IjwfpsBlockUpdateUtil.hasDefaultShapeUpdate(Blocks.FARMLAND));
        assertFalse(IjwfpsBlockUpdateUtil.hasDefaultShapeUpdate(Blocks.CHEST));
        assertFalse(IjwfpsBlockUpdateUtil.hasDefaultShapeUpdate(Blocks.WATER));
        assertFalse(IjwfpsBlockUpdateUtil.hasDefaultShapeUpdate(Blocks.PISTON_HEAD));
        assertFalse(IjwfpsBlockUpdateUtil.hasDefaultShapeUpdate(Blocks.SUGAR_CANE));
    }
}
