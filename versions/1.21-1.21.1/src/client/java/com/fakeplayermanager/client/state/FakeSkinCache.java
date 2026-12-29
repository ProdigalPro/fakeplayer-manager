package com.fakeplayermanager.client.state;

import com.fakeplayermanager.client.config.ClientConfig;
import com.fakeplayermanager.model.FpmGson;
import com.google.gson.reflect.TypeToken;
import com.mojang.authlib.GameProfile;
import com.mojang.authlib.properties.Property;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.client.resources.PlayerSkin;

public final class FakeSkinCache {
   private static final Map<String, PlayerSkin> BY_NAME = new ConcurrentHashMap<>();
   private static final Map<UUID, PlayerSkin> BY_UUID = new ConcurrentHashMap<>();
   private static final Map<String, SavedTexture> SAVED_TEXTURES = new ConcurrentHashMap<>();
   private static final Set<String> HYDRATING = ConcurrentHashMap.newKeySet();
   private static volatile boolean diskLoaded = false;

   private FakeSkinCache() {
   }

   public static final class SavedTexture {
      public String uuid;
      public String name;
      public String value;
      public String signature;

      public SavedTexture() {
      }

      public SavedTexture(String uuid, String name, String value, String signature) {
         this.uuid = uuid;
         this.name = name;
         this.value = value;
         this.signature = signature;
      }
   }

   private static Path cachePath() {
      return ClientConfig.configDir().resolve("skin_cache.json");
   }

   public static synchronized void ensureLoaded() {
      if (diskLoaded) {
         return;
      }
      diskLoaded = true;
      Path p = cachePath();
      if (Files.isRegularFile(p)) {
         try {
            String json = Files.readString(p, StandardCharsets.UTF_8);
            Type t = new TypeToken<Map<String, SavedTexture>>() {}.getType();
            Map<String, SavedTexture> loaded = FpmGson.GSON.fromJson(json, t);
            if (loaded != null) {
               SAVED_TEXTURES.putAll(loaded);
            }
         } catch (Exception ignored) {
         }
      }
   }

   private static synchronized void saveDisk() {
      try {
         Path p = cachePath();
         Files.createDirectories(p.getParent());
         Map<String, SavedTexture> snap = new LinkedHashMap<>(SAVED_TEXTURES);
         Path tmp = p.resolveSibling(p.getFileName() + ".tmp");
         Files.writeString(tmp, FpmGson.GSON.toJson(snap), StandardCharsets.UTF_8);
         Files.move(tmp, p, StandardCopyOption.REPLACE_EXISTING);
      } catch (Exception ignored) {
      }
   }

   public static void remember(UUID uuid, String name, PlayerSkin skin) {
      if (skin == null) {
         return;
      }
      if (uuid != null) {
         BY_UUID.put(uuid, skin);
      }
      if (name != null && !name.isBlank()) {
         BY_NAME.put(name.toLowerCase(Locale.ROOT), skin);
      }
   }

   private static void persistProfileTextures(GameProfile profile, UUID fallbackUuid, String fallbackName) {
      if (profile == null || profile.getProperties() == null) {
         return;
      }
      Collection<Property> props = profile.getProperties().get("textures");
      if (props == null || props.isEmpty()) {
         return;
      }
      Property tex = props.iterator().next();
      if (tex == null || tex.value() == null || tex.value().isBlank()) {
         return;
      }
      String normName = (profile.getName() != null && !profile.getName().isBlank())
         ? profile.getName().toLowerCase(Locale.ROOT)
         : (fallbackName != null && !fallbackName.isBlank() ? fallbackName.toLowerCase(Locale.ROOT) : null);
      if (normName == null) {
         return;
      }
      String uuidStr = profile.getId() != null ? profile.getId().toString() : (fallbackUuid != null ? fallbackUuid.toString() : "");
      SavedTexture prev = SAVED_TEXTURES.get(normName);
      if (prev != null && tex.value().equals(prev.value)) {
         return;
      }
      SAVED_TEXTURES.put(normName, new SavedTexture(uuidStr, profile.getName() != null ? profile.getName() : fallbackName, tex.value(), tex.signature()));
      saveDisk();
   }

   public static PlayerSkin resolveSkin(UUID uuid, String name) {
      ensureLoaded();
      Minecraft mc = Minecraft.getInstance();
      ClientPacketListener conn = mc.getConnection();
      if (conn != null) {
         PlayerInfo info = null;
         if (uuid != null) {
            info = conn.getPlayerInfo(uuid);
         }
         if (info == null && name != null && !name.isBlank()) {
            info = conn.getPlayerInfo(name);
            if (info == null) {
               for (PlayerInfo pi : conn.getOnlinePlayers()) {
                  if (pi != null && pi.getProfile() != null && name.equalsIgnoreCase(pi.getProfile().getName())) {
                     info = pi;
                     break;
                  }
               }
            }
         }
         if (info != null && info.getSkin() != null) {
            PlayerSkin liveSkin = info.getSkin();
            remember(info.getProfile().getId(), info.getProfile().getName(), liveSkin);
            remember(uuid, name, liveSkin);
            persistProfileTextures(info.getProfile(), uuid, name);
            return liveSkin;
         }
      }

      if (uuid != null) {
         PlayerSkin cached = BY_UUID.get(uuid);
         if (cached != null) {
            return cached;
         }
      }
      String normName = (name != null && !name.isBlank()) ? name.toLowerCase(Locale.ROOT) : null;
      if (normName != null) {
         PlayerSkin cached = BY_NAME.get(normName);
         if (cached != null) {
            return cached;
         }
      }

      if (normName != null) {
         SavedTexture saved = SAVED_TEXTURES.get(normName);
         if (saved != null && saved.value != null && !saved.value.isBlank()) {
            if (HYDRATING.add(normName)) {
               try {
                  UUID profUuid = uuid;
                  if (profUuid == null && saved.uuid != null && !saved.uuid.isBlank()) {
                     profUuid = UUID.fromString(saved.uuid);
                  }
                  if (profUuid == null) {
                     profUuid = UUID.nameUUIDFromBytes(("OfflinePlayer:" + name).getBytes(StandardCharsets.UTF_8));
                  }
                  Property prop = saved.signature != null && !saved.signature.isBlank()
                     ? new Property("textures", saved.value, saved.signature)
                     : new Property("textures", saved.value);
                  GameProfile gp = new GameProfile(profUuid, saved.name != null ? saved.name : name);
                  gp.getProperties().put("textures", prop);
                  mc.getSkinManager().getOrLoad(gp).thenAccept(skin -> {
                     if (skin != null) {
                        remember(uuid, name, skin);
                     }
                  });
               } catch (Exception ignored) {
               }
            }
         }
      }

      UUID effective = uuid != null
         ? uuid
         : UUID.nameUUIDFromBytes(("OfflinePlayer:" + (name == null ? "Steve" : name)).getBytes(StandardCharsets.UTF_8));
      return DefaultPlayerSkin.get(effective);
   }
}
