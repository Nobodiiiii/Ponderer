package com.nododiiiii.ponderer.application.ui;

import com.nododiiiii.ponderer.support.ui.UIText;
import com.nododiiiii.ponderer.Config;
import com.nododiiiii.ponderer.Ponderer;
import com.nododiiiii.ponderer.application.ui.widgets.AbstractDeclarativeConfigListScreen;
import com.nododiiiii.ponderer.application.ui.widgets.ConfigEntries;
import com.nododiiiii.ponderer.application.ui.widgets.DeclarativeFormEntry;
import com.nododiiiii.ponderer.application.ui.widgets.EditorUiScaleConfigEntry;
import com.nododiiiii.ponderer.runtime.api.RuntimeFeature;
import com.nododiiiii.ponderer.runtime.api.RuntimeFeatures.Policy;
import com.nododiiiii.ponderer.runtime.api.RuntimeOption;
import com.nododiiiii.ponderer.runtime.config.RuntimeClientConfig;
import com.nododiiiii.ponderer.runtime.config.RuntimeClientConfig.Section;
import net.minecraft.client.gui.screens.Screen;

import java.util.List;

public class PondererGeneralConfigScreen extends AbstractDeclarativeConfigListScreen {
    private static final String RUNTIME_PREFIX = "ponderer.ui.mod_config.runtime.";
    private static final List<String> POLICY_LABELS = List.of(
        RUNTIME_PREFIX + "auto", RUNTIME_PREFIX + "on", RUNTIME_PREFIX + "off");
    private static final List<Policy> POLICIES = List.of(Policy.AUTO, Policy.ON, Policy.OFF);

    public PondererGeneralConfigScreen(Screen parent) {
        super(parent,
            Ponderer.MODID,
            "ponderer.ui.scope.config",
            "ponderer.ui.mod_config.general.title",
            ConfigScope.CLIENT,
            RuntimeClientConfig.SPEC, Config.CLIENT_SPEC);
        setInfoMessage(UIText.of("ponderer.ui.preview.config.restart_note"));
    }

    @Override
    protected void collectFormEntries(List<DeclarativeFormEntry> entries) {
        entries.add(FieldSpecs.sectionHeader(() -> UIText.of("ponderer.ui.scope.editor")));
        entries.add(screen -> screen.appendBuiltEntry(new EditorUiScaleConfigEntry()));
        entries.add(ConfigEntries.booleanEntry(
            "ponderer.ui.mod_config.developer_mode",
            "ponderer.ui.mod_config.developer_mode.tooltip",
            Config.DEVELOPER_MODE));
        entries.add(ConfigEntries.booleanEntry(
            "ponderer.ui.mod_config.default_editable",
            "ponderer.ui.mod_config.default_editable.tooltip",
            Config.DEFAULT_EDITABLE));

        addRuntimeHeader(entries, Section.PLAYER_OPTIONS);
        String hideControls = "ponderer.ui.preview.config.hide_controls";
        entries.add(ConfigEntries.booleanEntry(hideControls, hideControls + ".tooltip", RuntimeClientConfig.HIDE_PREVIEW_CONTROLS));
        String defaultTextProgress = "ponderer.ui.mod_config.default_text_progress";
        entries.add(ConfigEntries.booleanEntry(defaultTextProgress, defaultTextProgress + ".tooltip",
            RuntimeClientConfig.DEFAULT_TEXT_PROGRESS));
        addRuntimeOptions(entries, Section.PLAYER_OPTIONS);

        addRuntimeHeader(entries, Section.TIMELINE_OPTIONS);
        addRuntimeOptions(entries, Section.TIMELINE_OPTIONS);

        entries.add(FieldSpecs.sectionHeader(() -> UIText.of("ponderer.ui.mod_config.general.sync")));
        entries.add(ConfigEntries.choiceEntry(
            "ponderer.ui.mod_config.auto_sync_server_ponders",
            "ponderer.ui.mod_config.auto_sync_server_ponders.tooltip",
            Config.AUTO_SYNC_SERVER_PONDERS,
            100,
            List.of("ponderer.ui.mod_config.auto_sync_server_ponders.auto",
                "ponderer.ui.mod_config.auto_sync_server_ponders.on",
                "ponderer.ui.mod_config.auto_sync_server_ponders.off"),
            List.of("auto", "on", "off")));

        entries.add(FieldSpecs.sectionHeader(() -> UIText.of("ponderer.ui.mod_config.general.resource_packs")));
        entries.add(ConfigEntries.booleanEntry(
            "ponderer.ui.mod_config.pack_orphan_prompt",
            "ponderer.ui.mod_config.pack_orphan_prompt.tooltip",
            Config.PACK_ORPHAN_PROMPT));

        addRuntimeHeader(entries, Section.FIXES);
        addRuntimeOptions(entries, Section.FIXES);

        addRuntimeHeader(entries, Section.STARTUP_MODULES);
        for (RuntimeFeature feature : RuntimeFeature.values()) {
            String label = RUNTIME_PREFIX + feature.key();
            entries.add(ConfigEntries.choiceEntry(label, label + ".tooltip", RuntimeClientConfig.featureValue(feature),
                76, POLICY_LABELS, POLICIES));
        }
    }

    private void addRuntimeHeader(List<DeclarativeFormEntry> entries, Section section) {
        entries.add(FieldSpecs.sectionHeader(() -> UIText.of(RUNTIME_PREFIX + section.key())));
    }

    private void addRuntimeOptions(List<DeclarativeFormEntry> entries, Section section) {
        for (RuntimeOption option : section.options()) {
            String label = RUNTIME_PREFIX + option.key();
            entries.add(ConfigEntries.booleanEntry(label, label + ".tooltip", RuntimeClientConfig.optionValue(option)));
        }
    }

    @Override
    protected boolean saveEdits() {
        String previousScale = Config.EDITOR_UI_SCALE.get();
        if (!super.saveEdits()) {
            return false;
        }
        if (!previousScale.equals(Config.EDITOR_UI_SCALE.get()) && minecraft != null && minecraft.screen == this) {
            resize(minecraft, width, height);
        }
        setInfoMessage(UIText.of("ponderer.ui.preview.config.saved"));
        return true;
    }
}
