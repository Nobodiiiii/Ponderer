package com.nododiiiii.ponderer.runtime.viewer;

import com.nododiiiii.ponderer.runtime.config.RuntimeClientConfig;
import com.nododiiiii.ponderer.runtime.ui.RuntimeDialogScreen;
import net.createmod.ponder.foundation.ui.PonderUI;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.toasts.SystemToast;
import net.minecraft.network.chat.Component;

import java.util.List;

public final class PonderPreviewOptions {
    private static final System.Logger LOGGER = System.getLogger("PondererLib/Config");
    private static final SystemToast.SystemToastId TOAST_ID = new SystemToast.SystemToastId(7000);
    private static final String LANG = "ponderer.ui.preview.options.";

    private PonderPreviewOptions() {}

    public static void open(PonderUI source, Runnable refreshControls) {
        new RuntimeDialogScreen(source,
            List.of(text("title")),
            List.of(text("explain_hide"), text("explain_disable"), Component.empty(), text("settings")),
            List.of(
                new RuntimeDialogScreen.Button(text("hide"), dialog -> apply(dialog, refreshControls, false)),
                new RuntimeDialogScreen.Button(text("disable"), dialog -> apply(dialog, refreshControls, true)),
                new RuntimeDialogScreen.Button(text("cancel"), RuntimeDialogScreen::closeToSource)
            )).open();
    }

    private static void apply(RuntimeDialogScreen dialog, Runnable refreshControls, boolean disable) {
        Minecraft client = Minecraft.getInstance();
        String result = disable ? "disabled" : "hidden";
        String details = disable ? "disabled_hint" : "restore_hint";
        try {
            if (disable) {
                if (!RuntimeClientConfig.disablePreview(client.gameDirectory.toPath())) details = "mirror_failed";
            } else {
                RuntimeClientConfig.hidePreviewControls();
            }
        } catch (RuntimeException error) {
            LOGGER.log(System.Logger.Level.ERROR, "Cannot save preview controls", error);
            result = "save_failed";
            details = "restore_hint";
        }
        dialog.closeToSource();
        refreshControls.run();
        client.getToasts().addToast(SystemToast.multiline(client, TOAST_ID, text(result), text(details)));
    }

    private static Component text(String key) {
        return Component.translatable(LANG + key);
    }
}
