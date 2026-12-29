package com.fakeplayermanager.model;

import java.util.List;

/**
 * Curated, 100% Chinese-localized dictionary of Carpet &amp; Carpet-Addition rules genuinely required by
 * FakePlayer Command Hub and Workflow Studio fake-player operations.
 * Matched strictly against LIVE registered rules from installed Carpet mods (zero uninstalled ghosts).
 *
 * Categorized into 4 balanced groups:
 * - CORE ("核心必开"): Essential summon, offline naming, backpack, ender chest, teleport &amp; remote spawning
 * - WORKFLOW ("工坊工作"): Fake-player automation &amp; workflow production commands (/playerAction, replenish, drop, etc.)
 * - PROTECT ("驻留防护"): Persistence across restarts, keep inventory, auto heal, anti-knockback/collision/portal
 * - PERF ("性能定位"): Async profile preload, offline fast spawn, memory leak fix, tick parity, chunk loading &amp; highlight
 */
public record CarpetRulePreset(
   String ruleName,
   String modKey,
   String modShortName,
   String modDisplayName,
   String commandPrefix,
   String enableValue,
   String disableValue,
   RuleCategory category,
   String chineseName,
   String chineseDesc,
   String adaptedFeature
) {
   public enum RuleCategory {
      CORE("core", "核心必开"),
      WORKFLOW("workflow", "工坊工作"),
      PROTECT("protect", "驻留防护"),
      PERF("perf", "性能定位");

      private final String key;
      private final String label;

      RuleCategory(String key, String label) {
         this.key = key;
         this.label = label;
      }

      public String key() {
         return this.key;
      }

      public String label() {
         return this.label;
      }
   }

   public static final List<CarpetRulePreset> BUILT_IN = List.of(
      // ==================== 1. CORE: 核心必开 ====================
      new CarpetRulePreset(
         "commandPlayer",
         "Carpet",
         "Carpet",
         "Carpet Mod",
         "carpet",
         "true",
         "false",
         RuleCategory.CORE,
         "假人控制命令 (/player)",
         "启用 /player 指令，使玩家可派遣、召回、停止并操控假人基础动作",
         "适配：新增派遣、拖拽派遣/召回、自动工坊流程、快捷指令与批量控制"
      ),
      new CarpetRulePreset(
         "allowSpawningOfflinePlayers",
         "Carpet",
         "Carpet",
         "Carpet Mod",
         "carpet",
         "true",
         "false",
         RuleCategory.CORE,
         "允许召唤离线/自定义名假人",
         "允许召唤 Fake_1 等自定义或离线名称假人，避免正版账号校验拦截派遣",
         "适配：新增假人自动编号 (Fake_1/2/3...) 与自定义档案派遣"
      ),
      new CarpetRulePreset(
         "openFakePlayerInventory",
         "GCA",
         "GCA",
         "GCA (Gugle Carpet Addition)",
         "carpet",
         "true",
         "false",
         RuleCategory.CORE,
         "右键打开假人背包 (GCA)",
         "允许在世界中直接右键在场假人打开其物品栏与装备栏",
         "适配：世界右键假人自动触发本模组「假人背包接管」界面"
      ),
      new CarpetRulePreset(
         "openFakePlayerEnderChest",
         "GCA",
         "GCA",
         "GCA (Gugle Carpet Addition)",
         "carpet",
         "true",
         "false",
         RuleCategory.CORE,
         "右键打开假人末影箱 (GCA)",
         "允许潜行右键在场假人打开其末影箱，方便快速存取贵重物品",
         "适配：假人背包「假人末影箱 / 我的末影箱」悬浮抽屉接管"
      ),
      new CarpetRulePreset(
         "openPlayerInventory",
         "Org",
         "Org",
         "Carpet Org Addition",
         "carpet",
         "fake_player",
         "false",
         RuleCategory.CORE,
         "右键打开假人背包 (Org)",
         "允许右键在场假人打开其背包，潜行右键打开假人末影箱（推荐设为 fake_player）",
         "适配：未安装 GCA 时作为世界右键假人背包接管入口"
      ),
      new CarpetRulePreset(
         "playerCommandOpenPlayerInventory",
         "Org",
         "Org",
         "Carpet Org Addition",
         "carpet",
         "true",
         "false",
         RuleCategory.CORE,
         "指令打开假人背包 (/player inventory)",
         "为 /player 增加 inventory 与 enderChest 子命令，支持命令打开假人背包",
         "适配：纯客户端兼容模式及关闭背包接管时的原生回退"
      ),
      new CarpetRulePreset(
         "playerCommandTeleportFakePlayer",
         "Org",
         "Org",
         "Carpet Org Addition",
         "carpet",
         "true",
         "false",
         RuleCategory.CORE,
         "假人传送子命令 (/player teleport)",
         "为 /player 增加 teleport 子命令，支持将假人传送至玩家身边",
         "适配：右键菜单「传送假人到我身边」与快捷传送指令"
      ),
      new CarpetRulePreset(
         "fakePlayerRemoteSpawning",
         "TIS",
         "TIS",
         "Carpet TIS Addition",
         "carpet",
         "true",
         "false",
         RuleCategory.CORE,
         "假人远程/跨维度召唤",
         "放开使用 /player 远程（>16 格）及跨维度召唤假人的距离限制",
         "适配：跨维度档案派遣、自动工坊远程开关机与全部派遣"
      ),

      // ==================== 2. WORKFLOW: 工坊工作（工作流与生产自动化） ====================
      new CarpetRulePreset(
         "commandPlayerAction",
         "Org",
         "Org",
         "Carpet Org Addition",
         "carpet",
         "true",
         "false",
         RuleCategory.WORKFLOW,
         "假人工作动作总开关 (/playerAction)",
         "启用 /playerAction 工作指令，解锁自动交易、自动合成、切石、分拣、清空/填充容器、自动钓鱼与自动种植等全套生产任务",
         "工坊适配：自动工坊「工作」分类全套交易/合成/分拣积木必需"
      ),
      new CarpetRulePreset(
         "quickSettingFakePlayerCraft",
         "Org",
         "Org",
         "Carpet Org Addition",
         "carpet",
         "true",
         "false",
         RuleCategory.WORKFLOW,
         "手持工作台快速配合成",
         "手持工作台右键在场假人即可打开图形化合成配方配置界面（需开启 commandPlayerAction）",
         "工坊适配：快速配置假人自动合成工作流配方"
      ),
      new CarpetRulePreset(
         "fakePlayerActionKeepItem",
         "Org",
         "Org",
         "Carpet Org Addition",
         "carpet",
         "true",
         "false",
         RuleCategory.WORKFLOW,
         "合成/交易保留模板物品",
         "假人执行自动合成或自动交易时在物品栏保留 1 个原料占位，防止槽位错乱",
         "工坊适配：长时间自动合成与村民交易防乱格"
      ),
      new CarpetRulePreset(
         "fakePlayerShulkerBoxItemHandling",
         "Org",
         "Org",
         "Carpet Org Addition",
         "carpet",
         "true",
         "false",
         RuleCategory.WORKFLOW,
         "工作直接读写潜影盒",
         "允许假人在合成、交易、分拣等工作任务中直接从背包潜影盒提取原料或存入产物",
         "工坊适配：配合 /playerAction 与离线背包预装潜影盒使用"
      ),
      new CarpetRulePreset(
         "fakePlayerMaxItemOperationCount",
         "Org",
         "Org",
         "Carpet Org Addition",
         "carpet",
         "-1",
         "1",
         RuleCategory.WORKFLOW,
         "单刻合成/交易无次数上限",
         "解除假人每游戏刻的物品合成/交易次数限制（开启设为 -1 无限制，关闭恢复 1 次/刻）",
         "工坊适配：大幅提升假人批量合成与交易吞吐效率"
      ),
      new CarpetRulePreset(
         "playerCommandCloseScreen",
         "Org",
         "Org",
         "Carpet Org Addition",
         "carpet",
         "true",
         "false",
         RuleCategory.WORKFLOW,
         "关闭假人当前界面 (/player esc)",
         "为 /player 增加 esc 子命令，可在工作流切换阶段或关机前关闭假人打开的容器/交易界面",
         "工坊适配：工作流阶段切换或关机前安全关闭假人 GUI"
      ),
      new CarpetRulePreset(
         "villagerInfiniteTrade",
         "Org",
         "Org",
         "Carpet Org Addition",
         "carpet",
         "true",
         "false",
         RuleCategory.WORKFLOW,
         "村民无限交易（防补货锁死）",
         "交易时不消耗村民可交易次数，防止假人持续自动交易触发锁交易停摆（偏机制改动，按需开启）",
         "工坊适配：配合 /playerAction trade 不间断自动交易"
      ),
      new CarpetRulePreset(
         "villagerVoidTrading",
         "Org",
         "Org",
         "Carpet Org Addition",
         "carpet",
         "true",
         "false",
         RuleCategory.WORKFLOW,
         "村民虚空交易支持",
         "离开村民交互距离后不强制关闭交易窗口，恢复虚空交易机制（按需开启）",
         "工坊适配：配合 /playerAction trade void_trade 工作流"
      ),
      new CarpetRulePreset(
         "commandPlayerActionPerTick",
         "TIS",
         "TIS",
         "Carpet TIS Addition",
         "carpet",
         "true",
         "false",
         RuleCategory.WORKFLOW,
         "单刻高频动作模式 (perTick)",
         "启用 /player <名> <动作> perTick 模式，支持单游戏刻内多次触发左键/右键动作",
         "工坊适配：高频骨粉催熟、高速放置等极限效率流程"
      ),
      new CarpetRulePreset(
         "fakePlayerAutoReplenishment",
         "GCA",
         "GCA",
         "GCA (Gugle Carpet Addition)",
         "carpet",
         "true",
         "false",
         RuleCategory.WORKFLOW,
         "假人自动补货 (GCA)",
         "假人手中树苗、骨粉或方块用完时自动从背包补充同类物品",
         "工坊适配：树场持续右键种树、铺方块等自动化工作流"
      ),
      new CarpetRulePreset(
         "fakePlayerAutoReplenishmentFormShulkerBox",
         "GCA",
         "GCA",
         "GCA (Gugle Carpet Addition)",
         "carpet",
         "true",
         "false",
         RuleCategory.WORKFLOW,
         "假人潜影盒自动补货 (GCA)",
         "假人自动补货时支持直接从背包内潜影盒提取耗材，显著延长挂机续航",
         "工坊适配：长时树场/建筑挂机配合离线背包预装潜影盒"
      ),
      new CarpetRulePreset(
         "fakePlayerAutoReplaceTool",
         "GCA",
         "GCA",
         "GCA (Gugle Carpet Addition)",
         "carpet",
         "true",
         "false",
         RuleCategory.WORKFLOW,
         "假人自动更换耐久工具 (GCA)",
         "假人手中工具即将损坏时自动切换背包内备用工具，防止工具损毁导致工作中断",
         "工坊适配：持续左键挖掘/砍树工作流保护附魔工具"
      ),
      new CarpetRulePreset(
         "fakePlayerAutoFish",
         "GCA",
         "GCA",
         "GCA (Gugle Carpet Addition)",
         "carpet",
         "true",
         "false",
         RuleCategory.WORKFLOW,
         "假人自动钓鱼 (GCA)",
         "假人抛竿后自动检测浮漂咬钩并收杆重抛",
         "工坊适配：工作流配合右键实现全自动钓鱼挂机"
      ),
      new CarpetRulePreset(
         "fakePlayerRangeControl",
         "FGA",
         "FGA",
         "Carpet FGA Addition",
         "carpet",
         "true",
         "false",
         RuleCategory.WORKFLOW,
         "假人区域控制与寻路 (FGA)",
         "启用假人区域放置、区域破坏、方块交互与寻路指令",
         "工坊适配：在自定义指令积木中编排大范围建造与清理"
      ),
      new CarpetRulePreset(
         "fakePlayerDropEnhancement",
         "FGA",
         "FGA",
         "Carpet FGA Addition",
         "carpet",
         "true",
         "false",
         RuleCategory.WORKFLOW,
         "假人丢弃物品筛选增强 (FGA)",
         "扩展 /player drop 与 dropStack，支持按物品筛选、潜影盒状态与定时丢弃",
         "工坊适配：精确分拣或定时卸载假人背包中的指定产物"
      ),
      new CarpetRulePreset(
         "fakePlayerItemSort",
         "FGA",
         "FGA",
         "Carpet FGA Addition",
         "carpet",
         "true",
         "false",
         RuleCategory.WORKFLOW,
         "假人背包自动整理 (FGA)",
         "支持命令触发整理假人背包内物品并合并堆叠",
         "工坊适配：长时间挂机收集后整理假人背包空间"
      ),
      new CarpetRulePreset(
         "fakePlayerDropAll",
         "PRY",
         "PRY",
         "Carpet PRY Addition",
         "carpet",
         "true",
         "false",
         RuleCategory.WORKFLOW,
         "假人持续清空背包 (/player dropall)",
         "为 /player 添加 dropall 子命令，按节奏逐组丢出假人背包全部物品",
         "工坊适配：在工作流中定时将产物丢入收集水道"
      ),
      new CarpetRulePreset(
         "fakePlayerSendto",
         "PRY",
         "PRY",
         "Carpet PRY Addition",
         "carpet",
         "true",
         "false",
         RuleCategory.WORKFLOW,
         "假人间物品中转 (/player sendto)",
         "为 /player 添加 sendto 子命令，在多个假人之间单向自动转移物品",
         "工坊适配：多假人流水线自动中转原料与产物"
      ),
      new CarpetRulePreset(
         "fakePlayerBrain",
         "PRY",
         "PRY",
         "Carpet PRY Addition",
         "carpet",
         "true",
         "false",
         RuleCategory.WORKFLOW,
         "假人自主 AI 行为 (/player brain)",
         "为 /player 添加 brain 子命令，让假人模拟原版生物逻辑自主行动",
         "工坊适配：在自定义工作流中开启自主行为模式"
      ),
      new CarpetRulePreset(
         "fakePlayerTpp",
         "PRY",
         "PRY",
         "Carpet PRY Addition",
         "carpet",
         "true",
         "false",
         RuleCategory.WORKFLOW,
         "假人站位精准微调 (/player tpp)",
         "为 /player 添加 tpp 子命令，支持将假人精准对齐到指定坐标与朝向",
         "工坊适配：工作流执行前二次校准假人站位与视角"
      ),

      // ==================== 3. PROTECT: 驻留防护（持久化、防死亡与防偏移） ====================
      new CarpetRulePreset(
         "fakePlayerResident",
         "GCA",
         "GCA",
         "GCA (Gugle Carpet Addition)",
         "carpet",
         "true",
         "false",
         RuleCategory.PROTECT,
         "假人退出存档驻留 (GCA)",
         "退出单人世界或重启服务端后自动保留之前在场的假人，无需重新派遣",
         "适配：重进存档后自动恢复在场假人列表"
      ),
      new CarpetRulePreset(
         "fakePlayerReloadAction",
         "GCA",
         "GCA",
         "GCA (Gugle Carpet Addition)",
         "carpet",
         "true",
         "false",
         RuleCategory.PROTECT,
         "假人挂机动作持久化 (GCA)",
         "重进存档后自动恢复假人退出前执行的挂机动作（工坊建议保持开启“清动作”避免误操作）",
         "适配：挂机动作跨重启保持生效"
      ),
      new CarpetRulePreset(
         "enhancedFakePlayerRejoin",
         "FGA",
         "FGA",
         "Carpet FGA Addition",
         "carpet",
         "true",
         "false",
         RuleCategory.PROTECT,
         "假人重连状态增强恢复 (FGA)",
         "重启服务端后增强恢复假人的完整状态与挂载行为",
         "适配：配合多假人长时自动化稳定驻留"
      ),
      new CarpetRulePreset(
         "fakePlayerKeepInventory",
         "Org",
         "Org",
         "Carpet Org Addition",
         "carpet",
         "true",
         "false",
         RuleCategory.PROTECT,
         "假人死亡不掉落 (Org)",
         "假人意外死亡后保留全部背包物品、护甲装备与经验值",
         "适配：保护通过本模组配置的贵重装备与挂机掉落物"
      ),
      new CarpetRulePreset(
         "fakePlayerHeal",
         "Org",
         "Org",
         "Carpet Org Addition",
         "carpet",
         "true",
         "false",
         RuleCategory.PROTECT,
         "假人定时自动回血 (Org)",
         "在场假人每 2 秒自动回复 1 点生命值，显著降低挂机暴毙风险",
         "适配：配合 Tab 列表血量监控与假人详情浮窗"
      ),
      new CarpetRulePreset(
         "fakePlayerSpawnNoKnockback",
         "Org",
         "Org",
         "Carpet Org Addition",
         "carpet",
         "true",
         "false",
         RuleCategory.PROTECT,
         "假人上线清除残余击退 (Org)",
         "派遣上线时清除上次下线残余的击退动量、着火与摔落距离",
         "适配：确保按档案坐标精确落位不发生偏移"
      ),
      new CarpetRulePreset(
         "fakePlayerIgnoreThornsDamage",
         "Ice",
         "Ice",
         "Carpet Ice Addition",
         "carpet",
         "true",
         "false",
         RuleCategory.PROTECT,
         "假人免疫荆棘反伤 (Ice)",
         "假人攻击带有荆棘附魔的生物时不受反伤伤害",
         "适配：保护左键定时攻击刷怪的假人安全挂机"
      ),
      new CarpetRulePreset(
         "disableFakePlayerCollision",
         "SDK",
         "SDK",
         "Carpet SDK Addition",
         "carpet",
         "true",
         "false",
         RuleCategory.PROTECT,
         "禁用假人实体碰撞 (SDK)",
         "关闭假人与其他生物/玩家的碰撞推挤，防止工作站位被挤偏",
         "适配：保持树场、交易与开关机假人站位纹丝不动"
      ),
      new CarpetRulePreset(
         "commandPlayerNoNetherPortalTeleport",
         "AMS",
         "AMS",
         "Carpet AMS Addition",
         "carpet",
         "true",
         "false",
         RuleCategory.PROTECT,
         "禁止假人误入下界传送门 (AMS)",
         "启用 /playerNoNetherPortalTeleport 黑名单，防止假人误穿地狱门错位",
         "适配：保护地狱门附近挂机的假人固定在档案位置"
      ),
      new CarpetRulePreset(
         "fakePlayerPickUpController",
         "AMS",
         "AMS",
         "Carpet AMS Addition",
         "carpet",
         "true",
         "false",
         RuleCategory.PROTECT,
         "假人拾取物品开关控制 (AMS)",
         "支持控制假人是否拾取地上掉落物，防止背包被杂物塞满",
         "适配：保护工作流假人背包不被无关掉落物堵塞"
      ),

      // ==================== 4. PERF: 性能定位（生成优化、时序与区块定位） ====================
      new CarpetRulePreset(
         "fakePlayerSpawnMemoryLeakFix",
         "Org",
         "Org",
         "Carpet Org Addition",
         "carpet",
         "true",
         "false",
         RuleCategory.PERF,
         "假人生成内存泄漏修复 (Org)",
         "修复安装 Fabric API 时反复派遣与召回假人可能引起的内存泄漏",
         "适配：自动工坊高频定时开关机长时运行稳定"
      ),
      new CarpetRulePreset(
         "fakePlayerTicksLikeRealPlayer",
         "TIS",
         "TIS",
         "Carpet TIS Addition",
         "carpet",
         "true",
         "false",
         RuleCategory.PERF,
         "假人按真人时序运算 (TIS)",
         "调整假人运算与 /player 动作的游戏刻阶段，使其行为时序与真人一致",
         "适配：让拉拉杆、右键、攻击等工作流动作更贴近真人时机"
      ),
      new CarpetRulePreset(
         "fakePlayerInteractLikeClient",
         "AMS",
         "AMS",
         "Carpet AMS Addition",
         "carpet",
         "true",
         "false",
         RuleCategory.PERF,
         "假人按客户端逻辑交互 (AMS)",
         "使假人右键交互行为更贴近真实客户端点击逻辑",
         "适配：提高工作流中右键交互拉杆、按钮与容器的成功率"
      ),
      new CarpetRulePreset(
         "fakePlayerProfilePreload",
         "FGA",
         "FGA",
         "Carpet FGA Addition",
         "carpet",
         "adaptive",
         "false",
         RuleCategory.PERF,
         "假人档案异步预加载 (FGA)",
         "召唤假人前异步预加载档案，避免正版校验阻塞服务端主线程造成卡顿",
         "适配：提升自动工坊连续派遣与全部派遣流畅度（提示已自动静默）"
      ),
      new CarpetRulePreset(
         "forcefullyGenerateOfflineFakePlayer",
         "SDK",
         "SDK",
         "Carpet SDK Addition",
         "carpet",
         "true",
         "false",
         RuleCategory.PERF,
         "强制极速生成离线假人 (SDK)",
         "跳过召唤时的 Mojang 网络请求直接生成离线假人，消除派遣延迟（本模组已自动兜底恢复假人背包与装备数据）",
         "适配：大幅加快离线/局域网下自动工坊上线假人的速度"
      ),
      new CarpetRulePreset(
         "fakePlayerUseOfflinePlayerUUID",
         "AMS",
         "AMS",
         "Carpet AMS Addition",
         "carpet",
         "true",
         "false",
         RuleCategory.PERF,
         "假人使用离线 UUID (AMS)",
         "假人强制使用离线 UUID 生成，避免重复请求正版皮肤/档案服务器",
         "适配：加快离线环境派遣速度并保持档案 UUID 稳定"
      ),
      new CarpetRulePreset(
         "fakePlayerDefaultSurvivalMode",
         "AMS",
         "AMS",
         "Carpet AMS Addition",
         "carpet",
         "true",
         "false",
         RuleCategory.PERF,
         "假人默认生存模式生成 (AMS)",
         "创造模式玩家直接召唤假人时默认以生存模式生成，避免误生成创造假人",
         "适配：配合服务端「允许创造模式假人」安全策略"
      ),
      new CarpetRulePreset(
         "commandPlayerChunkLoadController",
         "AMS",
         "AMS",
         "Carpet AMS Addition",
         "carpet",
         "true",
         "false",
         RuleCategory.PERF,
         "假人区块加载控制 (/playerChunkLoading)",
         "启用 /playerChunkLoading 命令，按需开关指定假人的区块加载能力",
         "适配：工坊关机加载或挂机按需控制区块加载范围"
      ),
      new CarpetRulePreset(
         "commandPlayerLeader",
         "AMS",
         "AMS",
         "Carpet AMS Addition",
         "carpet",
         "true",
         "false",
         RuleCategory.PERF,
         "假人导游高亮定位 (/leader)",
         "启用 /leader 命令发光高亮目标假人位置，便于远距离快速寻找",
         "适配：快速定位世界中正在执行工作流的假人"
      )
   );

   public static CarpetRulePreset findByName(String ruleName) {
      if (ruleName == null || ruleName.isBlank()) {
         return null;
      }
      for (CarpetRulePreset p : BUILT_IN) {
         if (p.ruleName.equalsIgnoreCase(ruleName)) {
            return p;
         }
      }
      return null;
   }
}
