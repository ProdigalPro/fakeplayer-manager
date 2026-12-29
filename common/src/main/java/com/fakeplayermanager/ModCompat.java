package com.fakeplayermanager;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.fabricmc.loader.api.metadata.CustomValue;

public final class ModCompat {
   private ModCompat() {
   }

   public static String getTargetMcLabel() {
      return FabricLoader.getInstance()
         .getModContainer("fakeplayer-manager")
         .map(ModContainer::getMetadata)
         .filter(m -> m.containsCustomValue("fpm_target_label"))
         .map(m -> m.getCustomValue("fpm_target_label").getAsString())
         .orElse("unknown");
   }

   public static List<String> getTargetMcPrefixes() {
      List<String> out = new ArrayList<>();
      FabricLoader.getInstance()
         .getModContainer("fakeplayer-manager")
         .map(ModContainer::getMetadata)
         .filter(m -> m.containsCustomValue("fpm_target_prefixes"))
         .ifPresent(m -> {
            CustomValue cv = m.getCustomValue("fpm_target_prefixes");
            if (cv.getType() == CustomValue.CvType.ARRAY) {
               for (CustomValue item : cv.getAsArray()) {
                  if (item.getType() == CustomValue.CvType.STRING) {
                     out.add(item.getAsString());
                  }
               }
            }
         });
      return out;
   }

   public static boolean isCarpetLoaded() {
      return FabricLoader.getInstance().isModLoaded("carpet");
   }

   public static boolean isOrgLoaded() {
      return isAnyLoaded("carpet-org-addition", "carpetorgaddition");
   }

   public static boolean isTisLoaded() {
      return isAnyLoaded("carpet-tis-addition", "carpettisaddition");
   }

   public static boolean isAmsLoaded() {
      return isAnyLoaded("carpet-ams-addition", "carpetamsaddition");
   }

   public static boolean isIgnyLoaded() {
      return isAnyLoaded("carpet-igny-addition", "igny", "carpetignyaddition");
   }

   public static boolean isFgaLoaded() {
      return isAnyLoaded("fga", "carpet-fga", "carpet-fga-addition");
   }

   public static boolean isGcaLoaded() {
      return isAnyLoaded("gca", "carpet-gca", "gugle-carpet-addition");
   }

   public static boolean isSdkLoaded() {
      return isAnyLoaded("carpet-sdk-addition", "carpetsdkaddition");
   }

   public static boolean isPryLoaded() {
      return isAnyLoaded("carpet-pry-addition", "carpet-primaryuan", "carpetpryaddition");
   }

   public static boolean isIceLoaded() {
      return isAnyLoaded("carpet-ice-addition", "carpeticeaddition");
   }

   public static boolean isQuickShulkerLoaded() {
      return isAnyLoaded("quickshulker", "quick_shulker");
   }

   public static boolean isModLoadedForKey(String modKey) {
      if (modKey == null || modKey.isBlank()) {
         return false;
      }
      return switch (modKey) {
         case "Carpet" -> isCarpetLoaded();
         case "Org" -> isOrgLoaded();
         case "TIS" -> isTisLoaded();
         case "AMS" -> isAmsLoaded();
         case "IGNY" -> isIgnyLoaded();
         case "FGA" -> isFgaLoaded();
         case "GCA" -> isGcaLoaded();
         case "SDK" -> isSdkLoaded();
         case "PRY" -> isPryLoaded();
         case "Ice" -> isIceLoaded();
         case "QuickShulker" -> isQuickShulkerLoaded();
         default -> FabricLoader.getInstance().isModLoaded(modKey);
      };
   }

   public static boolean isAnyLoaded(String... modIds) {
      FabricLoader loader = FabricLoader.getInstance();

      for (String id : modIds) {
         if (loader.isModLoaded(id)) {
            return true;
         }
      }

      return false;
   }

   public static Map<String, Boolean> collectDetectedMods() {
      Map<String, Boolean> map = new LinkedHashMap<>();
      map.put("Carpet", isCarpetLoaded());
      map.put("Org", isOrgLoaded());
      map.put("TIS", isTisLoaded());
      map.put("AMS", isAmsLoaded());
      map.put("IGNY", isIgnyLoaded());
      map.put("FGA", isFgaLoaded());
      map.put("GCA", isGcaLoaded());
      map.put("SDK", isSdkLoaded());
      map.put("PRY", isPryLoaded());
      map.put("Ice", isIceLoaded());
      map.put("QuickShulker", isQuickShulkerLoaded());
      return map;
   }

   public static String getRunningMinecraftVersion() {
      return FabricLoader.getInstance().getModContainer("minecraft").map(c -> c.getMetadata().getVersion().getFriendlyString()).orElse("unknown");
   }

   public static String checkVersionMismatchMessage() {
      String mc = getRunningMinecraftVersion();
      if (mc == null || mc.equals("unknown")) {
         return null;
      }
      List<String> prefixes = getTargetMcPrefixes();
      if (prefixes.isEmpty()) {
         return null;
      }
      for (String p : prefixes) {
         if (mc.equals(p) || mc.startsWith(p + ".") || mc.startsWith(p + "-")) {
            return null;
         }
      }
      return "这是 " + getTargetMcLabel() + " 版，当前游戏版本为 " + mc + "，请下载对应版本";
   }
}
