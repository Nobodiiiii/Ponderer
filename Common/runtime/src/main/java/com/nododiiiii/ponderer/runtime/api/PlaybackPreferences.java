package com.nododiiiii.ponderer.runtime.api;

import com.nododiiiii.ponderer.runtime.config.RuntimeClientConfig;

import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/** Viewer preference backed by the Lib client config unless a host installs an override. */
public final class PlaybackPreferences {
    private static final BooleanSupplier DEFAULT_READ = RuntimeClientConfig::defaultTextProgress;
    private static final Consumer<Boolean> DEFAULT_SAVE = RuntimeClientConfig::setDefaultTextProgress;
    private static BooleanSupplier textProgress = DEFAULT_READ;
    private static Consumer<Boolean> saveTextProgress = DEFAULT_SAVE;
    private PlaybackPreferences() {}
    public static boolean textProgress() { return textProgress.getAsBoolean(); }
    public static void textProgress(boolean enabled) { saveTextProgress.accept(enabled); }
    public static AutoCloseable install(BooleanSupplier read, Consumer<Boolean> save) {
        textProgress = read;
        saveTextProgress = save;
        return () -> { if (textProgress == read) { textProgress = DEFAULT_READ; saveTextProgress = DEFAULT_SAVE; } };
    }
}
