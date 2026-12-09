package com.nododiiiii.ponderer.runtime.api;

import java.util.Collections;
import java.util.EnumSet;
import java.util.Locale;
import java.util.Properties;
import java.util.Set;

/** Optional behavior inside an already requested startup feature. */
public enum RuntimeOption {
    PLAYBACK_SPEED(RuntimeFeature.PLAYER, "speed", "Playback speed controls. 播放倍速。"),
    ZOOM_SLIDER(RuntimeFeature.PLAYER, "zoom_slider", "Scene zoom slider. 场景缩放滑条。"),
    TEXT_PROGRESS_PANEL(RuntimeFeature.PLAYER, "text_progress_panel", "Text progress panel and its toggle. 文本进度面板及切换按钮。"),
    FREE_PREVIEW(RuntimeFeature.PLAYER, "free_preview", "Pause to inspect the scene. 暂停播放并自由预览场景。"),
    /** @deprecated Use {@link #FREE_PREVIEW}. */
    @Deprecated
    PREVIEW_ROTATION(FREE_PREVIEW, "preview_rotation", "Rotate the preview by dragging. 拖动旋转预览场景。"),
    /** @deprecated Use {@link #FREE_PREVIEW}. */
    @Deprecated
    PREVIEW_PAN(FREE_PREVIEW, "preview_pan", "Pan the preview by dragging. 拖动平移预览场景。"),
    /** @deprecated Use {@link #FREE_PREVIEW}. */
    @Deprecated
    PREVIEW_SCROLL_ZOOM(FREE_PREVIEW, "preview_scroll_zoom", "Zoom with the scroll wheel in preview. 预览时用滚轮缩放。"),
    PREVIEW_SHORTCUTS(FREE_PREVIEW, "preview_shortcuts", "Preview keyboard shortcuts. 自由预览快捷键。"),
    /** @deprecated Use {@link #FREE_PREVIEW}. */
    @Deprecated
    PREVIEW_ITEM_TOOLTIP(FREE_PREVIEW, "preview_item_tooltip", "Show the item under the cursor in preview. 显示预览光标下的物品提示。"),
    SCENE_TEXT_LAYER(RuntimeFeature.PLAYER, "scene_text_layer", "Draw scene text above the scene. 在场景上方绘制文字。"),
    PLAYER_DEPTH_FIX(RuntimeFeature.PLAYER, "depth_fix", "Adjust scene depth to avoid clipping. 调整场景绘制深度以避免画面截断。"),
    TIMELINE_CLICK_SEEK(RuntimeFeature.TIMELINE, "click_seek", "Click anywhere on the bar to seek. 点击进度条任意位置跳转。"),
    TIMELINE_DRAG_SEEK(RuntimeFeature.TIMELINE, "drag_seek", "Drag along the bar to seek. 拖动进度条调整播放位置。"),
    TIMELINE_SNAP(RuntimeFeature.TIMELINE, "snap", "Snap to nearby timeline markers. 吸附到附近的时间线标记。"),
    TIMELINE_DRAG_HINT(TIMELINE_DRAG_SEEK, "drag_hint", "Show the drag hint on hover. 悬停时显示进度条拖动提示。"),
    CAMERA_FACING(RuntimeFeature.CORE, "camera_facing", "Align billboards with the Ponder camera. 让实体与方块实体的贴图朝向思索镜头。"),
    TRANSLUCENT_SECTIONS(RuntimeFeature.CORE, "translucent_sections", "Draw translucent section geometry later. 延后绘制半透明场景区段。");

    private static final Set<RuntimeOption> CONFIGURABLE_OPTIONS = Collections.unmodifiableSet(
        EnumSet.complementOf(EnumSet.of(PREVIEW_ROTATION, PREVIEW_PAN, PREVIEW_SCROLL_ZOOM, PREVIEW_ITEM_TOOLTIP)));

    private final RuntimeFeature feature;
    private final RuntimeOption prerequisite;
    private final String key;
    private final String description;

    RuntimeOption(RuntimeFeature feature, String name, String description) {
        this(feature, null, name, description);
    }

    RuntimeOption(RuntimeOption prerequisite, String name, String description) {
        this(prerequisite.feature, prerequisite, name, description);
    }

    RuntimeOption(RuntimeFeature feature, RuntimeOption prerequisite, String name, String description) {
        this.feature = feature;
        this.prerequisite = prerequisite;
        this.key = feature.key() + "_options." + name;
        this.description = description;
    }

    public String key() { return key; }
    public String description() { return description; }
    public boolean requiresRestart() {
        return switch (this) {
            case PLAYER_DEPTH_FIX, CAMERA_FACING, TRANSLUCENT_SECTIONS -> true;
            default -> false;
        };
    }

    public boolean enabled() {
        return enabledIn(RuntimeFeatures.enabledOptions());
    }

    public boolean enabledIn(Set<RuntimeOption> options) {
        return options.contains(CONFIGURABLE_OPTIONS.contains(this) ? this : prerequisite);
    }

    public static Set<RuntimeOption> configurableOptions() { return CONFIGURABLE_OPTIONS; }

    public static boolean parse(String value) {
        return switch (value.trim().toLowerCase(Locale.ROOT)) {
            case "true", "on" -> true;
            case "false", "off" -> false;
            default -> throw new IllegalArgumentException("Expected true or false, got " + value);
        };
    }

    static Set<RuntimeOption> resolve(Properties config, Set<RuntimeFeature> enabledFeatures,
                                      Set<RuntimeOption> previousOptions) {
        var enabled = EnumSet.noneOf(RuntimeOption.class);
        for (RuntimeOption option : configurableOptions()) {
            if (previousOptions != null && option.requiresRestart()) {
                if (previousOptions.contains(option)) enabled.add(option);
                continue;
            }
            String raw = System.getProperty("pondererlib." + option.key, config.getProperty(option.key, "true"));
            // An enum prerequisite is declared before the options that reference it.
            try {
                if (parse(raw) && enabledFeatures.contains(option.feature)
                    && (option.prerequisite == null || enabled.contains(option.prerequisite))) {
                    enabled.add(option);
                }
            } catch (IllegalArgumentException error) {
                throw new IllegalArgumentException("Invalid pondererlib " + option.key + ": " + raw, error);
            }
        }
        return Collections.unmodifiableSet(enabled);
    }
}
