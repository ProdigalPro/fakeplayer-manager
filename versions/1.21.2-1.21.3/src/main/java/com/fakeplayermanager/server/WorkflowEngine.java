package com.fakeplayermanager.server;

import com.fakeplayermanager.FakePlayerManagerMod;
import com.fakeplayermanager.ModCompat;
import com.fakeplayermanager.api.FakePlayerHubApi;
import com.fakeplayermanager.model.FakePlayerProfile;
import com.fakeplayermanager.model.FakeWorkflow;
import com.fakeplayermanager.model.QuickActionEntry;
import com.fakeplayermanager.model.ServerSettingsData;
import com.fakeplayermanager.model.WorkflowRuntimeStatus;
import com.fakeplayermanager.model.WorkflowStep;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/**
 * Server-side tick-accurate execution engine for 2-phase (startup / shutdown) low-code fake player workflows.
 * Handles spawn settlement delays, optional action-clearing before/on summon, Carpet & Org work commands,
 * independent manual execution, and timed/cyclic scheduling.
 */
public final class WorkflowEngine {
   private static final Map<String, ActiveRun> ACTIVE_RUNS = new LinkedHashMap<>();
   private static boolean dirtySinceLastBroadcast = false;

   private WorkflowEngine() {
   }

   private static final class ActiveRun {
      final String workflowId;
      FakeWorkflow workflow;
      UUID actorUuid;
      String actorName;
      boolean creativeAllowed;
      boolean scheduledMode;

      String state = "IDLE"; // DELAYED_START, STARTING, RUNNING, STOPPING, COOLDOWN
      String activePhase = ""; // "startup", "shutdown"
      int stepIndex = 0;
      int stepWaitTicks = 0;
      int scheduleTicks = 0;

      // Spawn-wait sub-state for "summon" steps
      boolean waitingForSpawn = false;
      String waitingSpawnFakeId = "";
      boolean waitingSpawnClearActions = true;
      int waitingSpawnTimeout = 0;
      int postSpawnClearTicks = 0;

      String lastError = "";
      String statusText = "待机";

      ActiveRun(FakeWorkflow workflow, ServerPlayer actor, boolean creativeAllowed, boolean scheduledMode) {
         this.workflowId = workflow.id;
         this.workflow = workflow.copy();
         this.actorUuid = actor.getUUID();
         this.actorName = actor.getGameProfile().getName();
         this.creativeAllowed = creativeAllowed;
         this.scheduledMode = scheduledMode;
      }

      WorkflowRuntimeStatus toStatus() {
         WorkflowRuntimeStatus st = new WorkflowRuntimeStatus();
         st.workflowId = this.workflowId;
         st.state = this.state;
         st.activePhase = this.activePhase;
         List<WorkflowStep> steps = this.activePhase.isEmpty() ? List.of() : this.workflow.stepsForPhase(this.activePhase);
         st.totalSteps = steps.size();
         st.currentStepIndex = ("STARTING".equals(this.state) || "STOPPING".equals(this.state))
            ? Math.min(this.stepIndex, Math.max(0, steps.size() - 1))
            : -1;
         st.stepWaitTicksRemaining = Math.max(0, this.stepWaitTicks);
         st.scheduleTicksRemaining = Math.max(0, this.scheduleTicks);
         st.scheduledMode = this.scheduledMode;
         st.statusText = this.statusText;
         st.lastError = this.lastError;
         return st;
      }
   }

   public static void clearAll() {
      ACTIVE_RUNS.clear();
      dirtySinceLastBroadcast = false;
   }

   public static boolean hasActiveRuns() {
      return !ACTIVE_RUNS.isEmpty();
   }

   public static boolean consumeDirty() {
      boolean d = dirtySinceLastBroadcast;
      dirtySinceLastBroadcast = false;
      return d;
   }

   public static List<WorkflowRuntimeStatus> collectStatuses() {
      List<WorkflowRuntimeStatus> out = new ArrayList<>(ACTIVE_RUNS.size());
      for (ActiveRun run : ACTIVE_RUNS.values()) {
         out.add(run.toStatus());
      }
      return out;
   }

   public static void startPhase(
      MinecraftServer server,
      FpmServerState state,
      ServerPlayer actor,
      FakeWorkflow workflow,
      String phase,
      boolean scheduledMode
   ) {
      if (server == null || state == null || actor == null || workflow == null) {
         return;
      }
      int perm = FpmServerManager.getPermissionLevel(actor);
      ServerSettingsData settings = state.getSettings();
      boolean creativeAllowed = perm >= 4 && settings.allowCreativeFakePlayers;

      if (scheduledMode && !workflow.isScheduleReady()) {
         FpmServerManager.sendFeedbackPublic(actor, "error", false,
            "工作流「" + workflow.name + "」尚未配置定时参数，请先点击「定时」按钮完成设置");
         return;
      }

      ActiveRun run = new ActiveRun(workflow, actor, creativeAllowed, scheduledMode);

      if (scheduledMode && workflow.delayedStartEnabled && workflow.delayedStartSeconds > 0 && "startup".equalsIgnoreCase(phase)) {
         run.state = "DELAYED_START";
         run.activePhase = "";
         run.scheduleTicks = workflow.delayedStartSeconds * 20;
         run.statusText = "延时开机倒计时 " + FakeWorkflow.formatDurationSeconds(workflow.delayedStartSeconds);
         ACTIVE_RUNS.put(workflow.id, run);
         dirtySinceLastBroadcast = true;
         state.recordAudit(actor.getUUID().toString(), actor.getGameProfile().getName(), "workflow.schedule", workflow.name,
            "启动定时工作流（延时 " + workflow.delayedStartSeconds + " 秒开机）");
         FpmServerManager.sendFeedbackPublic(actor, "workflow", true,
            "§f「" + workflow.name + "」§e定时已启动：§f" + FakeWorkflow.formatDurationSeconds(workflow.delayedStartSeconds) + " 后执行【" + workflow.getStartupButtonLabel() + "】");
         return;
      }

      boolean isShutdown = "shutdown".equalsIgnoreCase(phase);
      List<WorkflowStep> steps = workflow.stepsForPhase(isShutdown ? "shutdown" : "startup");
      String phaseBtnName = isShutdown ? workflow.getShutdownButtonLabel() : workflow.getStartupButtonLabel();
      if (steps.isEmpty()) {
         FpmServerManager.sendFeedbackPublic(actor, "error", false,
            "工作流「" + workflow.name + "」的【" + phaseBtnName + "】流程为空，请先添加步骤");
         return;
      }

      run.state = isShutdown ? "STOPPING" : "STARTING";
      run.activePhase = isShutdown ? "shutdown" : "startup";
      run.stepIndex = 0;
      run.statusText = phaseBtnName + " [1/" + steps.size() + "]";
      ACTIVE_RUNS.put(workflow.id, run);
      dirtySinceLastBroadcast = true;

      String modeTag = scheduledMode ? "（定时）" : "";
      state.recordAudit(actor.getUUID().toString(), actor.getGameProfile().getName(),
         isShutdown ? "workflow.shutdown" : "workflow.startup", workflow.name,
         "执行【" + phaseBtnName + "】流程" + modeTag);
      FpmServerManager.sendFeedbackPublic(actor, "workflow", true,
         "§f「" + workflow.name + "」§a开始执行【" + phaseBtnName + "】" + modeTag + " §7（共 " + steps.size() + " 步）");
   }

   public static boolean abort(MinecraftServer server, FpmServerState state, ServerPlayer actor, String workflowId) {
      ActiveRun removed = ACTIVE_RUNS.remove(workflowId);
      if (removed == null) {
         return false;
      }
      dirtySinceLastBroadcast = true;
      if (state != null && actor != null) {
         state.recordAudit(actor.getUUID().toString(), actor.getGameProfile().getName(), "workflow.abort", removed.workflow.name, "手动中止工作流");
      }
      if (actor != null) {
         FpmServerManager.sendFeedbackPublic(actor, "workflow", true, "§f「" + removed.workflow.name + "」§c已手动中止执行");
      }
      return true;
   }

   public static void tick(MinecraftServer server, FpmServerState state) {
      if (server == null || state == null || ACTIVE_RUNS.isEmpty()) {
         return;
      }
      Iterator<Map.Entry<String, ActiveRun>> it = ACTIVE_RUNS.entrySet().iterator();
      while (it.hasNext()) {
         ActiveRun run = it.next().getValue();
         boolean keep = tickRun(server, state, run);
         if (!keep) {
            it.remove();
            dirtySinceLastBroadcast = true;
         }
      }
   }

   private static boolean tickRun(MinecraftServer server, FpmServerState state, ActiveRun run) {
      if ("DELAYED_START".equals(run.state)) {
         if (--run.scheduleTicks <= 0) {
            List<WorkflowStep> steps = run.workflow.stepsForPhase("startup");
            if (steps.isEmpty()) {
               notifyActor(server, run, "error", false, "工作区「" + run.workflow.name + "」开机流程为空，定时任务已结束");
               return false;
            }
            run.state = "STARTING";
            run.activePhase = "startup";
            run.stepIndex = 0;
            run.stepWaitTicks = 0;
            run.statusText = "开机中 [1/" + steps.size() + "]";
            dirtySinceLastBroadcast = true;
            notifyActor(server, run, "workflow", true, "§f「" + run.workflow.name + "」§a延时到期，开始执行【" + run.workflow.getStartupButtonLabel() + "】§7（共 " + steps.size() + " 步）");
         } else {
            int sec = (run.scheduleTicks + 19) / 20;
            run.statusText = "延时开机倒计时 " + FakeWorkflow.formatDurationSeconds(sec);
         }
         return true;
      }

      if ("RUNNING".equals(run.state)) {
         if (--run.scheduleTicks <= 0) {
            List<WorkflowStep> down = run.workflow.stepsForPhase("shutdown");
            if (down.isEmpty()) {
               notifyActor(server, run, "workflow", true, "§f「" + run.workflow.name + "」§a定时运行已结束（未配置【" + run.workflow.getShutdownButtonLabel() + "】步骤）");
               return false;
            }
            run.state = "STOPPING";
            run.activePhase = "shutdown";
            run.stepIndex = 0;
            run.stepWaitTicks = 0;
            run.statusText = "关机中 [1/" + down.size() + "]";
            dirtySinceLastBroadcast = true;
            notifyActor(server, run, "workflow", true, "§f「" + run.workflow.name + "」§e运行定时到期，自动开始【" + run.workflow.getShutdownButtonLabel() + "】§7（共 " + down.size() + " 步）");
         } else {
            int sec = (run.scheduleTicks + 19) / 20;
            run.statusText = "运行中 · 距自动关机 " + FakeWorkflow.formatDurationSeconds(sec);
         }
         return true;
      }

      if ("COOLDOWN".equals(run.state)) {
         if (--run.scheduleTicks <= 0) {
            List<WorkflowStep> up = run.workflow.stepsForPhase("startup");
            if (up.isEmpty()) {
               return false;
            }
            run.state = "STARTING";
            run.activePhase = "startup";
            run.stepIndex = 0;
            run.stepWaitTicks = 0;
            run.statusText = "开机中 [1/" + up.size() + "]";
            dirtySinceLastBroadcast = true;
            notifyActor(server, run, "workflow", true, "§f「" + run.workflow.name + "」§a冷却结束，开始新一轮【" + run.workflow.getStartupButtonLabel() + "】§7（共 " + up.size() + " 步）");
         } else {
            int sec = (run.scheduleTicks + 19) / 20;
            run.statusText = "循环间隔 · 距下次开机 " + FakeWorkflow.formatDurationSeconds(sec);
         }
         return true;
      }

      // Active phase step execution: STARTING or STOPPING
      List<WorkflowStep> steps = run.workflow.stepsForPhase(run.activePhase);
      String phaseLabel = "shutdown".equals(run.activePhase) ? "关机中" : "开机中";

      // Sub-state A: waiting for summoned fake player to finish appearing in server player list
      if (run.waitingForSpawn) {
         ServerPlayer spawned = FpmServerManager.findOnlineFakePlayerByNamePublic(server, run.waitingSpawnFakeId);
         if (spawned != null) {
            run.waitingForSpawn = false;
            if (run.waitingSpawnClearActions) {
               clearAllActionsForFake(server, run, spawned.getGameProfile().getName());
               run.postSpawnClearTicks = 2; // Clear once more next tick to override GCA reloadAction
            }
            run.stepWaitTicks = 3; // Allow entity & chunk to settle before next step (e.g., lever pull)
            dirtySinceLastBroadcast = true;
         } else if (--run.waitingSpawnTimeout <= 0) {
            run.waitingForSpawn = false;
            run.lastError = "等待假人 " + run.waitingSpawnFakeId + " 上线超时";
            notifyActor(server, run, "error", false, "工作区「" + run.workflow.name + "」" + run.lastError);
            return false;
         }
         return true;
      }

      // Follow-up clear pass right after spawn to guarantee zero retained Carpet/GCA/Org actions
      if (run.postSpawnClearTicks > 0) {
         run.postSpawnClearTicks--;
         if (run.postSpawnClearTicks == 1 && !run.waitingSpawnFakeId.isBlank()) {
            clearAllActionsForFake(server, run, run.waitingSpawnFakeId);
         }
      }

      // Sub-state B: counting down step delay or inter-step settlement ticks
      if (run.stepWaitTicks > 0) {
         run.stepWaitTicks--;
         if (run.stepIndex < steps.size()) {
            WorkflowStep cur = steps.get(run.stepIndex);
            if ("wait".equals(cur.type)) {
               double remSec = run.stepWaitTicks / 20.0;
               run.statusText = String.format("%s [%d/%d] 等待 %.1f 秒", phaseLabel, run.stepIndex + 1, steps.size(), remSec);
            }
         }
         if (run.stepWaitTicks == 0) {
            run.stepIndex++;
            dirtySinceLastBroadcast = true;
         }
         return true;
      }

      // Check phase completion
      if (run.stepIndex >= steps.size()) {
         return onPhaseFinished(server, run);
      }

      // Execute current step
      WorkflowStep step = steps.get(run.stepIndex);
      run.statusText = phaseLabel + " [" + (run.stepIndex + 1) + "/" + steps.size() + "] " + step.getAutoTitle(resolveDisplay(state, step.targetFakeId));
      dirtySinceLastBroadcast = true;

      boolean stepOk = executeStep(server, state, run, step);
      if (!stepOk) {
         return false;
      }

      // If step did not arm a wait or spawn-wait, advance immediately next tick
      if (!run.waitingForSpawn && run.stepWaitTicks <= 0) {
         run.stepIndex++;
      }
      return true;
   }

   private static boolean onPhaseFinished(MinecraftServer server, ActiveRun run) {
      String upName = run.workflow.getStartupButtonLabel();
      String dnName = run.workflow.getShutdownButtonLabel();
      if ("startup".equals(run.activePhase)) {
         if (run.scheduledMode && run.workflow.autoShutdownEnabled && run.workflow.runDurationSeconds > 0) {
            run.state = "RUNNING";
            run.activePhase = "";
            run.scheduleTicks = run.workflow.runDurationSeconds * 20;
            run.statusText = "运行中 · 距自动" + dnName + " " + FakeWorkflow.formatDurationSeconds(run.workflow.runDurationSeconds);
            dirtySinceLastBroadcast = true;
            notifyActor(server, run, "workflow", true,
               "§f「" + run.workflow.name + "」§a【" + upName + "】完成！§7将在 " + FakeWorkflow.formatDurationSeconds(run.workflow.runDurationSeconds) + " 后自动【" + dnName + "】");
            return true;
         }
         notifyActor(server, run, "workflow", true, "§f「" + run.workflow.name + "」§a【" + upName + "】已全部完成！");
         return false;
      } else {
         if (run.scheduledMode && run.workflow.repeatCycleEnabled && run.workflow.cooldownSeconds > 0) {
            run.state = "COOLDOWN";
            run.activePhase = "";
            run.scheduleTicks = run.workflow.cooldownSeconds * 20;
            run.statusText = "循环冷却 · 距下次" + upName + " " + FakeWorkflow.formatDurationSeconds(run.workflow.cooldownSeconds);
            dirtySinceLastBroadcast = true;
            notifyActor(server, run, "workflow", true,
               "§f「" + run.workflow.name + "」§a【" + dnName + "】完成！§7将在 " + FakeWorkflow.formatDurationSeconds(run.workflow.cooldownSeconds) + " 后开始下一轮");
            return true;
         }
         notifyActor(server, run, "workflow", true, "§f「" + run.workflow.name + "」§a【" + dnName + "】已全部完成！");
         return false;
      }
   }

   private static boolean executeStep(MinecraftServer server, FpmServerState state, ActiveRun run, WorkflowStep step) {
      String type = step.type != null ? step.type : "";
      List<WorkflowStep> phaseSteps = run.workflow.stepsForPhase(run.activePhase);
      int totalSteps = Math.max(1, phaseSteps.size());
      String stepPrefix = "§f「" + run.workflow.name + "」§7[" + (run.stepIndex + 1) + "/" + totalSteps + "] ";
      switch (type) {
         case "wait" -> {
            run.stepWaitTicks = Math.max(1, step.delayTicks);
            notifyActor(server, run, "workflow", true, stepPrefix + "§7等待 " + WorkflowStep.formatDelay(step.delayTicks) + "...");
            return true;
         }
         case "redstone_check" -> {
            ServerPlayer online = (step.targetFakeId != null && !step.targetFakeId.isBlank())
               ? FpmServerManager.findOnlineFakePlayerByNamePublic(server, step.targetFakeId.trim())
               : null;
            RedstoneStateDetector.GuardDecision decision = RedstoneStateDetector.evaluateGuard(server, state, run.workflowId, step, online);
            if (decision.probe() != null) {
               FpmServerManager.broadcastRedstoneProbePublic(decision.probe());
            }
            if (decision.shouldSkip()) {
               if ("stop_phase".equalsIgnoreCase(step.redstoneMatchAction)) {
                  notifyActor(server, run, "workflow", true, stepPrefix + "§e红石判断：§f" + decision.message() + " §e→ 直接结束当前流程");
                  run.stepIndex = phaseSteps.size();
               } else {
                  notifyActor(server, run, "workflow", true, stepPrefix + "§e红石判断：§f" + decision.message() + " §e→ 跳过下一步");
                  run.stepIndex += 1; // tickRun advances by +1 more, cleanly skipping the immediately following step
               }
               return true;
            }
            notifyActor(server, run, "workflow", true, stepPrefix + "§7红石判断：" + decision.message() + " → 继续下一步");
            run.stepWaitTicks = 1;
            return true;
         }
         case "summon" -> {
            String targetId = step.targetFakeId == null ? "" : step.targetFakeId.trim();
            if (targetId.isEmpty()) {
               run.lastError = "步骤 " + (run.stepIndex + 1) + " 未指定要上线的假人";
               notifyActor(server, run, "error", false, "工作流「" + run.workflow.name + "」" + run.lastError);
               return false;
            }
            FakePlayerProfile prof = state.findProfileById(targetId);
            if (prof == null) {
               run.lastError = "步骤 " + (run.stepIndex + 1) + " 未找到已保存假人档案: " + targetId;
               notifyActor(server, run, "error", false, "工作流「" + run.workflow.name + "」" + run.lastError);
               return false;
            }
            if ("creative".equalsIgnoreCase(prof.gameMode) && !run.creativeAllowed) {
               run.lastError = "权限不足，无法派遣创造模式假人: " + prof.id;
               notifyActor(server, run, "error", false, "工作流「" + run.workflow.name + "」" + run.lastError);
               return false;
            }
            boolean clearActions = step.effectiveClearActions(run.workflow.clearActionsOnSummon);
            ServerPlayer online = FpmServerManager.findOnlineFakePlayerByNamePublic(server, prof.id);
            ServerPlayer actor = server.getPlayerList().getPlayer(run.actorUuid);
            if (online != null) {
               if (clearActions) {
                  clearAllActionsForFake(server, run, prof.id);
               }
               FpmServerManager.syncOnlineFakeFromWorkflow(server, actor, online, prof, !clearActions);
               notifyActor(server, run, "workflow", true, stepPrefix + "§a" + prof.getDisplayResolved() + " §7已在场，已同步站位");
               run.stepWaitTicks = 2;
               return true;
            }
            // Summon profile offline -> wait for entity to appear & optionally wipe any retained actions
            FpmServerManager.summonProfileFromWorkflow(server, actor, run.actorUuid, prof, clearActions);
            notifyActor(server, run, "workflow", true, stepPrefix + "§a正在上线假人 §f" + prof.getDisplayResolved());
            run.waitingForSpawn = true;
            run.waitingSpawnFakeId = prof.id;
            run.waitingSpawnClearActions = clearActions;
            run.waitingSpawnTimeout = 60;
            return true;
         }
         case "recall" -> {
            String targetId = step.targetFakeId == null ? "" : step.targetFakeId.trim();
            if (targetId.isEmpty()) {
               return true;
            }
            String disp = resolveDisplay(state, targetId);
            ServerPlayer online = FpmServerManager.findOnlineFakePlayerByNamePublic(server, targetId);
            if (online != null) {
               executeCommand(server, run, "player " + targetId + " kill");
               ServerPlayer actor = server.getPlayerList().getPlayer(run.actorUuid);
               if (actor != null) {
                  FakePlayerHubApi.fireRecalled(server, actor, targetId);
               }
               FpmServerManager.triggerFastSyncBurst();
               notifyActor(server, run, "workflow", true, stepPrefix + "§c正在下线假人 §f" + disp);
               run.stepWaitTicks = 2;
            } else {
               notifyActor(server, run, "workflow", true, stepPrefix + "§7" + disp + " 当前已离线，跳过下线");
            }
            return true;
         }
         case "stop" -> {
            String targetId = step.targetFakeId == null ? "" : step.targetFakeId.trim();
            if (targetId.isEmpty()) {
               return true;
            }
            String disp = resolveDisplay(state, targetId);
            ServerPlayer online = FpmServerManager.findOnlineFakePlayerByNamePublic(server, targetId);
            if (online != null) {
               clearAllActionsForFake(server, run, targetId);
               notifyActor(server, run, "workflow", true, stepPrefix + "§e停止动作 §f" + disp);
               run.stepWaitTicks = 2;
            } else {
               notifyActor(server, run, "workflow", true, stepPrefix + "§7" + disp + " 未在场，跳过停止动作");
            }
            return true;
         }
         case "action" -> {
            String targetId = step.targetFakeId == null ? "" : step.targetFakeId.trim();
            if (targetId.isEmpty()) {
               run.lastError = "步骤 " + (run.stepIndex + 1) + " 未指定目标假人";
               notifyActor(server, run, "error", false, "工作流「" + run.workflow.name + "」" + run.lastError);
               return false;
            }
            ServerPlayer online = FpmServerManager.findOnlineFakePlayerByNamePublic(server, targetId);
            if (online == null) {
               run.lastError = "步骤 " + (run.stepIndex + 1) + " 失败：假人 " + resolveDisplay(state, targetId) + " 当前未在场（请先上线该假人）";
               notifyActor(server, run, "error", false, "工作流「" + run.workflow.name + "」" + run.lastError);
               return false;
            }
            if (run.workflow.redstoneCheckEnabled && step.redstoneGuardEnabled && step.supportsRedstoneGuard()) {
               RedstoneStateDetector.GuardDecision decision = RedstoneStateDetector.evaluateGuard(server, state, run.workflowId, step, online);
               if (decision.probe() != null) {
                  FpmServerManager.broadcastRedstoneProbePublic(decision.probe());
               }
               if (decision.shouldSkip()) {
                  notifyActor(server, run, "workflow", true, stepPrefix + "§e红石判断：§f" + decision.message() + " §e→ 跳过本动作");
                  run.stepWaitTicks = 1;
                  return true;
               }
               if (decision.probe() != null && decision.probe().isNoteBlock()) {
                  notifyActor(server, run, "workflow", true, stepPrefix + "§7" + decision.message());
               }
            }
            QuickActionEntry qa = new QuickActionEntry(
               step.actionCmd != null ? step.actionCmd : "use",
               "",
               "#FFFFFF",
               step.actionMode != null ? step.actionMode : "once",
               Math.max(1, step.actionTicks),
               0
            );
            ServerPlayer actor = server.getPlayerList().getPlayer(run.actorUuid);
            String cmd = actor != null
               ? qa.buildCommand(targetId, actor.getGameProfile().getName(), actor.getX(), actor.getEyeY(), actor.getZ())
               : qa.buildCommand(targetId, run.actorName);
            if (!cmd.isBlank()) {
               executeCommand(server, run, cmd);
               FpmServerManager.setFakeActiveActionPublic(online.getUUID(), "stop".equals(qa.cmd) ? "待机" : qa.getChineseLabel());
               notifyActor(server, run, "workflow", true, stepPrefix + "§b" + resolveDisplay(state, targetId) + " §f执行：" + qa.getChineseLabel());
            }
            // Wait 3 ticks so Carpet's EntityPlayerActionPack ticks & executes one-shot clicks (like levers) before a following kill!
            run.stepWaitTicks = 3;
            return true;
         }
         case "work" -> {
            String targetId = step.targetFakeId == null ? "" : step.targetFakeId.trim();
            if (targetId.isEmpty()) {
               run.lastError = "步骤 " + (run.stepIndex + 1) + " 未指定目标假人";
               notifyActor(server, run, "error", false, "工作流「" + run.workflow.name + "」" + run.lastError);
               return false;
            }
            ServerPlayer online = FpmServerManager.findOnlineFakePlayerByNamePublic(server, targetId);
            if (online == null) {
               run.lastError = "步骤 " + (run.stepIndex + 1) + " 失败：假人 " + resolveDisplay(state, targetId) + " 当前未在场";
               notifyActor(server, run, "error", false, "工作流「" + run.workflow.name + "」" + run.lastError);
               return false;
            }
            WorkflowStep.WorkCommandPreset wp = WorkflowStep.findWorkPreset(step.workPreset);
            String cmd = wp != null ? wp.buildCommand(targetId, step.workArg) : (step.customCommand != null ? step.customCommand : "");
            if (cmd.startsWith("/")) {
               cmd = cmd.substring(1);
            }
            if (!cmd.isBlank()) {
               executeCommand(server, run, cmd);
               String actName = wp != null ? wp.chineseName() : "地毯工作";
               FpmServerManager.setFakeActiveActionPublic(online.getUUID(), "org_stop".equals(step.workPreset) ? "待机" : actName);
               notifyActor(server, run, "workflow", true, stepPrefix + "§b" + resolveDisplay(state, targetId) + " §f执行：" + actName);
            }
            run.stepWaitTicks = 2;
            return true;
         }
         case "custom" -> {
            String raw = step.customCommand == null ? "" : step.customCommand.trim();
            if (raw.isEmpty()) {
               return true;
            }
            String target = step.targetFakeId == null ? "" : step.targetFakeId.trim();
            String built = raw
               .replace("{name}", target)
               .replace("<name>", target)
               .replace("{executor}", run.actorName != null ? run.actorName : "@s");
            if (built.startsWith("/")) {
               built = built.substring(1);
            }
            executeCommand(server, run, built);
            notifyActor(server, run, "workflow", true, stepPrefix + "§f执行指令：§7/" + built);
            run.stepWaitTicks = 2;
            return true;
         }
         default -> {
            return true;
         }
      }
   }

   private static void clearAllActionsForFake(MinecraftServer server, ActiveRun run, String fakeId) {
      executeCommand(server, run, "player " + fakeId + " stop");
      if (ModCompat.isOrgLoaded()) {
         executeCommand(server, run, "playerAction " + fakeId + " stop");
      }
      ServerPlayer target = FpmServerManager.findOnlineFakePlayerByNamePublic(server, fakeId);
      if (target != null) {
         FpmServerManager.setFakeActiveActionPublic(target.getUUID(), "待机");
      }
   }

   private static void executeCommand(MinecraftServer server, ActiveRun run, String rawCommand) {
      if (rawCommand == null || rawCommand.isBlank()) {
         return;
      }
      String cmd = rawCommand.startsWith("/") ? rawCommand.substring(1) : rawCommand;
      ServerPlayer actor = server.getPlayerList().getPlayer(run.actorUuid);
      if (actor != null) {
         CarpetBridge.executeCommandAs(server, actor, cmd);
         return;
      }
      try {
         CommandSourceStack source = server.createCommandSourceStack();
         server.getCommands().performPrefixedCommand(source, cmd);
      } catch (Exception e) {
         FakePlayerManagerMod.LOGGER.warn("Workflow server fallback command '{}' failed: {}", cmd, e.getMessage());
      }
   }

   private static void notifyActor(MinecraftServer server, ActiveRun run, String category, boolean success, String msg) {
      ServerPlayer actor = server.getPlayerList().getPlayer(run.actorUuid);
      if (actor != null) {
         FpmServerManager.sendFeedbackPublic(actor, category, success, msg);
      }
   }

   private static String resolveDisplay(FpmServerState state, String fakeId) {
      if (fakeId == null || fakeId.isBlank()) {
         return "";
      }
      FakePlayerProfile p = state.findProfileById(fakeId);
      return p != null ? p.getDisplayResolved() : fakeId;
   }
}
