package com.fakeplayermanager.client.gui;

import com.fakeplayermanager.FakePlayerManagerMod;
import com.fakeplayermanager.ModCompat;
import com.fakeplayermanager.api.FakePlayerHubApi;
import com.fakeplayermanager.client.FakePlayerManagerClient;
import com.fakeplayermanager.client.config.ClientConfig;
import com.fakeplayermanager.client.config.SilencedMessageLog;
import com.fakeplayermanager.client.config.ThemeManager;
import com.fakeplayermanager.client.state.ClientStateCache;
import com.fakeplayermanager.model.ServerSettingsData;
import com.mojang.blaze3d.platform.InputConstants;
import java.util.ArrayList;
import java.util.List;
import java.util.Map.Entry;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import com.fakeplayermanager.client.compat.KeyEvent;
import com.fakeplayermanager.client.compat.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/**
 * Compact, sharp-angled Settings Screen with matching Size/Width 3-segment selectors,
 * streamlined single-line toggle rows (secondary hints in hover tooltips),
 * high-DPI smooth toggle switches, and hover-widening draggable scrollbars.
 */
public class SettingsScreen extends ResponsiveFpmScreen {
   private static final String[][] NAV = new String[][]{
      {"general", "界面"},
      {"modules", "模块"},
      {"perms", "权限"},
      {"silence", "静默"},
      {"about", "关于"}
   };
   private static final String[] SILENCE_KEYS = new String[]{
      "joinQuit", "summon", "kill", "teleport", "openInventory", "save", "workflow", "error"
   };
   private static final String[] SIZE_KEYS = new String[]{"compact", "standard", "large"};
   private static final String[] SIZE_LABELS = new String[]{"小巧", "标准", "放大"};
   private static final String[] WIDTH_KEYS = new String[]{"narrow", "standard", "wide"};
   private static final String[] WIDTH_LABELS = new String[]{"窄版", "标准", "宽屏"};

   private static final int NAV_W = 50;
   private static final int TOGGLE_ROW_H = 24;
   private static final int TOGGLE_ROW_STRIDE = 27;

   private final Screen parent;
   private String activeTab = "general";
   private int generalScroll = 0;
   private int moduleScroll = 0;
   private final UiHelper.Scrollbar generalScrollbar = new UiHelper.Scrollbar();
   private final UiHelper.Scrollbar moduleScrollbar = new UiHelper.Scrollbar();
   private String capturingKeyId = null; // "open" | "create" | "workflow"
   private List<Component> pendingTooltip = null;

   public SettingsScreen(Screen parent) {
      super(Component.literal("假人综合管理中枢设置"), 286, 258, 370, 388);
      this.parent = parent;
   }

   @Override
   protected int getTargetCanvasW(int availW, float userScale) {
      return switch (ClientConfig.normalizeWidthMode(ClientConfig.get().uiWidthMode)) {
         case "narrow" -> 292;
         case "wide" -> 362;
         default -> 320;
      };
   }

   @Override
   protected void renderScaled(GuiGraphics g, int mouseX, int mouseY, float delta) {
      ThemeManager.Theme theme = ThemeManager.current();
      this.pendingTooltip = null;
      boolean allowHover = !this.generalScrollbar.isDragging() && !this.moduleScrollbar.isDragging();

      UiHelper.drawWindow(g, 0, 0, this.canvasW, this.canvasH, theme);
      UiHelper.drawHeader(g, 1, 1, this.canvasW - 2, 24, theme);

      g.drawString(this.font, "设置 · " + tabTitle(this.activeTab), 10, 8, theme.text(), false);
      int backX = this.canvasW - 40;
      boolean backHov = allowHover && UiHelper.hit((double)mouseX, (double)mouseY, backX, 4, 32, 16);
      UiHelper.drawButton(
         g, this.font, backX, 4, 32, 16, "返回",
         theme.panelAlt(), theme.border(), theme.text(), backHov, false
      );
      if (backHov) {
         this.pendingTooltip = UiHelper.buildCommandTooltip("返回上级界面", "快捷键 E / Esc", "保存并返回假人综合管理中枢");
      }

      int navX = 8;
      int navY = 29;
      int navH = this.canvasH - 37;
      UiHelper.drawPanel(g, navX, navY, NAV_W, navH, theme.panel(), theme.border());

      for (int i = 0; i < NAV.length; i++) {
         int iy = navY + 5 + i * 22;
         boolean sel = this.activeTab.equals(NAV[i][0]);
         boolean hov = allowHover && UiHelper.hit((double)mouseX, (double)mouseY, navX + 4, iy, NAV_W - 8, 18);
         UiHelper.drawSelectableButton(
            g, this.font, navX + 4, iy, NAV_W - 8, 18, NAV[i][1],
            theme.accent(), sel, hov, false
         );
      }

      int cx = navX + NAV_W + 6;
      int cw = this.canvasW - cx - 8;
      UiHelper.drawPanel(g, cx, navY, cw, navH, theme.panel(), theme.border());

      switch (this.activeTab) {
         case "general" -> this.drawGeneral(g, cx, navY, cw, navH, mouseX, mouseY, allowHover, theme);
         case "modules" -> this.drawModules(g, cx, navY, cw, navH, mouseX, mouseY, allowHover, theme);
         case "perms" -> this.drawPerms(g, cx, navY, cw, navH, mouseX, mouseY, allowHover, theme);
         case "silence" -> this.drawSilence(g, cx, navY, cw, navH, mouseX, mouseY, allowHover, theme);
         case "about" -> this.drawAbout(g, cx, navY, cw, navH, mouseX, mouseY, allowHover, theme);
      }
   }

   @Override
   protected void renderUnscaledOverlay(GuiGraphics g, int screenMouseX, int screenMouseY, float delta) {
      if (this.pendingTooltip != null && !this.generalScrollbar.isDragging() && !this.moduleScrollbar.isDragging()) {
         g.setComponentTooltipForNextFrame(this.font, this.pendingTooltip, screenMouseX, screenMouseY);
      }
   }

   private int computeGeneralContentHeight() {
      List<ThemeManager.Theme> themes = new ArrayList<>(ThemeManager.allThemes());
      int themeRows = (themes.size() + 1) / 2;
      return 6 + 82 + 72 + 18 + themeRows * 30 + 14 + 88 + 14 + 5 * TOGGLE_ROW_STRIDE + 34;
   }

   private void drawGeneral(GuiGraphics g, int cx, int cy, int cw, int ch, int mx, int my, boolean allowHover, ThemeManager.Theme theme) {
      ClientConfig cfg = ClientConfig.get();
      int viewTop = cy + 3;
      int viewH = ch - 6;
      int totalH = this.computeGeneralContentHeight();
      int maxScroll = Math.max(0, totalH - viewH);
      this.generalScroll = Math.max(0, Math.min(this.generalScroll, maxScroll));

      int ix = cx + 8;
      int innerW = cw - 20;
      boolean inClip = allowHover && my >= viewTop && my < viewTop + viewH && mx < cx + cw - 10;
      int y = viewTop + 3 - this.generalScroll;

      g.enableScissor(cx + 2, viewTop, cx + cw - 10, viewTop + viewH);

      // 1. Page Size & Width Layout
      g.drawString(this.font, "页面尺寸与宽度", ix, y, theme.text(), false);
      y += 12;
      UiHelper.drawPanel(g, ix, y, innerW, 66, theme.panelAlt(), theme.border());

      int labelX = ix + 6;
      int segX = ix + 36;
      int segAreaW = innerW - 42;
      int segW = (segAreaW - 6) / 3;

      g.drawString(this.font, "尺寸:", labelX, y + 9, theme.muted(), false);
      String curSize = ClientConfig.normalizeSizeMode(cfg.uiSizeMode);
      for (int i = 0; i < SIZE_KEYS.length; i++) {
         int bx = segX + i * (segW + 3);
         boolean sel = SIZE_KEYS[i].equals(curSize);
         boolean hov = inClip && UiHelper.hit((double)mx, (double)my, bx, y + 5, segW, 16);
         UiHelper.drawSelectableButton(g, this.font, bx, y + 5, segW, 16, SIZE_LABELS[i], theme.accent(), sel, hov, false);
         if (hov) {
            this.pendingTooltip = UiHelper.buildCommandTooltip("界面尺寸", "", "在「小巧 / 标准 / 放大」三档间切换并自动匹配窗口尺寸");
         }
      }

      g.drawString(this.font, "宽度:", labelX, y + 29, theme.muted(), false);
      String curWidth = ClientConfig.normalizeWidthMode(cfg.uiWidthMode);
      for (int i = 0; i < WIDTH_KEYS.length; i++) {
         int bx = segX + i * (segW + 3);
         boolean sel = WIDTH_KEYS[i].equals(curWidth);
         boolean hov = inClip && UiHelper.hit((double)mx, (double)my, bx, y + 25, segW, 16);
         UiHelper.drawSelectableButton(g, this.font, bx, y + 25, segW, 16, WIDTH_LABELS[i], theme.accent(), sel, hov, false);
         if (hov) {
            this.pendingTooltip = UiHelper.buildCommandTooltip("页面宽度", "", "同步调节管理主页、自动工坊、地毯指令与设置页面宽度");
         }
      }

      boolean minActive = !cfg.moduleControlPanel;
      boolean minHov = inClip && UiHelper.hit((double)mx, (double)my, ix, y + 44, innerW, 20);
      g.drawString(this.font, UiHelper.truncate(this.font, "极简双栏（隐藏侧栏，更宽 JEI）", innerW - 42), labelX, y + 49, theme.muted(), false);
      UiHelper.drawToggle(g, ix + innerW - 32, y + 46, minActive, minHov, false, theme);
      if (minHov) {
         this.pendingTooltip = UiHelper.buildCommandTooltip("极简双栏模式", "", "隐藏右侧工坊速览与操作日志栏，为 JEI 留出更宽显示空间");
      }

      // 2. Floating Ender Chest & Quick Drawer
      y += 72;
      g.drawString(this.font, "假人背包抽屉", ix, y, theme.text(), false);
      y += 12;
      UiHelper.drawPanel(g, ix, y, innerW, 52, theme.panelAlt(), theme.border());

      g.drawString(this.font, "位置:", labelX, y + 9, theme.muted(), false);
      boolean posRight = !"left_below_quick".equals(cfg.enderDrawerPosition);
      int posW = (segAreaW - 3) / 2;
      int posW2 = segAreaW - 3 - posW;
      boolean prHov = inClip && UiHelper.hit((double)mx, (double)my, segX, y + 5, posW, 16);
      UiHelper.drawSelectableButton(g, this.font, segX, y + 5, posW, 16, "右侧悬浮", theme.accent(), posRight, prHov, false);
      if (prHov) {
         this.pendingTooltip = UiHelper.buildCommandTooltip("右侧悬浮（默认）", "", "末影箱开关位于背包右侧并自动避让 JEI");
      }
      boolean plHov = inClip && UiHelper.hit((double)mx, (double)my, segX + posW + 3, y + 5, posW2, 16);
      UiHelper.drawSelectableButton(g, this.font, segX + posW + 3, y + 5, posW2, 16, "左侧下方", theme.accent(), !posRight, plHov, false);
      if (plHov) {
         this.pendingTooltip = UiHelper.buildCommandTooltip("左侧 · 快捷指令下方", "", "将末影箱开关放到左侧快捷指令下方，右侧完全留给 JEI");
      }

      g.drawString(this.font, "默认:", labelX, y + 32, theme.muted(), false);
      boolean dfHov = inClip && UiHelper.hit((double)mx, (double)my, segX, y + 28, segW, 16);
      UiHelper.drawSelectableButton(g, this.font, segX, y + 28, segW, 16, "假人末影", theme.accent(), cfg.defaultOpenFakeEnderChest, dfHov, false);
      boolean dvHov = inClip && UiHelper.hit((double)mx, (double)my, segX + segW + 3, y + 28, segW, 16);
      UiHelper.drawSelectableButton(g, this.font, segX + segW + 3, y + 28, segW, 16, "我的末影", theme.accent(), cfg.defaultOpenViewerEnderChest, dvHov, false);
      boolean dqHov = inClip && UiHelper.hit((double)mx, (double)my, segX + (segW + 3) * 2, y + 28, segW, 16);
      UiHelper.drawSelectableButton(g, this.font, segX + (segW + 3) * 2, y + 28, segW, 16, "快捷指令", theme.accent(), cfg.defaultOpenQuickDrawer, dqHov, false);

      // 3. Curated solid UI Theme selector
      y += 60;
      g.drawString(this.font, "界面配色", ix, y + 3, theme.text(), false);
      boolean reloadHov = inClip && UiHelper.hit((double)mx, (double)my, ix + innerW - 46, y, 46, 16);
      UiHelper.drawButton(g, this.font, ix + innerW - 46, y, 46, 16, "重载", theme.panelAlt(), theme.border(), theme.text(), reloadHov, false);
      if (reloadHov) {
         this.pendingTooltip = UiHelper.buildCommandTooltip("重载配色", "config/fakeplayer-manager/themes/*.json", "重新扫描并加载自定义纯色 JSON 配色");
      }
      y += 18;

      List<ThemeManager.Theme> themes = new ArrayList<>(ThemeManager.allThemes());
      int cols = 2;
      int gap = 5;
      int cardW = (innerW - gap) / cols;
      int cardH = 26;
      for (int i = 0; i < themes.size(); i++) {
         ThemeManager.Theme t = themes.get(i);
         int c = i % cols;
         int r = i / cols;
         int tx = ix + c * (cardW + gap);
         int ty = y + r * (cardH + 4);
         boolean active = t.id().equals(theme.id());
         boolean hov = inClip && UiHelper.hit((double)mx, (double)my, tx, ty, cardW, cardH);
         UiHelper.drawSharpCard(g, tx, ty, cardW, cardH, theme.accent(), active, hov, theme);

         int chipX = tx + 5;
         int chipY = ty + 6;
         int[] chips = new int[]{t.bg(), t.accent(), t.gold()};
         for (int ci = 0; ci < chips.length; ci++) {
            int cx0 = chipX + ci * 7;
            g.fill(cx0, chipY, cx0 + 6, chipY + 14, chips[ci]);
            UiHelper.drawOutline(g, cx0, chipY, 6, 14, t.border());
         }

         int textX = chipX + 25;
         int textMaxW = cardW - 29 - (active ? 18 : 2);
         g.drawString(this.font, UiHelper.truncate(this.font, t.displayName(), textMaxW), textX, ty + 9, theme.text(), false);
         if (active) {
            g.drawString(this.font, "✓", tx + cardW - 12, ty + 9, theme.accent(), false);
         }
         if (hov) {
            this.pendingTooltip = UiHelper.buildCommandTooltip(t.displayName(), active ? "当前使用中" : "点击切换此配色", t.subtitle());
         }
      }
      int themeRows = (themes.size() + 1) / 2;
      y += themeRows * (cardH + 4) + 2;

      List<ThemeManager.RejectedTheme> rejected = ThemeManager.rejectedThemes();
      if (!rejected.isEmpty()) {
         g.drawString(this.font, UiHelper.truncate(this.font, "已忽略: " + rejected.get(0).fileName(), innerW), ix, y, theme.danger(), false);
         y += 12;
      }

      // 4. Shortcuts (Keybindings)
      y += 4;
      g.drawString(this.font, "快捷键设置（点击按键录入）", ix, y, theme.text(), false);
      y += 12;
      UiHelper.drawPanel(g, ix, y, innerW, 70, theme.panelAlt(), theme.border());
      this.drawShortcutRow(g, ix + 5, y + 4, innerW - 10, "打开管理中枢", "open", FakePlayerManagerClient.OPEN_MANAGER_KEY, inClip, mx, my, theme);
      this.drawShortcutRow(g, ix + 5, y + 26, innerW - 10, "新建假人档案", "create", FakePlayerManagerClient.CREATE_PROFILE_KEY, inClip, mx, my, theme);
      this.drawShortcutRow(g, ix + 5, y + 48, innerW - 10, "打开自动工坊", "workflow", FakePlayerManagerClient.OPEN_WORKFLOW_KEY, inClip, mx, my, theme);
      y += 74;

      // 5. General interaction toggles (compact 1-line, descriptions in hover tooltips)
      y += 4;
      g.drawString(this.font, "常规交互（悬停看说明）", ix, y, theme.text(), false);
      y += 12;
      this.drawCompactToggleRow(g, ix, y, innerW, "背包按钮跟随接管", "关闭背包接管时优先回退打开 GCA / Org 原生假人背包", cfg.mainButtonFollowsIntercept, false, inClip, mx, my, theme);
      y += TOGGLE_ROW_STRIDE;
      this.drawCompactToggleRow(g, ix, y, innerW, "记住列表排序方式", "下次打开主界面时自动恢复上次选择的排序方式", cfg.rememberWindowState, false, inClip, mx, my, theme);
      y += TOGGLE_ROW_STRIDE;
      this.drawCompactToggleRow(g, ix, y, innerW, "单人设置暂停游戏", "主界面始终保持实时运行，此选项仅影响设置弹窗", cfg.pauseInSingleplayerOnOpen, false, inClip, mx, my, theme);
      y += TOGGLE_ROW_STRIDE;
      this.drawCompactToggleRow(g, ix, y, innerW, "工作流编辑自动保存", "触发返回、按 E / Esc 或关闭工作流编辑页时自动保存修改", cfg.workflowAutoSave, false, inClip, mx, my, theme);
      y += TOGGLE_ROW_STRIDE;
      this.drawCompactToggleRow(g, ix, y, innerW, "执行工作流自动关闭界面", "点击工作流开关机或定时运行时，自动关闭工作流页面或主界面", cfg.autoCloseOnWorkflowRun, false, inClip, mx, my, theme);

      y += TOGGLE_ROW_STRIDE + 4;
      int halfBtn = (innerW - 5) / 2;
      boolean logHov = inClip && UiHelper.hit((double)mx, (double)my, ix, y, halfBtn, 18);
      UiHelper.drawButton(g, this.font, ix, y, halfBtn, 18, "静默记录", theme.panelAlt(), theme.border(), theme.text(), logHov, false);
      boolean clrHov = inClip && UiHelper.hit((double)mx, (double)my, ix + halfBtn + 5, y, innerW - halfBtn - 5, 18);
      UiHelper.drawButton(g, this.font, ix + halfBtn + 5, y, innerW - halfBtn - 5, 18, "清理缓存", theme.panelAlt(), theme.border(), theme.text(), clrHov, false);

      g.disableScissor();
      this.generalScrollbar.render(g, cx + cw - 2, viewTop, viewH, this.generalScroll, viewH, totalH, mx, my, true, theme);
   }

   private sealed interface ModuleRow permits ModuleSection, ModuleToggle {
      int height();
   }

   private record ModuleSection(String title) implements ModuleRow {
      @Override
      public int height() {
         return 15;
      }
   }

   private record ModuleToggle(String key, String title, String desc, boolean enabled) implements ModuleRow {
      @Override
      public int height() {
         return TOGGLE_ROW_STRIDE;
      }
   }

   private List<ModuleRow> buildModuleRows() {
      ClientConfig cfg = ClientConfig.get();
      boolean filterAndBatch = cfg.moduleDimensionBar || cfg.moduleCategoryBar || cfg.moduleBatchBar;
      boolean tabEnhance = cfg.tabChineseNamesEnabled || cfg.tabShowVitals;

      List<ModuleRow> rows = new ArrayList<>();
      rows.add(new ModuleSection("主界面"));
      rows.add(new ModuleToggle("controlPanel", "右侧信息侧栏", "工坊速览与操作日志，关闭即极简双栏适配 JEI", cfg.moduleControlPanel));
      rows.add(new ModuleToggle("filterBatch", "筛选与批量工具栏", "维度筛选、自定义分类栏与底部批量操作按钮", filterAndBatch));
      rows.add(new ModuleToggle("workflowStudio", "自动工坊入口", "在主界面与地毯页显示假人自动工坊入口", cfg.moduleWorkflowStudio));
      rows.add(new ModuleToggle("carpetCommands", "地毯指令入口", "显示已安装地毯规则动态同步管理入口", cfg.moduleCarpetCommands));

      rows.add(new ModuleSection("假人背包"));
      rows.add(new ModuleToggle("fakeInv", "假人背包接管", "接管世界右键及主页打开背包（含离线编辑）", cfg.moduleFakeInventory && cfg.interceptFakeInventory));
      rows.add(new ModuleToggle("enderDrawer", "末影箱悬浮抽屉", "在假人背包旁显示假人与我的末影箱开关", cfg.moduleEnderChestDrawer));
      rows.add(new ModuleToggle("quickActions", "背包快捷指令栏", "在场假人背包左侧的可滚动快捷指令抽屉", cfg.moduleQuickActions));

      rows.add(new ModuleSection("Tab 列表"));
      rows.add(new ModuleToggle("tabEnhance", "Tab 中文名与状态", "在 Tab 玩家列表显示假人中文名、生命值与饱食度", tabEnhance));
      return rows;
   }

   private void drawModules(GuiGraphics g, int cx, int cy, int cw, int ch, int mx, int my, boolean allowHover, ThemeManager.Theme theme) {
      int ix = cx + 8;
      int innerW = cw - 20;
      g.drawString(this.font, "功能模块开关（悬停看说明）", ix, cy + 8, theme.text(), false);

      List<ModuleRow> rows = this.buildModuleRows();
      int listY = cy + 21;
      int listH = ch - 26;
      int totalH = 0;
      for (ModuleRow r : rows) {
         totalH += r.height();
      }
      int maxScroll = Math.max(0, totalH - listH);
      this.moduleScroll = Math.max(0, Math.min(this.moduleScroll, maxScroll));
      boolean inClip = allowHover && my >= listY && my < listY + listH && mx < cx + cw - 10;

      g.enableScissor(cx + 2, listY, cx + cw - 10, listY + listH);
      int curY = listY - this.moduleScroll;
      for (ModuleRow row : rows) {
         int rh = row.height();
         if (curY + rh < listY) {
            curY += rh;
            continue;
         }
         if (curY > listY + listH) {
            break;
         }
         if (row instanceof ModuleSection sec) {
            g.drawString(this.font, sec.title(), ix + 1, curY + 3, theme.accent(), false);
            int lw = this.font.width(sec.title()) + 6;
            g.fill(ix + lw, curY + 7, ix + innerW, curY + 8, theme.border());
         } else if (row instanceof ModuleToggle mt) {
            this.drawCompactToggleRow(g, ix, curY + 1, innerW, mt.title(), mt.desc(), mt.enabled(), false, inClip, mx, my, theme);
         }
         curY += rh;
      }
      g.disableScissor();
      this.moduleScrollbar.render(g, cx + cw - 2, listY, listH, this.moduleScroll, listH, totalH, mx, my, true, theme);
   }

   private void drawPerms(GuiGraphics g, int cx, int cy, int cw, int ch, int mx, int my, boolean allowHover, ThemeManager.Theme theme) {
      int ix = cx + 8;
      int innerW = cw - 16;
      int perm = ClientStateCache.getViewerPermissionLevel();
      boolean canOperate = ClientStateCache.canOperateFakePlayers();
      ServerSettingsData srv = ClientStateCache.getServerSettings();
      boolean serverConnected = ClientStateCache.isServerComponentPresent();
      boolean canEditSrv = serverConnected && perm >= 4;

      g.drawString(this.font, "权限与同步", ix, cy + 8, theme.text(), false);
      String connMode = serverConnected ? "服务端组件已连接（实时同步）" : "纯客户端兼容模式";
      g.drawString(this.font, UiHelper.truncate(this.font, connMode, innerW), ix, cy + 22, theme.muted(), false);
      g.drawString(
         this.font,
         UiHelper.truncate(this.font, "当前 OP " + perm + " 级 · " + (canEditSrv ? "可改全局" : "改全局需 OP 4"), innerW),
         ix, cy + 35, canEditSrv ? theme.accent() : theme.danger(), false
      );

      this.drawCompactToggleRow(
         g, ix, cy + 50, innerW,
         "允许派遣创造模式假人",
         canEditSrv ? "关闭后禁止新增或派遣创造模式假人" : "需要 OP 4 级权限（单人开启作弊）方可修改",
         srv.allowCreativeFakePlayers, !canEditSrv, allowHover, mx, my, theme
      );

      boolean syncHov = allowHover && UiHelper.hit((double)mx, (double)my, ix, cy + 84, 96, 18);
      UiHelper.drawButton(
         g, this.font, ix, cy + 84, 96, 18, "重新全量同步",
         theme.panelAlt(), syncHov ? theme.accent() : theme.border(), theme.text(), syncHov, !serverConnected
      );
      if (syncHov) {
         this.pendingTooltip = UiHelper.buildCommandTooltip("重新全量同步", "", "向服务端重新握手并刷新假人档案、在场状态与地毯规则");
      }

      g.drawString(
         this.font,
         UiHelper.truncate(this.font, "基础操作: " + (canOperate ? "可用" : "受限（需 OP 2+ 或开启 commandPlayer）"), innerW),
         ix, cy + 112, canOperate ? theme.muted() : theme.danger(), false
      );
   }

   private void drawSilence(GuiGraphics g, int cx, int cy, int cw, int ch, int mx, int my, boolean allowHover, ThemeManager.Theme theme) {
      int ix = cx + 8;
      int innerW = cw - 16;
      ClientConfig.SilenceConfig sc = ClientConfig.get().silence;
      int y = cy + 8;

      boolean masterHov = allowHover && UiHelper.hit((double)mx, (double)my, ix, y, innerW, 28);
      UiHelper.drawPanel(g, ix, y, innerW, 28, theme.panelAlt(), masterHov ? theme.accent() : theme.border());
      g.drawString(this.font, "静默假人消息（总开关）", ix + 6, y + 5, theme.text(), false);
      g.drawString(this.font, "今日已静默 " + SilencedMessageLog.countToday() + " 条", ix + 6, y + 16, theme.muted(), false);
      UiHelper.drawToggle(g, ix + innerW - 32, y + 7, sc.master, masterHov, false, theme);

      y += 33;
      int bw = (innerW - 6) / 3;
      UiHelper.drawButton(g, this.font, ix, y, bw, 16, "全静默", theme.panelAlt(), theme.border(), theme.text(), allowHover && UiHelper.hit((double)mx, (double)my, ix, y, bw, 16), false);
      UiHelper.drawButton(g, this.font, ix + bw + 3, y, bw, 16, "默认", theme.panelAlt(), theme.border(), theme.text(), allowHover && UiHelper.hit((double)mx, (double)my, ix + bw + 3, y, bw, 16), false);
      UiHelper.drawButton(g, this.font, ix + (bw + 3) * 2, y, innerW - (bw + 3) * 2, 16, "记录", theme.panelAlt(), theme.border(), theme.text(), allowHover && UiHelper.hit((double)mx, (double)my, ix + (bw + 3) * 2, y, innerW - (bw + 3) * 2, 16), false);

      y += 20;
      int rowH = 19;
      for (String key : SILENCE_KEYS) {
         boolean isError = "error".equals(key);
         boolean on = !isError && sc.types.getOrDefault(key, false);
         boolean rowHov = allowHover && UiHelper.hit((double)mx, (double)my, ix, y, innerW, rowH);
         if (rowHov) {
            g.fill(ix, y, ix + innerW, y + rowH - 1, theme.panelAlt());
         }
         g.drawString(this.font, UiHelper.truncate(this.font, SilencedMessageLog.categoryLabel(key), innerW - 44), ix + 4, y + 5, theme.text(), false);
         if (isError) {
            String forceLbl = "必显";
            g.drawString(this.font, forceLbl, ix + innerW - this.font.width(forceLbl) - 4, y + 5, theme.muted(), false);
         } else {
            UiHelper.drawToggle(g, ix + innerW - 30, y + 2, on, rowHov && sc.master, !sc.master, theme);
         }
         if (rowHov) {
            this.pendingTooltip = UiHelper.buildCommandTooltip(
               SilencedMessageLog.categoryLabel(key),
               "来源: " + SilencedMessageLog.categorySource(key),
               isError ? "错误提示强制显示，防止遗漏异常" : ("当前: " + (sc.master ? (on ? "已静默" : "正常显示") : "总开关已停用"))
            );
         }
         y += rowH;
      }
   }

   private void drawAbout(GuiGraphics g, int cx, int cy, int cw, int ch, int mx, int my, boolean allowHover, ThemeManager.Theme theme) {
      int ix = cx + 8;
      int innerW = cw - 16;
      ClientConfig cfg = ClientConfig.get();

      UiHelper.drawAnimatedHubIcon(g, ix, cy + 8, 28);
      g.drawString(this.font, "假人综合管理中枢", ix + 34, cy + 9, theme.text(), false);
      g.drawString(this.font, "v" + FakePlayerManagerMod.MOD_VERSION + " · MC " + ModCompat.getTargetMcLabel(), ix + 34, cy + 21, theme.muted(), false);

      int backendCount = FakePlayerHubApi.getInstance().getBackends().size();
      int providerCount = FakePlayerHubApi.getInstance().getActionProviders().size();
      g.drawString(
         this.font,
         UiHelper.truncate(this.font, ClientConfig.sizeModeLabel(cfg.uiSizeMode) + " · " + ClientConfig.widthModeLabel(cfg.uiWidthMode) + " · 后端 " + backendCount + " · 扩展 " + providerCount, innerW),
         ix, cy + 42, theme.accent(), false
      );

      g.drawString(this.font, "生态模组检测：", ix, cy + 56, theme.text(), false);
      int y = cy + 69;
      int col = 0;
      int cols = 2;
      int cardW = (innerW - 5) / cols;
      int cardH = 18;
      for (Entry<String, Boolean> e : ClientStateCache.getDetectedMods().entrySet()) {
         if (y + cardH > cy + ch - 5) {
            break;
         }
         int bx = ix + col * (cardW + 5);
         boolean loaded = Boolean.TRUE.equals(e.getValue());
         UiHelper.drawPanel(g, bx, y, cardW, cardH, theme.panelAlt(), loaded ? theme.accent() : theme.border());
         String status = loaded ? "✓" : "—";
         int stW = this.font.width(status);
         g.drawString(this.font, UiHelper.truncate(this.font, e.getKey(), cardW - stW - 10), bx + 5, y + 5, theme.text(), false);
         g.drawString(this.font, status, bx + cardW - stW - 5, y + 5, loaded ? theme.accent() : theme.muted(), false);
         if (allowHover && UiHelper.hit((double)mx, (double)my, bx, y, cardW, cardH)) {
            this.pendingTooltip = UiHelper.buildCommandTooltip(e.getKey(), loaded ? "状态: 已安装" : "状态: 未安装", "可在「地毯指令」页查看该模组动态同步规则");
         }
         if (++col >= cols) {
            col = 0;
            y += cardH + 3;
         }
      }
   }

   private void drawShortcutRow(
      GuiGraphics g, int x, int y, int w, String label, String keyId, KeyMapping km,
      boolean inClip, int mx, int my, ThemeManager.Theme theme
   ) {
      int clearW = 28;
      int bindW = 68;
      int clearX = x + w - clearW;
      int bindX = clearX - 3 - bindW;
      g.drawString(this.font, UiHelper.truncate(this.font, label, bindX - x - 4), x + 2, y + 4, theme.text(), false);

      boolean capturing = keyId.equals(this.capturingKeyId);
      String keyText = capturing
         ? "> 按键中 <"
         : (km == null || km.isUnbound() ? "未绑定" : km.getTranslatedKeyMessage().getString());
      boolean bindHov = inClip && UiHelper.hit((double)mx, (double)my, bindX, y, bindW, 18);
      UiHelper.drawSelectableButton(g, this.font, bindX, y, bindW, 18, UiHelper.truncate(this.font, keyText, bindW - 6), capturing ? theme.gold() : theme.accent(), capturing, bindHov, km == null);
      if (bindHov) {
         String desc = "create".equals(keyId)
            ? "游戏内或管理主页按下该快捷键，直接弹出新建假人档案弹窗"
            : ("workflow".equals(keyId) ? "游戏内或管理主页按下该快捷键，直接打开自动工坊页面" : "快速打开或关闭假人综合管理中枢");
         this.pendingTooltip = UiHelper.buildCommandTooltip(
            label,
            capturing ? "按下任意键位完成绑定（Esc 取消）" : ("当前快捷键: " + keyText),
            desc
         );
      }

      boolean clrHov = inClip && UiHelper.hit((double)mx, (double)my, clearX, y, clearW, 18);
      UiHelper.drawButton(g, this.font, clearX, y, clearW, 18, "清除", theme.panel(), clrHov ? theme.danger() : theme.border(), theme.muted(), clrHov, km == null || km.isUnbound());
      if (clrHov) {
         this.pendingTooltip = UiHelper.buildCommandTooltip("清除快捷键绑定", "", "取消此功能的快捷键绑定（随时可重新设置）");
      }
   }

   private KeyMapping resolveShortcutMapping(String keyId) {
      if ("open".equals(keyId)) {
         return FakePlayerManagerClient.OPEN_MANAGER_KEY;
      }
      if ("create".equals(keyId)) {
         return FakePlayerManagerClient.CREATE_PROFILE_KEY;
      }
      if ("workflow".equals(keyId)) {
         return FakePlayerManagerClient.OPEN_WORKFLOW_KEY;
      }
      return null;
   }

   private void applyShortcutKey(String keyId, InputConstants.Key key) {
      KeyMapping km = this.resolveShortcutMapping(keyId);
      if (km != null) {
         km.setKey(key);
         KeyMapping.resetMapping();
         if (this.minecraft != null && this.minecraft.options != null) {
            this.minecraft.options.save();
         }
      }
      this.capturingKeyId = null;
   }

   @Override
   public boolean keyPressed(KeyEvent event) {
      if (this.capturingKeyId != null) {
         if (event.key() == InputConstants.KEY_ESCAPE) {
            this.capturingKeyId = null;
            return true;
         }
         this.applyShortcutKey(this.capturingKeyId, InputConstants.getKey(event.key(), event.scancode()));
         return true;
      }
      return super.keyPressed(event);
   }

   private void drawCompactToggleRow(
      GuiGraphics g, int x, int y, int w, String title, String desc,
      boolean on, boolean disabled, boolean allowHover, int mx, int my, ThemeManager.Theme theme
   ) {
      boolean hov = allowHover && UiHelper.hit((double)mx, (double)my, x, y, w, TOGGLE_ROW_H);
      UiHelper.drawPanel(g, x, y, w, TOGGLE_ROW_H, hov && !disabled ? UiHelper.brighten(theme.panelAlt(), theme.isLightTheme() ? -4 : 6) : theme.panelAlt(), hov && !disabled ? UiHelper.blend(theme.border(), theme.accent(), 0.55F) : theme.border());
      g.drawString(this.font, UiHelper.truncate(this.font, title, w - 42), x + 7, y + (TOGGLE_ROW_H - 7) / 2, disabled ? theme.muted() : theme.text(), false);
      UiHelper.drawToggle(g, x + w - 32, y + (TOGGLE_ROW_H - 14) / 2, on, hov && !disabled, disabled, theme);
      if (hov) {
         this.pendingTooltip = UiHelper.buildCommandTooltip(title, on ? "当前：已开启" : "当前：已关闭", desc);
      }
   }

   @Override
   protected boolean onScaledMouseScrolled(double mx, double my, double sx, double sy) {
      int delta = (int)Math.signum(sy) * 24;
      if ("general".equals(this.activeTab)) {
         int viewH = this.canvasH - 43;
         int maxScroll = Math.max(0, this.computeGeneralContentHeight() - viewH);
         this.generalScroll = Math.max(0, Math.min(maxScroll, this.generalScroll - delta));
         return true;
      }
      if ("modules".equals(this.activeTab)) {
         int totalH = 0;
         for (ModuleRow r : this.buildModuleRows()) {
            totalH += r.height();
         }
         int listH = this.canvasH - 63;
         int maxScroll = Math.max(0, totalH - listH);
         this.moduleScroll = Math.max(0, Math.min(maxScroll, this.moduleScroll - delta));
         return true;
      }
      return false;
   }

   @Override
   protected boolean onScaledMouseDragged(MouseButtonEvent event, double dx, double dy) {
      if ("general".equals(this.activeTab)) {
         int next = this.generalScrollbar.mouseDragged(event.y());
         if (next >= 0) {
            this.generalScroll = next;
            return true;
         }
      } else if ("modules".equals(this.activeTab)) {
         int next = this.moduleScrollbar.mouseDragged(event.y());
         if (next >= 0) {
            this.moduleScroll = next;
            return true;
         }
      }
      return false;
   }

   @Override
   protected boolean onScaledMouseReleased(MouseButtonEvent event) {
      boolean a = this.generalScrollbar.mouseReleased();
      boolean b = this.moduleScrollbar.mouseReleased();
      return a || b;
   }

   @Override
   protected boolean onScaledMouseClicked(MouseButtonEvent event, boolean doubled) {
      if (this.capturingKeyId != null) {
         if (!UiHelper.isLeftMouse(event) && !UiHelper.isRightMouse(event)) {
            this.applyShortcutKey(this.capturingKeyId, InputConstants.Type.MOUSE.getOrCreate(event.button()));
            return true;
         }
         this.capturingKeyId = null;
         return true;
      }
      if (!UiHelper.isLeftMouse(event)) {
         return false;
      }
      double mx = event.x();
      double my = event.y();

      if ("general".equals(this.activeTab)) {
         int next = this.generalScrollbar.mouseClicked(mx, my);
         if (next >= 0) {
            this.generalScroll = next;
            return true;
         }
      } else if ("modules".equals(this.activeTab)) {
         int next = this.moduleScrollbar.mouseClicked(mx, my);
         if (next >= 0) {
            this.moduleScroll = next;
            return true;
         }
      }

      if (UiHelper.hit(mx, my, this.canvasW - 40, 4, 32, 16)) {
         this.onClose();
         return true;
      }

      int navX = 8;
      int navY = 29;
      int navH = this.canvasH - 37;
      for (int i = 0; i < NAV.length; i++) {
         int iy = navY + 5 + i * 22;
         if (UiHelper.hit(mx, my, navX + 4, iy, NAV_W - 8, 18)) {
            this.activeTab = NAV[i][0];
            this.generalScrollbar.resetDrag();
            this.moduleScrollbar.resetDrag();
            return true;
         }
      }

      int cx = navX + NAV_W + 6;
      int cw = this.canvasW - cx - 8;
      int ix = cx + 8;
      ClientConfig cfg = ClientConfig.get();

      switch (this.activeTab) {
         case "general" -> {
            int viewTop = navY + 3;
            int viewH = navH - 6;
            if (my < viewTop || my >= viewTop + viewH || mx >= cx + cw - 10) {
               return false;
            }
            int innerW = cw - 20;
            int segX = ix + 36;
            int segAreaW = innerW - 42;
            int segW = (segAreaW - 6) / 3;
            int y = viewTop + 3 - this.generalScroll + 12;

            for (int i = 0; i < SIZE_KEYS.length; i++) {
               int bx = segX + i * (segW + 3);
               if (UiHelper.hit(mx, my, bx, y + 5, segW, 16)) {
                  cfg.uiSizeMode = SIZE_KEYS[i];
                  ClientConfig.save();
                  this.computeResponsiveLayout();
                  return true;
               }
            }
            for (int i = 0; i < WIDTH_KEYS.length; i++) {
               int bx = segX + i * (segW + 3);
               if (UiHelper.hit(mx, my, bx, y + 25, segW, 16)) {
                  cfg.uiWidthMode = WIDTH_KEYS[i];
                  ClientConfig.save();
                  this.computeResponsiveLayout();
                  return true;
               }
            }
            if (UiHelper.hit(mx, my, ix, y + 44, innerW, 20)) {
               cfg.moduleControlPanel = !cfg.moduleControlPanel;
               ClientConfig.save();
               return true;
            }

            y += 72 + 12;
            int posW = (segAreaW - 3) / 2;
            int posW2 = segAreaW - 3 - posW;
            if (UiHelper.hit(mx, my, segX, y + 5, posW, 16)) {
               cfg.enderDrawerPosition = "right";
               ClientConfig.save();
               ClientStateCache.syncInterceptPref();
               return true;
            }
            if (UiHelper.hit(mx, my, segX + posW + 3, y + 5, posW2, 16)) {
               cfg.enderDrawerPosition = "left_below_quick";
               ClientConfig.save();
               ClientStateCache.syncInterceptPref();
               return true;
            }
            if (UiHelper.hit(mx, my, segX, y + 28, segW, 16)) {
               cfg.defaultOpenFakeEnderChest = !cfg.defaultOpenFakeEnderChest;
               ClientConfig.save();
               ClientStateCache.syncInterceptPref();
               return true;
            }
            if (UiHelper.hit(mx, my, segX + segW + 3, y + 28, segW, 16)) {
               cfg.defaultOpenViewerEnderChest = !cfg.defaultOpenViewerEnderChest;
               ClientConfig.save();
               ClientStateCache.syncInterceptPref();
               return true;
            }
            if (UiHelper.hit(mx, my, segX + (segW + 3) * 2, y + 28, segW, 16)) {
               cfg.defaultOpenQuickDrawer = !cfg.defaultOpenQuickDrawer;
               ClientConfig.save();
               return true;
            }

            y += 60;
            if (UiHelper.hit(mx, my, ix + innerW - 46, y, 46, 16)) {
               ThemeManager.reload();
               return true;
            }
            y += 18;

            List<ThemeManager.Theme> themes = new ArrayList<>(ThemeManager.allThemes());
            int gap = 5;
            int cardW = (innerW - gap) / 2;
            int cardH = 26;
            for (int i = 0; i < themes.size(); i++) {
               int tx = ix + (i % 2) * (cardW + gap);
               int ty = y + (i / 2) * (cardH + 4);
               if (UiHelper.hit(mx, my, tx, ty, cardW, cardH)) {
                  cfg.themeId = themes.get(i).id();
                  ClientConfig.save();
                  return true;
               }
            }
            int themeRows = (themes.size() + 1) / 2;
            y += themeRows * (cardH + 4) + 2;
            if (!ThemeManager.rejectedThemes().isEmpty()) {
               y += 12;
            }
            // Shortcuts panel
            y += 4 + 12;
            int sx = ix + 5;
            int sw = innerW - 10;
            int clearW = 28;
            int bindW = 68;
            int clearX = sx + sw - clearW;
            int bindX = clearX - 3 - bindW;
            if (UiHelper.hit(mx, my, bindX, y + 4, bindW, 18)) {
               this.capturingKeyId = "open";
               return true;
            }
            if (UiHelper.hit(mx, my, clearX, y + 4, clearW, 18)) {
               this.applyShortcutKey("open", InputConstants.UNKNOWN);
               return true;
            }
            if (UiHelper.hit(mx, my, bindX, y + 26, bindW, 18)) {
               this.capturingKeyId = "create";
               return true;
            }
            if (UiHelper.hit(mx, my, clearX, y + 26, clearW, 18)) {
               this.applyShortcutKey("create", InputConstants.UNKNOWN);
               return true;
            }
            if (UiHelper.hit(mx, my, bindX, y + 48, bindW, 18)) {
               this.capturingKeyId = "workflow";
               return true;
            }
            if (UiHelper.hit(mx, my, clearX, y + 48, clearW, 18)) {
               this.applyShortcutKey("workflow", InputConstants.UNKNOWN);
               return true;
            }
            y += 74;
            y += 4 + 12;

            if (UiHelper.hit(mx, my, ix, y, innerW, TOGGLE_ROW_H)) {
               cfg.mainButtonFollowsIntercept = !cfg.mainButtonFollowsIntercept;
               ClientConfig.save();
               return true;
            }
            y += TOGGLE_ROW_STRIDE;
            if (UiHelper.hit(mx, my, ix, y, innerW, TOGGLE_ROW_H)) {
               cfg.rememberWindowState = !cfg.rememberWindowState;
               ClientConfig.save();
               return true;
            }
            y += TOGGLE_ROW_STRIDE;
            if (UiHelper.hit(mx, my, ix, y, innerW, TOGGLE_ROW_H)) {
               cfg.pauseInSingleplayerOnOpen = !cfg.pauseInSingleplayerOnOpen;
               ClientConfig.save();
               return true;
            }
            y += TOGGLE_ROW_STRIDE;
            if (UiHelper.hit(mx, my, ix, y, innerW, TOGGLE_ROW_H)) {
               cfg.workflowAutoSave = !cfg.workflowAutoSave;
               ClientConfig.save();
               return true;
            }
            y += TOGGLE_ROW_STRIDE;
            if (UiHelper.hit(mx, my, ix, y, innerW, TOGGLE_ROW_H)) {
               cfg.autoCloseOnWorkflowRun = !cfg.autoCloseOnWorkflowRun;
               ClientConfig.save();
               return true;
            }
            y += TOGGLE_ROW_STRIDE + 4;
            int halfBtn = (innerW - 5) / 2;
            if (UiHelper.hit(mx, my, ix, y, halfBtn, 18)) {
               if (this.minecraft != null) {
                  this.minecraft.setScreen(new SilencedMessagesScreen(this));
               }
               return true;
            }
            if (UiHelper.hit(mx, my, ix + halfBtn + 5, y, innerW - halfBtn - 5, 18)) {
               cfg.cachedSnapshot = null;
               ClientConfig.save();
               ClientStateCache.setBanner("已清理本地缓存快照", false);
               return true;
            }
         }
         case "modules" -> {
            int innerW = cw - 20;
            int listY = navY + 21;
            int listH = navH - 26;
            if (my < listY || my >= listY + listH || mx >= cx + cw - 10) {
               return false;
            }
            List<ModuleRow> rows = this.buildModuleRows();
            int curY = listY - this.moduleScroll;
            for (ModuleRow row : rows) {
               int rh = row.height();
               if (row instanceof ModuleToggle mt && UiHelper.hit(mx, my, ix, curY + 1, innerW, TOGGLE_ROW_H)) {
                  switch (mt.key()) {
                     case "controlPanel" -> {
                        cfg.moduleControlPanel = !cfg.moduleControlPanel;
                        ClientConfig.save();
                     }
                     case "filterBatch" -> {
                        boolean next = !(cfg.moduleDimensionBar || cfg.moduleCategoryBar || cfg.moduleBatchBar);
                        cfg.moduleDimensionBar = next;
                        cfg.moduleCategoryBar = next;
                        cfg.moduleBatchBar = next;
                        ClientConfig.save();
                     }
                     case "workflowStudio" -> {
                        cfg.moduleWorkflowStudio = !cfg.moduleWorkflowStudio;
                        ClientConfig.save();
                     }
                     case "carpetCommands" -> {
                        cfg.moduleCarpetCommands = !cfg.moduleCarpetCommands;
                        ClientConfig.save();
                     }
                     case "fakeInv" -> {
                        boolean next = !(cfg.moduleFakeInventory && cfg.interceptFakeInventory);
                        cfg.moduleFakeInventory = next;
                        cfg.interceptFakeInventory = next;
                        ClientConfig.save();
                        ClientStateCache.syncInterceptPref();
                     }
                     case "enderDrawer" -> {
                        cfg.moduleEnderChestDrawer = !cfg.moduleEnderChestDrawer;
                        ClientConfig.save();
                        ClientStateCache.syncInterceptPref();
                     }
                     case "quickActions" -> {
                        cfg.moduleQuickActions = !cfg.moduleQuickActions;
                        ClientConfig.save();
                     }
                     case "tabEnhance" -> {
                        boolean next = !(cfg.tabChineseNamesEnabled || cfg.tabShowVitals);
                        cfg.tabChineseNamesEnabled = next;
                        cfg.tabShowVitals = next;
                        ClientConfig.save();
                     }
                  }
                  return true;
               }
               curY += rh;
            }
         }
         case "perms" -> {
            int innerW = cw - 16;
            boolean canEditSrv = ClientStateCache.isServerComponentPresent() && ClientStateCache.getViewerPermissionLevel() >= 4;
            ServerSettingsData srv = ClientStateCache.getServerSettings();
            if (canEditSrv && UiHelper.hit(mx, my, ix, navY + 50, innerW, TOGGLE_ROW_H)) {
               ClientStateCache.updateServerSettings(!srv.allowCreativeFakePlayers);
               return true;
            }
            if (ClientStateCache.isServerComponentPresent() && UiHelper.hit(mx, my, ix, navY + 84, 96, 18)) {
               ClientStateCache.sendHello();
               return true;
            }
         }
         case "silence" -> {
            int innerW = cw - 16;
            ClientConfig.SilenceConfig sc = cfg.silence;
            int y = navY + 8;
            if (UiHelper.hit(mx, my, ix, y, innerW, 28)) {
               sc.master = !sc.master;
               ClientConfig.save();
               return true;
            }
            y += 33;
            int bw = (innerW - 6) / 3;
            if (UiHelper.hit(mx, my, ix, y, bw, 16)) {
               sc.silenceAll();
               ClientConfig.save();
               return true;
            }
            if (UiHelper.hit(mx, my, ix + bw + 3, y, bw, 16)) {
               sc.resetDefaults();
               ClientConfig.save();
               return true;
            }
            if (UiHelper.hit(mx, my, ix + (bw + 3) * 2, y, innerW - (bw + 3) * 2, 16)) {
               if (this.minecraft != null) {
                  this.minecraft.setScreen(new SilencedMessagesScreen(this));
               }
               return true;
            }
            y += 20;
            for (String key : SILENCE_KEYS) {
               if (!"error".equals(key) && sc.master && UiHelper.hit(mx, my, ix, y, innerW, 19)) {
                  sc.setCategory(key, !sc.types.getOrDefault(key, false));
                  ClientConfig.save();
                  return true;
               }
               y += 19;
            }
         }
      }
      return false;
   }

   private static String tabTitle(String key) {
      return switch (key) {
         case "general" -> "界面尺寸";
         case "modules" -> "功能模块";
         case "perms" -> "权限同步";
         case "silence" -> "消息静默";
         case "about" -> "关于模组";
         default -> "设置";
      };
   }

   @Override
   public void onClose() {
      if (this.minecraft != null) {
         this.minecraft.setScreen(this.parent);
      }
   }
}
