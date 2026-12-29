package com.fakeplayermanager.client.compat;

import com.fakeplayermanager.client.gui.FakeInventoryScreen;
import com.fakeplayermanager.client.gui.ResponsiveFpmScreen;
import java.util.List;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.gui.handlers.IGuiContainerHandler;
import mezz.jei.api.gui.handlers.IGuiProperties;
import mezz.jei.api.registration.IGuiHandlerRegistration;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.resources.ResourceLocation;

/**
 * Optional JEI integration plugin (loaded only when JEI is installed).
 * 1. Reports exact 1:1 screen-space bounds of open floating Ender Chest / Quick Action drawers
 *    in `FakeInventoryScreen` so JEI avoids them cleanly.
 * 2. Registers a generic `IScreenHandler` for ALL `ResponsiveFpmScreen` pages & modal popups
 *    so JEI stays visible on every page and popup; modal popups reuse their parent page's bounds
 *    so opening popups never alters JEI's layout while rendering strictly above JEI.
 */
public final class FpmJeiPlugin implements IModPlugin {
   private static final ResourceLocation PLUGIN_UID = ResourceLocation.fromNamespaceAndPath("fakeplayer-manager", "jei_plugin");

   @Override
   public ResourceLocation getPluginUid() {
      return PLUGIN_UID;
   }

   @Override
   public void registerGuiHandlers(IGuiHandlerRegistration registration) {
      registration.addGuiContainerHandler(FakeInventoryScreen.class, new IGuiContainerHandler<>() {
         @Override
         public List<Rect2i> getGuiExtraAreas(FakeInventoryScreen screen) {
            return screen.getJeiExtraAreas();
         }
      });

      registration.addGenericGuiScreenHandler(ResponsiveFpmScreen.class, screen -> {
         if (!(screen instanceof ResponsiveFpmScreen fpm)) {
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
         final Class<? extends Screen> screenCls = fpm.getClass();
         return new IGuiProperties() {
            @Override
            public Class<? extends Screen> screenClass() {
               return screenCls;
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
}
