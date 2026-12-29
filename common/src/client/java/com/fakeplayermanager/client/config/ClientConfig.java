package com.fakeplayermanager.client.config;

import com.fakeplayermanager.FakePlayerManagerMod;
import com.fakeplayermanager.model.FakeWorkflow;
import com.fakeplayermanager.model.FpmGson;
import com.fakeplayermanager.model.FpmSyncSnapshot;
import com.fakeplayermanager.model.QuickActionEntry;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import net.fabricmc.loader.api.FabricLoader;

public class ClientConfig {
   public static final int CURRENT_CONFIG_VERSION = 14;
   private static final ExecutorService IO_EXECUTOR = Executors.newSingleThreadExecutor(r -> {
      Thread t = new Thread(r, "FPM-Config-IO");
      t.setDaemon(true);
      return t;
   });

   private static ClientConfig INSTANCE;
   public int version = CURRENT_CONFIG_VERSION;

   // Inventory takeover & general options
   public boolean interceptFakeInventory = true;
   public boolean mainButtonFollowsIntercept = true;
   public boolean rememberWindowState = true;
   public boolean pauseInSingleplayerOnOpen = false;
   public boolean workflowAutoSave = true;
   public boolean autoCloseOnWorkflowRun = false;
   public String sortOrder = "default";

   // Page size mode ("compact" | "standard" | "large") & width mode ("narrow" | "standard" | "wide")
   public String uiSizeMode = "standard";
   public String uiWidthMode = "standard";
   // Legacy field read-only for seamless migration from older configs (cleared after save)
   private Integer uiScalePercent = null;

   // Ender chest drawer position ("right" | "left_below_quick") & default open states
   public String enderDrawerPosition = "right";
   public boolean defaultOpenFakeEnderChest = false;
   public boolean defaultOpenViewerEnderChest = false;
   public boolean defaultOpenQuickDrawer = false;

   // Curated solid UI theme ID
   public String themeId = ThemeManager.DEFAULT_THEME_ID;

   // Streamlined feature module switches
   public boolean moduleControlPanel = true;
   public boolean moduleDimensionBar = true;
   public boolean moduleCategoryBar = true;
   public boolean moduleWorkflowStudio = true;
   public boolean moduleCarpetCommands = true;
   public boolean hideWorkflowGuidePopup = false;
   public boolean moduleFakeInventory = true;
   public boolean moduleEnderChestDrawer = true;
   public boolean moduleQuickActions = true;
   public boolean moduleBatchBar = true;
   public boolean tabChineseNamesEnabled = true;
   public boolean tabShowVitals = true;

   public ClientConfig.SilenceConfig silence = new ClientConfig.SilenceConfig();
   public List<QuickActionEntry> localQuickActions = QuickActionEntry.createDefaults();
   public List<FakeWorkflow> localWorkflows = new ArrayList<>();
   public List<String> hiddenFakeIds = new ArrayList<>();
   public FpmSyncSnapshot cachedSnapshot = null;

   public static Path configDir() {
      return FabricLoader.getInstance().getConfigDir().resolve("fakeplayer-manager");
   }

   public static Path configPath() {
      return configDir().resolve("client_config.json");
   }

   public static ClientConfig get() {
      if (INSTANCE == null) {
         load();
      }
      return INSTANCE;
   }

   public static void load() {
      Path path = configPath();
      if (Files.exists(path)) {
         try {
            String json = Files.readString(path, StandardCharsets.UTF_8);
            ClientConfig loaded = FpmGson.GSON.fromJson(json, ClientConfig.class);
            if (loaded != null) {
               if (loaded.silence == null) {
                  loaded.silence = new ClientConfig.SilenceConfig();
               }
               if (loaded.silence.types == null) {
                  loaded.silence.types = ClientConfig.SilenceConfig.defaultTypes();
               }
               for (Entry<String, Boolean> entry : ClientConfig.SilenceConfig.defaultTypes().entrySet()) {
                  loaded.silence.types.putIfAbsent(entry.getKey(), entry.getValue());
               }
               loaded.silence.types.put("error", false);

               if (loaded.localQuickActions == null) {
                  loaded.localQuickActions = QuickActionEntry.createDefaults();
               } else {
                  for (QuickActionEntry qa : loaded.localQuickActions) {
                     qa.label = qa.getChineseLabel();
                     if (qa.noteAuto || qa.note == null || qa.note.isBlank()) {
                        qa.note = QuickActionEntry.generateAutoNote(qa.cmd, qa.mode, qa.ticks);
                     }
                  }
               }
               if (loaded.localWorkflows == null) {
                  loaded.localWorkflows = new ArrayList<>();
               }
               if (loaded.hiddenFakeIds == null) {
                  loaded.hiddenFakeIds = new ArrayList<>();
               }

               boolean migrated = false;
               String migratedTheme = ThemeManager.migrateLegacyThemeId(loaded.themeId);
               if (!migratedTheme.equals(loaded.themeId)) {
                  loaded.themeId = migratedTheme;
                  migrated = true;
               }
               if (loaded.version < CURRENT_CONFIG_VERSION) {
                  if (loaded.uiScalePercent != null) {
                     int pct = loaded.uiScalePercent;
                     loaded.uiSizeMode = pct <= 92 ? "compact" : (pct >= 108 ? "large" : "standard");
                     loaded.uiScalePercent = null;
                  }
                  if (loaded.version < 13) {
                     loaded.pauseInSingleplayerOnOpen = false;
                     loaded.silence.types.put("openInventory", true);
                     loaded.silence.types.put("save", true);
                  }
                  loaded.silence.types.put("workflow", false);
                  loaded.version = CURRENT_CONFIG_VERSION;
                  migrated = true;
               }
               if (loaded.uiScalePercent != null) {
                  loaded.uiScalePercent = null;
                  migrated = true;
               }
               loaded.uiSizeMode = normalizeSizeMode(loaded.uiSizeMode);
               loaded.uiWidthMode = normalizeWidthMode(loaded.uiWidthMode);
               if (loaded.enderDrawerPosition == null || loaded.enderDrawerPosition.isBlank()) {
                  loaded.enderDrawerPosition = "right";
               }

               INSTANCE = loaded;
               if (migrated) {
                  save();
               }
               return;
            }
         } catch (Exception e) {
            FakePlayerManagerMod.LOGGER.warn("Failed to load client_config.json: {}", e.getMessage());
         }
      }

      INSTANCE = new ClientConfig();
      save();
   }

   public static void save() {
      ClientConfig cfg = INSTANCE;
      if (cfg == null) {
         return;
      }
      cfg.silence.types.put("error", false);
      cfg.uiSizeMode = normalizeSizeMode(cfg.uiSizeMode);
      cfg.uiWidthMode = normalizeWidthMode(cfg.uiWidthMode);
      cfg.uiScalePercent = null;
      final String serialized = FpmGson.GSON.toJson(cfg);
      IO_EXECUTOR.execute(() -> writeAtomic(configPath(), serialized));
   }

   public boolean isFakeHidden(String fakeId) {
      if (fakeId == null || fakeId.isBlank() || this.hiddenFakeIds == null || this.hiddenFakeIds.isEmpty()) {
         return false;
      }
      String norm = fakeId.trim().toLowerCase(java.util.Locale.ROOT);
      for (String id : this.hiddenFakeIds) {
         if (id != null && id.trim().toLowerCase(java.util.Locale.ROOT).equals(norm)) {
            return true;
         }
      }
      return false;
   }

   public void setFakeHidden(String fakeId, boolean hidden) {
      if (fakeId == null || fakeId.isBlank()) {
         return;
      }
      if (this.hiddenFakeIds == null) {
         this.hiddenFakeIds = new ArrayList<>();
      }
      String norm = fakeId.trim().toLowerCase(java.util.Locale.ROOT);
      this.hiddenFakeIds.removeIf(id -> id == null || id.trim().toLowerCase(java.util.Locale.ROOT).equals(norm));
      if (hidden) {
         this.hiddenFakeIds.add(norm);
      }
      save();
   }

   public float resolveUiScaleFactor() {
      return switch (normalizeSizeMode(this.uiSizeMode)) {
         case "compact" -> 0.85F;
         case "large" -> 1.15F;
         default -> 1.00F;
      };
   }

   public static String normalizeSizeMode(String raw) {
      if (raw == null) {
         return "standard";
      }
      return switch (raw.trim().toLowerCase()) {
         case "compact", "small" -> "compact";
         case "large", "big" -> "large";
         default -> "standard";
      };
   }

   public static String normalizeWidthMode(String raw) {
      if (raw == null) {
         return "standard";
      }
      return switch (raw.trim().toLowerCase()) {
         case "narrow" -> "narrow";
         case "wide" -> "wide";
         default -> "standard";
      };
   }

   public static String sizeModeLabel(String mode) {
      return switch (normalizeSizeMode(mode)) {
         case "compact" -> "小巧";
         case "large" -> "放大";
         default -> "标准";
      };
   }

   public static String widthModeLabel(String mode) {
      return switch (normalizeWidthMode(mode)) {
         case "narrow" -> "窄版";
         case "wide" -> "宽屏";
         default -> "标准";
      };
   }

   static void writeAtomic(Path target, String content) {
      try {
         Files.createDirectories(target.getParent());
         Path tmp = target.resolveSibling(target.getFileName() + ".tmp");
         Files.writeString(tmp, content, StandardCharsets.UTF_8);
         Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
      } catch (IOException e) {
         FakePlayerManagerMod.LOGGER.error("Failed to save {}: {}", target, e.getMessage());
      }
   }

   static void submitIo(Runnable task) {
      IO_EXECUTOR.execute(task);
   }

   public static class SilenceConfig {
      public boolean master = true;
      public Map<String, Boolean> types = defaultTypes();

      public static Map<String, Boolean> defaultTypes() {
         Map<String, Boolean> m = new LinkedHashMap<>();
         m.put("joinQuit", true);
         m.put("summon", true);
         m.put("kill", true);
         m.put("teleport", true);
         m.put("openInventory", true);
         m.put("save", true);
         m.put("workflow", false);
         m.put("error", false);
         return m;
      }

      public boolean isSilenced(String category) {
         if (!this.master) {
            return false;
         }
         return !"error".equals(category) && this.types.getOrDefault(category, false);
      }

      public void setCategory(String category, boolean value) {
         if ("error".equals(category)) {
            this.types.put("error", false);
         } else {
            this.types.put(category, value);
         }
      }

      public void silenceAll() {
         this.master = true;
         for (String key : defaultTypes().keySet()) {
            this.types.put(key, !"error".equals(key) && !"workflow".equals(key));
         }
      }

      public void resetDefaults() {
         this.master = true;
         this.types = defaultTypes();
      }
   }
}
