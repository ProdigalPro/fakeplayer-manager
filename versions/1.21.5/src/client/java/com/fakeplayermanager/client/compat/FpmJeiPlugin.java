package com.fakeplayermanager.client.compat;

import com.fakeplayermanager.client.gui.*;
import java.util.List;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.gui.handlers.IGuiContainerHandler;
import mezz.jei.api.gui.handlers.IGuiProperties;
import mezz.jei.api.registration.IGuiHandlerRegistration;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.resources.ResourceLocation;

public final class FpmJeiPlugin implements IModPlugin {
   private static final ResourceLocation PLUGIN_UID = ResourceLocation.fromNamespaceAndPath("fakeplayer-manager", "jei_plugin");

   @Override
   public ResourceLocation getPluginUid() {
      return PLUGIN_UID;
   }

   private static <T extends ResponsiveFpmScreen> void registerFpmScreen(IGuiHandlerRegistration registration, Class<T> screenClass) {
      registration.addGuiScreenHandler(screenClass, fpm -> {
         if (fpm == null) {
            return null;
         }
         int[] bounds = fpm.getJeiAnchorBounds();
         int guiLeft = bounds[0];
         int guiTop = bounds[1];
         int guiXSize = bounds[2];
         int guiYSize = bounds[3];
         int screenW = fpm.width;
         int screenH = fpm.height;
         if (guiXSize <= 0 || guiYSize <= 0 || screenW <= 0 || screenH <= 0) {
            return null;
         }
         final Class<? extends Screen> cls = fpm.getClass();
         return new IGuiProperties() {
            @Override
            public Class<? extends Screen> screenClass() {
               return cls;
            }

            @Override
            public int guiLeft() {
               return guiLeft;
            }

            @Override
            public int guiTop() {
               return guiTop;
            }

            @Override
            public int guiXSize() {
               return guiXSize;
            }

            @Override
            public int guiYSize() {
               return guiYSize;
            }

            @Override
            public int screenWidth() {
               return screenW;
            }

            @Override
            public int screenHeight() {
               return screenH;
            }
         };
      });
   }

   @Override
   public void registerGuiHandlers(IGuiHandlerRegistration registration) {
      registration.addGuiContainerHandler(FakeInventoryScreen.class, new IGuiContainerHandler<>() {
         @Override
         public List<Rect2i> getGuiExtraAreas(FakeInventoryScreen screen) {
            return screen.getJeiExtraAreas();
         }
      });

      registerFpmScreen(registration, FakePlayerManagerScreen.class);
      registerFpmScreen(registration, WorkflowStudioScreen.class);
      registerFpmScreen(registration, CarpetCommandsScreen.class);
      registerFpmScreen(registration, SettingsScreen.class);
      registerFpmScreen(registration, SilencedMessagesScreen.class);
      registerFpmScreen(registration, CategoryInputModalScreen.class);
      registerFpmScreen(registration, DeleteConfirmScreen.class);
      registerFpmScreen(registration, EditProfileModalScreen.class);
      registerFpmScreen(registration, FakePlayerDetailModalScreen.class);
      registerFpmScreen(registration, FakePlayerDisambiguateScreen.class);
      registerFpmScreen(registration, OverwriteConfirmScreen.class);
      registerFpmScreen(registration, QuickActionEditScreen.class);
      registerFpmScreen(registration, WorkflowFakesModalScreen.class);
      registerFpmScreen(registration, WorkflowGuideModalScreen.class);
      registerFpmScreen(registration, WorkflowRenameModalScreen.class);
      registerFpmScreen(registration, WorkflowScheduleModalScreen.class);
      registerFpmScreen(registration, WorkflowStepModalScreen.class);
   }
}
