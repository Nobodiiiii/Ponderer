package com.nododiiiii.ponderer.runtime.viewer;

import com.nododiiiii.ponderer.runtime.config.RuntimeClientConfig;
import com.nododiiiii.ponderer.runtime.ui.RuntimeDialogScreen;
import net.createmod.ponder.foundation.ui.PonderUI;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.toasts.SystemToast;
import net.minecraft.network.chat.Component;

import javax.annotation.Nullable;
import java.util.List;
import java.util.function.Consumer;

public final class PonderPreviewOptions {
    private static final System.Logger LOGGER = System.getLogger("PondererLib/Config");
    private static final SystemToast.SystemToastId TOAST_ID = new SystemToast.SystemToastId(7000);
    private static final String LANG = "ponderer.ui.preview.options.";

    private PonderPreviewOptions() {}

    public static void open(PonderUI source, Consumer<Boolean> refreshControls) {
        new RuntimeDialogScreen(source,
            List.of(text("title")),
            List.of(text("explain_hide"), text("explain_disable"), Component.empty(), textWithMenuKey("settings")),
            List.of(
                new RuntimeDialogScreen.Button(text("hide"), dialog -> apply(dialog, refreshControls, false)),
                new RuntimeDialogScreen.Button(text("disable"), dialog -> apply(dialog, refreshControls, true)),
                new RuntimeDialogScreen.Button(text("cancel"), RuntimeDialogScreen::closeToSource)
            )).open();
    }

    private static void apply(RuntimeDialogScreen dialog, Consumer<Boolean> refreshControls, boolean disable) {
        Minecraft client = Minecraft.getInstance();
        String result = disable ? "disabled" : "hidden";
        Component details;
        boolean disabled = false;
        try {
            if (disable) {
                details = RuntimeClientConfig.disablePreview(client.gameDirectory.toPath())
                    ? textWithMenuKey("disabled_hint") : text("mirror_failed");
                disabled = true;
            } else {
                RuntimeClientConfig.hidePreviewControls();
                details = textWithMenuKey("restore_hint");
            }
        } catch (RuntimeException error) {
            LOGGER.log(System.Logger.Level.ERROR, "Cannot save preview controls", error);
            result = "save_failed";
            details = textWithMenuKey("restore_hint");
        }
        dialog.closeToSource();
        refreshControls.accept(disabled);
        client.getToasts().addToast(SystemToast.multiline(client, TOAST_ID, text(result), details));
    }

    private static Component textWithMenuKey(String key) {
        Component keyText = menuKey();
        return keyText == null ? text(key) : Component.translatable(LANG + key + "_key", keyText);
    }

    @Nullable
    private static Component menuKey() {
        Minecraft client = Minecraft.getInstance();
        if (client == null || client.options == null || client.options.keyMappings == null) return null;
        for (var mapping : client.options.keyMappings) {
            if (mapping != null && "key.ponderer.open_function_page".equals(mapping.getName())) {
                return mapping.isUnbound() ? null : mapping.getTranslatedKeyMessage();
            }
        }
        return null;
    }

    private static Component text(String key) {
        return Component.translatable(LANG + key);
    }
}
