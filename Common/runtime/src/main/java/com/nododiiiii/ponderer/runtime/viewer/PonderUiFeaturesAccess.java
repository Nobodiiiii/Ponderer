package com.nododiiiii.ponderer.runtime.viewer;

import com.nododiiiii.ponderer.runtime.api.RuntimeOption;

/** Player policy and options are captured when a screen initializes. */
public interface PonderUiFeaturesAccess {
    boolean ponderer$playerEnhanced();

    default boolean ponderer$optionEnabled(RuntimeOption option) { return option.enabled(); }

    static boolean enhanced(Object screen) {
        return screen instanceof PonderUiFeaturesAccess access && access.ponderer$playerEnhanced();
    }

    static boolean optionEnabled(Object screen, RuntimeOption option) {
        return screen instanceof PonderUiFeaturesAccess access ? access.ponderer$optionEnabled(option) : option.enabled();
    }
}
