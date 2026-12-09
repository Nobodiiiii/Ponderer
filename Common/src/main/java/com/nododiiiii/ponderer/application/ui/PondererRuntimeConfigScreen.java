package com.nododiiiii.ponderer.application.ui;

import com.nododiiiii.ponderer.application.ui.widgets.AbstractDeclarativeConfigListScreen;
import com.nododiiiii.ponderer.application.ui.widgets.ConfigEntries;
import com.nododiiiii.ponderer.application.ui.widgets.DeclarativeFormEntry;
import com.nododiiiii.ponderer.runtime.api.RuntimeFeature;
import com.nododiiiii.ponderer.runtime.api.RuntimeFeatures.Policy;
import com.nododiiiii.ponderer.runtime.api.RuntimeOption;
import com.nododiiiii.ponderer.runtime.config.RuntimeClientConfig;
import com.nododiiiii.ponderer.support.ui.UIText;
import net.minecraft.client.gui.screens.Screen;

import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

final class PondererRuntimeConfigScreen extends AbstractDeclarativeConfigListScreen {
    private static final String PREFIX = "ponderer.ui.mod_config.runtime.";
    private static final List<String> POLICY_LABELS = List.of(PREFIX + "auto", PREFIX + "on", PREFIX + "off");
    private static final List<Policy> POLICIES = List.of(Policy.AUTO, Policy.ON, Policy.OFF);
    private static final Set<RuntimeOption> FIXES = Set.of(
        RuntimeOption.PLAYER_DEPTH_FIX, RuntimeOption.CAMERA_FACING, RuntimeOption.TRANSLUCENT_SECTIONS);

    PondererRuntimeConfigScreen(Screen parent) {
        super(parent, "pondererlib", "ponderer.ui.scope.config", "ponderer.ui.mod_config.category.runtime",
            ConfigScope.CLIENT, RuntimeClientConfig.SPEC);
        setInfoMessage(UIText.of("ponderer.ui.preview.config.restart_note"));
    }

    @Override
    protected void collectFormEntries(List<DeclarativeFormEntry> entries) {
        entries.add(FieldSpecs.sectionHeader(() -> UIText.of(PREFIX + "player_options")));
        String hideControls = "ponderer.ui.preview.config.hide_controls";
        entries.add(ConfigEntries.booleanEntry(hideControls, hideControls + ".tooltip", RuntimeClientConfig.HIDE_PREVIEW_CONTROLS));
        addOptions(entries, option -> option.key().startsWith("player_options.") && !FIXES.contains(option));

        entries.add(FieldSpecs.sectionHeader(() -> UIText.of(PREFIX + "timeline_options")));
        addOptions(entries, option -> option.key().startsWith("timeline_options."));

        entries.add(FieldSpecs.sectionHeader(() -> UIText.of(PREFIX + "fixes")));
        addOptions(entries, FIXES::contains);

        entries.add(FieldSpecs.sectionHeader(() -> UIText.of(PREFIX + "modules")));
        var values = spec.getValues();
        for (RuntimeFeature feature : RuntimeFeature.values()) {
            String label = PREFIX + feature.key();
            entries.add(ConfigEntries.choiceEntry(label, label + ".tooltip", values.get(feature.key()),
                76, POLICY_LABELS, POLICIES));
        }
    }

    private void addOptions(List<DeclarativeFormEntry> entries, Predicate<RuntimeOption> inSection) {
        var values = spec.getValues();
        for (RuntimeOption option : RuntimeOption.configurableOptions()) {
            if (inSection.test(option)) {
                String label = PREFIX + option.key();
                entries.add(ConfigEntries.booleanEntry(label, label + ".tooltip", values.get(option.key())));
            }
        }
    }

    @Override
    protected boolean saveEdits() {
        if (!super.saveEdits()) return false;
        setInfoMessage(UIText.of("ponderer.ui.preview.config.saved"));
        return true;
    }
}
