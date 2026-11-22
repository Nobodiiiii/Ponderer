package com.nododiiiii.ponderer.application.ui;

import com.nododiiiii.ponderer.application.command.PondererClientCommands;
import com.nododiiiii.ponderer.feedback.ClientFeedback;
import com.nododiiiii.ponderer.scene.DslScene;
import com.nododiiiii.ponderer.support.ui.UIText;
import com.nododiiiii.ponderer.util.SafePaths;
import com.nododiiiii.ponderer.workspace.api.WorkspaceAccess;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

import javax.annotation.Nullable;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Map;

public abstract class AbstractStructureStepEditorScreen extends AbstractStepEditorScreen {
    protected final StepTextFieldHandle structureField = new StepTextFieldHandle("structure");

    private record PendingDownload(ResourceLocation source, DslScene.DslStep step, Map<String, String> form) {}

    @Nullable private PendingDownload pendingDownload;
    @Nullable private ResourceLocation downloadedSource;

    protected AbstractStructureStepEditorScreen(Component title, DslScene scene, int sceneIndex,
                                                SceneEditorScreen parent, int editIndex, @Nullable DslScene.DslStep step) {
        super(title, scene, sceneIndex, parent, editIndex, step);
    }

    @Override
    protected void init() {
        super.init();
        updateStructureField();
    }

    @Override
    protected boolean isSaveButtonActive() {
        return pendingDownload == null && super.isSaveButtonActive();
    }

    @Nullable
    protected abstract DslScene.DslStep buildStructureStep();

    @Override
    protected final @Nullable DslScene.DslStep buildStep() {
        return resolveStructure(false);
    }

    @Override
    protected final @Nullable DslScene.DslStep buildStepForSave() {
        return resolveStructure(true);
    }

    @Nullable
    private DslScene.DslStep resolveStructure(boolean downloadIfMissing) {
        if (pendingDownload != null) {
            setInfoMessage(UIText.of("ponderer.ui.show_structure.structure.error.wait_download"));
            return null;
        }
        DslScene.DslStep step = buildStructureStep();
        if (step == null || step.structure == null) return step;
        String structure = step.structure.toLowerCase(Locale.ROOT);
        if (!structure.startsWith("minecraft:") && !structure.startsWith("ponderer:")) return step;

        ResourceLocation source = ResourceLocation.tryParse(step.structure);
        if (source == null) {
            setErrorMessage(UIText.of("ponderer.ui.show_structure.structure.error.invalid_id"));
            return null;
        }
        ResourceLocation target = ResourceLocation.fromNamespaceAndPath("ponderer", source.getPath());
        step.structure = target.toString();
        var structures = WorkspaceAccess.get().structures();
        if (source.equals(downloadedSource) || (source.equals(target)
            && (localStructureExists(target) || structures.ensureBuiltinStructure(target.getPath())))) {
            return step;
        }
        if (!downloadIfMissing) {
            setErrorMessage(UIText.of("ponderer.ui.scene_editor.preview_unavailable"));
            return null;
        }

        pendingDownload = new PendingDownload(source, step, snapshotForm());
        updateStructureField();
        setInfoMessage(UIText.of("ponderer.ui.show_structure.structure.error.wait_download"));
        PondererClientCommands.requestStructureDownload(source);
        return null;
    }

    private static boolean localStructureExists(ResourceLocation id) {
        Path path = SafePaths.resolveNamespacedPath(WorkspaceAccess.get().layout().getStructureDir(), id, "ponderer", ".nbt");
        return path != null && Files.exists(path);
    }

    protected final void openFilePicker() {
        Minecraft.getInstance().setScreen(new StructurePickerScreen(createReturnContext(), snapshotForm(),
            "structure", structureField.getValue()));
    }

    public static boolean onDownloadResult(String sourceId, boolean success, String message) {
        if (!(ClientFeedback.responseScreen() instanceof AbstractStructureStepEditorScreen editor)) return false;
        return editor.finishDownload(sourceId, success, message);
    }

    private boolean finishDownload(String sourceId, boolean success, String message) {
        PendingDownload download = pendingDownload;
        if (download == null || !download.source().toString().equals(sourceId)) return false;
        pendingDownload = null;
        updateStructureField();

        if (!success) {
            setErrorMessage(message == null || message.isBlank()
                ? UIText.of("ponderer.ui.show_structure.structure.error.not_found", sourceId)
                : message);
            return true;
        }

        downloadedSource = download.source();
        // A dialog may still discard this form. Only finish the original save on the unchanged, active form.
        if (Minecraft.getInstance().screen != this || !download.form().equals(snapshotForm())) {
            setInfoMessage(message);
            return true;
        }
        if (commitStep(download.step())) closeAfterStepSave();
        return true;
    }

    private void updateStructureField() {
        if (structureField.widget() != null) {
            structureField.widget().setEditable(pendingDownload == null);
        }
    }
}
