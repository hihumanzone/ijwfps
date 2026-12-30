package com.ijwfps.engine.net;

import com.ijwfps.IjwfpsConfig;
import com.ijwfps.bridge.v5.IjwfpsLoopbackChunkPacketAccess;
import com.ijwfps.bridge.v5.IjwfpsSectionLoopbackAccess;
import com.ijwfps.bridge.v5.SwitchPointCircuitBreaker;
import com.ijwfps.registry.IjwfpsRuntime;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import io.netty.channel.Channel;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelPipeline;
import io.netty.channel.local.LocalChannel;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.AbstractList;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.EnumMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import net.minecraft.core.Holder;
import net.minecraft.core.SectionPos;
import net.minecraft.network.Connection;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.LocalFrameEncoder;
import net.minecraft.network.protocol.game.ClientboundLevelChunkPacketData;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.network.protocol.game.ClientboundLightUpdatePacketData;
import net.minecraft.util.profiling.jfr.JvmProfiler;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.DataLayer;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.chunk.PalettedContainerRO;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.lighting.LevelLightEngine;
import org.jspecify.annotations.Nullable;

/**
 * Zero-wire singleplayer chunk &amp; light loopback engine ({@code V5-RFC-012},
 * {@code net.singleplayer_chunk_loopback}).
 *
 * <p>Strictly gated on {@link Connection#isMemoryConnection()} with a clean Netty
 * {@link LocalChannel} ({@link LocalFrameEncoder}, no compression/encryption). Snapshots immutable
 * section {@link PalettedContainer.Data}, cloned heightmaps, server-thread {@code BlockEntity}
 * update tags, and COW-immutable {@link DataLayer}s on the server thread, passes the packet
 * through {@link LocalChannel} FIFO without {@code PacketEncoder}/{@code PacketDecoder} byte
 * copies, and mutates existing client {@link LevelChunkSection} instances in-place (preserving
 * Lithium {@code SectionData} and notifying Sodium/Fabric chunk-load listeners identically).
 */
public final class SingleplayerChunkLoopback {
    public static final byte[] EMPTY_WIRE_BYTES = new byte[0];

    private static final SwitchPointCircuitBreaker BREAKER =
            new SwitchPointCircuitBreaker("net.singleplayer_chunk_loopback");
    private static final MethodHandle BREAKER_ACTIVE = BREAKER.isEnabledHandle();
    private static final boolean FEATURE_ENABLED = resolveFeatureEnabled();

    // Optional Lithium SectionData.resetCountsByFlag() & EntityCulling dirty-flag hooks (zero hard dep)
    private static final @Nullable Class<?> LITHIUM_SECTION_DATA_IFACE;
    private static final @Nullable MethodHandle LITHIUM_GET_SECTION_DATA;
    private static final @Nullable MethodHandle LITHIUM_RESET_COUNTS_BY_FLAG;

    private static final @Nullable Class<?> ENTITY_CULLING_SECTION_IFACE;
    private static final @Nullable MethodHandle ENTITY_CULLING_SET_DIRTY;

    static {
        Class<?> litIface = null;
        MethodHandle litGet = null;
        MethodHandle litReset = null;
        try {
            litIface = Class.forName("net.caffeinemc.mods.lithium.common.world.section.LithiumSectionData");
            Class<?> secDataCls = Class.forName("net.caffeinemc.mods.lithium.common.world.section.SectionData");
            MethodHandles.Lookup lk = MethodHandles.publicLookup();
            litGet = lk.findVirtual(litIface, "lithium$getSectionData", MethodType.methodType(secDataCls));
            litReset = lk.findVirtual(secDataCls, "resetCountsByFlag", MethodType.methodType(void.class));
        } catch (Throwable ignored) {
            litIface = null;
            litGet = null;
            litReset = null;
        }
        LITHIUM_SECTION_DATA_IFACE = litIface;
        LITHIUM_GET_SECTION_DATA = litGet;
        LITHIUM_RESET_COUNTS_BY_FLAG = litReset;

        Class<?> ecIface = null;
        MethodHandle ecDirty = null;
        try {
            ecIface = Class.forName("dev.tr7zw.entityculling.access.ChunkSectionAccess");
            MethodHandles.Lookup lk = MethodHandles.publicLookup();
            ecDirty = lk.findVirtual(ecIface, "ec$setDirty", MethodType.methodType(void.class, boolean.class));
        } catch (Throwable ignored) {
            ecIface = null;
            ecDirty = null;
        }
        ENTITY_CULLING_SECTION_IFACE = ecIface;
        ENTITY_CULLING_SET_DIRTY = ecDirty;
    }

    private SingleplayerChunkLoopback() {}

    private static boolean resolveFeatureEnabled() {
        var res = IjwfpsRuntime.resolution();
        return res == null || res.isFeatureEnabled("net.singleplayer_chunk_loopback");
    }

    public static boolean isEnabledAndActive() {
        if (!FEATURE_ENABLED) {
            return false;
        }
        try {
            return (boolean) BREAKER_ACTIVE.invokeExact();
        } catch (Throwable t) {
            return false;
        }
    }

    public static void tripBreaker(String reason, @Nullable Throwable cause) {
        if (BREAKER.trip(reason)) {
            IjwfpsConfig.LOGGER.warn(
                    "IJWFPS tripped net.singleplayer_chunk_loopback circuit breaker ({}); falling back to wire codec",
                    reason,
                    cause);
        }
    }

    /** Immutable per-section server snapshot (zero shared mutable state with server thread). */
    public record SectionSnapshot(
            short nonEmptyBlockCount,
            short fluidCount,
            PalettedContainer.Data<BlockState> statesData,
            PalettedContainerRO<Holder<Biome>> biomes) {}

    /**
     * Lazy {@code List<byte[]>} backed directly by immutable server-snapshot {@link DataLayer}s:
     * <ul>
     *   <li>On singleplayer client apply: {@link LazyLayerIterator#nextLayer()} hands the
     *       {@link DataLayer} directly to {@code LevelLightEngine.queueSectionData} with ZERO
     *       2048-byte expansion for homogeneous sky=15 layers and ZERO {@code byte[].clone()}.</li>
     *   <li>On any unexpected wire serialization or third-party mod inspection: {@link #get(int)}
     *       lazily returns {@code layer.getData()} with 100% vanilla wire parity.</li>
     * </ul>
     */
    public static final class LazyDataLayerByteList extends AbstractList<byte[]> {
        private final List<DataLayer> layers;

        public LazyDataLayerByteList(List<DataLayer> layers) {
            this.layers = layers;
        }

        @Override
        public byte[] get(int index) {
            return this.layers.get(index).getData();
        }

        @Override
        public int size() {
            return this.layers.size();
        }

        public DataLayer getLayer(int index) {
            return this.layers.get(index);
        }

        @Override
        public Iterator<byte[]> iterator() {
            return new LazyLayerIterator(this.layers);
        }
    }

    public static final class LazyLayerIterator implements Iterator<byte[]> {
        private final List<DataLayer> layers;
        private int idx;

        LazyLayerIterator(List<DataLayer> layers) {
            this.layers = layers;
        }

        @Override
        public boolean hasNext() {
            return this.idx < this.layers.size();
        }

        @Override
        public byte[] next() {
            if (this.idx >= this.layers.size()) {
                throw new NoSuchElementException();
            }
            return this.layers.get(this.idx++).getData();
        }

        public DataLayer nextLayer() {
            if (this.idx >= this.layers.size()) {
                throw new NoSuchElementException();
            }
            return this.layers.get(this.idx++);
        }
    }

    public static boolean canUseLoopback(@Nullable Connection connection) {
        if (!isEnabledAndActive() || connection == null || !connection.isMemoryConnection()) {
            return false;
        }
        if (JvmProfiler.INSTANCE.isRunning()) {
            return false;
        }
        Channel ch = connection.channel;
        if (!(ch instanceof LocalChannel)) {
            return false;
        }
        ChannelPipeline p = ch.pipeline();
        return p.get("compress") == null && p.get("encrypt") == null && p.get("prepender") instanceof LocalFrameEncoder;
    }

    /**
     * Builds a loopback-backed {@link ClientboundLevelChunkWithLightPacket} when {@code connection}
     * is an in-memory {@link LocalChannel}, or returns {@code null} to let vanilla construct the
     * wire-serialized packet.
     */
    public static @Nullable ClientboundLevelChunkWithLightPacket tryCreateLoopbackPacket(
            @Nullable Connection connection,
            LevelChunk chunk,
            LevelLightEngine lightEngine,
            @Nullable BitSet skyLight,
            @Nullable BitSet blockLight) {
        if (chunk.getClass() != LevelChunk.class || !canUseLoopback(connection)) {
            return null;
        }
        try {
            LevelChunkSection[] srcSections = chunk.getSections();
            SectionSnapshot[] snapshots = new SectionSnapshot[srcSections.length];
            for (int i = 0; i < srcSections.length; i++) {
                LevelChunkSection sec = srcSections[i];
                if (!((Object) sec instanceof IjwfpsSectionLoopbackAccess acc)) {
                    return null;
                }
                sec.acquire();
                try {
                    short nonEmpty = acc.ijwfps$getNonEmptyBlockCount();
                    short fluids = acc.ijwfps$getFluidCount();
                    PalettedContainer.Data<BlockState> statesCopy =
                            sec.getStates().data.copy();
                    PalettedContainerRO<Holder<Biome>> biomesCopy =
                            sec.getBiomes().copy();
                    snapshots[i] = new SectionSnapshot(nonEmpty, fluids, statesCopy, biomesCopy);
                } finally {
                    sec.release();
                }
            }

            // Clone client-visible heightmaps (exact vanilla filter: sendToClient())
            Map<Heightmap.Types, long[]> heightmaps = new EnumMap<>(Heightmap.Types.class);
            for (Map.Entry<Heightmap.Types, Heightmap> e : chunk.getHeightmaps()) {
                if (e.getKey().sendToClient()) {
                    heightmaps.put(e.getKey(), e.getValue().getRawData().clone());
                }
            }

            // Snapshot BlockEntity update CompoundTags on the server thread (zero shared BE refs)
            Map<?, BlockEntity> beMap = chunk.getBlockEntities();
            List<ClientboundLevelChunkPacketData.BlockEntityInfo> beList;
            if (beMap.isEmpty()) {
                beList = List.of();
            } else {
                beList = new ArrayList<>(beMap.size());
                for (BlockEntity be : beMap.values()) {
                    beList.add(ClientboundLevelChunkPacketData.BlockEntityInfo.create(be));
                }
            }

            ClientboundLevelChunkPacketData chunkData =
                    new ClientboundLevelChunkPacketData(heightmaps, EMPTY_WIRE_BYTES, beList);
            if (!attachLoopbackSections(chunkData, snapshots)) {
                return null;
            }

            ChunkPos pos = chunk.getPos();
            ClientboundLightUpdatePacketData lightData =
                    createLoopbackLightData(pos, lightEngine, skyLight, blockLight);
            return new ClientboundLevelChunkWithLightPacket(pos.x(), pos.z(), chunkData, lightData);
        } catch (Throwable t) {
            tripBreaker("loopback packet creation failure", t);
            return null;
        }
    }

    private static boolean attachLoopbackSections(Object chunkData, SectionSnapshot[] snapshots) {
        if (chunkData instanceof IjwfpsLoopbackChunkPacketAccess chunkAccess) {
            chunkAccess.ijwfps$setLoopbackSections(snapshots);
            return true;
        }
        return false;
    }

    private static ClientboundLightUpdatePacketData createLoopbackLightData(
            ChunkPos pos, LevelLightEngine lightEngine, @Nullable BitSet skyMaskIn, @Nullable BitSet blockMaskIn) {
        int count = lightEngine.getLightSectionCount();
        int minSection = lightEngine.getMinLightSection();
        BitSet skyYMask = new BitSet();
        BitSet blockYMask = new BitSet();
        BitSet emptySkyYMask = new BitSet();
        BitSet emptyBlockYMask = new BitSet();
        List<DataLayer> skyLayers = new ArrayList<>();
        List<DataLayer> blockLayers = new ArrayList<>();

        var skyListener = lightEngine.getLayerListener(LightLayer.SKY);
        var blockListener = lightEngine.getLayerListener(LightLayer.BLOCK);

        for (int i = 0; i < count; i++) {
            int sectionY = minSection + i;
            if (skyMaskIn == null || skyMaskIn.get(i)) {
                DataLayer dl = skyListener.getDataLayerData(SectionPos.of(pos, sectionY));
                if (dl != null) {
                    if (dl.isEmpty()) {
                        emptySkyYMask.set(i);
                    } else {
                        skyYMask.set(i);
                        skyLayers.add(dl.copy());
                    }
                }
            }
            if (blockMaskIn == null || blockMaskIn.get(i)) {
                DataLayer dl = blockListener.getDataLayerData(SectionPos.of(pos, sectionY));
                if (dl != null) {
                    if (dl.isEmpty()) {
                        emptyBlockYMask.set(i);
                    } else {
                        blockYMask.set(i);
                        blockLayers.add(dl.copy());
                    }
                }
            }
        }
        return new ClientboundLightUpdatePacketData(
                skyYMask,
                blockYMask,
                emptySkyYMask,
                emptyBlockYMask,
                new LazyDataLayerByteList(skyLayers),
                new LazyDataLayerByteList(blockLayers));
    }

    /** Returns {@code true} when {@code PacketEncoder.write} can safely bypass wire encoding. */
    public static boolean shouldBypassEncoder(ChannelHandlerContext ctx, Object msg) {
        if (!isEnabledAndActive()
                || !(msg instanceof ClientboundLevelChunkWithLightPacket pkt)
                || !(pkt.chunkData() instanceof IjwfpsLoopbackChunkPacketAccess acc)
                || acc.ijwfps$getLoopbackSections() == null) {
            return false;
        }
        if (!(ctx.channel() instanceof LocalChannel) || JvmProfiler.INSTANCE.isRunning()) {
            return false;
        }
        ChannelPipeline p = ctx.pipeline();
        return p.get("compress") == null && p.get("encrypt") == null && p.get("prepender") instanceof LocalFrameEncoder;
    }

    /**
     * Lazily materializes exact vanilla wire bytes if a third-party mod calls
     * {@code ClientboundLevelChunkPacketData.getReadBuffer()} or {@code STREAM_CODEC.encode} on a
     * loopback packet.
     */
    public static byte[] serializeSnapshotsToWire(SectionSnapshot[] snapshots) {
        ByteBuf raw = Unpooled.buffer(snapshots.length * 1024);
        try {
            FriendlyByteBuf buf = new FriendlyByteBuf(raw);
            for (SectionSnapshot snap : snapshots) {
                buf.writeShort(snap.nonEmptyBlockCount());
                buf.writeShort(snap.fluidCount());
                snap.statesData().write(buf, net.minecraft.world.level.block.Block.BLOCK_STATE_REGISTRY);
                snap.biomes().write(buf);
            }
            byte[] bytes = new byte[raw.readableBytes()];
            raw.getBytes(0, bytes);
            return bytes;
        } finally {
            raw.release();
        }
    }

    /** Applies one immutable {@link SectionSnapshot} in-place onto an existing client section. */
    public static void applySectionInPlace(LevelChunkSection target, SectionSnapshot snap) {
        if (!((Object) target instanceof IjwfpsSectionLoopbackAccess acc)) {
            throw new IllegalStateException("LevelChunkSection missing IjwfpsSectionLoopbackAccess mixin");
        }
        acc.ijwfps$applyLoopbackSnapshot(
                snap.nonEmptyBlockCount(), snap.fluidCount(), snap.statesData(), snap.biomes());
        resetCompanionSectionCaches(target);
    }

    private static void resetCompanionSectionCaches(LevelChunkSection section) {
        if (LITHIUM_SECTION_DATA_IFACE != null
                && LITHIUM_GET_SECTION_DATA != null
                && LITHIUM_RESET_COUNTS_BY_FLAG != null
                && LITHIUM_SECTION_DATA_IFACE.isInstance(section)) {
            try {
                Object secData = LITHIUM_GET_SECTION_DATA.invoke(section);
                if (secData != null) {
                    LITHIUM_RESET_COUNTS_BY_FLAG.invoke(secData);
                }
            } catch (Throwable ignored) {
            }
        }
        if (ENTITY_CULLING_SECTION_IFACE != null
                && ENTITY_CULLING_SET_DIRTY != null
                && ENTITY_CULLING_SECTION_IFACE.isInstance(section)) {
            try {
                ENTITY_CULLING_SET_DIRTY.invoke(section, true);
            } catch (Throwable ignored) {
            }
        }
    }

    /**
     * Direct client-side light section application when {@code updates} is a
     * {@link LazyLayerIterator} (zero {@code byte[2048].clone()}, preserves homogeneous sky=15).
     */
    public static void applyDirectLightSections(
            net.minecraft.client.multiplayer.ClientLevel level,
            int chunkX,
            int chunkZ,
            LevelLightEngine lightEngine,
            LightLayer layer,
            BitSet yMask,
            BitSet emptyMask,
            LazyLayerIterator updates,
            boolean updateNeighbors) {
        int count = lightEngine.getLightSectionCount();
        int minSection = lightEngine.getMinLightSection();
        for (int i = 0; i < count; i++) {
            int sectionY = minSection + i;
            boolean hasData = yMask.get(i);
            boolean isEmpty = emptyMask.get(i);
            if (hasData || isEmpty) {
                DataLayer dl = hasData ? updates.nextLayer() : new DataLayer();
                lightEngine.queueSectionData(layer, SectionPos.of(chunkX, sectionY, chunkZ), dl);
                if (updateNeighbors) {
                    level.setSectionDirtyWithNeighbors(chunkX, sectionY, chunkZ);
                }
            }
        }
    }
}
