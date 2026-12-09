package com.nododiiiii.ponderer.runtime.api;

import com.nododiiiii.ponderer.runtime.config.RuntimeClientConfig;
import com.nododiiiii.ponderer.runtime.spi.PlaybackUiExtension;
import net.createmod.catnip.config.ui.BaseConfigScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;

import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

public final class PlaybackUiExtensions {
    private static final CopyOnWriteArrayList<PlaybackUiExtension> EXTENSIONS = new CopyOnWriteArrayList<>();
    private static final Consumer<Screen> LIB_SETTINGS = parent -> Minecraft.getInstance().setScreen(
        new BaseConfigScreen(parent, "pondererlib").withSpecs(RuntimeClientConfig.SPEC, null, null));
    private static Consumer<Screen> settingsOpener = LIB_SETTINGS;

    private PlaybackUiExtensions() {}
    public static AutoCloseable install(PlaybackUiExtension extension) {
        RuntimeFeatures.require(RuntimeFeature.UI_EXTENSIONS, "PlaybackUiExtensions.install");
        EXTENSIONS.add(extension);
        return () -> EXTENSIONS.remove(extension);
    }
    public static boolean keyPressed(Screen screen, int key, int scanCode, int modifiers) {
        return EXTENSIONS.stream().anyMatch(extension -> extension.keyPressed(screen, key, scanCode, modifiers));
    }

    public static AutoCloseable installSettingsOpener(Consumer<Screen> opener) {
        settingsOpener = opener;
        return () -> {
            if (settingsOpener == opener) settingsOpener = LIB_SETTINGS;
        };
    }

    public static void openSettings(Screen parent) {
        settingsOpener.accept(parent);
    }
}
