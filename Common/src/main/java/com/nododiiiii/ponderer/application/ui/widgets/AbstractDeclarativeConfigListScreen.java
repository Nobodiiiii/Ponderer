package com.nododiiiii.ponderer.application.ui.widgets;

import com.nododiiiii.ponderer.support.ui.UIText;
import net.createmod.catnip.config.ui.ConfigHelper;
import net.createmod.catnip.config.ui.ConfigScreen;
import net.neoforged.neoforge.common.ModConfigSpec;

import javax.annotation.Nullable;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;

public abstract class AbstractDeclarativeConfigListScreen extends AbstractDeclarativeFormScreen {

    private static final System.Logger LOGGER = System.getLogger(AbstractDeclarativeConfigListScreen.class.getName());

    public enum ConfigScope {
        CLIENT,
        SERVER
    }

    private final String modId;
    protected final ConfigScope scope;
    protected final ModConfigSpec spec;

    protected AbstractDeclarativeConfigListScreen(@Nullable net.minecraft.client.gui.screens.Screen parent,
                                                  String modId, String scopeKey, String titleKey,
                                                  ConfigScope scope, ModConfigSpec spec) {
        super(parent, scopeKey, titleKey);
        this.modId = modId;
        this.scope = scope;
        this.spec = spec;
        ConfigScreen.modID = modId;
        ConfigHelper.changes.clear();
    }

    @Override
    protected void init() {
        ConfigScreen.modID = modId;
        super.init();
    }

    @Override
    protected boolean hasUnsavedChanges() {
        return !ConfigHelper.changes.isEmpty();
    }

    @Override
    protected int getUnsavedChangeCount() {
        return ConfigHelper.changes.size();
    }

    @Override
    protected boolean saveEdits() {
        var values = spec.getValues();
        var previousValues = new LinkedHashMap<ModConfigSpec.ConfigValue<Object>, Object>();
        try {
            for (String path : ConfigHelper.changes.keySet()) {
                ModConfigSpec.ConfigValue<Object> value = values.get(path);
                previousValues.put(value, value.get());
                value.set(ConfigHelper.getValue(path, value));
            }
            spec.save();
        } catch (RuntimeException error) {
            previousValues.forEach(ModConfigSpec.ConfigValue::set);
            LOGGER.log(System.Logger.Level.ERROR, "Could not save config for " + modId, error);
            setErrorMessage(UIText.of("ponderer.ui.mod_config.save_failed"));
            return false;
        }

        // A reload listener can restore the old values when it cannot persist the change.
        for (String path : ConfigHelper.changes.keySet()) {
            ModConfigSpec.ConfigValue<Object> value = values.get(path);
            if (!Objects.equals(value.get(), ConfigHelper.getValue(path, value))) {
                setErrorMessage(UIText.of("ponderer.ui.mod_config.save_failed"));
                return false;
            }
        }
        ConfigHelper.changes.clear();
        clearStatusMessages();
        rebuildListPreservingScroll();
        return true;
    }

    @Override
    protected void discardEdits() {
        ConfigHelper.changes.clear();
        rebuildListPreservingScroll();
    }

    protected final void addStringConfigEntry(String labelKey,
                                              @Nullable String hintKey, @Nullable String tooltipKey,
                                              ModConfigSpec.ConfigValue<String> value) {
        appendEntry(new LocalizedStringConfigEntry(labelKey, hintKey, tooltipKey, value, specOf(value)));
    }

    protected final void addBooleanConfigEntry(String labelKey,
                                               @Nullable String tooltipKey,
                                               ModConfigSpec.ConfigValue<Boolean> value) {
        appendEntry(new LocalizedBooleanConfigEntry(labelKey, tooltipKey, value, specOf(value)));
    }

    protected final void addIntegerConfigEntry(String labelKey,
                                               @Nullable String hintKey, @Nullable String tooltipKey,
                                               ModConfigSpec.ConfigValue<Integer> value) {
        appendEntry(new LocalizedIntegerConfigEntry(labelKey, hintKey, tooltipKey, value, specOf(value)));
    }

    protected final void addDoubleConfigEntry(String labelKey,
                                              @Nullable String tooltipKey,
                                              ModConfigSpec.DoubleValue value) {
        appendEntry(new LocalizedDoubleConfigEntry(labelKey, tooltipKey, value, specOf(value)));
    }

    protected final <T> void addChoiceConfigEntry(String labelKey, @Nullable String tooltipKey, int buttonWidth,
                                               ModConfigSpec.ConfigValue<T> value,
                                               List<String> optionLabelKeys, List<T> optionValues) {
        addChoiceConfigEntry(labelKey, tooltipKey, buttonWidth, value, optionLabelKeys, optionValues, null);
    }

    protected final <T> void addChoiceConfigEntry(String labelKey, @Nullable String tooltipKey, int buttonWidth,
                                              ModConfigSpec.ConfigValue<T> value,
                                              List<String> optionLabelKeys, List<T> optionValues,
                                               @Nullable Runnable onChanged) {
        appendEntry(new LocalizedChoiceConfigEntry<>(
            labelKey, tooltipKey, buttonWidth, value, specOf(value), optionLabelKeys, optionValues, onChanged));
    }

    private <T> ModConfigSpec.ValueSpec specOf(ModConfigSpec.ConfigValue<T> value) {
        return value.getSpec();
    }
}
