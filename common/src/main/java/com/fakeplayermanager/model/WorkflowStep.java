package com.fakeplayermanager.model;

import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * A single low-code step inside a FakeWorkflow phase (startup or shutdown).
 */
public class WorkflowStep {
   public String id = shortUuid();
   /**
    * Step types:
    * - "summon" : Spawn saved fake player profile
    * - "recall" : Kill/recall fake player
    * - "stop"   : Stop all actions (/player stop + /playerAction stop)
    * - "action" : Built-in /player action (use/attack/jump/sneak/drop/...)
    * - "work"           : Carpet addition work command (Org trade/craft/stonecut/sort/fish/plant, PRY dropall/sendto, AMS chunkload)
    * - "wait"           : Wait N ticks (20 ticks = 1 second)
    * - "redstone_check" : Standalone interactive redstone component state check
    * - "custom"         : Custom command supporting {name} and {executor}
    */
   public String type = "action";
   public String targetFakeId = "";
   public String label = "";
   /**
    * For "summon": null = inherit workflow.clearActionsOnSummon, true/false = explicit override.
    */
   public Boolean clearActionsBeforeSummon = null;
   public String actionCmd = "use";
   public String actionMode = "once";
   public int actionTicks = 20;
   public int delayTicks = 60;
   public String workPreset = "";
   public String workArg = "";
   public String customCommand = "";
   public String note = "";

   // Redstone State Check fields (used by standalone "redstone_check" steps & legacy action guards)
   public boolean redstoneGuardEnabled = false;
   /**
    * Expected target state: "on" (activated/lit/open) or "off" (inactive/unlit/closed).
    */
   public String redstoneExpectedState = "on";
   /**
    * Behavior when the target redstone component is ALREADY in the expected state:
    * - "skip_next"  : Skip the immediately following step (default, e.g. skip clicking lever to prevent toggling it off)
    * - "stop_phase" : End the current phase immediately
    */
   public String redstoneMatchAction = "skip_next";
   public boolean redstoneUseExplicitPos = false;
   public String redstoneDimension = "minecraft:overworld";
   public int redstoneX = 0;
   public int redstoneY = 64;
   public int redstoneZ = 0;

   public record WorkCommandPreset(
      String key,
      String modKey,
      String modShort,
      String requiredRule,
      String chineseName,
      String defaultArg,
      String argHint,
      String cmdTemplate,
      String desc
   ) {
      public String buildCommand(String fakeId, String argValue) {
         String safeFake = fakeId == null ? "" : fakeId.trim();
         String effectiveArg = (argValue != null && !argValue.isBlank()) ? argValue.trim() : this.defaultArg;
         String cmd = this.cmdTemplate
            .replace("{name}", safeFake)
            .replace("{arg}", effectiveArg == null ? "" : effectiveArg);
         return cmd.replaceAll("\\s+", " ").trim();
      }
   }

   public static final List<WorkCommandPreset> WORK_PRESETS = List.of(
      new WorkCommandPreset(
         "org_trade", "Org", "Org", "commandPlayerAction",
         "假人自动交易", "1", "交易项序号 (如 1)",
         "playerAction {name} trade {arg}",
         "让假人与正对的村民持续交易第 N 个交易项（需开启 commandPlayerAction）"
      ),
      new WorkCommandPreset(
         "org_void_trade", "Org", "Org", "commandPlayerAction",
         "假人虚空交易", "1", "交易项序号 (如 1)",
         "playerAction {name} trade {arg} void_trade",
         "让假人以虚空交易模式持续交易指定项（需开启 commandPlayerAction 与 villagerVoidTrading）"
      ),
      new WorkCommandPreset(
         "org_craft_gui", "Org", "Org", "commandPlayerAction",
         "假人合成 (打开配置GUI)", "", "无需参数",
         "playerAction {name} craft gui",
         "为假人打开工作台自动合成配置界面（或直接使用单/四/九格合成指令）"
      ),
      new WorkCommandPreset(
         "org_craft_one", "Org", "Org", "commandPlayerAction",
         "假人单物品合成", "minecraft:oak_log", "原料物品ID (如 minecraft:oak_log)",
         "playerAction {name} craft one {arg}",
         "让假人持续执行 1 格单物品合成（如原木合木板、骨块合骨粉）"
      ),
      new WorkCommandPreset(
         "org_craft_four", "Org", "Org", "commandPlayerAction",
         "假人2×2四格合成", "minecraft:snowball", "原料物品ID (如 minecraft:snowball)",
         "playerAction {name} craft four {arg}",
         "让假人持续执行 2×2 同物品四格合成（如雪球合雪块、石英合石英块）"
      ),
      new WorkCommandPreset(
         "org_craft_nine", "Org", "Org", "commandPlayerAction",
         "假人3×3九格压缩合成", "minecraft:iron_ingot", "原料物品ID (如 minecraft:iron_ingot)",
         "playerAction {name} craft nine {arg}",
         "让假人面对工作台持续执行 3×3 九格压缩合成（如铁锭合铁块、骨粉合骨块）"
      ),
      new WorkCommandPreset(
         "org_stonecut_gui", "Org", "Org", "commandPlayerAction",
         "假人自动切石 (GUI)", "", "无需参数",
         "playerAction {name} stonecutting gui",
         "为假人打开切石机自动切石配置界面"
      ),
      new WorkCommandPreset(
         "org_sort", "Org", "Org", "commandPlayerAction",
         "假人自动分拣物品", "minecraft:emerald at ~1 ~ ~ ~-1 ~ ~", "物品ID at 目标坐标 其他坐标",
         "playerAction {name} sorting {arg}",
         "让假人持续分拣指定物品与其他杂物到两个方向坐标（格式：物品 at X1 Y1 Z1 X2 Y2 Z2）"
      ),
      new WorkCommandPreset(
         "org_clean", "Org", "Org", "commandPlayerAction",
         "假人清空容器", "", "留空清空全部，或填物品ID",
         "playerAction {name} empty {arg}",
         "让假人持续将打开的箱子/潜影盒中物品丢出清空（/playerAction <名> empty）"
      ),
      new WorkCommandPreset(
         "org_fill", "Org", "Org", "commandPlayerAction",
         "假人填充容器", "", "留空填充全部，或填物品ID",
         "playerAction {name} fill {arg}",
         "让假人持续将背包物品填入打开的箱子/潜影盒"
      ),
      new WorkCommandPreset(
         "org_fishing", "Org", "Org", "commandPlayerAction",
         "假人自动钓鱼 (Org)", "", "无需参数",
         "playerAction {name} fishing",
         "使用 Carpet Org 引擎让假人全自动抛竿钓鱼"
      ),
      new WorkCommandPreset(
         "org_plant", "Org", "Org", "commandPlayerAction",
         "假人自动种植 (Org)", "", "无需参数",
         "playerAction {name} plant",
         "使用 Carpet Org 引擎让假人自动种植农作物或树苗"
      ),
      new WorkCommandPreset(
         "org_stop", "Org", "Org", "commandPlayerAction",
         "停止假人工作动作 (Org)", "", "无需参数",
         "playerAction {name} stop",
         "停止假人通过 /playerAction 启动的合成/交易/分拣/钓鱼等全部工作任务"
      ),
      new WorkCommandPreset(
         "org_esc", "Org", "Org", "playerCommandCloseScreen",
         "关闭假人当前界面 (esc)", "", "无需参数",
         "player {name} esc",
         "关闭假人当前打开的村民交易、箱子或工作台界面"
      ),
      new WorkCommandPreset(
         "pry_dropall", "PRY", "PRY", "fakePlayerDropAll",
         "假人持续清空背包", "", "可选间隔刻数，留空立即清空",
         "player {name} dropall {arg}",
         "让假人立即或按节奏逐组丢出背包中所有物品（Carpet PRY）"
      ),
      new WorkCommandPreset(
         "pry_sendto", "PRY", "PRY", "fakePlayerSendto",
         "假人间背包物品转移", "Fake_2", "接收方假人游戏名 (如 Fake_2)",
         "player {name} sendto {arg}",
         "将当前假人背包物品自动单向传输给另一个假人（Carpet PRY）"
      ),
      new WorkCommandPreset(
         "ams_chunkload_on", "AMS", "AMS", "commandPlayerChunkLoadController",
         "开启假人区块加载", "", "无需参数",
         "execute as {name} run playerChunkLoading true",
         "开启目标假人的区块加载（Carpet AMS）"
      ),
      new WorkCommandPreset(
         "ams_chunkload_off", "AMS", "AMS", "commandPlayerChunkLoadController",
         "关闭假人区块加载", "", "无需参数",
         "execute as {name} run playerChunkLoading false",
         "关闭目标假人的区块加载（Carpet AMS）"
      )
   );

   public static WorkCommandPreset findWorkPreset(String key) {
      if (key == null || key.isBlank()) {
         return null;
      }
      for (WorkCommandPreset p : WORK_PRESETS) {
         if (p.key().equalsIgnoreCase(key)) {
            return p;
         }
      }
      return null;
   }

   public static String shortUuid() {
      return UUID.randomUUID().toString().substring(0, 8);
   }

   public WorkflowStep() {
   }

   public WorkflowStep copy() {
      WorkflowStep s = new WorkflowStep();
      s.id = this.id != null && !this.id.isBlank() ? this.id : shortUuid();
      s.type = this.type;
      s.targetFakeId = this.targetFakeId;
      s.label = this.label;
      s.clearActionsBeforeSummon = this.clearActionsBeforeSummon;
      s.actionCmd = this.actionCmd;
      s.actionMode = this.actionMode;
      s.actionTicks = this.actionTicks;
      s.delayTicks = this.delayTicks;
      s.workPreset = this.workPreset;
      s.workArg = this.workArg;
      s.customCommand = this.customCommand;
      s.note = this.note;
      s.redstoneGuardEnabled = this.redstoneGuardEnabled;
      s.redstoneExpectedState = this.redstoneExpectedState;
      s.redstoneMatchAction = this.redstoneMatchAction != null ? this.redstoneMatchAction : "skip_next";
      s.redstoneUseExplicitPos = this.redstoneUseExplicitPos;
      s.redstoneDimension = this.redstoneDimension;
      s.redstoneX = this.redstoneX;
      s.redstoneY = this.redstoneY;
      s.redstoneZ = this.redstoneZ;
      return s;
   }

   public WorkflowStep duplicateWithNewId() {
      WorkflowStep s = this.copy();
      s.id = shortUuid();
      return s;
   }

   public static WorkflowStep summon(String fakeId, Boolean clearActions) {
      WorkflowStep s = new WorkflowStep();
      s.type = "summon";
      s.targetFakeId = fakeId == null ? "" : fakeId;
      s.clearActionsBeforeSummon = clearActions;
      return s;
   }

   public static WorkflowStep recall(String fakeId) {
      WorkflowStep s = new WorkflowStep();
      s.type = "recall";
      s.targetFakeId = fakeId == null ? "" : fakeId;
      return s;
   }

   public static WorkflowStep stop(String fakeId) {
      WorkflowStep s = new WorkflowStep();
      s.type = "stop";
      s.targetFakeId = fakeId == null ? "" : fakeId;
      return s;
   }

   public static WorkflowStep action(String fakeId, String cmd, String mode, int ticks) {
      WorkflowStep s = new WorkflowStep();
      s.type = "action";
      s.targetFakeId = fakeId == null ? "" : fakeId;
      s.actionCmd = cmd == null ? "use" : cmd;
      s.actionMode = mode == null ? "once" : mode;
      s.actionTicks = Math.max(1, ticks);
      return s;
   }

   public static WorkflowStep waitTicks(int ticks, String note) {
      WorkflowStep s = new WorkflowStep();
      s.type = "wait";
      s.delayTicks = Math.max(1, ticks);
      s.note = note == null ? "" : note;
      return s;
   }

   public static WorkflowStep work(String fakeId, String presetKey, String arg) {
      WorkflowStep s = new WorkflowStep();
      s.type = "work";
      s.targetFakeId = fakeId == null ? "" : fakeId;
      WorkCommandPreset p = findWorkPreset(presetKey);
      s.workPreset = p != null ? p.key() : (presetKey == null ? "" : presetKey);
      s.workArg = arg != null ? arg : (p != null ? p.defaultArg() : "");
      return s;
   }

   public static WorkflowStep redstoneCheck(String fakeId, String expectedState, String matchAction, String label) {
      WorkflowStep s = new WorkflowStep();
      s.type = "redstone_check";
      s.targetFakeId = fakeId == null ? "" : fakeId;
      s.label = label == null ? "" : label;
      s.redstoneGuardEnabled = true;
      s.redstoneExpectedState = "off".equalsIgnoreCase(expectedState) ? "off" : "on";
      s.redstoneMatchAction = "stop_phase".equalsIgnoreCase(matchAction) ? "stop_phase" : "skip_next";
      return s;
   }

   public static WorkflowStep custom(String fakeId, String label, String cmd) {
      WorkflowStep s = new WorkflowStep();
      s.type = "custom";
      s.targetFakeId = fakeId == null ? "" : fakeId;
      s.label = label == null ? "" : label;
      s.customCommand = cmd == null ? "" : cmd;
      return s;
   }

   public boolean isRedstoneStep() {
      return "redstone_check".equals(this.type);
   }

   public boolean supportsRedstoneGuard() {
      return this.isRedstoneStep() || ("action".equals(this.type) && ("use".equals(this.actionCmd) || "attack".equals(this.actionCmd)));
   }

   public boolean needsFakeTarget() {
      if ("wait".equals(this.type)) {
         return false;
      }
      if ("redstone_check".equals(this.type) && this.redstoneUseExplicitPos) {
         return false;
      }
      return true;
   }

   public boolean effectiveClearActions(boolean workflowDefault) {
      return this.clearActionsBeforeSummon != null ? this.clearActionsBeforeSummon : workflowDefault;
   }

   public String getTypeDisplayName() {
      if (this.type == null) {
         return "步骤";
      }
      return switch (this.type) {
         case "summon" -> "上线假人";
         case "recall" -> "下线假人";
         case "stop" -> "停止动作";
         case "action" -> "基础指令";
         case "work" -> "地毯工作";
         case "wait" -> "等待延时";
         case "redstone_check" -> "红石检测";
         case "custom" -> "自定义指令";
         default -> "步骤";
      };
   }

   public String getAutoTitle(String resolvedFakeDisplay) {
      if (this.label != null && !this.label.isBlank()) {
         return this.label.trim();
      }
      String target = (resolvedFakeDisplay != null && !resolvedFakeDisplay.isBlank())
         ? resolvedFakeDisplay
         : ((this.targetFakeId != null && !this.targetFakeId.isBlank()) ? this.targetFakeId : "未指定假人");
      return switch (this.type != null ? this.type : "") {
         case "summon" -> "上线假人 · " + target;
         case "recall" -> "下线召回 · " + target;
         case "stop" -> "停止全部动作 · " + target;
         case "wait" -> "等待 " + formatDelay(this.delayTicks);
         case "action" -> {
            String cmdName = QuickActionEntry.commandDisplayName(this.actionCmd);
            if (QuickActionEntry.supportsMode(this.actionCmd)) {
               String modeTxt = switch (this.actionMode != null ? this.actionMode : "once") {
                  case "continuous" -> "持续";
                  case "interval" -> "每" + Math.max(1, this.actionTicks) + "刻";
                  default -> "单次";
               };
               yield target + " · " + cmdName + " (" + modeTxt + ")";
            }
            yield target + " · " + cmdName;
         }
         case "work" -> {
            WorkCommandPreset wp = findWorkPreset(this.workPreset);
            String wName = wp != null ? wp.chineseName() : "地毯工作指令";
            yield target + " · " + wName;
         }
         case "redstone_check" -> {
            String cond = "off".equalsIgnoreCase(this.redstoneExpectedState) ? "若已关闭" : "若已打开";
            String act = "stop_phase".equalsIgnoreCase(this.redstoneMatchAction) ? "直接结束" : "跳过下一步";
            yield "红石判断 · " + cond + " → " + act;
         }
         case "custom" -> "自定义指令" + (this.targetFakeId != null && !this.targetFakeId.isBlank() ? " · " + target : "");
         default -> "未知步骤";
      };
   }

   public String buildPreviewCommand(String executorName) {
      String target = (this.targetFakeId != null && !this.targetFakeId.isBlank()) ? this.targetFakeId.trim() : "<假人>";
      String exec = (executorName != null && !executorName.isBlank()) ? executorName : "@s";
      return switch (this.type != null ? this.type : "") {
         case "summon" -> "/player " + target + " spawn ...";
         case "recall" -> "/player " + target + " kill";
         case "stop" -> "/player " + target + " stop";
         case "wait" -> "等待 " + Math.max(1, this.delayTicks) + " 游戏刻 (" + formatDelay(this.delayTicks) + ")";
         case "action" -> {
            QuickActionEntry qa = new QuickActionEntry(this.actionCmd, "", "#FFFFFF", this.actionMode, Math.max(1, this.actionTicks), 0);
            String c = qa.buildCommand(target, exec);
            yield c.isBlank() ? "" : "/" + c;
         }
         case "work" -> {
            WorkCommandPreset wp = findWorkPreset(this.workPreset);
            if (wp != null) {
               yield "/" + wp.buildCommand(target, this.workArg);
            }
            yield this.customCommand == null ? "" : (this.customCommand.startsWith("/") ? this.customCommand : "/" + this.customCommand);
         }
         case "redstone_check" -> {
            String loc = this.redstoneUseExplicitPos
               ? (FakePlayerProfile.formatDimensionName(this.redstoneDimension) + " (" + this.redstoneX + "," + this.redstoneY + "," + this.redstoneZ + ")")
               : ("看 " + target + " 面前的方块");
            String cond = "off".equalsIgnoreCase(this.redstoneExpectedState) ? "已关闭/熄灭" : "已打开/亮起";
            String act = "stop_phase".equalsIgnoreCase(this.redstoneMatchAction) ? "就结束本流程" : "就跳过下一步";
            yield loc + " · 若" + cond + act;
         }
         case "custom" -> {
            String raw = this.customCommand == null ? "" : this.customCommand.trim();
            if (raw.isEmpty()) {
               yield "(未填写自定义指令)";
            }
            String built = raw.replace("{name}", target).replace("<name>", target).replace("{executor}", exec);
            yield built.startsWith("/") ? built : "/" + built;
         }
         default -> "";
      };
   }

   public static String formatDelay(int ticks) {
      int safe = Math.max(1, ticks);
      if (safe >= 1200 && safe % 1200 == 0) {
         return (safe / 1200) + " 分钟 (" + safe + " 刻)";
      }
      double sec = safe / 20.0;
      String secStr = Math.abs(sec - Math.rint(sec)) < 1.0E-6
         ? String.valueOf((int)Math.rint(sec))
         : String.format(Locale.ROOT, "%.1f", sec);
      return secStr + " 秒 (" + safe + " 刻)";
   }
}
