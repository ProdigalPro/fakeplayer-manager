package com.fakeplayermanager.client.gui;

import com.fakeplayermanager.client.config.ClientConfig;
import com.fakeplayermanager.client.config.ThemeManager;
import com.fakeplayermanager.client.state.ClientStateCache;
import com.fakeplayermanager.model.FakePlayerProfile;
import com.fakeplayermanager.model.FakeWorkflow;
import com.fakeplayermanager.model.OnlineFakePlayerInfo;
import com.fakeplayermanager.model.RedstoneProbeInfo;
import com.fakeplayermanager.model.WorkflowRuntimeStatus;
import com.fakeplayermanager.model.WorkflowStep;
import com.mojang.blaze3d.platform.InputConstants;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import com.fakeplayermanager.client.compat.KeyEvent;
import com.fakeplayermanager.client.compat.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/**
 * Compact, refined low-code "假人自动工坊" (FakePlayer Workflow Studio):
 * 1) OVERVIEW LIST: Shows all user-created workflows (zero built-in flows), drag-to-reorder,
 *    custom naming & custom switch buttons, left-click schedule popup (定时运行 locked until configured).
 * 2) VISUAL FLOW EDITOR: Narrow high-contrast rounded blocks on both palette & centered flowchart canvas,
 *    drag-in insert, drag-reorder, drag-out delete, click-to-edit step popup, and E / Esc returns to workflow list.
 */
public class WorkflowStudioScreen extends ResponsiveFpmScreen {
   private static final int STEP_CARD_H = 38;
   private static final int STEP_GAP_H = 11;
   private static final int STEP_STRIDE = STEP_CARD_H + STEP_GAP_H;
   private static final int LIST_CARD_H = 44;
   private static final int LIST_CARD_GAP = 5;
   private static final int LIST_STRIDE = LIST_CARD_H + LIST_CARD_GAP;

   private final Screen parent;

   // View mode: false = Overview List (default), true = Visual Flow Editor
   private boolean editorMode = false;
   private boolean openingChildModal = false;
   // Overview scope tab: "local" | "server"
   private String overviewScope = "local";
   // Scope of the workflow currently open in editor: "local" | "server"
   private String editingScope = "local";

   // ==================== OVERVIEW LIST STATE ====================
   private int listScroll = 0;
   private final UiHelper.Scrollbar listScrollbar = new UiHelper.Scrollbar();
   private boolean listDragging = false;
   private int listDragIndex = -1;
   private double listDragStartX = 0.0;
   private double listDragStartY = 0.0;
   private double listDragCurX = 0.0;
   private double listDragCurY = 0.0;

   // ==================== FLOW EDITOR STATE ====================
   private FakeWorkflow working = null;
   private String activePhase = "startup"; // "startup" | "shutdown"
   private boolean dirty = false;

   // Left palette tabs: "commands" | "redstone"
   private String paletteTab = "commands";
   private String cmdSubFilter = "flow"; // "flow" | "basic" | "work"
   private int paletteScroll = 0;
   private int canvasScroll = 0;
   private final UiHelper.Scrollbar paletteScrollbar = new UiHelper.Scrollbar();
   private final UiHelper.Scrollbar canvasScrollbar = new UiHelper.Scrollbar();

   // Drag & drop inside editor (drag-in, drag-reorder, drag-out delete)
   private String dragKind = null; // "palette_cmd" | "canvas_step"
   private String dragLabel = "";
   private WorkflowStep dragTemplateStep = null;
   private int dragCanvasIndex = -1;
   private double dragStartX = 0.0;
   private double dragStartY = 0.0;
   private double dragCurX = 0.0;
   private double dragCurY = 0.0;
   private boolean dragging = false;

   // Double-click quick append on palette
   private long lastPaletteClickMs = 0L;
   private int lastPaletteClickIdx = -1;

   // Compact 2-level right-click menu on canvas
   private boolean ctxOpen = false;
   private int ctxX = 0;
   private int ctxY = 0;
   private int ctxStepIdx = -1;
   private int ctxHoveredRoot = -1;

   private List<Component> pendingTooltip = null;

   private record PaletteItem(String tag, String title, String subtitle, int badgeColorKind, Supplier<WorkflowStep> factory) {
      // badgeColorKind: 0 = accent, 1 = gold, 2 = danger, 3 = muted
   }

   private record SubMenuItem(String label, boolean danger, Runnable action) {
   }

   private record RootMenuItem(String label, List<SubMenuItem> children, Runnable directAction) {
   }

   public WorkflowStudioScreen(Screen parent) {
      super(Component.literal("假人自动工坊"), 310, 264, 404, 404);
      this.parent = parent;
      if (ClientStateCache.isServerComponentPresent() && !ClientStateCache.getServerWorkflows().isEmpty()) {
         this.overviewScope = "server";
      } else {
         this.overviewScope = "local";
      }
   }

   public static void openWithGuideCheck(Minecraft mc, Screen parent) {
      if (mc == null) {
         return;
      }
      if (!ClientConfig.get().hideWorkflowGuidePopup) {
         mc.setScreen(new WorkflowGuideModalScreen(parent, () -> mc.setScreen(new WorkflowStudioScreen(parent))));
      } else {
         mc.setScreen(new WorkflowStudioScreen(parent));
      }
   }

   @Override
   protected int getTargetCanvasW(int availW, float userScale) {
      return switch (ClientConfig.normalizeWidthMode(ClientConfig.get().uiWidthMode)) {
         case "narrow" -> 316;
         case "wide" -> 394;
         default -> 348;
      };
   }

   @Override
   public boolean isPauseScreen() {
      return false;
   }

   private List<WorkflowStep> activeSteps() {
      if (this.working == null) {
         return List.of();
      }
      return this.working.stepsForPhase(this.activePhase);
   }

   private void markDirty() {
      this.dirty = true;
   }

   private List<FakeWorkflow> currentOverviewWorkflows() {
      return "server".equals(this.overviewScope)
         ? ClientStateCache.getServerWorkflows()
         : ClientStateCache.getLocalWorkflows();
   }

   private void saveWorking(boolean quiet) {
      this.saveWorking(quiet, false);
   }

   private void saveWorking(boolean quiet, boolean autoSaved) {
      if (this.working == null) {
         return;
      }
      boolean toServer = "server".equals(this.editingScope) && ClientStateCache.isServerComponentPresent();
      if (toServer) {
         ClientStateCache.saveServerWorkflow(this.working);
      } else {
         ClientStateCache.saveLocalWorkflow(this.working);
      }
      this.dirty = false;
      if (autoSaved) {
         ClientStateCache.setBanner(
            (toServer ? "已自动保存到服务端工作流: " : "已自动保存到本地工作流: ") + this.working.name,
            false
         );
      } else if (!quiet) {
         ClientStateCache.setBanner(
            (toServer ? "已保存到服务端工作流: " : "已保存到本地工作流: ") + this.working.name,
            false
         );
      }
   }

   private void openChildModal(Screen modal) {
      if (this.minecraft == null || modal == null) {
         return;
      }
      this.openingChildModal = true;
      try {
         this.minecraft.setScreen(modal);
      } finally {
         this.openingChildModal = false;
      }
   }

   private void closeIfAutoCloseOnRun() {
      if (ClientConfig.get().autoCloseOnWorkflowRun && this.minecraft != null) {
         this.minecraft.setScreen(null);
      }
   }

   private void openEditorFor(FakeWorkflow wf, String scope) {
      if (wf == null) {
         return;
      }
      this.working = wf.copy();
      this.working.syncRequiredFakeIdsFromStepsIfEmpty();
      this.editingScope = "server".equals(scope) ? "server" : "local";
      this.activePhase = "startup";
      this.dirty = false;
      this.editorMode = true;
      this.paletteScroll = 0;
      this.canvasScroll = 0;
      this.clearDrag();
      this.ctxOpen = false;
   }

   private void openRequiredFakesModal() {
      if (this.working == null || this.minecraft == null) {
         return;
      }
      this.openChildModal(new WorkflowFakesModalScreen(
         this,
         this.working.name,
         this.selectedRosterFakeIds(),
         selectedIds -> {
            if (this.working != null) {
               this.working.setRequiredFakeIds(selectedIds);
               this.markDirty();
            }
         }
      ));
   }

   private void returnToList() {
      if (this.dirty && this.working != null && ClientConfig.get().workflowAutoSave) {
         this.saveWorking(false, true);
      }
      this.editorMode = false;
      this.working = null;
      this.dirty = false;
      this.clearDrag();
      this.ctxOpen = false;
   }

   private void clearDrag() {
      this.dragKind = null;
      this.dragLabel = "";
      this.dragTemplateStep = null;
      this.dragCanvasIndex = -1;
      this.dragging = false;
   }

   private void clearListDrag() {
      this.listDragging = false;
      this.listDragIndex = -1;
   }

   private boolean isAnyScrollbarDragging() {
      return this.listScrollbar.isDragging() || this.paletteScrollbar.isDragging() || this.canvasScrollbar.isDragging();
   }

   private int leftColW() {
      return Math.max(106, Math.min(126, (int)(this.canvasW * 0.34F)));
   }

   private int canvasColX() {
      return 8 + this.leftColW() + 6;
   }

   private int canvasColW() {
      return this.canvasW - this.canvasColX() - 8;
   }

   /**
    * Compact, centered workflow block width inside the flow canvas (~72% of canvas column)
    * so blocks float cleanly as distinct rounded tiles rather than stretching wall-to-wall.
    */
   private int canvasBlockWidth(int colW) {
      return Math.min(164, Math.max(132, (int)(colW * 0.72F)));
   }

   private int canvasBlockX(int colX, int colW) {
      int bw = this.canvasBlockWidth(colW);
      return colX + Math.max(6, (colW - bw - 8) / 2);
   }

   private int editorBodyY() {
      return 68;
   }

   private boolean isDraggingOutsideCanvas() {
      if (!this.dragging || !"canvas_step".equals(this.dragKind)) {
         return false;
      }
      int cx = this.canvasColX();
      int cw = this.canvasColW();
      int by = this.editorBodyY();
      int bh = this.canvasH - by - 24;
      return !UiHelper.hit(this.dragCurX, this.dragCurY, cx, by, cw, bh);
   }

   private List<OnlineFakePlayerInfo> collectOnlineRequiredFakes() {
      if (this.working == null) {
         return List.of();
      }
      Set<String> needed = new LinkedHashSet<>();
      for (String fid : this.selectedRosterFakeIds()) {
         if (fid != null && !fid.isBlank()) {
            needed.add(fid.trim().toLowerCase());
         }
      }
      if (needed.isEmpty()) {
         return List.of();
      }
      List<OnlineFakePlayerInfo> online = new ArrayList<>();
      for (OnlineFakePlayerInfo info : ClientStateCache.getOnlineFakePlayers()) {
         if (info.id != null && needed.contains(info.id.trim().toLowerCase())) {
            online.add(info);
         }
      }
      return online;
   }

   private String inferLastFakeId() {
      List<String> roster = this.selectedRosterFakeIds();
      if (roster.isEmpty()) {
         return "";
      }
      List<WorkflowStep> steps = this.activeSteps();
      for (int i = steps.size() - 1; i >= 0; i--) {
         WorkflowStep s = steps.get(i);
         if (s != null && s.targetFakeId != null && !s.targetFakeId.isBlank()) {
            for (String fid : roster) {
               if (fid.equalsIgnoreCase(s.targetFakeId.trim())) {
                  return fid;
               }
            }
         }
      }
      return roster.get(0);
   }

   private List<String> selectedRosterFakeIds() {
      List<String> out = new ArrayList<>();
      if (this.working != null && this.working.requiredFakeIds != null) {
         for (String fid : this.working.requiredFakeIds) {
            if (fid != null && !fid.isBlank()) {
               String trimmed = fid.trim();
               boolean exists = false;
               for (String e : out) {
                  if (e.equalsIgnoreCase(trimmed)) {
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

   private String resolveFakeDisplay(String fakeId) {
      if (fakeId == null || fakeId.isBlank()) {
         return "";
      }
      FakePlayerProfile p = ClientStateCache.findProfileById(fakeId);
      if (p != null) {
         return p.getDisplayResolved();
      }
      OnlineFakePlayerInfo o = ClientStateCache.getOnlineInfoForTab(null, fakeId);
      return o != null ? o.getDisplayResolved() : fakeId;
   }

   private UUID resolveFakeUuid(String fakeId) {
      if (fakeId == null || fakeId.isBlank()) {
         return null;
      }
      FakePlayerProfile p = ClientStateCache.findProfileById(fakeId);
      if (p != null) {
         return UiHelper.parseUuidOrNull(p.uuid);
      }
      OnlineFakePlayerInfo o = ClientStateCache.getOnlineInfoForTab(null, fakeId);
      return o != null ? UiHelper.parseUuidOrNull(o.uuid) : null;
   }

   // ==================== PALETTE BUILDERS ====================

   private List<PaletteItem> currentCommandItems() {
      List<PaletteItem> out = new ArrayList<>();
      if ("redstone".equals(this.paletteTab)) {
         out.add(new PaletteItem(
            "红石", "若已打开 → 跳过下一步", "防重复拉杆把机器关掉", 1,
            () -> WorkflowStep.redstoneCheck(this.inferLastFakeId(), "on", "skip_next", "如果已打开 → 跳过下一步")
         ));
         out.add(new PaletteItem(
            "红石", "若已关闭 → 跳过下一步", "防重复拉杆把机器打开", 1,
            () -> WorkflowStep.redstoneCheck(this.inferLastFakeId(), "off", "skip_next", "如果已关闭 → 跳过下一步")
         ));
         out.add(new PaletteItem(
            "红石", "若指示灯亮 → 跳过下一步", "红石灯/铜灯亮起则跳过", 1,
            () -> WorkflowStep.redstoneCheck(this.inferLastFakeId(), "on", "skip_next", "如果灯已亮 → 跳过下一步")
         ));
         out.add(new PaletteItem(
            "红石", "若门已打开 → 跳过下一步", "门/活板门已开则跳过", 1,
            () -> WorkflowStep.redstoneCheck(this.inferLastFakeId(), "on", "skip_next", "如果门已开 → 跳过下一步")
         ));
         out.add(new PaletteItem(
            "红石", "若已打开 → 结束本流程", "机器已开则直接结束", 1,
            () -> WorkflowStep.redstoneCheck(this.inferLastFakeId(), "on", "stop_phase", "如果已打开 → 结束当前流程")
         ));
         out.add(new PaletteItem(
            "红石", "若已关闭 → 结束本流程", "机器已关则直接结束", 1,
            () -> WorkflowStep.redstoneCheck(this.inferLastFakeId(), "off", "stop_phase", "如果已关闭 → 结束当前流程")
         ));
         return out;
      }

      if ("flow".equals(this.cmdSubFilter)) {
         out.add(new PaletteItem("流程", "上线假人", "派遣并清理残留动作", 0, () -> WorkflowStep.summon(this.inferLastFakeId(), true)));
         out.add(new PaletteItem("流程", "下线假人", "召回目标假人实体", 2, () -> WorkflowStep.recall(this.inferLastFakeId())));
         out.add(new PaletteItem("流程", "停止动作", "清空全部进行中动作", 3, () -> WorkflowStep.stop(this.inferLastFakeId())));
         out.add(new PaletteItem("延时", "等待 3 秒", "60 刻短时缓冲", 3, () -> WorkflowStep.waitTicks(60, "等待 3 秒")));
         out.add(new PaletteItem("延时", "等待 5 秒", "100 刻启动/收尾", 3, () -> WorkflowStep.waitTicks(100, "等待 5 秒")));
         out.add(new PaletteItem("延时", "等待 10 秒", "200 刻区块处理", 3, () -> WorkflowStep.waitTicks(200, "等待 10 秒")));
         out.add(new PaletteItem("命令", "自定义指令", "支持 {name}", 1, () -> WorkflowStep.custom(this.inferLastFakeId(), "自定义指令", "")));
      } else if ("basic".equals(this.cmdSubFilter)) {
         out.add(new PaletteItem("动作", "右键 (单次)", "拉杆/按钮交互", 0, () -> WorkflowStep.action(this.inferLastFakeId(), "use", "once", 20)));
         out.add(new PaletteItem("动作", "右键 (持续)", "持续种树/钓鱼", 0, () -> WorkflowStep.action(this.inferLastFakeId(), "use", "continuous", 20)));
         out.add(new PaletteItem("动作", "左键 (单次)", "单次攻击/挖掘", 0, () -> WorkflowStep.action(this.inferLastFakeId(), "attack", "once", 20)));
         out.add(new PaletteItem("动作", "左键 (循环)", "定时间隔攻击", 0, () -> WorkflowStep.action(this.inferLastFakeId(), "attack", "interval", 15)));
         out.add(new PaletteItem("动作", "潜行开关", "切换蹲下状态", 0, () -> WorkflowStep.action(this.inferLastFakeId(), "sneak", "once", 1)));
         out.add(new PaletteItem("动作", "原地跳跃", "跳跃动作", 0, () -> WorkflowStep.action(this.inferLastFakeId(), "jump", "once", 20)));
         out.add(new PaletteItem("动作", "丢弃物品", "丢出物品", 0, () -> WorkflowStep.action(this.inferLastFakeId(), "drop", "once", 20)));
      } else {
         java.util.Map<String, Boolean> mods = ClientStateCache.getDetectedMods();
         boolean anyInstalledMatch = false;
         for (WorkflowStep.WorkCommandPreset wp : WorkflowStep.WORK_PRESETS) {
            if (Boolean.TRUE.equals(mods.get(wp.modKey()))) {
               anyInstalledMatch = true;
               break;
            }
         }
         for (WorkflowStep.WorkCommandPreset wp : WorkflowStep.WORK_PRESETS) {
            if (!anyInstalledMatch || Boolean.TRUE.equals(mods.get(wp.modKey()))) {
               out.add(new PaletteItem(
                  wp.modShort(),
                  wp.chineseName(),
                  wp.modShort() + " · " + wp.argHint(),
                  1,
                  () -> WorkflowStep.work(this.inferLastFakeId(), wp.key(), wp.defaultArg())
               ));
            }
         }
      }
      return out;
   }

   // ==================== RENDERING ====================

   @Override
   protected void renderScaled(GuiGraphics g, int mouseX, int mouseY, float delta) {
      ThemeManager.Theme theme = ThemeManager.current();
      this.pendingTooltip = null;

      UiHelper.drawWindow(g, 0, 0, this.canvasW, this.canvasH, theme);
      UiHelper.drawHeader(g, 1, 1, this.canvasW - 2, 24, theme);

      if (!this.editorMode || this.working == null) {
         this.renderOverviewList(g, mouseX, mouseY, theme);
      } else {
         this.renderFlowEditor(g, mouseX, mouseY, theme);
      }
   }

   // -------------------- VIEW 1: COMPACT 2-ROW OVERVIEW LIST --------------------

   private void renderOverviewList(GuiGraphics g, int mx, int my, ThemeManager.Theme theme) {
      List<FakeWorkflow> localWfs = ClientStateCache.getLocalWorkflows();
      List<FakeWorkflow> serverWfs = ClientStateCache.getServerWorkflows();
      boolean serverScope = "server".equals(this.overviewScope);
      List<FakeWorkflow> workflows = serverScope ? serverWfs : localWfs;
      boolean canOperate = ClientStateCache.canOperateFakePlayers();
      boolean serverOk = ClientStateCache.isServerComponentPresent();
      ClientConfig cfg = ClientConfig.get();
      boolean allowHover = !this.listDragging && !this.listScrollbar.isDragging();

      UiHelper.drawAnimatedHubIcon(g, 8, 5, 14);
      g.drawString(this.font, "自动工坊", 25, 8, theme.text(), false);

      int curX = this.canvasW - 8;
      int backW = 32;
      int backX = curX - backW;
      UiHelper.drawButton(g, this.font, backX, 4, backW, 16, "返回", theme.panelAlt(), theme.border(), theme.text(), allowHover && UiHelper.hit((double)mx, (double)my, backX, 4, backW, 16), false);
      curX = backX - 3;

      if (cfg.moduleCarpetCommands) {
         int cmdW = 32;
         int cmdX = curX - cmdW;
         boolean cmdHov = allowHover && UiHelper.hit((double)mx, (double)my, cmdX, 4, cmdW, 16);
         UiHelper.drawButton(g, this.font, cmdX, 4, cmdW, 16, "指令", theme.panelAlt(), cmdHov ? theme.accent() : theme.border(), theme.text(), cmdHov, false);
         curX = cmdX - 3;
      }

      int guideW = 30;
      int guideX = curX - guideW;
      boolean gHov = allowHover && UiHelper.hit((double)mx, (double)my, guideX, 4, guideW, 16);
      UiHelper.drawButton(g, this.font, guideX, 4, guideW, 16, "必读", theme.panelAlt(), gHov ? theme.gold() : theme.border(), theme.gold(), gHov, false);
      curX = guideX - 3;

      int newW = 44;
      int newX = curX - newW;
      boolean nHov = allowHover && UiHelper.hit((double)mx, (double)my, newX, 4, newW, 16);
      UiHelper.drawPrimaryButton(g, this.font, newX, 4, newW, 16, "+ 新建", theme.accent(), nHov, serverScope && !serverOk);

      // Row 1 (y = 28, h = 16): Local vs Server Workflow Tabs
      int tabY = 28;
      int tabW = 86;
      boolean locHov = allowHover && UiHelper.hit((double)mx, (double)my, 8, tabY, tabW, 16);
      UiHelper.drawSelectableButton(g, this.font, 8, tabY, tabW, 16, "本地工作流(" + localWfs.size() + ")", theme.accent(), !serverScope, locHov, false);
      boolean srvHov = allowHover && UiHelper.hit((double)mx, (double)my, 97, tabY, tabW + 8, 16);
      UiHelper.drawSelectableButton(g, this.font, 97, tabY, tabW + 8, 16, "服务端工作流(" + serverWfs.size() + ")", theme.gold(), serverScope, srvHov, !serverOk);
      if (srvHov && !serverOk) {
         this.pendingTooltip = UiHelper.buildCommandTooltip("服务端工作流", "当前未连接服务端组件", "需服务端安装假人综合管理中枢后方可上传与直接操作服务端工作流");
      }

      int autoCloseW = 56;
      int autoCloseX = this.canvasW - 8 - autoCloseW;
      boolean acHov = allowHover && UiHelper.hit((double)mx, (double)my, autoCloseX, tabY, autoCloseW, 16);
      UiHelper.drawSelectableButton(g, this.font, autoCloseX, tabY, autoCloseW, 16, "执行后关闭", theme.accent(), cfg.autoCloseOnWorkflowRun, acHov, false);
      if (acHov) {
         this.pendingTooltip = UiHelper.buildCommandTooltip(
            "执行工作流时自动关闭界面",
            cfg.autoCloseOnWorkflowRun ? "当前：已开启" : "当前：已关闭",
            "点击开机、关机或定时运行时，自动关闭工作流页面或主界面"
         );
      }

      String scopeHint = serverScope ? (serverOk ? "服务端共享 · 直接操作" : "未连接服务端") : "客户端本地 · 可上传服务端";
      int hintX = 196;
      int hintMaxW = autoCloseX - hintX - 4;
      if (hintMaxW > 36) {
         g.drawString(this.font, UiHelper.truncate(this.font, scopeHint, hintMaxW), hintX, tabY + 4, theme.muted(), false);
      }

      int listX = 8;
      int listY = 47;
      int footerH = 19;
      int listW = this.canvasW - 16;
      int listH = this.canvasH - listY - footerH - 4;
      UiHelper.drawPanel(g, listX, listY, listW, listH, theme.panel(), theme.border());

      if (workflows.isEmpty()) {
         int midX = listX + listW / 2;
         int midY = listY + listH / 2 - 20;
         UiHelper.drawCenteredText(g, this.font, serverScope ? "服务端暂无工作流" : "本地暂无工作流", listX, midY, listW, 12, theme.text());
         UiHelper.drawCenteredText(
            g, this.font,
            serverScope ? "可直接新建，或从「本地工作流」一键上传" : "点击下方新建，配好后可一键上传到服务端",
            listX, midY + 14, listW, 12, theme.muted()
         );
         int cBtnW = 96;
         int cBtnX = midX - cBtnW / 2;
         int cBtnY = midY + 30;
         UiHelper.drawPrimaryButton(g, this.font, cBtnX, cBtnY, cBtnW, 18, "+ 新建空白工作流", theme.accent(), allowHover && UiHelper.hit((double)mx, (double)my, cBtnX, cBtnY, cBtnW, 18), serverScope && !serverOk);
         this.listScrollbar.render(g, listX + listW - 2, listY + 3, listH - 6, 0, listH - 6, listH - 6, mx, my, false, theme);
      } else {
         int innerTop = listY + 5;
         int innerH = listH - 10;
         int totalH = workflows.size() * LIST_STRIDE;
         this.listScroll = Math.max(0, Math.min(this.listScroll, Math.max(0, totalH - innerH)));
         boolean hasScroll = totalH > innerH;
         int rightPad = hasScroll ? 11 : 6;
         int cx = listX + 6;
         int cw = listW - 6 - rightPad;

         g.enableScissor(listX + 2, listY + 2, listX + listW - rightPad, listY + listH - 2);
         for (int i = 0; i < workflows.size(); i++) {
            FakeWorkflow wf = workflows.get(i);
            int cy = innerTop + i * LIST_STRIDE - this.listScroll;
            if (cy + LIST_CARD_H < listY || cy > listY + listH) {
               continue;
            }
            WorkflowRuntimeStatus st = ClientStateCache.getWorkflowStatus(wf.id);
            boolean active = st != null && st.isActive();
            boolean isDragged = this.listDragging && this.listDragIndex == i;
            boolean inView = allowHover && my >= listY + 2 && my < listY + listH - 2 && mx < listX + listW - rightPad;
            boolean cardHov = inView && UiHelper.hit((double)mx, (double)my, cx, cy, cw, LIST_CARD_H);

            int cardAccent = active ? theme.accent() : (wf.isScheduleReady() ? theme.gold() : (serverScope ? UiHelper.blend(theme.border(), theme.gold(), 0.45F) : theme.border()));
            UiHelper.drawBlockCard(g, cx, cy, cw, LIST_CARD_H, cardAccent, active || isDragged, cardHov, theme);

            // Row 1 (cy + 5): Drag grip + Name + Rename button + Compact right status badge
            g.drawString(this.font, "⋮⋮", cx + 7, cy + 6, cardHov ? theme.accent() : theme.muted(), false);

            int reqCount = wf.getRequiredFakeIdsResolved().size();
            String metaRight = active
               ? ("● " + UiHelper.truncate(this.font, st.statusText, 76))
               : ((wf.isScheduleReady() ? "⏱ " : "") + reqCount + "假人 · " + wf.startupSteps.size() + "/" + wf.shutdownSteps.size() + "步");
            int metaCol = active ? theme.accent() : (wf.isScheduleReady() ? theme.gold() : theme.muted());
            int metaW = this.font.width(metaRight);
            int metaX = cx + cw - metaW - 7;
            g.drawString(this.font, metaRight, metaX, cy + 6, metaCol, false);

            int nameX = cx + 19;
            int nameMaxW = Math.max(40, metaX - nameX - 22);
            String titleStr = UiHelper.truncate(this.font, wf.name, nameMaxW);
            g.drawString(this.font, titleStr, nameX, cy + 6, theme.text(), false);
            int renX = nameX + this.font.width(titleStr) + 4;
            boolean renHov = inView && UiHelper.hit((double)mx, (double)my, renX, cy + 3, 14, 14);
            UiHelper.drawButton(g, this.font, renX, cy + 3, 14, 14, "✎", theme.panelAlt(), renHov ? theme.accent() : theme.border(), renHov ? theme.accent() : theme.muted(), renHov, false);

            // Row 2 (cy + 23, h = 16): Custom switch buttons on left; 定时 / 定时运行 / 上传(or 存本地) / 编辑 / 删 on right
            int btnY = cy + 23;
            int sw1W = Math.max(32, Math.min(48, this.font.width(wf.getStartupButtonLabel()) + 8));
            int sw2W = Math.max(32, Math.min(48, this.font.width(wf.getShutdownButtonLabel()) + 8));
            int swStartX = cx + 8;

            boolean upHov = false;
            boolean dnHov = false;
            boolean abHov = false;
            if (active) {
               int abW = sw1W + 3 + sw2W;
               abHov = inView && UiHelper.hit((double)mx, (double)my, swStartX, btnY, abW, 16);
               UiHelper.drawPrimaryButton(g, this.font, swStartX, btnY, abW, 16, "■ 中止", theme.danger(), abHov, false);
            } else {
               upHov = inView && UiHelper.hit((double)mx, (double)my, swStartX, btnY, sw1W, 16);
               UiHelper.drawPrimaryButton(g, this.font, swStartX, btnY, sw1W, 16, wf.getStartupButtonLabel(), theme.accent(), upHov, !canOperate || !serverOk);
               dnHov = inView && UiHelper.hit((double)mx, (double)my, swStartX + sw1W + 3, btnY, sw2W, 16);
               UiHelper.drawButton(g, this.font, swStartX + sw1W + 3, btnY, sw2W, 16, wf.getShutdownButtonLabel(), theme.panelAlt(), dnHov ? theme.danger() : theme.border(), dnHov ? theme.danger() : theme.text(), dnHov, !canOperate || !serverOk);
            }

            int bx = cx + cw - 6;
            int delW = 18;
            int delX = bx - delW;
            boolean delHov = inView && UiHelper.hit((double)mx, (double)my, delX, btnY, delW, 16);
            UiHelper.drawButton(g, this.font, delX, btnY, delW, 16, "删", theme.panelAlt(), delHov ? theme.danger() : theme.border(), theme.danger(), delHov, false);
            bx = delX - 3;

            int editW = 26;
            int editX = bx - editW;
            boolean editHov = inView && UiHelper.hit((double)mx, (double)my, editX, btnY, editW, 16);
            UiHelper.drawButton(g, this.font, editX, btnY, editW, 16, "编辑", theme.panelAlt(), editHov ? theme.accent() : theme.border(), theme.text(), editHov, false);
            bx = editX - 3;

            int syncW = serverScope ? 34 : 28;
            int syncX = bx - syncW;
            boolean syncDis = !serverScope && !serverOk;
            boolean syncHov = inView && UiHelper.hit((double)mx, (double)my, syncX, btnY, syncW, 16);
            UiHelper.drawButton(
               g, this.font, syncX, btnY, syncW, 16, serverScope ? "存本地" : "上传",
               theme.panelAlt(), syncHov && !syncDis ? (serverScope ? theme.accent() : theme.gold()) : theme.border(),
               serverScope ? theme.accent() : theme.gold(), syncHov, syncDis
            );
            bx = syncX - 3;

            boolean schedReady = wf.isScheduleReady();
            int runSchW = 40;
            int runSchX = bx - runSchW;
            boolean runSchDis = !schedReady || !canOperate || !serverOk || active;
            boolean runSchHov = inView && UiHelper.hit((double)mx, (double)my, runSchX, btnY, runSchW, 16);
            UiHelper.drawPrimaryButton(g, this.font, runSchX, btnY, runSchW, 16, "定时运行", theme.gold(), runSchHov, runSchDis);
            bx = runSchX - 3;

            int setSchW = 26;
            int setSchX = bx - setSchW;
            boolean setSchHov = inView && UiHelper.hit((double)mx, (double)my, setSchX, btnY, setSchW, 16);
            UiHelper.drawSelectableButton(g, this.font, setSchX, btnY, setSchW, 16, "定时", theme.gold(), schedReady, setSchHov, false);

            if (renHov) {
               this.pendingTooltip = UiHelper.buildCommandTooltip("命名与自定义开关", "", "修改工作流名称、备注及两个开关按钮显示文字");
            } else if (syncHov) {
               this.pendingTooltip = serverScope
                  ? UiHelper.buildCommandTooltip("保存到本地工作流", "", "将此服务端工作流复制一份保存到客户端本地配置")
                  : UiHelper.buildCommandTooltip("上传到服务端", serverOk ? "服务端已连接" : "需服务端安装本模组", "将此本地工作流上传至服务端保存，供客户端直接操作");
            } else if (runSchHov) {
               this.pendingTooltip = UiHelper.buildCommandTooltip(
                  "按定时策略运行",
                  wf.formatScheduleSummary(),
                  schedReady ? "点击立即按已配置的定时策略启动" : "未进行定时配置，无法使用！请先左键点击「定时」配置"
               );
            } else if (setSchHov) {
               this.pendingTooltip = UiHelper.buildCommandTooltip("配置定时策略", wf.formatScheduleSummary(), "左键打开定时配置弹窗");
            } else if (cardHov && !upHov && !dnHov && !abHov && !editHov && !delHov) {
               List<Component> tip = new ArrayList<>();
               tip.add(Component.literal((serverScope ? "[服务端] " : "[本地] ") + wf.name).withStyle(ChatFormatting.WHITE, ChatFormatting.BOLD));
               tip.add(Component.literal("所需假人: " + reqCount + " 个  ·  " + wf.getStartupButtonLabel() + " " + wf.startupSteps.size() + "步 / " + wf.getShutdownButtonLabel() + " " + wf.shutdownSteps.size() + "步").withStyle(ChatFormatting.AQUA));
               tip.add(Component.literal("定时: " + wf.formatScheduleSummary()).withStyle(schedReady ? ChatFormatting.GOLD : ChatFormatting.GRAY));
               if (wf.note != null && !wf.note.isBlank()) {
                  tip.add(Component.literal("备注: " + wf.note).withStyle(ChatFormatting.WHITE));
               }
               tip.add(Component.literal("按住卡片上下拖拽可调整顺序").withStyle(ChatFormatting.DARK_GRAY));
               this.pendingTooltip = tip;
            }
         }

         if (this.listDragging) {
            int insIdx = this.computeListInsertIndex(this.listDragCurY, innerTop, workflows.size());
            int lineY = innerTop + insIdx * LIST_STRIDE - this.listScroll - 3;
            if (lineY >= listY + 2 && lineY <= listY + listH - 2) {
               g.fill(listX + 6, lineY, listX + listW - rightPad - 2, lineY + 2, theme.accent());
            }
         }

         g.disableScissor();
         this.listScrollbar.render(g, listX + listW - 2, listY + 3, listH - 6, this.listScroll, innerH, totalH, mx, my, !this.listDragging, theme);
      }

      int fy = this.canvasH - footerH;
      g.fill(2, fy, this.canvasW - 2, fy + 1, theme.border());
      String banner = ClientStateCache.getActiveBannerMessage();
      String foot = !banner.isEmpty() ? banner : (serverScope ? "直接操作服务端工作流 · 可「存本地」备份" : "配置好后可一键「上传」到服务端 · 拖拽调序");
      g.drawString(this.font, UiHelper.truncate(this.font, foot, this.canvasW - 16), 8, fy + 6, !banner.isEmpty() && ClientStateCache.isActiveBannerError() ? theme.danger() : theme.muted(), false);
   }

   // -------------------- VIEW 2: COMPACT VISUAL FLOW EDITOR WITH SHRUNK ROUNDED CANVAS BLOCKS --------------------

   private void renderFlowEditor(GuiGraphics g, int mx, int my, ThemeManager.Theme theme) {
      FakeWorkflow wf = this.working;
      boolean allowHover = !this.ctxOpen && !this.dragging && !this.isAnyScrollbarDragging();
      boolean canOperate = ClientStateCache.canOperateFakePlayers();
      boolean serverOk = ClientStateCache.isServerComponentPresent();

      UiHelper.drawAnimatedHubIcon(g, 8, 5, 14);

      int curX = this.canvasW - 8;
      int backW = 32;
      int backX = curX - backW;
      boolean backHov = allowHover && UiHelper.hit((double)mx, (double)my, backX, 4, backW, 16);
      UiHelper.drawButton(g, this.font, backX, 4, backW, 16, "返回", theme.panelAlt(), backHov ? theme.accent() : theme.border(), theme.text(), backHov, false);
      boolean autoSaveOn = ClientConfig.get().workflowAutoSave;
      if (backHov) {
         this.pendingTooltip = UiHelper.buildCommandTooltip(
            "返回工作流列表",
            "快捷键 E / Esc",
            autoSaveOn ? "自动保存修改并返回工坊总览页" : "未开启自动保存，未保存修改将被放弃"
         );
      }
      curX = backX - 3;

      int runW = 38;
      int runX = curX - runW;
      String phaseBtnName = "shutdown".equals(this.activePhase) ? wf.getShutdownButtonLabel() : wf.getStartupButtonLabel();
      boolean runHov = allowHover && UiHelper.hit((double)mx, (double)my, runX, 4, runW, 16);
      UiHelper.drawPrimaryButton(g, this.font, runX, 4, runW, 16, "▶" + UiHelper.truncate(this.font, phaseBtnName, 24), theme.gold(), runHov, !canOperate || !serverOk);
      curX = runX - 3;

      int saveW = 32;
      int saveX = curX - saveW;
      UiHelper.drawPrimaryButton(g, this.font, saveX, 4, saveW, 16, this.dirty ? "保存*" : "保存", theme.accent(), allowHover && UiHelper.hit((double)mx, (double)my, saveX, 4, saveW, 16), false);
      curX = saveX - 3;

      if ("local".equals(this.editingScope)) {
         int upW = 28;
         int upX = curX - upW;
         boolean upHov = allowHover && UiHelper.hit((double)mx, (double)my, upX, 4, upW, 16);
         UiHelper.drawButton(g, this.font, upX, 4, upW, 16, "上传", theme.panelAlt(), upHov && serverOk ? theme.gold() : theme.border(), theme.gold(), upHov, !serverOk);
         if (upHov) {
            this.pendingTooltip = UiHelper.buildCommandTooltip("上传工作流到服务端", serverOk ? "保存并同步到服务端" : "未连接服务端", "上传后可在「服务端工作流」中直接操作");
         }
         curX = upX - 3;
      }

      int clrW = 32;
      int clrX = curX - clrW;
      boolean clrHov = allowHover && UiHelper.hit((double)mx, (double)my, clrX, 4, clrW, 16);
      UiHelper.drawSelectableButton(g, this.font, clrX, 4, clrW, 16, "清动", theme.accent(), wf.clearActionsOnSummon, clrHov, false);
      if (clrHov) {
         this.pendingTooltip = UiHelper.buildCommandTooltip("上线前自动清空残留动作", wf.clearActionsOnSummon ? "当前：已开启" : "当前：已关闭", "防止假人上线时沿用上次挂机动作误拉拉杆（强烈建议保持开启）");
      }

      String scopeTag = "server".equals(this.editingScope) ? "[服] " : "[本] ";
      String title = scopeTag + wf.name + (this.dirty ? " *" : "");
      int titleMaxW = Math.max(38, clrX - 46);
      String clippedTitle = UiHelper.truncate(this.font, title, titleMaxW);
      g.drawString(this.font, clippedTitle, 25, 8, theme.text(), false);
      int renBtnX = 25 + this.font.width(clippedTitle) + 3;
      boolean renHov = allowHover && UiHelper.hit((double)mx, (double)my, renBtnX, 4, 14, 16);
      UiHelper.drawButton(g, this.font, renBtnX, 4, 14, 16, "✎", theme.panelAlt(), renHov ? theme.accent() : theme.border(), renHov ? theme.accent() : theme.muted(), renHov, false);

      // Row 1 (y = 28, h = 16): Phase Switch Tabs + Clear Phase
      int barY = 28;
      int pTabW = 74;
      boolean upAct = "startup".equals(this.activePhase);
      boolean dnAct = "shutdown".equals(this.activePhase);
      String upLbl = UiHelper.truncate(this.font, wf.getStartupButtonLabel(), 36) + "(" + wf.startupSteps.size() + ")";
      String dnLbl = UiHelper.truncate(this.font, wf.getShutdownButtonLabel(), 36) + "(" + wf.shutdownSteps.size() + ")";

      UiHelper.drawSelectableButton(g, this.font, 8, barY, pTabW, 16, upLbl, theme.accent(), upAct, allowHover && UiHelper.hit((double)mx, (double)my, 8, barY, pTabW, 16), false);
      UiHelper.drawSelectableButton(g, this.font, 85, barY, pTabW, 16, dnLbl, theme.danger(), dnAct, allowHover && UiHelper.hit((double)mx, (double)my, 85, barY, pTabW, 16), false);

      int clrPhaseW = 38;
      int clrPhaseX = this.canvasW - 8 - clrPhaseW;
      boolean cpHov = allowHover && UiHelper.hit((double)mx, (double)my, clrPhaseX, barY, clrPhaseW, 16);
      UiHelper.drawButton(g, this.font, clrPhaseX, barY, clrPhaseW, 16, "清空", theme.panelAlt(), cpHov ? theme.danger() : theme.border(), cpHov ? theme.danger() : theme.muted(), cpHov, this.activeSteps().isEmpty());
      if (cpHov) {
         this.pendingTooltip = UiHelper.buildCommandTooltip("清空当前阶段步骤", "", "删除本阶段画布中的全部步骤积木");
      }

      int autoSaveW = 46;
      int autoSaveX = clrPhaseX - 3 - autoSaveW;
      boolean asHov = allowHover && UiHelper.hit((double)mx, (double)my, autoSaveX, barY, autoSaveW, 16);
      UiHelper.drawSelectableButton(g, this.font, autoSaveX, barY, autoSaveW, 16, "自动保存", theme.accent(), autoSaveOn, asHov, false);
      if (asHov) {
         this.pendingTooltip = UiHelper.buildCommandTooltip(
            "编辑页自动保存",
            autoSaveOn ? "当前：已开启（默认）" : "当前：已关闭",
            "触发「返回」、按 E / Esc 或关闭编辑页时自动保存修改"
         );
      }

      int hintMaxW = autoSaveX - 166;
      if (hintMaxW > 46) {
         g.drawString(this.font, UiHelper.truncate(this.font, "点击编辑 · 拖出删除", hintMaxW), 164, barY + 4, theme.muted(), false);
      }

      // Row 2 (y = 47, h = 18): Standalone Required Fakes Selector Bar
      int reqY = 47;
      int reqW = this.canvasW - 16;
      List<String> reqIds = this.selectedRosterFakeIds();
      List<OnlineFakePlayerInfo> onlineReq = this.collectOnlineRequiredFakes();
      boolean hasOnlineReq = !onlineReq.isEmpty();
      UiHelper.drawPanel(
         g, 8, reqY, reqW, 18,
         reqIds.isEmpty() ? UiHelper.blend(theme.panel(), theme.gold(), 0.08F) : theme.panel(),
         hasOnlineReq ? theme.gold() : (reqIds.isEmpty() ? theme.gold() : theme.border())
      );

      int rightBtnX = 8 + reqW - 3;
      int pickW = 42;
      int pickX = rightBtnX - pickW;
      boolean pickHov = allowHover && UiHelper.hit((double)mx, (double)my, pickX, reqY + 2, pickW, 14);
      UiHelper.drawPrimaryButton(g, this.font, pickX, reqY + 2, pickW, 14, "+ 选择", theme.accent(), pickHov, false);
      if (pickHov) {
         this.pendingTooltip = UiHelper.buildCommandTooltip("选择所需假人", "已选 " + reqIds.size() + " 个假人", "勾选本工作流需要用到的假人；拖入的指令和红石积木会在弹窗中从这里选择假人");
      }
      rightBtnX = pickX - 3;

      if (hasOnlineReq) {
         int hlW = 28;
         int hlX = rightBtnX - hlW;
         boolean hlHov = allowHover && UiHelper.hit((double)mx, (double)my, hlX, reqY + 2, hlW, 14);
         UiHelper.drawButton(g, this.font, hlX, reqY + 2, hlW, 14, "追踪", theme.panelAlt(), theme.gold(), theme.gold(), hlHov, !serverOk);
         if (hlHov) {
            this.pendingTooltip = UiHelper.buildCommandTooltip("高亮追踪在场假人", "当前在场 " + onlineReq.size() + " 个", "为所需在场假人添加 30 秒发光高亮并播报坐标");
         }
         rightBtnX = hlX - 4;
      }

      String reqLbl = "所需假人:";
      g.drawString(this.font, reqLbl, 13, reqY + 5, theme.accent(), false);
      int chipX = 13 + this.font.width(reqLbl) + 4;
      if (reqIds.isEmpty()) {
         g.drawString(this.font, UiHelper.truncate(this.font, "未添加（点击右侧 + 选择）", Math.max(20, rightBtnX - chipX)), chipX, reqY + 5, theme.gold(), false);
      } else {
         int shown = 0;
         for (int i = 0; i < reqIds.size(); i++) {
            String fid = reqIds.get(i);
            String disp = this.resolveFakeDisplay(fid);
            boolean isOn = ClientStateCache.getOnlineInfoForTab(null, fid) != null;
            String chipTxt = (isOn ? "●" : "") + disp;
            int cw = Math.min(64, this.font.width(chipTxt) + 18);
            if (chipX + cw > rightBtnX - 18 && i < reqIds.size()) {
               String more = "+" + (reqIds.size() - shown);
               g.drawString(this.font, more, chipX, reqY + 5, theme.muted(), false);
               break;
            }
            g.fill(chipX, reqY + 2, chipX + cw, reqY + 16, theme.panelAlt());
            UiHelper.drawOutline(g, chipX, reqY + 2, cw, 14, isOn ? theme.gold() : theme.border());
            UiHelper.drawPlayerHead(g, this.resolveFakeUuid(fid), fid, chipX + 2, reqY + 4, 10);
            g.drawString(this.font, UiHelper.truncate(this.font, disp, cw - 15), chipX + 14, reqY + 5, isOn ? theme.gold() : theme.text(), false);
            chipX += cw + 3;
            shown++;
         }
      }

      int bodyY = this.editorBodyY();
      int footerH = 19;
      int bodyH = this.canvasH - bodyY - footerH - 4;
      int lW = this.leftColW();
      int cX = this.canvasColX();
      int cW = this.canvasColW();

      this.drawPaletteColumn(g, 8, bodyY, lW, bodyH, mx, my, allowHover, theme);
      this.drawFlowCanvasColumn(g, cX, bodyY, cW, bodyH, mx, my, allowHover, theme);

      int fy = this.canvasH - footerH;
      g.fill(2, fy, this.canvasW - 2, fy + 1, theme.border());
      String banner = ClientStateCache.getActiveBannerMessage();
      String foot = !banner.isEmpty() ? banner : "先选所需假人 · 拖入指令/红石积木 · 左键积木配置假人与动作";
      g.drawString(this.font, UiHelper.truncate(this.font, foot, this.canvasW - 16), 8, fy + 6, !banner.isEmpty() && ClientStateCache.isActiveBannerError() ? theme.danger() : theme.muted(), false);
   }

   private void drawPaletteColumn(GuiGraphics g, int x, int y, int w, int h, int mx, int my, boolean allowHover, ThemeManager.Theme theme) {
      boolean dragOutDelete = this.isDraggingOutsideCanvas();
      UiHelper.drawPanel(g, x, y, w, h, theme.panel(), dragOutDelete ? theme.danger() : theme.border());

      if (dragOutDelete) {
         UiHelper.drawPanel(g, x + 5, y + 5, w - 10, h - 10, UiHelper.blend(theme.panel(), theme.danger(), 0.25F), theme.danger());
         UiHelper.drawCenteredText(g, this.font, "松开删除步骤", x, y + h / 2 - 12, w, 12, theme.danger());
         UiHelper.drawCenteredText(g, this.font, "拖回画布取消", x, y + h / 2 + 2, w, 12, theme.muted());
         return;
      }

      // 2 Palette tabs: 指令 | 红石
      int tW = (w - 10) / 2;
      String[] tabKeys = new String[]{"commands", "redstone"};
      String[] tabLabels = new String[]{"指令", "红石"};
      for (int i = 0; i < 2; i++) {
         int tx = x + 4 + i * (tW + 2);
         int curW = i == 1 ? (w - 8 - tW - 2) : tW;
         boolean act = tabKeys[i].equals(this.paletteTab);
         boolean isRed = i == 1;
         boolean hov = allowHover && UiHelper.hit((double)mx, (double)my, tx, y + 4, curW, 16);
         UiHelper.drawSelectableButton(g, this.font, tx, y + 4, curW, 16, tabLabels[i], isRed ? theme.gold() : theme.accent(), act, hov, false);
      }

      int listTop = y + 23;
      if ("commands".equals(this.paletteTab)) {
         int subW = (w - 12) / 3;
         String[] sKeys = new String[]{"flow", "basic", "work"};
         String[] sLbls = new String[]{"流程", "动作", "工作"};
         for (int i = 0; i < 3; i++) {
            int sx = x + 4 + i * (subW + 2);
            boolean act = sKeys[i].equals(this.cmdSubFilter);
            boolean hov = allowHover && UiHelper.hit((double)mx, (double)my, sx, listTop, subW, 14);
            UiHelper.drawSelectableButton(g, this.font, sx, listTop, subW, 14, sLbls[i], theme.accent(), act, hov, false);
         }
         listTop += 17;
      } else {
         g.drawString(this.font, UiHelper.truncate(this.font, "红石开关判断", w - 10), x + 6, listTop + 2, theme.gold(), false);
         listTop += 13;
      }

      List<PaletteItem> items = this.currentCommandItems();
      int listH = y + h - listTop - ("redstone".equals(this.paletteTab) ? 16 : 4);
      int itemH = 31;
      int totalH = items.size() * itemH;
      this.paletteScroll = Math.max(0, Math.min(this.paletteScroll, Math.max(0, totalH - listH)));
      boolean hasScroll = totalH > listH;
      int rightPad = hasScroll ? 10 : 4;
      int blockX = x + 5;
      int blockW = w - 5 - rightPad;

      g.enableScissor(x + 2, listTop, x + w - rightPad, listTop + listH);
      for (int i = 0; i < items.size(); i++) {
         PaletteItem item = items.get(i);
         int iy = listTop + i * itemH - this.paletteScroll;
         if (iy + itemH < listTop || iy > listTop + listH) continue;
         boolean hov = allowHover && my >= listTop && my < listTop + listH && mx < x + w - rightPad && UiHelper.hit((double)mx, (double)my, blockX, iy, blockW, itemH - 4);
         int bCol = item.badgeColorKind() == 1 ? theme.gold() : (item.badgeColorKind() == 2 ? theme.danger() : (item.badgeColorKind() == 3 ? theme.muted() : theme.accent()));
         UiHelper.drawBlockCard(g, blockX, iy, blockW, itemH - 4, bCol, false, hov, theme);
         g.drawString(this.font, UiHelper.truncate(this.font, item.title(), blockW - 12), blockX + 8, iy + 4, theme.text(), false);
         g.drawString(this.font, UiHelper.truncate(this.font, item.subtitle(), blockW - 12), blockX + 8, iy + 15, theme.muted(), false);
         if (hov) {
            this.pendingTooltip = UiHelper.buildCommandTooltip(item.title(), "拖拽到画布插入 / 双击追加", item.subtitle());
         }
      }
      g.disableScissor();
      this.paletteScrollbar.render(g, x + w - 2, listTop, listH, this.paletteScroll, listH, totalH, mx, my, !this.ctxOpen && !this.dragging, theme);

      if ("redstone".equals(this.paletteTab)) {
         g.drawString(this.font, UiHelper.truncate(this.font, "⚠ 音符盒不可判定", w - 10), x + 6, y + h - 13, theme.danger(), false);
      }
   }

   private void drawFlowCanvasColumn(GuiGraphics g, int x, int y, int w, int h, int mx, int my, boolean allowHover, ThemeManager.Theme theme) {
      boolean dragIn = this.dragging && "palette_cmd".equals(this.dragKind) && UiHelper.hit(this.dragCurX, this.dragCurY, x, y, w, h);
      UiHelper.drawPanel(g, x, y, w, h, theme.bg(), dragIn ? theme.accent() : theme.border());

      List<WorkflowStep> steps = this.activeSteps();
      WorkflowRuntimeStatus st = ClientStateCache.getWorkflowStatus(this.working.id);
      int runningIdx = (st != null && st.isActive() && this.activePhase.equalsIgnoreCase(st.activePhase)) ? st.currentStepIndex : -1;

      int cardW = this.canvasBlockWidth(w);
      int cardX = this.canvasBlockX(x, w);
      int listTop = y + 8;
      int listH = h - 14;

      if (steps.isEmpty()) {
         int boxW = Math.min(184, w - 18);
         int boxH = 54;
         int bx = x + (w - boxW) / 2;
         int by = y + (h - boxH) / 2;
         UiHelper.drawPanel(g, bx, by, boxW, boxH, theme.panel(), dragIn ? theme.accent() : theme.border());
         UiHelper.drawCenteredText(g, this.font, dragIn ? "松开添加第 01 步" : "当前流程为空", bx, by + 9, boxW, 12, dragIn ? theme.accent() : theme.text());
         UiHelper.drawCenteredText(g, this.font, "从左侧拖入积木或双击追加", bx, by + 23, boxW, 12, theme.muted());
         UiHelper.drawCenteredText(g, this.font, "右键画布可快速插入", bx, by + 36, boxW, 12, theme.muted());
         this.canvasScrollbar.render(g, x + w - 2, y + 4, h - 8, 0, listH, listH, mx, my, false, theme);
         return;
      }

      int totalH = steps.size() * STEP_STRIDE - STEP_GAP_H + 14;
      this.canvasScroll = Math.max(0, Math.min(this.canvasScroll, Math.max(0, totalH - listH)));

      g.enableScissor(x + 2, y + 2, x + w - 10, y + h - 2);
      for (int i = 0; i < steps.size(); i++) {
         WorkflowStep step = steps.get(i);
         int cy = listTop + i * STEP_STRIDE - this.canvasScroll;
         if (cy + STEP_STRIDE < y || cy > y + h) continue;

         // Centered vertical connector arrow between sleek rounded blocks
         if (i > 0) {
            int midX = cardX + cardW / 2;
            int lineTop = cy - STEP_GAP_H;
            g.fill(midX, lineTop, midX + 1, cy - 3, theme.border());
            g.fill(midX - 2, cy - 4, midX + 3, cy - 3, theme.accent());
            g.fill(midX - 1, cy - 3, midX + 2, cy - 2, theme.accent());
            g.fill(midX, cy - 2, midX + 1, cy - 1, theme.accent());
         }

         boolean isRunning = i == runningIdx;
         boolean isDragged = this.dragging && "canvas_step".equals(this.dragKind) && this.dragCanvasIndex == i;
         boolean hov = allowHover && my >= y + 2 && my < y + h - 2 && mx < x + w - 10 && UiHelper.hit((double)mx, (double)my, cardX, cy, cardW, STEP_CARD_H);

         int typeCol = this.stepAccentColor(step, theme);
         UiHelper.drawBlockCard(g, cardX, cy, cardW, STEP_CARD_H, typeCol, isRunning || isDragged, hov, theme);

         // Crisp sharp step number badge
         String numStr = String.format("%02d", i + 1);
         g.fill(cardX + 8, cy + 5, cardX + 24, cy + 18, UiHelper.blend(theme.bg(), typeCol, 0.28F));
         UiHelper.drawOutline(g, cardX + 8, cy + 5, 16, 13, typeCol);
         UiHelper.drawCenteredText(g, this.font, numStr, cardX + 8, cy + 5, 16, 13, typeCol);

         int rightEdge = cardX + cardW - 7;
         if (step.targetFakeId != null && !step.targetFakeId.isBlank()) {
            UiHelper.drawPlayerHead(g, this.resolveFakeUuid(step.targetFakeId), step.targetFakeId, rightEdge - 12, cy + 6, 12);
            rightEdge -= 16;
         }

         String fakeDisp = this.resolveFakeDisplay(step.targetFakeId);
         String stepTitle = step.getAutoTitle(fakeDisp);
         g.drawString(this.font, UiHelper.truncate(this.font, stepTitle, Math.max(30, rightEdge - (cardX + 28))), cardX + 28, cy + 8, theme.text(), false);

         String subText;
         int subCol = theme.muted();
         if (step.isRedstoneStep()) {
            RedstoneProbeInfo probe = ClientStateCache.getRedstoneProbe(this.working.id, step.id);
            if (probe != null) {
               subText = probe.summary;
               subCol = probe.isNoteBlock() ? theme.danger() : (probe.isOn() ? theme.accent() : theme.gold());
            } else {
               subText = step.buildPreviewCommand("@s");
               subCol = theme.gold();
            }
         } else {
            String preview = step.buildPreviewCommand("@s");
            subText = (step.note != null && !step.note.isBlank()) ? step.note : preview;
         }
         int editTagW = hov ? 28 : 0;
         g.drawString(this.font, UiHelper.truncate(this.font, subText, cardW - 18 - editTagW), cardX + 9, cy + 23, subCol, false);

         if (hov) {
            g.drawString(this.font, "编辑", cardX + cardW - 26, cy + 23, theme.accent(), false);
            List<Component> tip = new ArrayList<>();
            tip.add(Component.literal(String.format("#%02d [%s] %s", i + 1, step.getTypeDisplayName(), stepTitle)).withStyle(ChatFormatting.WHITE, ChatFormatting.BOLD));
            if (step.targetFakeId != null && !step.targetFakeId.isBlank()) {
               tip.add(Component.literal("目标假人: " + fakeDisp + " (" + step.targetFakeId + ")").withStyle(ChatFormatting.AQUA));
            }
            String previewCmd = step.buildPreviewCommand("@s");
            if (previewCmd != null && !previewCmd.isBlank()) {
               tip.add(Component.literal("指令/条件: " + previewCmd).withStyle(ChatFormatting.GRAY));
            }
            if (step.note != null && !step.note.isBlank()) {
               tip.add(Component.literal("备注: " + step.note).withStyle(ChatFormatting.WHITE));
            }
            tip.add(Component.literal("左键打开属性弹窗 · 拖出画布删除 · 右键更多").withStyle(ChatFormatting.DARK_GRAY));
            this.pendingTooltip = tip;
         }
      }

      if (this.dragging && UiHelper.hit(this.dragCurX, this.dragCurY, x, y, w, h)) {
         int insIdx = this.computeCanvasInsertIndex(this.dragCurY, listTop, steps.size());
         int lineY = listTop + insIdx * STEP_STRIDE - this.canvasScroll - STEP_GAP_H / 2;
         if (lineY >= y + 2 && lineY <= y + h - 2) {
            g.fill(cardX, lineY, cardX + cardW, lineY + 2, theme.accent());
            g.fill(cardX - 3, lineY - 2, cardX + 1, lineY + 4, theme.accent());
            g.fill(cardX + cardW - 1, lineY - 2, cardX + cardW + 3, lineY + 4, theme.accent());
         }
      }

      g.disableScissor();
      this.canvasScrollbar.render(g, x + w - 2, y + 4, h - 8, this.canvasScroll, listH, totalH, mx, my, !this.ctxOpen && !this.dragging, theme);
   }

   private int stepAccentColor(WorkflowStep s, ThemeManager.Theme theme) {
      if (s == null || s.type == null) {
         return theme.accent();
      }
      return switch (s.type) {
         case "summon", "action" -> theme.accent();
         case "recall" -> theme.danger();
         case "redstone_check", "work", "custom" -> theme.gold();
         default -> theme.muted();
      };
   }

   // ==================== OVERLAYS ====================

   @Override
   protected void renderUnscaledOverlay(GuiGraphics g, int screenMouseX, int screenMouseY, float delta) {
      ThemeManager.Theme theme = ThemeManager.current();
      int vmx = (int)Math.round(this.toVirtualX((double)screenMouseX));
      int vmy = (int)Math.round(this.toVirtualY((double)screenMouseY));

      if (this.listDragging && this.listDragIndex >= 0) {
         List<FakeWorkflow> wfs = this.currentOverviewWorkflows();
         if (this.listDragIndex < wfs.size()) {
            g.nextStratum();
            g.pose().pushMatrix();
            g.pose().translate((float)this.offsetX, (float)this.offsetY);
            if (this.uiScale != 1.0F) g.pose().scale(this.uiScale, this.uiScale);
            int gw = 148;
            int gh = 22;
            int gx = (int)this.listDragCurX - gw / 2;
            int gy = (int)this.listDragCurY - gh / 2;
            UiHelper.drawBlockCard(g, gx, gy, gw, gh, theme.accent(), true, false, theme);
            g.drawString(this.font, "⋮⋮ " + UiHelper.truncate(this.font, wfs.get(this.listDragIndex).name, gw - 22), gx + 8, gy + 7, theme.text(), false);
            g.pose().popMatrix();
         }
         return;
      }

      if (this.dragging && this.dragKind != null) {
         boolean delMode = this.isDraggingOutsideCanvas();
         g.nextStratum();
         g.pose().pushMatrix();
         g.pose().translate((float)this.offsetX, (float)this.offsetY);
         if (this.uiScale != 1.0F) g.pose().scale(this.uiScale, this.uiScale);
         int gw = 140;
         int gh = 22;
         int gx = (int)this.dragCurX - gw / 2;
         int gy = (int)this.dragCurY - gh / 2;
         UiHelper.drawBlockCard(g, gx, gy, gw, gh, delMode ? theme.danger() : theme.accent(), true, false, theme);
         String lbl = delMode ? ("🗑 松开删除") : this.dragLabel;
         g.drawString(this.font, UiHelper.truncate(this.font, lbl, gw - 14), gx + 8, gy + 7, delMode ? theme.danger() : theme.text(), false);
         g.pose().popMatrix();
         return;
      }

      if (this.ctxOpen && this.editorMode && this.working != null) {
         g.nextStratum();
         g.pose().pushMatrix();
         g.pose().translate((float)this.offsetX, (float)this.offsetY);
         if (this.uiScale != 1.0F) g.pose().scale(this.uiScale, this.uiScale);
         this.drawCanvasContextMenu(g, vmx, vmy, theme);
         g.pose().popMatrix();
         return;
      }

      if (this.pendingTooltip != null) {
         g.setComponentTooltipForNextFrame(this.font, this.pendingTooltip, screenMouseX, screenMouseY);
      }
   }

   private List<RootMenuItem> buildCanvasContextRoots() {
      List<RootMenuItem> roots = new ArrayList<>();
      int insertAt = this.ctxStepIdx >= 0 ? this.ctxStepIdx + 1 : this.activeSteps().size();

      roots.add(new RootMenuItem("插入流程控制 ▸", List.of(
         new SubMenuItem("上线假人", false, () -> this.insertStepAt(insertAt, WorkflowStep.summon(this.inferLastFakeId(), true))),
         new SubMenuItem("下线假人", false, () -> this.insertStepAt(insertAt, WorkflowStep.recall(this.inferLastFakeId()))),
         new SubMenuItem("停止全部动作", false, () -> this.insertStepAt(insertAt, WorkflowStep.stop(this.inferLastFakeId()))),
         new SubMenuItem("等待 5 秒 (100刻)", false, () -> this.insertStepAt(insertAt, WorkflowStep.waitTicks(100, "等待 5 秒"))),
         new SubMenuItem("自定义指令", false, () -> this.insertStepAt(insertAt, WorkflowStep.custom(this.inferLastFakeId(), "自定义指令", "")))
      ), null));

      roots.add(new RootMenuItem("插入红石判断 ▸", List.of(
         new SubMenuItem("若已打开 → 跳过下一步", false, () -> this.insertStepAt(insertAt, WorkflowStep.redstoneCheck(this.inferLastFakeId(), "on", "skip_next", "如果已打开 → 跳过下一步"))),
         new SubMenuItem("若已关闭 → 跳过下一步", false, () -> this.insertStepAt(insertAt, WorkflowStep.redstoneCheck(this.inferLastFakeId(), "off", "skip_next", "如果已关闭 → 跳过下一步"))),
         new SubMenuItem("若已打开 → 结束本流程", false, () -> this.insertStepAt(insertAt, WorkflowStep.redstoneCheck(this.inferLastFakeId(), "on", "stop_phase", "如果已打开 → 结束当前流程"))),
         new SubMenuItem("若已关闭 → 结束本流程", false, () -> this.insertStepAt(insertAt, WorkflowStep.redstoneCheck(this.inferLastFakeId(), "off", "stop_phase", "如果已关闭 → 结束当前流程")))
      ), null));

      roots.add(new RootMenuItem("插入假人动作 ▸", List.of(
         new SubMenuItem("右键使用 (单次)", false, () -> this.insertStepAt(insertAt, WorkflowStep.action(this.inferLastFakeId(), "use", "once", 20))),
         new SubMenuItem("右键使用 (持续)", false, () -> this.insertStepAt(insertAt, WorkflowStep.action(this.inferLastFakeId(), "use", "continuous", 20))),
         new SubMenuItem("左键攻击 (单次)", false, () -> this.insertStepAt(insertAt, WorkflowStep.action(this.inferLastFakeId(), "attack", "once", 20))),
         new SubMenuItem("潜行 / 跳跃", false, () -> this.insertStepAt(insertAt, WorkflowStep.action(this.inferLastFakeId(), "sneak", "once", 1)))
      ), null));

      if (this.ctxStepIdx >= 0 && this.ctxStepIdx < this.activeSteps().size()) {
         final int targetIdx = this.ctxStepIdx;
         roots.add(new RootMenuItem("编辑此步骤属性", null, () -> this.openStepEditorModal(targetIdx)));
         roots.add(new RootMenuItem("复制此步骤", null, () -> {
            WorkflowStep dup = this.activeSteps().get(targetIdx).duplicateWithNewId();
            this.insertStepAt(targetIdx + 1, dup);
         }));
         roots.add(new RootMenuItem("删除此步骤", null, () -> {
            this.activeSteps().remove(targetIdx);
            this.markDirty();
         }));
      }
      return roots;
   }

   private UiHelper.TwoLevelMenuLayout computeCanvasContextLayout(List<RootMenuItem> roots) {
      int rw = 108;
      int rowH = 19;
      int rh = 6 + roots.size() * rowH;
      int sw = 0;
      int sh = 0;
      int minX = this.viewportMinVirtualX();
      int minY = this.viewportMinVirtualY();
      int maxX = this.viewportMaxVirtualX();
      int maxY = this.viewportMaxVirtualY();
      int baseRy = Math.max(minY, Math.min(this.ctxY, Math.max(minY + rh, maxY) - rh));
      int hoveredRowY = baseRy;
      if (this.ctxHoveredRoot >= 0 && this.ctxHoveredRoot < roots.size()) {
         List<SubMenuItem> subs = roots.get(this.ctxHoveredRoot).children();
         if (subs != null && !subs.isEmpty()) {
            sw = 120;
            sh = 6 + subs.size() * rowH;
            hoveredRowY = baseRy + this.ctxHoveredRoot * rowH;
         }
      }
      return UiHelper.computeTwoLevelMenuLayout(this.ctxX, this.ctxY, rw, rh, sw, sh, hoveredRowY, minX, minY, maxX, maxY);
   }

   @Override
   protected boolean hasBlockingAboveJeiOverlay() {
      return this.ctxOpen && this.editorMode && this.working != null;
   }

   @Override
   protected boolean hasActiveAboveJeiDrag() {
      return this.dragKind != null || this.listDragIndex >= 0;
   }

   @Override
   protected boolean isVirtualPointOverAboveJeiOverlay(double vmx, double vmy) {
      if (this.ctxOpen && this.editorMode && this.working != null) {
         return this.computeCanvasContextLayout(this.buildCanvasContextRoots()).hitAny(vmx, vmy);
      }
      return false;
   }

   private void drawCanvasContextMenu(GuiGraphics g, int mx, int my, ThemeManager.Theme theme) {
      List<RootMenuItem> roots = this.buildCanvasContextRoots();
      int rowH = 19;
      UiHelper.TwoLevelMenuLayout layout = this.computeCanvasContextLayout(roots);

      if (layout.hitPrimary((double)mx, (double)my)) {
         int idx = (my - (layout.ry() + 3)) / rowH;
         if (idx >= 0 && idx < roots.size() && idx != this.ctxHoveredRoot) {
            this.ctxHoveredRoot = idx;
            layout = this.computeCanvasContextLayout(roots);
         }
      }

      int rx = layout.rx();
      int ry = layout.ry();
      int rw = layout.rw();
      int rh = layout.rh();
      UiHelper.drawFloatingWindow(g, rx, ry, rw, rh, theme, theme.accent());
      for (int i = 0; i < roots.size(); i++) {
         RootMenuItem item = roots.get(i);
         int iy = ry + 3 + i * rowH;
         boolean hov = i == this.ctxHoveredRoot && (layout.hitPrimary((double)mx, (double)my) || (item.children() != null && !item.children().isEmpty()));
         boolean isDanger = item.label().contains("删除");
         g.fill(rx + 3, iy, rx + rw - 3, iy + rowH - 1, hov ? theme.panelAlt() : theme.bg());
         g.drawString(this.font, UiHelper.truncate(this.font, item.label(), rw - 10), rx + 6, iy + 5, isDanger && hov ? theme.danger() : (hov ? theme.accent() : theme.text()), false);
      }

      if (layout.hasSubmenu() && this.ctxHoveredRoot >= 0 && this.ctxHoveredRoot < roots.size()) {
         List<SubMenuItem> subs = roots.get(this.ctxHoveredRoot).children();
         if (subs != null && !subs.isEmpty()) {
            int sx = layout.sx();
            int sy = layout.sy();
            int sw = layout.sw();
            int sh = layout.sh();
            UiHelper.drawFloatingWindow(g, sx, sy, sw, sh, theme, theme.gold());
            for (int j = 0; j < subs.size(); j++) {
               SubMenuItem sub = subs.get(j);
               int jy = sy + 3 + j * rowH;
               boolean shHov = UiHelper.hit((double)mx, (double)my, sx + 3, jy, sw - 6, rowH - 1);
               g.fill(sx + 3, jy, sx + sw - 3, jy + rowH - 1, shHov ? theme.panelAlt() : theme.bg());
               g.drawString(this.font, UiHelper.truncate(this.font, sub.label(), sw - 10), sx + 6, jy + 5, sub.danger() ? theme.danger() : (shHov ? theme.gold() : theme.text()), false);
            }
         }
      }
   }

   // ==================== INPUT HANDLING ====================

   private void insertStepAt(int index, WorkflowStep step) {
      if (this.working == null || step == null) {
         return;
      }
      List<WorkflowStep> steps = this.activeSteps();
      int clamped = Math.max(0, Math.min(index, steps.size()));
      steps.add(clamped, step);
      this.markDirty();
   }

   private void openStepEditorModal(int stepIndex) {
      List<WorkflowStep> steps = this.activeSteps();
      if (stepIndex < 0 || stepIndex >= steps.size() || this.minecraft == null) {
         return;
      }
      WorkflowStep target = steps.get(stepIndex);
      this.openChildModal(new WorkflowStepModalScreen(
         this,
         this.working,
         target,
         stepIndex + 1,
         updated -> {
            if (stepIndex < this.activeSteps().size()) {
               this.activeSteps().set(stepIndex, updated);
               this.markDirty();
            }
         },
         () -> {
            if (stepIndex < this.activeSteps().size()) {
               this.activeSteps().remove(stepIndex);
               this.markDirty();
            }
         }
      ));
   }

   private int computeListInsertIndex(double curY, int innerTop, int size) {
      int rel = (int)Math.round((curY - innerTop + this.listScroll) / (double)LIST_STRIDE);
      return Math.max(0, Math.min(size, rel));
   }

   private int computeCanvasInsertIndex(double curY, int listTop, int size) {
      int rel = (int)Math.round((curY - listTop + this.canvasScroll) / (double)STEP_STRIDE);
      return Math.max(0, Math.min(size, rel));
   }

   private int hitStepCardForClick(double mx, double my, int cardX, int cardW, int listTop, int size) {
      for (int i = 0; i < size; i++) {
         int cy = listTop + i * STEP_STRIDE - this.canvasScroll;
         if (UiHelper.hit(mx, my, cardX, cy, cardW, STEP_CARD_H)) {
            return i;
         }
      }
      return -1;
   }

   private int hitStepCardInner(double mx, double my, int cardX, int cardW, int listTop, int size) {
      for (int i = 0; i < size; i++) {
         int cy = listTop + i * STEP_STRIDE - this.canvasScroll;
         if (UiHelper.hit(mx, my, cardX, cy + 6, cardW, STEP_CARD_H - 12)) {
            return i;
         }
      }
      return -1;
   }

   @Override
   public boolean keyPressed(KeyEvent event) {
      if (event.key() == InputConstants.KEY_ESCAPE) {
         this.onClose();
         return true;
      }
      return super.keyPressed(event);
   }

   @Override
   protected boolean onScaledMouseScrolled(double mx, double my, double sx, double sy) {
      int delta = (int)Math.signum(sy) * 28;
      if (!this.editorMode) {
         this.listScroll = Math.max(0, this.listScroll - delta);
         return true;
      }
      if (mx < this.canvasColX()) {
         this.paletteScroll = Math.max(0, this.paletteScroll - delta);
      } else {
         this.canvasScroll = Math.max(0, this.canvasScroll - delta);
      }
      return true;
   }

   @Override
   protected boolean onScaledMouseDragged(MouseButtonEvent event, double dx, double dy) {
      if (!this.editorMode) {
         int sb = this.listScrollbar.mouseDragged(event.y());
         if (sb >= 0) {
            this.listScroll = sb;
            return true;
         }
         if (this.listDragIndex >= 0) {
            this.listDragCurX = event.x();
            this.listDragCurY = event.y();
            if (!this.listDragging && Math.hypot(this.listDragCurX - this.listDragStartX, this.listDragCurY - this.listDragStartY) >= 5.0) {
               this.listDragging = true;
            }
            return true;
         }
         return false;
      }

      int psb = this.paletteScrollbar.mouseDragged(event.y());
      if (psb >= 0) {
         this.paletteScroll = psb;
         return true;
      }
      int csb = this.canvasScrollbar.mouseDragged(event.y());
      if (csb >= 0) {
         this.canvasScroll = csb;
         return true;
      }

      if (this.dragKind != null) {
         this.dragCurX = event.x();
         this.dragCurY = event.y();
         if (!this.dragging && Math.hypot(this.dragCurX - this.dragStartX, this.dragCurY - this.dragStartY) >= 5.0) {
            this.dragging = true;
         }
         return true;
      }
      return false;
   }

   @Override
   protected boolean onScaledMouseReleased(MouseButtonEvent event) {
      if (this.listScrollbar.mouseReleased() | this.paletteScrollbar.mouseReleased() | this.canvasScrollbar.mouseReleased()) {
         return true;
      }
      if (!this.editorMode) {
         if (this.listDragIndex >= 0) {
            boolean wasDrag = this.listDragging;
            int fromIdx = this.listDragIndex;
            double curY = this.listDragCurY;
            this.clearListDrag();
            if (wasDrag) {
               List<FakeWorkflow> wfs = this.currentOverviewWorkflows();
               int innerTop = 47 + 5;
               int toIdx = this.computeListInsertIndex(curY, innerTop, wfs.size());
               if (fromIdx >= 0 && fromIdx < wfs.size() && toIdx != fromIdx && toIdx != fromIdx + 1) {
                  List<String> order = new ArrayList<>();
                  for (FakeWorkflow w : wfs) {
                     order.add(w.id);
                  }
                  String moved = order.remove(fromIdx);
                  int adj = toIdx > fromIdx ? toIdx - 1 : toIdx;
                  order.add(Math.max(0, Math.min(adj, order.size())), moved);
                  if ("server".equals(this.overviewScope)) {
                     ClientStateCache.reorderServerWorkflows(order);
                  } else {
                     ClientStateCache.reorderLocalWorkflows(order);
                  }
               }
            }
            return wasDrag;
         }
         return false;
      }

      if (this.dragKind != null) {
         boolean wasDragging = this.dragging;
         String kind = this.dragKind;
         WorkflowStep tpl = this.dragTemplateStep;
         int fromIdx = this.dragCanvasIndex;
         double curX = this.dragCurX;
         double curY = this.dragCurY;
         this.clearDrag();

         int bodyY = this.editorBodyY();
         int bodyH = this.canvasH - bodyY - 23;
         int cX = this.canvasColX();
         int cW = this.canvasColW();
         int cardW = this.canvasBlockWidth(cW);
         int cardX = this.canvasBlockX(cX, cW);
         int listTop = bodyY + 8;

         if (!wasDragging) {
            if ("canvas_step".equals(kind) && fromIdx >= 0) {
               this.openStepEditorModal(fromIdx);
               return true;
            }
            return false;
         }

         List<WorkflowStep> steps = this.activeSteps();
         boolean insideCanvas = UiHelper.hit(curX, curY, cX, bodyY, cW, bodyH);

         if ("canvas_step".equals(kind)) {
            if (!insideCanvas) {
               if (fromIdx >= 0 && fromIdx < steps.size()) {
                  steps.remove(fromIdx);
                  this.markDirty();
                  ClientStateCache.setBanner("已拖出删除步骤 #" + (fromIdx + 1), false);
               }
            } else if (fromIdx >= 0 && fromIdx < steps.size()) {
               int toIdx = this.computeCanvasInsertIndex(curY, listTop, steps.size());
               if (toIdx != fromIdx && toIdx != fromIdx + 1) {
                  WorkflowStep moved = steps.remove(fromIdx);
                  int adj = toIdx > fromIdx ? toIdx - 1 : toIdx;
                  steps.add(Math.max(0, Math.min(adj, steps.size())), moved);
                  this.markDirty();
               }
            }
            return true;
         }

         if (insideCanvas) {
            if ("palette_cmd".equals(kind) && tpl != null) {
               int ins = this.computeCanvasInsertIndex(curY, listTop, steps.size());
               this.insertStepAt(ins, tpl.duplicateWithNewId());
            }
         }
         return true;
      }
      return false;
   }

   @Override
   protected boolean onScaledMouseClicked(MouseButtonEvent event, boolean doubled) {
      double mx = event.x();
      double my = event.y();
      boolean isLeft = UiHelper.isLeftMouse(event);
      boolean isRight = UiHelper.isRightMouse(event);

      if (!this.editorMode || this.working == null) {
         return isLeft && this.handleOverviewClick(mx, my);
      }
      return this.handleEditorClick(mx, my, isLeft, isRight);
   }

   private boolean handleOverviewClick(double mx, double my) {
      int sb = this.listScrollbar.mouseClicked(mx, my);
      if (sb >= 0) {
         this.listScroll = sb;
         return true;
      }

      ClientConfig cfg = ClientConfig.get();
      boolean canOperate = ClientStateCache.canOperateFakePlayers();
      boolean serverOk = ClientStateCache.isServerComponentPresent();
      boolean serverScope = "server".equals(this.overviewScope);
      List<FakeWorkflow> workflows = this.currentOverviewWorkflows();

      int curX = this.canvasW - 8;
      int backX = curX - 32;
      if (UiHelper.hit(mx, my, backX, 4, 32, 16)) {
         this.onClose();
         return true;
      }
      curX = backX - 3;

      if (cfg.moduleCarpetCommands) {
         int cmdX = curX - 32;
         if (UiHelper.hit(mx, my, cmdX, 4, 32, 16)) {
            if (this.minecraft != null) {
               this.minecraft.setScreen(new CarpetCommandsScreen(this));
            }
            return true;
         }
         curX = cmdX - 3;
      }

      int guideX = curX - 30;
      if (UiHelper.hit(mx, my, guideX, 4, 30, 16)) {
         if (this.minecraft != null) {
            this.minecraft.setScreen(new WorkflowGuideModalScreen(this, () -> this.minecraft.setScreen(this)));
         }
         return true;
      }
      curX = guideX - 3;

      int newX = curX - 44;
      if ((!serverScope || serverOk) && UiHelper.hit(mx, my, newX, 4, 44, 16)) {
         this.openCreateWorkflowModal();
         return true;
      }

      // Source scope tabs: 本地工作流 | 服务端工作流
      int tabY = 28;
      int tabW = 86;
      if (UiHelper.hit(mx, my, 8, tabY, tabW, 16)) {
         this.overviewScope = "local";
         this.listScroll = 0;
         return true;
      }
      if (serverOk && UiHelper.hit(mx, my, 97, tabY, tabW + 8, 16)) {
         this.overviewScope = "server";
         this.listScroll = 0;
         return true;
      }
      int autoCloseW = 56;
      int autoCloseX = this.canvasW - 8 - autoCloseW;
      if (UiHelper.hit(mx, my, autoCloseX, tabY, autoCloseW, 16)) {
         cfg.autoCloseOnWorkflowRun = !cfg.autoCloseOnWorkflowRun;
         ClientConfig.save();
         ClientStateCache.setBanner(cfg.autoCloseOnWorkflowRun ? "已开启：开关机或定时执行时自动关闭界面" : "已关闭：执行工作流时保持界面打开", false);
         return true;
      }

      int listX = 8;
      int listY = 47;
      int listW = this.canvasW - 16;
      int listH = this.canvasH - listY - 23;

      if (workflows.isEmpty()) {
         int midX = listX + listW / 2;
         int midY = listY + listH / 2 - 20;
         if ((!serverScope || serverOk) && UiHelper.hit(mx, my, midX - 48, midY + 30, 96, 18)) {
            this.openCreateWorkflowModal();
            return true;
         }
         return false;
      }

      int innerTop = listY + 5;
      int innerH = listH - 10;
      boolean hasScroll = workflows.size() * LIST_STRIDE > innerH;
      int rightPad = hasScroll ? 11 : 6;
      if (my < listY + 2 || my >= listY + listH - 2 || mx >= listX + listW - rightPad) {
         return false;
      }

      for (int i = 0; i < workflows.size(); i++) {
         FakeWorkflow wf = workflows.get(i);
         int cy = innerTop + i * LIST_STRIDE - this.listScroll;
         int cx = listX + 6;
         int cw = listW - 6 - rightPad;
         if (!UiHelper.hit(mx, my, cx, cy, cw, LIST_CARD_H)) {
            continue;
         }

         WorkflowRuntimeStatus st = ClientStateCache.getWorkflowStatus(wf.id);
         boolean active = st != null && st.isActive();

         int reqCount = wf.getRequiredFakeIdsResolved().size();
         String metaRight = active
            ? ("● " + UiHelper.truncate(this.font, st.statusText, 76))
            : ((wf.isScheduleReady() ? "⏱ " : "") + reqCount + "假人 · " + wf.startupSteps.size() + "/" + wf.shutdownSteps.size() + "步");
         int metaW = this.font.width(metaRight);
         int metaX = cx + cw - metaW - 7;
         int nameX = cx + 19;
         int nameMaxW = Math.max(40, metaX - nameX - 22);
         String titleStr = UiHelper.truncate(this.font, wf.name, nameMaxW);
         int renX = nameX + this.font.width(titleStr) + 4;
         if (UiHelper.hit(mx, my, renX, cy + 3, 14, 14)) {
            if (this.minecraft != null) {
               this.minecraft.setScreen(new WorkflowRenameModalScreen(this, wf, false, updated -> {
                  if (serverScope) {
                     ClientStateCache.saveServerWorkflow(updated);
                  } else {
                     ClientStateCache.saveLocalWorkflow(updated);
                  }
                  this.minecraft.setScreen(this);
               }));
            }
            return true;
         }

         int btnY = cy + 23;
         int sw1W = Math.max(32, Math.min(48, this.font.width(wf.getStartupButtonLabel()) + 8));
         int sw2W = Math.max(32, Math.min(48, this.font.width(wf.getShutdownButtonLabel()) + 8));
         int swStartX = cx + 8;

         if (active) {
            if (UiHelper.hit(mx, my, swStartX, btnY, sw1W + 3 + sw2W, 16)) {
               ClientStateCache.abortWorkflow(wf.id);
               return true;
            }
         } else {
            if (canOperate && serverOk && UiHelper.hit(mx, my, swStartX, btnY, sw1W, 16)) {
               if (ClientStateCache.runWorkflowPhase(wf, "startup", false, serverScope)) {
                  this.closeIfAutoCloseOnRun();
               }
               return true;
            }
            if (canOperate && serverOk && UiHelper.hit(mx, my, swStartX + sw1W + 3, btnY, sw2W, 16)) {
               if (ClientStateCache.runWorkflowPhase(wf, "shutdown", false, serverScope)) {
                  this.closeIfAutoCloseOnRun();
               }
               return true;
            }
         }

         int bx = cx + cw - 6;
         int delX = bx - 18;
         if (UiHelper.hit(mx, my, delX, btnY, 18, 16)) {
            if (serverScope) {
               ClientStateCache.deleteServerWorkflow(wf.id);
            } else {
               ClientStateCache.deleteLocalWorkflow(wf.id);
            }
            return true;
         }
         bx = delX - 3;

         int editX = bx - 26;
         if (UiHelper.hit(mx, my, editX, btnY, 26, 16)) {
            this.openEditorFor(wf, this.overviewScope);
            return true;
         }
         bx = editX - 3;

         int syncW = serverScope ? 34 : 28;
         int syncX = bx - syncW;
         if (UiHelper.hit(mx, my, syncX, btnY, syncW, 16)) {
            if (serverScope) {
               ClientStateCache.downloadWorkflowToLocal(wf);
            } else if (serverOk) {
               ClientStateCache.uploadWorkflowToServer(wf);
            }
            return true;
         }
         bx = syncX - 3;

         int runSchX = bx - 40;
         if (UiHelper.hit(mx, my, runSchX, btnY, 40, 16)) {
            if (wf.isScheduleReady() && canOperate && serverOk && !active) {
               if (ClientStateCache.runWorkflowPhase(wf, "startup", true, serverScope)) {
                  this.closeIfAutoCloseOnRun();
               }
            }
            return true;
         }
         bx = runSchX - 3;

         int setSchX = bx - 26;
         if (UiHelper.hit(mx, my, setSchX, btnY, 26, 16)) {
            if (this.minecraft != null) {
               this.minecraft.setScreen(new WorkflowScheduleModalScreen(this, wf, updated -> {
                  if (serverScope) {
                     ClientStateCache.saveServerWorkflow(updated);
                  } else {
                     ClientStateCache.saveLocalWorkflow(updated);
                  }
               }));
            }
            return true;
         }

         this.listDragIndex = i;
         this.listDragStartX = mx;
         this.listDragStartY = my;
         this.listDragCurX = mx;
         this.listDragCurY = my;
         this.listDragging = false;
         return true;
      }
      return false;
   }

   private void openCreateWorkflowModal() {
      if (this.minecraft == null) {
         return;
      }
      String scope = this.overviewScope;
      FakeWorkflow blank = new FakeWorkflow();
      blank.name = "工作流 " + (this.currentOverviewWorkflows().size() + 1);
      this.minecraft.setScreen(new WorkflowRenameModalScreen(this, blank, true, created -> {
         if ("server".equals(scope) && ClientStateCache.isServerComponentPresent()) {
            ClientStateCache.saveServerWorkflow(created);
         } else {
            ClientStateCache.saveLocalWorkflow(created);
         }
         this.openEditorFor(created, scope);
         this.minecraft.setScreen(this);
      }));
   }

   private boolean handleEditorClick(double mx, double my, boolean isLeft, boolean isRight) {
      if (this.ctxOpen) {
         if (isLeft) {
            return this.handleCanvasContextClick(mx, my);
         }
         this.ctxOpen = false;
         return true;
      }

      FakeWorkflow wf = this.working;
      boolean canOperate = ClientStateCache.canOperateFakePlayers();
      boolean serverOk = ClientStateCache.isServerComponentPresent();

      if (isLeft) {
         int psb = this.paletteScrollbar.mouseClicked(mx, my);
         if (psb >= 0) {
            this.paletteScroll = psb;
            return true;
         }
         int csb = this.canvasScrollbar.mouseClicked(mx, my);
         if (csb >= 0) {
            this.canvasScroll = csb;
            return true;
         }

         int curX = this.canvasW - 8;
         int backX = curX - 32;
         if (UiHelper.hit(mx, my, backX, 4, 32, 16)) {
            this.returnToList();
            return true;
         }
         curX = backX - 3;

         int runX = curX - 38;
         if (canOperate && serverOk && UiHelper.hit(mx, my, runX, 4, 38, 16)) {
            this.saveWorking(true);
            if (ClientStateCache.runWorkflowPhase(this.working, this.activePhase, false, "server".equals(this.editingScope))) {
               this.closeIfAutoCloseOnRun();
            }
            return true;
         }
         curX = runX - 3;

         int saveX = curX - 32;
         if (UiHelper.hit(mx, my, saveX, 4, 32, 16)) {
            this.saveWorking(false);
            return true;
         }
         curX = saveX - 3;

         if ("local".equals(this.editingScope)) {
            int upX = curX - 28;
            if (serverOk && UiHelper.hit(mx, my, upX, 4, 28, 16)) {
               this.saveWorking(true);
               ClientStateCache.uploadWorkflowToServer(this.working);
               return true;
            }
            curX = upX - 3;
         }

         int clrX = curX - 32;
         if (UiHelper.hit(mx, my, clrX, 4, 32, 16)) {
            wf.clearActionsOnSummon = !wf.clearActionsOnSummon;
            this.markDirty();
            return true;
         }

         String scopeTag = "server".equals(this.editingScope) ? "[服] " : "[本] ";
         String title = scopeTag + wf.name + (this.dirty ? " *" : "");
         int titleMaxW = Math.max(38, clrX - 46);
         String clippedTitle = UiHelper.truncate(this.font, title, titleMaxW);
         int renBtnX = 25 + this.font.width(clippedTitle) + 3;
         if (UiHelper.hit(mx, my, renBtnX, 4, 14, 16) && this.minecraft != null) {
            this.openChildModal(new WorkflowRenameModalScreen(this, wf, false, updated -> {
               this.working.name = updated.name;
               this.working.startupButtonLabel = updated.startupButtonLabel;
               this.working.shutdownButtonLabel = updated.shutdownButtonLabel;
               this.working.note = updated.note;
               this.markDirty();
               this.minecraft.setScreen(this);
            }));
            return true;
         }

         int barY = 28;
         if (UiHelper.hit(mx, my, 8, barY, 74, 16)) {
            this.activePhase = "startup";
            this.canvasScroll = 0;
            return true;
         }
         if (UiHelper.hit(mx, my, 85, barY, 74, 16)) {
            this.activePhase = "shutdown";
            this.canvasScroll = 0;
            return true;
         }
         int clrPhaseX = this.canvasW - 46;
         if (!this.activeSteps().isEmpty() && UiHelper.hit(mx, my, clrPhaseX, barY, 38, 16)) {
            this.activeSteps().clear();
            this.markDirty();
            return true;
         }
         int autoSaveX = clrPhaseX - 3 - 46;
         if (UiHelper.hit(mx, my, autoSaveX, barY, 46, 16)) {
            ClientConfig cfg = ClientConfig.get();
            cfg.workflowAutoSave = !cfg.workflowAutoSave;
            ClientConfig.save();
            ClientStateCache.setBanner(cfg.workflowAutoSave ? "已开启编辑页自动保存（返回 / E / Esc 自动保存）" : "已关闭编辑页自动保存（需手动点击保存）", false);
            return true;
         }

         // Standalone Required Fakes Bar (y = 47, h = 18)
         int reqY = 47;
         int reqW = this.canvasW - 16;
         int rightBtnX = 8 + reqW - 3;
         int pickX = rightBtnX - 42;
         if (UiHelper.hit(mx, my, pickX, reqY + 2, 42, 14)) {
            this.openRequiredFakesModal();
            return true;
         }
         rightBtnX = pickX - 3;
         List<OnlineFakePlayerInfo> onlineReq = this.collectOnlineRequiredFakes();
         if (!onlineReq.isEmpty()) {
            int hlX = rightBtnX - 28;
            if (serverOk && UiHelper.hit(mx, my, hlX, reqY + 2, 28, 14)) {
               List<String> ids = new ArrayList<>();
               for (OnlineFakePlayerInfo o : onlineReq) ids.add(o.id);
               ClientStateCache.highlightFakePlayers(ids, false);
               return true;
            }
         }
         if (UiHelper.hit(mx, my, 8, reqY, reqW, 18)) {
            this.openRequiredFakesModal();
            return true;
         }

         int bodyY = this.editorBodyY();
         int bodyH = this.canvasH - bodyY - 23;
         int lW = this.leftColW();
         int cX = this.canvasColX();
         int cW = this.canvasColW();

         if (UiHelper.hit(mx, my, 8, bodyY, lW, bodyH)) {
            return this.handlePaletteClick(mx, my, 8, bodyY, lW, bodyH);
         }

         if (UiHelper.hit(mx, my, cX, bodyY, cW - 8, bodyH)) {
            int cardW = this.canvasBlockWidth(cW);
            int cardX = this.canvasBlockX(cX, cW);
            int listTop = bodyY + 8;
            int hitIdx = this.hitStepCardForClick(mx, my, cardX, cardW, listTop, this.activeSteps().size());
            if (hitIdx >= 0) {
               WorkflowStep st = this.activeSteps().get(hitIdx);
               this.dragKind = "canvas_step";
               this.dragCanvasIndex = hitIdx;
               this.dragLabel = st.getAutoTitle(this.resolveFakeDisplay(st.targetFakeId));
               this.dragStartX = mx;
               this.dragStartY = my;
               this.dragCurX = mx;
               this.dragCurY = my;
               this.dragging = false;
               return true;
            }
         }
      } else if (isRight) {
         int bodyY = this.editorBodyY();
         int bodyH = this.canvasH - bodyY - 23;
         int cX = this.canvasColX();
         int cW = this.canvasColW();
         if (UiHelper.hit(mx, my, cX, bodyY, cW, bodyH)) {
            int cardW = this.canvasBlockWidth(cW);
            int cardX = this.canvasBlockX(cX, cW);
            int listTop = bodyY + 8;
            this.ctxStepIdx = this.hitStepCardForClick(mx, my, cardX, cardW, listTop, this.activeSteps().size());
            this.ctxX = (int)mx;
            this.ctxY = (int)my;
            this.ctxHoveredRoot = -1;
            this.ctxOpen = true;
            return true;
         }
      }
      return false;
   }

   private boolean handlePaletteClick(double mx, double my, int x, int y, int w, int h) {
      int tW = (w - 10) / 2;
      String[] tabKeys = new String[]{"commands", "redstone"};
      for (int i = 0; i < 2; i++) {
         int tx = x + 4 + i * (tW + 2);
         int curW = i == 1 ? (w - 8 - tW - 2) : tW;
         if (UiHelper.hit(mx, my, tx, y + 4, curW, 16)) {
            this.paletteTab = tabKeys[i];
            this.paletteScroll = 0;
            return true;
         }
      }

      int listTop = y + 23;
      if ("commands".equals(this.paletteTab)) {
         int subW = (w - 12) / 3;
         String[] sKeys = new String[]{"flow", "basic", "work"};
         for (int i = 0; i < 3; i++) {
            int sx = x + 4 + i * (subW + 2);
            if (UiHelper.hit(mx, my, sx, listTop, subW, 14)) {
               this.cmdSubFilter = sKeys[i];
               this.paletteScroll = 0;
               return true;
            }
         }
         listTop += 17;
      } else {
         listTop += 13;
      }
      int listH = y + h - listTop - ("redstone".equals(this.paletteTab) ? 16 : 4);
      if (my < listTop || my >= listTop + listH) return false;
      List<PaletteItem> items = this.currentCommandItems();
      int itemH = 31;
      int idx = (int)((my - listTop + this.paletteScroll) / itemH);
      if (idx >= 0 && idx < items.size()) {
         PaletteItem item = items.get(idx);
         long now = System.currentTimeMillis();
         if (idx == this.lastPaletteClickIdx && now - this.lastPaletteClickMs < 350L) {
            this.insertStepAt(this.activeSteps().size(), item.factory().get());
            this.lastPaletteClickIdx = -1;
            return true;
         }
         this.lastPaletteClickIdx = idx;
         this.lastPaletteClickMs = now;
         this.dragKind = "palette_cmd";
         this.dragTemplateStep = item.factory().get();
         this.dragLabel = item.title();
         this.dragStartX = mx;
         this.dragStartY = my;
         this.dragCurX = mx;
         this.dragCurY = my;
         this.dragging = false;
         return true;
      }
      return false;
   }

   private boolean handleCanvasContextClick(double mx, double my) {
      List<RootMenuItem> roots = this.buildCanvasContextRoots();
      int rowH = 19;
      UiHelper.TwoLevelMenuLayout layout = this.computeCanvasContextLayout(roots);

      if (layout.hasSubmenu() && this.ctxHoveredRoot >= 0 && this.ctxHoveredRoot < roots.size()) {
         List<SubMenuItem> subs = roots.get(this.ctxHoveredRoot).children();
         if (subs != null && !subs.isEmpty() && layout.hitSubmenu(mx, my)) {
            int j = (int)((my - (layout.sy() + 3)) / rowH);
            this.ctxOpen = false;
            if (j >= 0 && j < subs.size() && subs.get(j).action() != null) {
               subs.get(j).action().run();
            }
            return true;
         }
      }

      if (layout.hitPrimary(mx, my)) {
         int i = (int)((my - (layout.ry() + 3)) / rowH);
         if (i >= 0 && i < roots.size()) {
            RootMenuItem item = roots.get(i);
            if (item.children() != null && !item.children().isEmpty()) {
               this.ctxHoveredRoot = i;
               return true;
            }
            this.ctxOpen = false;
            if (item.directAction() != null) {
               item.directAction().run();
            }
            return true;
         }
      }

      this.ctxOpen = false;
      return true;
   }

   @Override
   public void removed() {
      if (!this.openingChildModal && this.editorMode && this.dirty && this.working != null && ClientConfig.get().workflowAutoSave) {
         this.saveWorking(false, true);
      }
      super.removed();
   }

   /**
    * Both Esc AND E (inventory key via ResponsiveFpmScreen) invoke onClose():
    * inside Flow Editor, return to the Workflow Overview List instead of exiting to Main Hub!
    */
   @Override
   public void onClose() {
      if (this.ctxOpen) {
         this.ctxOpen = false;
         return;
      }
      if (this.editorMode) {
         this.returnToList();
         return;
      }
      if (this.minecraft != null) {
         this.minecraft.setScreen(this.parent);
      }
   }
}
