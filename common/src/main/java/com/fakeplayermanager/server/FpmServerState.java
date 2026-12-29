package com.fakeplayermanager.server;

import com.fakeplayermanager.FakePlayerManagerMod;
import com.fakeplayermanager.model.AuditEntry;
import com.fakeplayermanager.model.FakePlayerProfile;
import com.fakeplayermanager.model.FakeWorkflow;
import com.fakeplayermanager.model.FpmGson;
import com.fakeplayermanager.model.NameMappingEntry;
import com.fakeplayermanager.model.QuickActionEntry;
import com.fakeplayermanager.model.ServerSettingsData;
import com.google.gson.reflect.TypeToken;
import java.io.IOException;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.Map.Entry;

public class FpmServerState {
   private static final int MAX_AUDIT_ENTRIES = 200;
   private final Path dataDir;
   private long revision = 1L;
   private int nextNumericId = 1;
   private ServerSettingsData settings = new ServerSettingsData();
   private final Map<String, NameMappingEntry> names = new LinkedHashMap<>();
   private final Map<String, FakePlayerProfile> profilesById = new LinkedHashMap<>();
   private final Map<String, List<QuickActionEntry>> quickActionsByPlayer = new LinkedHashMap<>();
   private final Map<String, FakeWorkflow> workflowsById = new LinkedHashMap<>();
   private final List<AuditEntry> audit = new ArrayList<>();

   public FpmServerState(Path worldRoot) {
      this.dataDir = worldRoot.resolve("fakeplayer-manager");
      this.loadAll();
   }

   public synchronized long getRevision() {
      return this.revision;
   }

   public synchronized int getNextNumericId() {
      return this.nextNumericId;
   }

   public synchronized ServerSettingsData getSettings() {
      return this.settings.copy();
   }

   public synchronized Map<String, NameMappingEntry> getNamesSnapshot() {
      Map<String, NameMappingEntry> copy = new LinkedHashMap<>();
      this.names.forEach((k, v) -> copy.put(k, new NameMappingEntry(v.display, v.id)));
      return copy;
   }

   public synchronized List<FakePlayerProfile> getProfilesSnapshot() {
      List<FakePlayerProfile> list = new ArrayList<>(this.profilesById.size());

      for (FakePlayerProfile p : this.profilesById.values()) {
         list.add(p.copy());
      }

      return list;
   }

   public synchronized FakePlayerProfile findProfileById(String id) {
      if (id == null) {
         return null;
      } else {
         for (FakePlayerProfile p : this.profilesById.values()) {
            if (p.id.equalsIgnoreCase(id)) {
               return p.copy();
            }
         }

         return null;
      }
   }

   public synchronized FakePlayerProfile findProfileByUuid(String uuid) {
      if (uuid == null) {
         return null;
      } else {
         for (FakePlayerProfile p : this.profilesById.values()) {
            if (uuid.equalsIgnoreCase(p.uuid)) {
               return p.copy();
            }
         }

         return null;
      }
   }

   public synchronized List<FakeWorkflow> getWorkflowsSnapshot() {
      List<FakeWorkflow> list = new ArrayList<>(this.workflowsById.size());
      for (FakeWorkflow w : this.workflowsById.values()) {
         list.add(w.copy());
      }
      return list;
   }

   public synchronized FakeWorkflow findWorkflowById(String id) {
      if (id == null || id.isBlank()) {
         return null;
      }
      FakeWorkflow w = this.workflowsById.get(id);
      return w != null ? w.copy() : null;
   }

   public synchronized FakeWorkflow saveWorkflow(FakeWorkflow incoming, String actorUuid, String actorName) {
      if (incoming == null) {
         return null;
      }
      FakeWorkflow toStore = incoming.copy();
      if (toStore.id == null || toStore.id.isBlank()) {
         toStore.id = UUID.randomUUID().toString().substring(0, 8);
      }
      if (toStore.name == null || toStore.name.isBlank()) {
         toStore.name = "未命名工作区";
      }
      toStore.updatedAt = Instant.now().getEpochSecond();
      if (toStore.owner == null || toStore.owner.isBlank()) {
         toStore.owner = actorUuid;
      }
      boolean existed = this.workflowsById.containsKey(toStore.id);
      this.workflowsById.put(toStore.id, toStore);
      this.addAuditInternal(actorUuid, actorName, existed ? "workflow.update" : "workflow.create", toStore.name,
         "开机 " + toStore.startupSteps.size() + " 步 / 关机 " + toStore.shutdownSteps.size() + " 步");
      this.revision++;
      this.saveWorkflows();
      return toStore.copy();
   }

   public synchronized boolean reorderWorkflows(List<String> orderedIds) {
      if (orderedIds == null || orderedIds.isEmpty()) {
         return false;
      }
      Map<String, FakeWorkflow> rebuilt = new LinkedHashMap<>();
      for (String id : orderedIds) {
         if (id != null && this.workflowsById.containsKey(id)) {
            rebuilt.put(id, this.workflowsById.get(id));
         }
      }
      for (Entry<String, FakeWorkflow> e : this.workflowsById.entrySet()) {
         rebuilt.putIfAbsent(e.getKey(), e.getValue());
      }
      this.workflowsById.clear();
      this.workflowsById.putAll(rebuilt);
      this.revision++;
      this.saveWorkflows();
      return true;
   }

   public synchronized FakeWorkflow deleteWorkflow(String id, String actorUuid, String actorName) {
      if (id == null || id.isBlank()) {
         return null;
      }
      FakeWorkflow removed = this.workflowsById.remove(id);
      if (removed == null) {
         return null;
      }
      this.addAuditInternal(actorUuid, actorName, "workflow.delete", removed.name, "删除假人工作区");
      this.revision++;
      this.saveWorkflows();
      return removed.copy();
   }

   public synchronized List<AuditEntry> getRecentAudit(int limit) {
      int start = Math.max(0, this.audit.size() - limit);
      return new ArrayList<>(this.audit.subList(start, this.audit.size()));
   }

   public synchronized List<QuickActionEntry> getQuickActionsForPlayer(String playerUuid) {
      List<QuickActionEntry> list = this.quickActionsByPlayer.get(playerUuid);
      if (list == null) {
         list = QuickActionEntry.createDefaults();
         this.quickActionsByPlayer.put(playerUuid, list);
         this.saveQuickActions();
      }

      List<QuickActionEntry> copy = new ArrayList<>(list.size());
      for (QuickActionEntry e : list) {
         QuickActionEntry c = e.copy();
         c.label = c.getChineseLabel();
         if (c.noteAuto || c.note == null || c.note.isBlank()) {
            c.note = QuickActionEntry.generateAutoNote(c.cmd, c.mode, c.ticks);
         }
         copy.add(c);
      }
      return copy;
   }

   public synchronized void saveQuickActionsForPlayer(String playerUuid, List<QuickActionEntry> entries) {
      List<QuickActionEntry> clean = new ArrayList<>();
      if (entries != null) {
         int order = 0;

         for (QuickActionEntry e : entries) {
            QuickActionEntry c = e.copy();
            c.order = order++;
            if (c.noteAuto) {
               c.note = QuickActionEntry.generateAutoNote(c.cmd, c.mode, c.ticks);
            }

            clean.add(c);
         }
      }

      this.quickActionsByPlayer.put(playerUuid, clean);
      this.revision++;
      this.saveQuickActions();
   }

   public synchronized void updateSettings(boolean allowCreative, String actorUuid, String actorName) {
      this.settings.allowCreativeFakePlayers = allowCreative;
      this.addAuditInternal(actorUuid, actorName, "settings.update", "server", "allowCreative=" + allowCreative);
      this.revision++;
      this.saveSettings();
      this.saveProfiles();
   }

   public synchronized FpmServerState.SaveOutcome saveProfile(FakePlayerProfile incoming, String mode, String actorUuid, String actorName) {
      String appliedMode = mode != null && !mode.isBlank() ? mode : "full";
      FakePlayerProfile existing = null;
      String existingKey = null;

      for (Entry<String, FakePlayerProfile> entry : this.profilesById.entrySet()) {
         if (entry.getValue().id.equalsIgnoreCase(incoming.id)) {
            existing = entry.getValue();
            existingKey = entry.getKey();
            break;
         }
      }

      FakePlayerProfile toStore = incoming.copy();
      long now = Instant.now().getEpochSecond();
      toStore.savedAt = now;
      if (toStore.owner == null || toStore.owner.isBlank()) {
         toStore.owner = actorUuid;
      }

      boolean existed = existing != null;
      if (existed && "save_as_new".equals(appliedMode)) {
         int newNum = this.allocateNumericId();
         toStore.numericId = newNum;
         toStore.id = this.ensureUniqueId(incoming.id, newNum);
         toStore.uuid = FakePlayerProfile.offlineUuidForName(toStore.id).toString();
         this.profilesById.put(toStore.id.toLowerCase(Locale.ROOT), toStore);
         this.updateNameMappingInternal(toStore);
         this.addAuditInternal(actorUuid, actorName, "profile.save_as_new", toStore.id, "另存为新档案 #" + newNum);
      } else if (existed) {
         toStore.numericId = existing.numericId > 0 ? existing.numericId : this.allocateNumericId();
         if (toStore.uuid == null || toStore.uuid.isBlank()) {
            toStore.uuid = existing.uuid != null && !existing.uuid.isBlank() ? existing.uuid : FakePlayerProfile.offlineUuidForName(toStore.id).toString();
         }

         // Preserve existing insertion order in LinkedHashMap when overwriting
         String newKey = toStore.id.toLowerCase(Locale.ROOT);
         if (newKey.equals(existingKey)) {
            this.profilesById.put(newKey, toStore);
         } else {
            Map<String, FakePlayerProfile> rebuilt = new LinkedHashMap<>();
            for (Entry<String, FakePlayerProfile> entry : this.profilesById.entrySet()) {
               if (entry.getKey().equals(existingKey)) {
                  rebuilt.put(newKey, toStore);
               } else {
                  rebuilt.put(entry.getKey(), entry.getValue());
               }
            }
            this.profilesById.clear();
            this.profilesById.putAll(rebuilt);
         }
         this.updateNameMappingInternal(toStore);
         this.addAuditInternal(
            actorUuid,
            actorName,
            "full".equals(appliedMode) ? "profile.overwrite" : "profile.overwrite_only",
            toStore.id,
            "full".equals(appliedMode) ? "完整覆盖档案与在线配置" : "仅覆盖档案"
         );
      } else {
         toStore.numericId = toStore.numericId > 0 ? Math.max(toStore.numericId, this.allocateNumericId()) : this.allocateNumericId();
         if (toStore.id == null || toStore.id.isBlank()) {
            toStore.id = "Fake_" + toStore.numericId;
         }

         if (toStore.uuid == null || toStore.uuid.isBlank()) {
            toStore.uuid = FakePlayerProfile.offlineUuidForName(toStore.id).toString();
         }

         this.profilesById.put(toStore.id.toLowerCase(Locale.ROOT), toStore);
         this.updateNameMappingInternal(toStore);
         this.addAuditInternal(actorUuid, actorName, "profile.create", toStore.id, "创建档案 #" + toStore.numericId);
      }

      this.revision++;
      this.saveProfiles();
      this.saveNames();
      return new FpmServerState.SaveOutcome(toStore.copy(), existed, appliedMode);
   }

   public synchronized boolean reorderProfiles(List<String> orderedIds) {
      if (orderedIds == null || orderedIds.isEmpty()) {
         return false;
      }
      Map<String, FakePlayerProfile> rebuilt = new LinkedHashMap<>();
      for (String rawId : orderedIds) {
         if (rawId == null) {
            continue;
         }
         String key = rawId.toLowerCase(Locale.ROOT);
         FakePlayerProfile found = this.profilesById.get(key);
         if (found != null) {
            rebuilt.put(key, found);
         }
      }
      for (Entry<String, FakePlayerProfile> entry : this.profilesById.entrySet()) {
         rebuilt.putIfAbsent(entry.getKey(), entry.getValue());
      }
      this.profilesById.clear();
      this.profilesById.putAll(rebuilt);
      this.revision++;
      this.saveProfiles();
      return true;
   }

   public synchronized FakePlayerProfile deleteProfile(String profileId, boolean alsoKill, String actorUuid, String actorName) {
      if (profileId == null) {
         return null;
      } else {
         String key = null;
         FakePlayerProfile removed = null;

         for (Entry<String, FakePlayerProfile> entry : this.profilesById.entrySet()) {
            if (entry.getValue().id.equalsIgnoreCase(profileId)) {
               key = entry.getKey();
               removed = entry.getValue();
               break;
            }
         }

         if (key == null) {
            return null;
         } else {
            this.profilesById.remove(key);
            if (removed.uuid != null && !removed.uuid.isBlank()) {
               this.names.remove(removed.uuid);
            }

            this.addAuditInternal(actorUuid, actorName, "profile.delete", removed.id, alsoKill ? "删除档案并召回假人" : "仅删除档案");
            this.revision++;
            this.saveProfiles();
            this.saveNames();
            return removed.copy();
         }
      }
   }

   public synchronized void recordAudit(String actorUuid, String actorName, String action, String target, String detail) {
      this.addAuditInternal(actorUuid, actorName, action, target, detail);
      this.revision++;
      this.saveProfiles();
   }

   public synchronized void registerRuntimeNameIfMissing(UUID uuid, String gameName) {
      if (uuid != null && gameName != null) {
         FakePlayerProfile prof = this.findProfileById(gameName);
         if (prof != null && (prof.uuid == null || !prof.uuid.equalsIgnoreCase(uuid.toString()))) {
            String oldUuid = prof.uuid;
            FakePlayerProfile stored = this.profilesById.get(prof.id.toLowerCase(Locale.ROOT));
            if (stored != null) {
               stored.uuid = uuid.toString();
               if (oldUuid != null) {
                  this.names.remove(oldUuid);
               }

               this.updateNameMappingInternal(stored);
               this.saveProfiles();
               this.saveNames();
            }
         }
      }
   }

   private void updateNameMappingInternal(FakePlayerProfile profile) {
      if (profile.uuid != null && !profile.uuid.isBlank()) {
         this.names.put(profile.uuid, new NameMappingEntry(profile.getDisplayResolved(), profile.id));
      }
   }

   private int allocateNumericId() {
      return this.nextNumericId++;
   }

   private String ensureUniqueId(String baseId, int newNum) {
      String cleanBase = baseId != null && !baseId.isBlank() ? baseId.replaceAll("_\\d+$", "") : "Fake";
      String candidate = cleanBase + "_" + newNum;

      while (this.profilesById.containsKey(candidate.toLowerCase(Locale.ROOT))) {
         candidate = cleanBase + "_" + this.allocateNumericId();
      }

      return candidate;
   }

   private void addAuditInternal(String actorUuid, String actorName, String action, String target, String detail) {
      this.audit.add(new AuditEntry(Instant.now().getEpochSecond(), actorUuid, actorName, action, target, detail));

      while (this.audit.size() > MAX_AUDIT_ENTRIES) {
         this.audit.remove(0);
      }
   }

   private void loadAll() {
      try {
         Files.createDirectories(this.dataDir);
      } catch (IOException e) {
         FakePlayerManagerMod.LOGGER.error("Cannot create server data directory {}: {}", this.dataDir, e.getMessage());
         return;
      }

      Path settingsPath = this.dataDir.resolve("settings.json");
      if (Files.exists(settingsPath)) {
         try {
            String json = Files.readString(settingsPath, StandardCharsets.UTF_8);
            ServerSettingsData loaded = (ServerSettingsData)FpmGson.GSON.fromJson(json, ServerSettingsData.class);
            if (loaded != null) {
               this.settings = loaded;
            }
         } catch (Exception e) {
            FakePlayerManagerMod.LOGGER.warn("Failed to load settings.json: {}", e.getMessage());
         }
      }

      Path namesPath = this.dataDir.resolve("names.json");
      if (Files.exists(namesPath)) {
         try {
            String json = Files.readString(namesPath, StandardCharsets.UTF_8);
            Type t = new TypeToken<LinkedHashMap<String, NameMappingEntry>>() {}.getType();
            Map<String, NameMappingEntry> loaded = (Map<String, NameMappingEntry>)FpmGson.GSON.fromJson(json, t);
            if (loaded != null) {
               for (Entry<String, NameMappingEntry> e : loaded.entrySet()) {
                  NameMappingEntry nm = e.getValue();
                  if (nm != null && nm.display != null && nm.display.matches("\\(假人\\)\\d+")) {
                     nm.display = nm.display.replace("(假人)", "假人_");
                  }
               }
               this.names.putAll(loaded);
            }
         } catch (Exception e) {
            FakePlayerManagerMod.LOGGER.warn("Failed to load names.json: {}", e.getMessage());
         }
      }

      Path profilesPath = this.dataDir.resolve("profiles.json");
      if (Files.exists(profilesPath)) {
         try {
            String json = Files.readString(profilesPath, StandardCharsets.UTF_8);
            FpmServerState.ProfilesFile file = (FpmServerState.ProfilesFile)FpmGson.GSON.fromJson(json, FpmServerState.ProfilesFile.class);
            if (file != null) {
               this.nextNumericId = Math.max(1, file.nextNumericId);
               if (file.profiles != null) {
                  for (FakePlayerProfile p : file.profiles) {
                     if (p != null && p.id != null && !p.id.isBlank()) {
                        this.profilesById.put(p.id.toLowerCase(Locale.ROOT), p);
                        if (p.numericId >= this.nextNumericId) {
                           this.nextNumericId = p.numericId + 1;
                        }

                        this.updateNameMappingInternal(p);
                     }
                  }
               }

               if (file.audit != null) {
                  this.audit.addAll(file.audit);
               }
            }
         } catch (Exception e) {
            FakePlayerManagerMod.LOGGER.warn("Failed to load profiles.json: {}", e.getMessage());
         }
      }

      Path qaPath = this.dataDir.resolve("quick_actions.json");
      if (Files.exists(qaPath)) {
         try {
            String json = Files.readString(qaPath, StandardCharsets.UTF_8);
            Type t = new TypeToken<LinkedHashMap<String, List<QuickActionEntry>>>() {}.getType();
            Map<String, List<QuickActionEntry>> loaded = (Map<String, List<QuickActionEntry>>)FpmGson.GSON.fromJson(json, t);
            if (loaded != null) {
               this.quickActionsByPlayer.putAll(loaded);
            }
         } catch (Exception e) {
            FakePlayerManagerMod.LOGGER.warn("Failed to load quick_actions.json: {}", e.getMessage());
         }
      }

      Path wfPath = this.dataDir.resolve("workflows.json");
      if (Files.exists(wfPath)) {
         try {
            String json = Files.readString(wfPath, StandardCharsets.UTF_8);
            Type t = new TypeToken<List<FakeWorkflow>>() {}.getType();
            List<FakeWorkflow> loaded = (List<FakeWorkflow>)FpmGson.GSON.fromJson(json, t);
            if (loaded != null) {
               for (FakeWorkflow w : loaded) {
                  if (w != null && w.id != null && !w.id.isBlank()) {
                     this.workflowsById.put(w.id, w);
                  }
               }
            }
         } catch (Exception e) {
            FakePlayerManagerMod.LOGGER.warn("Failed to load workflows.json: {}", e.getMessage());
         }
      }
   }

   private void saveProfiles() {
      FpmServerState.ProfilesFile file = new FpmServerState.ProfilesFile();
      file.version = 4;
      file.nextNumericId = this.nextNumericId;
      file.profiles = new ArrayList<>(this.profilesById.values());
      file.audit = new ArrayList<>(this.audit);
      this.writeJson(this.dataDir.resolve("profiles.json"), file);
   }

   private void saveNames() {
      this.writeJson(this.dataDir.resolve("names.json"), this.names);
   }

   private void saveSettings() {
      this.writeJson(this.dataDir.resolve("settings.json"), this.settings);
   }

   private void saveQuickActions() {
      this.writeJson(this.dataDir.resolve("quick_actions.json"), this.quickActionsByPlayer);
   }

   private void saveWorkflows() {
      this.writeJson(this.dataDir.resolve("workflows.json"), new ArrayList<>(this.workflowsById.values()));
   }

   private void writeJson(Path path, Object data) {
      try {
         Files.createDirectories(this.dataDir);
         Path tmp = path.resolveSibling(path.getFileName() + ".tmp");
         Files.writeString(tmp, FpmGson.GSON.toJson(data), StandardCharsets.UTF_8);
         Files.move(tmp, path, StandardCopyOption.REPLACE_EXISTING);
      } catch (IOException e) {
         FakePlayerManagerMod.LOGGER.error("Failed to save {}: {}", path, e.getMessage());
      }
   }

   private static class ProfilesFile {
      int version = 4;
      int nextNumericId = 1;
      List<FakePlayerProfile> profiles = new ArrayList<>();
      List<AuditEntry> audit = new ArrayList<>();
   }

   public static record SaveOutcome(FakePlayerProfile saved, boolean existedBefore, String appliedMode) {
   }
}
