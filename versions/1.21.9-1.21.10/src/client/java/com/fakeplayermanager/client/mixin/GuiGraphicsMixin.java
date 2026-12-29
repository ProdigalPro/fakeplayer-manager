package com.fakeplayermanager.client.mixin;

import com.fakeplayermanager.client.gui.ResponsiveFpmScreen;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipPositioner;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Suppresses underlying JEI/screen tooltips ONLY when the mouse is over an active FPM above-JEI overlay
 * (secondary submenu, context menu, dropdown, or modal popup) during the pre-afterExtract pass,
 * without modifying JEI's layout in any way.
 */
@Mixin(GuiGraphics.class)
public abstract class GuiGraphicsMixin {
   @Inject(
      method = "setTooltipForNextFrameInternal(Lnet/minecraft/client/gui/Font;Ljava/util/List;IILnet/minecraft/client/gui/screens/inventory/tooltip/ClientTooltipPositioner;Lnet/minecraft/resources/ResourceLocation;Z)V",
      at = @At("HEAD"),
      cancellable = true
   )
   private void fpm$suppressUnderlyingDeferredTooltip(
      Font font,
      List<ClientTooltipComponent> components,
      int x,
      int y,
      ClientTooltipPositioner positioner,
      ResourceLocation style,
      boolean force,
      CallbackInfo ci
   ) {
      if (ResponsiveFpmScreen.shouldSuppressPreJeiTooltip(Minecraft.getInstance(), x, y)) {
         ci.cancel();
      }
   }

   @Inject(
      method = "renderTooltip(Lnet/minecraft/client/gui/Font;Ljava/util/List;IILnet/minecraft/client/gui/screens/inventory/tooltip/ClientTooltipPositioner;Lnet/minecraft/resources/ResourceLocation;)V",
      at = @At("HEAD"),
      cancellable = true
   )
   private void fpm$suppressUnderlyingImmediateTooltip(
      Font font,
      List<ClientTooltipComponent> components,
      int x,
      int y,
      ClientTooltipPositioner positioner,
      ResourceLocation style,
      CallbackInfo ci
   ) {
      if (ResponsiveFpmScreen.shouldSuppressPreJeiTooltip(Minecraft.getInstance(), x, y)) {
         ci.cancel();
      }
   }
}
