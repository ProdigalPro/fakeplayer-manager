package com.fakeplayermanager.client.compat;

import net.minecraft.client.gui.screens.Screen;

public record MouseButtonEvent(double x, double y, int button, boolean shiftDown, boolean ctrlDown, boolean altDown) {
   public MouseButtonEvent(double x, double y, int button) {
      this(x, y, button, Screen.hasShiftDown(), Screen.hasControlDown(), Screen.hasAltDown());
   }

   public int input() {
      return this.button;
   }

   public boolean hasShiftDown() {
      return this.shiftDown;
   }

   public boolean hasControlDown() {
      return this.ctrlDown;
   }

   public boolean hasAltDown() {
      return this.altDown;
   }
}
