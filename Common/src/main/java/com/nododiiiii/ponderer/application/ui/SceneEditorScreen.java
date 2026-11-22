package com.nododiiiii.ponderer.application.ui;

import com.nododiiiii.ponderer.support.ui.UIText;
import com.nododiiiii.ponderer.editor.preview.SceneEditorPreview;
import com.nododiiiii.ponderer.editor.session.UndoManager;
import com.nododiiiii.ponderer.Config;
import com.nododiiiii.ponderer.application.SceneApplicationService;
import com.nododiiiii.ponderer.application.api.SaveOutcome;
import com.nododiiiii.ponderer.scene.DslScene;
import com.nododiiiii.ponderer.scene.SceneCodec;
import com.nododiiiii.ponderer.editor.api.EditCommand;
import com.nododiiiii.ponderer.feedback.FeedbackLevel;
import com.nododiiiii.ponderer.application.ui.widgets.AbstractDeclarativeListScreen;
import com.nododiiiii.ponderer.application.ui.widgets.AbstractDeclarativeScreen;
import com.nododiiiii.ponderer.application.ui.widgets.ActionStripListEntry;
import com.nododiiiii.ponderer.application.ui.widgets.PonderIconStencils;
import com.nododiiiii.ponderer.application.ui.widgets.PondererGuiIcons;
import com.nododiiiii.ponderer.support.ui.ScreenTooltipBoxWidget;
import com.nododiiiii.ponderer.application.ui.widgets.SceneStepListEntry;
import com.nododiiiii.ponderer.application.ui.widgets.SectionHeaderListEntry;
import com.nododiiiii.ponderer.application.ui.widgets.WorkspaceHeaderListEntry;
import net.createmod.catnip.gui.ScreenOpener;
import net.createmod.catnip.gui.widget.BoxWidget;
import net.createmod.ponder.enums.PonderGuiTextures;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

public class SceneEditorScreen extends AbstractDeclarativeListScreen {

    public static void resetSession() {
        HISTORY_SESSION.clear();
        pendingPonderReturnState = null;
    }
    private static final int SIDEBAR_BUTTON_SIZE = 28;
    private static final int SIDEBAR_BUTTON_GAP = 2;
    private static final int STEP_ACTION_ICON_SIZE = 12;
    private static final int SCENE_LIST_WIDTH = 400;
    private static final com.nododiiiii.ponderer.editor.session.EditorHistory HISTORY_SESSION = new com.nododiiiii.ponderer.editor.session.EditorHistory();

    @Nullable
    private static PonderScreenNavigation.ReturnState pendingPonderReturnState = null;

    private final DslScene scene;
    private final SceneApplicationService saves;
    private boolean lastSaveMerged;
    private final com.nododiiiii.ponderer.editor.session.EditorSession session;
    @Nullable
    private final PonderScreenNavigation.ReturnState ponderReturnState;
    private int sceneIndex;
    private final Map<DslScene.DslStep, DslScene.DslStep> copiedSteps = new IdentityHashMap<>();
    private final Map<net.createmod.catnip.config.ui.ConfigScreenList.Entry, Integer> rowSteps = new IdentityHashMap<>();
    private final SceneEditorPreview preview = new SceneEditorPreview();
    private boolean syncingListFromPreview;
    private boolean sourceWritable;
    private boolean supportEditNoticeShown;

    @Nullable
    private BoxWidget undoButton;
    @Nullable
    private BoxWidget redoButton;

    public SceneEditorScreen(DslScene scene, int sceneIndex) {
        this(scene, sceneIndex, consumePendingPonderReturnState());
    }

    private SceneEditorScreen(DslScene scene, int sceneIndex,
                              @Nullable PonderScreenNavigation.ReturnState ponderReturnState) {
        super(null, "ponderer.ui.scope.editor", "ponderer.ui.scene_editor", SCENE_LIST_WIDTH);
        this.session = new com.nododiiiii.ponderer.editor.session.EditorSession(scene, sceneIndex);
        this.scene = session.draft();
        com.nododiiiii.ponderer.application.JavaSceneWorkspace.track(this.scene);
        saves = new SceneApplicationService(com.nododiiiii.ponderer.workspace.api.WorkspaceAccess.get(), this.scene);
        preview.enablePlaybackControl();
        this.sceneIndex = sceneIndex;
        this.ponderReturnState = ponderReturnState;
    }

    public static boolean canModifyScene(DslScene scene) {
        return scene != null && (scene.isEditable(Config.DEFAULT_EDITABLE.get()) || Config.DEVELOPER_MODE.get());
    }

    @Override
    protected void init() {
        DslScene updated = com.nododiiiii.ponderer.application.JavaSceneWorkspace.updated(scene);
        if (updated != null) {
            clearCurrentPonderHistory();
            if (updated.scenes == null || updated.scenes.isEmpty()) {
                Minecraft.getInstance().setScreen(null);
                return;
            }
            Minecraft.getInstance().setScreen(new SceneEditorScreen(updated,
                Math.min(sceneIndex, Math.max(0, updated.scenes.size() - 1)), ponderReturnState));
            return;
        }
        refreshSourceWritable();
        super.init();
        configureActionButtons();
        initHistoryButtons();
        preview.load(scene, sceneIndex);
        layoutPreview();
        restoreRememberedListScroll();
        if (!supportEditNoticeShown && com.nododiiiii.ponderer.runtime.api.SceneVariants.isStandalone(scene)) {
            supportEditNoticeShown = true;
            new PondererDialogScreen(this,
                List.of(Component.translatable("ponderer.ui.scene_editor.support_edit.title")),
                List.of(Component.translatable("ponderer.ui.scene_editor.support_edit.message")),
                List.of(PondererDialogScreen.closeButton(Component.translatable("ponderer.ui.confirm")))).open();
        }
    }

    @Override
    protected int listHorizontalOffset() {
        return listLeftEdge() - (width / 2 - currentListWidthValue() / 2);
    }

    @Override
    protected int availableListWidth() {
        return Math.max(1, width - listLeftEdge() - 40);
    }

    private int listLeftEdge() {
        return width * 2 / 5 + 8;
    }

    @Override
    protected int listBottomPadding(int viewportHeight) {
        // Let even the final step reach the top, including in lists shorter than the viewport.
        return Math.max(0, viewportHeight - getEntryHeight());
    }

    @Override
    protected void onListScrollChanged(int firstVisibleIndex) {
        if (!syncingListFromPreview && list != null && firstVisibleIndex >= 0 && firstVisibleIndex < list.children().size())
            preview.seekStep(rowSteps.getOrDefault(list.children().get(firstVisibleIndex), 0));
    }

    private void layoutPreview() {
        preview.layoutOnLeft(width, height);
    }

    SceneEditorPreview.ViewState previewViewState() {
        return preview.viewState();
    }

    void restorePreviewView(SceneEditorPreview.ViewState state) {
        preview.restoreView(state);
    }

    @Override
    protected void renderWindow(GuiGraphics graphics, int mouseX, int mouseY, float partialTicks) {
        super.renderWindow(graphics, mouseX, mouseY, partialTicks);
        preview.render(graphics, mouseX, mouseY, partialTicks);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTicks) {
        super.render(graphics, mouseX, mouseY, partialTicks);
        preview.renderTooltip(graphics, mouseX, mouseY);
    }

    @Override
    public boolean keyReleased(int keyCode, int scanCode, int modifiers) {
        return preview.keyReleased(keyCode) || super.keyReleased(keyCode, scanCode, modifiers);
    }

    private void scrollListToPreview() {
        if (list == null) return;
        syncingListFromPreview = true;
        try {
            int step = preview.stepAtCursor();
            for (int row = 0; row < list.children().size(); row++) if (rowSteps.getOrDefault(list.children().get(row), -1) == step) {
                list.setScrollAmount(row * (double) getEntryHeight() + 7);
                break;
            }
        } finally {
            syncingListFromPreview = false;
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (preview.mouseClicked(mouseX, mouseY, button)) {
            setFocused(null);
            setDragging(button == 0);
            if (preview.isScrubbing()) scrollListToPreview();
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double deltaX, double deltaY) {
        if (preview.mouseDragged(mouseX, mouseY, button, deltaX, deltaY)) {
            if (preview.isScrubbing()) scrollListToPreview();
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, deltaX, deltaY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (preview.mouseReleased(mouseX, mouseY, button)) {
            setDragging(false);
            return true;
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        return preview.mouseScrolled(mouseX, mouseY, scrollY)
            || super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public void removed() {
        preview.close();
        super.removed();
    }

    @Override
    public void tick() {
        super.tick();
        preview.tick();
        refreshHistoryButtonState();
    }

    @Override
    protected void collectHeaderEntries(List<net.createmod.catnip.config.ui.ConfigScreenList.Entry> entries) {
        var buttons = new ArrayList<WorkspaceHeaderListEntry.HeaderButton>();
        if (com.nododiiiii.ponderer.runtime.api.SceneVariants.hasAlternative(scene)) {
            buttons.add(WorkspaceHeaderListEntry.button(UIText.of("ponderer.ui.scene_editor.switch_version"),
                this::switchVersion, UIText.of("ponderer.ui.scene_editor.switch_version.tooltip"), () -> true));
        }
        buttons.add(WorkspaceHeaderListEntry.iconButton(
            PonderIconStencils.centered(PonderGuiTextures.ICON_PONDER_LEFT),
            () -> switchScene(sceneIndex - 1), null, () -> getSceneCount() > 1));
        buttons.add(WorkspaceHeaderListEntry.iconButton(
            PonderIconStencils.centered(PonderGuiTextures.ICON_PONDER_RIGHT),
            () -> switchScene(sceneIndex + 1), null, () -> getSceneCount() > 1));
        entries.add(new WorkspaceHeaderListEntry(
            this::screenTitleText,
            this::screenSubtitleText,
            buttons));

        var actions = new ArrayList<ActionStripListEntry.ButtonModel>();
        if (scene.runtimeSource != null) {
            actions.add(ActionStripListEntry.button(
                UIText.of("ponderer.ui.java_source.project"),
                UIText.of("ponderer.ui.java_source.project.tooltip"),
                this::bindJavaProject));
        }
        actions.addAll(List.of(
            ActionStripListEntry.button(
                () -> UIText.of("ponderer.ui.scene_editor.desc"),
                null,
                this::openSceneDescription,
                () -> 0xFFFFFF,
                this::canWrite),
            ActionStripListEntry.button(
                () -> UIText.of("ponderer.ui.scene_editor.trigger"),
                null,
                this::openTriggerEditor,
                () -> 0xFFFFFF,
                this::canWrite),
            ActionStripListEntry.button(
                () -> UIText.of("ponderer.ui.scene_editor.split"),
                null,
                this::openSplitTypeSelector,
                () -> 0xFFFFFF,
                this::canWrite),
            ActionStripListEntry.button(
                () -> UIText.of("ponderer.ui.scene_editor.delete_scene"),
                null,
                this::confirmDeleteScene,
                () -> 0xFFFF8080,
                this::canWrite)));
        entries.add(new ActionStripListEntry(actions));
        if (!canWrite()) entries.add(new SectionHeaderListEntry(UIText.of("ponderer.ui.java_source.readonly")));
    }

    @Override
    protected void collectEntries(List<net.createmod.catnip.config.ui.ConfigScreenList.Entry> entries) {
        rowSteps.clear();
        List<DslScene.DslStep> steps = getSteps();
        if (!StepClipboard.isOwnedBy(copiedSteps)) copiedSteps.clear();
        copiedSteps.keySet().retainAll(steps);
        if (steps.isEmpty()) {
            entries.add(new SectionHeaderListEntry(UIText.of("ponderer.ui.scene_editor.no_steps")));
        }

        for (int i = 0; i < steps.size(); i++) {
            int stepIndex = i;
            entries.add(new SceneStepListEntry(
                () -> (stepIndex + 1) + ". " + StepPreviewText.title(scene, steps.get(stepIndex)),
                () -> StepPreviewText.summary(scene, steps.get(stepIndex)),
                () -> Boolean.TRUE.equals(steps.get(stepIndex).attachKeyFrame),
                () -> openEditorForStep(stepIndex),
                List.of(
                    SceneStepListEntry.iconButton(
                        PonderIconStencils.rotated(PonderGuiTextures.ICON_CONFIG_PREV, 90, STEP_ACTION_ICON_SIZE),
                        () -> List.of(net.minecraft.network.chat.Component.literal(UIText.of("ponderer.ui.scene_editor.btn.move_up"))),
                        () -> moveStepUp(stepIndex),
                        null,
                        () -> !isActionDisabled(0, stepIndex)),
                    SceneStepListEntry.iconButton(
                        PonderIconStencils.rotated(PonderGuiTextures.ICON_CONFIG_NEXT, 90, STEP_ACTION_ICON_SIZE),
                        () -> List.of(net.minecraft.network.chat.Component.literal(UIText.of("ponderer.ui.scene_editor.btn.move_down"))),
                        () -> moveStepDown(stepIndex),
                        null,
                        () -> !isActionDisabled(1, stepIndex)),
                    SceneStepListEntry.iconButton(
                        PondererGuiIcons.INSERT,
                        () -> List.of(net.minecraft.network.chat.Component.literal(UIText.of("ponderer.ui.scene_editor.btn.insert"))),
                        () -> openInsertAfter(stepIndex),
                        null,
                        () -> !isActionDisabled(2, stepIndex)),
                    SceneStepListEntry.iconButton(
                        PondererGuiIcons.COPY,
                        this::copyButtonTooltip,
                        () -> copyStep(stepIndex),
                        () -> toggleStepCopy(stepIndex),
                        () -> true,
                        copiedSteps.containsKey(steps.get(stepIndex))),
                    SceneStepListEntry.iconButton(
                        PondererGuiIcons.PASTE,
                        this::pasteButtonTooltip,
                        () -> pasteAfter(stepIndex),
                        null,
                        () -> canWrite() && !StepClipboard.contents().isEmpty()),
                    SceneStepListEntry.iconButton(
                        PondererGuiIcons.REMOVE,
                        () -> List.of(net.minecraft.network.chat.Component.literal(UIText.of("ponderer.ui.scene_editor.btn.delete"))),
                        () -> removeStepAndSave(stepIndex),
                        null,
                        () -> !isActionDisabled(5, stepIndex)))));
            rowSteps.put(entries.getLast(), stepIndex);
        }
        addJavaFragmentEntries(entries, com.nododiiiii.ponderer.runtime.api.JavaFragments.Position.AFTER);
    }

    private void addJavaFragmentEntries(List<net.createmod.catnip.config.ui.ConfigScreenList.Entry> entries,
                                       com.nododiiiii.ponderer.runtime.api.JavaFragments.Position position) {
        if (scene.scenes == null || sceneIndex < 0 || sceneIndex >= scene.scenes.size()
            || scene.scenes.get(sceneIndex) == null) return;
        var segment = scene.scenes.get(sceneIndex);
        String segmentId = segment.id == null ? Integer.toString(sceneIndex) : segment.id;
        for (var fragment : com.nododiiiii.ponderer.application.api.RuntimeAccess.engineFor(scene).fragments().describe(scene.id, segmentId)) {
            if (fragment.position() != position) continue;
            entries.add(new SceneStepListEntry(
                () -> UIText.of(position == com.nododiiiii.ponderer.runtime.api.JavaFragments.Position.BEFORE
                    ? "ponderer.ui.custom_step.scene_before" : "ponderer.ui.custom_step.scene_after"),
                () -> UIText.of("ponderer.ui.custom_step.page"), null, List.of()));
            rowSteps.put(entries.getLast(), position == com.nododiiiii.ponderer.runtime.api.JavaFragments.Position.BEFORE
                ? 0 : Math.max(0, getSteps().size() - 1));
        }
    }

    @Override
    protected boolean hasUnsavedChanges() {
        return false;
    }

    @Override
    protected int getUnsavedChangeCount() {
        return 0;
    }

    @Override
    protected boolean saveEdits() {
        reloadAndExit();
        return true;
    }

    @Override
    protected void discardEdits() {
    }

    @Override
    protected boolean isSaveButtonActive() {
        return true;
    }

    @Override
    protected boolean isDiscardButtonActive() {
        return true;
    }

    @Override
    protected int getEntryHeight() {
        return UILayoutConstants.LIST_ENTRY_H;
    }

    @Override
    protected void attemptBackToParent() {
        cancelAndExit();
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (Screen.hasControlDown()) {
            if (keyCode == GLFW.GLFW_KEY_Z) {
                performUndo();
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_Y) {
                performRedo();
                return true;
            }
        }
        if (super.keyPressed(keyCode, scanCode, modifiers)) return true;
        return !(getFocused() instanceof EditBox) && !hasControlDown() && !hasAltDown()
            && preview.keyPressed(keyCode);
    }

    private void configureActionButtons() {
        if (saveChanges != null) {
            saveChanges.withCallback(this::saveEdits);
            setActionButtonTooltip(saveChanges, "ponderer.ui.save");
        }
        if (discardChanges != null) {
            discardChanges.withCallback(this::cancelAndExit);
            setActionButtonTooltip(discardChanges, "ponderer.ui.cancel");
        }
        if (goBack != null) {
            goBack.withCallback(this::reloadAndExit);
            goBack.visible = true;
            goBack.active = true;
            setActionButtonTooltip(goBack, "ponderer.ui.back", "ponderer.ui.scene_editor.back.tooltip");
        }
        relayoutSidebarButtons();
    }

    private void initHistoryButtons() {
        int actionX = actionButtonX();
        undoButton = createHistoryButton(
            actionX,
            0,
            this::performUndo,
            PonderIconStencils.mirrored(PonderGuiTextures.ICON_CONFIG_RESET),
            "ponderer.ui.scene_editor.undo",
            "ponderer.ui.scene_editor.undo.tooltip");
        redoButton = createHistoryButton(
            actionX,
            0,
            this::performRedo,
            PonderIconStencils.centered(PonderGuiTextures.ICON_CONFIG_RESET),
            "ponderer.ui.scene_editor.redo",
            "ponderer.ui.scene_editor.redo.tooltip");
        relayoutSidebarButtons();
        refreshHistoryButtonState();
    }

    private int actionButtonX() {
        return width / 2 + currentListWidthValue() / 2 + listHorizontalOffset() + 6;
    }

    private BoxWidget createHistoryButton(int x, int y, Runnable callback,
                                          net.createmod.catnip.gui.element.DelegatedStencilElement icon,
                                          String tooltipTitleKey, String tooltipBodyKey) {
        BoxWidget button = new ScreenTooltipBoxWidget(x, y, SIDEBAR_BUTTON_SIZE, SIDEBAR_BUTTON_SIZE)
            .withPadding(6, 6)
            .withCallback(callback);
        PonderIconStencils.attach(button, icon);
        setActionButtonTooltip(button, tooltipTitleKey, tooltipBodyKey);
        button.updateGradientFromState();
        addRenderableWidget(button);
        return button;
    }

    private void relayoutSidebarButtons() {
        int actionX = actionButtonX();
        int totalHeight = SIDEBAR_BUTTON_SIZE * 5 + SIDEBAR_BUTTON_GAP * 4;
        int currentY = height / 2 - totalHeight / 2;
        currentY = placeSidebarButton(undoButton, actionX, currentY);
        currentY = placeSidebarButton(redoButton, actionX, currentY);
        currentY = placeSidebarButton(saveChanges, actionX, currentY);
        currentY = placeSidebarButton(discardChanges, actionX, currentY);
        placeSidebarButton(goBack, actionX, currentY);
    }

    private int placeSidebarButton(@Nullable BoxWidget button, int x, int y) {
        if (button != null) {
            button.setX(x);
            button.setY(y);
            button.setWidth(SIDEBAR_BUTTON_SIZE);
            button.setHeight(SIDEBAR_BUTTON_SIZE);
        }
        return y + SIDEBAR_BUTTON_SIZE + SIDEBAR_BUTTON_GAP;
    }

    private void refreshHistoryButtonState() {
        UndoManager history = undoManager();
        updateButtonState(undoButton, canWrite() && history.canUndo());
        updateButtonState(redoButton, canWrite() && history.canRedo());
    }

    public static void markUiToEditorTransition(DslScene scene) {
        if (scene == null) {
            return;
        }
        HISTORY_SESSION.markUiToEditorTransition(historySessionKey(scene));
        pendingPonderReturnState = PonderScreenNavigation.captureReturnState();
    }

    @Nullable
    private static PonderScreenNavigation.ReturnState consumePendingPonderReturnState() {
        PonderScreenNavigation.ReturnState state = pendingPonderReturnState;
        pendingPonderReturnState = null;
        return state;
    }

    public static void handlePonderUiRemoved(@Nullable DslScene scene) {
        if (scene == null) {
            HISTORY_SESSION.clear();
            return;
        }
        HISTORY_SESSION.handlePonderUiRemoved(historySessionKey(scene));
    }

    public static void handlePonderUiFocusChanged(@Nullable DslScene scene) {
        if (scene == null) {
            HISTORY_SESSION.clear();
            return;
        }
        HISTORY_SESSION.clearIfLeavingPonder(historySessionKey(scene));
    }

    private UndoManager undoManager() {
        return HISTORY_SESSION.historyFor(historySessionKey(), currentSceneHistoryKey());
    }

    private void clearCurrentPonderHistory() {
        HISTORY_SESSION.clearPonder(historySessionKey());
    }

    private String historySessionKey() {
        return historySessionKey(scene);
    }

    private static String historySessionKey(DslScene scene) {
        String key = scene.sceneKey();
        if (key == null) {
            key = "<unknown>";
        }
        if (scene.nbtFilter != null && !scene.nbtFilter.isBlank()) {
            return key + "|nbt:" + scene.nbtFilter;
        }
        return key;
    }

    private String currentSceneHistoryKey() {
        if (scene.scenes != null && sceneIndex >= 0 && sceneIndex < scene.scenes.size()) {
            DslScene.SceneSegment segment = scene.scenes.get(sceneIndex);
            if (segment != null && segment.id != null && !segment.id.isBlank()) {
                return "segment:" + segment.id;
            }
        }
        return "index:" + sceneIndex;
    }

    private int getSceneCount() {
        if (scene.scenes != null && !scene.scenes.isEmpty()) {
            return scene.scenes.size();
        }
        return getScenes().size();
    }

    private void switchScene(int newIndex) {
        int count = getSceneCount();
        if (count <= 1) {
            return;
        }
        if (newIndex < 0) {
            newIndex = count - 1;
        }
        if (newIndex >= count) {
            newIndex = 0;
        }
        sceneIndex = newIndex;
        session.selectSegment(newIndex);
        copiedSteps.clear();
        clearStatusMessages();
        rebuildListAtTop();
        preview.load(scene, sceneIndex);
        preview.seekStep(0);
    }

    private void openSceneDescription() {
        if (!requireWritable()) return;
        rememberCurrentListScroll();
        ScreenOpener.open(new SceneDescEditorScreen(scene, sceneIndex, this));
    }

    private void openTriggerEditor() {
        if (!requireWritable()) return;
        rememberCurrentListScroll();
        ScreenOpener.open(new TriggerEditorScreen(scene, sceneIndex, this));
    }

    private void openEditorForStep(int index) {
        if (!requireWritable()) return;
        List<DslScene.DslStep> steps = getSteps();
        if (index < 0 || index >= steps.size()) {
            return;
        }
        rememberCurrentListScroll();
        AbstractStepEditorScreen editor = StepEditorFactory.createEditScreen(steps.get(index), index, scene, sceneIndex, this);
        if (editor != null) {
            ScreenOpener.open(editor);
        } else if (StepPreviewText.isCustom(steps.get(index))) {
            setInfoMessage(UIText.of("ponderer.ui.custom_step.opaque"));
        }
    }

    private void bindJavaProject() {
        java.util.concurrent.CompletableFuture.supplyAsync(() ->
            org.lwjgl.util.tinyfd.TinyFileDialogs.tinyfd_selectFolderDialog(
                UIText.of("ponderer.ui.java_source.project"), Minecraft.getInstance().gameDirectory.getAbsolutePath()))
            .thenAccept(path -> Minecraft.getInstance().execute(() -> {
                if (path == null) return;
                try {
                    com.nododiiiii.ponderer.application.JavaSceneWorkspace.bind(java.nio.file.Path.of(path));
                    com.nododiiiii.ponderer.application.JavaSceneWorkspace.track(scene);
                    refreshSourceWritable();
                    setInfoMessage(UIText.of("ponderer.ui.java_source.bound", path));
                    rebuildListPreservingScroll();
                } catch (Exception error) {
                    setErrorMessage(UIText.of("ponderer.ui.save_error.java_scene", error.getMessage()));
                }
            }));
    }

    private static DslScene.DslStep deepCopy(DslScene.DslStep step) {
        return StepClipboard.copy(step);
    }

    private boolean isActionDisabled(int actionId, int rowIndex) {
        if (!canWrite()) return true;
        List<DslScene.DslStep> steps = getSteps();
        if (steps.isEmpty()) {
            return false;
        }

        DslScene.DslStep first = steps.get(0);
        if (first == null || first.type == null) {
            return false;
        }
        boolean firstIsSceneStart = "show_structure".equalsIgnoreCase(first.type)
            || "show_interface".equalsIgnoreCase(first.type);
        if (!firstIsSceneStart) {
            return false;
        }

        if (rowIndex == 0 && (actionId == 5 || actionId == 0 || actionId == 1)) {
            return true;
        }
        if (rowIndex == 1 && actionId == 0) {
            return true;
        }
        return false;
    }

    private List<net.minecraft.network.chat.Component> copyButtonTooltip() {
        return List.of(
            Component.literal(UIText.of("ponderer.ui.scene_editor.btn.copy")),
            Component.literal(UIText.of("ponderer.ui.scene_editor.btn.copy.multi_select"))
                .withStyle(ChatFormatting.DARK_GRAY));
    }

    private List<net.minecraft.network.chat.Component> pasteButtonTooltip() {
        return List.of(net.minecraft.network.chat.Component.literal(UIText.of("ponderer.ui.scene_editor.btn.paste_after")));
    }

    private void copyStep(int index) {
        List<DslScene.DslStep> steps = getSteps();
        if (index >= 0 && index < steps.size()) {
            copiedSteps.clear();
            DslScene.DslStep step = steps.get(index);
            copiedSteps.put(step, deepCopy(step));
            updateClipboardFromSelection();
            rebuildListPreservingScroll();
        }
    }

    private void toggleStepCopy(int index) {
        List<DslScene.DslStep> steps = getSteps();
        if (index < 0 || index >= steps.size()) {
            return;
        }
        DslScene.DslStep step = steps.get(index);
        if (copiedSteps.containsKey(step)) {
            copiedSteps.remove(step);
        } else {
            copiedSteps.put(step, deepCopy(step));
        }
        updateClipboardFromSelection();
        rebuildListPreservingScroll();
    }

    private void updateClipboardFromSelection() {
        // The list order, rather than the order of right-clicks, determines paste order.
        StepClipboard.setContents(copiedSteps, getSteps().stream()
            .filter(copiedSteps::containsKey)
            .map(copiedSteps::get)
            .toList());
    }

    private void openInsertAfter(int afterIndex) {
        if (!requireWritable()) return;
        rememberCurrentListScroll();
        ScreenOpener.open(new StepTypeSelectorScreen(scene, sceneIndex, this, 0, afterIndex));
    }

    private void pasteAfter(int afterIndex) {
        if (!requireWritable()) return;
        if (StepClipboard.isOwnedBy(copiedSteps) && !copiedSteps.isEmpty()) {
            updateClipboardFromSelection();
        }
        if (StepClipboard.contents().isEmpty()) {
            return;
        }
        if (insertStepsAndSave(afterIndex, StepClipboard.contents().stream().map(SceneEditorScreen::deepCopy).toList(), this)) {
            rebuildListPreservingScroll();
        }
    }

    private void performUndo() {
        restoreHistory(false);
    }

    private void performRedo() {
        restoreHistory(true);
    }

    private void restoreHistory(boolean redo) {
        if (!requireWritable() || !hasSelectedSegment()) return;
        var history = undoManager();
        var steps = history.peek(redo);
        if (steps == null) return;
        var previous = getSteps();
        var candidate = SceneCodec.snapshot(scene);
        candidate.scenes.get(sceneIndex).steps = steps;
        if (!saveToFile(candidate, this)) return;
        if (!lastSaveMerged) {
            if (redo) history.redo(previous);
            else history.undo(previous);
        }
        copiedSteps.clear();
        rebuildListPreservingScroll();
    }

    private List<DslScene.DslStep> getSteps() { return session.steps(); }

    private List<DslScene.SceneSegment> getScenes() {
        if (scene.scenes != null && !scene.scenes.isEmpty()) {
            return scene.scenes;
        }
        List<DslScene.SceneSegment> result = new ArrayList<>();
        DslScene.SceneSegment fallback = new DslScene.SceneSegment();
        fallback.steps = new ArrayList<>();
        result.add(fallback);
        return result;
    }

    private String screenTitleText() {
        String sceneTitle = scene.title != null && !scene.title.isEmpty() ? scene.title.resolve() : scene.id;
        return UIText.of("ponderer.ui.scene_editor.title", sceneTitle);
    }

    private String screenSubtitleText() {
        int sceneCount = getSceneCount();
        String currentSceneName = currentSceneName();
        if (com.nododiiiii.ponderer.runtime.api.SceneVariants.hasAlternative(scene)) {
            currentSceneName = UIText.of(scene.exported ? "ponderer.ui.scene_editor.version.exported"
                : "ponderer.ui.scene_editor.version.original") + " · " + currentSceneName;
        }
        if (sceneCount > 1) {
            return "[" + (sceneIndex + 1) + "/" + sceneCount + ": " + currentSceneName + "]";
        }
        return currentSceneName;
    }

    private boolean canWrite() {
        return sourceWritable;
    }

    private void refreshSourceWritable() {
        // Cache for button rendering. Recheck on editor entry and before actions that require write access.
        sourceWritable = com.nododiiiii.ponderer.application.JavaSceneWorkspace.writable(scene);
    }

    private boolean requireWritable() {
        return requireWritable(this);
    }

    private boolean requireWritable(AbstractDeclarativeScreen feedback) {
        refreshSourceWritable();
        if (canWrite()) return true;
        feedback.acceptFeedback(Component.translatable("ponderer.ui.java_source.readonly"), FeedbackLevel.ERROR);
        return false;
    }

    private void switchVersion() {
        var previous = com.nododiiiii.ponderer.runtime.api.SceneVariants.preference(scene);
        var next = com.nododiiiii.ponderer.runtime.api.SceneVariants.selectNext(scene);
        if (next == scene) return;
        try {
            com.nododiiiii.ponderer.application.SceneRefreshCoordinator.reloadPonderIndex();
        } catch (RuntimeException failure) {
            com.nododiiiii.ponderer.runtime.api.SceneVariants.restorePreference(scene, previous);
            try { com.nododiiiii.ponderer.application.SceneRefreshCoordinator.reloadPonderIndex(); }
            catch (RuntimeException recovery) { failure.addSuppressed(recovery); }
            com.nododiiiii.ponderer.application.SceneRefreshCoordinator.reportFailure(failure);
            return;
        }
        int nextIndex = Math.min(sceneIndex, Math.max(0, next.scenes.size() - 1));
        Minecraft.getInstance().setScreen(new SceneEditorScreen(next, nextIndex, ponderReturnState));
    }

    private String currentSceneName() {
        int sceneCount = getSceneCount();
        if (sceneIndex >= 0 && sceneIndex < sceneCount && scene.scenes != null && sceneIndex < scene.scenes.size()) {
            DslScene.SceneSegment currentScene = scene.scenes.get(sceneIndex);
            if (currentScene.title != null && !currentScene.title.isEmpty()) {
                return currentScene.title.resolve();
            }
            if (currentScene.id != null && !currentScene.id.isBlank()) {
                return currentScene.id;
            }
        }
        return scene.id != null ? scene.id : String.valueOf(sceneIndex + 1);
    }

    boolean insertStepAndSave(int afterIndex, DslScene.DslStep newStep, AbstractStepEditorScreen editor) {
        return insertStepsAndSave(afterIndex, List.of(newStep), editor);
    }

    private boolean insertStepsAndSave(int afterIndex, List<DslScene.DslStep> newSteps, AbstractDeclarativeScreen feedback) {
        return editStepsAndSave(steps -> {
            int insertedIndex = afterIndex >= 0 && afterIndex < steps.size() ? afterIndex + 1 : steps.size();
            for (DslScene.DslStep newStep : newSteps) {
                steps.add(insertedIndex, newStep);
                if (isShowInterfaceStep(newStep)) {
                    pruneFollowingInterfaceSlotSteps(steps, insertedIndex);
                }
                insertedIndex++;
            }
        }, feedback);
    }

    boolean replaceStepAndSave(int index, DslScene.DslStep newStep, AbstractStepEditorScreen editor) {
        if (!hasSelectedSegment() || index < 0 || index >= getSteps().size() || getSteps().get(index) == null) {
            editor.acceptFeedback(Component.translatable("ponderer.ui.save_error.scene_changed"), FeedbackLevel.ERROR);
            return false;
        }
        return editStepsAndSave(steps -> {
            DslScene.DslStep oldStep = steps.get(index);
            newStep.id = oldStep.id;
            newStep.extensionData = oldStep.extensionData == null ? null : oldStep.extensionData.deepCopy();
            steps.set(index, newStep);
            if (didShowInterfaceContextChange(oldStep, newStep)) {
                pruneFollowingInterfaceSlotSteps(steps, index);
            }
        }, editor);
    }

    private boolean editStepsAndSave(EditCommand edit, AbstractDeclarativeScreen feedback) {
        if (!requireWritable(feedback)) return false;
        if (!hasSelectedSegment()) {
            feedback.acceptFeedback(Component.translatable("ponderer.ui.save_error.scene_changed"), FeedbackLevel.ERROR);
            return false;
        }
        List<DslScene.DslStep> previousSteps = getSteps();
        DslScene candidate = SceneCodec.snapshot(scene);
        // Retain unchanged step identities for the scene editor's clipboard selection.
        List<DslScene.DslStep> draftSteps = new ArrayList<>(previousSteps);
        edit.apply(draftSteps);
        candidate.scenes.get(sceneIndex).steps = draftSteps;
        if (!saveToFile(candidate, feedback)) return false;
        if (!lastSaveMerged) undoManager().saveState(previousSteps);
        return true;
    }

    private boolean hasSelectedSegment() {
        return scene.scenes != null && sceneIndex >= 0 && sceneIndex < scene.scenes.size()
            && scene.scenes.get(sceneIndex) != null;
    }

    private static boolean isShowInterfaceStep(@Nullable DslScene.DslStep step) {
        return step != null && step.type != null && "show_interface".equalsIgnoreCase(step.type);
    }

    private static boolean didShowInterfaceContextChange(@Nullable DslScene.DslStep oldStep,
                                                         @Nullable DslScene.DslStep newStep) {
        if (!isShowInterfaceStep(newStep)) {
            return false;
        }
        if (!isShowInterfaceStep(oldStep)) {
            return true;
        }
        return !Objects.equals(oldStep.block, newStep.block)
            || !Objects.equals(oldStep.blockProperties, newStep.blockProperties);
    }

    private static void pruneFollowingInterfaceSlotSteps(List<DslScene.DslStep> steps, int showInterfaceIndex) {
        for (int i = showInterfaceIndex + 1; i < steps.size();) {
            DslScene.DslStep step = steps.get(i);
            if (isShowInterfaceStep(step)) {
                break;
            }
            if (step != null && step.type != null && "change_interface_slot".equalsIgnoreCase(step.type)) {
                steps.remove(i);
                continue;
            }
            i++;
        }
    }

    public void removeStepAndSave(int index) {
        if (index >= 0 && index < getSteps().size() && editStepsAndSave(steps -> steps.remove(index), this)) {
            rebuildListPreservingScroll();
        }
    }

    private void moveStepUp(int index) {
        if (index > 0 && index < getSteps().size()
            && editStepsAndSave(steps -> java.util.Collections.swap(steps, index, index - 1), this)) {
            rebuildListPreservingScroll();
        }
    }

    private void moveStepDown(int index) {
        if (index >= 0 && index < getSteps().size() - 1
            && editStepsAndSave(steps -> java.util.Collections.swap(steps, index, index + 1), this)) {
            rebuildListPreservingScroll();
        }
    }

    private void openSplitTypeSelector() {
        if (!requireWritable()) return;
        rememberCurrentListScroll();
        ScreenOpener.open(new SceneTypeSelectorScreen(this));
    }

    boolean insertSplitStep(String startStepType, SceneTypeSelectorScreen selector) {
        // The new Ponder flow selects its first segment before this editor is opened.
        if (!requireWritable(selector)) return false;
        boolean firstSegment = scene.scenes == null || scene.scenes.isEmpty();
        if (!firstSegment && !hasSelectedSegment()) {
            selector.acceptFeedback(Component.translatable("ponderer.ui.save_error.scene_changed"), FeedbackLevel.ERROR);
            return false;
        }

        DslScene.DslStep startStep = new DslScene.DslStep();
        startStep.type = startStepType;
        DslScene.DslStep idleStep = new DslScene.DslStep();
        idleStep.type = "idle";
        idleStep.duration = 20;
        DslScene.SceneSegment segment = new DslScene.SceneSegment();
        segment.id = firstSegment ? "scene_1" : generateUniqueSegmentId(scene);
        segment.steps = new ArrayList<>(List.of(startStep, idleStep));

        DslScene candidate = SceneCodec.snapshot(scene);
        if (firstSegment) candidate.scenes = new ArrayList<>();
        int newSceneIndex = firstSegment ? 0 : sceneIndex + 1;
        candidate.scenes.add(newSceneIndex, segment);
        if (!saveToFile(candidate, selector)) return false;

        sceneIndex = indexOfSegment(segment.id, newSceneIndex);
        session.selectSegment(sceneIndex);
        rememberListScroll(0);
        clearCurrentPonderHistory();
        ScreenOpener.open(new SceneDescEditorScreen(scene, sceneIndex, this, true));
        return true;
    }

    private static String generateUniqueSegmentId(DslScene scene) {
        Set<String> existing = new HashSet<>();
        if (scene.scenes != null) {
            for (DslScene.SceneSegment segment : scene.scenes) {
                if (segment != null && segment.id != null) {
                    existing.add(segment.id);
                }
            }
        }
        java.util.concurrent.ThreadLocalRandom rng = java.util.concurrent.ThreadLocalRandom.current();
        String candidate;
        do {
            candidate = "s_" + Integer.toHexString(rng.nextInt(0x10000, 0xFFFFF));
        } while (existing.contains(candidate));
        return candidate;
    }

    int selectedSegment() { return sceneIndex; }

    boolean incorporatedDiskEdits() { return lastSaveMerged; }

    private int indexOfSegment(String id, int fallback) {
        if (scene.scenes == null || scene.scenes.isEmpty()) return 0;
        if (id != null) for (int i = 0; i < scene.scenes.size(); i++) {
            var segment = scene.scenes.get(i);
            if (segment != null && id.equals(segment.id)) return i;
        }
        return Math.clamp(fallback, 0, scene.scenes.size() - 1);
    }

    SaveOutcome persist(DslScene document) {
        String selected = document.scenes != null && sceneIndex >= 0 && sceneIndex < document.scenes.size()
            && document.scenes.get(sceneIndex) != null ? document.scenes.get(sceneIndex).id : null;
        var outcome = saves.save(document);
        if (outcome.persisted()) {
            lastSaveMerged = outcome.merged();
            if (lastSaveMerged) {
                clearCurrentPonderHistory();
                copiedSteps.clear();
            } else if (!copiedSteps.isEmpty() && selected != null) {
                // Metadata forms copy steps, and Java saves reparse their calls with fresh IDs.
                // The submitted and saved step order agree when no external edit was incorporated.
                var submitted = StepEditorContext.getStepsForScene(document, sceneIndex);
                var saved = StepEditorContext.getStepsForScene(outcome.document(), sceneIndex);
                if (submitted != null && saved != null && submitted.size() == saved.size()) {
                    var selection = new java.util.HashMap<String, DslScene.DslStep>();
                    copiedSteps.forEach((step, copy) -> selection.put(step.id, copy));
                    copiedSteps.clear();
                    for (int i = 0; i < submitted.size(); i++) {
                        var step = submitted.get(i);
                        if (step != null && selection.containsKey(step.id)) copiedSteps.put(saved.get(i), selection.get(step.id));
                    }
                }
            }
            session.acceptSaved(outcome.document());
            sceneIndex = indexOfSegment(selected, sceneIndex);
            session.selectSegment(sceneIndex);
        }
        return outcome;
    }

    private boolean saveToFile(DslScene document, AbstractDeclarativeScreen feedback) {
        var outcome = persist(document);
        if (!outcome.persisted()) {
            feedback.acceptFeedback(Component.literal(WorkspaceMessages.saveError(outcome.persistence())), FeedbackLevel.ERROR);
            return false;
        }
        if (outcome.refreshFailure() != null) {
            setErrorMessage(UIText.of("ponderer.ui.save_error.refresh_after_save", outcome.refreshFailure().getMessage()));
            return true;
        }
        clearStatusMessages();
        if (Minecraft.getInstance().screen == this) {
            preview.load(scene, sceneIndex);
        }
        return true;
    }

    private void confirmDeleteScene() {
        if (!requireWritable()) return;
        int sceneCount = getSceneCount();

        if (sceneCount > 1 && scene.scenes != null && !scene.scenes.isEmpty()) {
            PondererDialogScreen.confirm(this,
                List.of(Component.translatable("ponderer.ui.scene_editor.delete_scene_title")),
                List.of(Component.translatable(
                    "ponderer.ui.scene_editor.delete_scene_msg",
                    currentSceneName())),
                confirmed -> {
                    if (confirmed) {
                        deleteCurrentScene();
                    }
                });
            return;
        }

        PondererDialogScreen.confirm(this,
            List.of(Component.translatable("ponderer.ui.scene_editor.delete_ponder_title")),
            List.of(Component.translatable(
                "ponderer.ui.scene_editor.delete_ponder_msg",
                scene.id)),
            confirmed -> {
                if (confirmed) {
                    deletePonderAndExit();
                }
            });
    }

    private void deleteCurrentScene() {
        if (!requireWritable()) return;
        if (scene.scenes != null && scene.scenes.size() > 1
            && sceneIndex >= 0 && sceneIndex < scene.scenes.size()) {
            DslScene candidate = SceneCodec.snapshot(scene);
            candidate.scenes.remove(sceneIndex);
            if (!saveToFile(candidate, this)) return;
            clearCurrentPonderHistory();
            rememberListScroll(0);
            Minecraft.getInstance().setScreen(this);
        }
    }

    private void deletePonderAndExit() {
        if (!requireWritable()) return;
        if (scene.runtimeSource != null) {
            DslScene candidate = SceneCodec.snapshot(scene);
            candidate.scenes = new ArrayList<>();
            if (saveToFile(candidate, this)) Minecraft.getInstance().setScreen(null);
            return;
        }
        clearCurrentPonderHistory();
        boolean deleted = com.nododiiiii.ponderer.workspace.api.WorkspaceAccess.get().scenes().deleteSceneLocal(scene.id);
        Minecraft mc = Minecraft.getInstance();
        mc.setScreen(null);
        if (deleted) {
            com.nododiiiii.ponderer.application.SceneRefreshCoordinator.refreshAndReport();
        }
    }

    private boolean cancelAndExit() {
        reopenPonderUi(false);
        return true;
    }

    private void reloadAndExit() {
        reopenPonderUi(true);
    }

    private void reopenPonderUi(boolean reloadFromDisk) {
        Minecraft mc = Minecraft.getInstance();
        PonderScreenNavigation.restoreReturnState(ponderReturnState);
        mc.setScreen(null);

        final net.minecraft.resources.ResourceLocation reopenId =
            com.nododiiiii.ponderer.runtime.api.SceneItemBindings.firstItem(scene);
        final String targetSceneId = computeCurrentSceneId();
        final String nbtFilter = com.nododiiiii.ponderer.runtime.api.SceneItemBindings.firstNbtFilter(scene);

        mc.execute(() -> {
            if (reloadFromDisk) {
                if (com.nododiiiii.ponderer.application.SceneRefreshCoordinator.refreshAndReport() < 0) return;
            }
            if (reopenId != null && net.createmod.ponder.foundation.PonderIndex.getSceneAccess().doScenesExistForId(reopenId)) {
                net.createmod.ponder.foundation.ui.PonderUI ui;
                if (nbtFilter != null && !nbtFilter.isBlank()) {
                    ui = net.createmod.ponder.foundation.ui.PonderUI.of(buildFilteredStack(reopenId, nbtFilter));
                } else {
                    ui = net.createmod.ponder.foundation.ui.PonderUI.of(reopenId);
                }
                if (targetSceneId != null) {
                    navigateToScene(ui, targetSceneId);
                }
                mc.setScreen(ui);
            }
        });
    }

    private static net.minecraft.world.item.ItemStack buildFilteredStack(net.minecraft.resources.ResourceLocation itemId,
                                                                         String nbtFilter) {
        return com.nododiiiii.ponderer.runtime.api.NbtSceneFilter.createStack(itemId, nbtFilter);
    }

    @Nullable
    private String computeCurrentSceneId() {
        net.minecraft.resources.ResourceLocation baseId = net.minecraft.resources.ResourceLocation.tryParse(scene.id);
        if (baseId == null) {
            return null;
        }
        String basePath = baseId.getPath();
        List<DslScene.SceneSegment> sceneList = getScenes();
        if (sceneList.size() <= 1) {
            return "ponderer:" + basePath;
        }
        if (sceneIndex < 0 || sceneIndex >= sceneList.size()) {
            return "ponderer:" + basePath;
        }
        DslScene.SceneSegment current = sceneList.get(sceneIndex);
        String suffix = current.id != null && !current.id.isBlank() ? current.id : String.valueOf(sceneIndex + 1);
        return "ponderer:" + basePath + "_" + suffix;
    }

    private static void navigateToScene(net.createmod.ponder.foundation.ui.PonderUI ui, String targetSceneId) {
        com.nododiiiii.ponderer.runtime.mixin.PonderUIAccessor accessor = (com.nododiiiii.ponderer.runtime.mixin.PonderUIAccessor) (Object) ui;
        List<net.createmod.ponder.foundation.PonderScene> scenes = accessor.ponderer$getScenes();
        for (int i = 0; i < scenes.size(); i++) {
            if (targetSceneId.equals(scenes.get(i).getId().toString())) {
                accessor.ponderer$setIndex(i);
                accessor.ponderer$getLazyIndex().chase(i, 1.0f / 3, net.createmod.catnip.animation.LerpedFloat.Chaser.EXP);
                accessor.ponderer$getLazyIndex().startWithValue(i);
                break;
            }
        }
    }


}
