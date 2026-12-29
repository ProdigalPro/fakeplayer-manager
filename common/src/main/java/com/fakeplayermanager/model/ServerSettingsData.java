package com.fakeplayermanager.model;

public class ServerSettingsData {
   // Default true so creative/admin players aren't blocked unexpectedly; admins can restrict in Settings
   public boolean allowCreativeFakePlayers = true;

   public ServerSettingsData copy() {
      ServerSettingsData s = new ServerSettingsData();
      s.allowCreativeFakePlayers = this.allowCreativeFakePlayers;
      return s;
   }
}
