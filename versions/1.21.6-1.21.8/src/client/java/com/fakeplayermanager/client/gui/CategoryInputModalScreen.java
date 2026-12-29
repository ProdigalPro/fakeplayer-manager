package com.fakeplayermanager.client.gui;

import com.fakeplayermanager.client.config.ThemeManager;
import com.fakeplayermanager.client.state.ClientStateCache;
import com.fakeplayermanager.model.FakePlayerProfile;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import com.fakeplayermanager.client.compat.KeyEvent;
import com.fakeplayermanager.client.compat.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/**
 * Compact popup for assigning a custom category name from the fake player's right-click submenu.
 */
public class CategoryInputModalScreen extends ResponsiveFpmScreen {
   private final Screen parent;
   private final String targetId;
   private final String displayName;
   private String value;
   private EditBox box;

   public CategoryInputModalScreen(Screen parent, String targetId, String displayName, String currentCategory) {
      super(Component.literal("设置自定义分类"), 236, 118, 254, 126);
      this.parent = parent;
      this.targetId = targetId == null ? "" : targetId;
      this.displayName = (displayName != null && !displayName.isBlank()) ? displayName : this.targetId;
      this.value = currentCategory == null ? "" : currentCategory;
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
   public boolean isPauseScreen() {
      return false;
   }

   @Override
   protected void initScaledWidgets() {
      this.box = new EditBox(this.font, 12, 50, this.canvasW - 24, 16, Component.literal("分类名称"));
      this.box.setMaxLength(24);
      this.box.setValue(this.value);
      this.box.setHint(Component.literal("如：刷铁机 / 猪人塔（留空清除）"));
      this.box.setResponder(v -> this.value = v);
      this.addRenderableWidget(this.box);
      this.setInitialFocus(this.box);
   }

   @Override
   protected void renderScaled(GuiGraphics g, int mouseX, int mouseY, float delta) {
      ThemeManager.Theme theme = ThemeManager.current();
      UiHelper.drawWindow(g, 0, 0, this.canvasW, this.canvasH, theme, theme.gold());
      UiHelper.drawHeader(g, 1, 1, this.canvasW - 2, 24, theme);
      g.drawString(this.font, "自定义分类 · " + UiHelper.truncate(this.font, this.displayName, this.canvasW - 92), 10, 8, theme.text(), false);
      UiHelper.drawCloseButton(g, this.font, this.canvasW - 20, 4, UiHelper.hit((double)mouseX, (double)mouseY, this.canvasW - 20, 4, 16, 16), theme);

      g.drawString(this.font, "输入分类名（留空清除）", 12, 36, theme.muted(), false);

      int btnY = this.canvasH - 25;
      UiHelper.drawButton(g, this.font, 12, btnY, 54, 18, "清除", theme.panelAlt(), theme.border(), theme.muted(), UiHelper.hit((double)mouseX, (double)mouseY, 12, btnY, 54, 18), false);
      UiHelper.drawButton(g, this.font, this.canvasW - 114, btnY, 46, 18, "取消", theme.panelAlt(), theme.border(), theme.text(), UiHelper.hit((double)mouseX, (double)mouseY, this.canvasW - 114, btnY, 46, 18), false);
      UiHelper.drawPrimaryButton(g, this.font, this.canvasW - 64, btnY, 52, 18, "保存", theme.accent(), UiHelper.hit((double)mouseX, (double)mouseY, this.canvasW - 64, btnY, 52, 18), false);
   }

   @Override
   public boolean keyPressed(KeyEvent event) {
      if (event.key() == InputConstants.KEY_RETURN || event.key() == InputConstants.KEY_NUMPADENTER) {
         this.commitAndClose(this.value);
         return true;
      }
      return super.keyPressed(event);
   }

   @Override
   protected boolean onScaledMouseClicked(MouseButtonEvent event, boolean doubled) {
      if (!UiHelper.isLeftMouse(event)) {
         return false;
      }
      double mx = event.x();
      double my = event.y();
      if (UiHelper.hit(mx, my, this.canvasW - 24, 4, 20, 18)) {
         this.onClose();
         return true;
      }
      int btnY = this.canvasH - 25;
      if (UiHelper.hit(mx, my, 12, btnY, 54, 18)) {
         this.commitAndClose("");
         return true;
      }
      if (UiHelper.hit(mx, my, this.canvasW - 114, btnY, 46, 18)) {
         this.onClose();
         return true;
      }
      if (UiHelper.hit(mx, my, this.canvasW - 64, btnY, 52, 18)) {
         this.commitAndClose(this.value);
         return true;
      }
      return false;
   }

   private void commitAndClose(String cat) {
      ClientStateCache.setFakeCategory(this.targetId, FakePlayerProfile.normalizeCategory(cat));
      this.onClose();
   }

   @Override
   public void onClose() {
      if (this.minecraft != null) {
         this.minecraft.setScreen(this.parent);
      }
   }
}
