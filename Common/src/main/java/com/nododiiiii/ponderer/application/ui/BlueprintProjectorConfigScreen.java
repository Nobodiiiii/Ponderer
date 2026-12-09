package com.nododiiiii.ponderer.application.ui;

import com.nododiiiii.ponderer.Config;
import com.nododiiiii.ponderer.Ponderer;
import com.nododiiiii.ponderer.application.ui.widgets.DeclarativeFormEntry;
import com.nododiiiii.ponderer.application.ui.widgets.LocalizedDoubleConfigEntry;
import com.nododiiiii.ponderer.features.blueprint.protocol.BlueprintConfigRequestPayload;
import com.nododiiiii.ponderer.features.blueprint.protocol.BlueprintConfigResponsePayload;
import com.nododiiiii.ponderer.features.blueprint.protocol.BlueprintConfigUpdatePayload;
import com.nododiiiii.ponderer.features.projector.protocol.ProjectorFeatureConfigRequestPayload;
import com.nododiiiii.ponderer.features.projector.protocol.ProjectorFeatureConfigResponsePayload;
import com.nododiiiii.ponderer.features.projector.protocol.ProjectorFeatureConfigUpdatePayload;
import com.nododiiiii.ponderer.platform.PondererServices;
import com.nododiiiii.ponderer.support.ui.UIText;
import net.createmod.catnip.config.ui.ConfigHelper;
import net.createmod.catnip.config.ui.ConfigScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.common.ModConfigSpec;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

public class BlueprintProjectorConfigScreen extends AbstractJeiAwareFormScreen {

    private static final System.Logger LOGGER = System.getLogger(BlueprintProjectorConfigScreen.class.getName());
    private static final String BLUEPRINT_PREFIX = "ponderer.ui.function_page.blueprint_item.";
    private static final String PROJECTOR_PREFIX = "ponderer.ui.function_page.projector.";
    private static final String CARRIER_LABEL = BLUEPRINT_PREFIX + "carrier";
    private static final String CARRIER_PATH = pathOf(Config.BLUEPRINT_CARRIER_ITEM);
    private static final List<ModConfigSpec.DoubleValue> TEXT_SCALES =
        List.of(Config.PROJECTOR_MINIATURE_TEXT_SCALE, Config.PROJECTOR_LIFE_SIZE_TEXT_SCALE);

    private final ServerToggle blueprint = new ServerToggle(
        Config.ENABLE_BLUEPRINT_ITEM, BLUEPRINT_PREFIX, "use_builtin", BlueprintConfigUpdatePayload::new);
    private final ServerToggle projector = new ServerToggle(
        Config.ENABLE_PROJECTOR, PROJECTOR_PREFIX, "enable", ProjectorFeatureConfigUpdatePayload::new);
    private final List<ServerToggle> serverOptions = List.of(blueprint, projector);

    private String carrierItem;
    private boolean serverStateRequested;
    private boolean showingServerLoadStatus;

    public BlueprintProjectorConfigScreen(Screen parent) {
        super(parent, "ponderer.ui.scope.config", "ponderer.ui.mod_config.blueprint_projector.title", UILayoutConstants.EDITOR_LIST_W);
        ConfigHelper.changes.clear();
        carrierItem = readCarrierItem();
    }

    @Override
    protected void init() {
        ConfigScreen.modID = Ponderer.MODID;
        super.init();
        if (!serverStateRequested) {
            serverStateRequested = true;
            showingServerLoadStatus = true;
            setInfoMessage(UIText.of("ponderer.ui.mod_config.blueprint_projector.loading"));
            PondererServices.NETWORK.sendToServer(new BlueprintConfigRequestPayload());
            PondererServices.NETWORK.sendToServer(new ProjectorFeatureConfigRequestPayload());
        }
    }

    @Override
    protected void collectFormEntries(List<DeclarativeFormEntry> entries) {
        entries.add(FieldSpecs.sectionHeader(() -> UIText.of("ponderer.ui.scope.server")));
        for (ServerToggle option : serverOptions) {
            String label = option.labelKey;
            entries.add(FieldSpecs.toggle(label, label + ".tooltip", () -> option.enabled, option::toggle));
        }

        entries.add(FieldSpecs.sectionHeader(() -> UIText.of("ponderer.ui.scope.client")));
        entries.add(FieldSpecs.text(
            FieldBindings.transientString(() -> carrierItem, value -> carrierItem = value == null ? "" : value),
            CARRIER_LABEL, CARRIER_LABEL + ".tooltip", CARRIER_LABEL + ".hint", -1, FieldDecorators.jei(IdFieldMode.ITEM)));
        entries.add(doubleEntry("ponderer.ui.mod_config.projector_miniature_text_scale", Config.PROJECTOR_MINIATURE_TEXT_SCALE));
        entries.add(doubleEntry("ponderer.ui.mod_config.projector_life_size_text_scale", Config.PROJECTOR_LIFE_SIZE_TEXT_SCALE));
    }

    @Override
    protected boolean saveEdits() {
        if (hasPendingUpdate()) {
            return false;
        }
        showingServerLoadStatus = false;
        clearStatusMessages();
        if (!saveClientOptions()) {
            return false;
        }

        Map<String, String> baseline = baselineStateSnapshot();
        for (ServerToggle option : serverOptions) {
            option.result = "";
            option.updatePending = option.enabled != Boolean.parseBoolean(baseline.get(option.path));
        }
        if (!hasPendingUpdate()) {
            setInfoMessage(UIText.of("ponderer.ui.mod_config.blueprint_projector.saved"));
            return true;
        }

        setInfoMessage(UIText.of("ponderer.ui.mod_config.blueprint_projector.saving"));
        for (ServerToggle option : serverOptions) {
            if (option.updatePending) {
                PondererServices.NETWORK.sendToServer(option.updatePacket.apply(option.enabled));
            }
        }
        return false;
    }

    @Override
    protected boolean isSaveButtonActive() {
        return !hasPendingUpdate() && hasUnsavedChanges();
    }

    @Override
    protected boolean isDiscardButtonActive() {
        return !hasPendingUpdate() && hasUnsavedChanges();
    }

    public void receiveServerState(BlueprintConfigResponsePayload payload) {
        receiveServerState(blueprint, payload.enableBuiltinItem(), payload.canManage(), payload.messageKey(), payload.error());
    }

    public void receiveServerState(ProjectorFeatureConfigResponsePayload payload) {
        receiveServerState(projector, payload.enableProjector(), payload.canManage(), payload.messageKey(), payload.error());
    }

    private void receiveServerState(ServerToggle option, boolean enabled, boolean canManage, String messageKey, boolean error) {
        option.loaded = true;
        option.canManage = canManage;
        option.enabled = enabled;
        try {
            option.config.set(enabled);
        } catch (IllegalStateException ignored) {
            // The server config may be unavailable locally in multiplayer.
        }
        Map<String, String> baseline = baselineStateSnapshot();
        baseline.put(option.path, Boolean.toString(enabled));
        restoreBaselineState(baseline);

        if (messageKey == null || messageKey.isBlank()) {
            if (showingServerLoadStatus && blueprint.loaded && projector.loaded) {
                showingServerLoadStatus = false;
                setInfoMessage(UIText.of("ponderer.ui.mod_config.blueprint_projector.loaded"));
            }
            return;
        }
        option.updatePending = false;
        option.result = UIText.of(messageKey);
        option.resultError = error;
        if (hasPendingUpdate()) {
            return;
        }
        List<String> results = new ArrayList<>();
        boolean failed = false;
        for (ServerToggle serverOption : serverOptions) {
            if (!serverOption.result.isEmpty()) {
                results.add(serverOption.result);
                failed |= serverOption.resultError;
            }
        }
        String message = String.join("\n", results);
        if (failed) {
            setErrorMessage(message);
        } else {
            setInfoMessage(message);
        }
    }

    @Override
    protected Map<String, String> snapshotState() {
        Map<String, String> snapshot = new LinkedHashMap<>();
        for (ServerToggle option : serverOptions) {
            snapshot.put(option.path, Boolean.toString(option.enabled));
        }
        snapshot.put(CARRIER_PATH, carrierItem);
        for (ModConfigSpec.DoubleValue scale : TEXT_SCALES) {
            String path = pathOf(scale);
            snapshot.put(path, ConfigHelper.getValue(path, scale).toString());
        }
        return snapshot;
    }

    @Override
    protected void prepareSnapshotForBuild(Map<String, String> snapshot) {
        for (ServerToggle option : serverOptions) {
            option.enabled = Boolean.parseBoolean(snapshot.get(option.path));
        }
        carrierItem = snapshot.get(CARRIER_PATH);
        for (ModConfigSpec.DoubleValue scale : TEXT_SCALES) {
            String path = pathOf(scale);
            ConfigHelper.setValue(path, scale, Double.valueOf(snapshot.get(path)), null);
        }
    }

    @Override
    protected void restoreSnapshot(Map<String, String> snapshot) {
        prepareSnapshotForBuild(snapshot);
    }

    private boolean saveClientOptions() {
        Map<String, String> baseline = baselineStateSnapshot();
        boolean carrierEdited = !carrierItem.equals(baseline.get(CARRIER_PATH));
        String normalizedCarrier = carrierEdited ? carrierItem.trim() : carrierItem;
        if (carrierEdited) {
            if (normalizedCarrier.isEmpty()) {
                setErrorMessage(UIText.of("ponderer.ui.error.required_field", UIText.of(CARRIER_LABEL)));
                return false;
            }
            if (ResourceLocation.tryParse(normalizedCarrier) == null) {
                setErrorMessage(UIText.of("ponderer.ui.create_item_entity.error.invalid_id"));
                return false;
            }
        }

        String previousCarrier = Config.BLUEPRINT_CARRIER_ITEM.get();
        boolean saveCarrier = carrierEdited && !normalizedCarrier.equals(previousCarrier);
        Map<ModConfigSpec.DoubleValue, Double> previousScales = new LinkedHashMap<>();
        try {
            for (ModConfigSpec.DoubleValue scale : TEXT_SCALES) {
                String path = pathOf(scale);
                if (ConfigHelper.changes.containsKey(path)) {
                    previousScales.put(scale, scale.get());
                    scale.set(ConfigHelper.getValue(path, scale));
                }
            }
            if (saveCarrier) {
                Config.BLUEPRINT_CARRIER_ITEM.set(normalizedCarrier);
            }
            if (saveCarrier || !previousScales.isEmpty()) {
                Config.CLIENT_SPEC.save();
            }
        } catch (RuntimeException error) {
            if (saveCarrier) {
                Config.BLUEPRINT_CARRIER_ITEM.set(previousCarrier);
            }
            previousScales.forEach(ModConfigSpec.DoubleValue::set);
            LOGGER.log(System.Logger.Level.ERROR, "Could not save blueprint and projector client settings", error);
            setErrorMessage(UIText.of("ponderer.ui.mod_config.save_failed"));
            return false;
        }

        baseline.put(CARRIER_PATH, normalizedCarrier);
        for (ModConfigSpec.DoubleValue scale : TEXT_SCALES) {
            String path = pathOf(scale);
            baseline.put(path, scale.get().toString());
            ConfigHelper.changes.remove(path);
        }
        restoreBaselineState(baseline);
        if (!carrierItem.equals(normalizedCarrier)) {
            carrierItem = normalizedCarrier;
            rebuildListPreservingScroll();
        }
        return true;
    }

    private boolean hasPendingUpdate() {
        return blueprint.updatePending || projector.updatePending;
    }

    private static DeclarativeFormEntry doubleEntry(String label, ModConfigSpec.DoubleValue value) {
        return screen -> screen.appendBuiltEntry(new LocalizedDoubleConfigEntry(label, label + ".tooltip", value, value.getSpec()));
    }

    private static String pathOf(ModConfigSpec.ConfigValue<?> value) {
        return String.join(".", value.getPath());
    }

    private static String readCarrierItem() {
        try {
            String value = Config.BLUEPRINT_CARRIER_ITEM.get();
            if (value != null && !value.isBlank()) {
                return value;
            }
        } catch (IllegalStateException ignored) {
            // Use the default if the client config has not loaded.
        }
        return Config.BLUEPRINT_CARRIER_ITEM.getDefault();
    }

    private final class ServerToggle {
        private final ModConfigSpec.BooleanValue config;
        private final String path;
        private final String messagePrefix;
        private final String labelKey;
        private final Function<Boolean, CustomPacketPayload> updatePacket;
        private boolean enabled;
        private boolean loaded;
        private boolean canManage;
        private boolean updatePending;
        private String result = "";
        private boolean resultError;

        private ServerToggle(ModConfigSpec.BooleanValue config, String messagePrefix, String label,
                             Function<Boolean, CustomPacketPayload> updatePacket) {
            this.config = config;
            this.path = pathOf(config);
            this.messagePrefix = messagePrefix;
            this.labelKey = messagePrefix + label;
            this.updatePacket = updatePacket;
            try {
                this.enabled = config.get();
            } catch (IllegalStateException ignored) {
                // Wait for the server to supply the current value.
            }
        }

        private void toggle() {
            if (hasPendingUpdate()) {
                return;
            }
            if (!loaded) {
                setErrorMessage(UIText.of(messagePrefix + "wait_server"));
                return;
            }
            if (!canManage) {
                showingServerLoadStatus = false;
                setErrorMessage(UIText.of(messagePrefix + "admin_required"));
                return;
            }
            enabled = !enabled;
            showingServerLoadStatus = false;
            clearStatusMessages();
        }
    }
}
