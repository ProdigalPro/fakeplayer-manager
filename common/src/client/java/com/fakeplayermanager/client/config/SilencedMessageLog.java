package com.fakeplayermanager.client.config;

import com.fakeplayermanager.FakePlayerManagerMod;
import com.fakeplayermanager.client.state.ClientStateCache;
import com.fakeplayermanager.model.FpmGson;
import com.google.gson.reflect.TypeToken;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.ChatFormatting;

public final class SilencedMessageLog {
   private static final long RETENTION_SECONDS = 604800L;
   private static final int MAX_ENTRIES = 2000;
   private static final List<SilencedMessageLog.Entry> ENTRIES = new ArrayList<>();
   private static boolean loaded = false;

   private SilencedMessageLog() {
   }

   public static Path logPath() {
      return ClientConfig.configDir().resolve("silenced_messages.json");
   }

   public static synchronized void ensureLoaded() {
      if (!loaded) {
         loaded = true;
         Path p = logPath();
         if (Files.exists(p)) {
            try {
               String json = Files.readString(p, StandardCharsets.UTF_8);
               Type t = (new TypeToken<List<SilencedMessageLog.Entry>>() {
               }).getType();
               List<SilencedMessageLog.Entry> list = (List<SilencedMessageLog.Entry>)FpmGson.GSON.fromJson(json, t);
               if (list != null) {
                  ENTRIES.addAll(list);
               }
            } catch (Exception e) {
               FakePlayerManagerMod.LOGGER.warn("Failed to load silenced_messages.json: {}", e.getMessage());
            }
         }

         pruneExpired();
      }
   }

   public static synchronized void record(String category, String source, String message) {
      ensureLoaded();
      ENTRIES.add(new SilencedMessageLog.Entry(Instant.now().getEpochSecond(), category, source, message));
      pruneExpired();

      while (ENTRIES.size() > MAX_ENTRIES) {
         ENTRIES.remove(0);
      }

      save();
   }

   public static synchronized void clearAll() {
      ENTRIES.clear();
      save();
   }

   public static synchronized List<SilencedMessageLog.Entry> getEntries(String searchQuery) {
      ensureLoaded();
      pruneExpired();
      String q = searchQuery == null ? "" : searchQuery.trim().toLowerCase(Locale.ROOT);
      List<SilencedMessageLog.Entry> result = new ArrayList<>();

      for (int i = ENTRIES.size() - 1; i >= 0; i--) {
         SilencedMessageLog.Entry e = ENTRIES.get(i);
         if (q.isEmpty()
            || e.message != null && e.message.toLowerCase(Locale.ROOT).contains(q)
            || e.category != null && e.category.toLowerCase(Locale.ROOT).contains(q)
            || e.source != null && e.source.toLowerCase(Locale.ROOT).contains(q)) {
            result.add(e);
         }
      }

      return result;
   }

   public static synchronized int countToday() {
      ensureLoaded();
      long startOfDay = LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toEpochSecond();
      int count = 0;

      for (SilencedMessageLog.Entry e : ENTRIES) {
         if (e.timestamp >= startOfDay) {
            count++;
         }
      }

      return count;
   }

   private static void pruneExpired() {
      long cutoff = Instant.now().getEpochSecond() - RETENTION_SECONDS;
      ENTRIES.removeIf(e -> e.timestamp < cutoff);
   }

   private static void save() {
      final String serialized = FpmGson.GSON.toJson(new ArrayList<>(ENTRIES));
      ClientConfig.submitIo(() -> ClientConfig.writeAtomic(logPath(), serialized));
   }

   public static boolean shouldAllowIncomingGameMessage(String rawText) {
      if (rawText != null && !rawText.isBlank()) {
         ClientConfig cfg = ClientConfig.get();
         if (!cfg.silence.master) {
            return true;
         } else {
            SilencedMessageLog.Classification cls = classify(rawText);
            if (cls == null) {
               return true;
            } else if ("error".equals(cls.category)) {
               return true;
            } else if (cfg.silence.isSilenced(cls.category)) {
               record(cls.category, cls.source, rawText);
               return false;
            } else {
               return true;
            }
         }
      } else {
         return true;
      }
   }

   public static boolean shouldAllowFeedback(String category, boolean success, String message) {
      if (success && !"error".equals(category)) {
         ClientConfig cfg = ClientConfig.get();
         if (cfg.silence.isSilenced(category)) {
            record(category, "本模组", message);
            return false;
         } else {
            return true;
         }
      } else {
         return true;
      }
   }

   public static SilencedMessageLog.Classification classify(String text) {
      String stripped = ChatFormatting.stripFormatting(text);
      if (stripped == null || stripped.isBlank()) {
         return null;
      }
      String clean = stripped.trim();
      String lower = clean.toLowerCase(Locale.ROOT);

      if (lower.contains("permission")
         || lower.contains("权限不足")
         || lower.contains("unknown command")
         || lower.contains("error")
         || lower.contains("failed to")
         || lower.contains("timed out")
         || lower.contains("does not exist")
         || lower.contains("unavailable")
         || clean.contains("失败")
         || clean.contains("错误")) {
         return new SilencedMessageLog.Classification("error", "系统");
      }

      if (lower.contains("carpet") && (lower.contains("is set to") || clean.contains("设置为") || clean.contains("修改规则"))) {
         return new SilencedMessageLog.Classification("ruleChange", "Carpet");
      }

      // Carpet FGA profile preload notice ("Preloading profile for Fake_1...") arrives before fake player joins
      if (lower.contains("preloading profile")
         || lower.contains("profile preloaded")
         || clean.contains("正在预加载")
         || clean.contains("预加载假人")
         || clean.contains("档案预加载")) {
         return new SilencedMessageLog.Classification("summon", "FGA");
      }

      boolean mentionsFake = ClientStateCache.mentionsKnownFakePlayer(clean);
      boolean isInvMsg = lower.contains("inventory")
         || lower.contains("ender chest")
         || clean.contains("背包")
         || clean.contains("末影箱");
      if (isInvMsg && (mentionsFake || clean.contains("假人"))) {
         return new SilencedMessageLog.Classification("openInventory", "背包");
      }
      if (!mentionsFake) {
         return null;
      }
      if (lower.contains("joined the game") || lower.contains("left the game") || clean.contains("加入了游戏") || clean.contains("退出了游戏")) {
         return new SilencedMessageLog.Classification("joinQuit", "Carpet");
      }
      if (lower.contains("killed") || lower.contains("disconnected") || clean.contains("已下线") || clean.contains("被移除") || clean.contains("已击杀")) {
         return new SilencedMessageLog.Classification("kill", "Carpet");
      }
      if (lower.contains("teleported") || clean.contains("传送") || clean.contains("位置同步")) {
         return new SilencedMessageLog.Classification("teleport", "Org / IGNY");
      }
      if (lower.contains("spawned") || lower.contains("summoned") || clean.contains("已派遣") || clean.contains("已部署") || clean.contains("已召唤")) {
         return new SilencedMessageLog.Classification("summon", "本模组");
      }
      if (clean.contains("已召回") || clean.contains("已下线")) {
         return new SilencedMessageLog.Classification("kill", "本模组");
      }
      if (clean.contains("已保存") || clean.contains("覆盖档案")) {
         return new SilencedMessageLog.Classification("save", "本模组");
      }
      return null;
   }

   public static String categoryShortLabel(String category) {
      return switch (category) {
         case "joinQuit" -> "进出";
         case "summon" -> "派遣";
         case "kill" -> "召回";
         case "teleport" -> "传送";
         case "openInventory" -> "背包";
         case "save" -> "档案";
         case "workflow" -> "工坊";
         case "ruleChange" -> "规则";
         case "error" -> "错误";
         default -> category;
      };
   }

   public static String categoryLabel(String category) {
      return switch (category) {
         case "joinQuit" -> "假人进出世界消息";
         case "summon" -> "假人派遣成功提示";
         case "kill" -> "假人召回移除提示";
         case "teleport" -> "传送 / 同步位置提示";
         case "openInventory" -> "假人背包 / 末影箱打开提示";
         case "save" -> "档案保存 / 覆盖提示";
         case "workflow" -> "工作流执行进度播报";
         case "error" -> "错误 / 权限不足提示";
         default -> category;
      };
   }

   public static String categorySource(String category) {
      return switch (category) {
         case "joinQuit", "kill" -> "Carpet";
         case "summon", "save", "workflow" -> "本模组";
         case "teleport" -> "Org / IGNY";
         case "openInventory" -> "本模组 / Org / GCA";
         case "ruleChange", "error" -> "全部";
         default -> "全部";
      };
   }

   public static record Classification(String category, String source) {
   }

   public static class Entry {
      public long timestamp;
      public String category;
      public String source;
      public String message;

      public Entry() {
      }

      public Entry(long timestamp, String category, String source, String message) {
         this.timestamp = timestamp;
         this.category = category;
         this.source = source;
         this.message = message;
      }
   }
}
