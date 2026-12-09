package com.nododiiiii.ponderer.runtime.config;

import com.nododiiiii.ponderer.runtime.api.RuntimeFeature;
import com.nododiiiii.ponderer.runtime.api.RuntimeFeatures.Policy;
import com.nododiiiii.ponderer.runtime.api.RuntimeOption;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Properties;
import java.util.function.Function;
import net.neoforged.neoforge.common.ModConfigSpec;

/** Editable client preferences for the next launch. The Mixin plugin reads the properties file directly. */
public final class RuntimeClientConfig {
    private static final System.Logger LOGGER = System.getLogger("PondererLib/Config");
    private static final List<Setting<?>> SETTINGS = new ArrayList<>();
    public static final ModConfigSpec SPEC;

    static {
        var builder = new ModConfigSpec.Builder();
        for (RuntimeFeature feature : RuntimeFeature.values()) {
            var value = builder.comment(description(feature),
                "AUTO: enable when needed. ON: request at startup. OFF: disable this feature and its dependents.",
                "AUTO 按需启用，ON 在启动时请求启用，OFF 关闭此功能及依赖它的功能。",
                "[@cui:RequiresReload:client]").defineEnum(feature.key(), Policy.AUTO);
            SETTINGS.add(new Setting<>(feature.key(), value, Policy::parse));
        }
        for (RuntimeOption option : RuntimeOption.values()) {
            var value = builder.comment(option.description(), "[@cui:RequiresReload:client]").define(option.key(), true);
            SETTINGS.add(new Setting<>(option.key(), value, RuntimeOption::parse));
        }
        SPEC = builder.build();
    }

    private RuntimeClientConfig() {}

    public static synchronized void onLoad(Path gameDirectory) {
        Path path = StartupPolicyFile.path(gameDirectory);
        Properties properties = StartupPolicyFile.read(path);
        boolean needsSave = false;
        for (Setting<?> setting : SETTINGS) needsSave |= setting.load(properties, path);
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
        } catch (UncheckedIOException error) {
            LOGGER.log(System.Logger.Level.ERROR, "Cannot save startup policies to " + path, error);
            changed.forEach(Setting::restore);
            SPEC.save();
        }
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
