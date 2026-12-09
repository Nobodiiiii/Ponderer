package com.nododiiiii.ponderer.application.ui.widgets;

import com.nododiiiii.ponderer.support.ui.UIText;
import net.createmod.catnip.config.ui.ConfigHelper;
import net.neoforged.neoforge.common.ModConfigSpec;

import javax.annotation.Nullable;
import java.util.List;

public class LocalizedChoiceConfigEntry<T> extends ButtonListEntry {

    public LocalizedChoiceConfigEntry(String labelKey, @Nullable String tooltipKey, int buttonWidth,
                                      ModConfigSpec.ConfigValue<T> value, ModConfigSpec.ValueSpec spec,
                                      List<String> optionLabelKeys, List<T> optionValues) {
        this(labelKey, tooltipKey, buttonWidth, value, spec, optionLabelKeys, optionValues, null);
    }

    public LocalizedChoiceConfigEntry(String labelKey, @Nullable String tooltipKey, int buttonWidth,
                                      ModConfigSpec.ConfigValue<T> value, ModConfigSpec.ValueSpec spec,
                                      List<String> optionLabelKeys, List<T> optionValues,
                                      @Nullable Runnable onChanged) {
        this(labelKey, tooltipKey, buttonWidth, value, optionLabelKeys, optionValues,
            ConfigEntrySupport.metadataOf(value, spec), onChanged);
    }

    private LocalizedChoiceConfigEntry(String labelKey, @Nullable String tooltipKey, int buttonWidth,
                                       ModConfigSpec.ConfigValue<T> value,
                                       List<String> optionLabelKeys, List<T> optionValues,
                                       ConfigEntrySupport.Metadata metadata, @Nullable Runnable onChanged) {
        super(labelKey, tooltipKey, buttonWidth,
            () -> {
                cycleValue(value, optionValues, metadata);
                if (onChanged != null) {
                    onChanged.run();
                }
            },
            () -> currentLabel(value, optionLabelKeys, optionValues, metadata),
            () -> 0xFFFFFF,
            (String) null);
        this.path = metadata.path();
        this.annotations.putAll(metadata.annotations());
        setHalfWidthControl(buttonWidth);
    }

    private static <T> void cycleValue(ModConfigSpec.ConfigValue<T> value, List<T> optionValues,
                                   ConfigEntrySupport.Metadata metadata) {
        T current = ConfigEntrySupport.currentValue(metadata, value);
        int currentIndex = optionValues.indexOf(current);
        int nextIndex = (Math.max(currentIndex, 0) + 1) % optionValues.size();
        ConfigHelper.setValue(metadata.path(), value, optionValues.get(nextIndex), metadata.annotations());
    }

    private static <T> String currentLabel(ModConfigSpec.ConfigValue<T> value, List<String> optionLabelKeys,
                                           List<T> optionValues, ConfigEntrySupport.Metadata metadata) {
        T current = ConfigEntrySupport.currentValue(metadata, value);
        int index = optionValues.indexOf(current);
        if (index >= 0 && index < optionLabelKeys.size()) {
            return UIText.of(optionLabelKeys.get(index));
        }
        return String.valueOf(current);
    }
}
