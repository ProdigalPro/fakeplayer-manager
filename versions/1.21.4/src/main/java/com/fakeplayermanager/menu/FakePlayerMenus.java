package com.fakeplayermanager.menu;

import net.fabricmc.fabric.api.screenhandler.v1.ExtendedScreenHandlerType;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;

public final class FakePlayerMenus {
   public static final ExtendedScreenHandlerType<FakeInventoryMenu, FakeInventoryOpenData> FAKE_INVENTORY = Registry.register(
      BuiltInRegistries.MENU,
      ResourceLocation.fromNamespaceAndPath("fakeplayer-manager", "fake_inventory"),
      new ExtendedScreenHandlerType<>(FakeInventoryMenu::new, FakeInventoryOpenData.STREAM_CODEC)
   );

   private FakePlayerMenus() {
   }

   public static void init() {
   }
}
