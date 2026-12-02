# Ponderer Lib 

**Ponderer Lib** 是 Ponderer 的独立轻量级 **共享运行时与前置库**。它在**上游 Ponder** 之上进行扩展，用于加载、执行和增强由模组或资源包提供的思索（Ponder）教程。

## 它是做什么的

- **作为 Ponderer 的必需前置**：Ponderer `1.12.0+` 将核心场景运行与渲染能力拆分至本库；安装完整版 Ponderer 时需一并放入对应版本的 Ponderer Lib。
- **独立加载与播放思索内容**：无需安装完整版 Ponderer，仅凭本库即可运行依赖 Ponderer Lib 的内容模组，或直接加载**客户端资源包**中的思索场景。
- **轻量、无冗余功能**：与 Ponderer 本体解耦，不包含游戏内编辑器、AI 生成、多人工作区同步、投影仪、蓝图工具，适合普通玩家和希望轻量化接入 Ponder 教程的模组使用。

## 核心能力

- **纯资源数据驱动（JSON + Lib）**：自动扫描模组资源或客户端资源包中的内容清单，随游戏启动与资源重载自动注册场景、分类、独立多语言文本、结构、物品标签及 NBT 挂载条件，无需编写 Java 代码。
- **Java API 与自定义扩展（Java + Lib）**：为模组开发者提供统一的场景运行时、动作辅助、玩家模型与实体动画、自定义步骤/片段注册，以及与完整版 Ponderer 联动的源码热重载支持。
- **界面思索与渲染增强**：支持界面沙盒与嵌入式教学面板、半透明区段绘制顺序修复、实体/方块实体跟随思索相机朝向等改进。
- **按需加载，低侵入**：播放器增强、界面沙盒等能力及相关 Mixin 按启动需求自动启用，也可在 `config/pondererlib.properties` 中手动开关。

## 平台与依赖

- **支持版本**：Minecraft **1.21.1**（NeoForge / Fabric）与 **1.20.1**（Forge / Fabric）。
- **依赖说明**：内置 Ponder 与 Flywheel 的后备版本（Fabric 端需另行安装 Fabric API）；多个依赖本库的模组共用同一份 Lib JAR 。
- **开源协议**：MIT

---

# Ponderer Lib Introduction

**Ponderer Lib** (Mod ID: `pondererlib`) is the standalone, lightweight **shared runtime and library mod** split out from **Ponderer**. It extends **upstream Ponder** (without forking Ponder itself) to load, execute, and enhance Ponder tutorials provided by mods or resource packs.

## What It Does

- **Required dependency for Ponderer**: Starting from Ponderer `1.12.0`, core scene runtime and rendering features live in this library. When installing the full Ponderer mod, place the matching Ponderer Lib JAR in `mods` alongside it.
- **Standalone Ponder content playback**: Works without the full Ponderer mod to run content mods that depend on Ponderer Lib, or to load Ponder scenes directly from **client resource packs**.
- **Lightweight and focused**: Excludes the in-game editor, AI scene generation, multiplayer workspace sync, projectors, blueprint tools, and optional JEI/editor integrations, keeping overhead low for players and dependent mods.

## Core Capabilities

- **Resource-only data-driven content (JSON + Lib)**: Automatically discovers content manifests from mod assets or client resource packs, registering scenes, categories, per-scene localized text, structures, item tags, and NBT bindings on startup and resource reload—no Java code required.
- **Java API and custom extensions (Java + Lib)**: Provides mod developers with a shared scene runtime, action helpers, player model and entity animations, custom step/fragment registration, and source hot-reload integration when paired with the full Ponderer mod.
- **Interface Ponders and rendering enhancements**: Supports interface sandboxes and embedded tutorial panels, translucent section draw-order fixes, and entity/block-entity camera-facing alignment in Ponder scenes.
- **On-demand loading with low intrusion**: Playback enhancements, interface sandboxes, and related Mixins activate automatically at startup only when requested, and can also be toggled manually in `config/pondererlib.properties`.

## Platforms & Dependencies

- **Supported versions**: Minecraft **1.21.1** (NeoForge / Fabric) and **1.20.1** (Forge / Fabric).
- **Dependencies**: Bundles fallback copies of Ponder and Flywheel (Fabric still requires Fabric API). Multiple mods share a single installed Lib JAR, and dedicated servers do not require client rendering libraries.
- **License**: MIT
