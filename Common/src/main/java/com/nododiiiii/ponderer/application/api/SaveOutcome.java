package com.nododiiiii.ponderer.application.api;

import com.nododiiiii.ponderer.workspace.api.WorkspaceResults.LocalSaveResult;
import com.nododiiiii.ponderer.scene.DslScene;
import javax.annotation.Nullable;

/** Persistence success remains distinct from a subsequent catalog/refresh failure. */
public record SaveOutcome(LocalSaveResult persistence, long catalogVersion,
                          @Nullable RuntimeException refreshFailure, @Nullable DslScene document, boolean merged) {
    public SaveOutcome(LocalSaveResult persistence, long catalogVersion, @Nullable RuntimeException refreshFailure,
                       @Nullable DslScene document) {
        this(persistence, catalogVersion, refreshFailure, document, false);
    }
    public boolean persisted() { return persistence.isSuccess(); }
}
