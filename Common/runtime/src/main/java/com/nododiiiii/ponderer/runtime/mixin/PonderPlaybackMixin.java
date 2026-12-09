package com.nododiiiii.ponderer.runtime.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.mojang.blaze3d.systems.RenderSystem;
import com.nododiiiii.ponderer.runtime.api.RuntimeOption;
import com.nododiiiii.ponderer.runtime.render.PonderInterpolationSnapshot;
import com.nododiiiii.ponderer.runtime.viewer.PonderRuntimeZLayers;
import com.nododiiiii.ponderer.runtime.viewer.PonderSpeedButton;
import com.nododiiiii.ponderer.runtime.viewer.PonderUiFeaturesAccess;
import com.nododiiiii.ponderer.runtime.viewer.PonderUiPreviewAccess;
import net.createmod.ponder.foundation.PonderScene;
import net.createmod.ponder.foundation.ui.PonderButton;
import net.createmod.ponder.foundation.ui.PonderProgressBar;
import net.createmod.ponder.foundation.ui.PonderUI;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(PonderUI.class)
public abstract class PonderPlaybackMixin extends Screen {
    @Shadow(remap = false) private PonderButton left;
    @Shadow(remap = false) private PonderButton right;
    @Shadow(remap = false) private PonderButton close;
    @Shadow(remap = false) private int extendedTickLength;
    @Shadow(remap = false) private int extendedTickTimer;
    @Shadow(remap = false) private int skipCooling;
    @Shadow(remap = false) private int finishingFlashWarmup;
    @Shadow(remap = false) private int nextUpWarmup;

    @Unique private double ponderer$playbackSpeed = 1;
    @Unique private PonderSpeedButton ponderer$halfSpeed;
    @Unique private PonderSpeedButton ponderer$normalSpeed;
    @Unique private PonderSpeedButton ponderer$doubleSpeed;
    @Unique private PonderScene ponderer$previousScene;
    @Unique private int ponderer$previousTime;
    @Unique private int ponderer$previousPonderTicks;

    protected PonderPlaybackMixin() {
        super(CommonComponents.EMPTY);
    }

    @Inject(method = "init", at = @At("TAIL"))
    private void ponderer$addSpeedButtons(CallbackInfo ci) {
        if (!PonderUiFeaturesAccess.enhanced(this) || !PonderUiFeaturesAccess.optionEnabled(this, RuntimeOption.PLAYBACK_SPEED)) {
            ponderer$playbackSpeed = 1;
            ponderer$previousScene = null;
            return;
        }
        int buttonY = left.getY() - 18;
        ponderer$halfSpeed = addRenderableWidget(new PonderSpeedButton(left.getX(), buttonY, "0.5x",
            Component.translatable("ponderer.ui.playback.half"), () -> ponderer$selectSpeed(.5)));
        ponderer$normalSpeed = addRenderableWidget(new PonderSpeedButton(close.getX(), buttonY, "1x",
            Component.translatable("ponderer.ui.playback.normal"), () -> ponderer$selectSpeed(1)));
        ponderer$doubleSpeed = addRenderableWidget(new PonderSpeedButton(right.getX(), buttonY, "2x",
            Component.translatable("ponderer.ui.playback.double"), () -> ponderer$selectSpeed(2)));
        // Compensate for the raised widget pass so the next-up speech box stays above these buttons.
        if (RuntimeOption.PLAYER_DEPTH_FIX.enabled()) {
            int buttonZ = PonderRuntimeZLayers.PONDER_TEXT_BASELINE_LAYER - PonderRuntimeZLayers.PONDER_BUTTON_LAYER;
            ponderer$halfSpeed.atZLevel(buttonZ);
            ponderer$normalSpeed.atZLevel(buttonZ);
            ponderer$doubleSpeed.atZLevel(buttonZ);
        }
        ponderer$updateSpeedButtons();
    }

    @Unique
    private void ponderer$selectSpeed(double speed) {
        if (ponderer$playbackSpeed == speed) {
            return;
        }
        ponderer$playbackSpeed = speed;
        extendedTickTimer = 0;
        ponderer$updateSpeedButtons();
    }

    @Unique
    private void ponderer$updateSpeedButtons() {
        ponderer$setSpeedButtonSelected(ponderer$halfSpeed, ponderer$playbackSpeed == .5);
        ponderer$setSpeedButtonSelected(ponderer$normalSpeed, ponderer$playbackSpeed == 1);
        ponderer$setSpeedButtonSelected(ponderer$doubleSpeed, ponderer$playbackSpeed == 2);
    }

    @Unique
    private void ponderer$setSpeedButtonSelected(PonderSpeedButton button, boolean selected) {
        button.withCustomTheme(selected ? PonderButton.COLOR_CLICK : PonderButton.COLOR_IDLE,
            selected ? PonderButton.COLOR_CLICK : PonderButton.COLOR_HOVER, null, null);
    }

    @Inject(method = "renderNextUp", at = @At(value = "INVOKE",
        target = "Lnet/createmod/ponder/foundation/ui/PonderUI;renderSpeechBox(Lnet/minecraft/client/gui/GuiGraphics;IIIIZLnet/createmod/catnip/math/Pointing;Z)V"))
    private void ponderer$writeNextUpBackgroundDepth(GuiGraphics graphics, float partialTicks,
            PonderScene nextScene, CallbackInfo ci) {
        if (!PonderUiFeaturesAccess.enhanced(this) || !PonderUiFeaturesAccess.optionEnabled(this, RuntimeOption.PLAYBACK_SPEED)
            || !RuntimeOption.PLAYER_DEPTH_FIX.enabled()) return;
        // Speech-box geometry is immediate; make it write depth before the lower speed buttons render.
        graphics.flush();
        RenderSystem.enableDepthTest();
    }

    @Inject(method = "renderHoverTooltips", at = @At("TAIL"))
    private void ponderer$renderPlaybackHints(GuiGraphics graphics, int tooltipColor, CallbackInfo ci) {
        if (!PonderUiFeaturesAccess.enhanced(this) || !PonderUiFeaturesAccess.optionEnabled(this, RuntimeOption.PLAYBACK_SPEED)) return;
        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, 500);
        for (PonderSpeedButton button : new PonderSpeedButton[]{ponderer$halfSpeed, ponderer$normalSpeed, ponderer$doubleSpeed}) {
            if (button != null && button.isVisible() && button.isHoveredOrFocused()) {
                graphics.drawCenteredString(Minecraft.getInstance().font, button.getMessage(),
                    button.getX() + button.getWidth() / 2, button.getY() - 14, tooltipColor);
            }
        }
        graphics.pose().popPose();
    }

    @Inject(method = "tick", at = @At("HEAD"))
    private void ponderer$rememberPlaybackTime(CallbackInfo ci) {
        if (!PonderUiFeaturesAccess.enhanced(this)) return;
        if (ponderer$playbackSpeed == 2) {
            ponderer$previousScene = ((PonderUI) (Object) this).getActiveScene();
            ponderer$previousTime = ponderer$previousScene.getCurrentTime();
        }
        if (ponderer$isScrubbing()) ponderer$previousPonderTicks = PonderUI.ponderTicks;
    }

    @ModifyExpressionValue(method = "tick", at = @At(value = "INVOKE",
        target = "Lnet/createmod/ponder/foundation/ui/PonderUI;isComfyReadingEnabled()Z", remap = false))
    private boolean ponderer$applyPlaybackInterval(boolean original) {
        if (!PonderUiFeaturesAccess.enhanced(this) || !PonderUiFeaturesAccess.optionEnabled(this, RuntimeOption.PLAYBACK_SPEED)) return original;
        // Reuse Ponder's extended-tick interpolation for smooth half-speed playback.
        extendedTickLength = ponderer$playbackSpeed == .5 ? 1 : 0;
        return ponderer$playbackSpeed == 1 && original;
    }

    @Redirect(method = "tick", at = @At(value = "INVOKE",
        target = "Lnet/createmod/ponder/foundation/PonderScene;tick()V", remap = false))
    private void ponderer$tickAtPlaybackSpeed(PonderScene scene) {
        if (!PonderUiFeaturesAccess.enhanced(this)) { scene.tick(); return; }
        if (ponderer$isScrubbing()) {
            return;
        }
        if (ponderer$playbackSpeed == 2) {
            PonderInterpolationSnapshot.tickTwice(scene);
            if (scene == ((PonderUI) (Object) this).getActiveScene()) {
                PonderUI.ponderTicks++;
            }
        } else {
            scene.tick();
        }
    }

    @Inject(method = "tick", at = @At("TAIL"))
    private void ponderer$finishPlaybackTick(CallbackInfo ci) {
        if (!PonderUiFeaturesAccess.enhanced(this)) return;
        if (ponderer$isScrubbing()) {
            PonderUI.ponderTicks = ponderer$previousPonderTicks;
            return;
        }
        if (ponderer$playbackSpeed != 2) return;
        PonderScene scene = ((PonderUI) (Object) this).getActiveScene();
        if (scene == ponderer$previousScene
            && ponderer$previousTime < scene.getTotalTime() - 1 && scene.getCurrentTime() >= scene.getTotalTime()) {
            // A double tick can skip the penultimate tick checked by Ponder's completion hints.
            finishingFlashWarmup = 30;
            nextUpWarmup = 50;
        }
    }

    @Unique
    private boolean ponderer$isScrubbing() {
        return isDragging() && getFocused() instanceof PonderProgressBar
            && PonderUiFeaturesAccess.optionEnabled(this, RuntimeOption.TIMELINE_DRAG_SEEK);
    }

    @Inject(method = "getPartialTicks", at = @At("HEAD"), cancellable = true, remap = false)
    private static void ponderer$freezeScrubInterpolation(CallbackInfoReturnable<Float> cir) {
        if (Minecraft.getInstance().screen instanceof PonderUI ui
            && ui.isDragging() && ui.getFocused() instanceof PonderProgressBar && PonderUiFeaturesAccess.enhanced(ui)
            && PonderUiFeaturesAccess.optionEnabled(ui, RuntimeOption.TIMELINE_DRAG_SEEK)) {
            cir.setReturnValue(0f);
        }
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (!PonderUiFeaturesAccess.enhanced(this)) return super.mouseReleased(mouseX, mouseY, button);
        if (PonderUiFeaturesAccess.optionEnabled(this, RuntimeOption.FREE_PREVIEW)
            && ((PonderUiPreviewAccess) this).ponderer$getFreePreview().mouseReleased(button)) {
            return true;
        }
        boolean scrubbing = button == 0 && ponderer$isScrubbing();
        boolean handled = super.mouseReleased(mouseX, mouseY, button);
        if (scrubbing) {
            setFocused(null);
            skipCooling = 0;
            extendedTickTimer = 0;
        }
        return scrubbing || handled;
    }
}
