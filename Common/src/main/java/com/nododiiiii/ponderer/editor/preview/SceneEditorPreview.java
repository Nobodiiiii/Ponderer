package com.nododiiiii.ponderer.editor.preview;

import com.nododiiiii.ponderer.runtime.viewer.PonderFreePreview;
import com.nododiiiii.ponderer.runtime.interfaces.host.InterfaceHost;
import com.nododiiiii.ponderer.runtime.viewer.UiAnchorCoords;
import com.nododiiiii.ponderer.runtime.viewer.UiAnchorViewport;
import com.nododiiiii.ponderer.runtime.viewer.PonderProgressBarAccess;
import com.nododiiiii.ponderer.runtime.viewer.PonderRuntimeZLayers;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.logging.LogUtils;
import com.nododiiiii.ponderer.runtime.mixin.PonderSceneAccessor;
import com.nododiiiii.ponderer.runtime.mixin.RenderSystemShaderLightsAccessor;
import com.nododiiiii.ponderer.scene.DslScene;
import com.nododiiiii.ponderer.runtime.render.PonderRenderCache;
import com.nododiiiii.ponderer.runtime.api.PonderSceneViewOffsetAccess;
import com.nododiiiii.ponderer.runtime.api.PlaybackExecutionContext;
import com.nododiiiii.ponderer.runtime.api.RuntimeOption;
import com.nododiiiii.ponderer.support.ui.ScreenTooltipBoxWidget;
import net.createmod.catnip.animation.LerpedFloat;
import net.createmod.catnip.gui.element.DelegatedStencilElement;
import net.createmod.catnip.gui.widget.BoxWidget;
import net.createmod.catnip.outliner.AABBOutline;
import net.createmod.catnip.render.DefaultSuperRenderTypeBuffer;
import net.createmod.ponder.api.element.WorldSectionElement;
import net.createmod.ponder.enums.PonderGuiTextures;
import net.createmod.ponder.foundation.PonderScene;
import net.createmod.ponder.foundation.element.WorldSectionElementImpl;
import net.createmod.ponder.foundation.ui.PonderProgressBar;
import net.createmod.ponder.foundation.ui.PonderUI;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.glfw.GLFW;

import javax.annotation.Nullable;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/** Scene rendering with paused seeking, timeline playback and bounded step previews. */
public final class SceneEditorPreview implements AutoCloseable {
    private static final Vector3f LIGHT_0 = new Vector3f(.4f, -1, .7f).normalize();
    private static final Vector3f LIGHT_1 = new Vector3f(-.4f, -.5f, .7f).normalize();
    private static final int PROGRESS_GAP = 4;
    private static final int PROGRESS_FOOTPRINT = 26;
    private static final float OVERLAY_SCALE = .8f;
    // Match the original view after two upward wheel steps (1.1 * 1.1).
    private static final float DEFAULT_ZOOM = 1.21f;
    // TextWindowElement uses the rightmost quarter of its screen, capped at 180 pixels.
    private static final int MIN_OVERLAY_LAYOUT_WIDTH = 180 * 4;

    public record ViewState(float pitch, float yaw, float zoom, double panX, double panY, boolean textVisible) {}

    public enum PointPickMode { FACE_CENTER, BLOCK, ADJACENT_BLOCK }

    private record PointPick(PointPickMode mode, Consumer<Vec3> onPicked) {}
    private record PointPickResult(Vec3 point, Direction face, WorldSectionElement section) {}
    private record SectionHit(WorldSectionElement section, BlockHitResult hit, float depth) {}
    private record UiPickViewport(UiAnchorViewport.Rect rect, double originX, double originY) {}

    @Nullable private PreviewPonderUI ponder;
    @Nullable private PonderProgressBar progressBar;
    private List<Integer> stepTicks = List.of();
    private boolean playing;
    private int pendingListTick = -1;
    private int x, y, width, height;
    private float pitch, yaw, zoom = DEFAULT_ZOOM;
    private double panX, panY;
    private int dragButton = -1;
    private boolean scrubbing;
    private final Runnable onTimelinePositionChanged;
    private long playbackTickStart = -1;
    private float frozenPartialTick = 1;
    private boolean textVisible = true;
    private boolean textKeyHeld;
    @Nullable private PointPick pointPick;
    @Nullable private PointPickResult hoveredPoint;
    @Nullable private Consumer<Vec3> uiPointPick;
    @Nullable private UiPickViewport uiPickViewport;
    private float renderedPartialTick = 1;
    private final LerpedFloat renderPitch = LerpedFloat.angular();
    private final LerpedFloat renderYaw = LerpedFloat.angular();
    private final ScreenTooltipBoxWidget resetButton;
    @Nullable private ScreenTooltipBoxWidget playbackButton;
    @Nullable private ScreenTooltipBoxWidget previewButton;
    private final AABBOutline pointPickOutline = new AABBOutline(new AABB(0, 0, 0, 1, 1, 1));
    private final AABBOutline pointPickBorderOutline = new AABBOutline(new AABB(0, 0, 0, 1, 1, 1));

    public SceneEditorPreview() {
        this(() -> {});
    }

    public SceneEditorPreview(Runnable onTimelinePositionChanged) {
        this.onTimelinePositionChanged = onTimelinePositionChanged;
        com.nododiiiii.ponderer.editor.api.EditorResources.track(this);
        pointPickOutline.getParams().lineWidth(1 / 48f).colored(0xFFFFFF).disableLineNormals();
        pointPickBorderOutline.getParams().lineWidth(1 / 24f).colored(0x000000).disableLineNormals();
        resetButton = new ScreenTooltipBoxWidget(0, 0, 24, 24);
        resetButton.withPadding(4, 4).withCallback(this::resetView);
        resetButton.setMessage(Component.translatable("ponderer.ui.preview.reset"));
        resetButton.showingElement(PonderGuiTextures.ICON_PONDER_REPLAY.asStencil()
            .withElementRenderer(BoxWidget.gradientFactory.apply(resetButton)));
    }

    public void setStepPreviewAction(Runnable action) {
        previewButton = new ScreenTooltipBoxWidget(0, 0, 24, 24);
        previewButton.withPadding(4, 4).withCallback(action);
        previewButton.setMessage(Component.translatable("ponderer.ui.step_editor.preview"));
        previewButton.showingElement(PonderGuiTextures.ICON_PONDER_RIGHT.asStencil()
            .withElementRenderer(BoxWidget.gradientFactory.apply(previewButton)));
    }

    public void enablePlaybackControl() {
        playbackButton = new ScreenTooltipBoxWidget(0, 0, 24, 24);
        playbackButton.withPadding(4, 4).withCallback(this::togglePlayback);
        playbackButton.showingElement(new DelegatedStencilElement()
            .withStencilRenderer((graphics, width, height, alpha) -> {
                if (playing) {
                    int centerX = width / 2;
                    int centerY = height / 2;
                    graphics.fill(centerX - 5, centerY - 5, centerX - 2, centerY + 5, 0xFFFFFFFF);
                    graphics.fill(centerX + 2, centerY - 5, centerX + 5, centerY + 5, 0xFFFFFFFF);
                } else {
                    PonderGuiTextures.ICON_PONDER_RIGHT.render(graphics, (width - 16) / 2, (height - 16) / 2);
                }
            })
            .withElementRenderer(BoxWidget.gradientFactory.apply(playbackButton))
            .withBounds(16, 16));
    }

    private void togglePlayback() {
        if (ponder == null) return;
        if (playing) {
            playing = false;
            if (playbackTickStart >= 0) {
                frozenPartialTick = Mth.clamp((Util.getMillis() - playbackTickStart) / 50f, 0, 1);
                playbackTickStart = -1;
            }
            return;
        }
        cancelPointPick();
        scrubbing = false;
        dragButton = -1;
        PonderScene scene = ponder.getActiveScene();
        boolean replay = pendingListTick < 0 && scene.isFinished();
        int target = pendingListTick >= 0 ? pendingListTick : (replay ? 0 : scene.getCurrentTime());
        ponder.seekToTime(target);
        pendingListTick = -1;
        playing = true;
        if (replay) onTimelinePositionChanged.run();
    }

    public ViewState viewState() {
        return new ViewState(pitch, yaw, zoom, panX, panY, textVisible);
    }

    public void restoreView(ViewState state) {
        pitch = state.pitch();
        yaw = state.yaw();
        zoom = state.zoom();
        panX = state.panX();
        panY = state.panY();
        textVisible = state.textVisible();
    }

    private void resetView() {
        pitch = yaw = 0;
        zoom = DEFAULT_ZOOM;
        panX = panY = 0;
        dragButton = -1;
    }

    public void layoutOnLeft(int screenWidth, int screenHeight) {
        int previewHeight = Math.max(1, screenHeight * 3 / 5);
        setBounds(0, (screenHeight - previewHeight) / 2, screenWidth * 2 / 5, previewHeight);
    }

    public Rect2i occupiedArea() {
        return new Rect2i(x, y, width, height + PROGRESS_FOOTPRINT);
    }

    public boolean load(DslScene definition, int segmentIndex) {
        PointPick pendingPick = pointPick;
        Consumer<Vec3> pendingUiPick = uiPointPick;
        close();
        com.nododiiiii.ponderer.editor.api.EditorResources.track(this);
        try {
            var compiled = com.nododiiiii.ponderer.application.api.RuntimeAccess.engineFor(definition).compile(
                new com.nododiiiii.ponderer.runtime.api.CompileRequest(com.nododiiiii.ponderer.scene.SceneSnapshot.of(definition), segmentIndex));
            if (compiled == null) return false;
            ponder = new PreviewPonderUI(compiled.scene(), compiled.playback());
            ponder.width = width;
            ponder.height = height;
            progressBar = new PonderProgressBar(ponder, 0, 0, 1, 1);
            stepTicks = List.copyOf(compiled.stepTicks());
            seekStep(0);
            layoutProgressBar();
            pointPick = pendingPick;
            uiPointPick = pendingUiPick;
            return true;
        } catch (RuntimeException e) {
            close();
            LogUtils.getLogger().warn("Unable to compile scene editor preview for {} segment {}", definition.id, segmentIndex, e);
            return false;
        }
    }

    public void setBounds(int x, int y, int width, int height) {
        this.x = x;
        this.y = y;
        this.width = Math.max(1, width);
        this.height = Math.max(1, height);
        if (ponder != null) {
            ponder.width = this.width;
            ponder.height = this.height;
        }
        resetButton.setX(x + this.width - resetButton.getWidth() - 4);
        resetButton.setY(y + 4);
        if (playbackButton != null) {
            playbackButton.setX(resetButton.getX() - playbackButton.getWidth() - 4);
            playbackButton.setY(resetButton.getY());
        }
        if (previewButton != null) {
            previewButton.setX((playbackButton == null ? resetButton.getX() : playbackButton.getX())
                - previewButton.getWidth() - 4);
            previewButton.setY(resetButton.getY());
        }
        layoutProgressBar();
    }

    private void layoutProgressBar() {
        if (progressBar == null) return;
        int barWidth = Math.max(1, Math.round((width - 24) * .8f));
        progressBar.setX(x + (width - barWidth) / 2);
        progressBar.setY(y + height + PROGRESS_GAP);
        progressBar.setWidth(barWidth);
    }

    public void tick() {
        if (playing && ponder != null) {
            PonderScene scene = ponder.getActiveScene();
            int previousStep = ponder.playback.isPreviewingStep() ? -1 : stepAtCursor();
            InterfaceHost.advancePreview(scene,
                () -> PlaybackExecutionContext.runWithFrameTime(scene.getCurrentTime(), 0, scene::tick));
            playbackTickStart = Util.getMillis();
            frozenPartialTick = 1;
            if (ponder.playback.isStepComplete() || scene.isFinished()) {
                playing = false;
            }
            if (previousStep >= 0 && stepAtCursor() != previousStep) onTimelinePositionChanged.run();
        }
        if (ponder != null && com.nododiiiii.ponderer.runtime.api.RuntimeFeatures.interfacesEnabled()) {
            InterfaceHost.tickPreview(ponder.getActiveScene());
        }
        if (progressBar != null) progressBar.tick();
        resetButton.tick();
        if (playbackButton != null) playbackButton.tick();
        if (previewButton != null) previewButton.tick();
    }

    public void playStep(int index) {
        if (ponder == null || index < 0 || index >= stepTicks.size()) return;
        cancelPointPick();
        pendingListTick = -1;
        scrubbing = false;
        dragButton = -1;
        ponder.seekToTime(Math.max(0, stepTicks.get(index) - 1));
        ponder.playback.previewStep(index);
        playbackTickStart = -1;
        frozenPartialTick = 1;
        playing = true;
    }

    public int stepAtCursor() {
        int tick = ponder == null ? 0 : ponder.getActiveScene().getCurrentTime();
        int step = 0;
        for (int i = 0; i < stepTicks.size(); i++) {
            if (stepTicks.get(i) > tick) break;
            step = i;
        }
        return step;
    }

    public void seekStep(int index) {
        playing = false;
        if (!scrubbing && index >= 0 && index < stepTicks.size()) {
            // Scroll events in the same frame replace one pending seek; never queue replays.
            pendingListTick = stepTicks.get(index);
        }
    }

    public boolean isScrubbing() { return scrubbing; }

    public boolean startPointPick(PointPickMode mode, Consumer<Vec3> onPicked) {
        if (ponder == null) return false;
        cancelPointPick();
        playing = false;
        pointPick = new PointPick(mode, onPicked);
        dragButton = -1;
        return true;
    }

    public boolean startUiPointPick(Consumer<Vec3> onPicked) {
        if (ponder == null) return false;
        cancelPointPick();
        playing = false;
        textVisible = true;
        uiPointPick = onPicked;
        dragButton = -1;
        return true;
    }

    public boolean cancelPointPick() {
        if (pointPick == null && uiPointPick == null) return false;
        pointPick = null;
        uiPointPick = null;
        hoveredPoint = null;
        if (ponder != null) ponder.getActiveScene().deselect();
        return true;
    }

    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTicks) {
        if (ponder == null) {
            graphics.drawCenteredString(Minecraft.getInstance().font,
                Component.translatable("ponderer.ui.scene_editor.preview_unavailable"),
                x + width / 2, y + height / 2, 0xAAAAAA);
            renderButtons(graphics, mouseX, mouseY, partialTicks);
            return;
        }
        if (pendingListTick >= 0) {
            ponder.seekToTime(pendingListTick);
            // A paused seek shows the destination, rather than replaying its interpolation.
            // Native fades can retain an old previous value after their instruction has finished.
            playbackTickStart = -1;
            frozenPartialTick = 1;
            pendingListTick = -1;
        }
        float scenePartialTick = playbackTickStart < 0 ? frozenPartialTick
            : Mth.clamp((Util.getMillis() - playbackTickStart) / 50f, 0, 1);
        renderedPartialTick = scenePartialTick;
        hoveredPoint = findPoint(mouseX, mouseY);
        renderScene(graphics, mouseX, mouseY, scenePartialTick);
        renderUiPointPick(graphics, mouseX, mouseY);
        // Use the native widget unchanged, including its keyframe markers and drag/snap mixin.
        progressBar.render(graphics, mouseX, mouseY, partialTicks);
        renderButtons(graphics, mouseX, mouseY, partialTicks);
    }

    private void renderButtons(GuiGraphics graphics, int mouseX, int mouseY, float partialTicks) {
        graphics.pose().pushPose();
        try {
            graphics.pose().translate(0, 0, PonderRuntimeZLayers.PONDER_BUTTON_LAYER + 500);
            resetButton.render(graphics, mouseX, mouseY, partialTicks);
            if (playbackButton != null) {
                playbackButton.active = ponder != null;
                playbackButton.render(graphics, mouseX, mouseY, partialTicks);
            }
            if (previewButton != null) previewButton.render(graphics, mouseX, mouseY, partialTicks);
        } finally {
            graphics.pose().popPose();
        }
    }

    public void renderTooltip(GuiGraphics graphics, int mouseX, int mouseY) {
        if (previewButton != null && previewButton.isMouseOver(mouseX, mouseY)) {
            renderControlTooltip(graphics, mouseX, mouseY,
                List.of(Component.translatable("ponderer.ui.step_editor.preview")));
            return;
        }
        if (ponder == null) return;
        if ((pointPick != null || uiPointPick != null) && containsModel(mouseX, mouseY) && !isOverControls(mouseX, mouseY)) {
            var lines = new java.util.ArrayList<Component>();
            lines.add(Component.translatable("ponderer.ui.pick.preview.hint"));
            Vec3 point = uiPointPick == null ? hoveredPoint == null ? null : hoveredPoint.point()
                : findUiPoint(mouseX, mouseY);
            if (point != null) {
                lines.add(Component.literal(String.format(Locale.ROOT, "[ %s, %s, %s ]",
                    formatCoordinate(point.x), formatCoordinate(point.y), formatCoordinate(point.z))));
            }
            graphics.flush();
            graphics.pose().pushPose();
            try {
                RenderSystem.disableDepthTest();
                graphics.pose().translate(0, 0, PonderRuntimeZLayers.PONDER_BUTTON_LAYER + 800);
                graphics.renderComponentTooltip(Minecraft.getInstance().font, lines, mouseX, mouseY);
                graphics.flush();
            } finally {
                graphics.pose().popPose();
            }
            return;
        }
        if (!resetButton.isMouseOver(mouseX, mouseY)) return;
        renderControlTooltip(graphics, mouseX, mouseY,
            PonderFreePreview.controlsTooltip("ponderer.ui.preview.reset", textVisible));
    }

    private void renderControlTooltip(GuiGraphics graphics, int mouseX, int mouseY, List<Component> lines) {
        graphics.flush();
        graphics.pose().pushPose();
        try {
            RenderSystem.disableDepthTest();
            graphics.pose().translate(0, 0, PonderRuntimeZLayers.PONDER_BUTTON_LAYER + 800);
            graphics.renderComponentTooltip(Minecraft.getInstance().font, lines, mouseX, mouseY);
            graphics.flush();
        } finally {
            graphics.pose().popPose();
        }
    }

    private void renderScene(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        uiPickViewport = null;
        Minecraft mc = Minecraft.getInstance();
        PonderScene scene = ponder.getActiveScene();
        var transform = scene.getTransform();
        var originalPitch = transform.xRotation;
        var originalYaw = transform.yRotation;
        var view = (PonderSceneViewOffsetAccess) scene;
        PreviewScale previewScale = new PreviewScale(scene);
        boolean scaleOverride = view.ponderer$isScaleOverrideActive();
        graphics.flush();
        Vector3f[] lights = RenderSystemShaderLightsAccessor.ponderer$getShaderLightDirections();
        Vector3f light0 = new Vector3f(lights[0]), light1 = new Vector3f(lights[1]);
        var previousCamera = mc.cameraEntity;
        var pose = graphics.pose();
        graphics.enableScissor(x, y, x + width, y + height);
        boolean sceneScissor = true;
        pose.pushPose();
        try {
            RenderSystem.enableDepthTest();
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            RenderSystem.setupLevelDiffuseLighting(LIGHT_0, LIGHT_1);
            // Temporarily share the native transform with both the structure and text anchors.
            // Restore the scripted chasers and scale afterward so seeking stays deterministic.
            applyPreviewTransform(scene, partialTick, previewScale);
            pose.translate(x, y, 0);
            pose.pushPose();
            try {
                pose.translate(0, 0, 4800);
                transform.apply(pose, partialTick);
                transform.updateSceneRVE(partialTick);
                var buffer = DefaultSuperRenderTypeBuffer.getInstance();
                PlaybackExecutionContext.runWithFrameTime(scene.getCurrentTime(), partialTick,
                    () -> scene.renderScene(buffer, graphics, partialTick));
                buffer.draw();
                renderPointPick(graphics, partialTick);
                if (pointPick != null) renderEditingCoordinates(graphics, scene);
            } finally {
                pose.popPose();
            }
            graphics.flush();
            boolean hasInterface = com.nododiiiii.ponderer.runtime.api.RuntimeFeatures.interfacesEnabled()
                && InterfaceHost.sessionOf(scene) != null;
            if (!hasInterface) {
                graphics.disableScissor();
                sceneScissor = false;
            }
            RenderSystem.disableDepthTest();
            pose.translate(0, 0, PonderRuntimeZLayers.PONDER_TEXT_BASELINE_LAYER);
            if (textVisible) {
                int overlayWidth = Math.max(MIN_OVERLAY_LAYOUT_WIDTH, Mth.ceil(width / OVERLAY_SCALE));
                int overlayHeight = Mth.ceil(height / OVERLAY_SCALE);
                ponder.width = overlayWidth;
                ponder.height = overlayHeight;
                double offsetX = (width - overlayWidth * OVERLAY_SCALE) / 2;
                double offsetY = (height - overlayHeight * OVERLAY_SCALE) / 2;
                pose.translate(offsetX, offsetY, 0);
                pose.scale(OVERLAY_SCALE, OVERLAY_SCALE, 1);
                // Compensate the scene projection so scaled text and controls retain their world anchors.
                previewScale.set(scene.getScaleFactor() / OVERLAY_SCALE);
                transform.updateScreenParams(overlayWidth + (int) Math.round(panX * 2 / OVERLAY_SCALE),
                    overlayHeight + (int) Math.round(panY * 2 / OVERLAY_SCALE), 0);
                Runnable renderOverlay = () -> PlaybackExecutionContext.runWithFrameTime(scene.getCurrentTime(), partialTick,
                    () -> scene.renderOverlay(ponder, graphics, partialTick));
                if (hasInterface) {
                    Rect2i viewport = new Rect2i((int) Math.ceil(-offsetX / OVERLAY_SCALE),
                        (int) Math.ceil(-offsetY / OVERLAY_SCALE), (int) (width / OVERLAY_SCALE), (int) (height / OVERLAY_SCALE));
                    InterfaceHost.renderPreview(ponder, viewport,
                        (int) ((mouseX - x - offsetX) / OVERLAY_SCALE),
                        (int) ((mouseY - y - offsetY) / OVERLAY_SCALE), partialTick, () -> {
                            renderOverlay.run();
                            uiPickViewport = new UiPickViewport(UiAnchorViewport.resolve(mc), x + offsetX, y + offsetY);
                        });
                } else {
                    renderOverlay.run();
                }
            }
        } finally {
            ponder.width = width;
            ponder.height = height;
            transform.xRotation = originalPitch;
            transform.yRotation = originalYaw;
            previewScale.close();
            view.ponderer$setScaleOverrideActive(scaleOverride);
            transform.updateScreenParams(width, height, 0);
            mc.cameraEntity = previousCamera;
            pose.popPose();
            if (sceneScissor) graphics.disableScissor();
            RenderSystem.setShaderLights(light0, light1);
            RenderSystem.disableBlend();
            RenderSystem.disableDepthTest();
        }
    }

    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (previewButton != null && previewButton.mouseClicked(mouseX, mouseY, button)) return true;
        if (ponder == null) return false;
        if (playbackButton != null && playbackButton.mouseClicked(mouseX, mouseY, button)) return true;
        if (uiPointPick != null && containsModel(mouseX, mouseY) && !isOverControls(mouseX, mouseY)
            && button == GLFW.GLFW_MOUSE_BUTTON_MIDDLE) {
            Vec3 point = findUiPoint(mouseX, mouseY);
            if (point != null) {
                Consumer<Vec3> onPicked = uiPointPick;
                cancelPointPick();
                onPicked.accept(point);
            }
            return true;
        }
        if (pointPick != null && containsModel(mouseX, mouseY) && !isOverControls(mouseX, mouseY)
            && button == GLFW.GLFW_MOUSE_BUTTON_MIDDLE) {
            // Recalculate against the rendered camera, without relying on the last hovered block.
            PointPickResult result = findPoint(mouseX, mouseY);
            if (result != null) {
                Consumer<Vec3> onPicked = pointPick.onPicked();
                cancelPointPick();
                onPicked.accept(result.point());
            }
            return true;
        }
        if (resetButton.mouseClicked(mouseX, mouseY, button)) return true;
        if (progressBar.mouseClicked(mouseX, mouseY, button)) {
            scrubbing = RuntimeOption.TIMELINE_DRAG_SEEK.enabled();
            progressBar.setFocused(scrubbing);
            if (RuntimeOption.TIMELINE_CLICK_SEEK.enabled() || ponder.getActiveScene().getKeyframeCount() > 0) {
                finishTimelineSeek();
            }
            return true;
        }
        if (containsModel(mouseX, mouseY) && !isOverControls(mouseX, mouseY) && (button == 0 || button == 1)) {
            dragButton = button;
            return true;
        }
        return false;
    }

    public boolean mouseDragged(double mouseX, double mouseY, int button, double deltaX, double deltaY) {
        if (scrubbing && button == 0) {
            if (!progressBar.mouseDragged(mouseX, mouseY, button, deltaX, deltaY)) return false;
            if (deltaX != 0 || deltaY != 0) finishTimelineSeek();
            return true;
        }
        if (dragButton != button) return false;
        if (button == 0) {
            float basePitch = ponder.getActiveScene().getTransform().xRotation.getValue(frozenPartialTick);
            pitch = Mth.clamp(basePitch + pitch - (float) deltaY, -89, 89) - basePitch;
            yaw = Mth.wrapDegrees(yaw + (float) deltaX);
        } else {
            panX += deltaX;
            panY += deltaY;
        }
        return true;
    }

    private void finishTimelineSeek() {
        playing = false;
        pendingListTick = -1;
        playbackTickStart = -1;
        frozenPartialTick = 1;
        onTimelinePositionChanged.run();
    }

    public boolean isDragging(int button) {
        return dragButton == button || (scrubbing && button == 0);
    }

    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        boolean consumed = isDragging(button);
        if (dragButton == button) dragButton = -1;
        if (scrubbing && button == 0) {
            progressBar.mouseReleased(mouseX, mouseY, button);
            progressBar.setFocused(false);
            scrubbing = false;
        }
        return consumed;
    }

    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        if (ponder == null || !containsModel(mouseX, mouseY)) return false;
        zoom = Mth.clamp((float) (zoom * Math.pow(1.1, delta)), .1f, 8);
        return true;
    }

    private boolean containsModel(double mouseX, double mouseY) {
        return mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + height;
    }

    @Nullable
    private Vec3 findUiPoint(double mouseX, double mouseY) {
        if (uiPickViewport == null || !containsModel(mouseX, mouseY) || isOverControls(mouseX, mouseY)) return null;
        var rect = uiPickViewport.rect();
        // Normalize against the same projected native GUI bounds used by UiAnchorPoint.
        return new Vec3(UiAnchorCoords.normalizeX(((mouseX - uiPickViewport.originX()) / OVERLAY_SCALE - rect.left()) / rect.width(), 1),
            UiAnchorCoords.normalizeY(((mouseY - uiPickViewport.originY()) / OVERLAY_SCALE - rect.top()) / rect.height(), 1), 0);
    }

    private void renderUiPointPick(GuiGraphics graphics, int mouseX, int mouseY) {
        if (uiPointPick == null || findUiPoint(mouseX, mouseY) == null) return;
        graphics.pose().pushPose();
        try {
            graphics.pose().translate(0, 0, PonderRuntimeZLayers.PONDER_BUTTON_LAYER + 600);
            graphics.fill(mouseX - 5, mouseY - 1, mouseX + 6, mouseY + 2, 0xFF000000);
            graphics.fill(mouseX - 1, mouseY - 5, mouseX + 2, mouseY + 6, 0xFF000000);
            graphics.fill(mouseX - 4, mouseY, mouseX + 5, mouseY + 1, 0xFFFFFFFF);
            graphics.fill(mouseX, mouseY - 4, mouseX + 1, mouseY + 5, 0xFFFFFFFF);
        } finally {
            graphics.pose().popPose();
        }
    }

    private boolean isOverControls(double mouseX, double mouseY) {
        return resetButton.isMouseOver(mouseX, mouseY)
            || playbackButton != null && playbackButton.isMouseOver(mouseX, mouseY)
            || previewButton != null && previewButton.isMouseOver(mouseX, mouseY);
    }

    private void applyPreviewTransform(PonderScene scene, float partialTick, PreviewScale previewScale) {
        var transform = scene.getTransform();
        var view = (PonderSceneViewOffsetAccess) scene;
        float scale = view.ponderer$isScaleOverrideActive()
            ? view.ponderer$getScaleOverride().getValue(partialTick) : scene.getScaleFactor();
        var bounds = scene.getBounds();
        double fit = Math.min(width, height) * .68 / Math.max(1,
            Math.max(bounds.getYSpan(), Math.max(bounds.getXSpan(), bounds.getZSpan())));
        transform.xRotation = renderPitch.startWithValue(Mth.clamp(transform.xRotation.getValue(partialTick) + pitch, -89, 89));
        transform.yRotation = renderYaw.startWithValue(transform.yRotation.getValue(partialTick) + yaw);
        view.ponderer$setScaleOverrideActive(false);
        previewScale.set((float) fit * zoom * scale / 30);
        transform.updateScreenParams(width + (int) Math.round(panX * 2), height + (int) Math.round(panY * 2), 0);
    }

    @Nullable
    private PointPickResult findPoint(double mouseX, double mouseY) {
        if (pointPick == null || ponder == null) return null;
        PonderScene scene = ponder.getActiveScene();
        scene.deselect();
        if (!containsModel(mouseX, mouseY) || isOverControls(mouseX, mouseY)) return null;

        var transform = scene.getTransform();
        var originalPitch = transform.xRotation;
        var originalYaw = transform.yRotation;
        PreviewScale previewScale = new PreviewScale(scene);
        var view = (PonderSceneViewOffsetAccess) scene;
        boolean scaleOverride = view.ponderer$isScaleOverrideActive();
        PointPickResult[] result = {null};
        try {
            applyPreviewTransform(scene, renderedPartialTick, previewScale);
            PoseStack projection = new PoseStack();
            transform.apply(projection, renderedPartialTick);
            // Invert the actual rendering matrix, including scripted view offsets and the free camera.
            Matrix4f inverse = new Matrix4f(projection.last().pose()).invert();
            PlaybackExecutionContext.runWithFrameTime(scene.getCurrentTime(), renderedPartialTick, () -> {
                SectionHit[] nearest = {null};
                var bounds = scene.getWorld().getBounds();
                scene.forEach(WorldSectionElement.class, section -> {
                    if (!section.isVisible()) return;
                    Matrix4f sectionProjection;
                    projection.pushPose();
                    try {
                        if (section instanceof WorldSectionElementImpl animated) {
                            animated.transformMS(projection, renderedPartialTick);
                        }
                        sectionProjection = new Matrix4f(projection.last().pose());
                    } finally {
                        projection.popPose();
                    }
                    // Fit the ray to this section's projected bounds at any zoom or animation offset.
                    Vector3f center = sectionProjection.transformPosition(new Vector3f(
                        bounds.minX() + bounds.getXSpan() * .5f,
                        bounds.minY() + bounds.getYSpan() * .5f,
                        bounds.minZ() + bounds.getZSpan() * .5f));
                    float radius = (Math.abs(sectionProjection.m02()) * bounds.getXSpan()
                        + Math.abs(sectionProjection.m12()) * bounds.getYSpan()
                        + Math.abs(sectionProjection.m22()) * bounds.getZSpan()) * .5f + 1;
                    Vec3 from = unproject(inverse, mouseX - x, mouseY - y, center.z + radius);
                    Vec3 to = unproject(inverse, mouseX - x, mouseY - y, center.z - radius);
                    var trace = section.rayTrace(scene.getWorld(), from, to);
                    if (trace == null || trace.getSecond().getType() != HitResult.Type.BLOCK) return;
                    BlockHitResult hit = trace.getSecond();
                    if (!bounds.isInside(hit.getBlockPos())) return;
                    Vec3 location = hit.getLocation();
                    float depth = sectionProjection.transformPosition(new Vector3f(
                        (float) location.x, (float) location.y, (float) location.z)).z;
                    if (nearest[0] == null || depth > nearest[0].depth()) {
                        nearest[0] = new SectionHit(section, hit, depth);
                    }
                });
                if (nearest[0] == null) return;
                SectionHit selected = nearest[0];
                var pos = selected.hit().getBlockPos();
                Direction face = selected.hit().getDirection();
                Vec3 point = switch (pointPick.mode()) {
                    case FACE_CENTER -> Vec3.atCenterOf(pos).add(Vec3.atLowerCornerOf(face.getNormal()).scale(.5));
                    case ADJACENT_BLOCK -> Vec3.atLowerCornerOf(pos.relative(face));
                    case BLOCK -> Vec3.atLowerCornerOf(pos);
                };
                result[0] = new PointPickResult(point, face, selected.section());
            });
        } finally {
            transform.xRotation = originalPitch;
            transform.yRotation = originalYaw;
            previewScale.close();
            view.ponderer$setScaleOverrideActive(scaleOverride);
            transform.updateScreenParams(width, height, 0);
        }
        return result[0];
    }

    private static Vec3 unproject(Matrix4f inverse, double x, double y, float depth) {
        Vector3f point = inverse.transformPosition(new Vector3f((float) x, (float) y, depth));
        return new Vec3(point.x, point.y, point.z);
    }

    /** Keeps temporary viewport fitting out of Simulated's script-scale interpolation. */
    private static final class PreviewScale implements AutoCloseable {
        @Nullable private static final VarHandle SIMULATED_PREVIOUS_SCALE = findPreviousScale();
        private final PonderScene scene;
        private final float originalScale;
        private final float previousScale;

        private PreviewScale(PonderScene scene) {
            this.scene = scene;
            originalScale = scene.getScaleFactor();
            previousScale = SIMULATED_PREVIOUS_SCALE == null ? originalScale
                : (float) SIMULATED_PREVIOUS_SCALE.get(scene);
        }

        private void set(float scale) {
            ((PonderSceneAccessor) scene).ponderer$setScaleFactor(scale);
            // Simulated redirects SceneTransform's scale read to lerp(previous, current, pt).
            // Fitting is already sampled at the frame's partial tick: both endpoints must
            // match, or every game tick replays a zoom from the stored script scale.
            if (SIMULATED_PREVIOUS_SCALE != null) SIMULATED_PREVIOUS_SCALE.set(scene, scale);
        }

        @Override public void close() {
            ((PonderSceneAccessor) scene).ponderer$setScaleFactor(originalScale);
            if (SIMULATED_PREVIOUS_SCALE != null) SIMULATED_PREVIOUS_SCALE.set(scene, previousScale);
        }

        @Nullable
        private static VarHandle findPreviousScale() {
            try {
                return MethodHandles.privateLookupIn(PonderScene.class, MethodHandles.lookup())
                    .findVarHandle(PonderScene.class, "simulated$oldScaleFactor", float.class);
            } catch (NoSuchFieldException ignored) {
                return null;
            } catch (IllegalAccessException e) {
                LogUtils.getLogger().warn("Unable to access Simulated's scene scale interpolation", e);
                return null;
            }
        }
    }

    private void renderPointPick(GuiGraphics graphics, float partialTick) {
        if (pointPick == null || hoveredPoint == null) return;
        PoseStack pose = graphics.pose();
        pose.pushPose();
        try {
            if (hoveredPoint.section() instanceof WorldSectionElementImpl section) {
                section.transformMS(pose, partialTick);
            }
            RenderSystem.enableDepthTest();
            Vec3 point = hoveredPoint.point();
            if (pointPick.mode() == PointPickMode.FACE_CENTER) {
                // Keep both arms on the selected face, with a small offset to avoid z-fighting.
                Vec3 normal = Vec3.atLowerCornerOf(hoveredPoint.face().getNormal());
                Vec3 center = point.add(normal.scale(1 / 256f));
                pose.translate(center.x, center.y, center.z);
                pose.mulPose(hoveredPoint.face().getRotation());
                renderFaceCross(pose.last().pose());
            } else {
                // The picked integer is the lower corner of the target block (adjacent for placement).
                AABB bounds = new AABB(point, point.add(1, 1, 1));
                pointPickOutline.setBounds(bounds);
                pointPickBorderOutline.setBounds(bounds);
                var buffer = DefaultSuperRenderTypeBuffer.getInstance();
                // Keep the wider black edges out of the depth buffer so they cannot hide the white core.
                RenderSystem.depthMask(false);
                try {
                    pointPickBorderOutline.render(pose, buffer, Vec3.ZERO, partialTick);
                    buffer.draw();
                } finally {
                    RenderSystem.depthMask(true);
                }
                pointPickOutline.render(pose, buffer, Vec3.ZERO, partialTick);
                buffer.draw();
            }
        } finally {
            pose.popPose();
        }
    }

    private static void renderFaceCross(Matrix4f matrix) {
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableCull();
        RenderSystem.depthMask(false);
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        try {
            BufferBuilder buffer = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
            float halfLength = .25f;
            float halfWidth = .02f;
            float borderWidth = .02f;
            float outerLength = halfLength + borderWidth;
            float outerWidth = halfWidth + borderWidth;
            int borderColor = 0xCC000000;
            // Tile the border around the white cross instead of layering coplanar crosses.
            // Every fragment is drawn once, including the four inner corners.
            faceQuad(buffer, matrix, -outerWidth, -outerLength, outerWidth, -halfLength, borderColor);
            faceQuad(buffer, matrix, -outerWidth, halfLength, outerWidth, outerLength, borderColor);
            faceQuad(buffer, matrix, -outerLength, -outerWidth, -halfLength, outerWidth, borderColor);
            faceQuad(buffer, matrix, halfLength, -outerWidth, outerLength, outerWidth, borderColor);
            faceQuad(buffer, matrix, -outerWidth, -halfLength, -halfWidth, -halfWidth, borderColor);
            faceQuad(buffer, matrix, halfWidth, -halfLength, outerWidth, -halfWidth, borderColor);
            faceQuad(buffer, matrix, -outerWidth, halfWidth, -halfWidth, halfLength, borderColor);
            faceQuad(buffer, matrix, halfWidth, halfWidth, outerWidth, halfLength, borderColor);
            faceQuad(buffer, matrix, -halfLength, -outerWidth, -outerWidth, -halfWidth, borderColor);
            faceQuad(buffer, matrix, outerWidth, -outerWidth, halfLength, -halfWidth, borderColor);
            faceQuad(buffer, matrix, -halfLength, halfWidth, -outerWidth, outerWidth, borderColor);
            faceQuad(buffer, matrix, outerWidth, halfWidth, halfLength, outerWidth, borderColor);
            faceQuad(buffer, matrix, -halfLength, -halfWidth, halfLength, halfWidth, 0xFFFFFFFF);
            faceQuad(buffer, matrix, -halfWidth, -halfLength, halfWidth, -halfWidth, 0xFFFFFFFF);
            faceQuad(buffer, matrix, -halfWidth, halfWidth, halfWidth, halfLength, 0xFFFFFFFF);
            BufferUploader.drawWithShader(buffer.buildOrThrow());
        } finally {
            RenderSystem.depthMask(true);
            RenderSystem.enableCull();
            RenderSystem.disableBlend();
        }
    }

    private static void faceQuad(BufferBuilder buffer, Matrix4f matrix,
                                 float minX, float minZ, float maxX, float maxZ, int color) {
        // Culling is disabled for this face-attached marker; submit each quad only once.
        buffer.addVertex(matrix, minX, 0, minZ).setColor(color);
        buffer.addVertex(matrix, maxX, 0, minZ).setColor(color);
        buffer.addVertex(matrix, maxX, 0, maxZ).setColor(color);
        buffer.addVertex(matrix, minX, 0, maxZ).setColor(color);
    }

    /** Local editor view; never changes Ponder's global editing configuration or localization mode. */
    private void renderEditingCoordinates(GuiGraphics graphics, PonderScene scene) {
        var pose = graphics.pose();
        var font = Minecraft.getInstance().font;
        var bounds = scene.getBounds();
        pose.pushPose();
        try {
            pose.scale(-1 / 16f, -1 / 16f, 1 / 16f);
            pose.translate(1, -8, -1 / 64f);
            pose.pushPose();
            pose.translate(4, -3, 0);
            for (int i = 0; i <= bounds.getXSpan(); i++) {
                pose.translate(-16, 0, 0);
                graphics.drawString(font, i == bounds.getXSpan() ? "x" : Integer.toString(i), 0, 0, 0xFFFFFFFF, false);
            }
            pose.popPose();
            pose.scale(-1, 1, 1);
            pose.translate(0, -3, -4);
            pose.mulPose(com.mojang.math.Axis.YP.rotationDegrees(-90));
            pose.translate(-8, -2, 2 / 64f);
            for (int i = 0; i <= bounds.getZSpan(); i++) {
                pose.translate(16, 0, 0);
                graphics.drawString(font, i == bounds.getZSpan() ? "z" : Integer.toString(i), 0, 0, 0xFFFFFFFF, false);
            }
        } finally {
            pose.popPose();
        }
    }

    private static String formatCoordinate(double value) {
        return value == Math.rint(value) ? Long.toString(Math.round(value)) : Double.toString(value);
    }

    public boolean keyPressed(int keyCode) {
        if (keyCode != GLFW.GLFW_KEY_T || ponder == null) return false;
        if (!textKeyHeld) textVisible = !textVisible;
        textKeyHeld = true;
        return true;
    }

    public boolean keyReleased(int keyCode) {
        if (keyCode != GLFW.GLFW_KEY_T || !textKeyHeld) return false;
        textKeyHeld = false;
        return true;
    }

    @Override public void close() {
        com.nododiiiii.ponderer.editor.api.EditorResources.release(this);
        cancelPointPick();
        if (ponder != null) {
            ponder.playback.close();
            PonderRenderCache.releaseDiscardedScene(ponder.getActiveScene());
        }
        ponder = null;
        uiPickViewport = null;
        progressBar = null;
        stepTicks = List.of();
        playing = false;
        pendingListTick = -1;
        playbackTickStart = -1;
        frozenPartialTick = 1;
        scrubbing = false;
        dragButton = -1;
        textKeyHeld = false;
    }

    /** Provides the native progress bar its PonderUI owner without initializing any Ponder UI chrome. */
    private static final class PreviewPonderUI extends PonderUI implements PonderProgressBarAccess {
        private final float initialScale;
        private final com.nododiiiii.ponderer.runtime.api.PlaybackSession playback;

        PreviewPonderUI(PonderScene scene, com.nododiiiii.ponderer.runtime.api.PlaybackSession playback) {
            super(List.of(scene));
            initialScale = scene.getScaleFactor();
            this.playback = playback;
        }

        @Override public boolean ponderer$progressBarEnhanced() {
            return true;
        }

        @Override public Font getFontRenderer() {
            return Minecraft.getInstance().font;
        }

        @Override public void seekToTime(int time) {
            InterfaceHost.advancePreview(getActiveScene(), () -> seekPreviewTime(time));
        }

        private void seekPreviewTime(int time) {
            int target = Mth.clamp(time, 0, getActiveScene().getTotalTime());
            if (playback.isPreviewingStep()) {
                // Preview ticks leave later instructions paused. Rebuild their normal state even
                // for a forward seek, so the full timeline remains accurate after previewing.
                playback.resumeTimeline();
                PlaybackExecutionContext.run(() -> {
                    replay();
                    super.seekToTime(target);
                });
            } else if (target != getActiveScene().getCurrentTime()) {
                // The same synchronous rewind/seek path used by the full Ponder screen.
                PlaybackExecutionContext.run(() -> super.seekToTime(target));
            }
        }

        @Override protected void replay() {
            // Keep the editor's free camera and avoid the full screen's Shift-to-recompile action.
            PonderScene scene = getActiveScene();
            ((PonderSceneAccessor) scene).ponderer$setScaleFactor(initialScale);
            var view = (PonderSceneViewOffsetAccess) scene;
            view.ponderer$resetViewOffset();
            view.ponderer$setDefaultScale(Float.NaN);
            scene.begin();
        }
    }
}
