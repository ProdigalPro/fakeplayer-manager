package com.fakeplayermanager.client.gui;

import com.fakeplayermanager.client.config.ThemeManager;
import com.fakeplayermanager.model.FakeWorkflow;
import com.mojang.blaze3d.platform.InputConstants;
import java.util.function.Consumer;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import com.fakeplayermanager.client.compat.KeyEvent;
import com.fakeplayermanager.client.compat.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/**
 * Popup modal for customizing a workflow's name, custom startup/shutdown switch button labels, and note.
 */
public class WorkflowRenameModalScreen extends ResponsiveFpmScreen {
   private final Screen parent;
   private final FakeWorkflow draft;
   private final boolean creatingNew;
   private final Consumer<FakeWorkflow> onConfirm;
   private EditBox nameBox;
   private EditBox startupLabelBox;
   private EditBox shutdownLabelBox;
   private EditBox noteBox;
   private String nameVal;
   private String startupLabelVal;
   private String shutdownLabelVal;
   private String noteVal;
   private String errorMsg = "";

   public WorkflowRenameModalScreen(Screen parent, FakeWorkflow workflow, boolean creatingNew, Consumer<FakeWorkflow> onConfirm) {
      super(Component.literal(creatingNew ? "新建工作流" : "工作流命名与开关"), 252, 192, 270, 204);
      this.parent = parent;
      this.creatingNew = creatingNew;
      this.draft = workflow != null ? workflow.copy() : new FakeWorkflow();
      this.onConfirm = onConfirm;
      this.nameVal = this.draft.name != null ? this.draft.name : "";
      this.startupLabelVal = this.draft.getStartupButtonLabel();
      this.shutdownLabelVal = this.draft.getShutdownButtonLabel();
      this.noteVal = this.draft.note != null ? this.draft.note : "";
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
      this.nameBox = this.addBox(12, 42, this.canvasW - 24, 16, 32, this.nameVal, "工作流名称");
      this.nameBox.setResponder(v -> this.nameVal = v);

      int halfW = (this.canvasW - 30) / 2;
      this.startupLabelBox = this.addBox(12, 84, halfW, 16, 12, this.startupLabelVal, "如：开机");
      this.startupLabelBox.setResponder(v -> this.startupLabelVal = v);

      this.shutdownLabelBox = this.addBox(18 + halfW, 84, this.canvasW - 30 - halfW, 16, 12, this.shutdownLabelVal, "如：关机");
      this.shutdownLabelBox.setResponder(v -> this.shutdownLabelVal = v);

      this.noteBox = this.addBox(12, 126, this.canvasW - 24, 16, 96, this.noteVal, "备注说明（可选）");
      this.noteBox.setResponder(v -> this.noteVal = v);
      this.setInitialFocus(this.nameBox);
   }

   private EditBox addBox(int x, int y, int w, int h, int maxLen, String val, String hint) {
      EditBox b = new EditBox(this.font, x, y, w, h, Component.literal(hint));
      b.setMaxLength(maxLen);
      b.setValue(val != null ? val : "");
      b.setHint(Component.literal(hint));
      this.addRenderableWidget(b);
      return b;
   }

   @Override
   protected void renderScaled(GuiGraphics g, int mouseX, int mouseY, float delta) {
      ThemeManager.Theme theme = ThemeManager.current();
      UiHelper.drawWindow(g, 0, 0, this.canvasW, this.canvasH, theme, theme.accent());
      UiHelper.drawHeader(g, 1, 1, this.canvasW - 2, 24, theme);
      g.drawString(this.font, this.creatingNew ? "新建空白工作流" : "工作流命名与开关", 10, 8, theme.text(), false);
      UiHelper.drawCloseButton(g, this.font, this.canvasW - 20, 4, UiHelper.hit((double)mouseX, (double)mouseY, this.canvasW - 20, 4, 16, 16), theme);

      int halfW = (this.canvasW - 30) / 2;
      g.drawString(this.font, "工作流名称", 12, 31, theme.muted(), false);
      g.drawString(this.font, "开启开关名称", 12, 73, theme.accent(), false);
      g.drawString(this.font, "关闭开关名称", 18 + halfW, 73, theme.danger(), false);
      g.drawString(this.font, "备注说明（可选）", 12, 115, theme.muted(), false);

      if (!this.errorMsg.isEmpty()) {
         g.drawString(this.font, "⚠ " + this.errorMsg, 12, this.canvasH - 36, theme.danger(), false);
      }

      int btnY = this.canvasH - 24;
      UiHelper.drawButton(g, this.font, this.canvasW - 120, btnY, 46, 18, "取消", theme.panelAlt(), theme.border(), theme.text(), UiHelper.hit((double)mouseX, (double)mouseY, this.canvasW - 120, btnY, 46, 18), false);
      UiHelper.drawPrimaryButton(g, this.font, this.canvasW - 70, btnY, 58, 18, this.creatingNew ? "创建编辑" : "保存", theme.accent(), UiHelper.hit((double)mouseX, (double)mouseY, this.canvasW - 70, btnY, 58, 18), false);
   }

   @Override
   public boolean keyPressed(KeyEvent event) {
      if (event.key() == InputConstants.KEY_RETURN || event.key() == InputConstants.KEY_NUMPADENTER) {
         this.commit();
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
      if (UiHelper.hit(mx, my, this.canvasW - 24, 4, 20, 20)) {
         this.onClose();
         return true;
      }
      int btnY = this.canvasH - 24;
      if (UiHelper.hit(mx, my, this.canvasW - 120, btnY, 46, 18)) {
         this.onClose();
         return true;
      }
      if (UiHelper.hit(mx, my, this.canvasW - 70, btnY, 58, 18)) {
         this.commit();
         return true;
      }
      return false;
   }

   private void commit() {
      String cleanName = this.nameVal == null ? "" : this.nameVal.trim();
      if (cleanName.isEmpty()) {
         this.errorMsg = "工作流名称不能为空";
         return;
      }
      this.draft.name = cleanName;
      String upLbl = this.startupLabelVal == null ? "" : this.startupLabelVal.trim();
      String dnLbl = this.shutdownLabelVal == null ? "" : this.shutdownLabelVal.trim();
      this.draft.startupButtonLabel = upLbl.isEmpty() ? "开机" : upLbl;
      this.draft.shutdownButtonLabel = dnLbl.isEmpty() ? "关机" : dnLbl;
      this.draft.note = this.noteVal == null ? "" : this.noteVal.trim();
      if (this.onConfirm != null) {
         this.onConfirm.accept(this.draft.copy());
      } else {
         this.onClose();
      }
   }

   @Override
   public void onClose() {
      if (this.minecraft != null) {
         this.minecraft.setScreen(this.parent);
      }
   }
}
