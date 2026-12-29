package com.fakeplayermanager.server;

import com.fakeplayermanager.FakePlayerManagerMod;
import com.fakeplayermanager.ModCompat;
import com.fakeplayermanager.model.CarpetRulePreset;
import com.fakeplayermanager.model.CarpetRuleStatus;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.commands.ServerPlayerSuggestionContext;
import net.minecraft.commands.SuggestionBox;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/**
 * Dynamic reflection bridge into Carpet's SettingsManager &amp; CarpetRule API.
 * Strictly synchronizes against LIVE registered rules in installed Carpet &amp; Carpet-Addition mods:
 * - Never fabricates uninstalled rules.
 * - Filters exclusively to verified FakePlayer Manager &amp; Workflow Studio relevant rules with 100% Chinese metadata.
 */
public final class CarpetRuleBridge {
   private static volatile List<RuleHandle> cachedDiscoveredRules = null;

   private CarpetRuleBridge() {
   }

   public static void invalidateCache() {
      cachedDiscoveredRules = null;
   }

   private record RuleHandle(Object manager, Object rule, String identifier) {
   }

   public record ApplyResult(boolean success, String message, String newValue) {
   }

   public static boolean canModifyCarpetRules(MinecraftServer server, ServerPlayer player) {
      if (server == null || player == null || !ModCompat.isCarpetLoaded()) {
         return false;
      }
      if (FpmServerManager.getPermissionLevel(player) >= 2) {
         return true;
      }
      try {
         SuggestionBox.Result res = server.getCommands().suggestionBox().parse("carpet", new ServerPlayerSuggestionContext(player));
         var nodes = res.parseResults().getContext().getNodes();
         if (!nodes.isEmpty() && "carpet".equals(nodes.getFirst().getNode().getName())) {
            return true;
         }
      } catch (Exception e) {
         FakePlayerManagerMod.LOGGER.debug("Carpet command permission probe failed: {}", e.getMessage());
      }
      return false;
   }

   /**
    * Dynamically collects ONLY live-registered Carpet rules relevant to FakePlayer Manager &amp; Workflow Studio.
    * Never displays rules from uninstalled mods and never leaks raw untranslated unrelated rules.
    */
   public static List<CarpetRuleStatus> collectStatuses() {
      if (!ModCompat.isCarpetLoaded()) {
         return List.of();
      }
      List<RuleHandle> discovered = discoverAllRegisteredRules();
      if (discovered.isEmpty()) {
         return List.of();
      }

      Map<String, RuleHandle> handleByLower = new LinkedHashMap<>();
      for (RuleHandle h : discovered) {
         String rName = readRuleName(h.rule());
         if (rName != null && !rName.isBlank()) {
            handleByLower.putIfAbsent(rName.toLowerCase(Locale.ROOT), h);
         }
      }

      List<CarpetRuleStatus> result = new ArrayList<>();
      for (CarpetRulePreset preset : CarpetRulePreset.BUILT_IN) {
         RuleHandle handle = handleByLower.get(preset.ruleName().toLowerCase(Locale.ROOT));
         if (handle != null) {
            result.add(buildStatusFromHandle(handle, preset));
         }
      }
      return result;
   }

   private static CarpetRuleStatus buildStatusFromHandle(RuleHandle handle, CarpetRulePreset meta) {
      Object rule = handle.rule();
      String rName = readRuleName(rule);
      String curVal = readRuleValue(rule);
      String catsRaw = readRuleCategories(rule);
      String enableVal = meta != null ? meta.enableValue() : "true";
      String disableVal = meta != null ? meta.disableValue() : "false";

      boolean active = isValueEnabled(disableVal, curVal);
      CarpetRuleStatus st = new CarpetRuleStatus(rName, true, true, active, curVal, handle.identifier());
      st.enableValue = enableVal;
      st.disableValue = disableVal;
      st.categoriesRaw = catsRaw;

      if (meta != null) {
         st.category = meta.category().key();
         st.modShortName = meta.modShortName();
         st.modDisplayName = meta.modDisplayName();
         st.displayName = meta.chineseName();
         st.description = meta.chineseDesc();
         st.adaptedFeature = meta.adaptedFeature();
      }
      return st;
   }

   public static boolean isValueEnabled(String disableValue, String value) {
      if (value == null || value.isBlank()) {
         return false;
      }
      String norm = value.trim().toLowerCase(Locale.ROOT);
      if ("false".equals(norm) || "#none".equals(norm) || "0".equals(norm)) {
         return false;
      }
      if (disableValue != null && !disableValue.isBlank() && norm.equals(disableValue.trim().toLowerCase(Locale.ROOT))) {
         return false;
      }
      return true;
   }

   public static ApplyResult applyRule(MinecraftServer server, ServerPlayer actor, String ruleName, boolean enable, boolean setDefault) {
      if (server == null || actor == null || ruleName == null || ruleName.isBlank()) {
         return new ApplyResult(false, "无效的指令请求", "");
      }
      if (!ModCompat.isCarpetLoaded()) {
         return new ApplyResult(false, "未安装 Carpet Mod，无法开启地毯指令", "");
      }
      RuleHandle handle = findRule(ruleName.trim());
      if (handle == null) {
         return new ApplyResult(false, "当前已安装的地毯模组未注册规则 " + ruleName, "");
      }

      CarpetRulePreset knownMeta = CarpetRulePreset.findByName(ruleName);
      CarpetRuleStatus meta = buildStatusFromHandle(handle, knownMeta);
      String prefix = handle.identifier();
      String targetVal = enable ? meta.getResolvedEnableValue() : meta.getResolvedDisableValue();
      boolean ok = CarpetBridge.executeCommandAs(server, actor, prefix + " " + meta.ruleName + " " + targetVal);
      if (ok && setDefault) {
         CarpetBridge.executeCommandAs(server, actor, prefix + " setDefault " + meta.ruleName + " " + targetVal);
      }

      String after = readRuleValue(handle.rule());
      boolean nowEnabled = isValueEnabled(meta.getResolvedDisableValue(), after);
      if (enable && !nowEnabled && !"true".equalsIgnoreCase(targetVal) && !"-1".equals(targetVal)) {
         CarpetBridge.executeCommandAs(server, actor, prefix + " " + meta.ruleName + " true");
         if (setDefault) {
            CarpetBridge.executeCommandAs(server, actor, prefix + " setDefault " + meta.ruleName + " true");
         }
         after = readRuleValue(handle.rule());
         nowEnabled = isValueEnabled(meta.getResolvedDisableValue(), after);
      }

      if (ok && (nowEnabled == enable || after.equalsIgnoreCase(targetVal))) {
         String actionWord = enable ? "已开启" : "已关闭";
         String persistTag = setDefault ? "（已写入默认）" : "";
         return new ApplyResult(true, actionWord + " [" + meta.modShortName + "] " + meta.getResolvedDisplayName() + " (" + meta.ruleName + "=" + after + ")" + persistTag, after);
      }
      return new ApplyResult(false, "规则 " + meta.ruleName + " 修改未生效（当前值: " + after + "），请检查权限或规则值类型", after);
   }

   public static int enableAllAvailable(MinecraftServer server, ServerPlayer actor, String scope, boolean setDefault) {
      if (server == null || actor == null || !ModCompat.isCarpetLoaded()) {
         return 0;
      }
      String safeScope = scope == null ? "recommended" : scope.toLowerCase(Locale.ROOT);
      int applied = 0;
      for (CarpetRuleStatus st : collectStatuses()) {
         boolean match = switch (safeScope) {
            case "core" -> "core".equals(st.category);
            case "workflow", "work" -> "workflow".equals(st.category);
            case "protect" -> "protect".equals(st.category);
            case "perf" -> "perf".equals(st.category);
            case "recommended" -> "core".equals(st.category) || "protect".equals(st.category) || "perf".equals(st.category);
            default -> true;
         };
         if (!match || !st.ruleAvailable) {
            continue;
         }
         if (st.enabled && !setDefault) {
            continue;
         }
         ApplyResult res = applyRule(server, actor, st.ruleName, true, setDefault);
         if (res.success()) {
            applied++;
         }
      }
      return applied;
   }

   private static List<RuleHandle> discoverAllRegisteredRules() {
      List<RuleHandle> cached = cachedDiscoveredRules;
      if (cached != null && !cached.isEmpty()) {
         return cached;
      }
      List<RuleHandle> out = new ArrayList<>();
      if (!ModCompat.isCarpetLoaded()) {
         return out;
      }
      try {
         Class<?> carpetServerCls = Class.forName("carpet.CarpetServer");
         List<Object> managers = new ArrayList<>();
         try {
            Method forEach = carpetServerCls.getMethod("forEachManager", Consumer.class);
            Consumer<Object> visitor = mgr -> {
               if (mgr != null && !managers.contains(mgr)) {
                  managers.add(mgr);
               }
            };
            forEach.invoke(null, visitor);
         } catch (NoSuchMethodException ignored) {
         }

         if (managers.isEmpty()) {
            try {
               Field smField = carpetServerCls.getField("settingsManager");
               Object mgr = smField.get(null);
               if (mgr != null) {
                  managers.add(mgr);
               }
            } catch (NoSuchFieldException ignored) {
            }
         }

         for (Object mgr : managers) {
            String id = readManagerId(mgr);
            try {
               Method getRules = mgr.getClass().getMethod("getCarpetRules");
               Object col = getRules.invoke(mgr);
               if (col instanceof Collection<?> rules) {
                  for (Object r : rules) {
                     if (r != null) {
                        out.add(new RuleHandle(mgr, r, id));
                     }
                  }
               }
            } catch (Exception ignored) {
            }
         }
      } catch (Throwable t) {
         FakePlayerManagerMod.LOGGER.debug("Dynamic Carpet rule scan skipped: {}", t.getMessage());
      }
      if (!out.isEmpty()) {
         cachedDiscoveredRules = List.copyOf(out);
      }
      return out;
   }

   private static RuleHandle findRule(String ruleName) {
      if (ruleName == null || ruleName.isBlank() || !ModCompat.isCarpetLoaded()) {
         return null;
      }
      for (RuleHandle h : discoverAllRegisteredRules()) {
         if (ruleName.equalsIgnoreCase(readRuleName(h.rule()))) {
            return h;
         }
      }
      try {
         Class<?> carpetServerCls = Class.forName("carpet.CarpetServer");
         final RuleHandle[] found = new RuleHandle[1];
         try {
            Method forEach = carpetServerCls.getMethod("forEachManager", Consumer.class);
            Consumer<Object> visitor = mgr -> {
               if (found[0] != null || mgr == null) {
                  return;
               }
               RuleHandle h = probeManager(mgr, ruleName);
               if (h != null) {
                  found[0] = h;
               }
            };
            forEach.invoke(null, visitor);
         } catch (NoSuchMethodException ignored) {
         }
         if (found[0] != null) {
            return found[0];
         }
         try {
            Field smField = carpetServerCls.getField("settingsManager");
            Object mgr = smField.get(null);
            if (mgr != null) {
               return probeManager(mgr, ruleName);
            }
         } catch (NoSuchFieldException ignored) {
         }
      } catch (Throwable t) {
         FakePlayerManagerMod.LOGGER.debug("CarpetRuleBridge lookup skipped for {}: {}", ruleName, t.getMessage());
      }
      return null;
   }

   private static RuleHandle probeManager(Object mgr, String ruleName) {
      try {
         Method getRule = mgr.getClass().getMethod("getCarpetRule", String.class);
         Object rule = getRule.invoke(mgr, ruleName);
         if (rule == null) {
            return null;
         }
         return new RuleHandle(mgr, rule, readManagerId(mgr));
      } catch (Exception e) {
         return null;
      }
   }

   private static String readManagerId(Object mgr) {
      try {
         Method idMethod = mgr.getClass().getMethod("identifier");
         Object idVal = idMethod.invoke(mgr);
         if (idVal instanceof String s && !s.isBlank()) {
            return s;
         }
      } catch (Exception ignored) {
      }
      return "carpet";
   }

   private static String readRuleName(Object rule) {
      try {
         Object v = rule.getClass().getMethod("name").invoke(rule);
         return v == null ? "" : String.valueOf(v);
      } catch (Exception e) {
         return "";
      }
   }

   private static String readRuleCategories(Object rule) {
      try {
         Object v = rule.getClass().getMethod("categories").invoke(rule);
         if (v instanceof Collection<?> col && !col.isEmpty()) {
            StringBuilder sb = new StringBuilder();
            for (Object o : col) {
               if (o != null) {
                  if (!sb.isEmpty()) sb.append(", ");
                  sb.append(o);
               }
            }
            return sb.toString();
         }
      } catch (Exception ignored) {
      }
      return "";
   }

   private static String readRuleValue(Object rule) {
      if (rule == null) {
         return "";
      }
      try {
         Method valMethod = rule.getClass().getMethod("value");
         Object val = valMethod.invoke(rule);
         return val == null ? "" : String.valueOf(val);
      } catch (Exception e) {
         return "";
      }
   }
}
