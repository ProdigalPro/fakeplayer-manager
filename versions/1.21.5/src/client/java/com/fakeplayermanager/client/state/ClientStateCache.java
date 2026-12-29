package com.fakeplayermanager.client.state;

import com.fakeplayermanager.FakePlayerManagerMod;
import com.fakeplayermanager.ModCompat;
import com.fakeplayermanager.client.config.ClientConfig;
import com.fakeplayermanager.client.config.SilencedMessageLog;
import com.fakeplayermanager.model.AuditEntry;
import com.fakeplayermanager.model.CarpetRuleStatus;
import com.fakeplayermanager.model.FakePlayerProfile;
import com.fakeplayermanager.model.FakeWorkflow;
import com.fakeplayermanager.model.FpmGson;
import com.fakeplayermanager.model.FpmSyncSnapshot;
import com.fakeplayermanager.model.NameMappingEntry;
import com.fakeplayermanager.model.OnlineFakePlayerInfo;
import com.fakeplayermanager.model.QuickActionEntry;
import com.fakeplayermanager.model.RedstoneProbeInfo;
import com.fakeplayermanager.model.ServerSettingsData;
import com.fakeplayermanager.model.WorkflowRuntimeStatus;
import com.fakeplayermanager.network.FpmPayloads;
import com.google.gson.reflect.TypeToken;
import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;

public final class ClientStateCache {
   private static boolean serverComponentPresent = false;
   private static FpmSyncSnapshot liveSnapshot = new FpmSyncSnapshot();
   private static final Map<UUID, String> lastKnownPosCache = new HashMap<>();
   private static final Map<String, Boolean> localCarpetRuleFallbackState = new HashMap<>();
   private static final Map<String, Long> recentFakeTokens = new HashMap<>();
   private static String lastBannerMessage = "";
   private static boolean lastBannerError = false;
   private static long lastBannerUntilMs = 0L;
   private static UUID pendingVerifyUuid = null;
   private static long pendingVerifyDeadlineMs = 0L;
   private static String lastVerifyStatus = "";

   private ClientStateCache() {
   }

   public static void resetOnDisconnect() {
      serverComponentPresent = false;
      liveSnapshot = new FpmSyncSnapshot();
      localCarpetRuleFallbackState.clear();
      recentFakeTokens.clear();
      pendingVerifyUuid = null;
      lastVerifyStatus = "";
   }

   public static void rememberRecentFakeToken(String token) {
      if (token == null || token.isBlank()) {
         return;
      }
      recentFakeTokens.put(token.trim().toLowerCase(Locale.ROOT), System.currentTimeMillis() + 20_000L);
   }

   public static void onFullSync(String snapshotJson) {
      try {
         FpmSyncSnapshot snap = FpmGson.COMPACT.fromJson(snapshotJson, FpmSyncSnapshot.class);
         if (snap != null) {
            if (snap.quickActions != null) {
               for (QuickActionEntry qa : snap.quickActions) {
                  qa.label = qa.getChineseLabel();
               }
            }
            liveSnapshot = snap;
            serverComponentPresent = true;
            warmSkinCache(snap.online);
            ClientConfig cfg = ClientConfig.get();
            cfg.cachedSnapshot = snap;
            if (snap.quickActions != null && !snap.quickActions.isEmpty()) {
               cfg.localQuickActions = snap.quickActions;
            }
            ClientConfig.save();
         }
      } catch (Exception ignored) {
      }
   }

   public static void onDeltaOnline(String onlineJson, long revision) {
      try {
         Type t = new TypeToken<List<OnlineFakePlayerInfo>>() {}.getType();
         List<OnlineFakePlayerInfo> list = FpmGson.COMPACT.fromJson(onlineJson, t);
         if (list != null) {
            liveSnapshot.online = list;
            liveSnapshot.revision = revision;
            warmSkinCache(list);
            for (OnlineFakePlayerInfo o : list) {
               try {
                  lastKnownPosCache.put(UUID.fromString(o.uuid), FakePlayerProfile.formatDimensionName(o.dimension) + " " + o.formatCoords());
               } catch (Exception ignored) {
               }
            }
         }
      } catch (Exception ignored) {
      }
   }

   public static void onWorkflowStatuses(String statusesJson) {
      try {
         Type t = new TypeToken<List<WorkflowRuntimeStatus>>() {}.getType();
         List<WorkflowRuntimeStatus> list = FpmGson.COMPACT.fromJson(statusesJson, t);
         if (list != null) {
            liveSnapshot.workflowStatuses = list;
         }
      } catch (Exception ignored) {
      }
   }

   public static void onRedstoneProbes(String probesJson) {
      try {
         Type t = new TypeToken<List<RedstoneProbeInfo>>() {}.getType();
         List<RedstoneProbeInfo> incoming = FpmGson.COMPACT.fromJson(probesJson, t);
         if (incoming != null) {
            if (liveSnapshot.redstoneProbes == null) {
               liveSnapshot.redstoneProbes = new ArrayList<>();
            }
            for (RedstoneProbeInfo p : incoming) {
               if (p == null) {
                  continue;
               }
               boolean updated = false;
               for (int i = 0; i < liveSnapshot.redstoneProbes.size(); i++) {
                  RedstoneProbeInfo cur = liveSnapshot.redstoneProbes.get(i);
                  if (cur != null && p.workflowId.equals(cur.workflowId) && p.stepId.equals(cur.stepId)) {
                     liveSnapshot.redstoneProbes.set(i, p);
                     updated = true;
                     break;
                  }
               }
               if (!updated) {
                  liveSnapshot.redstoneProbes.add(p);
               }
            }
         }
      } catch (Exception ignored) {
      }
   }

   public static RedstoneProbeInfo getRedstoneProbe(String workflowId, String stepId) {
      if (workflowId == null || stepId == null || liveSnapshot.redstoneProbes == null) {
         return null;
      }
      for (RedstoneProbeInfo p : liveSnapshot.redstoneProbes) {
         if (p != null && workflowId.equals(p.workflowId) && stepId.equals(p.stepId)) {
            return p;
         }
      }
      return null;
   }

   public static void probeWorkflowRedstone(FakeWorkflow workflow) {
      if (workflow == null) {
         return;
      }
      if (!serverComponentPresent || !ClientPlayNetworking.canSend(FpmPayloads.FakePlayerActionC2SPayload.TYPE)) {
         setBanner("红石状态检测需要服务端安装假人综合管理中枢", true);
         return;
      }
      ClientPlayNetworking.send(new FpmPayloads.FakePlayerActionC2SPayload("workflow_probe_redstone", workflow.id, FpmGson.COMPACT.toJson(workflow)));
   }

   public static void highlightFakePlayers(List<String> fakeIds, boolean forceOff) {
      if (fakeIds == null || fakeIds.isEmpty()) {
         return;
      }
      String joined = String.join(",", fakeIds);
      if (serverComponentPresent && ClientPlayNetworking.canSend(FpmPayloads.FakePlayerActionC2SPayload.TYPE)) {
         ClientPlayNetworking.send(new FpmPayloads.FakePlayerActionC2SPayload("highlight_fake", joined, forceOff ? "off" : "on"));
      } else {
         setBanner("高亮追踪需要服务端组件支持", true);
      }
   }

   private static void warmSkinCache(List<OnlineFakePlayerInfo> onlineList) {
      if (onlineList == null) {
         return;
      }
      for (OnlineFakePlayerInfo info : onlineList) {
         UUID u = null;
         if (info.uuid != null && !info.uuid.isBlank()) {
            try {
               u = UUID.fromString(info.uuid);
            } catch (Exception ignored) {
            }
         }
         FakeSkinCache.resolveSkin(u, info.id);
      }
   }

   public static void onFeedback(String category, boolean success, String message) {
      String cleanBanner = net.minecraft.ChatFormatting.stripFormatting(message);
      setBanner(cleanBanner != null ? cleanBanner : message, !success);
      if (SilencedMessageLog.shouldAllowFeedback(category, success, message)) {
         Minecraft mc = Minecraft.getInstance();
         if (mc.player != null) {
            String prefix;
            if (!success) {
               prefix = "§c[假人综合管理中枢] §r";
            } else if ("workflow".equals(category)) {
               prefix = "§b[工作流进度] §r";
            } else {
               prefix = "§f[假人综合管理中枢] §r";
            }
            mc.getChatListener().handleSystemMessage(Component.literal(prefix + message), false);
         }
      }
   }

   public static void setBanner(String message, boolean error) {
      lastBannerMessage = message == null ? "" : message;
      lastBannerError = error;
      lastBannerUntilMs = System.currentTimeMillis() + 5000L;
   }

   public static String getActiveBannerMessage() {
      return System.currentTimeMillis() < lastBannerUntilMs ? lastBannerMessage : "";
   }

   public static boolean isActiveBannerError() {
      return lastBannerError;
   }

   public static void beginInventoryVerification(UUID targetUuid) {
      pendingVerifyUuid = targetUuid;
      pendingVerifyDeadlineMs = System.currentTimeMillis() + 250L;
      lastVerifyStatus = "正在校验...";
      if (serverComponentPresent && ClientPlayNetworking.canSend(FpmPayloads.VerifyInventoryC2SPayload.TYPE)) {
         ClientPlayNetworking.send(new FpmPayloads.VerifyInventoryC2SPayload(targetUuid));
      } else {
         Minecraft mc = Minecraft.getInstance();
         ClientPacketListener conn = mc.getConnection();
         PlayerInfo info = conn != null ? conn.getPlayerInfo(targetUuid) : null;
         pendingVerifyUuid = null;
         lastVerifyStatus = info != null ? "校验通过" : "假人未在场";
      }
   }

   public static void onVerifyInventoryResult(FpmPayloads.VerifyInventoryResultS2CPayload payload) {
      if (pendingVerifyUuid != null && pendingVerifyUuid.equals(payload.targetUuid())) {
         pendingVerifyUuid = null;
      }
      if (payload.valid()) {
         lastVerifyStatus = "已锁定 · " + FakePlayerProfile.formatDimensionName(payload.dimension());
      } else {
         lastVerifyStatus = "校验失败: " + payload.reason();
         setBanner("假人背包校验失败: " + payload.reason(), true);
         Minecraft mc = Minecraft.getInstance();
         if (mc.player != null) {
            mc.player.closeContainer();
         }
      }
   }

   public static void tickVerification() {
      if (pendingVerifyUuid != null && System.currentTimeMillis() > pendingVerifyDeadlineMs) {
         pendingVerifyUuid = null;
         lastVerifyStatus = "UUID 已锁定";
      }
   }

   public static String getLastVerifyStatus() {
      return lastVerifyStatus;
   }

   public static boolean isServerComponentPresent() {
      return serverComponentPresent;
   }

   public static boolean isCarpetPresent() {
      return serverComponentPresent ? liveSnapshot.carpetInstalled : ModCompat.isCarpetLoaded();
   }

   public static Map<String, Boolean> getDetectedMods() {
      return serverComponentPresent && liveSnapshot.detectedMods != null && !liveSnapshot.detectedMods.isEmpty()
         ? liveSnapshot.detectedMods
         : ModCompat.collectDetectedMods();
   }

   public static FpmSyncSnapshot effectiveSnapshot() {
      if (serverComponentPresent) {
         return liveSnapshot;
      }
      FpmSyncSnapshot cached = ClientConfig.get().cachedSnapshot;
      return cached != null ? cached : liveSnapshot;
   }

   public static int getNextNumericId() {
      return Math.max(1, effectiveSnapshot().nextNumericId);
   }

   public static ServerSettingsData getServerSettings() {
      ServerSettingsData s = effectiveSnapshot().settings;
      return s != null ? s : new ServerSettingsData();
   }

   public static int getViewerPermissionLevel() {
      if (serverComponentPresent) {
         return liveSnapshot.viewerPermissionLevel;
      }
      Minecraft mc = Minecraft.getInstance();
      if (mc != null && (mc.hasSingleplayerServer() || (mc.player != null && mc.player.isCreative()))) {
         return 4;
      }
      return 2;
   }

   /**
    * True whenever the player is permitted to operate Carpet fake players (OP, Creative/Cheats, or Carpet commandPlayer=true).
    */
   public static boolean canOperateFakePlayers() {
      if (!isCarpetPresent()) {
         return false;
      }
      if (serverComponentPresent) {
         return liveSnapshot.canUsePlayerCommand || liveSnapshot.viewerPermissionLevel >= 2;
      }
      return true;
   }

   public static boolean canModifyCarpetRules() {
      if (!isCarpetPresent()) {
         return false;
      }
      if (serverComponentPresent) {
         return liveSnapshot.canModifyCarpetRules || liveSnapshot.viewerPermissionLevel >= 2;
      }
      return getViewerPermissionLevel() >= 2;
   }

   public static List<CarpetRuleStatus> getSyncedCarpetRules() {
      if (serverComponentPresent && liveSnapshot.carpetRules != null) {
         return liveSnapshot.carpetRules;
      }
      if (isCarpetPresent()) {
         List<CarpetRuleStatus> local = com.fakeplayermanager.server.CarpetRuleBridge.collectStatuses();
         for (CarpetRuleStatus st : local) {
            if (localCarpetRuleFallbackState.containsKey(st.ruleName)) {
               st.enabled = Boolean.TRUE.equals(localCarpetRuleFallbackState.get(st.ruleName));
               st.currentValue = st.enabled ? st.getResolvedEnableValue() : st.getResolvedDisableValue();
            }
         }
         return local;
      }
      return List.of();
   }

   public static void setCarpetRule(CarpetRuleStatus rule, boolean enable, boolean setDefault) {
      if (rule == null || rule.ruleName == null || rule.ruleName.isBlank()) {
         return;
      }
      if (!rule.ruleAvailable) {
         setBanner("当前已安装地毯未注册该规则: " + rule.ruleName, true);
         return;
      }
      if (serverComponentPresent && ClientPlayNetworking.canSend(FpmPayloads.FakePlayerActionC2SPayload.TYPE)) {
         String json = "{\"enable\":" + enable + ",\"setDefault\":" + setDefault + "}";
         ClientPlayNetworking.send(new FpmPayloads.FakePlayerActionC2SPayload("carpet_rule_set", rule.ruleName, json));
      } else {
         Minecraft mc = Minecraft.getInstance();
         ClientPacketListener conn = mc.getConnection();
         if (conn == null) {
            return;
         }
         String prefix = (rule.commandPrefix != null && !rule.commandPrefix.isBlank()) ? rule.commandPrefix : "carpet";
         String val = enable ? rule.getResolvedEnableValue() : rule.getResolvedDisableValue();
         conn.sendCommand(prefix + " " + rule.ruleName + " " + val);
         if (setDefault) {
            conn.sendCommand(prefix + " setDefault " + rule.ruleName + " " + val);
         }
         localCarpetRuleFallbackState.put(rule.ruleName, enable);
         setBanner((enable ? "已发送开启指令: /" : "已发送关闭指令: /") + prefix + " " + rule.ruleName + " " + val, false);
      }
   }

   public static void enableCarpetRulesByScope(String scope, boolean setDefault) {
      String safeScope = (scope == null || scope.isBlank()) ? "recommended" : scope.toLowerCase(Locale.ROOT);
      if (serverComponentPresent && ClientPlayNetworking.canSend(FpmPayloads.FakePlayerActionC2SPayload.TYPE)) {
         String json = "{\"setDefault\":" + setDefault + "}";
         ClientPlayNetworking.send(new FpmPayloads.FakePlayerActionC2SPayload("carpet_rule_enable_all", safeScope, json));
      } else {
         Minecraft mc = Minecraft.getInstance();
         ClientPacketListener conn = mc.getConnection();
         if (conn == null) {
            return;
         }
         int sent = 0;
         for (CarpetRuleStatus st : getSyncedCarpetRules()) {
            boolean match = switch (safeScope) {
               case "core" -> "core".equals(st.category);
               case "workflow", "work" -> "workflow".equals(st.category) || "work".equals(st.category);
               case "protect" -> "protect".equals(st.category);
               case "perf" -> "perf".equals(st.category);
               case "recommended" -> "core".equals(st.category) || "protect".equals(st.category) || "perf".equals(st.category);
               default -> true;
            };
            if (!match || !st.ruleAvailable) {
               continue;
            }
            String prefix = (st.commandPrefix != null && !st.commandPrefix.isBlank()) ? st.commandPrefix : "carpet";
            conn.sendCommand(prefix + " " + st.ruleName + " " + st.getResolvedEnableValue());
            if (setDefault) {
               conn.sendCommand(prefix + " setDefault " + st.ruleName + " " + st.getResolvedEnableValue());
            }
            localCarpetRuleFallbackState.put(st.ruleName, true);
            sent++;
         }
         setBanner(sent > 0 ? "已批量发送 " + sent + " 条已安装地毯指令" : "没有可开启的已安装地毯指令", sent == 0);
      }
   }

   public static List<FakeWorkflow> getServerWorkflows() {
      if (serverComponentPresent && liveSnapshot.workflows != null) {
         return liveSnapshot.workflows;
      }
      return List.of();
   }

   public static List<FakeWorkflow> getLocalWorkflows() {
      List<FakeWorkflow> local = ClientConfig.get().localWorkflows;
      return local != null ? local : List.of();
   }

   public static List<FakeWorkflow> getWorkflows() {
      List<FakeWorkflow> srv = getServerWorkflows();
      if (!srv.isEmpty()) {
         return srv;
      }
      return getLocalWorkflows();
   }

   public static FakeWorkflow findWorkflowById(String id) {
      if (id == null || id.isBlank()) {
         return null;
      }
      for (FakeWorkflow w : getServerWorkflows()) {
         if (w != null && id.equals(w.id)) {
            return w;
         }
      }
      for (FakeWorkflow w : getLocalWorkflows()) {
         if (w != null && id.equals(w.id)) {
            return w;
         }
      }
      return null;
   }

   public static boolean hasServerWorkflow(String id) {
      if (id == null || id.isBlank()) {
         return false;
      }
      for (FakeWorkflow w : getServerWorkflows()) {
         if (w != null && id.equals(w.id)) {
            return true;
         }
      }
      return false;
   }

   public static WorkflowRuntimeStatus getWorkflowStatus(String workflowId) {
      if (workflowId == null || workflowId.isBlank() || liveSnapshot.workflowStatuses == null) {
         return null;
      }
      for (WorkflowRuntimeStatus st : liveSnapshot.workflowStatuses) {
         if (st != null && workflowId.equals(st.workflowId)) {
            return st;
         }
      }
      return null;
   }

   public static int getActiveWorkflowCount() {
      if (liveSnapshot.workflowStatuses == null) {
         return 0;
      }
      int n = 0;
      for (WorkflowRuntimeStatus st : liveSnapshot.workflowStatuses) {
         if (st != null && st.isActive()) {
            n++;
         }
      }
      return n;
   }

   public static void saveLocalWorkflow(FakeWorkflow workflow) {
      if (workflow == null) {
         return;
      }
      FakeWorkflow copy = workflow.copy();
      ClientConfig cfg = ClientConfig.get();
      if (cfg.localWorkflows == null) {
         cfg.localWorkflows = new ArrayList<>();
      }
      boolean replaced = false;
      for (int i = 0; i < cfg.localWorkflows.size(); i++) {
         if (copy.id.equals(cfg.localWorkflows.get(i).id)) {
            cfg.localWorkflows.set(i, copy);
            replaced = true;
            break;
         }
      }
      if (!replaced) {
         cfg.localWorkflows.add(copy);
      }
      ClientConfig.save();
      setBanner("已保存本地工作流: " + copy.name, false);
   }

   public static void saveServerWorkflow(FakeWorkflow workflow) {
      if (workflow == null) {
         return;
      }
      if (!serverComponentPresent || !ClientPlayNetworking.canSend(FpmPayloads.FakePlayerActionC2SPayload.TYPE)) {
         setBanner("当前未连接服务端组件，无法保存到服务端", true);
         return;
      }
      FakeWorkflow copy = workflow.copy();
      List<FakeWorkflow> list = new ArrayList<>(liveSnapshot.workflows != null ? liveSnapshot.workflows : List.of());
      boolean replaced = false;
      for (int i = 0; i < list.size(); i++) {
         if (copy.id.equals(list.get(i).id)) {
            list.set(i, copy);
            replaced = true;
            break;
         }
      }
      if (!replaced) {
         list.add(copy);
      }
      liveSnapshot.workflows = list;
      ClientPlayNetworking.send(new FpmPayloads.FakePlayerActionC2SPayload("workflow_save", copy.id, FpmGson.COMPACT.toJson(copy)));
   }

   public static void uploadWorkflowToServer(FakeWorkflow localWorkflow) {
      if (localWorkflow == null) {
         return;
      }
      if (!serverComponentPresent || !ClientPlayNetworking.canSend(FpmPayloads.FakePlayerActionC2SPayload.TYPE)) {
         setBanner("上传失败：服务端未安装假人综合管理中枢", true);
         return;
      }
      saveServerWorkflow(localWorkflow);
      setBanner("已上传工作流「" + localWorkflow.name + "」到服务端", false);
   }

   public static void downloadWorkflowToLocal(FakeWorkflow serverWorkflow) {
      if (serverWorkflow == null) {
         return;
      }
      saveLocalWorkflow(serverWorkflow);
      setBanner("已将服务端工作流「" + serverWorkflow.name + "」保存到本地", false);
   }

   public static void saveWorkflow(FakeWorkflow workflow) {
      if (serverComponentPresent && ClientPlayNetworking.canSend(FpmPayloads.FakePlayerActionC2SPayload.TYPE)) {
         saveServerWorkflow(workflow);
      } else {
         saveLocalWorkflow(workflow);
      }
   }

   public static void reorderLocalWorkflows(List<String> orderedIds) {
      if (orderedIds == null || orderedIds.isEmpty()) {
         return;
      }
      ClientConfig cfg = ClientConfig.get();
      if (cfg.localWorkflows != null) {
         Map<String, FakeWorkflow> byId = new java.util.LinkedHashMap<>();
         for (FakeWorkflow w : cfg.localWorkflows) {
            if (w != null && w.id != null) {
               byId.put(w.id, w);
            }
         }
         List<FakeWorkflow> reordered = new ArrayList<>();
         for (String id : orderedIds) {
            FakeWorkflow w = byId.remove(id);
            if (w != null) {
               reordered.add(w);
            }
         }
         reordered.addAll(byId.values());
         cfg.localWorkflows = reordered;
         ClientConfig.save();
      }
   }

   public static void reorderServerWorkflows(List<String> orderedIds) {
      if (orderedIds == null || orderedIds.isEmpty()) {
         return;
      }
      if (serverComponentPresent && ClientPlayNetworking.canSend(FpmPayloads.FakePlayerActionC2SPayload.TYPE)) {
         if (liveSnapshot.workflows != null) {
            Map<String, FakeWorkflow> byId = new java.util.LinkedHashMap<>();
            for (FakeWorkflow w : liveSnapshot.workflows) {
               if (w != null && w.id != null) {
                  byId.put(w.id, w);
               }
            }
            List<FakeWorkflow> reordered = new ArrayList<>();
            for (String id : orderedIds) {
               FakeWorkflow w = byId.remove(id);
               if (w != null) {
                  reordered.add(w);
               }
            }
            reordered.addAll(byId.values());
            liveSnapshot.workflows = reordered;
         }
         ClientPlayNetworking.send(new FpmPayloads.FakePlayerActionC2SPayload("workflow_reorder", "", FpmGson.COMPACT.toJson(orderedIds)));
      }
   }

   public static void reorderWorkflows(List<String> orderedIds) {
      if (serverComponentPresent && ClientPlayNetworking.canSend(FpmPayloads.FakePlayerActionC2SPayload.TYPE)) {
         reorderServerWorkflows(orderedIds);
      } else {
         reorderLocalWorkflows(orderedIds);
      }
   }

   public static void setFakeCategory(String fakeId, String category) {
      if (fakeId == null || fakeId.isBlank()) {
         return;
      }
      String norm = FakePlayerProfile.normalizeCategory(category);
      if (serverComponentPresent && ClientPlayNetworking.canSend(FpmPayloads.FakePlayerActionC2SPayload.TYPE)) {
         // Optimistically reflect category change immediately while awaiting server broadcast
         if (liveSnapshot.profiles != null) {
            for (FakePlayerProfile p : liveSnapshot.profiles) {
               if (p != null && fakeId.equalsIgnoreCase(p.id)) {
                  p.category = norm;
               }
            }
         }
         if (liveSnapshot.online != null) {
            for (OnlineFakePlayerInfo o : liveSnapshot.online) {
               if (o != null && fakeId.equalsIgnoreCase(o.id)) {
                  o.category = norm;
               }
            }
         }
         ClientPlayNetworking.send(new FpmPayloads.FakePlayerActionC2SPayload("set_category", fakeId, norm));
      } else {
         setBanner("修改假人分类需要服务端组件支持", true);
      }
   }

   public static void deleteLocalWorkflow(String workflowId) {
      if (workflowId == null || workflowId.isBlank()) {
         return;
      }
      ClientConfig cfg = ClientConfig.get();
      if (cfg.localWorkflows != null) {
         cfg.localWorkflows.removeIf(w -> w != null && workflowId.equals(w.id));
         ClientConfig.save();
      }
      setBanner("已删除本地工作流", false);
   }

   public static void deleteServerWorkflow(String workflowId) {
      if (workflowId == null || workflowId.isBlank()) {
         return;
      }
      if (serverComponentPresent && ClientPlayNetworking.canSend(FpmPayloads.FakePlayerActionC2SPayload.TYPE)) {
         if (liveSnapshot.workflows != null) {
            liveSnapshot.workflows.removeIf(w -> w != null && workflowId.equals(w.id));
         }
         ClientPlayNetworking.send(new FpmPayloads.FakePlayerActionC2SPayload("workflow_delete", workflowId, ""));
      }
   }

   public static void deleteWorkflow(String workflowId) {
      if (serverComponentPresent && ClientPlayNetworking.canSend(FpmPayloads.FakePlayerActionC2SPayload.TYPE)) {
         deleteServerWorkflow(workflowId);
      } else {
         deleteLocalWorkflow(workflowId);
      }
   }

   public static boolean runWorkflowPhase(FakeWorkflow workflow, String phase, boolean scheduled) {
      return runWorkflowPhase(workflow, phase, scheduled, hasServerWorkflow(workflow != null ? workflow.id : ""));
   }

   public static boolean runWorkflowPhase(FakeWorkflow workflow, String phase, boolean scheduled, boolean useServerStored) {
      if (workflow == null) {
         return false;
      }
      for (String fid : workflow.getRequiredFakeIdsResolved()) {
         rememberRecentFakeToken(fid);
      }
      for (var step : workflow.startupSteps) {
         if (step != null && step.targetFakeId != null) {
            rememberRecentFakeToken(step.targetFakeId);
         }
      }
      for (var step : workflow.shutdownSteps) {
         if (step != null && step.targetFakeId != null) {
            rememberRecentFakeToken(step.targetFakeId);
         }
      }
      if (!serverComponentPresent || !ClientPlayNetworking.canSend(FpmPayloads.FakePlayerActionC2SPayload.TYPE)) {
         setBanner("假人自动工坊时序执行需要服务端安装假人综合管理中枢", true);
         return false;
      }
      String actionType = scheduled
         ? "workflow_run_scheduled"
         : ("shutdown".equalsIgnoreCase(phase) ? "workflow_run_shutdown" : "workflow_run_startup");
      String payloadJson = useServerStored ? "" : FpmGson.COMPACT.toJson(workflow);
      ClientPlayNetworking.send(new FpmPayloads.FakePlayerActionC2SPayload(actionType, workflow.id, payloadJson));
      return true;
   }

   public static void abortWorkflow(String workflowId) {
      if (workflowId == null || workflowId.isBlank()) {
         return;
      }
      if (serverComponentPresent && ClientPlayNetworking.canSend(FpmPayloads.FakePlayerActionC2SPayload.TYPE)) {
         ClientPlayNetworking.send(new FpmPayloads.FakePlayerActionC2SPayload("workflow_abort", workflowId, ""));
      }
   }

   public static List<String> getDimensions() {
      List<String> dims = effectiveSnapshot().dimensions;
      return dims != null && !dims.isEmpty() ? dims : List.of("minecraft:overworld", "minecraft:the_nether", "minecraft:the_end");
   }

   public static List<FakePlayerProfile> getProfiles() {
      List<FakePlayerProfile> list = effectiveSnapshot().profiles;
      return list != null ? list : List.of();
   }

   public static FakePlayerProfile findProfileById(String id) {
      if (id == null) {
         return null;
      }
      for (FakePlayerProfile p : getProfiles()) {
         if (p.id != null && p.id.equalsIgnoreCase(id)) {
            return p;
         }
      }
      return null;
   }

   public static List<AuditEntry> getRecentAudit() {
      List<AuditEntry> list = effectiveSnapshot().recentAudit;
      return list != null ? list : List.of();
   }

   public static List<QuickActionEntry> getQuickActions() {
      return serverComponentPresent && liveSnapshot.quickActions != null
         ? liveSnapshot.quickActions
         : (ClientConfig.get().localQuickActions != null ? ClientConfig.get().localQuickActions : List.of());
   }

   public static List<OnlineFakePlayerInfo> getOnlineFakePlayers() {
      if (serverComponentPresent) {
         return liveSnapshot.online != null ? liveSnapshot.online : List.of();
      }
      Minecraft mc = Minecraft.getInstance();
      ClientPacketListener conn = mc.getConnection();
      ClientLevel level = mc.level;
      if (conn == null) {
         return List.of();
      }
      List<OnlineFakePlayerInfo> result = new ArrayList<>();
      Set<String> knownFakeIds = new HashSet<>();
      for (FakePlayerProfile p : getProfiles()) {
         if (p.id != null) {
            knownFakeIds.add(p.id.toLowerCase(Locale.ROOT));
         }
      }
      for (PlayerInfo pi : conn.getOnlinePlayers()) {
         UUID uuid = pi.getProfile().getId();
         String name = pi.getProfile().getName();
         if (mc.player != null && mc.player.getUUID().equals(uuid)) {
            continue;
         }
         FakePlayerProfile prof = findProfileById(name);
         NameMappingEntry mapped = effectiveSnapshot().names != null ? effectiveSnapshot().names.get(uuid.toString()) : null;
         if (prof != null || mapped != null || knownFakeIds.contains(name.toLowerCase(Locale.ROOT))) {
            OnlineFakePlayerInfo info = new OnlineFakePlayerInfo();
            info.uuid = uuid.toString();
            info.id = name;
            if (prof != null) {
               info.numericId = prof.numericId;
               info.display = prof.display;
               info.category = prof.category != null ? prof.category : "";
               info.dimension = prof.dimension;
            } else if (mapped != null) {
               info.display = mapped.display;
            }
            Player loaded = level != null ? level.getPlayerByUUID(uuid) : null;
            if (loaded != null) {
               info.x = loaded.getX();
               info.y = loaded.getY();
               info.z = loaded.getZ();
               info.yaw = loaded.getYRot();
               info.pitch = loaded.getXRot();
               info.health = loaded.getHealth();
               info.maxHealth = loaded.getMaxHealth();
               info.dimension = level.dimension().location().toString();
               info.positionKnown = true;
               lastKnownPosCache.put(uuid, FakePlayerProfile.formatDimensionName(info.dimension) + " " + info.formatCoords());
            } else {
               info.positionKnown = false;
               info.lastKnownSummary = lastKnownPosCache.getOrDefault(uuid, "");
            }
            info.gameMode = pi.getGameMode() != null ? pi.getGameMode().getSerializedName() : "survival";
            result.add(info);
         }
      }
      return result;
   }

   public static OnlineFakePlayerInfo getOnlineInfoForTab(UUID uuid, String gameName) {
      for (OnlineFakePlayerInfo info : getOnlineFakePlayers()) {
         if ((uuid != null && uuid.toString().equalsIgnoreCase(info.uuid)) || (gameName != null && gameName.equalsIgnoreCase(info.id))) {
            return info;
         }
      }
      return null;
   }

   public static String getFakeDisplayNameForTab(UUID uuid, String gameName) {
      FpmSyncSnapshot snap = effectiveSnapshot();
      if (snap.names != null && uuid != null) {
         NameMappingEntry entry = snap.names.get(uuid.toString());
         if (entry != null && entry.display != null && !entry.display.isBlank()) {
            return entry.display;
         }
      }
      for (OnlineFakePlayerInfo info : getOnlineFakePlayers()) {
         if ((uuid != null && uuid.toString().equalsIgnoreCase(info.uuid)) || (gameName != null && gameName.equalsIgnoreCase(info.id))) {
            return info.getDisplayResolved();
         }
      }
      return null;
   }

   public static boolean mentionsKnownFakePlayer(String text) {
      if (text == null || text.isBlank()) {
         return false;
      }
      String lowerText = text.toLowerCase(Locale.ROOT);
      long now = System.currentTimeMillis();
      recentFakeTokens.entrySet().removeIf(e -> e.getValue() < now);
      for (String tok : recentFakeTokens.keySet()) {
         if (!tok.isEmpty() && lowerText.contains(tok)) {
            return true;
         }
      }
      for (OnlineFakePlayerInfo info : getOnlineFakePlayers()) {
         if (info.id != null && !info.id.isBlank() && lowerText.contains(info.id.toLowerCase(Locale.ROOT))) {
            return true;
         }
         if (info.display != null && !info.display.isBlank() && lowerText.contains(info.display.toLowerCase(Locale.ROOT))) {
            return true;
         }
      }
      for (FakePlayerProfile p : getProfiles()) {
         if (p.id != null && !p.id.isBlank() && lowerText.contains(p.id.toLowerCase(Locale.ROOT))) {
            return true;
         }
         if (p.display != null && !p.display.isBlank() && lowerText.contains(p.display.toLowerCase(Locale.ROOT))) {
            return true;
         }
      }
      return false;
   }

   public static void sendHello() {
      if (ClientPlayNetworking.canSend(FpmPayloads.HelloC2SPayload.TYPE)) {
         ClientConfig cfg = ClientConfig.get();
         ClientPlayNetworking.send(new FpmPayloads.HelloC2SPayload(
            FakePlayerManagerMod.MOD_VERSION,
            effectiveSnapshot().revision,
            cfg.moduleFakeInventory && cfg.interceptFakeInventory,
            cfg.moduleEnderChestDrawer && cfg.defaultOpenFakeEnderChest,
            cfg.moduleEnderChestDrawer && cfg.defaultOpenViewerEnderChest
         ));
      }
   }

   public static void syncInterceptPref() {
      if (serverComponentPresent && ClientPlayNetworking.canSend(FpmPayloads.ClientPrefsSyncC2SPayload.TYPE)) {
         ClientConfig cfg = ClientConfig.get();
         ClientPlayNetworking.send(new FpmPayloads.ClientPrefsSyncC2SPayload(
            cfg.moduleFakeInventory && cfg.interceptFakeInventory,
            cfg.moduleEnderChestDrawer && cfg.defaultOpenFakeEnderChest,
            cfg.moduleEnderChestDrawer && cfg.defaultOpenViewerEnderChest
         ));
      }
   }

   public static void saveProfile(FakePlayerProfile profile, String overwriteMode) {
      if (profile != null) {
         rememberRecentFakeToken(profile.id);
         rememberRecentFakeToken(profile.display);
      }
      if (serverComponentPresent && ClientPlayNetworking.canSend(FpmPayloads.ProfileSaveC2SPayload.TYPE)) {
         ClientPlayNetworking.send(new FpmPayloads.ProfileSaveC2SPayload(FpmGson.COMPACT.toJson(profile), overwriteMode));
      } else {
         setBanner("服务端未安装假人综合管理中枢：档案与同步不可用", true);
      }
   }

   public static void deleteProfile(String profileId, boolean alsoKill) {
      if (serverComponentPresent && ClientPlayNetworking.canSend(FpmPayloads.ProfileDeleteC2SPayload.TYPE)) {
         ClientPlayNetworking.send(new FpmPayloads.ProfileDeleteC2SPayload(profileId, alsoKill));
      } else {
         setBanner("服务端未安装假人综合管理中枢：档案与同步不可用", true);
      }
   }

   public static void sendPlayerAction(String actionType, String targetId, String extraJson) {
      if (targetId != null && !targetId.isBlank()) {
         rememberRecentFakeToken(targetId);
      }
      if (serverComponentPresent && ClientPlayNetworking.canSend(FpmPayloads.FakePlayerActionC2SPayload.TYPE)) {
         ClientPlayNetworking.send(new FpmPayloads.FakePlayerActionC2SPayload(actionType, targetId == null ? "" : targetId, extraJson == null ? "" : extraJson));
      } else {
         Minecraft mc = Minecraft.getInstance();
         ClientPacketListener conn = mc.getConnection();
         if (conn == null) {
            return;
         }
         switch (actionType) {
            case "summon" -> {
               FakePlayerProfile prof = findProfileById(targetId);
               if (prof != null) {
                  conn.sendCommand(String.format(
                     Locale.ROOT,
                     "player %s spawn at %.3f %.3f %.3f facing %.3f %.3f in %s in %s",
                     prof.id, prof.x(), prof.y(), prof.z(), prof.yaw, prof.pitch, prof.dimension, prof.gameMode
                  ));
               }
            }
            case "tp_here" -> conn.sendCommand("tp " + targetId + " " + (mc.player != null ? mc.player.getGameProfile().getName() : "@s"));
            case "tp_to_fake" -> conn.sendCommand("tp " + (mc.player != null ? mc.player.getGameProfile().getName() : "@s") + " " + targetId);
            case "kill" -> conn.sendCommand("player " + targetId + " kill");
            case "stop" -> conn.sendCommand("player " + targetId + " stop");
            case "open_inventory" -> conn.sendCommand("player " + targetId + " inventory");
            case "quick_cmd" -> {
               QuickActionEntry qa = FpmGson.COMPACT.fromJson(extraJson, QuickActionEntry.class);
               if (qa != null) {
                  String cmd = mc.player != null
                     ? qa.buildCommand(targetId, mc.player.getGameProfile().getName(), mc.player.getX(), mc.player.getEyeY(), mc.player.getZ())
                     : qa.buildCommand(targetId, "@s");
                  if (!cmd.isBlank()) {
                     conn.sendCommand(cmd);
                  }
               }
            }
            case "kill_all" -> {
               for (OnlineFakePlayerInfo o : getOnlineFakePlayers()) {
                  conn.sendCommand("player " + o.id + " kill");
               }
            }
            case "stop_all" -> {
               for (OnlineFakePlayerInfo o : getOnlineFakePlayers()) {
                  conn.sendCommand("player " + o.id + " stop");
               }
            }
         }
      }
   }

   public static void saveQuickActions(List<QuickActionEntry> list) {
      ClientConfig.get().localQuickActions = list;
      ClientConfig.save();
      if (serverComponentPresent && ClientPlayNetworking.canSend(FpmPayloads.QuickActionsSaveC2SPayload.TYPE)) {
         ClientPlayNetworking.send(new FpmPayloads.QuickActionsSaveC2SPayload(FpmGson.COMPACT.toJson(list)));
      } else {
         liveSnapshot.quickActions = list;
         setBanner("已保存在本地快捷指令栏", false);
      }
   }

   public static void updateServerSettings(boolean allowCreative) {
      if (serverComponentPresent && ClientPlayNetworking.canSend(FpmPayloads.ServerSettingsUpdateC2SPayload.TYPE)) {
         ClientPlayNetworking.send(new FpmPayloads.ServerSettingsUpdateC2SPayload(allowCreative));
      } else {
         setBanner("服务端未安装假人综合管理中枢：全局开关不可用", true);
      }
   }
}
