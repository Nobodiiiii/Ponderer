package com.nododiiiii.ponderer.application.ui;

import com.nododiiiii.ponderer.support.ui.UIText;
import com.nododiiiii.ponderer.application.ui.widgets.AbstractReadonlyDeclarativeListScreen;
import com.nododiiiii.ponderer.application.ui.widgets.FullButtonListEntry;
import com.nododiiiii.ponderer.application.ui.widgets.SectionHeaderListEntry;
import net.createmod.catnip.config.ui.ConfigScreenList;
import net.minecraft.client.gui.screens.Screen;

import javax.annotation.Nullable;
import java.util.List;

public class SceneTypeSelectorScreen extends AbstractReadonlyDeclarativeListScreen {

    private final SceneEditorScreen sceneEditor;
    private boolean selected;

    public SceneTypeSelectorScreen(SceneEditorScreen sceneEditor) {
        this(sceneEditor, sceneEditor);
    }

    public SceneTypeSelectorScreen(SceneEditorScreen sceneEditor, @Nullable Screen returnScreen) {
        super(returnScreen, "ponderer.ui.scope.editor", "ponderer.ui.scene_selector", UILayoutConstants.EDITOR_LIST_W);
        this.sceneEditor = sceneEditor;
    }

    @Override
    protected void collectEntries(List<ConfigScreenList.Entry> entries) {
        entries.add(new SectionHeaderListEntry(UIText.of("ponderer.ui.scene_selector.desc")));
        entries.add(new FullButtonListEntry(
            UIText.of("ponderer.ui.step.type.show_structure"),
            null,
            () -> selectType("show_structure")));
        entries.add(new FullButtonListEntry(
            UIText.of("ponderer.ui.step.type.show_interface"),
            null,
            () -> selectType("show_interface")));
    }

    private void selectType(String type) {
        if (!selected) selected = sceneEditor.insertSplitStep(type, this);
    }

    @Override
    protected int getEntryHeight() {
        return UILayoutConstants.COMPACT_LIST_ENTRY_H;
    }
}
