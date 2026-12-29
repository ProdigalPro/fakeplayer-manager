package com.fakeplayermanager.client.config;

import com.fakeplayermanager.FakePlayerManagerMod;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

/**
 * Curated solid flat UI theme manager (3 refined solid palettes + custom JSON support).
 */
public final class ThemeManager {
   public static final String DEFAULT_THEME_ID = "ink-dark";
   private static final Set<String> ALLOWED_TOP_KEYS = Set.of("id", "name", "subtitle", "colors");
   private static final Set<String> ALLOWED_COLOR_KEYS = Set.of(
      "bg", "panel", "panelAlt", "border", "backdrop", "text", "muted", "accent", "danger", "gold"
   );
   private static final Map<String, Theme> THEMES = new LinkedHashMap<>();
   private static final List<RejectedTheme> REJECTED = new ArrayList<>();

   private ThemeManager() {
   }

   public static void reload() {
      THEMES.clear();
      REJECTED.clear();

      // 1. Ink Dark (Default)
      THEMES.put(
         "ink-dark",
         new Theme(
            "ink-dark", "墨韵深灰", "沉稳深灰 · 冰蓝点缀", true,
            0xF212161E, 0xFF1A202B, 0xFF242B3A, 0xFF364154,
            0x7A080A0F,
            0xFFF0F4FA, 0xFF93A0B5, 0xFF5CAEEB, 0xFFE06C75, 0xFFE6BC6A
         )
      );

      // 2. Nordic Mist
      THEMES.put(
         "nordic-mist",
         new Theme(
            "nordic-mist", "北欧雪雾", "柔雾浅灰 · 矢车菊蓝", true,
            0xF5EBF0F6, 0xFFF7F9FC, 0xFFE7EDF5, 0xFFC3CEDC,
            0x52101520,
            0xFF1F2733, 0xFF616F82, 0xFF3272CC, 0xFFC94A54, 0xFFB87F20
         )
      );

      // 3. Amber Noir
      THEMES.put(
         "amber-noir",
         new Theme(
            "amber-noir", "黑金琥珀", "深邃炭褐 · 琥珀鎏金", true,
            0xF2151311, 0xFF1F1C18, 0xFF2B2621, 0xFF473E34,
            0x7C0B0907,
            0xFFF7F2EA, 0xFFA79C8E, 0xFFE2A748, 0xFFDC675F, 0xFFF2CA78
         )
      );

      Path themesDir = ClientConfig.configDir().resolve("themes");
      try {
         Files.createDirectories(themesDir);
         try (Stream<Path> stream = Files.list(themesDir)) {
            stream.filter(p -> p.toString().toLowerCase(Locale.ROOT).endsWith(".json")).sorted().forEach(ThemeManager::loadCustomTheme);
         }
      } catch (Exception e) {
         FakePlayerManagerMod.LOGGER.warn("Failed scanning custom themes dir: {}", e.getMessage());
      }
   }

   private static void loadCustomTheme(Path file) {
      String fileName = file.getFileName().toString();
      try {
         String raw = Files.readString(file, StandardCharsets.UTF_8);
         JsonElement rootEl = JsonParser.parseString(raw);
         if (!rootEl.isJsonObject()) {
            REJECTED.add(new RejectedTheme(fileName, "根节点必须是 JSON 对象"));
            return;
         }

         JsonObject obj = rootEl.getAsJsonObject();
         for (String key : obj.keySet()) {
            if (!ALLOWED_TOP_KEYS.contains(key)) {
               REJECTED.add(new RejectedTheme(fileName, "包含不支持字段 \"" + key + "\""));
               return;
            }
         }

         if (!obj.has("id") || !obj.get("id").isJsonPrimitive() || obj.get("id").getAsString().isBlank()) {
            REJECTED.add(new RejectedTheme(fileName, "缺少有效的 id 字段"));
            return;
         }

         String id = obj.get("id").getAsString().trim();
         if (THEMES.containsKey(id)) {
            REJECTED.add(new RejectedTheme(fileName, "主题 id 冲突: " + id));
            return;
         }

         if (!obj.has("colors") || !obj.get("colors").isJsonObject()) {
            REJECTED.add(new RejectedTheme(fileName, "缺少 colors 对象"));
            return;
         }

         JsonObject colors = obj.getAsJsonObject("colors");
         for (String cKey : colors.keySet()) {
            if (!ALLOWED_COLOR_KEYS.contains(cKey)) {
               REJECTED.add(new RejectedTheme(fileName, "colors 中包含不支持字段 \"" + cKey + "\""));
               return;
            }
         }

         Theme base = THEMES.get(DEFAULT_THEME_ID);
         int bg = parseHexColor(colors, "bg", base.bg, 0xF2);
         int panel = parseHexColor(colors, "panel", base.panel, 0xFF);
         int panelAlt = parseHexColor(colors, "panelAlt", shiftBrightness(panel, 10), 0xFF);
         int border = parseHexColor(colors, "border", base.border, 0xFF);
         int backdrop = parseHexColor(colors, "backdrop", base.backdrop, 0x7A);
         int text = parseHexColor(colors, "text", base.text, 0xFF);
         int muted = parseHexColor(colors, "muted", base.muted, 0xFF);
         int accent = parseHexColor(colors, "accent", base.accent, 0xFF);
         int danger = parseHexColor(colors, "danger", base.danger, 0xFF);
         int gold = parseHexColor(colors, "gold", base.gold, 0xFF);

         String displayName = obj.has("name") && obj.get("name").isJsonPrimitive() && !obj.get("name").getAsString().isBlank()
            ? obj.get("name").getAsString().trim()
            : "自定义: " + id;
         String subtitle = obj.has("subtitle") && obj.get("subtitle").isJsonPrimitive() && !obj.get("subtitle").getAsString().isBlank()
            ? obj.get("subtitle").getAsString().trim()
            : "自定义配色";
         THEMES.put(id, new Theme(id, displayName, subtitle, false, bg, panel, panelAlt, border, backdrop, text, muted, accent, danger, gold));
      } catch (IllegalArgumentException e) {
         REJECTED.add(new RejectedTheme(fileName, e.getMessage()));
      } catch (Exception e) {
         REJECTED.add(new RejectedTheme(fileName, "JSON 解析失败: " + e.getMessage()));
      }
   }

   private static int parseHexColor(JsonObject colors, String key, int fallback, int defaultAlpha) {
      if (!colors.has(key)) {
         return fallback;
      }
      JsonElement el = colors.get(key);
      if (el.isJsonPrimitive() && el.getAsJsonPrimitive().isString()) {
         String hex = el.getAsString().trim();
         if (hex.startsWith("#")) {
            hex = hex.substring(1);
         }
         if (hex.length() == 6) {
            return (defaultAlpha & 0xFF) << 24 | (Integer.parseInt(hex, 16) & 0xFFFFFF);
         } else if (hex.length() == 8) {
            return (int)Long.parseLong(hex, 16);
         } else {
            throw new IllegalArgumentException("colors." + key + " 格式无效: " + el.getAsString());
         }
      }
      throw new IllegalArgumentException("colors." + key + " 必须是 #RRGGBB 或 #AARRGGBB 字符串");
   }

   private static int shiftBrightness(int argb, int delta) {
      int a = argb >>> 24 & 0xFF;
      int r = Math.max(0, Math.min(255, (argb >>> 16 & 0xFF) + delta));
      int g = Math.max(0, Math.min(255, (argb >>> 8 & 0xFF) + delta));
      int b = Math.max(0, Math.min(255, (argb & 0xFF) + delta));
      return a << 24 | r << 16 | g << 8 | b;
   }

   public static String migrateLegacyThemeId(String id) {
      if (id == null || id.isBlank()) {
         return DEFAULT_THEME_ID;
      }
      return switch (id) {
         case "warm-paper", "mono-light", "light-modern", "frosted-snow" -> "nordic-mist";
         case "jade-celadon", "midnight-indigo", "rose-velvet", "mono-obsidian", "mono-dark", "dark-modern",
            "frosted-obsidian", "frosted-aurora" -> DEFAULT_THEME_ID;
         default -> (id.startsWith("liquid-") || id.startsWith("cozy-ui") || id.startsWith("frosted-")) ? DEFAULT_THEME_ID : id;
      };
   }

   public static Theme current() {
      if (THEMES.isEmpty()) {
         reload();
      }
      String id = migrateLegacyThemeId(ClientConfig.get().themeId);
      return THEMES.getOrDefault(id, THEMES.get(DEFAULT_THEME_ID));
   }

   public static Collection<Theme> allThemes() {
      if (THEMES.isEmpty()) {
         reload();
      }
      return THEMES.values();
   }

   public static List<RejectedTheme> rejectedThemes() {
      return Collections.unmodifiableList(REJECTED);
   }

   public static int parseColorHex(String hex, int fallback) {
      if (hex == null || hex.isBlank()) {
         return fallback;
      }
      try {
         String s = hex.trim();
         if (s.startsWith("#")) {
            s = s.substring(1);
         }
         if (s.length() == 6) {
            return 0xFF000000 | Integer.parseInt(s, 16);
         }
         if (s.length() == 8) {
            return (int)Long.parseLong(s, 16);
         }
      } catch (Exception ignored) {
      }
      return fallback;
   }

   public record RejectedTheme(String fileName, String reason) {
   }

   public record Theme(
      String id,
      String displayName,
      String subtitle,
      boolean builtIn,
      int bg,
      int panel,
      int panelAlt,
      int border,
      int backdrop,
      int text,
      int muted,
      int accent,
      int danger,
      int gold
   ) {
      public boolean isLightTheme() {
         int r = (this.panel >>> 16) & 0xFF;
         int g = (this.panel >>> 8) & 0xFF;
         int b = this.panel & 0xFF;
         return (r * 299 + g * 587 + b * 114) / 1000 > 150;
      }
   }
}
