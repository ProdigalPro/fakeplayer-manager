package com.fakeplayermanager.client.gui;

import com.fakeplayermanager.client.config.ThemeManager;
import com.fakeplayermanager.client.state.ClientStateCache;
import com.fakeplayermanager.model.FakePlayerProfile;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import com.fakeplayermanager.client.compat.MouseButtonEvent;
import net.minecraft.network.chat.Component;

public class DeleteConfirmScreen extends ResponsiveFpmScreen {
   private final Screen parent;
   private final FakePlayerProfile profile;
   private boolean alsoKill = true;

   public DeleteConfirmScreen(Screen parent, FakePlayerProfile profile) {
      super(Component.literal("删除假人档案"), 258, 152, 278, 164);
      this.parent = parent;
      this.profile = profile;
   }

   @Override
   public boolean isAboveJeiModal() {
      return true;
   }

   @Override
   public Screen getModalParentScreen() {
      return this.parent;
   }

   @Override
   protected void renderScaled(GuiGraphics g, int mouseX, int mouseY, float delta) {
      ThemeManager.Theme theme = ThemeManager.current();
      UiHelper.drawWindow(g, 0, 0, this.canvasW, this.canvasH, theme, theme.danger());
      UiHelper.drawHeader(g, 1, 1, this.canvasW - 2, 24, theme);
      g.drawString(this.font, "删除假人档案", 10, 8, theme.text(), false);
      UiHelper.drawCloseButton(g, this.font, this.canvasW - 20, 4, UiHelper.hit((double)mouseX, (double)mouseY, this.canvasW - 20, 4, 16, 16), theme);
      g.drawString(
         this.font, UiHelper.truncate(this.font, this.profile.getDisplayResolved() + " (" + this.profile.id + ") #" + this.profile.numericId, this.canvasW - 24), 12, 34, theme.text(), false
      );
      g.drawString(this.font, UiHelper.truncate(this.font, "删除后不可撤销，操作将记录日志。", this.canvasW - 24), 12, 48, theme.muted(), false);
      int cbX = 12;
      int cbY = 69;
      UiHelper.drawCheckbox(g, cbX, cbY, this.alsoKill, false, theme);
      g.drawString(this.font, "同时召回在场假人实体", cbX + 16, cbY + 2, theme.text(), false);
      g.drawString(this.font, UiHelper.truncate(this.font, this.alsoKill ? "勾选将一并下线该假人" : "仅删档案，保留世界中的假人", this.canvasW - 36), cbX + 16, cbY + 15, theme.muted(), false);
      int btnY = this.canvasH - 26;
      UiHelper.drawButton(g, this.font, this.canvasW - 122, btnY, 50, 18, "取消", theme.panelAlt(), theme.border(), theme.text(), UiHelper.hit((double)mouseX, (double)mouseY, this.canvasW - 122, btnY, 50, 18), false);
      UiHelper.drawPrimaryButton(g, this.font, this.canvasW - 68, btnY, 56, 18, "删除档案", theme.danger(), UiHelper.hit((double)mouseX, (double)mouseY, this.canvasW - 68, btnY, 56, 18), false);
   }

   @Override
   protected boolean onScaledMouseClicked(MouseButtonEvent event, boolean doubled) {
      if (!UiHelper.isLeftMouse(event)) {
         return false;
      }
      double mx = event.x();
      double my = event.y();
      if (UiHelper.hit(mx, my, this.canvasW - 22, 4, 18, 18)) {
         this.onClose();
         return true;
      } else if (UiHelper.hit(mx, my, 12, 66, this.canvasW - 24, 24)) {
         this.alsoKill = !this.alsoKill;
         return true;
      } else {
         int btnY = this.canvasH - 26;
         if (UiHelper.hit(mx, my, this.canvasW - 122, btnY, 50, 18)) {
            this.onClose();
            return true;
         } else if (UiHelper.hit(mx, my, this.canvasW - 68, btnY, 56, 18)) {
            ClientStateCache.deleteProfile(this.profile.id, this.alsoKill);
            this.onClose();
            return true;
         } else {
            return false;
         }
      }
   }

   public void onClose() {
      if (this.minecraft != null) {
         this.minecraft.setScreen(this.parent);
      }
   }
}
