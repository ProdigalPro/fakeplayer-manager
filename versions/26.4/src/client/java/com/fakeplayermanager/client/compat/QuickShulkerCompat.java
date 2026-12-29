package com.fakeplayermanager.client.compat;

import com.fakeplayermanager.ModCompat;
import com.mojang.blaze3d.platform.InputConstants;
import java.lang.reflect.Field;
import java.lang.reflect.Method;

/**
 * Optional reflection bridge for QuickShulker (quickshulker-3.1.1-26.4+).
 * Reads QuickShulker's live config (rightClickInv, keybingInInv, quickShulkerBox, playSound)
 * and custom keybinding without requiring a hard compile-time dependency.
 */
public final class QuickShulkerCompat {
   private static boolean reflectionInitialized = false;
   private static boolean reflectionAvailable = false;
   private static Method getConfigMethod;
   private static Method getKeybindingMethod;
   private static Method matchesKeyMethod;
   private static Field fieldRightClickInv;
   private static Field fieldKeybingInInv;
   private static Field fieldQuickShulkerBox;
   private static Field fieldPlaySound;

   private QuickShulkerCompat() {
   }

   private static void ensureInit() {
      if (reflectionInitialized) {
         return;
      }
      reflectionInitialized = true;
      if (!ModCompat.isQuickShulkerLoaded()) {
         return;
      }
      try {
         Class<?> modCls = Class.forName("net.kyrptonaught.quickshulker.QuickShulkerMod");
         Class<?> clientCls = Class.forName("net.kyrptonaught.quickshulker.client.QuickShulkerModClient");
         Class<?> cfgCls = Class.forName("net.kyrptonaught.quickshulker.config.ConfigOptions");
         Class<?> kbCls = Class.forName("net.kyrptonaught.kyrptconfig.keybinding.CustomKeyBinding");
         getConfigMethod = modCls.getMethod("getConfig");
         getKeybindingMethod = clientCls.getMethod("getKeybinding");
         matchesKeyMethod = kbCls.getMethod("matches", int.class, InputConstants.Type.class);
         fieldRightClickInv = cfgCls.getField("rightClickInv");
         fieldKeybingInInv = cfgCls.getField("keybingInInv");
         fieldQuickShulkerBox = cfgCls.getField("quickShulkerBox");
         fieldPlaySound = cfgCls.getField("playSound");
         reflectionAvailable = true;
      } catch (Throwable ignored) {
         reflectionAvailable = false;
      }
   }

   private static Object getConfig() {
      ensureInit();
      if (!reflectionAvailable || getConfigMethod == null) {
         return null;
      }
      try {
         return getConfigMethod.invoke(null);
      } catch (Throwable ignored) {
         return null;
      }
   }

   public static boolean isRightClickOpenEnabled() {
      Object cfg = getConfig();
      if (cfg == null) {
         return true;
      }
      try {
         return fieldQuickShulkerBox.getBoolean(cfg) && fieldRightClickInv.getBoolean(cfg);
      } catch (Throwable ignored) {
         return true;
      }
   }

   public static boolean isKeybindOpenEnabled() {
      Object cfg = getConfig();
      if (cfg == null) {
         return true;
      }
      try {
         return fieldQuickShulkerBox.getBoolean(cfg) && fieldKeybingInInv.getBoolean(cfg);
      } catch (Throwable ignored) {
         return true;
      }
   }

   public static boolean isPlaySoundEnabled() {
      Object cfg = getConfig();
      if (cfg == null) {
         return true;
      }
      try {
         return fieldPlaySound.getBoolean(cfg);
      } catch (Throwable ignored) {
         return true;
      }
   }

   public static boolean matchesOpenKeybind(int inputCode, InputConstants.Type type) {
      if (!isKeybindOpenEnabled()) {
         return false;
      }
      ensureInit();
      if (reflectionAvailable && getKeybindingMethod != null && matchesKeyMethod != null) {
         try {
            Object kb = getKeybindingMethod.invoke(null);
            if (kb != null) {
               Object res = matchesKeyMethod.invoke(kb, inputCode, type);
               return Boolean.TRUE.equals(res);
            }
         } catch (Throwable ignored) {
         }
      }
      return type == InputConstants.Type.KEYBOARD && inputCode == InputConstants.KEY_K;
   }
}
