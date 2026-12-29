package com.fakeplayermanager.server;

import com.fakeplayermanager.FakePlayerManagerMod;
import com.fakeplayermanager.ModCompat;
import com.fakeplayermanager.api.FakePlayerHubApi;
import com.fakeplayermanager.menu.FakeInventoryMenu;
import com.fakeplayermanager.menu.FakeInventoryOpenData;
import com.fakeplayermanager.model.FakePlayerProfile;
import com.fakeplayermanager.model.FakeWorkflow;
import com.fakeplayermanager.model.FpmGson;
import com.fakeplayermanager.model.FpmSyncSnapshot;
import com.fakeplayermanager.model.LoginAction;
import com.fakeplayermanager.model.OnlineFakePlayerInfo;
import com.fakeplayermanager.model.QuickActionEntry;
import com.fakeplayermanager.model.RedstoneProbeInfo;
import com.fakeplayermanager.model.ServerSettingsData;
import com.fakeplayermanager.network.FpmPayloads;
import com.google.gson.reflect.TypeToken;
import com.mojang.authlib.GameProfile;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Type;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.OptionalInt;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;
import net.fabricmc.fabric.api.screenhandler.v1.ExtendedScreenHandlerFactory;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentContents;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.PermissionSet;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.server.players.NameAndId;
import net.minecraft.world.Container;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MenuConstructor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.storage.LevelResource;

public final class FpmServerManager {
   private static final Pattern VALID_PLAYER_ID = Pattern.compile("[A-Za-z0-9_]{1,16}");

   private static MinecraftServer server;
   private static FpmServerState state;
   private static final Map<UUID, Boolean> clientInterceptPrefs = new ConcurrentHashMap<>();
   private static final Map<UUID, Boolean> clientDefaultFakeEnderPrefs = new ConcurrentHashMap<>();
   private static final Map<UUID, Boolean> clientDefaultViewerEnderPrefs = new ConcurrentHashMap<>();
   private static final Map<UUID, Long> fakeOnlineSince = new ConcurrentHashMap<>();
   private static final Map<UUID, String> fakeActiveAction = new ConcurrentHashMap<>();
   private static final Map<UUID, Integer> lastSyncedPermHash = new HashMap<>();
   private static Set<UUID> lastBroadcastOnlineUuids = new HashSet<>();
   private static final List<PendingPostSpawnTask> pendingPostSpawnTasks = new ArrayList<>();
   private static final Set<ServerPlayer> dataLoadedFakeEntities = Collections.newSetFromMap(new IdentityHashMap<>());
   private static final ThreadLocal<Boolean> openingFpmMenu = ThreadLocal.withInitial(() -> false);
   private static final ThreadLocal<Boolean> bypassingIntercept = ThreadLocal.withInitial(() -> false);
   private static int tickCounter = 0;
   private static int fastSyncBurstTicks = 0;

   private static volatile Field simpleMenuConstructorField;
   private static volatile boolean simpleMenuConstructorLookedUp = false;

   private FpmServerManager() {
   }

   public record InterceptMatch(ServerPlayer target, String sourceLabel) {
   }

   private static final class PendingPostSpawnTask {
      final UUID actorUuid;
      final FakePlayerProfile profile;
      final boolean skipProfileActions;
      int ticksRemaining;

      PendingPostSpawnTask(UUID actorUuid, FakePlayerProfile profile, boolean skipProfileActions, int ticksRemaining) {
         this.actorUuid = actorUuid;
         this.profile = profile;
         this.skipProfileActions = skipProfileActions;
         this.ticksRemaining = ticksRemaining;
      }
   }

   public static void onServerStarted(MinecraftServer srv) {
      server = srv;
      state = new FpmServerState(srv.getWorldPath(LevelResource.ROOT));
      clientInterceptPrefs.clear();
      clientDefaultFakeEnderPrefs.clear();
      clientDefaultViewerEnderPrefs.clear();
      fakeOnlineSince.clear();
      fakeActiveAction.clear();
      lastSyncedPermHash.clear();
      lastBroadcastOnlineUuids = new HashSet<>();
      pendingPostSpawnTasks.clear();
      dataLoadedFakeEntities.clear();
      WorkflowEngine.clearAll();
      CarpetRuleBridge.invalidateCache();
      tickCounter = 0;
      FakePlayerManagerMod.LOGGER.info("FakePlayer Manager server state initialized (Carpet={})", ModCompat.isCarpetLoaded());
   }

   public static void onServerStopping(MinecraftServer srv) {
      server = null;
      state = null;
      clientInterceptPrefs.clear();
      clientDefaultFakeEnderPrefs.clear();
      clientDefaultViewerEnderPrefs.clear();
      fakeOnlineSince.clear();
      fakeActiveAction.clear();
      lastSyncedPermHash.clear();
      lastBroadcastOnlineUuids = new HashSet<>();
      pendingPostSpawnTasks.clear();
      dataLoadedFakeEntities.clear();
      WorkflowEngine.clearAll();
      CarpetRuleBridge.invalidateCache();
   }

   public static void markPlayerDataLoaded(ServerPlayer player) {
      if (player != null && CarpetBridge.isFakePlayer(player)) {
         dataLoadedFakeEntities.add(player);
      }
   }

   public static void onPlayerJoin(ServerPlayer player) {
      if (CarpetBridge.isFakePlayer(player)) {
         fakeOnlineSince.putIfAbsent(player.getUUID(), Instant.now().getEpochSecond());
         if (state != null) {
            state.registerRuntimeNameIfMissing(player.getUUID(), player.getGameProfile().name());
         }
         if (server != null) {
            MinecraftServer srv = server;
            srv.execute(() -> ensureFakePlayerInventoryLoaded(srv, player));
         }
         broadcastOnlineDeltaAndSync(true);
      }
   }

   private static void ensureFakePlayerInventoryLoaded(MinecraftServer srv, ServerPlayer fake) {
      if (srv == null || fake == null || fake.isRemoved()) {
         return;
      }
      if (dataLoadedFakeEntities.contains(fake)) {
         return;
      }
      dataLoadedFakeEntities.add(fake);
      if (OfflineFakeInventoryStorage.restoreInventoryIfPresent(srv, fake)) {
         FakePlayerManagerMod.LOGGER.info(
            "Restored saved inventory/equipment for fake player {} ({}) after spawn bypassed loadPlayerData",
            fake.getGameProfile().name(), fake.getUUID()
         );
      }
   }

   public static void onPlayerDisconnect(ServerPlayer player) {
      dataLoadedFakeEntities.remove(player);
      clientInterceptPrefs.remove(player.getUUID());
      clientDefaultFakeEnderPrefs.remove(player.getUUID());
      clientDefaultViewerEnderPrefs.remove(player.getUUID());
      lastSyncedPermHash.remove(player.getUUID());
      if (fakeOnlineSince.remove(player.getUUID()) != null) {
         fakeActiveAction.remove(player.getUUID());
         broadcastOnlineDeltaAndSync(true);
      }
   }

   public static void onServerTick(MinecraftServer srv) {
      if (state == null) {
         return;
      }

      // 1. Process deferred post-spawn actions
      if (!pendingPostSpawnTasks.isEmpty()) {
         Iterator<PendingPostSpawnTask> it = pendingPostSpawnTasks.iterator();
         while (it.hasNext()) {
            PendingPostSpawnTask task = it.next();
            ServerPlayer spawned = findOnlineFakePlayerByName(srv, task.profile.id);
            if (spawned != null) {
               ServerPlayer actor = srv.getPlayerList().getPlayer(task.actorUuid);
               applyPostSpawnActions(srv, actor, spawned, task.profile, !task.skipProfileActions);
               broadcastOnlineDeltaAndSync(true);
               it.remove();
            } else if (--task.ticksRemaining <= 0) {
               it.remove();
            }
         }
      }

      // 1.5 Tick low-code workflow engine & broadcast live status updates
      WorkflowEngine.tick(srv, state);
      boolean wfDirty = WorkflowEngine.consumeDirty();
      if (wfDirty || (WorkflowEngine.hasActiveRuns() && tickCounter % 10 == 0)) {
         broadcastWorkflowStatuses();
      }

      tickCounter++;

      // 2. Instant online-set diff detection: every tick during burst after action, otherwise every 2 ticks (0.1s)
      boolean checkNow = fastSyncBurstTicks > 0 || (tickCounter % 2 == 0);
      if (fastSyncBurstTicks > 0) {
         fastSyncBurstTicks--;
      }
      if (checkNow) {
         Set<UUID> currentOnline = new HashSet<>();
         for (ServerPlayer p : srv.getPlayerList().getPlayers()) {
            if (CarpetBridge.isFakePlayer(p) && !p.isRemoved()) {
               currentOnline.add(p.getUUID());
               fakeOnlineSince.putIfAbsent(p.getUUID(), Instant.now().getEpochSecond());
               state.registerRuntimeNameIfMissing(p.getUUID(), p.getGameProfile().name());
            }
         }
         if (!currentOnline.equals(lastBroadcastOnlineUuids)) {
            fakeOnlineSince.keySet().retainAll(currentOnline);
            fakeActiveAction.keySet().retainAll(currentOnline);
            lastBroadcastOnlineUuids = currentOnline;
            broadcastOnlineDeltaAndSync(true);
         }

         if (tickCounter % 4 == 0) {
            for (ServerPlayer p : srv.getPlayerList().getPlayers()) {
               if (!CarpetBridge.isFakePlayer(p) && ServerPlayNetworking.canSend(p, FpmPayloads.SyncS2CPayload.TYPE)) {
                  int perm = getPermissionLevel(p);
                  boolean canUse = CarpetBridge.canUsePlayerCommand(srv, p);
                  int hash = (perm << 1) | (canUse ? 1 : 0);
                  Integer prev = lastSyncedPermHash.put(p.getUUID(), hash);
                  if (prev != null && prev != hash) {
                     sendFullSyncTo(p);
                  }
               }
            }
         }
      }

      // 3. Periodic telemetry refresh (coords, HP, food, action) every 20 ticks (1s)
      if (tickCounter % 20 == 0 && !lastBroadcastOnlineUuids.isEmpty()) {
         broadcastOnlineDeltaAndSync(false);
      }
   }

   private static void broadcastWorkflowStatuses() {
      if (server == null) {
         return;
      }
      String json = FpmGson.COMPACT.toJson(WorkflowEngine.collectStatuses());
      FpmPayloads.WorkflowStatusS2CPayload payload = new FpmPayloads.WorkflowStatusS2CPayload(json);
      for (ServerPlayer p : server.getPlayerList().getPlayers()) {
         if (!CarpetBridge.isFakePlayer(p) && ServerPlayNetworking.canSend(p, FpmPayloads.WorkflowStatusS2CPayload.TYPE)) {
            ServerPlayNetworking.send(p, payload);
         }
      }
   }

   private static void broadcastOnlineDeltaAndSync(boolean alsoFullSync) {
      if (server == null || state == null) {
         return;
      }
      List<OnlineFakePlayerInfo> online = collectOnlineFakePlayers(server);
      String json = FpmGson.COMPACT.toJson(online);
      FpmPayloads.DeltaOnlineS2CPayload payload = new FpmPayloads.DeltaOnlineS2CPayload(json, state.getRevision());

      for (ServerPlayer p : server.getPlayerList().getPlayers()) {
         if (!CarpetBridge.isFakePlayer(p) && ServerPlayNetworking.canSend(p, FpmPayloads.DeltaOnlineS2CPayload.TYPE)) {
            ServerPlayNetworking.send(p, payload);
            if (alsoFullSync) {
               sendFullSyncTo(p);
            }
         }
      }
   }

   public static boolean isInterceptEnabledFor(ServerPlayer viewer) {
      return clientInterceptPrefs.getOrDefault(viewer.getUUID(), true);
   }

   public static boolean isOpeningOwnMenu() {
      return Boolean.TRUE.equals(openingFpmMenu.get());
   }

   public static boolean isBypassingIntercept() {
      return Boolean.TRUE.equals(bypassingIntercept.get());
   }

   /**
    * Accurate OP & Creative/Cheats permission detection for MC 26.4 (singleplayer, LAN, and dedicated servers).
    */
   public static int getPermissionLevel(ServerPlayer player) {
      if (player == null) {
         return 0;
      }
      int level = permissionSetToInt(player.permissions());
      MinecraftServer srv = server;
      if (srv != null) {
         NameAndId nameAndId = player.nameAndId();
         level = Math.max(level, permissionSetToInt(srv.getProfilePermissions(nameAndId)));
         if (srv.getPlayerList().isOp(nameAndId)) {
            level = Math.max(level, Math.max(2, permissionSetToInt(srv.operatorUserPermissions())));
         }
         if (srv.isSingleplayer()) {
            boolean cheatsAllowed = srv.getWorldData().isAllowCommands()
               || player.isCreative()
               || srv.getPlayerList().isOp(nameAndId);
            if (cheatsAllowed) {
               level = Math.max(level, 4);
            }
         } else if (player.isCreative() && level >= 2) {
            level = Math.max(level, 2);
         }
      }
      return level;
   }

   private static int permissionSetToInt(PermissionSet perms) {
      if (perms == null) {
         return 0;
      }
      if (perms.hasPermission(Permissions.COMMANDS_OWNER)) {
         return 4;
      } else if (perms.hasPermission(Permissions.COMMANDS_ADMIN)) {
         return 3;
      } else if (perms.hasPermission(Permissions.COMMANDS_GAMEMASTER)) {
         return 2;
      } else if (perms.hasPermission(Permissions.COMMANDS_MODERATOR)) {
         return 1;
      }
      return 0;
   }

   public static boolean canOperateFakePlayers(ServerPlayer actor) {
      if (server == null || actor == null) {
         return false;
      }
      return getPermissionLevel(actor) >= 2 || CarpetBridge.canUsePlayerCommand(server, actor);
   }

   public static void registerServerNetworkHandlers() {
      ServerPlayNetworking.registerGlobalReceiver(FpmPayloads.HelloC2SPayload.TYPE, (payload, ctx) -> {
         ServerPlayer player = ctx.player();
         ctx.server().execute(() -> {
            clientInterceptPrefs.put(player.getUUID(), payload.interceptFakeInventory());
            clientDefaultFakeEnderPrefs.put(player.getUUID(), payload.defaultOpenFakeEnder());
            clientDefaultViewerEnderPrefs.put(player.getUUID(), payload.defaultOpenViewerEnder());
            sendFullSyncTo(player);
         });
      });
      ServerPlayNetworking.registerGlobalReceiver(FpmPayloads.ClientPrefsSyncC2SPayload.TYPE, (payload, ctx) -> {
         ServerPlayer player = ctx.player();
         ctx.server().execute(() -> {
            clientInterceptPrefs.put(player.getUUID(), payload.interceptFakeInventory());
            clientDefaultFakeEnderPrefs.put(player.getUUID(), payload.defaultOpenFakeEnder());
            clientDefaultViewerEnderPrefs.put(player.getUUID(), payload.defaultOpenViewerEnder());
         });
      });
      ServerPlayNetworking.registerGlobalReceiver(FpmPayloads.ProfileSaveC2SPayload.TYPE, (payload, ctx) -> {
         ServerPlayer player = ctx.player();
         ctx.server().execute(() -> handleProfileSave(player, payload.profileJson(), payload.overwriteMode()));
      });
      ServerPlayNetworking.registerGlobalReceiver(FpmPayloads.ProfileDeleteC2SPayload.TYPE, (payload, ctx) -> {
         ServerPlayer player = ctx.player();
         ctx.server().execute(() -> handleProfileDelete(player, payload.profileId(), payload.alsoKill()));
      });
      ServerPlayNetworking.registerGlobalReceiver(FpmPayloads.FakePlayerActionC2SPayload.TYPE, (payload, ctx) -> {
         ServerPlayer player = ctx.player();
         ctx.server().execute(() -> handleFakePlayerAction(player, payload.actionType(), payload.targetId(), payload.extraJson()));
      });
      ServerPlayNetworking.registerGlobalReceiver(FpmPayloads.QuickActionsSaveC2SPayload.TYPE, (payload, ctx) -> {
         ServerPlayer player = ctx.player();
         ctx.server().execute(() -> {
            if (state != null) {
               try {
                  Type t = new TypeToken<List<QuickActionEntry>>() {}.getType();
                  List<QuickActionEntry> list = FpmGson.COMPACT.fromJson(payload.quickActionsJson(), t);
                  state.saveQuickActionsForPlayer(player.getUUID().toString(), list);
                  sendFullSyncTo(player);
                  sendFeedback(player, "save", true, "已保存快捷指令栏配置");
               } catch (Exception e) {
                  sendFeedback(player, "error", false, "保存快捷指令失败: " + e.getMessage());
               }
            }
         });
      });
      ServerPlayNetworking.registerGlobalReceiver(FpmPayloads.ServerSettingsUpdateC2SPayload.TYPE, (payload, ctx) -> {
         ServerPlayer player = ctx.player();
         ctx.server().execute(() -> {
            if (state != null) {
               int perm = getPermissionLevel(player);
               if (perm < 4) {
                  sendFeedback(player, "error", false, "权限不足：修改服务端全局开关需要管理员 (OP 4) 权限");
               } else {
                  state.updateSettings(
                     payload.allowCreativeFakePlayers(),
                     player.getUUID().toString(),
                     player.getGameProfile().name()
                  );
                  broadcastFullSync();
                  sendFeedback(player, "save", true, "已更新服务端假人权限配置");
               }
            }
         });
      });
      ServerPlayNetworking.registerGlobalReceiver(FpmPayloads.VerifyInventoryC2SPayload.TYPE, (payload, ctx) -> {
         ServerPlayer player = ctx.player();
         ctx.server().execute(() -> handleVerifyInventory(player, payload.targetUuid()));
      });
   }

   private static boolean isValidPlayerId(String id) {
      return id != null && VALID_PLAYER_ID.matcher(id).matches();
   }

   private static void handleProfileSave(ServerPlayer actor, String profileJson, String overwriteMode) {
      if (state == null || server == null) {
         return;
      }
      try {
         FakePlayerProfile incoming = FpmGson.COMPACT.fromJson(profileJson, FakePlayerProfile.class);
         if (incoming == null || incoming.id == null || !isValidPlayerId(incoming.id.trim())) {
            sendFeedback(actor, "error", false, "假人游戏名必须为 1-16 位字母/数字/下划线");
            return;
         }
         incoming.id = incoming.id.trim();

         String yawErr = FakePlayerProfile.validateYawPitch(incoming.yaw, incoming.pitch);
         if (yawErr != null) {
            sendFeedback(actor, "error", false, yawErr);
            return;
         }

         for (int i = 0; i < 3; i++) {
            String coordErr = FakePlayerProfile.validateCoordinate(
               i == 0 ? incoming.x() : (i == 1 ? incoming.y() : incoming.z()),
               i == 0 ? "X" : (i == 1 ? "Y" : "Z")
            );
            if (coordErr != null) {
               sendFeedback(actor, "error", false, coordErr);
               return;
            }
         }

         int perm = getPermissionLevel(actor);
         ServerSettingsData settings = state.getSettings();
         boolean creativeAllowed = perm >= 4 && settings.allowCreativeFakePlayers;
         if ("creative".equalsIgnoreCase(incoming.gameMode) && !creativeAllowed) {
            sendFeedback(actor, "error", false, "权限不足：创造模式假人需要管理员权限并在“权限与同步”中开启允许创造假人");
            return;
         }

         boolean autoSummon = "create_and_summon".equals(overwriteMode) || "full_and_summon".equals(overwriteMode);
         String effectiveSaveMode = autoSummon ? "full" : overwriteMode;

         FpmServerState.SaveOutcome outcome = state.saveProfile(incoming, effectiveSaveMode, actor.getUUID().toString(), actor.getGameProfile().name());
         FakePlayerHubApi.fireProfileSaved(server, actor, outcome.saved(), outcome.appliedMode());
         ServerPlayer onlineTarget = findOnlineFakePlayerByName(server, outcome.saved().id);
         if (onlineTarget != null) {
            if ("full".equals(outcome.appliedMode()) && canOperateFakePlayers(actor)) {
               applyProfileToOnlineFakePlayer(server, actor, onlineTarget, outcome.saved());
            }
         } else if (autoSummon && canOperateFakePlayers(actor) && !FakePlayerHubApi.getInstance().getAvailableBackends().isEmpty()) {
            summonProfile(actor, outcome.saved());
            state.recordAudit(
               actor.getUUID().toString(), actor.getGameProfile().name(), "player.summon", outcome.saved().id, "新增并派遣假人 " + outcome.saved().getDisplayResolved()
            );
            fastSyncBurstTicks = 20;
            broadcastOnlineDeltaAndSync(true);
            sendFeedback(actor, "summon", true, "已新增并派遣假人: " + outcome.saved().getDisplayResolved() + " (" + outcome.saved().id + ")");
            return;
         }

         broadcastOnlineDeltaAndSync(true);
         sendFeedback(actor, "save", true, "已保存档案: " + outcome.saved().getDisplayResolved() + " (" + outcome.saved().id + ")");
      } catch (Exception e) {
         sendFeedback(actor, "error", false, "保存档案失败: " + e.getMessage());
      }
   }

   private static void applyProfileToOnlineFakePlayer(
      MinecraftServer srv, ServerPlayer actor, ServerPlayer target, FakePlayerProfile profile
   ) {
      ServerLevel destLevel = findLevelById(srv, profile.dimension);
      if (destLevel != null) {
         target.teleportTo(destLevel, profile.x(), profile.y(), profile.z(), Set.of(), (float)profile.yaw, (float)profile.pitch, true);
      }

      GameType gm = parseGameType(profile.gameMode);
      if (gm != null && target.gameMode() != gm) {
         target.setGameMode(gm);
      }

      if (profile.actions != null && !profile.actions.isEmpty() && actor != null) {
         CarpetBridge.executeCommandAs(srv, actor, "player " + target.getGameProfile().name() + " stop");
         for (LoginAction act : profile.actions) {
            String cmd = act.toPlayerCommand(target.getGameProfile().name());
            if (cmd != null && !cmd.isBlank()) {
               CarpetBridge.executeCommandAs(srv, actor, cmd);
               fakeActiveAction.put(target.getUUID(), act.describeShort());
            }
         }
      }
   }

   private static void handleProfileDelete(ServerPlayer actor, String profileId, boolean alsoKill) {
      if (state == null || server == null) {
         return;
      }
      FakePlayerProfile removed = state.deleteProfile(profileId, alsoKill, actor.getUUID().toString(), actor.getGameProfile().name());
      if (removed == null) {
         sendFeedback(actor, "error", false, "未找到档案: " + profileId);
         return;
      }

      if (alsoKill) {
         if (canOperateFakePlayers(actor)) {
            ServerPlayer target = findOnlineFakePlayerByName(server, removed.id);
            if (target != null && isValidPlayerId(removed.id)) {
               FakePlayerHubApi.dispatchRecall(server, actor, removed.id);
               FakePlayerHubApi.fireRecalled(server, actor, removed.id);
            }
         } else {
            sendFeedback(actor, "error", false, "档案已删除，但召回假人需要命令权限");
         }
      }

      FakePlayerHubApi.fireProfileDeleted(server, actor, removed, alsoKill);
      broadcastOnlineDeltaAndSync(true);
      sendFeedback(actor, "save", true, "已删除档案: " + removed.getDisplayResolved());
   }

   private static void handleFakePlayerAction(ServerPlayer actor, String actionType, String targetId, String extraJson) {
      if (server == null || state == null) {
         return;
      }

      if ("open_inventory".equals(actionType)) {
         ServerPlayer target = findOnlineFakePlayerByName(server, targetId);
         if (target != null) {
            boolean forceWorld = "force_fpm_world".equals(extraJson);
            boolean forceFpm = "force_fpm".equals(extraJson) || forceWorld;
            if (forceFpm || isInterceptEnabledFor(actor)) {
               openFakeInventory(actor, target, forceWorld ? "右键接管" : "管理器直开");
            } else {
               openExternalFakeInventory(actor, target);
            }
            return;
         }
         FakePlayerProfile offlineProfile = state.findProfileById(targetId);
         if (offlineProfile == null) {
            sendFeedback(actor, "error", false, "未找到假人或档案: " + targetId);
            return;
         }
         openOfflineFakeInventory(actor, offlineProfile, "管理器离线编辑");
         return;
      }

      if ("refresh".equals(actionType)) {
         sendFullSyncTo(actor);
         return;
      }

      if ("reorder_profiles".equals(actionType)) {
         try {
            Type t = new TypeToken<List<String>>() {}.getType();
            List<String> orderedIds = FpmGson.COMPACT.fromJson(extraJson, t);
            if (state.reorderProfiles(orderedIds)) {
               broadcastFullSync();
            }
         } catch (Exception ignored) {
         }
         return;
      }

      if ("workflow_reorder".equals(actionType)) {
         try {
            Type t = new TypeToken<List<String>>() {}.getType();
            List<String> orderedIds = FpmGson.COMPACT.fromJson(extraJson, t);
            if (state.reorderWorkflows(orderedIds)) {
               broadcastFullSync();
            }
         } catch (Exception ignored) {
         }
         return;
      }

      if ("set_category".equals(actionType)) {
         if (!isValidPlayerId(targetId)) {
            sendFeedback(actor, "error", false, "无效假人名: " + targetId);
            return;
         }
         String cat = FakePlayerProfile.normalizeCategory(extraJson);
         FakePlayerProfile existing = state.findProfileById(targetId);
         if (existing != null) {
            existing.category = cat;
            state.saveProfile(existing, "profile_only", actor.getUUID().toString(), actor.getGameProfile().name());
            broadcastFullSync();
            sendFeedback(actor, "save", true, cat.isEmpty() ? ("已清除 " + existing.getDisplayResolved() + " 的分类") : ("已将 " + existing.getDisplayResolved() + " 归类为 [" + cat + "]"));
         } else {
            ServerPlayer online = findOnlineFakePlayerByName(server, targetId);
            if (online != null) {
               FakePlayerProfile created = new FakePlayerProfile();
               created.id = online.getGameProfile().name();
               created.uuid = online.getUUID().toString();
               created.display = created.id;
               created.dimension = ((ServerLevel)online.level()).dimension().identifier().toString();
               created.setPos(online.getX(), online.getY(), online.getZ());
               created.yaw = online.getYRot();
               created.pitch = online.getXRot();
               created.gameMode = online.gameMode.getGameModeForPlayer().getSerializedName();
               created.category = cat;
               state.saveProfile(created, "profile_only", actor.getUUID().toString(), actor.getGameProfile().name());
               broadcastFullSync();
               sendFeedback(actor, "save", true, cat.isEmpty() ? ("已清除 " + created.id + " 的分类") : ("已将 " + created.id + " 存档并归类为 [" + cat + "]"));
            } else {
               sendFeedback(actor, "error", false, "未找到假人或档案: " + targetId);
            }
         }
         return;
      }

      if ("carpet_rule_set".equals(actionType)) {
         if (!CarpetRuleBridge.canModifyCarpetRules(server, actor)) {
            sendFeedback(actor, "error", false, "权限不足：修改地毯规则需要 OP 权限或开启作弊");
            return;
         }
         if (targetId == null || targetId.isBlank()) {
            sendFeedback(actor, "error", false, "无效的地毯规则名");
            return;
         }
         boolean enable = true;
         boolean setDefault = true;
         try {
            if (extraJson != null && !extraJson.isBlank()) {
               var obj = com.google.gson.JsonParser.parseString(extraJson).getAsJsonObject();
               if (obj.has("enable")) {
                  enable = obj.get("enable").getAsBoolean();
               }
               if (obj.has("setDefault")) {
                  setDefault = obj.get("setDefault").getAsBoolean();
               }
            }
         } catch (Exception ignored) {
         }
         CarpetRuleBridge.ApplyResult res = CarpetRuleBridge.applyRule(server, actor, targetId, enable, setDefault);
         if (res.success()) {
            state.recordAudit(
               actor.getUUID().toString(),
               actor.getGameProfile().name(),
               "carpet.rule",
               targetId,
               (enable ? "开启 " : "关闭 ") + targetId
            );
         }
         broadcastFullSync();
         sendFeedback(actor, res.success() ? "save" : "error", res.success(), res.message());
         return;
      }

      if ("carpet_rule_enable_all".equals(actionType)) {
         if (!CarpetRuleBridge.canModifyCarpetRules(server, actor)) {
            sendFeedback(actor, "error", false, "权限不足：批量开启地毯规则需要 OP 权限或开启作弊");
            return;
         }
         String scope = (targetId != null && !targetId.isBlank()) ? targetId.toLowerCase(Locale.ROOT) : "recommended";
         boolean setDefault = true;
         try {
            if (extraJson != null && !extraJson.isBlank()) {
               var obj = com.google.gson.JsonParser.parseString(extraJson).getAsJsonObject();
               if (obj.has("setDefault")) {
                  setDefault = obj.get("setDefault").getAsBoolean();
               }
            }
         } catch (Exception ignored) {
         }
         int count = CarpetRuleBridge.enableAllAvailable(server, actor, scope, setDefault);
         String scopeLabel = switch (scope) {
            case "core" -> "核心";
            case "work" -> "假人工作";
            case "recommended" -> "核心+增强适配";
            default -> "全部适配";
         };
         state.recordAudit(
            actor.getUUID().toString(),
            actor.getGameProfile().name(),
            "carpet.rule_batch",
            scopeLabel + "指令",
            "一键开启 " + count + " 项地毯规则"
         );
         broadcastFullSync();
         sendFeedback(
            actor,
            count > 0 ? "save" : "error",
            count > 0,
            count > 0
               ? ("已一键开启 " + count + " 项已安装模组的" + scopeLabel + "地毯指令" + (setDefault ? "（已写入默认）" : ""))
               : "没有可开启的新地毯指令（请确认已安装对应地毯模组或规则已开启）"
         );
         return;
      }

      if ("workflow_save".equals(actionType)) {
         try {
            FakeWorkflow wf = FpmGson.COMPACT.fromJson(extraJson, FakeWorkflow.class);
            if (wf == null) {
               sendFeedback(actor, "error", false, "无效的工作区数据");
               return;
            }
            FakeWorkflow saved = state.saveWorkflow(wf, actor.getUUID().toString(), actor.getGameProfile().name());
            broadcastFullSync();
            sendFeedback(actor, "save", true, "已保存假人工作区: " + saved.name);
         } catch (Exception e) {
            sendFeedback(actor, "error", false, "保存工作区失败: " + e.getMessage());
         }
         return;
      }

      if ("workflow_delete".equals(actionType)) {
         WorkflowEngine.abort(server, state, null, targetId);
         FakeWorkflow removed = state.deleteWorkflow(targetId, actor.getUUID().toString(), actor.getGameProfile().name());
         if (removed != null) {
            broadcastFullSync();
            broadcastWorkflowStatuses();
            sendFeedback(actor, "save", true, "已删除假人工作区: " + removed.name);
         } else {
            sendFeedback(actor, "error", false, "未找到工作区: " + targetId);
         }
         return;
      }

      if ("workflow_abort".equals(actionType)) {
         boolean stopped = WorkflowEngine.abort(server, state, actor, targetId);
         broadcastWorkflowStatuses();
         if (!stopped) {
            sendFeedback(actor, "summon", true, "该工作区当前未在运行");
         }
         return;
      }

      if ("highlight_fake".equals(actionType)) {
         if (targetId == null || targetId.isBlank()) {
            sendFeedback(actor, "error", false, "未指定需要高亮追踪的假人");
            return;
         }
         String[] ids = targetId.split(",");
         boolean forceOff = "off".equalsIgnoreCase(extraJson);
         List<ServerPlayer> matchedPlayers = new ArrayList<>();
         for (String raw : ids) {
            String fid = raw.trim();
            if (fid.isEmpty()) {
               continue;
            }
            ServerPlayer fp = findOnlineFakePlayerByName(server, fid);
            if (fp != null) {
               matchedPlayers.add(fp);
            }
         }
         if (matchedPlayers.isEmpty()) {
            sendFeedback(actor, "error", false, "目标假人当前均未在线，无法高亮追踪");
            return;
         }
         boolean allAlreadyGlowing = true;
         for (ServerPlayer fp : matchedPlayers) {
            if (!fp.hasEffect(MobEffects.GLOWING)) {
               allAlreadyGlowing = false;
               break;
            }
         }
         boolean turnOff = forceOff || allAlreadyGlowing;
         int glowingNow = 0;
         StringBuilder locs = new StringBuilder();
         for (ServerPlayer fp : matchedPlayers) {
            if (turnOff) {
               fp.removeEffect(MobEffects.GLOWING);
            } else {
               fp.addEffect(new MobEffectInstance(MobEffects.GLOWING, 600, 0, false, false, true));
               glowingNow++;
            }
            if (!locs.isEmpty()) {
               locs.append("；");
            }
            String dimName = FakePlayerProfile.formatDimensionName(fp.level().dimension().identifier().toString());
            String distTxt = fp.level() == actor.level()
               ? String.format(Locale.ROOT, " (距 %.0f格)", Math.sqrt(fp.distanceToSqr(actor)))
               : " (跨维度)";
            locs.append(fp.getGameProfile().name()).append(" @ ").append(dimName)
               .append(String.format(Locale.ROOT, " %.0f,%.0f,%.0f", fp.getX(), fp.getY(), fp.getZ())).append(distTxt);
         }
         if (glowingNow > 0) {
            sendFeedback(actor, "teleport", true, "✦ 已高亮追踪 30 秒：" + locs);
         } else {
            sendFeedback(actor, "teleport", true, "已取消高亮追踪：" + locs);
         }
         return;
      }

      if ("workflow_probe_redstone".equals(actionType)) {
         FakeWorkflow wf = null;
         if (extraJson != null && !extraJson.isBlank()) {
            try {
               wf = FpmGson.COMPACT.fromJson(extraJson, FakeWorkflow.class);
            } catch (Exception ignored) {
            }
         }
         if (wf == null) {
            wf = state.findWorkflowById(targetId);
         }
         if (wf == null) {
            sendFeedback(actor, "error", false, "未找到要检测红石状态的工作区");
            return;
         }
         List<RedstoneProbeInfo> probes = new ArrayList<>();
         List<com.fakeplayermanager.model.WorkflowStep> allSteps = new ArrayList<>();
         if (wf.startupSteps != null) {
            allSteps.addAll(wf.startupSteps);
         }
         if (wf.shutdownSteps != null) {
            allSteps.addAll(wf.shutdownSteps);
         }
         int noteBlockCount = 0;
         int knownCount = 0;
         for (com.fakeplayermanager.model.WorkflowStep st : allSteps) {
            if (st != null && (st.isRedstoneStep() || st.redstoneGuardEnabled || st.supportsRedstoneGuard())) {
               ServerPlayer online = findOnlineFakePlayerByName(server, st.targetFakeId);
               RedstoneProbeInfo info = RedstoneStateDetector.probeStepTarget(server, state, wf.id, st, online);
               probes.add(info);
               if (info.isNoteBlock()) {
                  noteBlockCount++;
               } else if (info.isKnownBooleanState()) {
                  knownCount++;
               }
            }
         }
         if (ServerPlayNetworking.canSend(actor, FpmPayloads.RedstoneProbeS2CPayload.TYPE)) {
            ServerPlayNetworking.send(actor, new FpmPayloads.RedstoneProbeS2CPayload(FpmGson.COMPACT.toJson(probes)));
         }
         if (probes.isEmpty()) {
            sendFeedback(actor, "summon", true, "当前工作区没有需要检测红石状态的交互步骤");
         } else if (noteBlockCount > 0) {
            sendFeedback(actor, "summon", true, "红石检测完成：识别 " + knownCount + " 处有效元件，另有 " + noteBlockCount + " 处为音符盒（多状态无法判定）");
         } else {
            sendFeedback(actor, "summon", true, "红石状态检测完成：识别 " + knownCount + "/" + probes.size() + " 处开关元件");
         }
         return;
      }

      if (FakePlayerHubApi.getInstance().getAvailableBackends().isEmpty()) {
         sendFeedback(actor, "error", false, "需要 Carpet 模组或兼容假人后端才能操作假人");
         return;
      }

      if (!canOperateFakePlayers(actor)) {
         sendFeedback(actor, "error", false, "权限不足：请确保拥有 OP 权限、开启作弊或在 Carpet 中开放 commandPlayer");
         return;
      }

      int perm = getPermissionLevel(actor);
      ServerSettingsData settings = state.getSettings();
      boolean creativeAllowed = perm >= 4 && settings.allowCreativeFakePlayers;

      switch (actionType) {
         case "summon" -> {
            FakePlayerProfile profile = state.findProfileById(targetId);
            if (profile == null) {
               sendFeedback(actor, "error", false, "未找到档案: " + targetId);
               return;
            }
            if (!isValidPlayerId(profile.id)) {
               sendFeedback(actor, "error", false, "档案游戏名无效: " + profile.id);
               return;
            }
            if ("creative".equalsIgnoreCase(profile.gameMode) && !creativeAllowed) {
               sendFeedback(actor, "error", false, "权限不足：派遣创造模式假人需要管理员权限并开启允许创造假人");
               return;
            }

            ServerPlayer alreadyOnline = findOnlineFakePlayerByName(server, profile.id);
            if (alreadyOnline != null) {
               applyProfileToOnlineFakePlayer(server, actor, alreadyOnline, profile);
               state.recordAudit(
                  actor.getUUID().toString(), actor.getGameProfile().name(), "player.sync", profile.id, "同步配置 " + profile.getDisplayResolved()
               );
               sendFeedback(actor, "teleport", true, "已将在场的 " + profile.getDisplayResolved() + " 同步至档案位置与动作");
            } else {
               summonProfile(actor, profile);
               state.recordAudit(
                  actor.getUUID().toString(), actor.getGameProfile().name(), "player.summon", profile.id, "派遣假人 " + profile.getDisplayResolved()
               );
               sendFeedback(actor, "summon", true, "已派遣假人: " + profile.getDisplayResolved() + " (" + profile.id + ")");
            }
            fastSyncBurstTicks = 20;
            broadcastOnlineDeltaAndSync(true);
         }
         case "tp_here" -> {
            ServerPlayer target = findOnlineFakePlayerByName(server, targetId);
            if (target == null) {
               sendFeedback(actor, "error", false, "该假人当前未在场: " + targetId);
               return;
            }
            target.teleportTo(
               (ServerLevel)actor.level(),
               actor.getX(),
               actor.getY(),
               actor.getZ(),
               Set.of(),
               actor.getYRot(),
               actor.getXRot(),
               true
            );
            state.recordAudit(actor.getUUID().toString(), actor.getGameProfile().name(), "player.tp_here", targetId, "拉取假人到身边");
            sendFeedback(actor, "teleport", true, "已将假人 " + targetId + " 拉到你身边");
            broadcastOnlineDeltaAndSync(true);
         }
         case "tp_to_fake" -> {
            ServerPlayer target = findOnlineFakePlayerByName(server, targetId);
            if (target != null) {
               actor.teleportTo(
                  (ServerLevel)target.level(),
                  target.getX(),
                  target.getY(),
                  target.getZ(),
                  Set.of(),
                  target.getYRot(),
                  target.getXRot(),
                  true
               );
               state.recordAudit(actor.getUUID().toString(), actor.getGameProfile().name(), "player.tp_to_fake", targetId, "传送到在场假人位置");
               sendFeedback(actor, "teleport", true, "已传送到假人 " + targetId + " 身边");
               return;
            }
            FakePlayerProfile prof = state.findProfileById(targetId);
            if (prof == null) {
               sendFeedback(actor, "error", false, "未找到假人或档案: " + targetId);
               return;
            }
            ServerLevel destLevel = findLevelById(server, prof.dimension);
            actor.teleportTo(
               destLevel,
               prof.x(),
               prof.y(),
               prof.z(),
               Set.of(),
               (float)prof.yaw,
               (float)prof.pitch,
               true
            );
            state.recordAudit(actor.getUUID().toString(), actor.getGameProfile().name(), "player.tp_to_fake", prof.id, "传送到休眠档案坐标");
            sendFeedback(actor, "teleport", true, "已传送到档案 " + prof.getDisplayResolved() + " 所在位置");
         }
         case "kill" -> {
            if (!isValidPlayerId(targetId)) {
               sendFeedback(actor, "error", false, "无效假人名: " + targetId);
               return;
            }
            FakePlayerHubApi.dispatchRecall(server, actor, targetId);
            FakePlayerHubApi.fireRecalled(server, actor, targetId);
            state.recordAudit(actor.getUUID().toString(), actor.getGameProfile().name(), "player.kill", targetId, "召回假人");
            sendFeedback(actor, "kill", true, "已召回假人: " + targetId);
            fastSyncBurstTicks = 20;
            broadcastOnlineDeltaAndSync(true);
         }
         case "stop" -> {
            if (!isValidPlayerId(targetId)) {
               sendFeedback(actor, "error", false, "无效假人名: " + targetId);
               return;
            }
            FakePlayerHubApi.dispatchStop(server, actor, targetId);
            ServerPlayer stopTarget = findOnlineFakePlayerByName(server, targetId);
            if (stopTarget != null) {
               fakeActiveAction.put(stopTarget.getUUID(), "待机");
            }
            sendFeedback(actor, "summon", true, "已中止假人动作: " + targetId);
            broadcastOnlineDeltaAndSync(true);
         }
         case "quick_cmd" -> {
            QuickActionEntry qa = FpmGson.COMPACT.fromJson(extraJson, QuickActionEntry.class);
            if (qa == null) {
               return;
            }
            if ("open_inv".equals(qa.cmd)) {
               handleFakePlayerAction(actor, "open_inventory", targetId, "force_fpm");
               return;
            }
            if ("tp_to_fake".equals(qa.cmd)) {
               handleFakePlayerAction(actor, "tp_to_fake", targetId, "");
               return;
            }
            if ("tp_here".equals(qa.cmd)) {
               handleFakePlayerAction(actor, "tp_here", targetId, "");
               return;
            }
            if (!isValidPlayerId(targetId)) {
               sendFeedback(actor, "error", false, "无效假人名: " + targetId);
               return;
            }
            ServerPlayer quickTarget = findOnlineFakePlayerByName(server, targetId);
            boolean handledByExtension = FakePlayerHubApi.dispatchCustomAction(server, actor, quickTarget, qa);
            if (!handledByExtension) {
               String cmd = qa.buildCommand(targetId, actor.getGameProfile().name(), actor.getX(), actor.getEyeY(), actor.getZ());
               if (cmd == null || cmd.isBlank()) {
                  return;
               }
               CarpetBridge.executeCommandAs(server, actor, cmd);
            }
            if (quickTarget != null) {
               fakeActiveAction.put(quickTarget.getUUID(), "stop".equals(qa.cmd) ? "待机" : qa.getChineseLabel());
            }
            FakePlayerHubApi.fireQuickActionExecuted(server, actor, targetId, qa);
            String cat = "kill".equals(qa.cmd) ? "kill" : ("tp_here".equals(qa.cmd) ? "teleport" : "summon");
            state.recordAudit(actor.getUUID().toString(), actor.getGameProfile().name(), "player.quick", targetId, qa.getChineseLabel());
            sendFeedback(actor, cat, true, "已对 " + targetId + " 执行: " + qa.getChineseLabel());
            fastSyncBurstTicks = 12;
            broadcastOnlineDeltaAndSync(true);
         }
         case "summon_all" -> {
            int summonCount = 0;
            for (FakePlayerProfile p : state.getProfilesSnapshot()) {
               if (isValidPlayerId(p.id)
                  && findOnlineFakePlayerByName(server, p.id) == null
                  && (!"creative".equalsIgnoreCase(p.gameMode) || creativeAllowed)) {
                  summonProfile(actor, p);
                  summonCount++;
               }
            }
            state.recordAudit(actor.getUUID().toString(), actor.getGameProfile().name(), "player.summon_all", "全部", "批量派遣 " + summonCount + " 个假人");
            sendFeedback(actor, "summon", true, "已派遣 " + summonCount + " 个已存档假人");
            fastSyncBurstTicks = 25;
            broadcastOnlineDeltaAndSync(true);
         }
         case "kill_all" -> {
            int killCount = 0;
            for (OnlineFakePlayerInfo info : collectOnlineFakePlayers(server)) {
               if (isValidPlayerId(info.id)) {
                  FakePlayerHubApi.dispatchRecall(server, actor, info.id);
                  FakePlayerHubApi.fireRecalled(server, actor, info.id);
                  killCount++;
               }
            }
            state.recordAudit(actor.getUUID().toString(), actor.getGameProfile().name(), "player.kill_all", "全部", "批量召回 " + killCount + " 个假人");
            sendFeedback(actor, "kill", true, "已召回 " + killCount + " 个在场假人");
            fastSyncBurstTicks = 25;
            broadcastOnlineDeltaAndSync(true);
         }
         case "stop_all" -> {
            int stopCount = 0;
            for (OnlineFakePlayerInfo info : collectOnlineFakePlayers(server)) {
               if (isValidPlayerId(info.id)) {
                  FakePlayerHubApi.dispatchStop(server, actor, info.id);
                  ServerPlayer p = findOnlineFakePlayerByName(server, info.id);
                  if (p != null) {
                     fakeActiveAction.put(p.getUUID(), "待机");
                  }
                  stopCount++;
               }
            }
            sendFeedback(actor, "summon", true, "已中止 " + stopCount + " 个在场假人的动作");
            broadcastOnlineDeltaAndSync(true);
         }
         case "workflow_run_startup", "workflow_run_shutdown", "workflow_run_scheduled" -> {
            FakeWorkflow wf = null;
            if (extraJson != null && !extraJson.isBlank()) {
               try {
                  wf = FpmGson.COMPACT.fromJson(extraJson, FakeWorkflow.class);
               } catch (Exception ignored) {
               }
            }
            if (wf == null) {
               wf = state.findWorkflowById(targetId);
            }
            if (wf == null) {
               sendFeedback(actor, "error", false, "未找到要执行的工作流");
               return;
            }
            boolean scheduled = "workflow_run_scheduled".equals(actionType);
            String phase = "workflow_run_shutdown".equals(actionType) ? "shutdown" : "startup";
            WorkflowEngine.startPhase(server, state, actor, wf, phase, scheduled);
            broadcastWorkflowStatuses();
         }
         default -> sendFeedback(actor, "error", false, "未知操作类型: " + actionType);
      }
   }

   private static void openExternalFakeInventory(ServerPlayer viewer, ServerPlayer target) {
      bypassingIntercept.set(true);
      try {
         if (ModCompat.isGcaLoaded() && CarpetBridge.tryOpenGcaInventory(viewer, target)) {
            return;
         }
         if (ModCompat.isOrgLoaded() && isValidPlayerId(target.getGameProfile().name())) {
            if (CarpetBridge.executeCommandAs(server, viewer, "player " + target.getGameProfile().name() + " inventory")) {
               return;
            }
         }
         openFakeInventory(viewer, target, "管理器回退打开");
      } finally {
         bypassingIntercept.set(false);
      }
   }

   private static void summonProfile(ServerPlayer actor, FakePlayerProfile profile) {
      FakePlayerHubApi.dispatchSummon(server, actor, profile);
      FakePlayerHubApi.fireSummoned(server, actor, profile);

      ServerPlayer spawned = findOnlineFakePlayerByName(server, profile.id);
      if (spawned != null) {
         applyPostSpawnActions(server, actor, spawned, profile, true);
      } else {
         pendingPostSpawnTasks.add(new PendingPostSpawnTask(actor.getUUID(), profile.copy(), false, 40));
      }
   }

   static void summonProfileFromWorkflow(
      MinecraftServer srv, ServerPlayer actor, UUID actorUuid, FakePlayerProfile profile, boolean clearActions
   ) {
      if (actor != null) {
         FakePlayerHubApi.dispatchSummon(srv, actor, profile);
         FakePlayerHubApi.fireSummoned(srv, actor, profile);
      } else {
         try {
            srv.getCommands().performPrefixedCommand(srv.createCommandSourceStack(), CarpetBridge.buildSpawnCommand(profile));
         } catch (Exception e) {
            FakePlayerManagerMod.LOGGER.warn("Workflow server fallback summon failed for {}: {}", profile.id, e.getMessage());
         }
      }
      fastSyncBurstTicks = 20;
      ServerPlayer spawned = findOnlineFakePlayerByName(srv, profile.id);
      if (spawned != null) {
         applyPostSpawnActions(srv, actor, spawned, profile, !clearActions);
      } else {
         pendingPostSpawnTasks.add(new PendingPostSpawnTask(actorUuid, profile.copy(), clearActions, 60));
      }
   }

   static void syncOnlineFakeFromWorkflow(
      MinecraftServer srv, ServerPlayer actor, ServerPlayer target, FakePlayerProfile profile, boolean runProfileActions
   ) {
      ServerLevel destLevel = findLevelById(srv, profile.dimension);
      if (destLevel != null) {
         target.teleportTo(destLevel, profile.x(), profile.y(), profile.z(), Set.of(), (float)profile.yaw, (float)profile.pitch, true);
      }
      GameType gm = parseGameType(profile.gameMode);
      if (gm != null && target.gameMode() != gm) {
         target.setGameMode(gm);
      }
      if (runProfileActions && profile.actions != null && !profile.actions.isEmpty() && actor != null) {
         for (LoginAction act : profile.actions) {
            String cmd = act.toPlayerCommand(target.getGameProfile().name());
            if (cmd != null && !cmd.isBlank()) {
               CarpetBridge.executeCommandAs(srv, actor, cmd);
               fakeActiveAction.put(target.getUUID(), act.describeShort());
            }
         }
      }
   }

   private static void applyPostSpawnActions(
      MinecraftServer srv, ServerPlayer actor, ServerPlayer spawned, FakePlayerProfile profile, boolean runProfileActions
   ) {
      if (runProfileActions && profile.actions != null && actor != null) {
         for (LoginAction action : profile.actions) {
            String actCmd = action.toPlayerCommand(profile.id);
            if (actCmd != null && !actCmd.isBlank()) {
               CarpetBridge.executeCommandAs(srv, actor, actCmd);
               fakeActiveAction.put(spawned.getUUID(), action.describeShort());
            }
         }
      }
   }

   private static void handleVerifyInventory(ServerPlayer viewer, UUID targetUuid) {
      if (server == null) {
         return;
      }
      ServerPlayer target = server.getPlayerList().getPlayer(targetUuid);
      if (target != null && CarpetBridge.isFakePlayer(target) && target.isAlive()) {
         String dim = target.level().dimension().identifier().toString();
         ServerPlayNetworking.send(
            viewer,
            new FpmPayloads.VerifyInventoryResultS2CPayload(targetUuid, true, dim, target.getX(), target.getY(), target.getZ(), "校验通过")
         );
         return;
      }
      if (state != null) {
         FakePlayerProfile prof = state.findProfileByUuid(targetUuid.toString());
         if (prof != null) {
            ServerPlayNetworking.send(
               viewer,
               new FpmPayloads.VerifyInventoryResultS2CPayload(targetUuid, true, prof.dimension, prof.x(), prof.y(), prof.z(), "离线存档")
            );
            return;
         }
      }
      ServerPlayNetworking.send(
         viewer,
         new FpmPayloads.VerifyInventoryResultS2CPayload(targetUuid, false, "", 0.0, 0.0, 0.0, "假人已召回或 UUID 不匹配")
      );
   }

   public static OptionalInt openOfflineFakeInventory(final ServerPlayer viewer, final FakePlayerProfile profile, String sourceLabel) {
      if (server == null || viewer == null || profile == null) {
         return OptionalInt.empty();
      }
      UUID targetUuid = OfflineFakeInventoryStorage.resolveTargetUuid(server, profile);
      final OfflineFakeInventoryStorage.OfflineSession session = OfflineFakeInventoryStorage.load(server, targetUuid, profile.id);
      final FakeInventoryOpenData data = new FakeInventoryOpenData(
         targetUuid,
         profile.id,
         profile.getDisplayResolved(),
         sourceLabel,
         "离线存档",
         profile.dimension,
         profile.x(),
         profile.y(),
         profile.z(),
         ModCompat.isQuickShulkerLoaded()
      );

      ExtendedScreenHandlerFactory<FakeInventoryOpenData> provider = new ExtendedScreenHandlerFactory<>() {
         @Override
         public FakeInventoryOpenData getScreenOpeningData(ServerPlayer player) {
            return data;
         }

         @Override
         public Component getDisplayName() {
            return Component.literal("假人背包 (休眠) · " + data.displayName());
         }

         @Override
         public AbstractContainerMenu createMenu(int syncId, Inventory viewerInv, Player player) {
            return new FakeInventoryMenu(
               syncId,
               viewerInv,
               session.inventoryContainer,
               session.enderChestContainer,
               viewer.getEnderChestInventory(),
               null,
               session.getSelectedHotbar(),
               session::setSelectedHotbar,
               session::save,
               data,
               clientDefaultFakeEnderPrefs.getOrDefault(viewer.getUUID(), false),
               clientDefaultViewerEnderPrefs.getOrDefault(viewer.getUUID(), false)
            );
         }
      };

      openingFpmMenu.set(true);
      try {
         OptionalInt res = viewer.openMenu(provider);
         if (res.isPresent()) {
            FakePlayerHubApi.fireInventoryOpened(server, viewer, targetUuid, profile.id, true);
            sendFeedback(viewer, "openInventory", true, "已打开休眠假人 " + data.displayName() + " 的离线背包");
         }
         return res;
      } finally {
         openingFpmMenu.set(false);
      }
   }

   public static OptionalInt openFakeInventory(final ServerPlayer viewer, final ServerPlayer target, String sourceLabel) {
      String targetName = target.getGameProfile().name();
      String displayName = targetName;
      if (state != null) {
         FakePlayerProfile prof = state.findProfileByUuid(target.getUUID().toString());
         if (prof == null) {
            prof = state.findProfileById(targetName);
         }
         if (prof != null) {
            displayName = prof.getDisplayResolved();
         }
      }

      String dim = target.level().dimension().identifier().toString();
      final FakeInventoryOpenData data = new FakeInventoryOpenData(
         target.getUUID(),
         targetName,
         displayName,
         sourceLabel,
         "UUID 已锁定",
         dim,
         target.getX(),
         target.getY(),
         target.getZ(),
         ModCompat.isQuickShulkerLoaded()
      );
      ExtendedScreenHandlerFactory<FakeInventoryOpenData> provider = new ExtendedScreenHandlerFactory<>() {
         @Override
         public FakeInventoryOpenData getScreenOpeningData(ServerPlayer player) {
            return data;
         }

         @Override
         public Component getDisplayName() {
            return Component.literal("假人背包 · " + data.displayName());
         }

         @Override
         public AbstractContainerMenu createMenu(int syncId, Inventory viewerInv, Player player) {
            return new FakeInventoryMenu(
               syncId,
               viewerInv,
               target.getInventory(),
               target.getEnderChestInventory(),
               viewer.getEnderChestInventory(),
               target,
               data,
               clientDefaultFakeEnderPrefs.getOrDefault(viewer.getUUID(), false),
               clientDefaultViewerEnderPrefs.getOrDefault(viewer.getUUID(), false)
            );
         }
      };

      openingFpmMenu.set(true);
      try {
         OptionalInt res = viewer.openMenu(provider);
         if (res.isPresent()) {
            FakePlayerHubApi.fireInventoryOpened(server, viewer, target.getUUID(), targetName, false);
            sendFeedback(viewer, "openInventory", true, "已打开假人 " + data.displayName() + " 的背包 (" + sourceLabel + ")");
         }
         return res;
      } finally {
         openingFpmMenu.set(false);
      }
   }

   public static InterceptMatch tryMatchInterceptableFakePlayer(ServerPlayer viewer, MenuProvider provider) {
      if (server == null || viewer == null || provider == null) {
         return null;
      }
      if (isOpeningOwnMenu() || isBypassingIntercept()) {
         return null;
      }
      if (!isInterceptEnabledFor(viewer)) {
         return null;
      }
      if (!ServerPlayNetworking.canSend(viewer, FpmPayloads.SyncS2CPayload.TYPE)) {
         return null;
      }
      if (provider instanceof BlockEntity) {
         return null;
      }

      String providerClass = provider.getClass().getName();
      String providerClassLower = providerClass.toLowerCase(Locale.ROOT);
      if (isExcludedMenuClass(providerClassLower)) {
         return null;
      }

      MenuConstructor ctor = extractSimpleMenuConstructor(provider);
      String ctorClass = ctor != null ? ctor.getClass().getName() : "";
      String ctorClassLower = ctorClass.toLowerCase(Locale.ROOT);
      if (isExcludedMenuClass(ctorClassLower)) {
         return null;
      }

      if (ctorClassLower.startsWith("boat.carpetorgaddition.") || providerClassLower.startsWith("boat.carpetorgaddition.")) {
         if (capturesShulkerOrOfflineObject(ctor) || capturesShulkerOrOfflineObject(provider)) {
            return null;
         }
         ServerPlayer target = extractOnlineFakePlayerFromObject(ctor != null ? ctor : provider, 0);
         if (target != null) {
            boolean isEnder = capturesEnderChestType(ctor != null ? ctor : provider);
            return new InterceptMatch(target, isEnder ? "Carpet Org · 末影箱" : "Carpet Org · 背包");
         }
         return null;
      }

      if (ctorClassLower.startsWith("dev.dubhe.gugle.carpet.") || providerClassLower.startsWith("dev.dubhe.gugle.carpet.")) {
         ServerPlayer target = extractOnlineFakePlayerFromObject(ctor != null ? ctor : provider, 0);
         if (target != null) {
            String trKey = extractTranslationKey(provider.getDisplayName());
            String label = trKey.contains("ender_chest") ? "GCA · 末影箱" : "GCA · 背包";
            return new InterceptMatch(target, label);
         }
         return null;
      }

      boolean looksLikeFakeMenu = providerClassLower.contains("carpet")
         || providerClassLower.contains("fakeplayer")
         || providerClassLower.contains("playerinventory")
         || ctorClassLower.contains("carpet")
         || ctorClassLower.contains("fakeplayer")
         || ctorClassLower.contains("playerinventory");

      if (looksLikeFakeMenu) {
         if (capturesShulkerOrOfflineObject(ctor) || capturesShulkerOrOfflineObject(provider)) {
            return null;
         }
         ServerPlayer direct = extractOnlineFakePlayerFromObject(ctor != null ? ctor : provider, 0);
         if (direct != null) {
            return new InterceptMatch(direct, "Carpet 附属 · 背包");
         }
      }

      if (capturesShulkerOrOfflineObject(ctor) || capturesShulkerOrOfflineObject(provider)) {
         return null;
      }

      Component displayComp = provider.getDisplayName();
      String title = displayComp != null ? displayComp.getString() : "";
      String titleLower = title.toLowerCase(Locale.ROOT);
      String trKey = extractTranslationKey(displayComp);
      boolean titleHintsFakeInv = looksLikeFakeMenu
         || trKey.startsWith("gca.player.")
         || trKey.contains("fakeplayer")
         || titleLower.contains("inventory")
         || titleLower.contains("ender chest")
         || title.contains("背包")
         || title.contains("物品栏")
         || title.contains("末影箱");

      if (!titleHintsFakeInv || titleLower.contains("shulker") || title.contains("潜影盒")) {
         return null;
      }

      ServerPlayer matched = matchSingleOnlineFakePlayerInText(title, displayComp);
      if (matched != null) {
         return new InterceptMatch(matched, title.isBlank() ? "假人背包接管" : title);
      }

      return null;
   }

   private static boolean isExcludedMenuClass(String classNameLower) {
      if (classNameLower == null || classNameLower.isEmpty()) {
         return false;
      }
      return classNameLower.contains("quickshulker")
         || classNameLower.contains("kyrptonaught")
         || classNameLower.contains("shulker")
         || classNameLower.contains("offlineplayer")
         || classNameLower.contains("containercomponent")
         || classNameLower.contains("itemstackinventory")
         || classNameLower.contains("enderchestblock")
         || classNameLower.contains("craftingmenu")
         || classNameLower.contains("anvilmenu")
         || classNameLower.contains("merchant");
   }

   private static MenuConstructor extractSimpleMenuConstructor(MenuProvider provider) {
      if (!(provider instanceof SimpleMenuProvider)) {
         return null;
      }
      try {
         if (!simpleMenuConstructorLookedUp) {
            simpleMenuConstructorLookedUp = true;
            for (Field f : SimpleMenuProvider.class.getDeclaredFields()) {
               if (MenuConstructor.class.isAssignableFrom(f.getType())) {
                  f.setAccessible(true);
                  simpleMenuConstructorField = f;
                  break;
               }
            }
         }
         if (simpleMenuConstructorField != null) {
            return (MenuConstructor)simpleMenuConstructorField.get(provider);
         }
      } catch (Exception e) {
         FakePlayerManagerMod.LOGGER.debug("SimpleMenuProvider reflection skipped: {}", e.getMessage());
      }
      return null;
   }

   private static boolean capturesShulkerOrOfflineObject(Object obj) {
      if (obj == null) {
         return false;
      }
      try {
         for (Field f : obj.getClass().getDeclaredFields()) {
            f.setAccessible(true);
            Object val = f.get(obj);
            if (val == null) {
               continue;
            }
            if (val instanceof ItemStack || val instanceof BlockEntity) {
               return true;
            }
            String cls = val.getClass().getName().toLowerCase(Locale.ROOT);
            if (isExcludedMenuClass(cls)) {
               return true;
            }
         }
      } catch (Exception ignored) {
      }
      return false;
   }

   private static boolean capturesEnderChestType(Object obj) {
      if (obj == null) {
         return false;
      }
      try {
         for (Field f : obj.getClass().getDeclaredFields()) {
            f.setAccessible(true);
            Object val = f.get(obj);
            if (val instanceof Enum<?> e && e.name().toUpperCase(Locale.ROOT).contains("ENDER")) {
               return true;
            }
         }
      } catch (Exception ignored) {
      }
      return false;
   }

   private static ServerPlayer extractOnlineFakePlayerFromObject(Object obj, int depth) {
      if (obj == null || depth > 2 || server == null) {
         return null;
      }
      if (obj instanceof ServerPlayer sp) {
         return CarpetBridge.isFakePlayer(sp) ? sp : null;
      }
      if (obj instanceof GameProfile gp) {
         ServerPlayer sp = server.getPlayerList().getPlayer(gp.id());
         return (sp != null && CarpetBridge.isFakePlayer(sp)) ? sp : null;
      }

      try {
         try {
            Method getProfile = obj.getClass().getMethod("getGameProfile");
            Object gpObj = getProfile.invoke(obj);
            if (gpObj instanceof GameProfile gp) {
               ServerPlayer sp = server.getPlayerList().getPlayer(gp.id());
               return (sp != null && CarpetBridge.isFakePlayer(sp)) ? sp : null;
            }
         } catch (NoSuchMethodException ignored) {
         }

         for (Class<?> cls = obj.getClass(); cls != null && cls != Object.class; cls = cls.getSuperclass()) {
            for (Field f : cls.getDeclaredFields()) {
               if (java.lang.reflect.Modifier.isStatic(f.getModifiers())) {
                  continue;
               }
               f.setAccessible(true);
               Object val = f.get(obj);
               if (val == null || val == obj) {
                  continue;
               }
               if (val instanceof ServerPlayer sp) {
                  if (CarpetBridge.isFakePlayer(sp)) {
                     return sp;
                  }
               } else if (val instanceof GameProfile gp) {
                  ServerPlayer sp = server.getPlayerList().getPlayer(gp.id());
                  if (sp != null && CarpetBridge.isFakePlayer(sp)) {
                     return sp;
                  }
               } else if (depth < 2 && !(val instanceof String) && !(val instanceof Number) && !(val instanceof Boolean) && !(val instanceof Container)) {
                  String vc = val.getClass().getName().toLowerCase(Locale.ROOT);
                  if (vc.contains("carpet") || vc.contains("gca") || vc.contains("accessor") || vc.contains("fake")) {
                     ServerPlayer nested = extractOnlineFakePlayerFromObject(val, depth + 1);
                     if (nested != null) {
                        return nested;
                     }
                  }
               }
            }
         }
      } catch (Exception ignored) {
      }
      return null;
   }

   private static String extractTranslationKey(Component comp) {
      if (comp == null) {
         return "";
      }
      ComponentContents contents = comp.getContents();
      if (contents instanceof TranslatableContents tc) {
         return tc.getKey();
      }
      for (Component sibling : comp.getSiblings()) {
         String k = extractTranslationKey(sibling);
         if (!k.isEmpty()) {
            return k;
         }
      }
      return "";
   }

   private static ServerPlayer matchSingleOnlineFakePlayerInText(String title, Component comp) {
      if (comp != null && comp.getContents() instanceof TranslatableContents tc) {
         for (Object arg : tc.getArgs()) {
            String argText = arg instanceof Component c ? c.getString() : String.valueOf(arg);
            for (ServerPlayer candidate : server.getPlayerList().getPlayers()) {
               if (CarpetBridge.isFakePlayer(candidate)) {
                  String name = candidate.getGameProfile().name();
                  if (argText.equalsIgnoreCase(name) || matchesWordBoundary(argText, name)) {
                     return candidate;
                  }
               }
            }
         }
      }

      if (title == null || title.isBlank()) {
         return null;
      }

      List<ServerPlayer> boundaryMatches = new ArrayList<>();
      for (ServerPlayer candidate : server.getPlayerList().getPlayers()) {
         if (CarpetBridge.isFakePlayer(candidate)) {
            String name = candidate.getGameProfile().name();
            if (matchesWordBoundary(title, name)) {
               boundaryMatches.add(candidate);
            }
         }
      }
      return boundaryMatches.size() == 1 ? boundaryMatches.get(0) : null;
   }

   public static boolean matchesWordBoundary(String text, String playerName) {
      if (text == null || playerName == null || playerName.isBlank()) {
         return false;
      }
      String regex = "(?<![A-Za-z0-9_])" + Pattern.quote(playerName) + "(?![A-Za-z0-9_])";
      return Pattern.compile(regex, Pattern.CASE_INSENSITIVE).matcher(text).find();
   }

   public static void broadcastFullSync() {
      if (server == null || state == null) {
         return;
      }
      for (ServerPlayer p : server.getPlayerList().getPlayers()) {
         if (!CarpetBridge.isFakePlayer(p) && ServerPlayNetworking.canSend(p, FpmPayloads.SyncS2CPayload.TYPE)) {
            sendFullSyncTo(p);
         }
      }
   }

   public static void sendFullSyncTo(ServerPlayer viewer) {
      if (server == null || state == null) {
         return;
      }
      if (!ServerPlayNetworking.canSend(viewer, FpmPayloads.SyncS2CPayload.TYPE)) {
         return;
      }
      FpmSyncSnapshot snap = new FpmSyncSnapshot();
      snap.revision = state.getRevision();
      snap.carpetInstalled = ModCompat.isCarpetLoaded();
      snap.detectedMods = ModCompat.collectDetectedMods();
      snap.dimensions = collectDimensions(server);
      snap.nextNumericId = state.getNextNumericId();
      snap.settings = state.getSettings();
      snap.names = state.getNamesSnapshot();
      snap.profiles = state.getProfilesSnapshot();
      snap.online = collectOnlineFakePlayers(server);
      snap.quickActions = state.getQuickActionsForPlayer(viewer.getUUID().toString());
      snap.recentAudit = state.getRecentAudit(20);
      snap.viewerPermissionLevel = getPermissionLevel(viewer);
      snap.canUsePlayerCommand = canOperateFakePlayers(viewer);
      snap.canModifyCarpetRules = CarpetRuleBridge.canModifyCarpetRules(server, viewer);
      snap.carpetRules = CarpetRuleBridge.collectStatuses();
      snap.workflows = state.getWorkflowsSnapshot();
      snap.workflowStatuses = WorkflowEngine.collectStatuses();
      lastSyncedPermHash.put(viewer.getUUID(), (snap.viewerPermissionLevel << 1) | (snap.canUsePlayerCommand ? 1 : 0));
      String json = FpmGson.COMPACT.toJson(snap);
      ServerPlayNetworking.send(viewer, new FpmPayloads.SyncS2CPayload(json, true));
   }

   private static List<String> collectDimensions(MinecraftServer srv) {
      Set<String> dims = new LinkedHashSet<>();
      dims.add("minecraft:overworld");
      dims.add("minecraft:the_nether");
      dims.add("minecraft:the_end");
      for (ServerLevel lvl : srv.getAllLevels()) {
         dims.add(lvl.dimension().identifier().toString());
      }
      return new ArrayList<>(dims);
   }

   private static List<OnlineFakePlayerInfo> collectOnlineFakePlayers(MinecraftServer srv) {
      List<OnlineFakePlayerInfo> list = new ArrayList<>();
      for (ServerPlayer p : srv.getPlayerList().getPlayers()) {
         if (!CarpetBridge.isFakePlayer(p) || p.isRemoved()) {
            continue;
         }
         OnlineFakePlayerInfo info = new OnlineFakePlayerInfo();
         info.uuid = p.getUUID().toString();
         info.id = p.getGameProfile().name();
         if (state != null) {
            FakePlayerProfile prof = state.findProfileByUuid(info.uuid);
            if (prof == null) {
               prof = state.findProfileById(info.id);
            }
            if (prof != null) {
               info.numericId = prof.numericId;
               info.display = prof.display;
               info.category = prof.category != null ? prof.category : "";
            }
         }
         info.dimension = p.level().dimension().identifier().toString();
         info.x = p.getX();
         info.y = p.getY();
         info.z = p.getZ();
         info.yaw = normalizeYaw(p.getYRot());
         info.pitch = Math.max(-90.0, Math.min(90.0, p.getXRot()));
         info.health = p.getHealth();
         info.maxHealth = p.getMaxHealth();
         info.food = p.getFoodData().getFoodLevel();
         info.gameMode = p.gameMode().getSerializedName();
         info.activeAction = fakeActiveAction.getOrDefault(p.getUUID(), "待机");
         info.onlineSince = fakeOnlineSince.computeIfAbsent(p.getUUID(), k -> Instant.now().getEpochSecond());
         info.positionKnown = true;
         list.add(info);
      }
      return list;
   }

   private static double normalizeYaw(float raw) {
      double y = raw % 360.0;
      if (y >= 180.0) {
         y -= 360.0;
      }
      if (y < -180.0) {
         y += 360.0;
      }
      return y;
   }

   private static ServerPlayer findOnlineFakePlayerByName(MinecraftServer srv, String name) {
      if (name == null || srv == null) {
         return null;
      }
      for (ServerPlayer p : srv.getPlayerList().getPlayers()) {
         if (CarpetBridge.isFakePlayer(p) && !p.isRemoved() && p.getGameProfile().name().equalsIgnoreCase(name)) {
            return p;
         }
      }
      return null;
   }

   static ServerLevel findLevelByIdPublic(MinecraftServer srv, String dimId) {
      return findLevelById(srv, dimId);
   }

   static void broadcastRedstoneProbePublic(RedstoneProbeInfo probe) {
      if (server == null || probe == null) {
         return;
      }
      String json = FpmGson.COMPACT.toJson(List.of(probe));
      FpmPayloads.RedstoneProbeS2CPayload payload = new FpmPayloads.RedstoneProbeS2CPayload(json);
      for (ServerPlayer p : server.getPlayerList().getPlayers()) {
         if (!CarpetBridge.isFakePlayer(p) && ServerPlayNetworking.canSend(p, FpmPayloads.RedstoneProbeS2CPayload.TYPE)) {
            ServerPlayNetworking.send(p, payload);
         }
      }
   }

   private static ServerLevel findLevelById(MinecraftServer srv, String dimId) {
      if (dimId != null && !dimId.isBlank()) {
         Identifier id = Identifier.tryParse(dimId);
         if (id != null) {
            for (ServerLevel lvl : srv.getAllLevels()) {
               if (lvl.dimension().identifier().equals(id)) {
                  return lvl;
               }
            }
         }
      }
      return srv.overworld();
   }

   private static GameType parseGameType(String mode) {
      if (mode == null) {
         return GameType.SURVIVAL;
      }
      return switch (mode.toLowerCase(Locale.ROOT)) {
         case "creative" -> GameType.CREATIVE;
         case "adventure" -> GameType.ADVENTURE;
         case "spectator" -> GameType.SPECTATOR;
         default -> GameType.SURVIVAL;
      };
   }

   public static List<OnlineFakePlayerInfo> collectOnlineFakePlayersPublic(MinecraftServer srv) {
      return srv == null ? List.of() : collectOnlineFakePlayers(srv);
   }

   public static List<FakePlayerProfile> getSavedProfilesPublic() {
      return state == null ? List.of() : state.getProfilesSnapshot();
   }

   public static FakePlayerProfile findProfileByIdPublic(String id) {
      return state == null ? null : state.findProfileById(id);
   }

   static ServerPlayer findOnlineFakePlayerByNamePublic(MinecraftServer srv, String name) {
      return findOnlineFakePlayerByName(srv, name);
   }

   static void setFakeActiveActionPublic(UUID uuid, String action) {
      if (uuid != null && action != null) {
         fakeActiveAction.put(uuid, action);
      }
   }

   static void triggerFastSyncBurst() {
      fastSyncBurstTicks = 20;
   }

   static void sendFeedbackPublic(ServerPlayer player, String category, boolean success, String msg) {
      sendFeedback(player, category, success, msg);
   }

   private static void sendFeedback(ServerPlayer player, String category, boolean success, String msg) {
      if (ServerPlayNetworking.canSend(player, FpmPayloads.ActionFeedbackS2CPayload.TYPE)) {
         ServerPlayNetworking.send(player, new FpmPayloads.ActionFeedbackS2CPayload(category, success, msg));
      } else {
         player.sendSystemMessage(Component.literal("[假人综合管理中枢] " + msg));
      }
   }
}
