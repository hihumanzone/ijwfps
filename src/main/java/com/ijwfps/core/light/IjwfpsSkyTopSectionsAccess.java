package com.ijwfps.core.light;

/**
 * Accessor bridge exposing structural-sharing {@link PersistentTopSectionsMap} and
 * {@code currentLowestY} on {@code SkyLightSectionStorage.SkyDataLayerStorageMap} ({@code V3-D1}).
 */
public interface IjwfpsSkyTopSectionsAccess {
    PersistentTopSectionsMap ijwfps$getPersistentTopSections();

    void ijwfps$setPersistentTopSections(PersistentTopSectionsMap topSections);

    int ijwfps$getCurrentLowestY();

    void ijwfps$setCurrentLowestY(int currentLowestY);
}
