package com.ijwfps.mixin.world;

import com.ijwfps.core.entity.IjwfpsEntityFlagBridge;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Unique;

/**
 * Stores cached shared glowing bit on {@link Entity} and fast-paths {@link Entity#isCurrentlyGlowing()}
 * using direct widened field checks.
 */
@Mixin(Entity.class)
public abstract class EntityGlowingFastMixin implements IjwfpsEntityFlagBridge {
    @Unique
    private boolean ijwfps$clientGlowing;

    @Override
    public void ijwfps$setClientGlowingFlag(boolean glowing) {
        this.ijwfps$clientGlowing = glowing;
    }

    @Override
    public boolean ijwfps$clientGlowingFlag() {
        return this.ijwfps$clientGlowing;
    }

    /**
     * @author IJWFPS
     * @reason Read cached client glowing flag directly instead of virtual level + SynchedEntityData lookups.
     */
    @Overwrite
    public boolean isCurrentlyGlowing() {
        Entity self = (Entity) (Object) this;
        return self.level.isClientSide ? this.ijwfps$clientGlowing : self.hasGlowingTag;
    }
}
