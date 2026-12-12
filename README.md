<p align="center"><img src="Common/src/main/resources/logo.png" alt="Ponderer logo" width="200"></p>
<h1 align="center">Ponderer<br>
  <a href="https://github.com/Nobodiiiii/Ponderer"><img src="https://img.shields.io/github/stars/Nobodiiiii/Ponderer?logo=github&label=Stars&style=flat&color=242629&labelColor=F2C94C&logoColor=1C1C1C" alt="GitHub stars"></a>
  <a href="https://www.curseforge.com/minecraft/mc-mods/the-ponderer"><img src="https://img.shields.io/curseforge/dt/1461949?logo=curseforge&label=CurseForge&suffix=%20&style=flat&color=242629&labelColor=F16436&logoColor=1C1C1C" alt="CurseForge downloads"></a>
  <a href="https://modrinth.com/mod/the-ponderer"><img src="https://img.shields.io/modrinth/dt/voXQB5Hr?logo=modrinth&label=Modrinth&suffix=%20&style=flat&color=242629&labelColor=5CA424&logoColor=1C1C1C" alt="Modrinth downloads"></a>
  <a href="LICENSE"><img src="https://img.shields.io/badge/License-MIT-242629?style=flat&labelColor=2563EB" alt="MIT License"></a>
  <br><br>
</h1>

<p align="center"><a href="#english">English</a> | <a href="#中文">中文</a></p>

## English

Ponderer is a Minecraft mod for data-driven Ponder scene authoring, in-game visual editing, AI-assisted generation, hot reload, and client/server synchronization.

### Features

- **In-game visual editor**: Create, edit, and reorder Ponder scenes with form validation and **hot reload**. Covers common steps, blueprints, Ponder/custom tags, and item tags (with NBT filters), stored as readable JSON under `config/ponderer/`.
- **AI scene generation**: Connect **Claude / ChatGPT** or other LLMs to generate structure- and registry-aware scene drafts in-game and refine them directly in the editor.
- **Ponder projectors**: Project any item's Ponder scene into the world via **Miniature** and **Life-Size Projectors**, with configurable triggers and server-side toggles.
- **Sync & multi-format export**: Sync scenes with servers (`/ponderer pull` / `push`) with remote history and rollback; export auto-loading resource-pack ZIPs, convert to/from **PonderJS**, or export into mod projects.
- **Enhanced Ponder playback**: Adds a text progress panel, **UI Ponders** (containers, menus, and simulated clicks), and built-in example scenes.

### Gallery

<table>
  <tr>
    <td align="center" width="33%">
      <img src="docs/gallery/3-built-in-steps.gif" alt="Editing a Ponder scene with built-in steps" width="100%"><br>
      Built-in steps
    </td>
    <td align="center" width="33%">
      <img src="docs/gallery/5-blueprint-structures.gif" alt="Saving a structure with a blueprint and reusing it in a scene" width="100%"><br>
      Blueprints and structures
    </td>
    <td align="center" width="33%">
      <img src="docs/gallery/6-ai-scene-generation.gif" alt="Generating a Ponder scene from a text prompt" width="100%"><br>
      AI scene generation
    </td>
  </tr>
  <tr>
    <td align="center" width="33%">
      <img src="docs/gallery/1-miniature-projector.gif" alt="Projecting a miniature Ponder scene" width="100%"><br>
      Miniature projector
    </td>
    <td align="center" width="33%">
      <img src="docs/gallery/2-life-size-projector.gif" alt="Projecting a Ponder scene at full scale in the world" width="100%"><br>
      Life-size projector
    </td>
    <td align="center" width="33%">
      <img src="docs/gallery/4-sync-and-remote-management.gif" alt="Syncing scenes across clients and managing them on a server" width="100%"><br>
      Sync and remote management
    </td>
  </tr>
</table>

### Requirements

|            | Forge 1.20.1  | Fabric 1.20.1         |
| ---------- | ------------- | --------------------- |
| Minecraft  | 1.20.1        | 1.20.1                |
| Mod Loader | Forge 47.2.6+ | Fabric Loader 0.16.9+ |
| Fabric API | -             | 0.92.3+1.20.1         |
| Java       | 17            | 17                    |

> Active branch `1.20.1` · The Forge-only branch `1.20.1forge-deprecated` is no longer maintained.

### Development & Build

```
├── Common/            # Shared editor, scene playback, AI, sync, projectors and resources
├── Forge/             # Forge adapter
├── Fabric/            # Fabric adapter
└── buildSrc/          # Lotus + annotation transform Gradle plugin
```

```bash
./gradlew build                       # Build all modules
./gradlew :Fabric:build :Forge:build  # Build Fabric and Forge
./gradlew :Fabric:runClient           # Run Fabric client
./gradlew :Forge:runClient            # Run Forge client
```

Use `gradlew.bat` on Windows.

### License

MIT

---

## 中文

Ponderer 是一个 Minecraft 模组，提供数据驱动的 Ponder 场景编写、游戏内可视化编辑、AI 辅助生成、热重载以及客户端/服务端同步能力。

### 核心特性

- **游戏内可视化编辑**：界面化表单创建、编辑与排序思索，支持字段校验与**热重载**；涵盖常见步骤、蓝图结构、思索/自定义标签与物品标签（含 NBT 过滤），以可读 JSON 保存在 `config/ponderer/`。
- **AI 场景生成**：接入 **Claude / ChatGPT** 等模型，结合结构与注册表信息在游戏内直接生成场景草稿并微调。
- **思索投影仪**：提供**微缩投影仪**与**实景投影仪**，将物品思索投射到世界中，支持触发配置与服务端开关管控。
- **同步与多格式导出**：支持客户端/服务端同步（`/ponderer pull` / `push`）及远程历史回滚；可打包自动加载的资源包 ZIP、双向互转 **PonderJS**，或导出至模组工程。
- **思索体验增强**：提供文本进度条、**界面思索**（容器、菜单与模拟点击演示）及内置示例场景。

### 画廊

<table>
  <tr>
    <td align="center" width="33%">
      <img src="docs/gallery/3-built-in-steps.gif" alt="使用内置步骤编辑思索场景" width="100%"><br>
      内置步骤
    </td>
    <td align="center" width="33%">
      <img src="docs/gallery/5-blueprint-structures.gif" alt="用蓝图保存结构并在思索中复用" width="100%"><br>
      蓝图与结构
    </td>
    <td align="center" width="33%">
      <img src="docs/gallery/6-ai-scene-generation.gif" alt="输入文字提示，让 AI 生成思索场景" width="100%"><br>
      AI 场景生成
    </td>
  </tr>
  <tr>
    <td align="center" width="33%">
      <img src="docs/gallery/1-miniature-projector.gif" alt="使用微缩投影仪展示缩小的思索场景" width="100%"><br>
      微缩思索投影仪
    </td>
    <td align="center" width="33%">
      <img src="docs/gallery/2-life-size-projector.gif" alt="在世界中按原比例投射思索场景" width="100%"><br>
      实景思索投影仪
    </td>
    <td align="center" width="33%">
      <img src="docs/gallery/4-sync-and-remote-management.gif" alt="在多个客户端间同步思索并远程管理服务器上的场景" width="100%"><br>
      多端同步与远程管理
    </td>
  </tr>
</table>

### 运行要求

|            | Forge 1.20.1  | Fabric 1.20.1         |
| ---------- | ------------- | --------------------- |
| Minecraft  | 1.20.1        | 1.20.1                |
| 模组加载器 | Forge 47.2.6+ | Fabric Loader 0.16.9+ |
| Fabric API | -             | 0.92.3+1.20.1         |
| Java       | 17            | 17                    |

> 当前分支为 `1.20.1`，仅支持 Forge 的旧分支 `1.20.1forge-deprecated` 已停止维护。

### 开发与构建

```
├── Common/            # 跨平台共享代码和资源（编辑器、场景播放、AI、同步、投影仪）
├── Forge/             # Forge 平台适配
├── Fabric/            # Fabric 平台适配
└── buildSrc/          # Lotus + 注解转换构建插件
```

```bash
./gradlew build                       # 构建全部模块
./gradlew :Fabric:build :Forge:build  # 构建 Fabric 和 Forge 版
./gradlew :Fabric:runClient           # 运行 Fabric 客户端
./gradlew :Forge:runClient            # 运行 Forge 客户端
```

Windows 请使用 `gradlew.bat`。

### 许可证

MIT
