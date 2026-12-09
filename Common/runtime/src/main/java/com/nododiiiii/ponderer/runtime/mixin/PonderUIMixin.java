package com.nododiiiii.ponderer.runtime.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.nododiiiii.ponderer.runtime.api.PlaybackPreferences;
import com.nododiiiii.ponderer.runtime.api.PlaybackInputLocks;
import com.nododiiiii.ponderer.runtime.api.PlaybackUiExtensions;
import com.nododiiiii.ponderer.runtime.api.PonderSceneViewOffsetAccess;
import com.nododiiiii.ponderer.runtime.api.RuntimeFeature;
import com.nododiiiii.ponderer.runtime.api.RuntimeFeatures;
import com.nododiiiii.ponderer.runtime.api.RuntimeOption;
import com.nododiiiii.ponderer.runtime.config.RuntimeClientConfig;
import com.nododiiiii.ponderer.runtime.viewer.PonderRuntimeZLayers;
import com.nododiiiii.ponderer.runtime.viewer.PonderSmallHint;
import com.nododiiiii.ponderer.runtime.viewer.PonderTextListWidget;
import com.nododiiiii.ponderer.runtime.viewer.PonderUiZoomAccess;
import com.nododiiiii.ponderer.runtime.viewer.PonderUiPreviewAccess;
import com.nododiiiii.ponderer.runtime.viewer.PonderFreePreview;
import com.nododiiiii.ponderer.runtime.viewer.PonderPreviewOptions;
import com.nododiiiii.ponderer.runtime.viewer.PonderZoomSlider;

import net.createmod.catnip.animation.LerpedFloat;
import net.createmod.catnip.gui.element.BoxElement;
import net.createmod.ponder.foundation.PonderScene;
import net.createmod.ponder.foundation.ui.AbstractPonderScreen;
import net.createmod.ponder.foundation.ui.PonderButton;
import net.createmod.ponder.foundation.ui.PonderUI;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.lwjgl.glfw.GLFW;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.Slice;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.EnumSet;

@Mixin(value = PonderUI.class, priority = 1100)
public abstract class PonderUIMixin extends AbstractPonderScreen implements PonderUiZoomAccess, PonderUiPreviewAccess, com.nododiiiii.ponderer.runtime.viewer.PonderUiFeaturesAccess {

    @Shadow(remap = false)
    private PonderButton scan;

    @Shadow(remap = false) @Final
    private LerpedFloat fadeIn;

    @Unique
    private static final ResourceLocation ponderer$settingsIcon =
        ResourceLocation.fromNamespaceAndPath("pondererlib", "textures/gui/settings.png");
    @Unique
    private PonderButton ponderer$settingsButton;

    @Unique private boolean ponderer$enhanced;
    @Unique private EnumSet<RuntimeOption> ponderer$options;

    @Override public boolean ponderer$playerEnhanced() { return ponderer$enhanced; }

    @Override
    public boolean ponderer$optionEnabled(RuntimeOption option) {
        return ponderer$options == null ? option.enabled() : option.enabledIn(ponderer$options);
    }

    @Inject(method = "init", at = @At("HEAD"))
    private void ponderer$capturePlayerPolicy(CallbackInfo ci) {
        ponderer$enhanced = RuntimeFeatures.playerEnabled();
        if (ponderer$options == null) ponderer$options = EnumSet.noneOf(RuntimeOption.class);
        ponderer$options.clear();
        ponderer$options.addAll(RuntimeFeatures.enabledOptions());
        ponderer$previewSpaceHeld = false;
        ponderer$previewResumeHeld = false;
        ponderer$previewTextHeld = false;
        if (!ponderer$enhanced) {
            if (ponderer$freePreview != null) ponderer$freePreview.stop();
            ponderer$zoomSlider = null;
            ponderer$textList = null;
            ponderer$userZoom = 1;
        }
    }

    @Shadow(remap = false)
    protected abstract void replay();

    @Unique
    private float ponderer$userZoom = 1;

    @Unique
    private PonderZoomSlider ponderer$zoomSlider;

    @Unique
    private PonderFreePreview ponderer$freePreview;

    @Unique
    private boolean ponderer$previewSpaceHeld;

    @Unique
    private boolean ponderer$previewResumeHeld;

    @Unique
    private boolean ponderer$previewTextHeld;

    @Override
    public PonderFreePreview ponderer$getFreePreview() {
        if (ponderer$freePreview == null) {
            ponderer$freePreview = new PonderFreePreview((PonderUI) (Object) this);
        }
        return ponderer$freePreview;
    }

    @Override
    public float ponderer$getUserZoom() {
        return ponderer$userZoom;
    }

    @Override
    public void ponderer$setUserZoom(float zoom) {
        ponderer$userZoom = net.minecraft.util.Mth.clamp(zoom, PonderZoomSlider.MIN_ZOOM, PonderZoomSlider.MAX_ZOOM);
        if (ponderer$zoomSlider != null) {
            ponderer$zoomSlider.refreshValue();
        }
    }


    @Unique
    private PonderTextListWidget ponderer$textList;

    protected PonderUIMixin() {
        super();
    }

    @Inject(method = "init", at = @At("TAIL"))
    private void ponderer$addPonderWidgets(CallbackInfo ci) {
        ponderer$addSettingsButton();
        if (!ponderer$enhanced) return;
        PonderUI self = (PonderUI) (Object) this;
        ponderer$zoomSlider = null;
        if (ponderer$freePreview != null) ponderer$freePreview.clearButtons();
        if (ponderer$optionEnabled(RuntimeOption.ZOOM_SLIDER))
            ponderer$zoomSlider = addWidget(new PonderZoomSlider(self));
        if (ponderer$optionEnabled(RuntimeOption.FREE_PREVIEW)) {
            var preview = ponderer$getFreePreview();
            addWidget(preview.createButton(ponderer$zoomSlider));
            addWidget(preview.createOptionsButton(() -> ponderer$openPreviewOptions(self)));
        } else if (ponderer$freePreview != null) {
            ponderer$freePreview.stop();
        }
        ponderer$refreshPreviewControls();
        if (!ponderer$optionEnabled(RuntimeOption.TEXT_PROGRESS_PANEL)) {
            ponderer$textList = null;
            return;
        }
        PonderTextListWidget textList = new PonderTextListWidget(self);
        if (ponderer$textList != null) {
            textList.setPanelVisible(ponderer$textList.isPanelVisible());
        }
        ponderer$textList = textList;
        addWidget(textList);

        // Hijack the Create "comfy reading" button (slowMode): repurpose it as
        // the text-progress panel toggle.
        PonderUIAccessor accessor = (PonderUIAccessor) this;
        PonderButton slowMode = accessor.ponderer$getSlowMode();
        if (slowMode != null) {
            slowMode.withCallback(textList::togglePanel);
        }

    }

    @Unique
    private void ponderer$addSettingsButton() {
        int gap = 8;
        int x = backTrack == null ? 31 : backTrack.getX() + backTrack.getWidth() + gap;
        int y = backTrack == null ? height - 51 : backTrack.getY();

        PonderButton button = new PonderButton(x, y);
        button.showing(PonderUIMixin::ponderer$renderSettingsIcon);
        button
            .withCustomBackground(BoxElement.COLOR_BACKGROUND_FLAT)
            .enableFade(0, 5)
            .fade(1)
            .withCallback(() -> PlaybackUiExtensions.openSettings(this));
        button.setMessage(Component.translatable("ponderer.ui.settings"));
        ponderer$settingsButton = addRenderableWidget(button);

        int firstFreeX = x + button.getWidth() + gap;
        if (scan.getX() < firstFreeX) {
            scan.setX(firstFreeX);
        }
    }

    @Unique
    private static void ponderer$renderSettingsIcon(GuiGraphics graphics, int x, int y) {
        graphics.blit(ponderer$settingsIcon, x, y, 0, 0, 16, 16, 16, 16);
    }

    @Unique
    private void ponderer$openPreviewOptions(PonderUI self) {
        ponderer$previewSpaceHeld = false;
        ponderer$previewResumeHeld = false;
        ponderer$previewTextHeld = false;
        PonderPreviewOptions.open(self, this::ponderer$applyPreviewControls);
    }

    @Unique
    private void ponderer$applyPreviewControls(boolean disabled) {
        if (disabled) {
            ponderer$options.remove(RuntimeOption.FREE_PREVIEW);
            ponderer$options.remove(RuntimeOption.PREVIEW_SHORTCUTS);
            ponderer$options.remove(RuntimeOption.ZOOM_SLIDER);
            if (ponderer$freePreview != null) ponderer$freePreview.stop();
            ponderer$setUserZoom(1);
        }
        ponderer$refreshPreviewControls();
    }

    @Unique
    private void ponderer$refreshPreviewControls() {
        boolean visible = !RuntimeClientConfig.previewControlsHidden();
        if (ponderer$zoomSlider != null) {
            boolean shown = visible && ponderer$optionEnabled(RuntimeOption.ZOOM_SLIDER);
            ponderer$zoomSlider.active = ponderer$zoomSlider.visible = shown;
            if (!shown && getFocused() == ponderer$zoomSlider) {
                setFocused(null);
                setDragging(false);
            }
        }
        if (ponderer$freePreview != null) ponderer$freePreview.updateButtonVisibility(visible);
        if (ponderer$textList != null) ponderer$textList.updateLayout();
    }

    @Inject(method = "renderWindow", at = @At("TAIL"))
    private void ponderer$renderWidgetsOnTop(GuiGraphics graphics, int mouseX, int mouseY, float partialTicks, CallbackInfo ci) {
        if (!ponderer$enhanced || !RuntimeOption.PLAYER_DEPTH_FIX.enabled()) return;
        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, PonderRuntimeZLayers.PONDER_BUTTON_LAYER);
        for (Renderable widget : getRenderables()) {
            widget.render(graphics, mouseX, mouseY, partialTicks);
        }
        graphics.pose().popPose();
    }

    @Override
    protected void renderWindowForeground(GuiGraphics graphics, int mouseX, int mouseY, float partialTicks) {
        super.renderWindowForeground(graphics, mouseX, mouseY, partialTicks);
        if (!ponderer$enhanced) return;
        graphics.pose().pushPose();
        int z = RuntimeOption.PLAYER_DEPTH_FIX.enabled() ? PonderRuntimeZLayers.PONDER_BUTTON_LAYER
            : PonderRuntimeZLayers.PONDER_HOVER_TOOLTIP_BASE;
        graphics.pose().translate(0, 0, z);
        if (ponderer$zoomSlider != null) ponderer$zoomSlider.renderHoverHints(graphics, mouseX, mouseY);
        if (ponderer$freePreview != null) ponderer$freePreview.renderButtonTooltip(graphics, mouseX, mouseY);
        if (ponderer$textList != null) ponderer$textList.renderRowTooltip(graphics, mouseX, mouseY);
        graphics.flush();
        graphics.pose().popPose();
    }

    @Inject(method = "renderWindow", at = @At("HEAD"))
    private void ponderer$updatePreviewHover(GuiGraphics graphics, int mouseX, int mouseY, float partialTicks,
            CallbackInfo ci) {
        if (ponderer$enhanced && ponderer$freePreview != null && ponderer$freePreview.isActive()) {
            ((PonderUIAccessor) this).ponderer$setIdentifyMode(true);
            PonderUI self = (PonderUI) (Object) this;
            self.updateIdentifiedItem(self.getActiveScene());
        }
    }

    @ModifyExpressionValue(method = "mouseClicked", at = @At(value = "INVOKE",
        target = "Lnet/createmod/ponder/foundation/PonderIndex;editingModeActive()Z", remap = false))
    private boolean ponderer$skipPreviewClipboard(boolean original) {
        return original && !(ponderer$enhanced && ponderer$freePreview != null && ponderer$freePreview.isActive());
    }

    @ModifyExpressionValue(method = "renderOverlay", at = @At(value = "FIELD",
        target = "Lnet/createmod/ponder/foundation/ui/PonderUI;identifyMode:Z", ordinal = 0, remap = false))
    private boolean ponderer$keepPreviewTextVisible(boolean original) {
        if (!ponderer$enhanced || ponderer$freePreview == null) return original;
        PonderFreePreview preview = ponderer$freePreview;
        // Only bypass the overlay's early return; keep the paused interpolation below it.
        return original && (!preview.isActive() || !preview.isTextVisible());
    }

    /**
     * Lift every draw inside {@link PonderUI#renderWidgets} above the scene's depth envelope.
     * The scene is rendered at pose-z ≈ 5800 (5000 pose + 800 projection) with geometry
     * extents reaching ~6100. Pushing the pose to {@link PonderRuntimeZLayers#PONDER_TEXT_BASELINE_LAYER}
     * (6500) means all of {@code renderSceneInformation}, the inner {@code renderOverlay} chain
     * (ponder text via TextWindowElement), {@code renderNextUp}, breadcrumbs, tag chips and
     * {@code renderHoverTooltips} land at NDC z below the scene's max NDC z and pass LEQUAL
     * regardless of whether depth-test is on or off at the time of buffer flush.
     */
    @Inject(method = "renderWidgets", at = @At("HEAD"))
    private void ponderer$liftRenderWidgetsAboveScene(GuiGraphics graphics, int mouseX, int mouseY,
            float partialTicks, CallbackInfo ci) {
        if (!ponderer$enhanced) return;
        boolean depthFix = RuntimeOption.PLAYER_DEPTH_FIX.enabled();
        ponderer$renderWidgetsBelowSceneText(graphics, mouseX, mouseY, partialTicks, depthFix);
        if (depthFix) {
            graphics.pose().pushPose();
            graphics.pose().translate(0, 0, PonderRuntimeZLayers.PONDER_TEXT_BASELINE_LAYER);
        }
    }

    @Unique
    private void ponderer$renderWidgetsBelowSceneText(GuiGraphics graphics, int mouseX, int mouseY,
            float partialTicks, boolean depthFix) {
        // These widgets are registered for input only so neither later widget pass redraws them.
        graphics.pose().pushPose();
        if (depthFix) graphics.pose().translate(0, 0, PonderRuntimeZLayers.PONDER_UNDERLAY_LAYER);
        if (ponderer$zoomSlider != null) ponderer$zoomSlider.render(graphics, mouseX, mouseY, partialTicks);
        if (ponderer$freePreview != null) {
            ponderer$freePreview.renderControls(graphics, mouseX, mouseY, partialTicks, fadeIn.getValue(partialTicks));
        }
        if (ponderer$textList != null) ponderer$textList.render(graphics, mouseX, mouseY, partialTicks);
        graphics.flush();
        graphics.pose().popPose();
    }

    @Inject(method = "renderWidgets", at = @At("RETURN"))
    private void ponderer$popRenderWidgetsLift(GuiGraphics graphics, int mouseX, int mouseY,
            float partialTicks, CallbackInfo ci) {
        if (!ponderer$enhanced || !RuntimeOption.PLAYER_DEPTH_FIX.enabled()) return;
        graphics.pose().popPose();
    }

    @Redirect(method = "seekToTime", at = @At(value = "INVOKE",
        target = "Lnet/createmod/ponder/foundation/ui/PonderUI;replay()V", remap = false), remap = false)
    private void ponderer$rewindPreviewForSeek(PonderUI ui) {
        if (ponderer$enhanced && ponderer$freePreview != null && ponderer$freePreview.isActive()) {
            // Rebuild the timeline without replay's preview and camera teardown.
            PonderScene scene = ui.getActiveScene();
            scene.begin();
            ponderer$resetCustomView(scene);
        } else {
            replay();
        }
    }

    @Inject(method = "seekToTime", at = @At("TAIL"), remap = false)
    private void ponderer$freezePreviewAfterSeek(int time, CallbackInfo ci) {
        if (ponderer$enhanced && ponderer$freePreview != null) ponderer$freePreview.refreshAfterSeek();
    }

    @Inject(method = "replay", at = @At("HEAD"), remap = false)
    private void ponderer$stopPreviewOnReplay(CallbackInfo ci) {
        if (ponderer$freePreview != null) ponderer$freePreview.stop();
    }

    @Inject(method = "replay", at = @At("TAIL"), remap = false)
    private void ponderer$resetViewOnReplay(CallbackInfo ci) {
        PonderUI self = (PonderUI) (Object) this;
        ponderer$resetCustomView(self.getActiveScene());
    }

    @Inject(method = "scroll", at = @At("RETURN"), remap = false)
    private void ponderer$resetViewOnScroll(boolean forward, CallbackInfoReturnable<Boolean> cir) {
        if (!cir.getReturnValue()) {
            return;
        }
        if (ponderer$freePreview != null) ponderer$freePreview.stop();
        PonderUI self = (PonderUI) (Object) this;
        ponderer$resetCustomView(self.getActiveScene());
    }

    /**
     * PonderUI eats the scroll wheel for scene navigation before the widget
     * layer sees it. Route scroll to the text list widget first when the cursor
     * is hovering it so users can page through the list.
     */
    @Inject(method = "mouseScrolled", at = @At("HEAD"), cancellable = true)
    private void ponderer$routeScrollToTextList(double mouseX, double mouseY, double scrollX, double scrollY,
            CallbackInfoReturnable<Boolean> cir) {
        if (!ponderer$enhanced) return;
        if (ponderer$textList != null && ponderer$textList.isMouseOver(mouseX, mouseY)) {
            if (ponderer$textList.mouseScrolled(mouseX, mouseY, scrollX, scrollY)) cir.setReturnValue(true);
            return;
        }
        if (ponderer$freePreview != null && ponderer$freePreview.mouseScrolled(mouseX, mouseY, scrollY)) {
            cir.setReturnValue(true);
        }
    }

    @Inject(method = "renderHoverTooltips", at = @At("TAIL"))
    private void ponderer$renderExtraTooltips(GuiGraphics graphics, int tooltipColor, CallbackInfo ci) {
        int tooltipY = this.height - 16;
        PonderButton settings = ponderer$settingsButton;
        if (settings != null && settings.isHoveredOrFocused()) {
            graphics.pose().pushPose();
            graphics.pose().translate(0, 0, 500);
            graphics.drawCenteredString(font, settings.getMessage(), settings.getX() + settings.getWidth() / 2,
                tooltipY, tooltipColor);
            graphics.pose().popPose();
        }

        if (!ponderer$enhanced || ponderer$textList == null) return;
        PonderButton slowMode = ((PonderUIAccessor) this).ponderer$getSlowMode();
        if (slowMode != null && slowMode.isVisible() && slowMode.isHoveredOrFocused()) {
            Component hint = Component.translatable(PlaybackPreferences.textProgress()
                ? "ponderer.ui.text_progress.default_off_hint"
                : "ponderer.ui.text_progress.default_on_hint");
            // Catnip's outer border extends four pixels below the widget bounds.
            int buttonBottom = slowMode.getY() + slowMode.getHeight() + 4;
            PonderSmallHint.render(graphics, hint, slowMode.getX() + 5, buttonBottom, tooltipY, tooltipColor);
        }
    }

    private static void ponderer$resetCustomView(PonderScene scene) {
        if (!RuntimeFeatures.enabled(RuntimeFeature.PLAYER) || !(scene instanceof PonderSceneViewOffsetAccess viewOffset)) {
            return;
        }
        viewOffset.ponderer$resetViewOffset();

        if (scene instanceof PonderSceneAccessor accessor) {
            float defaultScale = viewOffset.ponderer$getDefaultScale();
            if (!Float.isNaN(defaultScale)) {
                accessor.ponderer$setScaleFactor(defaultScale);
            }
        }
        viewOffset.ponderer$setDefaultScale(Float.NaN);
    }

    /**
     * Compute the 0-based occurrence index of the given PonderScene among all scenes
     * with the same ID in the PonderUI's scene list.
     * This is used to disambiguate when multiple packs register scenes with the same ID.
     */

    // ---- Pick mode integration ----

    /**
     * At the START of tick: reset identifyMode to false so the scene ticks
     * normally.
     * PonderUI.tick() checks {@code if (!identifyMode) { activeScene.tick(); }} —
     * if identifyMode
     * is true, the scene freezes and the structure never appears.
     * We set it false here so the scene keeps animating, then re-enable it right
     * before
     * updateIdentifiedItem (see below).
     */
    @Inject(method = "tick", at = @At("HEAD"))
    private void ponderer$tickPlaybackPreview(CallbackInfo ci) {
        if (!ponderer$enhanced) return;
        ponderer$refreshPreviewControls();
        if (ponderer$freePreview != null) ponderer$freePreview.tick();
    }

    /**
     * Right BEFORE updateIdentifiedItem: re-enable identifyMode so that
     * hoveredBlockPos is calculated by the raytrace.
     * After this, identifyMode stays true until the next tick's HEAD resets it.
     * During render (between ticks), identifyMode=true gives a cleaner scene view
     * (no overlays) and enables the native block-highlight tooltip.
     */


    /**
     * Intercept mouse clicks when pick mode is active.
     * Left-click on a block: pick the block's coordinates.
     * Right-click on a block: pick the adjacent block coordinates (block pos + face
     * normal).
     */
    @Inject(method = "mouseClicked", at = @At("HEAD"), cancellable = true)
    private void ponderer$onPickClick(double x, double y, int button, CallbackInfoReturnable<Boolean> cir) {
        if (!ponderer$enhanced) return;
        if (ponderer$zoomSlider != null && ponderer$zoomSlider.mouseClicked(x, y, button)) {
            setFocused(ponderer$zoomSlider);
            setDragging(button == GLFW.GLFW_MOUSE_BUTTON_LEFT);
            cir.setReturnValue(true);
            return;
        }
        if (ponderer$freePreview != null && ponderer$freePreview.mouseClicked(x, y, button)) {
            cir.setReturnValue(true);
            return;
        }
        if (ponderer$textList != null && !PlaybackInputLocks.isLocked()) {
            PonderButton slowMode = ((PonderUIAccessor) this).ponderer$getSlowMode();
            if (button == GLFW.GLFW_MOUSE_BUTTON_RIGHT && slowMode != null
                && slowMode.active && slowMode.visible && slowMode.isVisible() && slowMode.isMouseOver(x, y)) {
                boolean enabled = !PlaybackPreferences.textProgress();
                PlaybackPreferences.textProgress(enabled);
                ponderer$textList.setPanelVisible(enabled);
                slowMode.playDownSound(Minecraft.getInstance().getSoundManager());
                cir.setReturnValue(true);
            }
            return;
        }
    }

    /**
     * Intercept ESC to cancel pick mode and return to the editor.
     */
    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (PlaybackUiExtensions.keyPressed(this, keyCode, scanCode, modifiers)) return true;
        if (!ponderer$enhanced || !ponderer$optionEnabled(RuntimeOption.PREVIEW_SHORTCUTS))
            return super.keyPressed(keyCode, scanCode, modifiers);
        if (keyCode == GLFW.GLFW_KEY_T
            && (ponderer$getFreePreview().isActive() || ponderer$previewTextHeld)) {
            if (!ponderer$previewTextHeld) {
                ponderer$previewTextHeld = true;
                ponderer$getFreePreview().toggleTextVisibility();
            }
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_Q
            && (ponderer$getFreePreview().isActive() || ponderer$previewResumeHeld)) {
            ponderer$previewResumeHeld = true;
            ponderer$getFreePreview().stop();
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_SPACE && !PlaybackInputLocks.isLocked()) {
            if (!ponderer$previewSpaceHeld) {
                ponderer$previewSpaceHeld = true;
                ponderer$getFreePreview().toggle();
            }
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean keyReleased(int keyCode, int scanCode, int modifiers) {
        if (!ponderer$enhanced || !ponderer$optionEnabled(RuntimeOption.PREVIEW_SHORTCUTS))
            return super.keyReleased(keyCode, scanCode, modifiers);
        if (keyCode == GLFW.GLFW_KEY_T && ponderer$previewTextHeld) {
            ponderer$previewTextHeld = false;
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_Q && ponderer$previewResumeHeld) {
            ponderer$previewResumeHeld = false;
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_SPACE && ponderer$previewSpaceHeld) {
            ponderer$previewSpaceHeld = false;
            return true;
        }
        return super.keyReleased(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        return (ponderer$enhanced && ponderer$freePreview != null && ponderer$freePreview.mouseDragged(button, dragX, dragY))
            || super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    /**
     * Render a pick hint overlay to the right of the cursor showing both click
     * coordinates.
     * Styled with opaque background and border matching editor tooltips.
     * Rendered at the highest z-level to avoid being occluded by
     * structures/tooltips.
     */


    /**
     * Fix the "vertical-line cut through the scene midline" bug that surfaces in PonderUI when
     * scenes are zoomed/translated to extreme values (and in any 3D content rendered over the
     * GUI in general).
     *
     * Root cause: PonderUI pairs {@code matrix4f.translate(0,0,800)} (projection) with
     * {@code poseStack.translate(0,0,-800)} (pose). The +800/-800 *cancel out* in clip space —
     * the net depth of the scene is identical to no-translate-at-all. With Mojang's 1.20.1 GUI
     * ortho (zNear=1000, zFar=11000) and the implicit ModelView z-translate of -10000, this lands
     * the scene at NDC z ≈ 0.76, which is right next to GUI widgets / panel backgrounds drawn at
     * pose z = 0 (NDC z = 0.8). LEQUAL depth tests then tie-fail for half the fragments,
     * producing the characteristic "midline cut" — also visible inside Ponder itself at extreme
     * zoom/move.
     *
     * Fix: override just the pose translate, keep the projection translate alone. With pose-z
     * pushed to +5000, the scene lands at NDC z ≈ -0.4 — well separated from anything at pose z=0
     * (NDC 0.8), and still solidly inside [-1, +1] even after the scene's own scale/rotation
     * extents.
     *
     * Only change the Z argument of the translation before the scene's screen parameters
     * are updated, leaving the original call and its other arguments available to other mixins.
     */
    @ModifyArg(method = "renderScene",
        at = @At(value = "INVOKE",
            target = "Lcom/mojang/blaze3d/vertex/PoseStack;translate(FFF)V",
            remap = true),
        slice = @Slice(to = @At(value = "INVOKE",
            target = "Lnet/createmod/ponder/foundation/PonderScene$SceneTransform;updateScreenParams(IID)V",
            remap = false)),
        index = 2, allow = 1)
    private float ponderer$liftSceneOutOfBackgroundDepth(float z) {
        return ponderer$enhanced && RuntimeOption.PLAYER_DEPTH_FIX.enabled() ? 5000.0f : z;
    }

    /**
     * Reset pick state if PonderUI is closed while picking unexpectedly.
     */
    @Inject(method = "removed", at = @At("TAIL"))
    private void ponderer$onRemoved(CallbackInfo ci) {
        if (!ponderer$enhanced) return;
        ponderer$previewSpaceHeld = false;
        ponderer$previewResumeHeld = false;
        ponderer$previewTextHeld = false;
        if (ponderer$freePreview != null) ponderer$freePreview.stop();
    }

    // ---- Pick mode helpers ----

    /**
     * Format a coordinate: if offset is true, display as int+0.5; otherwise just
     * the integer.
     */


    /**
     * Determine which face of a block the camera ray hits, using ray-AABB slab
     * intersection.
     * The ray is computed from the current mouse position via the scene's
     * transform.
     */

}
