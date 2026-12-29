package com.fakeplayermanager.client.gui;

import com.fakeplayermanager.client.config.ThemeManager;
import com.fakeplayermanager.client.state.ClientStateCache;
import com.fakeplayermanager.model.FakePlayerProfile;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import com.fakeplayermanager.client.compat.MouseButtonEvent;
import net.minecraft.network.chat.Component;

public class OverwriteConfirmScreen extends ResponsiveFpmScreen {
   private final Screen parent;
   private final FakePlayerProfile profile;
   private final FakePlayerProfile existing;
   private String selectedMode = "full";
   private List<Component> pendingTooltip = null;

   public OverwriteConfirmScreen(Screen parent, FakePlayerProfile profile, FakePlayerProfile existing) {
      super(Component.literal("已存在同名假人档案"), 266, 204, 286, 214);
      this.parent = parent;
      this.profile = profile;
      this.existing = existing;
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
      this.pendingTooltip = null;
      UiHelper.drawWindow(g, 0, 0, this.canvasW, this.canvasH, theme);
      UiHelper.drawHeader(g, 1, 1, this.canvasW - 2, 24, theme);
      g.drawString(this.font, "已存在同名档案", 10, 8, theme.text(), false);
      UiHelper.drawCloseButton(g, this.font, this.canvasW - 20, 4, UiHelper.hit((double)mouseX, (double)mouseY, this.canvasW - 20, 4, 16, 16), theme);
      int y = 31;
      g.drawString(this.font, UiHelper.truncate(this.font, this.existing.getDisplayResolved() + " (" + this.existing.id + ") #" + this.existing.numericId, this.canvasW - 24), 12, y, theme.text(), false);
      y += 14;
      g.drawString(this.font, "选择保存方式（悬停看说明）：", 12, y, theme.muted(), false);
      y += 13;
      this.drawOption(g, 12, y, this.canvasW - 24, 30, "full", "完整覆盖（推荐）", "同步覆盖档案与在场假人坐标、朝向及备注", mouseX, mouseY, theme);
      y += 34;
      this.drawOption(g, 12, y, this.canvasW - 24, 30, "profile_only", "仅覆盖档案", "仅更新存档配置，不改动当前在场假人状态", mouseX, mouseY, theme);
      y += 34;
      this.drawOption(g, 12, y, this.canvasW - 24, 30, "save_as_new", "另存为新档案 (#" + ClientStateCache.getNextNumericId() + ")", "保留原档案，自动分配新编号创建独立档案", mouseX, mouseY, theme);
      int btnY = this.canvasH - 26;
      UiHelper.drawButton(g, this.font, this.canvasW - 122, btnY, 50, 18, "取消", theme.panelAlt(), theme.border(), theme.text(), UiHelper.hit((double)mouseX, (double)mouseY, this.canvasW - 122, btnY, 50, 18), false);
      UiHelper.drawPrimaryButton(g, this.font, this.canvasW - 68, btnY, 56, 18, "确认保存", theme.accent(), UiHelper.hit((double)mouseX, (double)mouseY, this.canvasW - 68, btnY, 56, 18), false);
   }

   private void drawOption(GuiGraphics g, int x, int y, int w, int h, String mode, String title, String desc, int mx, int my, ThemeManager.Theme theme) {
      boolean sel = this.selectedMode.equals(mode);
      boolean hov = UiHelper.hit((double)mx, (double)my, x, y, w, h);
      UiHelper.drawSharpCard(g, x, y, w, h, theme.accent(), sel, hov, theme);
      int rx = x + 8;
      int ry = y + 10;
      g.fill(rx, ry, rx + 10, ry + 10, theme.panelAlt());
      UiHelper.drawOutline(g, rx, ry, 10, 10, sel ? theme.accent() : theme.border());
      if (sel) {
         g.fill(rx + 3, ry + 3, rx + 7, ry + 7, theme.accent());
      }
      g.drawString(this.font, UiHelper.truncate(this.font, title, w - 28), x + 23, y + 5, sel ? theme.accent() : theme.text(), false);
      g.drawString(this.font, UiHelper.truncate(this.font, desc, w - 28), x + 23, y + 16, theme.muted(), false);
      if (hov) {
         this.pendingTooltip = UiHelper.buildCommandTooltip(title, "", desc);
      }
   }

   @Override
   protected void renderUnscaledOverlay(GuiGraphics g, int screenMouseX, int screenMouseY, float delta) {
      if (this.pendingTooltip != null) {
         g.setComponentTooltipForNextFrame(this.font, this.pendingTooltip, screenMouseX, screenMouseY);
      }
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
      } else {
         int y = 58;
         if (UiHelper.hit(mx, my, 12, y, this.canvasW - 24, 30)) {
            this.selectedMode = "full";
            return true;
         } else {
            y += 34;
            if (UiHelper.hit(mx, my, 12, y, this.canvasW - 24, 30)) {
               this.selectedMode = "profile_only";
               return true;
            } else {
               y += 34;
               if (UiHelper.hit(mx, my, 12, y, this.canvasW - 24, 30)) {
                  this.selectedMode = "save_as_new";
                  return true;
               } else {
                  int btnY = this.canvasH - 26;
                  if (UiHelper.hit(mx, my, this.canvasW - 122, btnY, 50, 18)) {
                     this.onClose();
                     return true;
                  } else if (UiHelper.hit(mx, my, this.canvasW - 68, btnY, 56, 18)) {
                     ClientStateCache.saveProfile(this.profile, this.selectedMode);
                     this.onClose();
                     return true;
                  } else {
                     return false;
                  }
               }
            }
         }
      }
   }

   public void onClose() {
      if (this.minecraft != null) {
         this.minecraft.setScreen(this.parent);
      }
   }
}
