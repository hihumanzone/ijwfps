package com.ijwfps.mixin.d12_io.chunk_serialize_direct_nbt;

import com.ijwfps.core.io.DirectChunkSectionNbt;
import com.mojang.serialization.Codec;
import net.minecraft.core.Holder;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.PalettedContainerFactory;
import net.minecraft.world.level.chunk.PalettedContainerRO;
import net.minecraft.world.level.chunk.storage.SerializableChunkData;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Intercepts {@code block_states}, {@code biomes}, and {@code noise_biomes} section codec stores
 * inside {@link SerializableChunkData#write()} to emit byte-identical NBT directly from
 * {@link DirectChunkSectionNbt}, bypassing DFU {@code RecordCodecBuilder}/{@code NbtOps}
 * allocations while leaving all other chunk tags and Fabric Data Attachments untouched (RFC-031).
 */
@Mixin(SerializableChunkData.class)
public abstract class SerializableChunkDataDirectNbtMixin {
    @Shadow
    @Final
    private PalettedContainerFactory containerFactory;

    @SuppressWarnings("unchecked")
    @Redirect(
            method = "write",
            at =
                    @At(
                            value = "INVOKE",
                            target =
                                    "Lnet/minecraft/nbt/CompoundTag;store(Ljava/lang/String;Lcom/mojang/serialization/Codec;Ljava/lang/Object;)V"))
    private <T> void ijwfps$storeSectionDirect(CompoundTag sectionTag, String key, Codec<T> codec, T value) {
        if ("block_states".equals(key) && value instanceof PalettedContainerRO<?> container) {
            CompoundTag encoded = DirectChunkSectionNbt.encodeBlockStates(
                    (PalettedContainerRO<BlockState>) container, this.containerFactory.blockStatesStrategy());
            if (encoded != null) {
                sectionTag.put(key, encoded);
                return;
            }
        } else if ("biomes".equals(key) && value instanceof PalettedContainerRO<?> container) {
            CompoundTag encoded = DirectChunkSectionNbt.encodeBiomes(
                    (PalettedContainerRO<Holder<Biome>>) container, this.containerFactory.biomeStrategy());
            if (encoded != null) {
                sectionTag.put(key, encoded);
                return;
            }
        } else if ("noise_biomes".equals(key) && value instanceof PalettedContainerRO<?> container) {
            CompoundTag encoded = DirectChunkSectionNbt.encodeBiomes(
                    (PalettedContainerRO<Holder<Biome>>) container, this.containerFactory.noiseBiomeStrategy());
            if (encoded != null) {
                sectionTag.put(key, encoded);
                return;
            }
        }
        sectionTag.store(key, codec, value);
    }
}
