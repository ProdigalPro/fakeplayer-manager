<p align="center">
  <img src="common/src/main/resources/assets/fakeplayer-manager/icon.png" alt="假人综合管理中枢 / FakePlayer Manager" width="144" height="144" />
</p>

<h1 align="center">假人综合管理中枢 · FakePlayer Manager</h1>

<p align="center">
  <b>面向 Minecraft 1.21 – 26.4 (Fabric) 的 Carpet 假人可视化管理中枢、自动工坊与开放扩展平台</b><br/>
  <b>All-in-One Visual Fake-Player Manager, Workflow Studio &amp; Extensible Platform for Minecraft 1.21 – 26.4 (Fabric)</b>
</p>

<p align="center">
  <img src="https://img.shields.io/badge/Minecraft-1.21--26.4-3FC68F?style=flat-square" alt="Minecraft 1.21-26.4" />
  <img src="https://img.shields.io/badge/Loader-Fabric-5BA8FF?style=flat-square" alt="Fabric" />
  <img src="https://img.shields.io/badge/Java-21%20%2F%2025-F0B954?style=flat-square" alt="Java 21 / 25" />
  <img src="https://img.shields.io/badge/Extension%20API-v1-B48CF2?style=flat-square" alt="API v1" />
  <img src="https://img.shields.io/badge/License-MIT--NC-EE6B73?style=flat-square" alt="MIT-NC License" />
</p>

<p align="center">
  <a href="#中文介绍">简体中文</a> ·
  <a href="#english-documentation">English</a> ·
  <a href="docs/API.md">开放扩展接口文档 / Extension API Docs</a> ·
  <a href="LICENSE">MIT-NC 协议 / License</a>
</p>

---

<a id="中文介绍"></a>

## 简体中文介绍

**假人综合管理中枢（FakePlayer Manager，Mod ID：`fakeplayer-manager`）** 是一款专为 Minecraft `1.21 – 26.4` Fabric 与 Carpet 生态打造的可视化假人管理与自动化工坊模组。  
通过自定义快捷键（默认 **`F7`** 打开管理中枢、**`F8`** 新建假人档案、**`F9`** 打开自动工坊）即可完成假人建档与归类、拖拽派遣/召回、可视化自动工坊与定时运行、地毯规则动态管理、在线与离线背包/末影箱/快捷潜影盒管理、Tab 生命饱食监控与聊天刷屏静默，并内置**开放扩展接口（API v1）**供第三方假人模组接入。

### 核心功能

#### 1. 共享档案库、拖拽交互与分类管理
- **在场 / 已存档双栏实时同步**：
  - 从「已存档」拖入「在场」→ **立即派遣假人**；
  - 从「在场」拖入「已存档」→ **立即召回假人**；
  - 在「已存档」栏内上下拖动 → **自由调整假人排序**并持久化保存。
- **清爽右键二级菜单**：假人详情与定位弹窗、归属自定义分类、假人实时动作、跨维度传送（传送到假人/档案位置、传送假人到我身边）与高亮追踪均收纳至不重叠二级右键菜单。
- **维度筛选、自定义分类与独立「隐藏」分类**：支持按维度与玩家自定义分类筛选，并支持将不常用假人归入独立客户端「隐藏」分类（不介入自动工坊）。
- **右侧工坊速览与操作日志**：三栏模式下右侧可直接一键触发工作流开关机并查看最近操作审计，支持一键切换「极简双栏」留出更宽 JEI 空间。
- **底部批量操作与档案双向同步**：支持 `全部派遣 / 全部召回 / 全部中止`，以及按档案归位 / 覆盖保存档案（完整覆盖、仅覆盖档案或另存为新档案）。

#### 2. 假人自动工坊（可视化工作流编排）
- **本地 / 服务端双工作流列表**：支持客户端本地配置与服务端共享工作流双标签管理，一键「上传」到服务端或「存本地」备份，支持拖拽调序与自定义工作流名称及开关按钮文字。
- **低代码可视化流程编辑**：
  - 顶部独立 **「所需假人」** 选择栏，画布步骤弹窗中的目标假人严格匹配已选假人列表；
  - 左侧 **「指令 | 红石」** 积木素材箱，支持拖拽插入、拖拽调序、拖出画布删除、双击追加与右键画布二级菜单快速插入；
  - 支持假人上下线切换、上线前自动清理残留动作、动作/地毯工作指令、等待延时、自定义指令与独立 **红石方块开关状态判断**（支持立即检测状态、满足条件跳过下一步或结束流程）。
- **定时与周期运行**：支持配置「延时启动 / 运行时长后自动关机 / 冷却后周期循环」，并配有独立工作流聊天进度播报。
- **便捷交互选项**：
  - 编辑页默认开启 **「自动保存」**（点击返回、按 `E` / `Esc` 或关闭编辑页时自动保存，可按需开关）；
  - 可选 **「执行后关闭」** 开关，在工作流总览页、编辑页或主界面触发开关机/定时运行时自动关闭界面返回游戏。

#### 3. 地毯指令中心
- 动态识别当前服务端已安装的 Carpet 及主流扩展模组（如 GCA、Carpet Org Addition、TIS、AMS、FGA 等），仅展示实际已注册且与假人/工坊相关的规则。
- 划分为 **核心必开 / 工坊工作 / 驻留防护 / 性能定位** 4 个中文分类，支持搜索与一键切换。

#### 4. 在线 & 离线假人背包、末影箱与快捷潜影盒
- **GCA 风格上下对齐 1:1 背包**：完整支持装备栏（4 护甲 + 副手）、27 格主背包、9 格快捷栏、`1~9` 主手切换条、`Shift+点击` 智能转移，并在在场假人标题栏提供 **「一键下线」**。
- **休眠假人离线背包编辑与防丢包保护**：召回后的假人可直接离线编辑背包、装备与末影箱并回写存档；上下线过程自动兜底恢复背包数据，防止特定地毯组合下背包丢失。
- **悬浮末影箱抽屉**：支持将「假人末影箱」与「我的末影箱」停靠在 **右侧悬浮** 或 **左侧快捷指令下方**，支持实时换边与服务端同步默认展开。
- **纯中文快捷指令抽屉**：在场假人背包左侧提供可滚动快捷指令栏，支持无限自定义、色标区分、单次 / 持续 / 循环 / **`perTick`（每刻多次）** 模式、编辑已有指令时快捷切换同种指令，以及自定义服务端指令（支持 `{name}` / `{executor}`）。
- **QuickShulker 快捷潜影盒悬浮窗**：在玩家背包、假人背包与双方末影箱中直接打开可拖动顶层潜影盒悬浮窗，不替换背包界面且同步避让 JEI。

#### 5. Tab 监控、权限控制、消息静默与个性化 UI
- **Tab 列表增强**：在 Tab 列表显示假人中文备注名及彩色生命值与饱食度（可独立开关）。
- **精细化权限同步**：适配 OP、单人创造作弊与 Carpet `commandPlayer` 规则；「允许创造模式假人」全局开关严格校验 **OP 4 级管理员权限**。
- **聊天消息静默与 7 天归档**：分类型静默假人进出、预加载、召唤/召回、传送、开包与保存提示（工作流进度与错误消息默认保留），自动保存 7 天记录并支持搜索与复制。
- **清晰扁平 UI 与全界面 JEI 适配**：
  - 3 套精选纯色主题（`ink-dark` / `nordic-mist` / `amber-noir`）+ `config/fakeplayer-manager/themes/*.json` 自定义纯色 JSON 主题；
  - 界面尺寸（小巧 / 标准 / 放大）与宽度（窄版 / 标准 / 宽屏）三档调节、全模块可开关、交互式可拖动滚动条与快捷键自由绑定；
  - 所有页面与弹窗保持 JEI 清晰可见，弹窗、下拉框、二级菜单与悬浮提示渲染在 JEI 上层且不挤动 JEI 排版。

#### 6. 开放扩展端口（API v1）
模组提供稳定的 `com.fakeplayermanager.api` 扩展端口与 Fabric Entrypoint（`"fakeplayer-manager"`），第三方假人/机器人模组无需 Mixin 即可接入：
- **`FakePlayerBackend`**：接入自定义假人引擎；
- **`HubActionProvider`**：注册自定义快捷动作与服务端处理器；
- **`HubEventListener`**：监听假人派遣、召回、档案变更、背包打开与快捷指令执行事件。

> 详细接入指南与代码示例请查阅 **[docs/API.md](docs/API.md)**。

### 核心功能所需地毯指令

| 规则名称 | 推荐开启指令 | 所属模组 | 依赖此规则的核心功能 |
| :--- | :--- | :--- | :--- |
| `commandPlayer` | `/carpet commandPlayer true` | [Carpet Mod](https://github.com/gnembon/fabric-carpet) | **必开**：新增派遣、拖拽上下线、自动工坊、快捷指令、批量控制 |
| `allowSpawningOfflinePlayers` | `/carpet allowSpawningOfflinePlayers true` | [Carpet Mod](https://github.com/gnembon/fabric-carpet) | 新增假人自动编号（`Fake_1/2/3...`）与自定义离线名档案派遣 |
| `openFakePlayerInventory` | `/carpet openFakePlayerInventory true` | [GCA](https://github.com/Gu-ZT/gugle-carpet-addition) | 世界右键在场假人自动触发「假人背包接管」界面 |
| `openFakePlayerEnderChest` | `/carpet openFakePlayerEnderChest true` | [GCA](https://github.com/Gu-ZT/gugle-carpet-addition) | 假人背包「假人末影箱 / 我的末影箱」悬浮抽屉接管 |
| `openPlayerInventory` | `/carpet openPlayerInventory fake_player` | [Carpet Org Addition](https://github.com/fcsailboat/Carpet-Org-Addition) | 未装 GCA 时作为世界右键假人背包/末影箱接管入口（推荐值 `fake_player`） |
| `playerCommandOpenPlayerInventory` | `/carpet playerCommandOpenPlayerInventory true` | [Carpet Org Addition](https://github.com/fcsailboat/Carpet-Org-Addition) | 纯客户端兼容模式或关闭背包接管时的原生回退 |
| `playerCommandTeleportFakePlayer` | `/carpet playerCommandTeleportFakePlayer true` | [Carpet Org Addition](https://github.com/fcsailboat/Carpet-Org-Addition) | 右键菜单「传送假人到我身边」与快捷传送指令 |
| `fakePlayerRemoteSpawning` | `/carpet fakePlayerRemoteSpawning true` | [Carpet TIS Addition](https://github.com/TISUnion/Carpet-TIS-Addition) | 跨维度档案派遣、自动工坊远程开关机、底部「全部派遣」 |

### 全部功能联动模组（地毯与背包生态）

| 模组名称 | Mod ID | GitHub 仓库 | 定位 | 联动功能与指令 |
| :--- | :--- | :--- | :--- | :--- |
| **Carpet Mod** | `carpet` | https://github.com/gnembon/fabric-carpet | **核心必装** | `/player` 上下线/动作引擎、地毯规则动态同步管理 |
| **GCA (Gugle Carpet Addition)** | `gca` / `gugle-carpet-addition` | https://github.com/Gu-ZT/gugle-carpet-addition | 强烈推荐 | 右键假人背包/末影箱接管、自动补货/潜影盒补货/自动换工具/自动钓鱼、退档驻留与挂机动作持久化 |
| **Carpet Org Addition** | `carpet-org-addition` | https://github.com/fcsailboat/Carpet-Org-Addition | 强烈推荐 | `/playerAction` 13 个工坊工作积木（交易、虚空交易、1/4/9 格合成、切石、分拣、清箱/填箱、钓鱼、种植、停止）、`/player esc`、开包与传送、死亡不掉落/自动回血/清击退、内存泄漏修复 |
| **Carpet TIS Addition** | `carpet-tis-addition` | https://github.com/TISUnion/Carpet-TIS-Addition | 强烈推荐 | 远程/跨维度召唤、快捷指令与工坊 `perTick` 单刻高频动作模式、按真人时序运算 |
| **Carpet AMS Addition** | `carpet-ams-addition` | https://github.com/Minecraft-AMS/Carpet-AMS-Addition | 推荐 | 工坊假人区块加载开关（`/playerChunkLoading`）、禁入下界门、拾取控制、客户端交互逻辑、离线 UUID、默认生存模式、`/leader` 高亮定位 |
| **Carpet FGA Addition** | `carpet-fga-addition` | https://github.com/halfkite/Carpet-FGA-Addition | 可选扩展 | 档案异步预加载（预加载提示已自动静默）、区域控制与寻路、丢弃筛选增强、背包自动整理、重连状态恢复 |
| **Carpet PRY Addition** | `carpet-pry-addition` | https://github.com/brokeyuan/Carpet-PRY-Addition | 可选扩展 | 工坊持续清包（`/player dropall`）与假人间物品中转（`/player sendto`）积木、自主 AI（`brain`）、站位微调（`tpp`） |
| **Carpet SDK Addition** | `carpet-sdk-addition` | https://github.com/ren-zaifei/Carpet-SDK-Addition | 可选扩展 | 禁用假人实体碰撞防挤偏、极速生成离线假人（本模组已内置上下线背包数据兜底恢复） |
| **Carpet Ice Addition** | `carpet-ice-addition` | https://github.com/Ice2974/Carpet-Ice-Addition | 可选扩展 | 假人免疫荆棘反伤，保护持续攻击刷怪的假人 |
| **QuickShulker** | `quickshulker` | https://github.com/kyrptonaught/quickshulker（26.x：https://github.com/MoRanpcy/quickshulker） | 可选扩展 | 在玩家背包、假人背包与双方末影箱内打开顶层可拖动潜影盒悬浮窗，不退出背包界面 |

### 支持版本与构建

统一多版本仓库（`common/` 共享核心 + `versions/<mc>/` 共 11 个目标版本）：

| 版本目录 | Minecraft | 字节码目标 | 构建工具链 |
| :--- | :--- | :--- | :--- |
| `versions/1.21-1.21.1` ~ `versions/1.21.11` | `1.21` – `1.21.11`（7 个版本） | Java 21 (Fabric Intermediary) | Loom 1.20.2 (JDK 25) |
| `versions/26.1-26.1.2` ~ `versions/26.4` | `26.1` – `26.4`（4 个版本） | Java 25 (Unobfuscated) | Loom 1.20.2 (JDK 25) |

```powershell
# 克隆并一键构建全部 11 个版本（产物输出至 dist/）
git clone https://github.com/ProdigalPro/fakeplayer-manager.git
cd fakeplayer-manager
.\build-all.ps1

# 仅构建指定版本（例如 1.21.11 和 26.4）
.\build-all.ps1 -Targets '1.21.11','26.4'
```

---

<a id="english-documentation"></a>

## English Documentation

**FakePlayer Manager** (`fakeplayer-manager`) is an all-in-one visual fake-player manager, low-code workflow studio, and open extension platform for **Minecraft 1.21 – 26.4 (Fabric)** and the **Carpet** ecosystem.  
Use customizable hotkeys (default **`F7`** Manager Hub, **`F8`** Create Profile, **`F9`** Workflow Studio) to manage shared server-side profiles, drag-and-drop summon/recall/reorder bots, build startup/shutdown & scheduled workflows with redstone state checks, manage installed Carpet rules, edit live & offline inventories / Ender Chests / QuickShulker floating popups, monitor Tab vitals, silence chat spam, and plug in external bot mods through **Extension API v1**.

### Key Features

1. **Shared Server Profiles, Drag-and-Drop & Categories**
   - Live real-time sync between **Online** and **Saved** columns: drag Saved → Online to summon, Online → Saved to recall, and drag vertically to reorder.
   - Non-overlapping two-level right-click menus for detail/location modal, custom categories, live actions, cross-dimension teleportation, and glow tracking.
   - Dimension filter, player-defined custom categories, client-side **Hidden** category (excluded from Workflow Studio), right-side Workflow Quick Control + Audit Log column (toggleable into Minimalist 2-Column mode), and batch footer (`Summon All / Recall All / Stop All`).
2. **FakePlayer Workflow Studio**
   - Dual **Local / Server** workflow tabs with one-click upload & local backup, drag-to-reorder, and custom startup/shutdown switch labels.
   - Visual drag-and-drop flow editor with a dedicated **Required Fakes** roster (step modal target picker strictly matches selected fakes), command & redstone blocks, live redstone state probing (`skip next` / `stop phase`), and configurable delayed / timed / cyclic scheduling with dedicated chat progress notifications.
   - Built-in **Auto-Save** in the editor (enabled by default on Back / `E` / `Esc` / close) and an optional **Auto-Close on Run** toggle that closes the Workflow Studio or Main Hub when triggering startup, shutdown, or scheduled runs.
3. **Carpet Command Center**
   - Dynamically detects installed Carpet & Carpet-extension rules on the server (GCA, Org, TIS, AMS, FGA, etc.) and organizes active fake-player/workflow rules into 4 localized categories.
4. **Live & Offline Inventory, Ender Chest Drawers & QuickShulker**
   - Native 1:1 GCA-aligned dual inventory with armor, offhand, 1–9 active hotbar strip, `Shift+Click` transfer, and one-click **Recall** button for online fake players.
   - Direct offline inventory/armor/Ender Chest editing for dormant fake players plus automatic inventory-recovery safeguards across summon/recall.
   - Dockable floating Ender Chest drawers (Right or Left below Quick Actions) with live side-swap and server-synced default-open state.
   - Scrollable Quick Actions drawer supporting `once` / `continuous` / `interval` / **`perTick`** modes, quick sibling-action switching, and custom commands (`{name}`, `{executor}`).
   - Draggable top-layer **QuickShulker** floating popup directly inside player/bot inventories and Ender Chests without leaving the screen.
5. **Tab Vitals, Permission Guard, Chat Silencer & JEI-Friendly Flat UI**
   - Tab list custom display names with colored HP & Food indicators.
   - Strict **OP Level 4** guard for the server-wide Creative fake-player switch.
   - Categorized chat silencer with 7-day searchable/copyable log (workflow progress and errors remain visible by default).
   - 3 curated solid themes (`ink-dark`, `nordic-mist`, `amber-noir`) + custom JSON themes (`config/fakeplayer-manager/themes/*.json`), 3-tier UI size & width presets, customizable keybindings, and full above-JEI layering for all modals, menus, dropdowns, and tooltips without shifting JEI layout.
6. **Open Extension API (v1)**
   - Public `com.fakeplayermanager.api` (`FakePlayerBackend`, `HubActionProvider`, `HubEventListener`) via the `"fakeplayer-manager"` Fabric entrypoint. See **[docs/API.md](docs/API.md)**.

### Building from Source

- **Requirements**: JDK 25 (compiles `1.21–1.21.11` targeting Java 21 and `26.1–26.4` targeting Java 25).
- Run `.\build-all.ps1` to build all 11 versions into `dist/`, or `./gradlew build` inside any `versions/<mc>/` directory.

---

## 协议 / License

本项目采用 **[MIT-NC (MIT Non-Commercial License)](LICENSE)** 协议开源：
- 允许免费用于学习、个人游玩、非商业社区服务器、二次开发与分发（须保留版权与协议声明）；
- **未经作者书面授权，禁止任何形式的商业用途**（包括但不限于付费售卖、收费整合包捆绑、付费下载站分发或商业盈利服务器使用）。

This project is licensed under the **[MIT Non-Commercial License (MIT-NC)](LICENSE)**. Free for non-commercial use, modification, and redistribution with attribution; commercial use requires prior written consent from the copyright holder.
