package com.nododiiiii.ponderer.application.ui;

import com.nododiiiii.ponderer.runtime.ui.RuntimeDialogScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import javax.annotation.Nonnull;
import java.util.List;
import java.util.function.Consumer;

public class PondererDialogScreen extends RuntimeDialogScreen implements PondererUiScaling.ScaledScreen {

    public record DialogButton(Component label, Consumer<PondererDialogScreen> action) {
    }

    public PondererDialogScreen(@Nonnull Screen source,
                                List<Component> titleLines,
                                List<Component> bodyLines,
                                List<DialogButton> buttons) {
        super(source, titleLines, bodyLines, buttons.stream()
            .map(button -> new Button(button.label(), dialog -> button.action().accept((PondererDialogScreen) dialog)))
            .toList());
    }

    public static DialogButton button(Component label, Consumer<PondererDialogScreen> action) {
        return new DialogButton(label, action);
    }

    public static DialogButton closeButton(Component label) {
        return button(label, PondererDialogScreen::closeToSource);
    }

    public static void confirm(Screen source, List<Component> title, List<Component> body, Consumer<Boolean> action) {
        new PondererDialogScreen(source, title, body, List.of(
            button(Component.translatable("ponderer.ui.confirm"), dialog -> {
                dialog.closeToSource();
                action.accept(true);
            }),
            button(Component.translatable("ponderer.ui.cancel"), dialog -> {
                dialog.closeToSource();
                action.accept(false);
            }))) {
            @Override
            public void onClose() {
                super.onClose();
                action.accept(false);
            }
        }.open();
    }
}
