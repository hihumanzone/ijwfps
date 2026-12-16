package com.ijwfps.mixin.lighting;

import com.ijwfps.core.light.IjwfpsPersistentLightMapAccess;
import com.ijwfps.core.light.IjwfpsSkyTopSectionsAccess;
import com.ijwfps.core.light.PersistentTopSectionsMap;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.world.level.chunk.DataLayer;
import net.minecraft.world.level.lighting.SkyLightSectionStorage;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Replaces both {@code map.clone()} and {@code topSections.clone()} in
 * {@link SkyLightSectionStorage.SkyDataLayerStorageMap#copy()} with 8x8 structural-sharing
 * snapshots ({@code V3-D1}).
 */
@Mixin(SkyLightSectionStorage.SkyDataLayerStorageMap.class)
public abstract class SkyDataLayerStorageMapMixin implements IjwfpsSkyTopSectionsAccess {
    @Shadow
    private int currentLowestY;

    @Shadow
    @Final
    private Long2IntOpenHashMap topSections;

    @Unique
    private PersistentTopSectionsMap ijwfps$persistentTopSections;

    @Redirect(
        method = "<init>",
        at = @At(
            value = "INVOKE",
            target = "Lit/unimi/dsi/fastutil/longs/Long2IntOpenHashMap;defaultReturnValue(I)V",
            remap = false
        )
    )
    private void ijwfps$skipDummyTopDefault(Long2IntOpenHashMap instance, int defaultValue) {
        if (instance != IjwfpsPersistentLightMapAccess.EMPTY_DUMMY_TOP_SECTIONS) {
            instance.defaultReturnValue(defaultValue);
        }
    }

    @Inject(method = "<init>", at = @At("TAIL"))
    private void ijwfps$initPersistentTopSections(
        Long2ObjectOpenHashMap<DataLayer> layers,
        Long2IntOpenHashMap topSections,
        int currentLowestY,
        CallbackInfo ci
    ) {
        if (topSections == IjwfpsPersistentLightMapAccess.EMPTY_DUMMY_TOP_SECTIONS) {
            this.ijwfps$persistentTopSections = null;
        } else {
            this.ijwfps$persistentTopSections =
                PersistentTopSectionsMap.fromFastutil(topSections, currentLowestY);
        }
    }

    @Override
    public PersistentTopSectionsMap ijwfps$getPersistentTopSections() {
        return this.ijwfps$persistentTopSections;
    }

    @Override
    public void ijwfps$setPersistentTopSections(PersistentTopSectionsMap topSections) {
        this.ijwfps$persistentTopSections = topSections;
    }

    @Override
    public int ijwfps$getCurrentLowestY() {
        return this.currentLowestY;
    }

    @Override
    public void ijwfps$setCurrentLowestY(int currentLowestY) {
        this.currentLowestY = currentLowestY;
    }

    /**
     * @author IJWFPS
     * @reason Structural-sharing light map and sky top-sections snapshot (V3-D1).
     */
    @Overwrite
    public SkyLightSectionStorage.SkyDataLayerStorageMap copy() {
        SkyLightSectionStorage.SkyDataLayerStorageMap snapshot =
            new SkyLightSectionStorage.SkyDataLayerStorageMap(
                IjwfpsPersistentLightMapAccess.EMPTY_DUMMY_LAYERS,
                IjwfpsPersistentLightMapAccess.EMPTY_DUMMY_TOP_SECTIONS,
                this.currentLowestY
            );
        ((IjwfpsPersistentLightMapAccess) (Object) snapshot).ijwfps$setPersistentMap(
            ((IjwfpsPersistentLightMapAccess) (Object) this).ijwfps$getPersistentMap().snapshot()
        );
        ((IjwfpsSkyTopSectionsAccess) (Object) snapshot).ijwfps$setPersistentTopSections(
            this.ijwfps$persistentTopSections.snapshot()
        );
        return snapshot;
    }
}
