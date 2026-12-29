package com.fakeplayermanager.client.gui;

import com.fakeplayermanager.client.config.ThemeManager;
import com.fakeplayermanager.client.state.ClientStateCache;
import com.fakeplayermanager.model.FakePlayerProfile;
import com.fakeplayermanager.model.FakeWorkflow;
import com.fakeplayermanager.model.OnlineFakePlayerInfo;
import com.fakeplayermanager.model.QuickActionEntry;
import com.fakeplayermanager.model.RedstoneProbeInfo;
import com.fakeplayermanager.model.WorkflowStep;
import com.mojang.blaze3d.platform.InputConstants;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import com.fakeplayermanager.client.compat.KeyEvent;
import com.fakeplayermanager.client.compat.MouseButtonEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

/**
 * Ultra-compact sharp-angled modal dialog for editing a single WorkflowStep's attributes.
 * Secondary explanatory text is tucked cleanly into hover tooltips so the modal stays sleek (~268px wide).
 */
public class WorkflowStepModalScreen extends ResponsiveFpmScreen {
   private static final String[] ACTION_MODES = new String[]{"once", "continuous", "interval"};
   private static final String[] ACTION_MODE_LABELS = new String[]{"单次", "持续", "循环"};
   private static final int[] WAIT_PRESETS = new int[]{20, 60, 100, 200, 600};
   private static final String[] WAIT_LABELS = new String[]{"1s", "3s", "5s", "10s", "30s"};

   private final Screen parent;
   private final FakeWorkflow workflowSnapshot;
   private final WorkflowStep draft;
   private final int stepNumber;
   private final Consumer<WorkflowStep> onSave;
   private final Runnable onDelete;

   private EditBox labelBox;
   private EditBox paramBox;
   private EditBox numBox;
   private EditBox rxBox;
   private EditBox ryBox;
   private EditBox rzBox;
   private EditBox noteBox;

   private String openDropdown = null; // "fake" | "action_cmd" | "work_preset" | "dimension"
   private int dropdownScroll = 0;
   private final UiHelper.Scrollbar dropdownScrollbar = new UiHelper.Scrollbar();
   private List<Component> pendingTooltip = null;

   public WorkflowStepModalScreen(
      Screen parent, FakeWorkflow workflowSnapshot, WorkflowStep step, int stepNumber,
      Consumer<WorkflowStep> onSave, Runnable onDelete
   ) {
      super(Component.literal("步骤属性"), 252, computeModalH(step), 270, computeModalH(step) + 8);
      this.parent = parent;
      this.workflowSnapshot = workflowSnapshot;
      this.draft = step.copy();
      this.stepNumber = stepNumber;
      this.onSave = onSave;
      this.onDelete = onDelete;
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
   protected boolean hasBlockingAboveJeiOverlay() {
      return this.openDropdown != null;
   }

   @Override
   protected boolean hasActiveAboveJeiDrag() {
      return this.dropdownScrollbar.isDragging();
   }

   private static int computeModalH(WorkflowStep step) {
      if (step == null || step.type == null) {
         return 216;
      }
      return switch (step.type) {
         case "redstone_check" -> 310;
         case "action" -> 258;
         case "summon", "recall" -> 252;
         case "work" -> 248;
         case "custom" -> 236;
         case "wait" -> 212;
         default -> 196;
      };
   }

   @Override
   public boolean isPauseScreen() {
      return false;
   }

   @Override
   protected void initScaledWidgets() {
      int w = this.canvasW - 24;
      this.labelBox = this.addBox(12, 42, w, 16, 48, this.draft.label, "留空自动生成标题");
      this.labelBox.setResponder(v -> this.draft.label = v);

      String type = this.draft.type != null ? this.draft.type : "action";
      if ("wait".equals(type)) {
         this.numBox = this.addBox(12, 82, 64, 16, 8, String.valueOf(Math.max(1, this.draft.delayTicks)), "刻数");
         this.numBox.setResponder(v -> {
            try {
               int p = Integer.parseInt(v.trim());
               if (p > 0) {
                  this.draft.delayTicks = p;
               }
            } catch (NumberFormatException ignored) {
            }
         });
      } else if ("action".equals(type)) {
         this.numBox = this.addBox(12, 160, 64, 16, 8, String.valueOf(Math.max(1, this.draft.actionTicks)), "间隔刻");
         this.numBox.setResponder(v -> {
            try {
               int p = Integer.parseInt(v.trim());
               if (p > 0) {
                  this.draft.actionTicks = p;
               }
            } catch (NumberFormatException ignored) {
            }
         });
      } else if ("work".equals(type)) {
         WorkflowStep.WorkCommandPreset wp = WorkflowStep.findWorkPreset(this.draft.workPreset);
         String hint = wp != null ? wp.argHint() : "指令参数（可选）";
         this.paramBox = this.addBox(12, 154, w, 16, 128, this.draft.workArg, hint);
         this.paramBox.setResponder(v -> this.draft.workArg = v);
      } else if ("custom".equals(type)) {
         this.paramBox = this.addBox(12, 122, w, 16, 180, this.draft.customCommand, "支持 {name} / {executor}");
         this.paramBox.setResponder(v -> this.draft.customCommand = v);
      } else if ("redstone_check".equals(type)) {
         int cw = (w - 8) / 3;
         this.rxBox = this.addBox(12, 174, cw, 16, 10, String.valueOf(this.draft.redstoneX), "X");
         this.rxBox.setResponder(v -> {
            try {
               this.draft.redstoneX = Integer.parseInt(v.trim());
            } catch (NumberFormatException ignored) {
            }
         });
         this.ryBox = this.addBox(16 + cw, 174, cw, 16, 10, String.valueOf(this.draft.redstoneY), "Y");
         this.ryBox.setResponder(v -> {
            try {
               this.draft.redstoneY = Integer.parseInt(v.trim());
            } catch (NumberFormatException ignored) {
            }
         });
         this.rzBox = this.addBox(20 + cw * 2, 174, w - cw * 2 - 8, 16, 10, String.valueOf(this.draft.redstoneZ), "Z");
         this.rzBox.setResponder(v -> {
            try {
               this.draft.redstoneZ = Integer.parseInt(v.trim());
            } catch (NumberFormatException ignored) {
            }
         });
         this.syncRedstoneBoxVisibility();
      }

      int noteY = this.canvasH - 58;
      this.noteBox = this.addBox(12, noteY, w, 16, 96, this.draft.note, "步骤备注（可选）");
      this.noteBox.setResponder(v -> this.draft.note = v);
   }

   private void syncRedstoneBoxVisibility() {
      boolean show = "redstone_check".equals(this.draft.type) && this.draft.redstoneUseExplicitPos;
      if (this.rxBox != null) {
         this.rxBox.setVisible(show);
         this.rxBox.active = show;
      }
      if (this.ryBox != null) {
         this.ryBox.setVisible(show);
         this.ryBox.active = show;
      }
      if (this.rzBox != null) {
         this.rzBox.setVisible(show);
         this.rzBox.active = show;
      }
   }

   private EditBox addBox(int x, int y, int w, int h, int maxLen, String val, String hint) {
      EditBox b = new EditBox(this.font, x, y, w, h, Component.literal(hint));
      b.setMaxLength(maxLen);
      b.setValue(val != null ? val : "");
      b.setHint(Component.literal(hint));
      this.addRenderableWidget(b);
      return b;
   }

   private List<WorkflowStep.WorkCommandPreset> availableWorkPresets() {
      Map<String, Boolean> mods = ClientStateCache.getDetectedMods();
      List<WorkflowStep.WorkCommandPreset> matched = new ArrayList<>();
      for (WorkflowStep.WorkCommandPreset wp : WorkflowStep.WORK_PRESETS) {
         if (Boolean.TRUE.equals(mods.get(wp.modKey()))) {
            matched.add(wp);
         }
      }
      return matched.isEmpty() ? WorkflowStep.WORK_PRESETS : matched;
   }

   private List<String> selectedRequiredFakeIds() {
      List<String> out = new ArrayList<>();
      if (this.workflowSnapshot != null && this.workflowSnapshot.requiredFakeIds != null) {
         for (String fid : this.workflowSnapshot.requiredFakeIds) {
            if (fid != null && !fid.isBlank()) {
               String trimmed = fid.trim();
               boolean exists = false;
               for (String existing : out) {
                  if (existing.equalsIgnoreCase(trimmed)) {
                     exists = true;
                     break;
                  }
               }
               if (!exists) {
                  out.add(trimmed);
               }
            }
         }
      }
      return out;
   }

   private List<String[]> collectFakeOptions() {
      Map<String, String> map = new LinkedHashMap<>();
      for (String fid : this.selectedRequiredFakeIds()) {
         map.put(fid, this.formatFakeOptionLabel(fid, false));
      }
      List<String[]> out = new ArrayList<>();
      for (Map.Entry<String, String> e : map.entrySet()) {
         out.add(new String[]{e.getKey(), e.getValue()});
      }
      return out;
   }

   private String formatFakeOptionLabel(String fakeId, boolean notInRoster) {
      FakePlayerProfile p = ClientStateCache.findProfileById(fakeId);
      String base;
      if (p != null) {
         base = p.getDisplayResolved() + " (" + p.id + ")";
      } else {
         OnlineFakePlayerInfo o = ClientStateCache.getOnlineInfoForTab(null, fakeId);
         base = o != null ? (o.getDisplayResolved() + " (" + o.id + ")") : fakeId;
      }
      return notInRoster ? (base + " [未在列表]") : base;
   }

   private boolean isFakeLifecycleType(String type) {
      return "summon".equals(type) || "recall".equals(type);
   }

   private int fakeDropdownTopY(String type) {
      if ("redstone_check".equals(type)) {
         return 172;
      }
      if (this.isFakeLifecycleType(type)) {
         return 128;
      }
      return 94;
   }

   private String fakeTargetDisplay() {
      if (this.draft.targetFakeId == null || this.draft.targetFakeId.isBlank()) {
         return this.selectedRequiredFakeIds().isEmpty() ? "未添加所需假人" : "选择目标假人...";
      }
      FakePlayerProfile p = ClientStateCache.findProfileById(this.draft.targetFakeId);
      if (p != null) {
         return p.getDisplayResolved() + " (" + p.id + ")";
      }
      return this.draft.targetFakeId;
   }

   @Override
   protected void renderScaled(GuiGraphics g, int mouseX, int mouseY, float delta) {
      ThemeManager.Theme theme = ThemeManager.current();
      boolean hasDrop = this.openDropdown != null;
      this.pendingTooltip = null;
      String type = this.draft.type != null ? this.draft.type : "action";
      int w = this.canvasW - 24;
      this.syncRedstoneBoxVisibility();

      int winBorder = "redstone_check".equals(type) ? theme.gold() : ("recall".equals(type) ? theme.danger() : theme.accent());
      UiHelper.drawWindow(g, 0, 0, this.canvasW, this.canvasH, theme, winBorder);
      UiHelper.drawHeader(g, 1, 1, this.canvasW - 2, 24, theme);
      g.drawString(this.font, String.format("#%02d · %s", this.stepNumber, this.draft.getTypeDisplayName()), 10, 8, theme.text(), false);
      UiHelper.drawCloseButton(g, this.font, this.canvasW - 20, 4, !hasDrop && UiHelper.hit((double)mouseX, (double)mouseY, this.canvasW - 20, 4, 16, 16), theme);

      g.drawString(this.font, "步骤标题", 12, 31, theme.muted(), false);

      if ("wait".equals(type)) {
         g.drawString(this.font, "等待刻数（" + WorkflowStep.formatDelay(this.draft.delayTicks) + "）", 12, 70, theme.muted(), false);
         int px = 82;
         int bw = (w - 70 - (WAIT_PRESETS.length - 1) * 2) / WAIT_PRESETS.length;
         for (int i = 0; i < WAIT_PRESETS.length; i++) {
            boolean sel = this.draft.delayTicks == WAIT_PRESETS[i];
            boolean hov = !hasDrop && UiHelper.hit((double)mouseX, (double)mouseY, px, 82, bw, 16);
            UiHelper.drawSelectableButton(g, this.font, px, 82, bw, 16, WAIT_LABELS[i], theme.accent(), sel, hov, false);
            px += bw + 2;
         }
         g.drawString(this.font, "20 刻 = 1 秒 · 用于红石预热或缓冲", 12, 108, theme.muted(), false);
      } else if ("redstone_check".equals(type)) {
         this.drawRedstoneCheckBody(g, w, mouseX, mouseY, hasDrop, theme);
      } else if (this.isFakeLifecycleType(type)) {
         int halfW = (w - 4) / 2;
         boolean isSummon = "summon".equals(type);
         g.drawString(this.font, "假人操作（上线 / 下线）", 12, 65, theme.muted(), false);
         boolean sumHov = !hasDrop && UiHelper.hit((double)mouseX, (double)mouseY, 12, 76, halfW, 18);
         boolean recHov = !hasDrop && UiHelper.hit((double)mouseX, (double)mouseY, 16 + halfW, 76, w - halfW - 4, 18);
         UiHelper.drawSelectableButton(g, this.font, 12, 76, halfW, 18, "上线假人", theme.accent(), isSummon, sumHov, false);
         UiHelper.drawSelectableButton(g, this.font, 16 + halfW, 76, w - halfW - 4, 18, "下线假人", theme.danger(), !isSummon, recHov, false);

         boolean hasRoster = !this.selectedRequiredFakeIds().isEmpty();
         g.drawString(this.font, hasRoster ? "目标假人（已选假人列表）" : "目标假人（请先在顶部添加所需假人）", 12, 100, hasRoster ? theme.muted() : theme.gold(), false);
         boolean fakeHov = !hasDrop && UiHelper.hit((double)mouseX, (double)mouseY, 12, 111, w, 16);
         this.drawDropdownBox(g, 12, 111, w, 16, this.fakeTargetDisplay(), "fake".equals(this.openDropdown), fakeHov, theme);

         if (isSummon) {
            g.drawString(this.font, "上线前清理残留动作", 12, 135, theme.muted(), false);
            int cw = (w - 6) / 3;
            Boolean cur = this.draft.clearActionsBeforeSummon;
            String[] cLbls = new String[]{"跟随默认", "强制清空", "保留动作"};
            for (int i = 0; i < 3; i++) {
               boolean sel = (i == 0 && cur == null) || (i == 1 && Boolean.TRUE.equals(cur)) || (i == 2 && Boolean.FALSE.equals(cur));
               int bx = 12 + i * (cw + 3);
               boolean hov = !hasDrop && UiHelper.hit((double)mouseX, (double)mouseY, bx, 147, cw, 18);
               UiHelper.drawSelectableButton(g, this.font, bx, 147, cw, 18, cLbls[i], theme.accent(), sel, hov, false);
               if (hov) {
                  this.pendingTooltip = UiHelper.buildCommandTooltip(cLbls[i], "", "上线前清理假人上次残留动作，避免误拉拉杆");
               }
            }
         } else {
            g.drawString(this.font, UiHelper.truncate(this.font, "下线时自动保存假人背包与装备", w), 12, 140, theme.muted(), false);
         }
      } else {
         boolean hasRoster = !this.selectedRequiredFakeIds().isEmpty();
         g.drawString(this.font, hasRoster ? "目标假人（已选假人列表）" : "目标假人（请先在顶部添加所需假人）", 12, 66, hasRoster ? theme.muted() : theme.gold(), false);
         boolean fakeHov = !hasDrop && UiHelper.hit((double)mouseX, (double)mouseY, 12, 77, w, 16);
         this.drawDropdownBox(g, 12, 77, w, 16, this.fakeTargetDisplay(), "fake".equals(this.openDropdown), fakeHov, theme);

         if ("action".equals(type)) {
            g.drawString(this.font, "动作类型", 12, 101, theme.muted(), false);
            boolean cmdHov = !hasDrop && UiHelper.hit((double)mouseX, (double)mouseY, 12, 112, w, 16);
            this.drawDropdownBox(g, 12, 112, w, 16, QuickActionEntry.commandDisplayName(this.draft.actionCmd), "action_cmd".equals(this.openDropdown), cmdHov, theme);

            boolean suppMode = QuickActionEntry.supportsMode(this.draft.actionCmd);
            g.drawString(this.font, "循环间隔(刻)", 12, 148, theme.muted(), false);
            g.drawString(this.font, suppMode ? "执行模式" : "无需模式", 82, 148, theme.muted(), false);
            int mw = (w - 70 - 4) / 3;
            for (int i = 0; i < ACTION_MODES.length; i++) {
               int mx0 = 82 + i * (mw + 2);
               boolean sel = suppMode && ACTION_MODES[i].equals(this.draft.actionMode);
               boolean hov = !hasDrop && UiHelper.hit((double)mouseX, (double)mouseY, mx0, 160, mw, 16);
               UiHelper.drawSelectableButton(g, this.font, mx0, 160, mw, 16, ACTION_MODE_LABELS[i], theme.accent(), sel, hov, !suppMode);
            }
         } else if ("work".equals(type)) {
            g.drawString(this.font, "地毯工作指令", 12, 101, theme.muted(), false);
            WorkflowStep.WorkCommandPreset wp = WorkflowStep.findWorkPreset(this.draft.workPreset);
            String wLabel = wp != null ? ("[" + wp.modShort() + "] " + wp.chineseName()) : "选择工作指令...";
            boolean wpHov = !hasDrop && UiHelper.hit((double)mouseX, (double)mouseY, 12, 112, w, 16);
            this.drawDropdownBox(g, 12, 112, w, 16, wLabel, "work_preset".equals(this.openDropdown), wpHov, theme);
            g.drawString(this.font, "指令参数", 12, 142, theme.muted(), false);
            if (wp != null && !hasDrop && UiHelper.hit((double)mouseX, (double)mouseY, 12, 140, w, 32)) {
               this.pendingTooltip = UiHelper.buildCommandTooltip("参数说明", wp.argHint(), "需开启对应地毯工作规则方可执行");
            }
         } else if ("custom".equals(type)) {
            g.drawString(this.font, "自定义命令（支持 {name} / {executor}）", 12, 109, theme.muted(), false);
         }
      }

      int noteY = this.canvasH - 58;
      g.drawString(this.font, "备注（可选）", 12, noteY - 11, theme.muted(), false);

      int btnY = this.canvasH - 26;
      UiHelper.drawButton(g, this.font, 12, btnY, 46, 18, "删除", theme.panelAlt(), theme.danger(), theme.danger(), !hasDrop && UiHelper.hit((double)mouseX, (double)mouseY, 12, btnY, 46, 18), false);
      UiHelper.drawButton(g, this.font, this.canvasW - 112, btnY, 46, 18, "取消", theme.panelAlt(), theme.border(), theme.text(), !hasDrop && UiHelper.hit((double)mouseX, (double)mouseY, this.canvasW - 112, btnY, 46, 18), false);
      UiHelper.drawPrimaryButton(g, this.font, this.canvasW - 62, btnY, 50, 18, "保存", theme.accent(), !hasDrop && UiHelper.hit((double)mouseX, (double)mouseY, this.canvasW - 62, btnY, 50, 18), false);
   }

   private void drawRedstoneCheckBody(GuiGraphics g, int w, int mx, int my, boolean hasDrop, ThemeManager.Theme theme) {
      g.drawString(this.font, "如果红石方块当前已经……", 12, 65, theme.gold(), false);
      boolean wantOn = !"off".equalsIgnoreCase(this.draft.redstoneExpectedState);
      int halfW = (w - 4) / 2;
      boolean onHov = !hasDrop && UiHelper.hit((double)mx, (double)my, 12, 76, halfW, 16);
      boolean offHov = !hasDrop && UiHelper.hit((double)mx, (double)my, 16 + halfW, 76, w - halfW - 4, 16);
      UiHelper.drawSelectableButton(g, this.font, 12, 76, halfW, 16, "打开 / 亮起", theme.accent(), wantOn, onHov, false);
      UiHelper.drawSelectableButton(g, this.font, 16 + halfW, 76, w - halfW - 4, 16, "关闭 / 熄灭", theme.accent(), !wantOn, offHov, false);
      if (onHov || offHov) {
         this.pendingTooltip = UiHelper.buildCommandTooltip("判断红石方块现在的开关状态", "支持拉杆 / 红石灯 / 铜灯 / 门 / 活板门 / 中继器等", "例如：开机前选「打开/亮起」+「跳过下一步」，如果机器本来就开着就不会误拉关掉");
      }

      g.drawString(this.font, "满足上面条件时就……", 12, 98, theme.muted(), false);
      boolean isSkip = !"stop_phase".equalsIgnoreCase(this.draft.redstoneMatchAction);
      UiHelper.drawSelectableButton(g, this.font, 12, 109, halfW, 16, "跳过下一步", theme.gold(), isSkip, !hasDrop && UiHelper.hit((double)mx, (double)my, 12, 109, halfW, 16), false);
      UiHelper.drawSelectableButton(g, this.font, 16 + halfW, 109, w - halfW - 4, 16, "结束当前流程", theme.gold(), !isSkip, !hasDrop && UiHelper.hit((double)mx, (double)my, 16 + halfW, 109, w - halfW - 4, 16), false);

      boolean explicit = this.draft.redstoneUseExplicitPos;
      UiHelper.drawSelectableButton(g, this.font, 12, 131, halfW, 16, "看假人面前", theme.accent(), !explicit, !hasDrop && UiHelper.hit((double)mx, (double)my, 12, 131, halfW, 16), false);
      UiHelper.drawSelectableButton(g, this.font, 16 + halfW, 131, w - halfW - 4, 16, "指定方块坐标", theme.accent(), explicit, !hasDrop && UiHelper.hit((double)mx, (double)my, 16 + halfW, 131, w - halfW - 4, 16), false);

      if (explicit) {
         boolean pickHov = !hasDrop && UiHelper.hit((double)mx, (double)my, 12, 152, halfW, 16);
         UiHelper.drawButton(g, this.font, 12, 152, halfW, 16, "拾取准星方块", theme.panelAlt(), theme.accent(), theme.accent(), pickHov, false);
         String dimName = FakePlayerProfile.formatDimensionName(this.draft.redstoneDimension);
         boolean dimHov = !hasDrop && UiHelper.hit((double)mx, (double)my, 16 + halfW, 152, w - halfW - 4, 16);
         this.drawDropdownBox(g, 16 + halfW, 152, w - halfW - 4, 16, dimName, "dimension".equals(this.openDropdown), dimHov, theme);
      } else {
         boolean fakeHov = !hasDrop && UiHelper.hit((double)mx, (double)my, 12, 155, w, 16);
         this.drawDropdownBox(g, 12, 155, w, 16, "看谁面前: " + this.fakeTargetDisplay(), "fake".equals(this.openDropdown), fakeHov, theme);
      }

      int probeY = 197;
      UiHelper.drawPanel(g, 12, probeY, w, 36, theme.panel(), theme.border());
      RedstoneProbeInfo probe = this.workflowSnapshot != null
         ? ClientStateCache.getRedstoneProbe(this.workflowSnapshot.id, this.draft.id)
         : null;
      boolean probeHov = !hasDrop && UiHelper.hit((double)mx, (double)my, 12 + w - 50, probeY + 4, 46, 16);
      UiHelper.drawButton(g, this.font, 12 + w - 50, probeY + 4, 46, 16, "立即检测", theme.panelAlt(), theme.gold(), theme.gold(), probeHov, !ClientStateCache.isServerComponentPresent());

      if (probe != null) {
         int pCol = probe.isNoteBlock() ? theme.danger() : (probe.isOn() ? theme.accent() : (probe.isOff() ? theme.gold() : theme.muted()));
         g.drawString(this.font, UiHelper.truncate(this.font, probe.summary, w - 62), 18, probeY + 8, pCol, false);
      } else {
         g.drawString(this.font, UiHelper.truncate(this.font, "点右侧查看方块现在是开还是关", w - 62), 18, probeY + 8, theme.muted(), false);
      }
      g.drawString(this.font, UiHelper.truncate(this.font, "⚠ 音符盒没有固定开关状态，无法判断", w - 12), 18, probeY + 23, theme.danger(), false);
   }

   private void drawDropdownBox(GuiGraphics g, int x, int y, int w, int h, String value, boolean open, boolean hovered, ThemeManager.Theme theme) {
      int bg = (open || hovered) ? theme.panelAlt() : theme.panel();
      int bdr = open ? theme.accent() : (hovered ? UiHelper.blend(theme.border(), theme.accent(), 0.6F) : theme.border());
      g.fill(x, y, x + w, y + h, bg);
      UiHelper.drawOutline(g, x, y, w, h, bdr);
      g.drawString(this.font, UiHelper.truncate(this.font, value, w - 16), x + 5, y + (h - 7) / 2, theme.text(), false);
      g.drawString(this.font, open ? "▲" : "▼", x + w - 11, y + (h - 7) / 2, open ? theme.accent() : theme.muted(), false);
   }

   @Override
   protected void renderUnscaledOverlay(GuiGraphics g, int screenMouseX, int screenMouseY, float delta) {
      if (this.openDropdown != null) {
         ThemeManager.Theme theme = ThemeManager.current();
         int vmx = (int)Math.round(this.toVirtualX((double)screenMouseX));
         int vmy = (int)Math.round(this.toVirtualY((double)screenMouseY));
         int w = this.canvasW - 24;

         g.nextStratum();
         g.pose().pushMatrix();
         g.pose().translate((float)this.offsetX, (float)this.offsetY);
         if (this.uiScale != 1.0F) {
            g.pose().scale(this.uiScale, this.uiScale);
         }

         List<String> labels = new ArrayList<>();
         int dx = 12;
         int dy = 94;
         int dw = w;
         if ("fake".equals(this.openDropdown)) {
            dy = this.fakeDropdownTopY(this.draft.type);
            for (String[] pair : this.collectFakeOptions()) {
               labels.add(pair[1]);
            }
         } else if ("action_cmd".equals(this.openDropdown)) {
            dy = 129;
            for (String c : QuickActionEntry.COMMAND_TYPES) {
               labels.add(QuickActionEntry.commandDisplayName(c));
            }
         } else if ("work_preset".equals(this.openDropdown)) {
            dy = 129;
            for (WorkflowStep.WorkCommandPreset wp : this.availableWorkPresets()) {
               labels.add("[" + wp.modShort() + "] " + wp.chineseName());
            }
         } else if ("dimension".equals(this.openDropdown)) {
            int halfW = (w - 4) / 2;
            dx = 16 + halfW;
            dy = 169;
            dw = w - halfW - 4;
            for (String d : ClientStateCache.getDimensions()) {
               labels.add(FakePlayerProfile.formatDimensionName(d));
            }
         }

         int rowH = 17;
         int maxVis = Math.min(7, Math.max(1, labels.size()));
         int dh = maxVis * rowH + 4;
         if (dy + dh > this.canvasH - 6) {
            dy = Math.max(6, this.canvasH - dh - 6);
         }
         this.dropdownScroll = Math.max(0, Math.min(this.dropdownScroll, Math.max(0, labels.size() - maxVis)));
         UiHelper.drawFloatingWindow(g, dx, dy, dw, dh, theme, theme.accent());
         if (labels.isEmpty()) {
            UiHelper.drawCenteredText(
               g, this.font,
               "fake".equals(this.openDropdown) ? "请先在顶部添加所需假人" : "暂无可选项",
               dx, dy, dw, dh, theme.muted()
            );
         } else {
            boolean hasScroll = labels.size() > maxVis;
            int rightPad = hasScroll ? 10 : 2;
            for (int i = this.dropdownScroll; i < Math.min(labels.size(), this.dropdownScroll + maxVis); i++) {
               int ry = dy + 2 + (i - this.dropdownScroll) * rowH;
               boolean hov = !this.dropdownScrollbar.isDragging() && UiHelper.hit((double)vmx, (double)vmy, dx + 2, ry, dw - 2 - rightPad, rowH);
               if (hov) {
                  g.fill(dx + 2, ry, dx + dw - rightPad, ry + rowH, theme.panelAlt());
               }
               g.drawString(this.font, UiHelper.truncate(this.font, labels.get(i), dw - 8 - rightPad), dx + 5, ry + 5, hov ? theme.accent() : theme.text(), false);
            }
            this.dropdownScrollbar.render(g, dx + dw - 2, dy + 2, dh - 4, this.dropdownScroll, maxVis, labels.size(), vmx, vmy, true, theme);
         }
         g.pose().popMatrix();
      } else if (this.pendingTooltip != null) {
         g.setComponentTooltipForNextFrame(this.font, this.pendingTooltip, screenMouseX, screenMouseY);
      }
   }

   @Override
   public boolean keyPressed(KeyEvent event) {
      if (this.openDropdown != null && event.key() == InputConstants.KEY_ESCAPE) {
         this.openDropdown = null;
         this.dropdownScrollbar.resetDrag();
         return true;
      }
      return super.keyPressed(event);
   }

   @Override
   protected boolean onScaledMouseScrolled(double mx, double my, double sx, double sy) {
      if (this.openDropdown != null) {
         this.dropdownScroll = Math.max(0, this.dropdownScroll - (int)Math.signum(sy));
         return true;
      }
      return false;
   }

   @Override
   protected boolean onScaledMouseDragged(MouseButtonEvent event, double dx, double dy) {
      if (this.openDropdown != null) {
         int next = this.dropdownScrollbar.mouseDragged(event.y());
         if (next >= 0) {
            this.dropdownScroll = next;
            return true;
         }
      }
      return false;
   }

   @Override
   protected boolean onScaledMouseReleased(MouseButtonEvent event) {
      return this.dropdownScrollbar.mouseReleased();
   }

   @Override
   protected boolean onScaledMouseClicked(MouseButtonEvent event, boolean doubled) {
      if (!UiHelper.isLeftMouse(event)) {
         return false;
      }
      double mx = event.x();
      double my = event.y();
      int w = this.canvasW - 24;

      if (this.openDropdown != null) {
         int sb = this.dropdownScrollbar.mouseClicked(mx, my);
         if (sb >= 0) {
            this.dropdownScroll = sb;
            return true;
         }
         return this.handleDropdownClick(mx, my, w);
      }

      if (UiHelper.hit(mx, my, this.canvasW - 22, 4, 18, 18)) {
         this.onClose();
         return true;
      }

      String type = this.draft.type != null ? this.draft.type : "action";
      if ("wait".equals(type)) {
         int px = 82;
         int bw = (w - 70 - (WAIT_PRESETS.length - 1) * 2) / WAIT_PRESETS.length;
         for (int p : WAIT_PRESETS) {
            if (UiHelper.hit(mx, my, px, 82, bw, 16)) {
               this.draft.delayTicks = p;
               if (this.numBox != null) {
                  this.numBox.setValue(String.valueOf(p));
               }
               return true;
            }
            px += bw + 2;
         }
      } else if ("redstone_check".equals(type)) {
         int halfW = (w - 4) / 2;
         if (UiHelper.hit(mx, my, 12, 76, halfW, 16)) {
            this.draft.redstoneExpectedState = "on";
            return true;
         }
         if (UiHelper.hit(mx, my, 16 + halfW, 76, w - halfW - 4, 16)) {
            this.draft.redstoneExpectedState = "off";
            return true;
         }
         if (UiHelper.hit(mx, my, 12, 109, halfW, 16)) {
            this.draft.redstoneMatchAction = "skip_next";
            return true;
         }
         if (UiHelper.hit(mx, my, 16 + halfW, 109, w - halfW - 4, 16)) {
            this.draft.redstoneMatchAction = "stop_phase";
            return true;
         }
         if (UiHelper.hit(mx, my, 12, 131, halfW, 16)) {
            this.draft.redstoneUseExplicitPos = false;
            this.syncRedstoneBoxVisibility();
            return true;
         }
         if (UiHelper.hit(mx, my, 16 + halfW, 131, w - halfW - 4, 16)) {
            this.draft.redstoneUseExplicitPos = true;
            this.syncRedstoneBoxVisibility();
            return true;
         }
         if (this.draft.redstoneUseExplicitPos) {
            if (UiHelper.hit(mx, my, 12, 152, halfW, 16)) {
               this.pickCrosshairBlock();
               return true;
            }
            if (UiHelper.hit(mx, my, 16 + halfW, 152, w - halfW - 4, 16)) {
               this.openDropdown = "dimension";
               this.dropdownScroll = 0;
               return true;
            }
         } else {
            if (UiHelper.hit(mx, my, 12, 155, w, 16)) {
               this.openDropdown = "fake";
               this.dropdownScroll = 0;
               return true;
            }
         }
         if (ClientStateCache.isServerComponentPresent() && UiHelper.hit(mx, my, 12 + w - 50, 201, 46, 16)) {
            FakeWorkflow probeWf = this.workflowSnapshot != null ? this.workflowSnapshot.copy() : new FakeWorkflow();
            probeWf.startupSteps = new ArrayList<>(List.of(this.draft.copy()));
            probeWf.shutdownSteps = new ArrayList<>();
            ClientStateCache.probeWorkflowRedstone(probeWf);
            return true;
         }
      } else if (this.isFakeLifecycleType(type)) {
         int halfW = (w - 4) / 2;
         if (UiHelper.hit(mx, my, 12, 76, halfW, 18)) {
            this.draft.type = "summon";
            return true;
         }
         if (UiHelper.hit(mx, my, 16 + halfW, 76, w - halfW - 4, 18)) {
            this.draft.type = "recall";
            return true;
         }
         if (UiHelper.hit(mx, my, 12, 111, w, 16)) {
            this.openDropdown = "fake";
            this.dropdownScroll = 0;
            return true;
         }
         if ("summon".equals(this.draft.type)) {
            int cw = (w - 6) / 3;
            for (int i = 0; i < 3; i++) {
               int bx = 12 + i * (cw + 3);
               if (UiHelper.hit(mx, my, bx, 147, cw, 18)) {
                  this.draft.clearActionsBeforeSummon = i == 0 ? null : (i == 1 ? Boolean.TRUE : Boolean.FALSE);
                  return true;
               }
            }
         }
      } else {
         if (UiHelper.hit(mx, my, 12, 77, w, 16)) {
            this.openDropdown = "fake";
            this.dropdownScroll = 0;
            return true;
         }
         if ("action".equals(type)) {
            if (UiHelper.hit(mx, my, 12, 112, w, 16)) {
               this.openDropdown = "action_cmd";
               this.dropdownScroll = 0;
               return true;
            }
            if (QuickActionEntry.supportsMode(this.draft.actionCmd)) {
               int mw = (w - 70 - 4) / 3;
               for (int i = 0; i < ACTION_MODES.length; i++) {
                  int rx = 82 + i * (mw + 2);
                  if (UiHelper.hit(mx, my, rx, 160, mw, 16)) {
                     this.draft.actionMode = ACTION_MODES[i];
                     return true;
                  }
               }
            }
         } else if ("work".equals(type)) {
            if (UiHelper.hit(mx, my, 12, 112, w, 16)) {
               this.openDropdown = "work_preset";
               this.dropdownScroll = 0;
               return true;
            }
         }
      }

      int btnY = this.canvasH - 26;
      if (UiHelper.hit(mx, my, 12, btnY, 46, 18)) {
         if (this.onDelete != null) {
            this.onDelete.run();
         }
         this.onClose();
         return true;
      }
      if (UiHelper.hit(mx, my, this.canvasW - 112, btnY, 46, 18)) {
         this.onClose();
         return true;
      }
      if (UiHelper.hit(mx, my, this.canvasW - 62, btnY, 50, 18)) {
         if (this.onSave != null) {
            this.onSave.accept(this.draft.copy());
         }
         this.onClose();
         return true;
      }
      return false;
   }

   private void pickCrosshairBlock() {
      Minecraft mc = Minecraft.getInstance();
      if (mc == null || mc.level == null) {
         return;
      }
      BlockPos pos = null;
      if (mc.hitResult instanceof BlockHitResult bhr && bhr.getType() == HitResult.Type.BLOCK) {
         pos = bhr.getBlockPos();
      } else if (mc.player != null) {
         pos = mc.player.blockPosition();
      }
      if (pos != null) {
         this.draft.redstoneUseExplicitPos = true;
         this.draft.redstoneDimension = mc.level.dimension().location().toString();
         this.draft.redstoneX = pos.getX();
         this.draft.redstoneY = pos.getY();
         this.draft.redstoneZ = pos.getZ();
         if (this.rxBox != null) this.rxBox.setValue(String.valueOf(pos.getX()));
         if (this.ryBox != null) this.ryBox.setValue(String.valueOf(pos.getY()));
         if (this.rzBox != null) this.rzBox.setValue(String.valueOf(pos.getZ()));
         ClientStateCache.setBanner("已拾取红石元件坐标: " + pos.getX() + ", " + pos.getY() + ", " + pos.getZ(), false);
      }
   }

   private boolean handleDropdownClick(double mx, double my, int w) {
      int dx = 12;
      int dy = 94;
      int dw = w;
      int count = 0;
      if ("fake".equals(this.openDropdown)) {
         dy = this.fakeDropdownTopY(this.draft.type);
         count = this.collectFakeOptions().size();
      } else if ("action_cmd".equals(this.openDropdown)) {
         dy = 129;
         count = QuickActionEntry.COMMAND_TYPES.length;
      } else if ("work_preset".equals(this.openDropdown)) {
         dy = 129;
         count = this.availableWorkPresets().size();
      } else if ("dimension".equals(this.openDropdown)) {
         int halfW = (w - 4) / 2;
         dx = 16 + halfW;
         dy = 169;
         dw = w - halfW - 4;
         count = ClientStateCache.getDimensions().size();
      }

      int rowH = 17;
      int maxVis = Math.min(7, Math.max(1, count));
      int dh = maxVis * rowH + 4;
      if (dy + dh > this.canvasH - 6) {
         dy = Math.max(6, this.canvasH - dh - 6);
      }

      if (UiHelper.hit(mx, my, dx, dy, dw, dh)) {
         int idx = this.dropdownScroll + (int)((my - (dy + 2)) / rowH);
         if (idx >= 0 && idx < count) {
            if ("fake".equals(this.openDropdown)) {
               this.draft.targetFakeId = this.collectFakeOptions().get(idx)[0];
            } else if ("action_cmd".equals(this.openDropdown)) {
               this.draft.actionCmd = QuickActionEntry.COMMAND_TYPES[idx];
            } else if ("work_preset".equals(this.openDropdown)) {
               WorkflowStep.WorkCommandPreset wp = this.availableWorkPresets().get(idx);
               this.draft.workPreset = wp.key();
               this.draft.workArg = wp.defaultArg();
               if (this.paramBox != null) {
                  this.paramBox.setValue(this.draft.workArg);
                  this.paramBox.setHint(Component.literal(wp.argHint()));
               }
            } else if ("dimension".equals(this.openDropdown)) {
               this.draft.redstoneDimension = ClientStateCache.getDimensions().get(idx);
            }
         }
      }
      this.openDropdown = null;
      this.dropdownScrollbar.resetDrag();
      return true;
   }

   @Override
   public void onClose() {
      if (this.minecraft != null) {
         this.minecraft.setScreen(this.parent);
      }
   }
}
