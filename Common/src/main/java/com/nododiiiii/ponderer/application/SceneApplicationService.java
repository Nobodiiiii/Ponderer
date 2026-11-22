package com.nododiiiii.ponderer.application;

import com.nododiiiii.ponderer.application.api.SaveOutcome;
import com.nododiiiii.ponderer.scene.*;
import com.nododiiiii.ponderer.workspace.api.Workspace;
import com.nododiiiii.ponderer.workspace.api.WorkspaceResults.LocalSaveResult;
import java.nio.file.*;

/** One editing session, shared by the step, description and trigger forms. */
public final class SceneApplicationService {
    private final Workspace workspace;
    private DslScene baseline;
    private Path path;
    private boolean existed;
    private SceneTextBundle javaBase;
    private RuntimeException baselineError;

    public SceneApplicationService(Workspace workspace, DslScene initial) {
        this.workspace = workspace;
        accept(initial);
        if (initial.runtimeSource == null) {
            path = workspace.layout().resolveLocalScenePath(initial);
            existed = path != null && Files.exists(path);
        }
    }

    private void accept(DslScene document) {
        if (document.runtimeSource != null) {
            baselineError = null;
            try { javaBase = SceneTextBundle.forEditBaseline(document); }
            catch (RuntimeException failure) { baselineError = failure; }
        } else {
            baseline = SceneCodec.snapshot(document);
            workspace.scenes().sanitizeScene(baseline);
        }
    }

    public SaveOutcome save(DslScene scene) {
        if (scene.runtimeSource != null) {
            if (baselineError != null) {
                var failure = LocalSaveResult.failure(baselineError.getMessage(), "ponderer.ui.save_error.java_scene", baselineError.getMessage());
                return new SaveOutcome(failure, SceneRefreshCoordinator.version(), null, null);
            }
            var outcome = JavaSceneWorkspace.save(scene, javaBase);
            if (outcome.persisted()) accept(outcome.document());
            return outcome;
        }
        var saved = workspace.scenes().saveEdit(baseline, scene, path, existed);
        if (!saved.result().isSuccess()) return new SaveOutcome(saved.result(), SceneRefreshCoordinator.version(), null, null);
        path = saved.result().path();
        existed = true;
        accept(saved.document());
        try {
            SceneRefreshCoordinator.refresh();
            return new SaveOutcome(saved.result(), SceneRefreshCoordinator.version(), null, saved.document(), saved.document() != scene);
        } catch (RuntimeException error) {
            com.mojang.logging.LogUtils.getLogger().error("Scene saved, but Ponder refresh failed; /ponderer reload can retry", error);
            com.nododiiiii.ponderer.feedback.ClientFeedback.chat(net.minecraft.network.chat.Component.translatable(
                "ponderer.ui.save_error.refresh_after_save", error.getMessage()));
            return new SaveOutcome(saved.result(), SceneRefreshCoordinator.version(), error, saved.document(), saved.document() != scene);
        }
    }
}
