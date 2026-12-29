package com.fakeplayermanager.client.compat;

import com.mojang.blaze3d.platform.InputConstants;

public record KeyEvent(int key, int scancode, int modifiers) {
   public int input() {
      return this.key;
   }

   public boolean isEscape() {
      return this.key == InputConstants.KEY_ESCAPE;
   }

   public boolean hasShiftDown() {
      return (this.modifiers & 1) != 0;
   }

   public boolean hasControlDown() {
      return (this.modifiers & 2) != 0;
   }

   public boolean hasAltDown() {
      return (this.modifiers & 4) != 0;
   }
}
