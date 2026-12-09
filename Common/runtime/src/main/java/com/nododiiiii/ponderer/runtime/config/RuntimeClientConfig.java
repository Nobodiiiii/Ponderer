package com.nododiiiii.ponderer.runtime.config;

import com.nododiiiii.ponderer.runtime.api.RuntimeFeature;
import com.nododiiiii.ponderer.runtime.api.RuntimeFeatures;
import com.nododiiiii.ponderer.runtime.api.RuntimeFeatures.Policy;
import com.nododiiiii.ponderer.runtime.api.RuntimeOption;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.function.Function;
import net.neoforged.neoforge.common.ModConfigSpec;

/** Client preferences and a TOML editor for the startup policies read by the Mixin plugin. */
public final class RuntimeClientConfig {
    public enum Section {
        PLAYER_OPTIONS("player_options", "Player Options / 播放器选项"),
        TIMELINE_OPTIONS("timeline_options", "Timeline Options / 时间线选项"),
        FIXES("fixes", "Fixes / 修复"),
        STARTUP_MODULES("startup_modules", "Startup Modules / 启动模块");

        private final String key;
        private final String comment;

        Section(String key, String comment) {
            this.key = key;
            this.comment = comment;
        }

        public String key() {
            return key;
        }

        public List<RuntimeOption> options() {
            return RuntimeOption.configurableOptions().stream()
                .filter(option -> forOption(option) == this)
                .toList();
        }

        private static Section forOption(RuntimeOption option) {
            if (option.requiresRestart()) return FIXES;
            return switch (option) {
                case TIMELINE_CLICK_SEEK, TIMELINE_DRAG_SEEK, TIMELINE_SNAP, TIMELINE_DRAG_HINT -> TIMELINE_OPTIONS;
                default -> PLAYER_OPTIONS;
            };
        }
    }

    private static final System.Logger LOGGER = System.getLogger("PondererLib/Config");
    private static final List<Setting<?>> SETTINGS = new ArrayList<>();
    private static final Map<RuntimeOption, Setting<Boolean>> OPTIONS = new EnumMap<>(RuntimeOption.class);
    public static final ModConfigSpec.BooleanValue HIDE_PREVIEW_CONTROLS;
    public static final ModConfigSpec.BooleanValue DEFAULT_TEXT_PROGRESS;
    public static final ModConfigSpec SPEC;

    static {
        var builder = new ModConfigSpec.Builder();
        builder.comment(Section.PLAYER_OPTIONS.comment).push(Section.PLAYER_OPTIONS.key());
        HIDE_PREVIEW_CONTROLS = builder.comment(
                "Hide the pause and options buttons and the zoom slider. Preview shortcuts still work. No restart required.",
                "隐藏暂停按钮、选项按钮和缩放条。自由预览快捷键仍可使用，无需重启。")
            .translation("ponderer.ui.preview.config.hide_controls")
            .define("hide_preview_controls", false);
        DEFAULT_TEXT_PROGRESS = builder.comment(
                "Show the text progress panel by default when opening Ponder.",
                "Right-click the Comfy Reading button to change and save this preference.")
            .translation("ponderer.ui.mod_config.default_text_progress")
            .define("default_text_progress", false);
        defineOptions(builder, Section.PLAYER_OPTIONS);
        builder.pop();

        for (Section section : List.of(Section.TIMELINE_OPTIONS, Section.FIXES)) {
            builder.comment(section.comment).push(section.key());
            defineOptions(builder, section);
            builder.pop();
        }

        builder.comment(Section.STARTUP_MODULES.comment).push(Section.STARTUP_MODULES.key());
        for (RuntimeFeature feature : RuntimeFeature.values()) {
            var value = builder.comment(description(feature),
                "AUTO: enable when needed. ON: request at startup. OFF: disable this feature and its dependents.",
                "AUTO 按需启用，ON 在启动时请求启用，OFF 关闭此功能及依赖它的功能。",
                "[@cui:RequiresReload:client]").defineEnum(feature.key(), Policy.AUTO);
            SETTINGS.add(new Setting<>(feature.key(), value, Policy::parse));
        }
        builder.pop();
        SPEC = builder.build();
    }

    private RuntimeClientConfig() {}

    private static void defineOptions(ModConfigSpec.Builder builder, Section section) {
        for (RuntimeOption option : section.options()) {
            // Startup files and JVM overrides continue to use RuntimeOption.key().
            String key = option.key();
            String name = key.substring(key.indexOf('.') + 1);
            if (option.requiresRestart()) {
                builder.comment(option.description(), "[@cui:RequiresReload:client]");
            } else {
                builder.comment(option.description(), "Applies when you reopen Ponder. 重新打开思索后生效。");
            }
            var value = builder.define(name, true);
            var setting = new Setting<>(key, value, RuntimeOption::parse);
            OPTIONS.put(option, setting);
            SETTINGS.add(setting);
        }
    }

    public static ModConfigSpec.ConfigValue<Boolean> optionValue(RuntimeOption option) {
        return OPTIONS.get(option).value;
    }

    public static ModConfigSpec.ConfigValue<Policy> featureValue(RuntimeFeature feature) {
        return SPEC.getValues().get(List.of(Section.STARTUP_MODULES.key(), feature.key()));
    }

    public static boolean previewControlsHidden() {
        return SPEC.isLoaded() && HIDE_PREVIEW_CONTROLS.getAsBoolean();
    }

    public static boolean defaultTextProgress() {
        return SPEC.isLoaded() && DEFAULT_TEXT_PROGRESS.getAsBoolean();
    }

    public static void setDefaultTextProgress(boolean enabled) {
        if (!SPEC.isLoaded()) return;
        boolean previous = DEFAULT_TEXT_PROGRESS.getAsBoolean();
        DEFAULT_TEXT_PROGRESS.set(enabled);
        try {
            SPEC.save();
        } catch (RuntimeException error) {
            DEFAULT_TEXT_PROGRESS.set(previous);
            throw error;
        }
    }

    public static void hidePreviewControls() {
        boolean previous = HIDE_PREVIEW_CONTROLS.getAsBoolean();
        HIDE_PREVIEW_CONTROLS.set(true);
        try {
            SPEC.save();
        } catch (RuntimeException error) {
            HIDE_PREVIEW_CONTROLS.set(previous);
            throw error;
        }
    }

    /** Commits the startup policy first. Returns false if its TOML mirror could not be saved. */
    public static boolean disablePreview(Path gameDirectory) {
        Path path = StartupPolicyFile.path(gameDirectory);
        var preview = OPTIONS.get(RuntimeOption.FREE_PREVIEW);
        var slider = OPTIONS.get(RuntimeOption.ZOOM_SLIDER);
        synchronized (RuntimeClientConfig.class) {
            if (!SPEC.isLoaded()) throw new IllegalStateException("Client config is not loaded");
            StartupPolicyFile.update(path, Map.of(preview.key, "false", slider.key, "false"));
            preview.value.set(false);
            slider.value.set(false);
            preview.remember();
            slider.remember();
            publishOptions();
        }
        // Both loaders can fire the reload callback synchronously from save().
        try {
            SPEC.save();
            return true;
        } catch (RuntimeException error) {
            LOGGER.log(System.Logger.Level.ERROR, "Cannot save the client config after updating " + path, error);
            return false;
        }
    }

    public static synchronized void onLoad(Path gameDirectory) {
        Path path = StartupPolicyFile.path(gameDirectory);
        Properties properties = StartupPolicyFile.read(path);
        boolean needsSave = false;
        for (Setting<?> setting : SETTINGS) needsSave |= setting.load(properties, path);
        publishOptions();
        // Saving issues a synchronous reload notification. Record all imported values first.
        if (needsSave) SPEC.save();
    }

    public static synchronized void onReload(Path gameDirectory) {
        var changed = SETTINGS.stream().filter(Setting::changed).toList();
        if (changed.isEmpty()) return;

        Path path = StartupPolicyFile.path(gameDirectory);
        var changes = new LinkedHashMap<String, String>();
        for (Setting<?> setting : changed) changes.put(setting.key, setting.value.get().toString());
        try {
            StartupPolicyFile.update(path, changes);
            changed.forEach(Setting::remember);
            publishOptions();
        } catch (UncheckedIOException error) {
            LOGGER.log(System.Logger.Level.ERROR, "Cannot save startup policies to " + path, error);
            changed.forEach(Setting::restore);
            SPEC.save();
        }
    }

    private static void publishOptions() {
        var properties = new Properties();
        for (var setting : OPTIONS.values()) {
            properties.setProperty(setting.key, setting.saved.toString());
        }
        RuntimeFeatures.reloadOptions(properties);
    }

    private static final class Setting<T> {
        final String key;
        final ModConfigSpec.ConfigValue<T> value;
        final Function<String, T> parse;
        T saved;

        Setting(String key, ModConfigSpec.ConfigValue<T> value, Function<String, T> parse) {
            this.key = key;
            this.value = value;
            this.parse = parse;
        }

        boolean load(Properties properties, Path path) {
            String raw = properties.getProperty(key);
            saved = value.getDefault();
            if (raw != null) {
                try {
                    saved = parse.apply(raw);
                } catch (IllegalArgumentException invalid) {
                    // A JVM override may have masked an invalid file value during Mixin startup.
                    LOGGER.log(System.Logger.Level.WARNING, "Invalid {0} in {1}: {2}", key, path, raw);
                }
            }
            if (!changed()) return false;
            restore();
            return true;
        }

        boolean changed() { return saved != null && !saved.equals(value.get()); }
        void remember() { saved = value.get(); }
        void restore() { value.set(saved); }
    }

    private static String description(RuntimeFeature feature) {
        return switch (feature) {
            case CORE -> "Core scene support and rendering fixes. 场景运行基础与渲染修复。";
            case VIEW -> "Scene camera and coordinate transforms. 场景镜头与坐标变换。";
            case TEXT -> "Scene text indexing and replay. 场景文本索引与重播。";
            case TIMELINE -> "Interactive playback progress bar. 可交互的播放进度条。";
            case PLAYER -> "Enhanced playback controls and speed interpolation. 播放控制与倍速插值增强。";
            case INTERFACES -> "Sandbox for interactive interface tutorials. 界面教程的交互沙盒。";
            case NBT_BINDINGS -> "Match items to scenes by NBT. 按物品 NBT 匹配思索场景。";
            case RENDER_CACHE -> "Scene section render cache. 场景区段渲染缓存。";
            case SHADER_LIGHTS -> "Access to shader lighting state. 着色器灯光状态访问。";
            case DETACHED_RENDERING -> "Render scenes outside the Ponder player. 在思索播放器外渲染场景。";
            case UI_EXTENSIONS -> "Additional keyboard controls in the Ponder UI. 思索界面的扩展键盘操作。";
        };
    }
}
