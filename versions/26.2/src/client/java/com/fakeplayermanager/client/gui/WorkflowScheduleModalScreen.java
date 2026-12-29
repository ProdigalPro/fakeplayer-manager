package com.fakeplayermanager.client.gui;

import com.fakeplayermanager.client.config.ThemeManager;
import com.fakeplayermanager.model.FakeWorkflow;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/**
 * Dedicated Schedule Configuration Popup opened by left-clicking the "定时" button on a workflow overview card.
 * Saving a valid schedule marks `workflow.scheduleConfigured = true` and unlocks the "定时运行" button.
 */
public class WorkflowScheduleModalScreen extends ResponsiveFpmScreen {
   private static final int[] DELAY_PRESETS = new int[]{10, 30, 60, 300};
   private static final String[] DELAY_LABELS = new String[]{"10秒", "30秒", "1分", "5分"};
   private static final int[] RUN_PRESETS = new int[]{60, 300, 600, 1800};
   private static final String[] RUN_LABELS = new String[]{"1分", "5分", "10分", "30分"};
   private static final int[] COOL_PRESETS = new int[]{30, 60, 300, 600};
   private static final String[] COOL_LABELS = new String[]{"30秒", "1分", "5分", "10分"};

   private final Screen parent;
   private final FakeWorkflow draft;
   private final Consumer<FakeWorkflow> onSaved;
   private EditBox delayBox;
   private EditBox runBox;
   private EditBox coolBox;
   private String errorMsg = "";
   private List<Component> pendingTooltip = null;

   public WorkflowScheduleModalScreen(Screen parent, FakeWorkflow workflow, Consumer<FakeWorkflow> onSaved) {
      super(Component.literal("定时运行设置"), 260, 224, 278, 234);
      this.parent = parent;
      this.draft = workflow != null ? workflow.copy() : new FakeWorkflow();
      this.onSaved = onSaved;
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
      this.delayBox = this.addNumBox(18, 54, 48, this.draft.delayedStartSeconds, v -> this.draft.delayedStartSeconds = Math.max(0, v));
      this.runBox = this.addNumBox(18, 104, 48, this.draft.runDurationSeconds, v -> this.draft.runDurationSeconds = Math.max(5, v));
      this.coolBox = this.addNumBox(18, 154, 48, this.draft.cooldownSeconds, v -> this.draft.cooldownSeconds = Math.max(5, v));
   }

   private EditBox addNumBox(int x, int y, int w, int initial, java.util.function.IntConsumer setter) {
      EditBox b = new EditBox(this.font, x, y, w, 16, Component.literal("秒"));
      b.setMaxLength(8);
      b.setValue(String.valueOf(Math.max(0, initial)));
      b.setResponder(s -> {
         try {
            setter.accept(Integer.parseInt(s.trim()));
            this.errorMsg = "";
         } catch (NumberFormatException ignored) {
         }
      });
      this.addRenderableWidget(b);
      return b;
   }

   @Override
   protected void renderScaled(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
      ThemeManager.Theme theme = ThemeManager.current();
      this.pendingTooltip = null;
      UiHelper.drawWindow(g, 0, 0, this.canvasW, this.canvasH, theme, theme.gold());
      UiHelper.drawHeader(g, 1, 1, this.canvasW - 2, 24, theme);
      g.text(this.font, "定时配置 · " + UiHelper.truncate(this.font, this.draft.name, this.canvasW - 92), 10, 8, theme.text(), false);
      UiHelper.drawCloseButton(g, this.font, this.canvasW - 20, 4, UiHelper.hit((double)mouseX, (double)mouseY, this.canvasW - 20, 4, 16, 16), theme);

      int pw = this.canvasW - 24;
      String upName = this.draft.getStartupButtonLabel();
      String dnName = this.draft.getShutdownButtonLabel();

      this.drawTimerCard(
         g, 12, 31, pw, 45,
         "1. 延时触发「" + upName + "」",
         "等待设定秒数后再开始执行「" + upName + "」流程",
         this.draft.delayedStartEnabled,
         DELAY_PRESETS, DELAY_LABELS, this.draft.delayedStartSeconds,
         mouseX, mouseY, theme
      );

      this.drawTimerCard(
         g, 12, 81, pw, 45,
         "2. 运行时长后「" + dnName + "」",
         "完成「" + upName + "」后计时，到期自动执行「" + dnName + "」流程",
         this.draft.autoShutdownEnabled,
         RUN_PRESETS, RUN_LABELS, this.draft.runDurationSeconds,
         mouseX, mouseY, theme
      );

      this.drawTimerCard(
         g, 12, 131, pw, 45,
         "3. 冷却后周期循环",
         "完成「" + dnName + "」并等待冷却间隔后自动进入下一轮循环",
         this.draft.repeatCycleEnabled,
         COOL_PRESETS, COOL_LABELS, this.draft.cooldownSeconds,
         mouseX, mouseY, theme
      );

      if (!this.errorMsg.isEmpty()) {
         g.text(this.font, "⚠ " + UiHelper.truncate(this.font, this.errorMsg, this.canvasW - 24), 12, this.canvasH - 36, theme.danger(), false);
      } else {
         String summary = (this.draft.delayedStartEnabled || this.draft.autoShutdownEnabled || this.draft.repeatCycleEnabled)
            ? "保存后解锁总览页「定时运行」按钮"
            : "至少开启一项定时策略以解锁定时运行";
         g.text(this.font, UiHelper.truncate(this.font, summary, this.canvasW - 24), 12, this.canvasH - 36, theme.muted(), false);
      }

      int btnY = this.canvasH - 24;
      UiHelper.drawButton(g, this.font, 12, btnY, 56, 18, "清除定时", theme.panelAlt(), theme.border(), theme.danger(), UiHelper.hit((double)mouseX, (double)mouseY, 12, btnY, 56, 18), false);
      UiHelper.drawButton(g, this.font, this.canvasW - 114, btnY, 46, 18, "取消", theme.panelAlt(), theme.border(), theme.text(), UiHelper.hit((double)mouseX, (double)mouseY, this.canvasW - 114, btnY, 46, 18), false);
      UiHelper.drawPrimaryButton(g, this.font, this.canvasW - 64, btnY, 52, 18, "保存定时", theme.gold(), UiHelper.hit((double)mouseX, (double)mouseY, this.canvasW - 64, btnY, 52, 18), false);
   }

   private void drawTimerCard(
      GuiGraphicsExtractor g, int x, int y, int w, int h,
      String title, String desc, boolean enabled,
      int[] presets, String[] labels, int currentSec,
      int mx, int my, ThemeManager.Theme theme
   ) {
      boolean headHov = UiHelper.hit((double)mx, (double)my, x, y, w, 21);
      UiHelper.drawPanel(g, x, y, w, h, theme.panel(), enabled ? theme.gold() : (headHov ? UiHelper.blend(theme.border(), theme.gold(), 0.5F) : theme.border()));
      UiHelper.drawToggle(g, x + w - 32, y + 4, enabled, headHov, false, theme);
      g.text(this.font, UiHelper.truncate(this.font, title, w - 44), x + 6, y + 6, enabled ? theme.text() : theme.muted(), false);
      if (headHov) {
         this.pendingTooltip = UiHelper.buildCommandTooltip(title, enabled ? "当前：已启用" : "当前：未启用", desc);
      }
      g.text(this.font, "秒", x + 58, y + 27, theme.muted(), false);

      int px = x + 72;
      int bw = Math.max(28, (w - 78 - (presets.length - 1) * 3) / presets.length);
      for (int i = 0; i < presets.length; i++) {
         boolean sel = enabled && currentSec == presets[i];
         boolean hov = UiHelper.hit((double)mx, (double)my, px, y + 23, bw, 16);
         UiHelper.drawSelectableButton(g, this.font, px, y + 23, bw, 16, labels[i], theme.accent(), sel, hov, false);
         px += bw + 3;
      }
   }

   @Override
   protected void renderUnscaledOverlay(GuiGraphicsExtractor g, int screenMouseX, int screenMouseY, float delta) {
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
      }

      int pw = this.canvasW - 24;
      if (UiHelper.hit(mx, my, 12, 31, pw, 21)) {
         this.draft.delayedStartEnabled = !this.draft.delayedStartEnabled;
         this.errorMsg = "";
         return true;
      }
      if (this.checkPresetClick(mx, my, 12, 31, pw, DELAY_PRESETS, v -> {
         this.draft.delayedStartEnabled = true;
         this.draft.delayedStartSeconds = v;
         this.delayBox.setValue(String.valueOf(v));
      })) {
         return true;
      }

      if (UiHelper.hit(mx, my, 12, 81, pw, 21)) {
         this.draft.autoShutdownEnabled = !this.draft.autoShutdownEnabled;
         this.errorMsg = "";
         return true;
      }
      if (this.checkPresetClick(mx, my, 12, 81, pw, RUN_PRESETS, v -> {
         this.draft.autoShutdownEnabled = true;
         this.draft.runDurationSeconds = v;
         this.runBox.setValue(String.valueOf(v));
      })) {
         return true;
      }

      if (UiHelper.hit(mx, my, 12, 131, pw, 21)) {
         this.draft.repeatCycleEnabled = !this.draft.repeatCycleEnabled;
         this.errorMsg = "";
         return true;
      }
      if (this.checkPresetClick(mx, my, 12, 131, pw, COOL_PRESETS, v -> {
         this.draft.repeatCycleEnabled = true;
         this.draft.cooldownSeconds = v;
         this.coolBox.setValue(String.valueOf(v));
      })) {
         return true;
      }

      int btnY = this.canvasH - 24;
      if (UiHelper.hit(mx, my, 12, btnY, 56, 18)) {
         this.draft.scheduleConfigured = false;
         this.draft.delayedStartEnabled = false;
         this.draft.autoShutdownEnabled = false;
         this.draft.repeatCycleEnabled = false;
         if (this.onSaved != null) {
            this.onSaved.accept(this.draft.copy());
         }
         this.onClose();
         return true;
      }
      if (UiHelper.hit(mx, my, this.canvasW - 114, btnY, 46, 18)) {
         this.onClose();
         return true;
      }
      if (UiHelper.hit(mx, my, this.canvasW - 64, btnY, 52, 18)) {
         boolean anyOn = this.draft.delayedStartEnabled || this.draft.autoShutdownEnabled || this.draft.repeatCycleEnabled;
         if (!anyOn) {
            this.errorMsg = "请至少开启一项定时开关";
            return true;
         }
         if (this.draft.delayedStartEnabled && this.draft.delayedStartSeconds <= 0) {
            this.errorMsg = "延时秒数必须大于 0";
            return true;
         }
         this.draft.scheduleConfigured = true;
         if (this.onSaved != null) {
            this.onSaved.accept(this.draft.copy());
         }
         this.onClose();
         return true;
      }
      return false;
   }

   private boolean checkPresetClick(double mx, double my, int x, int y, int w, int[] presets, java.util.function.IntConsumer setter) {
      int px = x + 72;
      int bw = Math.max(28, (w - 78 - (presets.length - 1) * 3) / presets.length);
      for (int p : presets) {
         if (UiHelper.hit(mx, my, px, y + 23, bw, 16)) {
            setter.accept(p);
            this.errorMsg = "";
            return true;
         }
         px += bw + 3;
      }
      return false;
   }

   @Override
   public void onClose() {
      if (this.minecraft != null) {
         this.minecraft.gui.setScreen(this.parent);
      }
   }
}
