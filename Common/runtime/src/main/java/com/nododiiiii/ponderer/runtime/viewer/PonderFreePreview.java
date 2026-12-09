package com.nododiiiii.ponderer.runtime.viewer;

import com.nododiiiii.ponderer.runtime.api.PlaybackInputLocks;
import com.nododiiiii.ponderer.runtime.api.RuntimeOption;
import com.nododiiiii.ponderer.runtime.mixin.PonderUIAccessor;
import com.nododiiiii.ponderer.runtime.ui.RuntimeDialogScreen;
import net.createmod.ponder.enums.PonderGuiTextures;
import net.createmod.ponder.foundation.PonderScene;
import net.createmod.ponder.foundation.ui.PonderButton;
import net.createmod.ponder.foundation.ui.PonderUI;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;

/** Temporary camera controls; the scripted camera and its animation chasers stay untouched. */
public final class PonderFreePreview {
    private static final int BUTTON_GAP = 4;
    // Catnip draws the 20px exit button with a 4px border on each side.
    private static final int EXIT_BUTTON_OUTER_SIZE = 28;

    private final PonderUI ui;
    private PonderSpeedButton button;
    private PonderSpeedButton optionsButton;
    private PonderScene scene;
    private float partialTicks;
    private float originalZoom;
    private float pitch;
    private float yaw;
    private double panX;
    private double panY;
    private int dragButton = -1;
    private boolean textVisible = true;

    public PonderFreePreview(PonderUI ui) {
        this.ui = ui;
    }

    public PonderSpeedButton createButton(@Nullable PonderZoomSlider slider) {
        Component label = Component.translatable("ponderer.ui.preview.pause");
        int width = Minecraft.getInstance().font.width(label) + 20;
        int right = slider == null ? ui.width - PonderTextListWidget.OUTER_RIGHT_PADDING : slider.getBarRight();
        int top = slider == null ? PonderTextListWidget.OUTER_RIGHT_PADDING : slider.getPreviewButtonY();
        button = new PreviewButton(right - PonderSpeedButton.HEIGHT - BUTTON_GAP - width, top, width, label);
        updateButton();
        return button;
    }

    public PonderSpeedButton createOptionsButton(Runnable open) {
        int side = button.getHeight();
        var tooltip = Component.translatable("ponderer.ui.preview.options.tooltip");
        optionsButton = new PonderSpeedButton(ui.width - PonderTextListWidget.OUTER_RIGHT_PADDING - side,
            button.getY(), side, CommonComponents.EMPTY, tooltip, open);
        PonderGuiTextures icon = PonderGuiTextures.ICON_DISABLE;
        float scale = (float) side / EXIT_BUTTON_OUTER_SIZE;
        optionsButton.showing((graphics, x, y) -> {
            var pose = graphics.pose();
            pose.pushPose();
            pose.translate(x + (side - icon.getWidth() * scale) / 2,
                y + (side - icon.getHeight() * scale) / 2, 0);
            pose.scale(scale, scale, 1);
            icon.render(graphics, 0, 0);
            pose.popPose();
        });
        return optionsButton;
    }

    public void clearButtons() {
        button = null;
        optionsButton = null;
    }

    @Nullable
    public static PonderUI currentPonderUi() {
        Screen screen = Minecraft.getInstance().screen;
        if (screen instanceof RuntimeDialogScreen dialog) screen = dialog.source();
        return screen instanceof PonderUI ponder ? ponder : null;
    }

    @Nullable
    static PonderFreePreview find(Screen screen) {
        for (var child : screen.children()) {
            if (child instanceof PonderFreePreview.PreviewButton previewButton) {
                return previewButton.owner();
            }
        }
        return null;
    }

    private final class PreviewButton extends PonderSpeedButton {
        private PreviewButton(int x, int y, int width, Component label) {
            super(x, y, width, label, PonderUiFeaturesAccess.optionEnabled(ui, RuntimeOption.PREVIEW_SHORTCUTS)
                    ? Component.translatable("ponderer.ui.preview.shortcut") : label,
                PonderFreePreview.this::toggle);
        }

        private PonderFreePreview owner() {
            return PonderFreePreview.this;
        }
    }

    public int getTextPanelTop() {
        // The hint row above the button also separates its bottom from the panel's outer border.
        if (button != null && button.visible) return button.getY() + button.getHeight() + PonderSmallHint.getRowHeight(ui);
        for (var child : ui.children()) {
            if (child instanceof PonderZoomSlider slider && slider.visible) return slider.getPreviewButtonY();
        }
        return PonderTextListWidget.OUTER_RIGHT_PADDING;
    }

    public boolean isActive() {
        return scene != null;
    }

    public boolean appliesTo(PonderScene target) {
        return scene == target;
    }

    public boolean isTextVisible() {
        return textVisible;
    }

    public void toggleTextVisibility() {
        if (isActive()) {
            textVisible = !textVisible;
        }
    }

    private boolean canToggle() {
        return PonderUiFeaturesAccess.enhanced(ui) && PonderUiFeaturesAccess.optionEnabled(ui, RuntimeOption.FREE_PREVIEW)
            && !PlaybackInputLocks.isLocked();
    }

    public void toggle() {
        if (isActive()) {
            stop();
        } else if (canToggle()) {
            textVisible = true;
            partialTicks = PonderUI.getPartialTicks();
            originalZoom = ((PonderUiZoomAccess) ui).ponderer$getUserZoom();
            scene = ui.getActiveScene();
            PonderUI.ponderPartialTicksPaused = partialTicks;
            ((PonderUIAccessor) ui).ponderer$setIdentifyMode(true);
            ui.setFocused(null);
            ui.setDragging(false);
            updateButton();
        }
    }

    public void stop() {
        if (!isActive()) {
            return;
        }
        scene.deselect();
        scene = null;
        pitch = yaw = 0;
        panX = panY = 0;
        dragButton = -1;
        PonderUI.ponderPartialTicksPaused = 0;
        ((PonderUiZoomAccess) ui).ponderer$setUserZoom(originalZoom);
        ((PonderUIAccessor) ui).ponderer$setIdentifyMode(false);
        updateButton();
    }

    public void updateButtonVisibility(boolean controlsVisible) {
        if (button == null) return;
        boolean shown = controlsVisible && canToggle();
        button.active = button.visible = shown;
        optionsButton.active = optionsButton.visible = shown;
        if (!shown && (ui.getFocused() == button || ui.getFocused() == optionsButton)) {
            ui.setFocused(null);
            ui.setDragging(false);
        }
    }

    public void tick() {
        if (!isActive()) {
            return;
        }
        if (scene != ui.getActiveScene() || !canToggle()) {
            stop();
            return;
        }
        ((PonderUIAccessor) ui).ponderer$setIdentifyMode(true);
    }

    private void updateButton() {
        if (button != null) {
            button.setLabel(Component.translatable(isActive()
                ? "ponderer.ui.preview.resume" : "ponderer.ui.preview.pause"));
            button.withCustomTheme(isActive() ? PonderButton.COLOR_CLICK : PonderButton.COLOR_IDLE,
                isActive() ? PonderButton.COLOR_CLICK : PonderButton.COLOR_HOVER, null, null);
        }
    }

    public float partialTicks() {
        return partialTicks;
    }

    public void refreshAfterSeek() {
        if (isActive()) {
            // Seeking lands on a whole tick; discard the previous frame's interpolation.
            partialTicks = 0;
            PonderUI.ponderPartialTicksPaused = 0;
        }
    }

    public float pitch() {
        return pitch;
    }

    public float yaw() {
        return yaw;
    }

    public double panX() {
        return panX;
    }

    public double panY() {
        return panY;
    }

    private boolean isOverWidget(double x, double y) {
        return ui.children().stream().anyMatch(child -> !(child instanceof PonderPreviewTooltip)
            && child.isMouseOver(x, y));
    }

    public boolean mouseClicked(double x, double y, int mouseButton) {
        if (!isActive() || y >= ui.height - 80 || isOverWidget(x, y)) return false;
        if (mouseButton != GLFW.GLFW_MOUSE_BUTTON_LEFT && mouseButton != GLFW.GLFW_MOUSE_BUTTON_RIGHT) return false;
        dragButton = mouseButton;
        scene.deselect();
        ui.setFocused(null);
        return true;
    }

    public boolean mouseDragged(int mouseButton, double deltaX, double deltaY) {
        if (!isActive() || dragButton != mouseButton) {
            return false;
        }
        if (mouseButton == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            float basePitch = scene.getTransform().xRotation.getValue(partialTicks);
            pitch = Mth.clamp(basePitch + pitch - (float) deltaY, -89, 89) - basePitch;
            yaw = Mth.wrapDegrees(yaw + (float) deltaX);
        } else {
            panX += deltaX;
            panY += deltaY;
        }
        return true;
    }

    public boolean mouseReleased(int mouseButton) {
        if (dragButton != mouseButton) {
            return false;
        }
        dragButton = -1;
        return true;
    }

    public boolean mouseScrolled(double x, double y, double delta) {
        if (!isActive()) {
            return false;
        }
        if (delta != 0 && (ui.children().stream().anyMatch(child -> child instanceof PonderZoomSlider
            && child.isMouseOver(x, y)) || (y < ui.height - 80 && !isOverWidget(x, y)))) {
            PonderUiZoomAccess zoom = (PonderUiZoomAccess) ui;
            zoom.ponderer$setUserZoom((float) (zoom.ponderer$getUserZoom() * Math.pow(1.1, delta)));
        }
        // Keep scrolling inside preview while it is active.
        return true;
    }

    public void renderControls(GuiGraphics graphics, int mouseX, int mouseY, float partialTicks, float fade) {
        if (button == null) return;
        button.fade().startWithValue(fade);
        optionsButton.fade().startWithValue(fade);
        button.render(graphics, mouseX, mouseY, partialTicks);
        optionsButton.render(graphics, mouseX, mouseY, partialTicks);
    }

    public void renderButtonTooltip(GuiGraphics graphics, int mouseX, int mouseY) {
        if (button == null || !button.visible) return;
        boolean overOptions = optionsButton.isVisible() && optionsButton.isMouseOver(mouseX, mouseY);
        boolean overPause = button.isVisible() && button.isMouseOver(mouseX, mouseY);
        if (!overOptions && !overPause) return;
        String action = isActive() ? "ponderer.ui.preview.resume" : "ponderer.ui.preview.pause";
        boolean shortcuts = PonderUiFeaturesAccess.optionEnabled(ui, RuntimeOption.PREVIEW_SHORTCUTS);
        String title = shortcuts ? "ponderer.ui.preview.shortcut" : action;
        List<Component> lines = overOptions ? List.of(optionsButton.getMessage()) : controlsTooltip(title, textVisible, shortcuts);
        graphics.renderComponentTooltip(ui.getFontRenderer(), lines, mouseX, mouseY);
    }

    public static List<Component> controlsTooltip(boolean textVisible) {
        return controlsTooltip("ponderer.ui.preview.shortcut", textVisible);
    }

    /** Embedded editors provide their own controls independently of the player settings. */
    public static List<Component> controlsTooltip(String titleKey, boolean textVisible) {
        return controlsTooltip(titleKey, textVisible, true);
    }

    private static List<Component> controlsTooltip(String titleKey, boolean textVisible, boolean showTextShortcut) {
        var lines = new ArrayList<Component>();
        lines.add(Component.translatable(titleKey).withStyle(ChatFormatting.WHITE));
        lines.add(Component.translatable("ponderer.ui.preview.rotate").withStyle(ChatFormatting.GRAY));
        lines.add(Component.translatable("ponderer.ui.preview.pan").withStyle(ChatFormatting.GRAY));
        lines.add(Component.translatable("ponderer.ui.preview.zoom").withStyle(ChatFormatting.GRAY));
        if (showTextShortcut)
            lines.add(Component.translatable(textVisible ? "ponderer.ui.preview.hide_text"
                : "ponderer.ui.preview.show_text").withStyle(ChatFormatting.GRAY));
        return lines;
    }
}
