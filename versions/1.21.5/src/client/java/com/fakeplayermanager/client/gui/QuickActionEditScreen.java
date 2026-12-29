package com.fakeplayermanager.client.gui;

import com.fakeplayermanager.client.config.ThemeManager;
import com.fakeplayermanager.client.state.ClientStateCache;
import com.fakeplayermanager.model.QuickActionEntry;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import com.fakeplayermanager.client.compat.MouseButtonEvent;
import net.minecraft.network.chat.Component;

public class QuickActionEditScreen extends ResponsiveFpmScreen {
   private static final String[] MODES = new String[]{"once", "continuous", "interval", "perTick"};
   private static final String[] MODE_LABELS = new String[]{"单次", "持续", "定时", "每刻"};
   private final Screen parent;
   private final int editIndex;
   private final QuickActionEntry draft;
   private EditBox labelBox;
   private EditBox ticksBox;
   private EditBox noteBox;
   private EditBox customCmdBox;
   private boolean suppressNoteResponder = false;
   private String validationError = "";

   public QuickActionEditScreen(Screen parent, int editIndex, QuickActionEntry initial) {
      super(Component.literal(editIndex < 0 ? "新增快捷指令" : "编辑快捷指令"), 286, 266, 304, 276);
      this.parent = parent;
      this.editIndex = editIndex;
      this.draft = initial != null ? initial.copy() : new QuickActionEntry("attack", "左键攻击", "#E8EDF5", "once", 10, 0);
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
   protected void initScaledWidgets() {
      int halfW = (this.canvasW - 30) / 2;
      int rightX = 18 + halfW;
      this.labelBox = new EditBox(this.font, 12, 39, halfW, 16, Component.literal("显示文字"));
      this.labelBox.setMaxLength(40);
      this.labelBox.setValue(this.draft.getChineseLabel());
      this.labelBox.setResponder(v -> this.draft.label = v);
      this.addRenderableWidget(this.labelBox);

      this.ticksBox = new EditBox(this.font, 12, 114, 62, 16, Component.literal("游戏刻"));
      this.ticksBox.setMaxLength(8);
      this.ticksBox.setValue(String.valueOf(Math.max(1, this.draft.ticks)));
      this.ticksBox.setResponder(v -> {
         try {
            int parsed = Integer.parseInt(v.trim());
            if (parsed > 0) {
               this.draft.ticks = parsed;
               this.refreshAutoNoteIfEnabled();
            }
         } catch (NumberFormatException ignored) {
         }
      });
      this.addRenderableWidget(this.ticksBox);

      this.customCmdBox = new EditBox(this.font, rightX, 114, this.canvasW - 30 - halfW, 16, Component.literal("自定义命令"));
      this.customCmdBox.setMaxLength(128);
      this.customCmdBox.setValue(this.draft.customCommand != null ? this.draft.customCommand : "");
      this.customCmdBox.setHint(Component.literal("支持 {name}"));
      this.customCmdBox.setResponder(v -> this.draft.customCommand = v);
      this.addRenderableWidget(this.customCmdBox);

      this.noteBox = new EditBox(this.font, 12, 152, this.canvasW - 24, 16, Component.literal("中文注释"));
      this.noteBox.setMaxLength(120);
      if (this.draft.noteAuto) {
         this.draft.note = QuickActionEntry.generateAutoNote(this.draft.cmd, this.draft.mode, this.draft.ticks);
      }
      this.noteBox.setValue(this.draft.note != null ? this.draft.note : "");
      this.noteBox.setResponder(v -> {
         if (!this.suppressNoteResponder) {
            this.draft.note = v;
            this.draft.noteAuto = false;
         }
      });
      this.addRenderableWidget(this.noteBox);
   }

   private void refreshAutoNoteIfEnabled() {
      if (this.draft.noteAuto) {
         this.draft.note = QuickActionEntry.generateAutoNote(this.draft.cmd, this.draft.mode, this.draft.ticks);
         if (this.noteBox != null) {
            this.suppressNoteResponder = true;
            this.noteBox.setValue(this.draft.note);
            this.suppressNoteResponder = false;
         }
      }
   }

   @Override
   protected void renderScaled(GuiGraphics g, int mouseX, int mouseY, float delta) {
      ThemeManager.Theme theme = ThemeManager.current();
      int halfW = (this.canvasW - 30) / 2;
      int rightX = 18 + halfW;
      int rightW = this.canvasW - 30 - halfW;

      UiHelper.drawWindow(g, 0, 0, this.canvasW, this.canvasH, theme);
      UiHelper.drawHeader(g, 1, 1, this.canvasW - 2, 24, theme);
      String title = this.editIndex < 0 ? "新增快捷指令" : "编辑快捷指令";
      g.drawString(this.font, title, 10, 8, theme.text(), false);
      UiHelper.drawCloseButton(g, this.font, this.canvasW - 20, 4, UiHelper.hit((double)mouseX, (double)mouseY, this.canvasW - 20, 4, 16, 16), theme);

      g.drawString(this.font, "按钮文字", 12, 29, theme.muted(), false);
      boolean isEditing = this.editIndex >= 0;
      boolean showSwitchBtn = !isEditing || QuickActionEntry.hasSiblingVariant(this.draft.cmd);
      if (showSwitchBtn) {
         g.drawString(this.font, isEditing ? "切换同种指令" : "指令类型（点击切换）", rightX, 29, theme.muted(), false);
         String btnLabel = isEditing
            ? this.draft.siblingSwitchLabel()
            : QuickActionEntry.commandDisplayName(this.draft.cmd);
         UiHelper.drawButton(
            g, this.font, rightX, 39, rightW, 16,
            UiHelper.truncate(this.font, btnLabel, rightW - 8),
            theme.panelAlt(), theme.accent(), theme.text(),
            UiHelper.hit((double)mouseX, (double)mouseY, rightX, 39, rightW, 16), false
         );
      } else {
         g.drawString(this.font, "当前指令", rightX, 29, theme.muted(), false);
         g.drawString(this.font, UiHelper.truncate(this.font, QuickActionEntry.commandDisplayName(this.draft.cmd), rightW), rightX, 43, theme.text(), false);
      }

      boolean modeSupported = QuickActionEntry.supportsMode(this.draft.cmd);
      g.drawString(this.font, "执行模式" + (modeSupported ? "" : "（无需模式）"), 12, 64, theme.muted(), false);
      int modeGap = 3;
      int modeW = (this.canvasW - 24 - modeGap * (MODES.length - 1)) / MODES.length;
      for (int i = 0; i < MODES.length; i++) {
         int mx = 12 + i * (modeW + modeGap);
         int curW = i == MODES.length - 1 ? (this.canvasW - 12 - mx) : modeW;
         boolean sel = MODES[i].equals(this.draft.mode) && modeSupported;
         UiHelper.drawSelectableButton(
            g, this.font, mx, 75, curW, 18, MODE_LABELS[i], theme.accent(), sel,
            UiHelper.hit((double)mouseX, (double)mouseY, mx, 75, curW, 18), !modeSupported
         );
      }

      boolean isPerTick = modeSupported && "perTick".equals(this.draft.mode);
      g.drawString(this.font, isPerTick ? "每刻次数" : "间隔(刻)", 12, 102, theme.muted(), false);
      g.drawString(
         this.font,
         isPerTick ? "次/刻" : ("=" + QuickActionEntry.formatSeconds(Math.max(1, this.draft.ticks)) + "s"),
         78, 118, theme.accent(), false
      );
      g.drawString(this.font, "自定义命令", rightX, 102, theme.muted(), false);

      g.drawString(this.font, "注释说明", 12, 140, theme.muted(), false);
      if (!this.draft.noteAuto) {
         String recLabel = "恢复自动";
         int rw = this.font.width(recLabel) + 10;
         UiHelper.drawButton(g, this.font, this.canvasW - 12 - rw, 136, rw, 14, recLabel, theme.panelAlt(), theme.gold(), theme.gold(), UiHelper.hit((double)mouseX, (double)mouseY, this.canvasW - 12 - rw, 136, rw, 14), false);
      } else {
         g.drawString(this.font, "自动生成", this.canvasW - 52, 140, theme.accent(), false);
      }

      g.drawString(this.font, "色标", 12, 176, theme.muted(), false);
      for (int i = 0; i < QuickActionEntry.COLOR_PALETTE.length; i++) {
         String hex = QuickActionEntry.COLOR_PALETTE[i];
         int cx = 12 + i * 16;
         int cy = 188;
         int col = ThemeManager.parseColorHex(hex, theme.accent());
         g.fill(cx, cy, cx + 13, cy + 13, col);
         if (hex.equalsIgnoreCase(this.draft.color)) {
            UiHelper.drawOutline(g, cx - 1, cy - 1, 15, 15, -1);
         }
      }

      int px = 12;
      int py = 207;
      int pw = this.canvasW - 24;
      int ph = 24;
      UiHelper.drawPanel(g, px, py, pw, ph, theme.panel(), theme.border());
      int chipColor = ThemeManager.parseColorHex(this.draft.color, theme.accent());
      g.fill(px + 5, py + 5, px + 8, py + 19, chipColor);
      g.drawString(this.font, UiHelper.truncate(this.font, this.draft.getChineseLabel() + " · /" + this.draft.buildCommand("假人_1", "你"), pw - 18), px + 12, py + 8, theme.text(), false);

      if (!this.validationError.isEmpty()) {
         g.drawString(this.font, "⚠ " + UiHelper.truncate(this.font, this.validationError, this.canvasW - 24), 12, this.canvasH - 35, theme.danger(), false);
      }
      int btnY = this.canvasH - 24;
      if (this.editIndex >= 0) {
         boolean delHov = UiHelper.hit((double)mouseX, (double)mouseY, 12, btnY, 48, 18);
         UiHelper.drawButton(g, this.font, 12, btnY, 48, 18, "删除", theme.panelAlt(), delHov ? theme.danger() : theme.border(), theme.danger(), delHov, false);
      }
      UiHelper.drawButton(g, this.font, this.canvasW - 114, btnY, 48, 18, "取消", theme.panelAlt(), theme.border(), theme.text(), UiHelper.hit((double)mouseX, (double)mouseY, this.canvasW - 114, btnY, 48, 18), false);
      UiHelper.drawPrimaryButton(g, this.font, this.canvasW - 62, btnY, 50, 18, "保存", theme.accent(), UiHelper.hit((double)mouseX, (double)mouseY, this.canvasW - 62, btnY, 50, 18), false);
   }

   @Override
   protected boolean onScaledMouseClicked(MouseButtonEvent event, boolean doubled) {
      if (!UiHelper.isLeftMouse(event)) {
         return false;
      }
      double mx = event.x();
      double my = event.y();
      int halfW = (this.canvasW - 30) / 2;
      int rightX = 18 + halfW;
      int rightW = this.canvasW - 30 - halfW;

      if (UiHelper.hit(mx, my, this.canvasW - 22, 4, 18, 18)) {
         this.onClose();
         return true;
      } else if (UiHelper.hit(mx, my, rightX, 39, rightW, 16) && (this.editIndex < 0 || QuickActionEntry.hasSiblingVariant(this.draft.cmd))) {
         if (this.editIndex < 0) {
            int idx = 0;
            for (int i = 0; i < QuickActionEntry.COMMAND_TYPES.length; i++) {
               if (QuickActionEntry.COMMAND_TYPES[i].equals(this.draft.cmd)) {
                  idx = i;
                  break;
               }
            }
            this.draft.cmd = QuickActionEntry.COMMAND_TYPES[(idx + 1) % QuickActionEntry.COMMAND_TYPES.length];
            this.draft.label = QuickActionEntry.commandDisplayName(this.draft.cmd);
            if (this.labelBox != null) {
               this.labelBox.setValue(this.draft.label);
            }
         } else if (QuickActionEntry.isModeToggleSibling(this.draft.cmd)) {
            this.draft.mode = "perTick".equals(this.draft.mode) ? "interval" : "perTick";
         } else {
            String prevDefault = QuickActionEntry.commandDisplayName(this.draft.cmd);
            this.draft.cmd = this.draft.nextSiblingCommand();
            if (this.draft.label == null || this.draft.label.isBlank() || this.draft.label.trim().equals(prevDefault)) {
               this.draft.label = QuickActionEntry.commandDisplayName(this.draft.cmd);
               if (this.labelBox != null) {
                  this.labelBox.setValue(this.draft.label);
               }
            }
         }
         this.refreshAutoNoteIfEnabled();
         return true;
      } else {
         if (QuickActionEntry.supportsMode(this.draft.cmd)) {
            int modeGap = 3;
            int modeW = (this.canvasW - 24 - modeGap * (MODES.length - 1)) / MODES.length;
            for (int ix = 0; ix < MODES.length; ix++) {
               int rx = 12 + ix * (modeW + modeGap);
               int curW = ix == MODES.length - 1 ? (this.canvasW - 12 - rx) : modeW;
               if (UiHelper.hit(mx, my, rx, 75, curW, 18)) {
                  this.draft.mode = MODES[ix];
                  this.refreshAutoNoteIfEnabled();
                  return true;
               }
            }
         }

         if (!this.draft.noteAuto) {
            String recLabel = "恢复自动";
            int rw = this.font.width(recLabel) + 10;
            if (UiHelper.hit(mx, my, this.canvasW - 12 - rw, 136, rw, 14)) {
               this.draft.noteAuto = true;
               this.refreshAutoNoteIfEnabled();
               return true;
            }
         }

         for (int ixx = 0; ixx < QuickActionEntry.COLOR_PALETTE.length; ixx++) {
            int cx = 12 + ixx * 16;
            if (UiHelper.hit(mx, my, cx, 188, 13, 13)) {
               this.draft.color = QuickActionEntry.COLOR_PALETTE[ixx];
               return true;
            }
         }

         int btnY = this.canvasH - 24;
         if (this.editIndex >= 0 && UiHelper.hit(mx, my, 12, btnY, 48, 18)) {
            this.deleteAndClose();
            return true;
         }
         if (UiHelper.hit(mx, my, this.canvasW - 114, btnY, 48, 18)) {
            this.onClose();
            return true;
         } else if (UiHelper.hit(mx, my, this.canvasW - 62, btnY, 50, 18)) {
            this.saveAndClose();
            return true;
         } else {
            return false;
         }
      }
   }

   private void saveAndClose() {
      if ("custom".equals(this.draft.cmd) && (this.draft.customCommand == null || this.draft.customCommand.isBlank())) {
         this.validationError = "选择“自定义指令”时，请先填写右侧的自定义命令";
         return;
      }
      this.validationError = "";
      List<QuickActionEntry> updated = new ArrayList<>();

      for (QuickActionEntry e : ClientStateCache.getQuickActions()) {
         updated.add(e.copy());
      }

      if (this.draft.label == null || this.draft.label.isBlank()) {
         this.draft.label = QuickActionEntry.commandDisplayName(this.draft.cmd);
      }

      if (this.editIndex >= 0 && this.editIndex < updated.size()) {
         updated.set(this.editIndex, this.draft.copy());
      } else {
         this.draft.order = updated.size();
         updated.add(this.draft.copy());
      }

      ClientStateCache.saveQuickActions(updated);
      this.onClose();
   }

   private void deleteAndClose() {
      List<QuickActionEntry> cur = ClientStateCache.getQuickActions();
      List<QuickActionEntry> updated = new ArrayList<>();
      for (int i = 0; i < cur.size(); i++) {
         if (i != this.editIndex) {
            updated.add(cur.get(i).copy());
         }
      }
      ClientStateCache.saveQuickActions(updated);
      this.onClose();
   }

   public void onClose() {
      if (this.minecraft != null) {
         this.minecraft.setScreen(this.parent);
      }
   }
}
