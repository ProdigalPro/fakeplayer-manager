package com.fakeplayermanager.client.gui;

import com.fakeplayermanager.FakePlayerManagerMod;
import com.fakeplayermanager.client.FakePlayerManagerClient;
import com.fakeplayermanager.client.config.ClientConfig;
import com.fakeplayermanager.client.config.ThemeManager;
import com.fakeplayermanager.client.state.ClientStateCache;
import com.fakeplayermanager.model.AuditEntry;
import com.fakeplayermanager.model.FakePlayerProfile;
import com.fakeplayermanager.model.FakeWorkflow;
import com.fakeplayermanager.model.FpmGson;
import com.fakeplayermanager.model.OnlineFakePlayerInfo;
import com.fakeplayermanager.model.QuickActionEntry;
import com.fakeplayermanager.model.WorkflowRuntimeStatus;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import com.fakeplayermanager.client.compat.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/**
 * Redesigned, streamlined, fully modular Main Command Hub ("假人综合管理中枢").
 * - Removed 3D fake player preview & quick action grid for a crisp, fast, uncluttered layout.
 * - Composed of independently toggleable modules:
 *   1) Dimension Filter & Sort Bar (moduleDimensionBar)
 *   2) Online & Saved Fake Player columns (core)
 *   3) Modular Right Overview Column (moduleControlPanel):
 *      - Workflow Studio Quick Control Card & Recent Audit Log Card
 *   4) Top Module Entry Buttons (moduleWorkflowStudio, moduleCarpetCommands)
 *   5) Bottom Batch Control Bar (moduleBatchBar)
 *   6) Two-level right-click context submenus (Detail modal, Category, Live Actions, Teleport)
 */
public class FakePlayerManagerScreen extends ResponsiveFpmScreen {
   private record CtxSubItem(String label, boolean enabled, boolean danger, boolean checked, Runnable action) {
   }

   private record CtxRootItem(String label, boolean enabled, boolean danger, Runnable action, List<CtxSubItem> children) {
   }
   private static final DateTimeFormatter SHORT_TIME = DateTimeFormatter.ofPattern("HH:mm").withZone(ZoneId.systemDefault());
   private static final DateTimeFormatter FULL_TIME = DateTimeFormatter.ofPattern("HH:mm:ss").withZone(ZoneId.systemDefault());
   private static final String[] SORT_KEYS = new String[]{"default", "id", "name", "dimension", "category"};
   private static final String[] SORT_LABELS = new String[]{"默认排序", "编号升序", "名称排序", "维度排序", "分类排序"};
   private static final String[] SORT_SHORT = new String[]{"默认", "编号", "名称", "维度", "分类"};

   private EditBox searchBox;
   private String searchQuery = "";
   private String dimFilter = "all";
   private String categoryFilter = "all";
   private int sortIndex = 0;
   private String selectedId = null;
   private boolean selectedIsOnline = true;
   private int onlineScroll = 0;
   private int savedScroll = 0;
   private int wfSummaryScroll = 0;
   private final UiHelper.Scrollbar onlineScrollbar = new UiHelper.Scrollbar();
   private final UiHelper.Scrollbar savedScrollbar = new UiHelper.Scrollbar();
   private final UiHelper.Scrollbar wfSummaryScrollbar = new UiHelper.Scrollbar();

   // Right-click two-level context menus
   private FakePlayerProfile savedContextProfile = null;
   private int savedContextX = 0;
   private int savedContextY = 0;
   private OnlineFakePlayerInfo onlineContextInfo = null;
   private int onlineContextX = 0;
   private int onlineContextY = 0;
   private int ctxHoveredRoot = -1;

   // Drag & drop state (saved -> online = summon, online -> saved = recall, saved up/down = reorder)
   private String dragSource = null;
   private String dragId = null;
   private String dragDisplay = null;
   private UUID dragUuid = null;
   private double dragStartX = 0.0;
   private double dragStartY = 0.0;
   private double dragCurX = 0.0;
   private double dragCurY = 0.0;
   private boolean draggingCard = false;

   private List<Component> pendingTooltip = null;
   private boolean initialRefreshRequested = false;

   public FakePlayerManagerScreen() {
      super(Component.literal("假人综合管理中枢"), 266, 272, 452, 412);
      String savedSort = ClientConfig.get().sortOrder;
      for (int i = 0; i < SORT_KEYS.length; i++) {
         if (SORT_KEYS[i].equals(savedSort)) {
            this.sortIndex = i;
            break;
         }
      }
   }

   public boolean hasRightPanel() {
      return ClientConfig.get().moduleControlPanel;
   }

   /**
    * JEI stays visible in both 2-column and 3-column layouts; narrower widths keep JEI sidebars unobstructed.
    */
   public boolean shouldShowJei() {
      return true;
   }

   @Override
   protected int getTargetCanvasW(int availW, float userScale) {
      String wMode = ClientConfig.normalizeWidthMode(ClientConfig.get().uiWidthMode);
      if (!this.hasRightPanel()) {
         return switch (wMode) {
            case "narrow" -> 272;
            case "wide" -> 336;
            default -> 298;
         };
      }
      return switch (wMode) {
         case "narrow" -> 366;
         case "wide" -> 442;
         default -> 396;
      };
   }

   @Override
   protected int getPreferredMinCanvasW() {
      return this.hasRightPanel() ? 360 : 266;
   }

   @Override
   protected int getPreferredMinCanvasH() {
      return this.hasRightPanel() ? 276 : 264;
   }

   @Override
   protected int getPreferredMaxCanvasH() {
      return this.hasRightPanel() ? 412 : 386;
   }

   @Override
   public boolean isPauseScreen() {
      return false;
   }

   private int topRefW(boolean wide) {
      return wide ? 28 : 26;
   }

   private int topSetW(boolean wide) {
      return wide ? 28 : 26;
   }

   private int topCmdW(boolean wide) {
      return wide ? 30 : 26;
   }

   private int topWfW(boolean wide) {
      return wide ? 36 : 30;
   }

   private int topAddW(boolean wide) {
      return wide ? 42 : 36;
   }

   private int computeTopButtonsTotalWidth(ClientConfig cfg, boolean wide) {
      int w = this.topRefW(wide) + 3 + this.topSetW(wide) + 3; // 刷新 + 设置
      if (cfg.moduleCarpetCommands) {
         w += this.topCmdW(wide) + 3;
      }
      if (cfg.moduleWorkflowStudio) {
         w += this.topWfW(wide) + 3;
      }
      w += this.topAddW(wide) + 8; // + 新增 + right margin
      return w;
   }

   @Override
   protected void initScaledWidgets() {
      ClientConfig cfg = ClientConfig.get();
      boolean wide = this.hasRightPanel();
      int rightUsed = this.computeTopButtonsTotalWidth(cfg, wide);
      int searchW = Math.max(66, Math.min(138, this.canvasW - rightUsed - 16));
      this.searchBox = new EditBox(this.font, 8, 27, searchW, 16, Component.literal("搜索: 名称 / 编号"));
      this.searchBox.setHint(Component.literal("搜索名称/编号..."));
      this.searchBox.setValue(this.searchQuery);
      this.searchBox.setResponder(v -> {
         this.searchQuery = v;
         this.onlineScroll = 0;
         this.savedScroll = 0;
      });
      this.addRenderableWidget(this.searchBox);

      if (!this.initialRefreshRequested) {
         this.initialRefreshRequested = true;
         ClientStateCache.sendPlayerAction("refresh", "", "");
      }
   }

   private boolean hasAnyContextMenu() {
      return this.savedContextProfile != null || this.onlineContextInfo != null;
   }

   private void closeAllContextMenus() {
      this.savedContextProfile = null;
      this.onlineContextInfo = null;
      this.ctxHoveredRoot = -1;
   }

   private void clearDragState() {
      this.dragSource = null;
      this.dragId = null;
      this.dragDisplay = null;
      this.dragUuid = null;
      this.draggingCard = false;
   }

   private boolean isAnyScrollbarDragging() {
      return this.onlineScrollbar.isDragging() || this.savedScrollbar.isDragging() || this.wfSummaryScrollbar.isDragging();
   }

   private int bodyTopY() {
      ClientConfig cfg = ClientConfig.get();
      int y = 48;
      if (cfg.moduleDimensionBar) {
         y += 19;
      }
      if (cfg.moduleCategoryBar) {
         y += 19;
      }
      return y;
   }

   private int col1W() {
      if (!this.hasRightPanel()) {
         return (this.canvasW - 22) / 2;
      }
      return Math.max(118, Math.min(156, (int)((float)this.canvasW * 0.328F)));
   }

   private int col2W() {
      if (!this.hasRightPanel()) {
         return this.canvasW - 22 - this.col1W();
      }
      return Math.max(118, Math.min(156, (int)((float)this.canvasW * 0.328F)));
   }

   private static final String CAT_HIDDEN = "__hidden__";

   private boolean isHiddenFake(String fakeId) {
      return ClientConfig.get().isFakeHidden(fakeId);
   }

   private boolean matchesCategoryFilter(String fakeId, String rawCategory) {
      if (!ClientConfig.get().moduleCategoryBar) {
         return true;
      }
      boolean hidden = this.isHiddenFake(fakeId);
      if (CAT_HIDDEN.equals(this.categoryFilter)) {
         return hidden;
      }
      if (hidden) {
         return false;
      }
      if ("all".equals(this.categoryFilter)) {
         return true;
      }
      String cat = rawCategory != null ? rawCategory.trim() : "";
      if ("__uncategorized__".equals(this.categoryFilter)) {
         return cat.isEmpty();
      }
      return cat.equalsIgnoreCase(this.categoryFilter);
   }

   private List<OnlineFakePlayerInfo> filteredOnline() {
      String q = this.searchQuery.trim().toLowerCase(Locale.ROOT);
      List<OnlineFakePlayerInfo> out = new ArrayList<>();
      for (OnlineFakePlayerInfo o : ClientStateCache.getOnlineFakePlayers()) {
         if (("all".equals(this.dimFilter) || this.dimFilter.equals(o.dimension))
            && this.matchesCategoryFilter(o.id, o.category)
            && (q.isEmpty() || this.matchesQuery(o.id, o.getDisplayResolved(), o.category, o.numericId, q))) {
            out.add(o);
         }
      }
      this.sortOnline(out);
      return out;
   }

   private List<FakePlayerProfile> filteredSaved() {
      String q = this.searchQuery.trim().toLowerCase(Locale.ROOT);
      List<FakePlayerProfile> out = new ArrayList<>();
      for (FakePlayerProfile p : ClientStateCache.getProfiles()) {
         if (("all".equals(this.dimFilter) || this.dimFilter.equals(p.dimension))
            && this.matchesCategoryFilter(p.id, p.category)
            && (q.isEmpty() || this.matchesQuery(p.id, p.getDisplayResolved(), p.category, p.numericId, q))) {
            out.add(p);
         }
      }
      this.sortSaved(out);
      return out;
   }

   private boolean matchesQuery(String id, String display, String category, int numId, String q) {
      return (id != null && id.toLowerCase(Locale.ROOT).contains(q))
         || (display != null && display.toLowerCase(Locale.ROOT).contains(q))
         || (category != null && category.toLowerCase(Locale.ROOT).contains(q))
         || ("#" + numId).contains(q);
   }

   private void sortOnline(List<OnlineFakePlayerInfo> list) {
      switch (SORT_KEYS[this.sortIndex]) {
         case "id" -> list.sort(Comparator.comparingInt(a -> a.numericId));
         case "name" -> list.sort(Comparator.comparing(OnlineFakePlayerInfo::getDisplayResolved, String.CASE_INSENSITIVE_ORDER));
         case "dimension" -> list.sort(Comparator.comparing(a -> a.dimension == null ? "" : a.dimension));
         case "category" -> list.sort(Comparator.comparing(OnlineFakePlayerInfo::getCategoryDisplay, String.CASE_INSENSITIVE_ORDER));
      }
   }

   private void sortSaved(List<FakePlayerProfile> list) {
      switch (SORT_KEYS[this.sortIndex]) {
         case "id" -> list.sort(Comparator.comparingInt(a -> a.numericId));
         case "name" -> list.sort(Comparator.comparing(FakePlayerProfile::getDisplayResolved, String.CASE_INSENSITIVE_ORDER));
         case "dimension" -> list.sort(Comparator.comparing(a -> a.dimension == null ? "" : a.dimension));
         case "category" -> list.sort(Comparator.comparing(FakePlayerProfile::getCategoryDisplay, String.CASE_INSENSITIVE_ORDER));
      }
   }

   private Map<String, Integer> countByCategory() {
      Map<String, Integer> map = new HashMap<>();
      Set<String> seen = new HashSet<>();
      for (OnlineFakePlayerInfo o : ClientStateCache.getOnlineFakePlayers()) {
         if (this.isHiddenFake(o.id)) {
            map.merge(CAT_HIDDEN, 1, Integer::sum);
         } else {
            String key = o.getCategoryTrimmed().isEmpty() ? "__uncategorized__" : o.getCategoryTrimmed();
            map.merge(key, 1, Integer::sum);
         }
         if (o.id != null) {
            seen.add(o.id.toLowerCase(Locale.ROOT));
         }
      }
      for (FakePlayerProfile p : ClientStateCache.getProfiles()) {
         if (p.id == null || !seen.contains(p.id.toLowerCase(Locale.ROOT))) {
            if (this.isHiddenFake(p.id)) {
               map.merge(CAT_HIDDEN, 1, Integer::sum);
            } else {
               String key = p.getCategoryTrimmed().isEmpty() ? "__uncategorized__" : p.getCategoryTrimmed();
               map.merge(key, 1, Integer::sum);
            }
         }
      }
      return map;
   }

   private List<String> collectPlayerCustomCategories() {
      Set<String> set = new HashSet<>();
      for (OnlineFakePlayerInfo o : ClientStateCache.getOnlineFakePlayers()) {
         String c = o.getCategoryTrimmed();
         if (!c.isEmpty()) set.add(c);
      }
      for (FakePlayerProfile p : ClientStateCache.getProfiles()) {
         String c = p.getCategoryTrimmed();
         if (!c.isEmpty()) set.add(c);
      }
      List<String> list = new ArrayList<>(set);
      list.sort(String.CASE_INSENSITIVE_ORDER);
      return list;
   }

   private List<String> visibleCategoryFilters() {
      Map<String, Integer> counts = this.countByCategory();
      List<String> cats = new ArrayList<>();
      cats.add("all");
      List<String> custom = new ArrayList<>();
      for (String key : counts.keySet()) {
         if (!"__uncategorized__".equals(key) && !CAT_HIDDEN.equals(key)) {
            custom.add(key);
         }
      }
      custom.sort(String.CASE_INSENSITIVE_ORDER);
      cats.addAll(custom);
      if (counts.getOrDefault("__uncategorized__", 0) > 0) {
         cats.add("__uncategorized__");
      }
      if (!"all".equals(this.categoryFilter) && !CAT_HIDDEN.equals(this.categoryFilter) && !cats.contains(this.categoryFilter)) {
         this.categoryFilter = "all";
      }
      return cats;
   }

   private List<String> visibleDimensionFilters() {
      Map<String, Integer> counts = this.countByDimension();
      List<String> dims = new ArrayList<>();
      dims.add("all");
      dims.add("minecraft:overworld");
      dims.add("minecraft:the_nether");
      dims.add("minecraft:the_end");
      for (String d : ClientStateCache.getDimensions()) {
         if (!dims.contains(d) && counts.getOrDefault(d, 0) > 0) {
            dims.add(d);
         }
      }
      return dims;
   }

   private Map<String, Integer> countByDimension() {
      Map<String, Integer> map = new HashMap<>();
      Set<String> seen = new HashSet<>();
      boolean filterHidden = ClientConfig.get().moduleCategoryBar;
      boolean wantHidden = CAT_HIDDEN.equals(this.categoryFilter);
      for (OnlineFakePlayerInfo o : ClientStateCache.getOnlineFakePlayers()) {
         if (!filterHidden || this.isHiddenFake(o.id) == wantHidden) {
            map.merge(o.dimension, 1, Integer::sum);
         }
         if (o.id != null) {
            seen.add(o.id.toLowerCase(Locale.ROOT));
         }
      }
      for (FakePlayerProfile p : ClientStateCache.getProfiles()) {
         if (p.id == null || !seen.contains(p.id.toLowerCase(Locale.ROOT))) {
            if (!filterHidden || this.isHiddenFake(p.id) == wantHidden) {
               map.merge(p.dimension, 1, Integer::sum);
            }
         }
      }
      return map;
   }

   @Override
   protected void renderScaled(GuiGraphics g, int mouseX, int mouseY, float delta) {
      ThemeManager.Theme theme = ThemeManager.current();
      ClientConfig cfg = ClientConfig.get();
      boolean carpetOk = ClientStateCache.isCarpetPresent();
      boolean serverOk = ClientStateCache.isServerComponentPresent();
      boolean canOperate = ClientStateCache.canOperateFakePlayers();
      boolean showRight = this.hasRightPanel();
      boolean allowHover = !this.hasAnyContextMenu() && !this.draggingCard && !this.isAnyScrollbarDragging();
      this.pendingTooltip = null;

      List<OnlineFakePlayerInfo> allOnline = ClientStateCache.getOnlineFakePlayers();
      List<FakePlayerProfile> allSaved = ClientStateCache.getProfiles();

      UiHelper.drawWindow(g, 0, 0, this.canvasW, this.canvasH, theme);
      UiHelper.drawHeader(g, 1, 1, this.canvasW - 2, 23, theme);

      UiHelper.drawAnimatedHubIcon(g, 7, 4, 15);
      String headerTitle = "假人中枢";
      g.drawString(this.font, headerTitle, 25, 8, theme.text(), false);
      int syncX = 25 + this.font.width(headerTitle) + 6;

      int modeBtnW = 46;
      int modeBtnX = this.canvasW - modeBtnW - 8;
      boolean modeHov = allowHover && UiHelper.hit((double)mouseX, (double)mouseY, modeBtnX, 4, modeBtnW, 16);
      UiHelper.drawButton(
         g, this.font, modeBtnX, 4, modeBtnW, 16, showRight ? "双栏" : "侧栏",
         theme.panelAlt(), modeHov ? theme.accent() : theme.border(), theme.text(), modeHov, false
      );
      if (modeHov) {
         this.pendingTooltip = UiHelper.buildCommandTooltip(
            showRight ? "切换极简双栏模式" : "展开右侧信息侧栏",
            "",
            showRight ? "隐藏右侧信息栏并进一步收窄窗口，为 JEI 留出更宽空间" : "展开右侧栏（自动工坊速览与最近操作日志）"
         );
      }

      String statusSummary = FakePlayerManagerMod.versionMismatchMessage != null
         ? "版本不匹配"
         : (!carpetOk ? "未装Carpet" : ("在场" + allOnline.size() + " · 存档" + allSaved.size()));
      int statusCol = (FakePlayerManagerMod.versionMismatchMessage != null || !carpetOk) ? theme.danger() : (serverOk ? theme.accent() : theme.muted());
      if (modeBtnX - syncX > 36) {
         g.drawString(this.font, UiHelper.truncate(this.font, statusSummary, modeBtnX - syncX - 6), syncX, 8, statusCol, false);
      }

      // Row 1 (y = 27): Search + Compact Navigation Buttons
      int btnY = 27;
      int curX = this.canvasW - 8;

      int refW = this.topRefW(showRight);
      int refX = curX - refW;
      boolean refHov = allowHover && UiHelper.hit((double)mouseX, (double)mouseY, refX, btnY, refW, 16);
      UiHelper.drawButton(g, this.font, refX, btnY, refW, 16, "刷新", theme.panelAlt(), theme.border(), theme.text(), refHov, false);
      if (refHov) {
         this.pendingTooltip = UiHelper.buildCommandTooltip("刷新同步", "", "从服务端重新同步假人、工作流与地毯规则状态");
      }
      curX = refX - 3;

      int setW = this.topSetW(showRight);
      int setX = curX - setW;
      boolean setHov = allowHover && UiHelper.hit((double)mouseX, (double)mouseY, setX, btnY, setW, 16);
      UiHelper.drawButton(g, this.font, setX, btnY, setW, 16, "设置", theme.panelAlt(), theme.border(), theme.text(), setHov, false);
      if (setHov) {
         this.pendingTooltip = UiHelper.buildCommandTooltip("设置与模块开关", "", "调整尺寸、宽度、配色、静默消息及功能模块");
      }
      curX = setX - 3;

      if (cfg.moduleCarpetCommands) {
         int cmdW = this.topCmdW(showRight);
         int cmdX = curX - cmdW;
         boolean cmdHov = allowHover && UiHelper.hit((double)mouseX, (double)mouseY, cmdX, btnY, cmdW, 16);
         UiHelper.drawButton(g, this.font, cmdX, btnY, cmdW, 16, "指令",
            theme.panelAlt(), cmdHov ? theme.accent() : theme.border(), theme.text(), cmdHov, false);
         if (cmdHov) {
            this.pendingTooltip = UiHelper.buildCommandTooltip("地毯指令中心", "/carpet <规则> true", "管理已安装地毯的核心必开、工坊工作、驻留防护与性能定位规则");
         }
         curX = cmdX - 3;
      }

      if (cfg.moduleWorkflowStudio) {
         int wfW = this.topWfW(showRight);
         int wfX = curX - wfW;
         int activeWf = ClientStateCache.getActiveWorkflowCount();
         boolean wfHov = allowHover && UiHelper.hit((double)mouseX, (double)mouseY, wfX, btnY, wfW, 16);
         String wfLbl = activeWf > 0 ? "●工坊" : "工坊";
         UiHelper.drawSelectableButton(g, this.font, wfX, btnY, wfW, 16, wfLbl, theme.gold(), activeWf > 0, wfHov, false);
         if (wfHov) {
            this.pendingTooltip = UiHelper.buildCommandTooltip(
               "假人自动工坊",
               activeWf > 0 ? ("当前 " + activeWf + " 个工作流运行中") : "可视化拖拽流程编排",
               "自定义开关机工作流、独立红石检测、动作清理与定时运行"
            );
         }
         curX = wfX - 3;
      }

      int addW = this.topAddW(showRight);
      int addX = curX - addW;
      boolean addHov = allowHover && UiHelper.hit((double)mouseX, (double)mouseY, addX, btnY, addW, 16);
      UiHelper.drawPrimaryButton(g, this.font, addX, btnY, addW, 16, "+ 新增", theme.accent(), addHov, !serverOk);
      if (addHov) {
         this.pendingTooltip = UiHelper.buildCommandTooltip("新增假人", "", "创建新假人档案并支持立即派遣");
      }

      // Module: Dimension Filter & Sort Bar
      if (cfg.moduleDimensionBar) {
         int dimY = 48;
         g.fill(1, dimY - 2, this.canvasW - 1, dimY + 17, theme.panel());
         g.fill(1, dimY + 16, this.canvasW - 1, dimY + 17, theme.border());
         g.drawString(this.font, "维度", 8, dimY + 4, theme.muted(), false);
         Map<String, Integer> dimCounts = this.countByDimension();
         int dx = 32;
         int sortW = 46;
         int maxDimRight = this.canvasW - sortW - 14;

         for (String d : this.visibleDimensionFilters()) {
            String label = "all".equals(d) ? "全部" : FakePlayerProfile.formatDimensionName(d) + dimCounts.getOrDefault(d, 0);
            int dw = this.font.width(label) + 9;
            if (dx + dw > maxDimRight) {
               break;
            }
            boolean active = this.dimFilter.equals(d);
            boolean dHov = allowHover && UiHelper.hit((double)mouseX, (double)mouseY, dx, dimY, dw, 14);
            UiHelper.drawSelectableButton(g, this.font, dx, dimY, dw, 14, label, theme.accent(), active, dHov, false);
            dx += dw + 2;
         }

         boolean sortHov = allowHover && UiHelper.hit((double)mouseX, (double)mouseY, this.canvasW - sortW - 8, dimY, sortW, 14);
         UiHelper.drawButton(
            g, this.font, this.canvasW - sortW - 8, dimY, sortW, 14, SORT_SHORT[this.sortIndex],
            theme.panelAlt(), theme.border(), theme.text(), sortHov, false
         );
         if (sortHov) {
            this.pendingTooltip = UiHelper.buildCommandTooltip("切换列表排序", "当前：" + SORT_LABELS[this.sortIndex], "默认排序支持在存档栏上下拖拽调序");
         }
      }

      // Module: Custom Category Filter Bar + Pinned Standalone Hidden Category
      if (cfg.moduleCategoryBar) {
         int catY = cfg.moduleDimensionBar ? 67 : 48;
         g.fill(1, catY - 2, this.canvasW - 1, catY + 17, theme.panel());
         g.fill(1, catY + 16, this.canvasW - 1, catY + 17, theme.border());
         g.drawString(this.font, "分类", 8, catY + 4, theme.gold(), false);
         Map<String, Integer> catCounts = this.countByCategory();
         List<String> cats = this.visibleCategoryFilters();

         int hiddenCount = catCounts.getOrDefault(CAT_HIDDEN, 0);
         String hiddenLabel = hiddenCount > 0 ? ("隐藏" + hiddenCount) : "隐藏";
         int hiddenW = this.font.width(hiddenLabel) + 9;
         int hiddenX = this.canvasW - 8 - hiddenW;

         int cx = 32;
         int maxCatRight = hiddenX - 4;
         for (String c : cats) {
            String label = "all".equals(c) ? "全部"
               : ("__uncategorized__".equals(c) ? "未分类" + catCounts.getOrDefault(c, 0) : c + catCounts.getOrDefault(c, 0));
            int cw = this.font.width(label) + 9;
            if (cx + cw > maxCatRight) {
               break;
            }
            boolean active = this.categoryFilter.equals(c);
            boolean cHov = allowHover && UiHelper.hit((double)mouseX, (double)mouseY, cx, catY, cw, 14);
            UiHelper.drawSelectableButton(g, this.font, cx, catY, cw, 14, label, theme.gold(), active, cHov, false);
            if (cHov) {
               this.pendingTooltip = UiHelper.buildCommandTooltip(
                  "自定义分类筛选",
                  "",
                  "all".equals(c) ? "显示所有未隐藏的假人" : "筛选「" + ("__uncategorized__".equals(c) ? "未分类" : c) + "」假人（右键假人设置分类）"
               );
            }
            cx += cw + 2;
         }
         if (cats.size() <= 2 && maxCatRight - cx > 68) {
            g.drawString(this.font, "右键假人设分类", cx + 4, catY + 4, theme.muted(), false);
         }

         boolean hidActive = CAT_HIDDEN.equals(this.categoryFilter);
         boolean hidHov = allowHover && UiHelper.hit((double)mouseX, (double)mouseY, hiddenX, catY, hiddenW, 14);
         UiHelper.drawSelectableButton(g, this.font, hiddenX, catY, hiddenW, 14, hiddenLabel, theme.muted(), hidActive, hidHov, false);
         if (hidHov) {
            this.pendingTooltip = UiHelper.buildCommandTooltip(
               "隐藏假人分类（独立）",
               hiddenCount > 0 ? ("已隐藏 " + hiddenCount + " 个假人") : "暂无隐藏假人",
               "隐藏的假人仅在此处可见，不影响自动工坊使用（右键假人可隐藏或取消隐藏）"
            );
         }
      }

      // Main Body
      int bodyY = this.bodyTopY();
      int footerH = 23;
      int bodyH = this.canvasH - bodyY - footerH - 4;
      int c1W = this.col1W();
      int c2W = this.col2W();
      int col1X = 8;
      int col2X = col1X + c1W + 6;

      List<OnlineFakePlayerInfo> onlineList = this.filteredOnline();
      List<FakePlayerProfile> savedList = this.filteredSaved();
      this.ensureValidSelection(onlineList, savedList);

      this.drawOnlineColumn(g, col1X, bodyY, c1W, bodyH, onlineList, savedList, mouseX, mouseY, theme, serverOk, canOperate);
      this.drawSavedColumn(g, col2X, bodyY, c2W, bodyH, savedList, onlineList, mouseX, mouseY, theme, canOperate);

      if (showRight) {
         int col3X = col2X + c2W + 6;
         int c3W = this.canvasW - col3X - 8;
         this.drawModularOverviewColumn(g, col3X, bodyY, c3W, bodyH, onlineList, savedList, mouseX, mouseY, theme, cfg, serverOk, canOperate);
      }

      // Footer
      int fy = this.canvasH - footerH;
      g.fill(1, fy, this.canvasW - 1, this.canvasH - 1, theme.panel());
      g.fill(1, fy, this.canvasW - 1, fy + 1, theme.border());

      boolean showBatch = cfg.moduleBatchBar && this.canvasW >= 260;
      int bw = 36;
      int gap = 3;
      int batchReserve = showBatch ? (bw * 3 + gap * 2 + 16) : 12;
      int maxBannerW = Math.max(36, this.canvasW - batchReserve - 10);
      String banner = ClientStateCache.getActiveBannerMessage();
      if (!banner.isEmpty()) {
         g.drawString(this.font, UiHelper.truncate(this.font, banner, maxBannerW), 8, fy + 8,
            ClientStateCache.isActiveBannerError() ? theme.danger() : theme.text(), false);
      } else {
         String hint = "悬停看详情 · 拖拽派遣/召回 · 右键菜单";
         g.drawString(this.font, UiHelper.truncate(this.font, hint, maxBannerW), 8, fy + 8, theme.muted(), false);
      }

      if (showBatch) {
         int xStop = this.canvasW - bw - 8;
         int xRecall = xStop - bw - gap;
         int xDeploy = xRecall - bw - gap;

         boolean hovDeployAll = allowHover && UiHelper.hit((double)mouseX, (double)mouseY, xDeploy, fy + 4, bw, 16);
         UiHelper.drawButton(g, this.font, xDeploy, fy + 4, bw, 16, "全派",
            theme.panelAlt(), hovDeployAll ? theme.accent() : theme.border(), theme.text(), hovDeployAll, !canOperate || !serverOk);
         if (hovDeployAll) {
            this.pendingTooltip = UiHelper.buildCommandTooltip("全部派遣", "", "按档案坐标一次性派遣所有未在场的已存档假人");
         }

         boolean hovRecallAll = allowHover && UiHelper.hit((double)mouseX, (double)mouseY, xRecall, fy + 4, bw, 16);
         UiHelper.drawButton(g, this.font, xRecall, fy + 4, bw, 16, "全召",
            theme.panelAlt(), hovRecallAll ? theme.danger() : theme.border(), hovRecallAll ? theme.danger() : theme.text(), hovRecallAll, !canOperate);
         if (hovRecallAll) {
            this.pendingTooltip = UiHelper.buildCommandTooltip("全部召回", "", "下线移除当前所有在场假人");
         }

         boolean hovStopAll = allowHover && UiHelper.hit((double)mouseX, (double)mouseY, xStop, fy + 4, bw, 16);
         UiHelper.drawButton(g, this.font, xStop, fy + 4, bw, 16, "全停",
            theme.panelAlt(), theme.border(), theme.text(), hovStopAll, !canOperate);
         if (hovStopAll) {
            this.pendingTooltip = UiHelper.buildCommandTooltip("全部中止动作", "", "停止当前所有在场假人正在执行的动作");
         }
      }
   }

   @Override
   protected void renderUnscaledOverlay(GuiGraphics g, int screenMouseX, int screenMouseY, float delta) {
      ThemeManager.Theme theme = ThemeManager.current();
      int vmx = (int)Math.round(this.toVirtualX((double)screenMouseX));
      int vmy = (int)Math.round(this.toVirtualY((double)screenMouseY));

      if (this.draggingCard && this.dragId != null) {
         g.nextStratum();
         g.pose().pushMatrix();
         g.pose().translate((float)this.offsetX, (float)this.offsetY);
         if (this.uiScale != 1.0F) {
            g.pose().scale(this.uiScale, this.uiScale);
         }
         int gw = 112;
         int gh = 26;
         int gx = (int)this.dragCurX - gw / 2;
         int gy = (int)this.dragCurY - gh / 2;
         UiHelper.drawRoundedBox(g, gx, gy, gw, gh, 6, theme.bg(), theme.accent());
         UiHelper.drawPlayerHead(g, this.dragUuid, this.dragId, gx + 5, gy + 5, 16);
         g.drawString(this.font, UiHelper.truncate(this.font, this.dragDisplay != null ? this.dragDisplay : this.dragId, gw - 28), gx + 25, gy + 9, theme.text(), false);
         g.pose().popMatrix();
      }

      if (this.hasAnyContextMenu()) {
         g.nextStratum();
         g.pose().pushMatrix();
         g.pose().translate((float)this.offsetX, (float)this.offsetY);
         if (this.uiScale != 1.0F) {
            g.pose().scale(this.uiScale, this.uiScale);
         }
         if (this.savedContextProfile != null) {
            this.drawTwoLevelContextMenu(g, this.savedContextX, this.savedContextY, this.buildSavedContextItems(this.savedContextProfile), vmx, vmy, theme);
         } else if (this.onlineContextInfo != null) {
            this.drawTwoLevelContextMenu(g, this.onlineContextX, this.onlineContextY, this.buildOnlineContextItems(this.onlineContextInfo), vmx, vmy, theme);
         }
         g.pose().popMatrix();
      } else if (this.pendingTooltip != null && !this.draggingCard) {
         g.setComponentTooltipForNextFrame(this.font, this.pendingTooltip, screenMouseX, screenMouseY);
      }
   }

   private List<Component> buildOnlineCardTooltip(OnlineFakePlayerInfo info) {
      List<Component> lines = new ArrayList<>();
      lines.add(Component.literal(info.getDisplayResolved() + " (" + info.id + ")" + (info.numericId > 0 ? " #" + info.numericId : ""))
         .withStyle(ChatFormatting.WHITE, ChatFormatting.BOLD));
      String cat = info.getCategoryTrimmed();
      lines.add(Component.literal("在场 · " + FakePlayerProfile.formatDimensionName(info.dimension) + (cat.isEmpty() ? "" : " · [" + cat + "]"))
         .withStyle(ChatFormatting.AQUA));
      lines.add(Component.literal("坐标: " + info.formatCoords()).withStyle(ChatFormatting.GRAY));
      lines.add(Component.literal(String.format(Locale.ROOT, "生命 %.0f/%.0f · 饱食 %d/20", info.health, Math.max(1.0F, info.maxHealth), info.food))
         .withStyle(ChatFormatting.WHITE));
      if (info.activeAction != null && !info.activeAction.isBlank() && !"空闲".equals(info.activeAction)) {
         lines.add(Component.literal("动作: " + info.activeAction).withStyle(ChatFormatting.GOLD));
      }
      lines.add(Component.literal("拖拽至右栏召回 · 右键打开功能菜单").withStyle(ChatFormatting.DARK_GRAY));
      return lines;
   }

   private List<Component> buildSavedCardTooltip(FakePlayerProfile prof, boolean isPresent) {
      List<Component> lines = new ArrayList<>();
      lines.add(Component.literal(prof.getDisplayResolved() + " (" + prof.id + ") #" + prof.numericId)
         .withStyle(ChatFormatting.WHITE, ChatFormatting.BOLD));
      String cat = prof.getCategoryTrimmed();
      lines.add(Component.literal((isPresent ? "在场" : "休眠") + " · " + FakePlayerProfile.formatDimensionName(prof.dimension)
         + " · " + FakePlayerProfile.formatGameModeName(prof.gameMode) + (cat.isEmpty() ? "" : " · [" + cat + "]"))
         .withStyle(isPresent ? ChatFormatting.AQUA : ChatFormatting.GRAY));
      lines.add(Component.literal("坐标: " + prof.formatCoords() + " · " + prof.formatFacing()).withStyle(ChatFormatting.GRAY));
      if (prof.note != null && !prof.note.isBlank()) {
         lines.add(Component.literal("备注: " + prof.note).withStyle(ChatFormatting.WHITE));
      }
      lines.add(Component.literal("拖拽至左栏派遣 · 上下拖拽排序 · 右键菜单").withStyle(ChatFormatting.DARK_GRAY));
      return lines;
   }

   private void drawOnlineColumn(
      GuiGraphics g, int x, int y, int w, int h,
      List<OnlineFakePlayerInfo> list, List<FakePlayerProfile> savedList,
      int mx, int my, ThemeManager.Theme theme, boolean serverOk, boolean canOperate
   ) {
      boolean isDropTarget = this.draggingCard && "saved".equals(this.dragSource) && UiHelper.hit(this.dragCurX, this.dragCurY, x, y, w, h);
      UiHelper.drawPanel(g, x, y, w, h, theme.panel(), isDropTarget ? theme.accent() : theme.border());
      g.drawString(this.font, "■ 在场 (" + list.size() + ")", x + 6, y + 6, theme.accent(), false);

      int listY = y + 19;
      int listH = h - 22;
      int cardH = 36;
      int visible = Math.max(1, listH / cardH);
      this.onlineScroll = Math.max(0, Math.min(this.onlineScroll, Math.max(0, list.size() - visible)));
      boolean allowHover = !this.hasAnyContextMenu() && !this.draggingCard && !this.isAnyScrollbarDragging();

      if (list.isEmpty()) {
         UiHelper.drawCenteredText(g, this.font, isDropTarget ? "松开立即派遣" : "无在场假人", x, listY, w, listH, isDropTarget ? theme.accent() : theme.muted());
         this.onlineScrollbar.render(g, x + w - 2, listY, listH, 0, visible, visible, mx, my, false, theme);
      } else {
         boolean hasScroll = list.size() > visible;
         int rightPad = hasScroll ? 10 : 4;
         int cardW = w - 4 - rightPad;
         g.enableScissor(x + 1, listY, x + w - rightPad, y + h - 1);
         for (int i = this.onlineScroll; i < Math.min(list.size(), this.onlineScroll + visible + 1); i++) {
            OnlineFakePlayerInfo info = list.get(i);
            int cy = listY + (i - this.onlineScroll) * cardH;
            boolean sel = this.selectedIsOnline && info.id.equalsIgnoreCase(this.selectedId);
            boolean inBounds = allowHover && my >= listY && my < y + h - 1 && mx < x + w - rightPad;
            boolean hov = inBounds && UiHelper.hit((double)mx, (double)my, x + 4, cy, cardW, cardH - 4);
            UiHelper.drawCard(g, x + 4, cy, cardW, cardH - 4, sel, hov, theme);
            UiHelper.drawPlayerHead(g, UiHelper.parseUuidOrNull(info.uuid), info.id, x + 8, cy + 7, 16);

            String catTag = (ClientConfig.get().moduleCategoryBar && !info.getCategoryTrimmed().isEmpty() && cardW >= 140)
               ? ("[" + info.getCategoryTrimmed() + "] ") : "";
            g.drawString(this.font, UiHelper.truncate(this.font, catTag + info.getDisplayResolved(), Math.max(30, cardW - 30)), x + 28, cy + 4, theme.text(), false);

            int btnRight = x + 4 + cardW - 4;
            boolean hasSaved = this.findSaved(savedList, info.id) != null;
            int saveW = 20;
            int recallW = 24;
            int saveX = btnRight - saveW;
            int recallX = saveX - 2 - recallW;

            int subMaxW = recallX - (x + 28) - 4;
            if (subMaxW >= 20) {
               g.drawString(this.font, UiHelper.truncate(this.font, info.id, subMaxW), x + 28, cy + 17, theme.muted(), false);
            }

            boolean recallHov = inBounds && UiHelper.hit((double)mx, (double)my, recallX, cy + 15, recallW, 14);
            UiHelper.drawButton(g, this.font, recallX, cy + 15, recallW, 14, "召回",
               theme.panelAlt(), recallHov && canOperate ? theme.danger() : theme.border(),
               recallHov && canOperate ? theme.danger() : theme.text(), recallHov, !canOperate);

            boolean saveHov = inBounds && UiHelper.hit((double)mx, (double)my, saveX, cy + 15, saveW, 14);
            UiHelper.drawButton(g, this.font, saveX, cy + 15, saveW, 14, hasSaved ? "覆" : "存",
               theme.panelAlt(), theme.border(), theme.text(), saveHov, !serverOk);

            if (recallHov) {
               this.pendingTooltip = UiHelper.buildCommandTooltip("召回假人", "/player " + info.id + " kill", "下线移除该在场假人");
            } else if (saveHov) {
               this.pendingTooltip = UiHelper.buildCommandTooltip(hasSaved ? "覆盖已存档案" : "保存为档案", "", "保存当前在场假人的坐标、朝向与维度");
            } else if (hov) {
               this.pendingTooltip = this.buildOnlineCardTooltip(info);
            }
         }
         g.disableScissor();
         this.onlineScrollbar.render(g, x + w - 2, listY, listH, this.onlineScroll, visible, list.size(), mx, my, !this.hasAnyContextMenu() && !this.draggingCard, theme);
      }

      if (isDropTarget) {
         g.fill(x + 2, y + h - 18, x + w - 2, y + h - 2, UiHelper.withAlpha(theme.accent(), 220));
         UiHelper.drawCenteredText(g, this.font, "松开派遣: " + this.dragDisplay, x + 2, y + h - 18, w - 4, 16, UiHelper.contrastTextOn(theme.accent()));
      }
   }

   private void drawSavedColumn(
      GuiGraphics g, int x, int y, int w, int h,
      List<FakePlayerProfile> list, List<OnlineFakePlayerInfo> onlineList,
      int mx, int my, ThemeManager.Theme theme, boolean canOperate
   ) {
      boolean isRecallDrop = this.draggingCard && "online".equals(this.dragSource) && UiHelper.hit(this.dragCurX, this.dragCurY, x, y, w, h);
      boolean isReorderDrop = this.draggingCard && "saved".equals(this.dragSource) && UiHelper.hit(this.dragCurX, this.dragCurY, x, y, w, h);
      int bdr = isRecallDrop ? theme.danger() : (isReorderDrop ? theme.accent() : theme.border());
      UiHelper.drawPanel(g, x, y, w, h, theme.panel(), bdr);
      g.drawString(this.font, "□ 存档 (" + list.size() + ")", x + 6, y + 6, theme.gold(), false);

      int listY = y + 19;
      int listH = h - 22;
      int cardH = 36;
      int visible = Math.max(1, listH / cardH);
      this.savedScroll = Math.max(0, Math.min(this.savedScroll, Math.max(0, list.size() - visible)));
      boolean allowHover = !this.hasAnyContextMenu() && !this.draggingCard && !this.isAnyScrollbarDragging();

      if (list.isEmpty()) {
         UiHelper.drawCenteredText(g, this.font, isRecallDrop ? "松开召回假人" : "暂无档案", x, listY, w, listH, isRecallDrop ? theme.danger() : theme.muted());
         this.savedScrollbar.render(g, x + w - 2, listY, listH, 0, visible, visible, mx, my, false, theme);
      } else {
         boolean hasScroll = list.size() > visible;
         int rightPad = hasScroll ? 10 : 4;
         int cardW = w - 4 - rightPad;
         g.enableScissor(x + 1, listY, x + w - rightPad, y + h - 1);
         for (int i = this.savedScroll; i < Math.min(list.size(), this.savedScroll + visible + 1); i++) {
            FakePlayerProfile prof = list.get(i);
            int cy = listY + (i - this.savedScroll) * cardH;
            boolean sel = !this.selectedIsOnline && prof.id.equalsIgnoreCase(this.selectedId);
            boolean isPresent = this.findOnline(onlineList, prof.id) != null;
            boolean inBounds = allowHover && my >= listY && my < y + h - 1 && mx < x + w - rightPad;
            boolean hov = inBounds && UiHelper.hit((double)mx, (double)my, x + 4, cy, cardW, cardH - 4);
            UiHelper.drawCard(g, x + 4, cy, cardW, cardH - 4, sel, hov, theme);
            UiHelper.drawPlayerHead(g, UiHelper.parseUuidOrNull(prof.uuid), prof.id, x + 8, cy + 7, 16);

            String catTag = (ClientConfig.get().moduleCategoryBar && !prof.getCategoryTrimmed().isEmpty() && cardW >= 140)
               ? ("[" + prof.getCategoryTrimmed() + "] ") : "";
            g.drawString(this.font, UiHelper.truncate(this.font, catTag + prof.getDisplayResolved(), Math.max(30, cardW - 30)), x + 28, cy + 4, theme.text(), false);

            int btnRight = x + 4 + cardW - 4;
            int editW = 20;
            int actW = 24;
            int editX = btnRight - editW;
            int actX = editX - 2 - actW;

            int subMaxW = actX - (x + 28) - 4;
            if (subMaxW >= 20) {
               g.drawString(this.font, UiHelper.truncate(this.font, (isPresent ? "●" : "") + prof.id, subMaxW), x + 28, cy + 17, isPresent ? theme.accent() : theme.muted(), false);
            }

            String actLbl = isPresent ? "召回" : "派遣";
            boolean actHov = inBounds && UiHelper.hit((double)mx, (double)my, actX, cy + 15, actW, 14);
            if (isPresent) {
               UiHelper.drawButton(
                  g, this.font, actX, cy + 15, actW, 14, actLbl,
                  theme.panelAlt(), actHov ? theme.danger() : theme.border(),
                  actHov ? theme.danger() : theme.text(), actHov, !canOperate
               );
            } else {
               UiHelper.drawPrimaryButton(g, this.font, actX, cy + 15, actW, 14, actLbl, theme.accent(), actHov, !canOperate);
            }

            boolean editHov = inBounds && UiHelper.hit((double)mx, (double)my, editX, cy + 15, editW, 14);
            UiHelper.drawButton(g, this.font, editX, cy + 15, editW, 14, "编",
               theme.panelAlt(), theme.border(), theme.text(), editHov, false);

            if (actHov) {
               this.pendingTooltip = UiHelper.buildCommandTooltip(isPresent ? "召回假人" : "派遣假人", "", isPresent ? "下线移除该假人" : "按档案坐标派遣上线");
            } else if (editHov) {
               this.pendingTooltip = UiHelper.buildCommandTooltip("编辑档案", "", "修改名称、维度、坐标与朝向");
            } else if (hov) {
               this.pendingTooltip = this.buildSavedCardTooltip(prof, isPresent);
            }
         }

         if (isReorderDrop) {
            int insertIdx = this.computeSavedInsertIndex(this.dragCurY, listY, cardH, list.size());
            int lineY = listY + (insertIdx - this.savedScroll) * cardH - 2;
            if (lineY >= listY - 2 && lineY <= y + h - 2) {
               g.fill(x + 6, lineY, x + w - 10, lineY + 2, theme.accent());
            }
         }
         g.disableScissor();
         this.savedScrollbar.render(g, x + w - 2, listY, listH, this.savedScroll, visible, list.size(), mx, my, !this.hasAnyContextMenu() && !this.draggingCard, theme);
      }

      if (isRecallDrop) {
         g.fill(x + 2, y + h - 18, x + w - 2, y + h - 2, UiHelper.withAlpha(theme.danger(), 220));
         UiHelper.drawCenteredText(g, this.font, "松开召回: " + this.dragDisplay, x + 2, y + h - 18, w - 4, 16, UiHelper.contrastTextOn(theme.danger()));
      }
   }

   private int computeSavedInsertIndex(double curY, int listY, int cardH, int listSize) {
      int rel = (int)Math.round((curY - listY) / (double)cardH);
      return Math.max(0, Math.min(listSize, this.savedScroll + rel));
   }

   /**
    * Modular right-side overview column: dynamically stacks enabled modules
    * (Workflow Studio Quick Control Card, Recent Audit Log). Fake player details live in the right-click popup.
    */
   private void drawModularOverviewColumn(
      GuiGraphics g, int x, int y, int w, int h,
      List<OnlineFakePlayerInfo> onlineList, List<FakePlayerProfile> savedList,
      int mx, int my, ThemeManager.Theme theme, ClientConfig cfg, boolean serverOk, boolean canOperate
   ) {
      boolean allowHover = !this.hasAnyContextMenu() && !this.draggingCard && !this.isAnyScrollbarDragging();
      int curY = y;
      int bottomY = y + h;

      // Module A: Workflow Studio Quick Control Card
      if (curY + 60 <= bottomY) {
         int rem = bottomY - curY;
         int wfCardH = Math.max(84, (rem * 58) / 100);
         UiHelper.drawPanel(g, x, curY, w, wfCardH, theme.panel(), theme.border());
         g.drawString(this.font, "工坊速览", x + 6, curY + 6, theme.gold(), false);
         boolean openWfHov = allowHover && UiHelper.hit((double)mx, (double)my, x + w - 40, curY + 3, 35, 14);
         UiHelper.drawButton(g, this.font, x + w - 40, curY + 3, 35, 14, "工坊▸", theme.panelAlt(), openWfHov ? theme.gold() : theme.border(), theme.gold(), openWfHov, false);

         List<FakeWorkflow> wfs = ClientStateCache.getWorkflows();
         int listY = curY + 20;
         int listH = wfCardH - 23;
         int rowH = 26;
         int vis = Math.max(1, listH / rowH);
         this.wfSummaryScroll = Math.max(0, Math.min(this.wfSummaryScroll, Math.max(0, wfs.size() - vis)));

         if (wfs.isEmpty()) {
            UiHelper.drawCenteredText(g, this.font, "暂无工作流", x, listY, w, listH, theme.muted());
            this.wfSummaryScrollbar.render(g, x + w - 2, listY, listH, 0, vis, vis, mx, my, false, theme);
         } else {
            boolean hasScroll = wfs.size() > vis;
            int rightPad = hasScroll ? 10 : 4;
            int tileW = w - 5 - rightPad;
            for (int i = this.wfSummaryScroll; i < Math.min(wfs.size(), this.wfSummaryScroll + vis); i++) {
               FakeWorkflow wf = wfs.get(i);
               WorkflowRuntimeStatus st = ClientStateCache.getWorkflowStatus(wf.id);
               boolean active = st != null && st.isActive();
               int ry = listY + (i - this.wfSummaryScroll) * rowH;
               boolean tileHov = allowHover && UiHelper.hit((double)mx, (double)my, x + 5, ry, tileW, rowH - 3);
               UiHelper.drawBlockCard(g, x + 5, ry, tileW, rowH - 3, active ? theme.accent() : theme.gold(), active, tileHov, theme);

               int btnBase = x + 5 + tileW - 3;
               if (active) {
                  boolean abHov = allowHover && UiHelper.hit((double)mx, (double)my, btnBase - 28, ry + 4, 28, 15);
                  UiHelper.drawPrimaryButton(g, this.font, btnBase - 28, ry + 4, 28, 15, "中止", theme.danger(), abHov, false);
                  g.drawString(this.font, UiHelper.truncate(this.font, wf.name, Math.max(20, tileW - 38)), x + 11, ry + 3, theme.text(), false);
                  g.drawString(this.font, UiHelper.truncate(this.font, st.statusText, Math.max(20, tileW - 38)), x + 11, ry + 13, theme.accent(), false);
               } else {
                  boolean dnHov = allowHover && UiHelper.hit((double)mx, (double)my, btnBase - 18, ry + 4, 18, 15);
                  UiHelper.drawButton(g, this.font, btnBase - 18, ry + 4, 18, 15, "■", theme.panelAlt(), dnHov ? theme.danger() : theme.border(), theme.danger(), dnHov, !canOperate);
                  boolean upHov = allowHover && UiHelper.hit((double)mx, (double)my, btnBase - 38, ry + 4, 18, 15);
                  UiHelper.drawButton(g, this.font, btnBase - 38, ry + 4, 18, 15, "▶", theme.panelAlt(), upHov ? theme.accent() : theme.border(), theme.accent(), upHov, !canOperate);
                  if (upHov) {
                     this.pendingTooltip = UiHelper.buildCommandTooltip(wf.getStartupButtonLabel() + ": " + wf.name, "流程 " + wf.startupSteps.size() + " 步", "立即执行「" + wf.getStartupButtonLabel() + "」流程");
                  } else if (dnHov) {
                     this.pendingTooltip = UiHelper.buildCommandTooltip(wf.getShutdownButtonLabel() + ": " + wf.name, "流程 " + wf.shutdownSteps.size() + " 步", "立即执行「" + wf.getShutdownButtonLabel() + "」流程");
                  } else if (tileHov) {
                     this.pendingTooltip = UiHelper.buildCommandTooltip(wf.name, wf.getStartupButtonLabel() + wf.startupSteps.size() + "步 / " + wf.getShutdownButtonLabel() + wf.shutdownSteps.size() + "步", wf.formatScheduleSummary());
                  }
                  int nameMaxW = Math.max(18, tileW - 48);
                  g.drawString(this.font, UiHelper.truncate(this.font, wf.name, nameMaxW), x + 11, ry + 3, theme.text(), false);
                  g.drawString(this.font, UiHelper.truncate(this.font, wf.startupSteps.size() + "/" + wf.shutdownSteps.size() + "步", nameMaxW), x + 11, ry + 13, theme.muted(), false);
               }
            }
            this.wfSummaryScrollbar.render(g, x + w - 2, listY, listH, this.wfSummaryScroll, vis, wfs.size(), mx, my, !this.hasAnyContextMenu() && !this.draggingCard, theme);
         }
         curY += wfCardH + 6;
      }

      // Module B: Recent Audit Log Card
      if (curY + 36 <= bottomY) {
         int audH = bottomY - curY;
         UiHelper.drawPanel(g, x, curY, w, audH, theme.panel(), theme.border());
         g.drawString(this.font, "操作日志", x + 6, curY + 5, theme.muted(), false);
         List<AuditEntry> audits = ClientStateCache.getRecentAudit();
         int maxLines = Math.max(1, (audH - 18) / 11);
         int line = 0;
         for (int i = audits.size() - 1; i >= Math.max(0, audits.size() - maxLines); i--) {
            AuditEntry ae = audits.get(i);
            int ly = curY + 17 + line * 11;
            String txt = SHORT_TIME.format(Instant.ofEpochSecond(ae.at)) + " " + ae.target;
            g.drawString(this.font, UiHelper.truncate(this.font, txt, w - 12), x + 6, ly, theme.text(), false);
            if (allowHover && UiHelper.hit((double)mx, (double)my, x + 4, ly, w - 8, 11)) {
               this.pendingTooltip = UiHelper.buildCommandTooltip(
                  ae.target + " · " + FULL_TIME.format(Instant.ofEpochSecond(ae.at)),
                  ae.byName != null && !ae.byName.isBlank() ? ("操作者: " + ae.byName) : "",
                  ae.detail
               );
            }
            line++;
         }
      }
   }

   private List<CtxSubItem> buildCategorySubItems(String targetId, String displayName, String currentCat, boolean serverOk) {
      List<CtxSubItem> subs = new ArrayList<>();
      String normCur = FakePlayerProfile.normalizeCategory(currentCat);
      for (String customCat : this.collectPlayerCustomCategories()) {
         boolean sel = customCat.equals(normCur);
         subs.add(new CtxSubItem(
            (sel ? "✓ " : "  ") + customCat,
            serverOk, false, sel,
            () -> ClientStateCache.setFakeCategory(targetId, customCat)
         ));
      }
      subs.add(new CtxSubItem(
         "+ 自定义分类...",
         serverOk, false, false,
         () -> {
            if (this.minecraft != null) {
               this.minecraft.setScreen(new CategoryInputModalScreen(this, targetId, displayName, normCur));
            }
         }
      ));
      subs.add(new CtxSubItem(
         "× 清除分类",
         serverOk && !normCur.isEmpty(), true, false,
         () -> ClientStateCache.setFakeCategory(targetId, "")
      ));
      return subs;
   }

   private List<CtxSubItem> buildLiveActionSubItems(String targetId, boolean canOperate) {
      List<CtxSubItem> subs = new ArrayList<>();
      subs.add(makeQuickActionSub("左键攻击 (单次)", targetId, "attack", "once", canOperate, false));
      subs.add(makeQuickActionSub("左键攻击 (持续)", targetId, "attack", "continuous", canOperate, false));
      subs.add(makeQuickActionSub("右键使用 (单次)", targetId, "use", "once", canOperate, false));
      subs.add(makeQuickActionSub("右键使用 (持续)", targetId, "use", "continuous", canOperate, false));
      subs.add(makeQuickActionSub("潜行开关", targetId, "sneak", "once", canOperate, false));
      subs.add(makeQuickActionSub("原地跳跃", targetId, "jump", "once", canOperate, false));
      subs.add(makeQuickActionSub("丢弃手持物品", targetId, "drop", "once", canOperate, false));
      subs.add(new CtxSubItem("■ 停止全部动作", canOperate, true, false, () -> ClientStateCache.sendPlayerAction("stop", targetId, "")));
      return subs;
   }

   private static CtxSubItem makeQuickActionSub(String label, String targetId, String cmd, String mode, boolean enabled, boolean danger) {
      return new CtxSubItem(label, enabled, danger, false, () -> {
         QuickActionEntry qa = new QuickActionEntry(cmd, label, "#5CAEEB", mode, 20, 0);
         ClientStateCache.sendPlayerAction("quick_cmd", targetId, FpmGson.COMPACT.toJson(qa));
      });
   }

   private List<CtxRootItem> buildSavedContextItems(FakePlayerProfile prof) {
      boolean isPresent = this.findOnline(ClientStateCache.getOnlineFakePlayers(), prof.id) != null;
      boolean canOperate = ClientStateCache.canOperateFakePlayers();
      boolean serverOk = ClientStateCache.isServerComponentPresent();
      ClientConfig cfg = ClientConfig.get();
      boolean invOk = cfg.moduleFakeInventory && (isPresent || serverOk);

      List<CtxRootItem> items = new ArrayList<>();
      items.add(new CtxRootItem("详情与定位", true, false, () -> {
         if (this.minecraft != null) {
            this.minecraft.setScreen(new FakePlayerDetailModalScreen(this, prof.id));
         }
      }, null));
      items.add(new CtxRootItem(isPresent ? "召回该假人" : "派遣该假人", canOperate, isPresent, () -> {
         ClientStateCache.sendPlayerAction(isPresent ? "kill" : "summon", prof.id, "");
      }, null));
      items.add(new CtxRootItem(isPresent ? "查看假人背包" : "编辑离线背包", invOk, false, () -> {
         boolean forceFpm = !cfg.mainButtonFollowsIntercept || cfg.interceptFakeInventory;
         ClientStateCache.sendPlayerAction("open_inventory", prof.id, forceFpm ? "force_fpm" : "");
      }, null));
      items.add(new CtxRootItem("分类归属 ▸", serverOk, false, null,
         this.buildCategorySubItems(prof.id, prof.getDisplayResolved(), prof.getCategoryTrimmed(), serverOk)));
      boolean hidden = this.isHiddenFake(prof.id);
      items.add(new CtxRootItem(hidden ? "取消隐藏" : "隐藏假人", true, false, () -> {
         ClientConfig.get().setFakeHidden(prof.id, !hidden);
         ClientStateCache.setBanner(
            hidden ? ("已取消隐藏假人: " + prof.getDisplayResolved()) : ("已隐藏假人: " + prof.getDisplayResolved() + "（可在「隐藏」分类查看）"),
            false
         );
      }, null));
      items.add(new CtxRootItem("编辑档案", serverOk, false, () -> {
         if (this.minecraft != null) {
            this.minecraft.setScreen(new EditProfileModalScreen(this, prof, false));
         }
      }, null));
      items.add(new CtxRootItem("删除档案", serverOk, true, () -> {
         if (this.minecraft != null) {
            this.minecraft.setScreen(new DeleteConfirmScreen(this, prof));
         }
      }, null));
      return items;
   }

   private List<CtxRootItem> buildOnlineContextItems(OnlineFakePlayerInfo info) {
      boolean canOperate = ClientStateCache.canOperateFakePlayers();
      boolean serverOk = ClientStateCache.isServerComponentPresent();
      ClientConfig cfg = ClientConfig.get();
      boolean invOk = cfg.moduleFakeInventory;

      List<CtxSubItem> moveSubs = List.of(
         new CtxSubItem("传送到假人身边", canOperate, false, false, () -> ClientStateCache.sendPlayerAction("tp_to_fake", info.id, "")),
         new CtxSubItem("传送假人到我身边", canOperate, false, false, () -> ClientStateCache.sendPlayerAction("tp_here", info.id, "")),
         new CtxSubItem("✦ 高亮追踪 (30秒)", serverOk, false, false, () -> ClientStateCache.highlightFakePlayers(List.of(info.id), false))
      );

      List<CtxRootItem> items = new ArrayList<>();
      items.add(new CtxRootItem("详情与定位", true, false, () -> {
         if (this.minecraft != null) {
            this.minecraft.setScreen(new FakePlayerDetailModalScreen(this, info.id));
         }
      }, null));
      items.add(new CtxRootItem("查看假人背包", invOk, false, () -> {
         boolean forceFpm = !cfg.mainButtonFollowsIntercept || cfg.interceptFakeInventory;
         ClientStateCache.sendPlayerAction("open_inventory", info.id, forceFpm ? "force_fpm" : "");
      }, null));
      items.add(new CtxRootItem("假人动作 ▸", canOperate, false, null, this.buildLiveActionSubItems(info.id, canOperate)));
      items.add(new CtxRootItem("分类归属 ▸", serverOk, false, null,
         this.buildCategorySubItems(info.id, info.getDisplayResolved(), info.getCategoryTrimmed(), serverOk)));
      boolean hidden = this.isHiddenFake(info.id);
      items.add(new CtxRootItem(hidden ? "取消隐藏" : "隐藏假人", true, false, () -> {
         ClientConfig.get().setFakeHidden(info.id, !hidden);
         ClientStateCache.setBanner(
            hidden ? ("已取消隐藏假人: " + info.getDisplayResolved()) : ("已隐藏假人: " + info.getDisplayResolved() + "（可在「隐藏」分类查看）"),
            false
         );
      }, null));
      items.add(new CtxRootItem("传送与追踪 ▸", canOperate || serverOk, false, null, moveSubs));
      items.add(new CtxRootItem("召回该假人", canOperate, true, () -> ClientStateCache.sendPlayerAction("kill", info.id, ""), null));
      return items;
   }

   private UiHelper.TwoLevelMenuLayout computeTwoLevelMenuLayout(int anchorX, int anchorY, List<CtxRootItem> roots) {
      int rw = 108;
      int rowH = 19;
      int rh = 6 + roots.size() * rowH;
      int sw = 0;
      int sh = 0;
      int minX = this.viewportMinVirtualX();
      int minY = this.viewportMinVirtualY();
      int maxX = this.viewportMaxVirtualX();
      int maxY = this.viewportMaxVirtualY();
      int baseRy = Math.max(minY, Math.min(anchorY, Math.max(minY + rh, maxY) - rh));
      int hoveredRowY = baseRy;
      if (this.ctxHoveredRoot >= 0 && this.ctxHoveredRoot < roots.size()) {
         List<CtxSubItem> subs = roots.get(this.ctxHoveredRoot).children();
         if (subs != null && !subs.isEmpty()) {
            sw = 114;
            sh = 6 + subs.size() * rowH;
            hoveredRowY = baseRy + this.ctxHoveredRoot * rowH;
         }
      }
      return UiHelper.computeTwoLevelMenuLayout(anchorX, anchorY, rw, rh, sw, sh, hoveredRowY, minX, minY, maxX, maxY);
   }

   @Override
   protected boolean hasBlockingAboveJeiOverlay() {
      return this.hasAnyContextMenu();
   }

   @Override
   protected boolean hasActiveAboveJeiDrag() {
      return this.dragSource != null;
   }

   @Override
   protected boolean isVirtualPointOverAboveJeiOverlay(double vmx, double vmy) {
      if (this.savedContextProfile != null) {
         return this.computeTwoLevelMenuLayout(this.savedContextX, this.savedContextY, this.buildSavedContextItems(this.savedContextProfile)).hitAny(vmx, vmy);
      }
      if (this.onlineContextInfo != null) {
         return this.computeTwoLevelMenuLayout(this.onlineContextX, this.onlineContextY, this.buildOnlineContextItems(this.onlineContextInfo)).hitAny(vmx, vmy);
      }
      return false;
   }

   private void drawTwoLevelContextMenu(GuiGraphics g, int anchorX, int anchorY, List<CtxRootItem> roots, int mx, int my, ThemeManager.Theme theme) {
      int rowH = 19;
      UiHelper.TwoLevelMenuLayout layout = this.computeTwoLevelMenuLayout(anchorX, anchorY, roots);

      // Update hovered root index (keep open when mouse moves across gap into submenu)
      if (layout.hitPrimary((double)mx, (double)my)) {
         int idx = (my - (layout.ry() + 3)) / rowH;
         if (idx >= 0 && idx < roots.size() && idx != this.ctxHoveredRoot) {
            this.ctxHoveredRoot = idx;
            layout = this.computeTwoLevelMenuLayout(anchorX, anchorY, roots);
         }
      }

      int rx = layout.rx();
      int ry = layout.ry();
      int rw = layout.rw();
      int rh = layout.rh();
      UiHelper.drawFloatingWindow(g, rx, ry, rw, rh, theme, theme.accent());
      for (int i = 0; i < roots.size(); i++) {
         CtxRootItem item = roots.get(i);
         int iy = ry + 3 + i * rowH;
         boolean hov = i == this.ctxHoveredRoot && (layout.hitPrimary((double)mx, (double)my) || (item.children() != null && !item.children().isEmpty()));
         int fill = hov ? theme.panelAlt() : theme.bg();
         int txtColor = !item.enabled() ? theme.muted() : (item.danger() && hov ? theme.danger() : (hov ? theme.accent() : theme.text()));
         g.fill(rx + 3, iy, rx + rw - 3, iy + rowH - 1, fill);
         if (hov && item.enabled()) {
            g.fill(rx + 3, iy, rx + 5, iy + rowH - 1, item.danger() ? theme.danger() : theme.accent());
         }
         g.drawString(this.font, UiHelper.truncate(this.font, item.label(), rw - 14), rx + 8, iy + 5, txtColor, false);
      }

      // Secondary submenu (strictly non-overlapping, rendered above JEI)
      if (layout.hasSubmenu() && this.ctxHoveredRoot >= 0 && this.ctxHoveredRoot < roots.size()) {
         List<CtxSubItem> subs = roots.get(this.ctxHoveredRoot).children();
         if (subs != null && !subs.isEmpty()) {
            int sx = layout.sx();
            int sy = layout.sy();
            int sw = layout.sw();
            int sh = layout.sh();
            UiHelper.drawFloatingWindow(g, sx, sy, sw, sh, theme, theme.gold());
            for (int j = 0; j < subs.size(); j++) {
               CtxSubItem sub = subs.get(j);
               int jiy = sy + 3 + j * rowH;
               boolean shHov = UiHelper.hit((double)mx, (double)my, sx + 3, jiy, sw - 6, rowH - 1);
               int sFill = shHov && sub.enabled() ? theme.panelAlt() : theme.bg();
               int sTxt = !sub.enabled()
                  ? theme.muted()
                  : (sub.danger() ? (shHov ? theme.danger() : theme.muted()) : (sub.checked() ? theme.gold() : (shHov ? theme.accent() : theme.text())));
               g.fill(sx + 3, jiy, sx + sw - 3, jiy + rowH - 1, sFill);
               g.drawString(this.font, UiHelper.truncate(this.font, sub.label(), sw - 12), sx + 7, jiy + 5, sTxt, false);
            }
         }
      }
   }

   private boolean handleTwoLevelContextClick(double mx, double my, int anchorX, int anchorY, List<CtxRootItem> roots) {
      int rowH = 19;
      UiHelper.TwoLevelMenuLayout layout = this.computeTwoLevelMenuLayout(anchorX, anchorY, roots);

      // Check active submenu first
      if (layout.hasSubmenu() && this.ctxHoveredRoot >= 0 && this.ctxHoveredRoot < roots.size()) {
         List<CtxSubItem> subs = roots.get(this.ctxHoveredRoot).children();
         if (subs != null && !subs.isEmpty() && layout.hitSubmenu(mx, my)) {
            int idx = (int)((my - (layout.sy() + 3)) / rowH);
            if (idx >= 0 && idx < subs.size()) {
               CtxSubItem sub = subs.get(idx);
               this.closeAllContextMenus();
               if (sub.enabled() && sub.action() != null) {
                  sub.action().run();
               }
               return true;
            }
         }
      }

      // Check primary root menu
      if (layout.hitPrimary(mx, my)) {
         int idx = (int)((my - (layout.ry() + 3)) / rowH);
         if (idx >= 0 && idx < roots.size()) {
            CtxRootItem item = roots.get(idx);
            if (item.children() != null && !item.children().isEmpty()) {
               this.ctxHoveredRoot = idx;
               return true;
            }
            this.closeAllContextMenus();
            if (item.enabled() && item.action() != null) {
               item.action().run();
            }
            return true;
         }
      }

      this.closeAllContextMenus();
      return true;
   }

   private void ensureValidSelection(List<OnlineFakePlayerInfo> online, List<FakePlayerProfile> saved) {
      if (this.selectedId != null) {
         if (this.selectedIsOnline && this.findOnline(online, this.selectedId) != null) {
            return;
         }
         if (!this.selectedIsOnline && this.findSaved(saved, this.selectedId) != null) {
            return;
         }
         if (this.findOnline(online, this.selectedId) != null) {
            this.selectedIsOnline = true;
            return;
         }
         if (this.findSaved(saved, this.selectedId) != null) {
            this.selectedIsOnline = false;
            return;
         }
      }
      if (!online.isEmpty()) {
         this.selectedId = online.get(0).id;
         this.selectedIsOnline = true;
      } else if (!saved.isEmpty()) {
         this.selectedId = saved.get(0).id;
         this.selectedIsOnline = false;
      } else {
         this.selectedId = null;
      }
   }

   private OnlineFakePlayerInfo findOnline(List<OnlineFakePlayerInfo> list, String id) {
      if (id == null) {
         return null;
      }
      for (OnlineFakePlayerInfo o : list) {
         if (id.equalsIgnoreCase(o.id)) {
            return o;
         }
      }
      return null;
   }

   private FakePlayerProfile findSaved(List<FakePlayerProfile> list, String id) {
      if (id == null) {
         return null;
      }
      for (FakePlayerProfile p : list) {
         if (id.equalsIgnoreCase(p.id)) {
            return p;
         }
      }
      return null;
   }

   @Override
   public boolean keyPressed(com.fakeplayermanager.client.compat.KeyEvent event) {
      if (this.searchBox == null || !this.searchBox.canConsumeInput()) {
         if (FakePlayerManagerClient.CREATE_PROFILE_KEY != null
            && !FakePlayerManagerClient.CREATE_PROFILE_KEY.isUnbound()
            && FakePlayerManagerClient.CREATE_PROFILE_KEY.matches(event.key(), event.scancode())) {
            if (this.minecraft != null) {
               this.closeAllContextMenus();
               this.minecraft.setScreen(new EditProfileModalScreen(this, null, true));
            }
            return true;
         }
         if (FakePlayerManagerClient.OPEN_WORKFLOW_KEY != null
            && !FakePlayerManagerClient.OPEN_WORKFLOW_KEY.isUnbound()
            && FakePlayerManagerClient.OPEN_WORKFLOW_KEY.matches(event.key(), event.scancode())) {
            if (this.minecraft != null) {
               this.closeAllContextMenus();
               WorkflowStudioScreen.openWithGuideCheck(this.minecraft, this);
            }
            return true;
         }
      }
      return super.keyPressed(event);
   }

   @Override
   protected boolean onScaledMouseScrolled(double mx, double my, double sx, double sy) {
      int c1W = this.col1W();
      int c2W = this.col2W();
      int col1X = 8;
      int col2X = col1X + c1W + 6;
      int col3X = col2X + c2W + 6;
      int delta = -((int)Math.signum(sy));
      if (mx >= (double)col1X && mx < (double)(col1X + c1W)) {
         this.onlineScroll = Math.max(0, this.onlineScroll + delta);
         return true;
      } else if (mx >= (double)col2X && mx < (double)(col2X + c2W)) {
         this.savedScroll = Math.max(0, this.savedScroll + delta);
         return true;
      } else if (this.hasRightPanel() && mx >= (double)col3X) {
         this.wfSummaryScroll = Math.max(0, this.wfSummaryScroll + delta);
         return true;
      }
      return false;
   }

   @Override
   protected boolean onScaledMouseDragged(MouseButtonEvent event, double dx, double dy) {
      if (!UiHelper.isLeftMouse(event)) {
         return false;
      }
      int s1 = this.onlineScrollbar.mouseDragged(event.y());
      if (s1 >= 0) {
         this.onlineScroll = s1;
         return true;
      }
      int s2 = this.savedScrollbar.mouseDragged(event.y());
      if (s2 >= 0) {
         this.savedScroll = s2;
         return true;
      }
      int s3 = this.wfSummaryScrollbar.mouseDragged(event.y());
      if (s3 >= 0) {
         this.wfSummaryScroll = s3;
         return true;
      }
      if (this.dragSource != null && this.dragId != null) {
         this.dragCurX = event.x();
         this.dragCurY = event.y();
         if (!this.draggingCard) {
            double distSq = Math.pow(this.dragCurX - this.dragStartX, 2.0) + Math.pow(this.dragCurY - this.dragStartY, 2.0);
            if (distSq >= 25.0) {
               this.draggingCard = true;
            }
         }
         return this.draggingCard;
      }
      return false;
   }

   @Override
   protected boolean onScaledMouseReleased(MouseButtonEvent event) {
      if (this.onlineScrollbar.mouseReleased() | this.savedScrollbar.mouseReleased() | this.wfSummaryScrollbar.mouseReleased()) {
         return true;
      }
      if (!UiHelper.isLeftMouse(event) || this.dragSource == null) {
         return false;
      }
      boolean wasDragging = this.draggingCard;
      String src = this.dragSource;
      String id = this.dragId;
      double mx = event.x();
      double my = event.y();
      this.clearDragState();

      if (wasDragging && id != null) {
         int bodyY = this.bodyTopY();
         int footerH = 23;
         int bodyH = this.canvasH - bodyY - footerH - 4;
         int c1W = this.col1W();
         int c2W = this.col2W();
         int col1X = 8;
         int col2X = col1X + c1W + 6;
         boolean canOperate = ClientStateCache.canOperateFakePlayers();
         boolean serverOk = ClientStateCache.isServerComponentPresent();

         if ("saved".equals(src) && UiHelper.hit(mx, my, col1X, bodyY, c1W, bodyH)) {
            if (canOperate) {
               ClientStateCache.sendPlayerAction("summon", id, "");
            }
            return true;
         }
         if ("online".equals(src) && UiHelper.hit(mx, my, col2X, bodyY, c2W, bodyH)) {
            if (canOperate) {
               ClientStateCache.sendPlayerAction("kill", id, "");
            }
            return true;
         }
         if ("saved".equals(src) && serverOk && UiHelper.hit(mx, my, col2X, bodyY, c2W, bodyH)) {
            List<FakePlayerProfile> savedList = this.filteredSaved();
            int listY = bodyY + 19;
            int insertIdx = this.computeSavedInsertIndex(my, listY, 36, savedList.size());
            int curIdx = -1;
            for (int i = 0; i < savedList.size(); i++) {
               if (savedList.get(i).id.equalsIgnoreCase(id)) {
                  curIdx = i;
                  break;
               }
            }
            if (curIdx >= 0 && insertIdx != curIdx && insertIdx != curIdx + 1) {
               List<String> fullOrder = new ArrayList<>();
               for (FakePlayerProfile p : ClientStateCache.getProfiles()) {
                  fullOrder.add(p.id);
               }
               String targetAnchor = insertIdx < savedList.size() ? savedList.get(insertIdx).id : null;
               fullOrder.removeIf(s -> s.equalsIgnoreCase(id));
               if (targetAnchor == null) {
                  fullOrder.add(id);
               } else {
                  int anchorPos = -1;
                  for (int i = 0; i < fullOrder.size(); i++) {
                     if (fullOrder.get(i).equalsIgnoreCase(targetAnchor)) {
                        anchorPos = i;
                        break;
                     }
                  }
                  if (anchorPos >= 0) {
                     fullOrder.add(anchorPos, id);
                  } else {
                     fullOrder.add(id);
                  }
               }
               this.sortIndex = 0;
               ClientConfig.get().sortOrder = SORT_KEYS[0];
               ClientConfig.save();
               ClientStateCache.sendPlayerAction("reorder_profiles", "", FpmGson.COMPACT.toJson(fullOrder));
            }
            return true;
         }
      }
      return wasDragging;
   }

   @Override
   protected boolean onScaledMouseClicked(MouseButtonEvent event, boolean doubled) {
      double mx = event.x();
      double my = event.y();
      boolean isLeft = UiHelper.isLeftMouse(event);
      boolean isRight = UiHelper.isRightMouse(event);

      // 1. Open Saved-Profile right-click two-level menu
      if (this.savedContextProfile != null) {
         if (isLeft) {
            return this.handleTwoLevelContextClick(mx, my, this.savedContextX, this.savedContextY, this.buildSavedContextItems(this.savedContextProfile));
         }
         this.closeAllContextMenus();
         return true;
      }

      // 2. Open Online-Profile right-click two-level menu
      if (this.onlineContextInfo != null) {
         if (isLeft) {
            return this.handleTwoLevelContextClick(mx, my, this.onlineContextX, this.onlineContextY, this.buildOnlineContextItems(this.onlineContextInfo));
         }
         this.closeAllContextMenus();
         return true;
      }

      if (isLeft) {
         int s1 = this.onlineScrollbar.mouseClicked(mx, my);
         if (s1 >= 0) {
            this.onlineScroll = s1;
            return true;
         }
         int s2 = this.savedScrollbar.mouseClicked(mx, my);
         if (s2 >= 0) {
            this.savedScroll = s2;
            return true;
         }
         int s3 = this.wfSummaryScrollbar.mouseClicked(mx, my);
         if (s3 >= 0) {
            this.wfSummaryScroll = s3;
            return true;
         }
      }

      ClientConfig cfg = ClientConfig.get();
      boolean serverOk = ClientStateCache.isServerComponentPresent();
      boolean canOperate = ClientStateCache.canOperateFakePlayers();
      boolean showRight = this.hasRightPanel();

      // Header mode toggle
      int modeBtnW = 46;
      int modeBtnX = this.canvasW - modeBtnW - 8;
      if (isLeft && UiHelper.hit(mx, my, modeBtnX, 4, modeBtnW, 16)) {
         cfg.moduleControlPanel = !showRight;
         ClientConfig.save();
         this.rebuildWidgets();
         return true;
      }

      // Top bar buttons (exact reverse order matching renderScaled!)
      int btnY = 27;
      int curX = this.canvasW - 8;
      int refW = this.topRefW(showRight);
      int refX = curX - refW;
      if (isLeft && UiHelper.hit(mx, my, refX, btnY, refW, 16)) {
         ClientStateCache.sendPlayerAction("refresh", "", "");
         return true;
      }
      curX = refX - 3;

      int setW = this.topSetW(showRight);
      int setX = curX - setW;
      if (isLeft && UiHelper.hit(mx, my, setX, btnY, setW, 16)) {
         if (this.minecraft != null) {
            this.minecraft.setScreen(new SettingsScreen(this));
         }
         return true;
      }
      curX = setX - 3;

      if (cfg.moduleCarpetCommands) {
         int cmdW = this.topCmdW(showRight);
         int cmdX = curX - cmdW;
         if (isLeft && UiHelper.hit(mx, my, cmdX, btnY, cmdW, 16)) {
            if (this.minecraft != null) {
               this.minecraft.setScreen(new CarpetCommandsScreen(this));
            }
            return true;
         }
         curX = cmdX - 3;
      }

      if (cfg.moduleWorkflowStudio) {
         int wfW = this.topWfW(showRight);
         int wfX = curX - wfW;
         if (isLeft && UiHelper.hit(mx, my, wfX, btnY, wfW, 16)) {
            WorkflowStudioScreen.openWithGuideCheck(this.minecraft, this);
            return true;
         }
         curX = wfX - 3;
      }

      int addW = this.topAddW(showRight);
      int addX = curX - addW;
      if (isLeft && serverOk && UiHelper.hit(mx, my, addX, btnY, addW, 16)) {
         if (this.minecraft != null) {
            this.minecraft.setScreen(new EditProfileModalScreen(this, null, true));
         }
         return true;
      }

      // Dimension filters & sort button
      if (cfg.moduleDimensionBar && isLeft) {
         int dimY = 48;
         Map<String, Integer> dimCounts = this.countByDimension();
         int dx = 32;
         int sortW = 46;
         int maxDimRight = this.canvasW - sortW - 14;
         for (String d : this.visibleDimensionFilters()) {
            String label = "all".equals(d) ? "全部" : FakePlayerProfile.formatDimensionName(d) + dimCounts.getOrDefault(d, 0);
            int dw = this.font.width(label) + 9;
            if (dx + dw > maxDimRight) {
               break;
            }
            if (UiHelper.hit(mx, my, dx, dimY, dw, 14)) {
               this.dimFilter = d;
               this.onlineScroll = 0;
               this.savedScroll = 0;
               return true;
            }
            dx += dw + 2;
         }
         if (UiHelper.hit(mx, my, this.canvasW - sortW - 8, dimY, sortW, 14)) {
            this.sortIndex = (this.sortIndex + 1) % SORT_KEYS.length;
            ClientConfig.get().sortOrder = SORT_KEYS[this.sortIndex];
            ClientConfig.save();
            return true;
         }
      }

      // Category Filter Bar clicks (including pinned standalone Hidden category)
      if (cfg.moduleCategoryBar && isLeft) {
         int catY = cfg.moduleDimensionBar ? 67 : 48;
         Map<String, Integer> catCounts = this.countByCategory();
         int hiddenCount = catCounts.getOrDefault(CAT_HIDDEN, 0);
         String hiddenLabel = hiddenCount > 0 ? ("隐藏" + hiddenCount) : "隐藏";
         int hiddenW = this.font.width(hiddenLabel) + 9;
         int hiddenX = this.canvasW - 8 - hiddenW;
         if (UiHelper.hit(mx, my, hiddenX, catY, hiddenW, 14)) {
            this.categoryFilter = CAT_HIDDEN;
            this.onlineScroll = 0;
            this.savedScroll = 0;
            return true;
         }
         int cx = 32;
         int maxCatRight = hiddenX - 4;
         for (String c : this.visibleCategoryFilters()) {
            String label = "all".equals(c) ? "全部"
               : ("__uncategorized__".equals(c) ? "未分类" + catCounts.getOrDefault(c, 0) : c + catCounts.getOrDefault(c, 0));
            int cw = this.font.width(label) + 9;
            if (cx + cw > maxCatRight) {
               break;
            }
            if (UiHelper.hit(mx, my, cx, catY, cw, 14)) {
               this.categoryFilter = c;
               this.onlineScroll = 0;
               this.savedScroll = 0;
               return true;
            }
            cx += cw + 2;
         }
      }

      // Main columns
      int bodyY = this.bodyTopY();
      int footerH = 23;
      int bodyH = this.canvasH - bodyY - footerH - 4;
      int c1W = this.col1W();
      int c2W = this.col2W();
      int col1X = 8;
      int col2X = col1X + c1W + 6;
      List<OnlineFakePlayerInfo> onlineList = this.filteredOnline();
      List<FakePlayerProfile> savedList = this.filteredSaved();
      int listY = bodyY + 19;
      int cardH = 36;
      int visible = Math.max(1, (bodyH - 22) / cardH);

      if (my >= listY && my < bodyY + bodyH - 1) {
         int onRightPad = onlineList.size() > visible ? 10 : 4;
         int onCardW = c1W - 4 - onRightPad;
         for (int i = this.onlineScroll; i < Math.min(onlineList.size(), this.onlineScroll + visible + 1); i++) {
            OnlineFakePlayerInfo info = onlineList.get(i);
            int cy = listY + (i - this.onlineScroll) * cardH;
            if (UiHelper.hit(mx, my, col1X + 4, cy, onCardW, cardH - 4)) {
               this.selectedId = info.id;
               this.selectedIsOnline = true;
               if (isRight) {
                  this.onlineContextInfo = info;
                  this.onlineContextX = (int)mx;
                  this.onlineContextY = (int)my;
                  this.ctxHoveredRoot = -1;
                  return true;
               }
               if (isLeft) {
                  int btnRight = col1X + 4 + onCardW - 4;
                  int saveX = btnRight - 20;
                  int recallX = saveX - 2 - 24;
                  if (canOperate && UiHelper.hit(mx, my, recallX, cy + 15, 24, 14)) {
                     ClientStateCache.sendPlayerAction("kill", info.id, "");
                     return true;
                  }
                  if (serverOk && UiHelper.hit(mx, my, saveX, cy + 15, 20, 14)) {
                     this.openSaveFromOnline(info);
                     return true;
                  }
                  this.dragSource = "online";
                  this.dragId = info.id;
                  this.dragDisplay = info.getDisplayResolved();
                  this.dragUuid = UiHelper.parseUuidOrNull(info.uuid);
                  this.dragStartX = mx;
                  this.dragStartY = my;
                  this.dragCurX = mx;
                  this.dragCurY = my;
                  this.draggingCard = false;
               }
               return true;
            }
         }

         int svRightPad = savedList.size() > visible ? 10 : 4;
         int svCardW = c2W - 4 - svRightPad;
         for (int i = this.savedScroll; i < Math.min(savedList.size(), this.savedScroll + visible + 1); i++) {
            FakePlayerProfile prof = savedList.get(i);
            int cy = listY + (i - this.savedScroll) * cardH;
            if (UiHelper.hit(mx, my, col2X + 4, cy, svCardW, cardH - 4)) {
               this.selectedId = prof.id;
               this.selectedIsOnline = false;
               if (isRight) {
                  this.savedContextProfile = prof;
                  this.savedContextX = (int)mx;
                  this.savedContextY = (int)my;
                  this.ctxHoveredRoot = -1;
                  return true;
               }
               if (isLeft) {
                  boolean isPresent = this.findOnline(onlineList, prof.id) != null;
                  int btnRight = col2X + 4 + svCardW - 4;
                  int editX = btnRight - 20;
                  int actX = editX - 2 - 24;
                  if (canOperate && UiHelper.hit(mx, my, actX, cy + 15, 24, 14)) {
                     ClientStateCache.sendPlayerAction(isPresent ? "kill" : "summon", prof.id, "");
                     return true;
                  }
                  if (UiHelper.hit(mx, my, editX, cy + 15, 20, 14) && this.minecraft != null) {
                     this.minecraft.setScreen(new EditProfileModalScreen(this, prof, false));
                     return true;
                  }
                  this.dragSource = "saved";
                  this.dragId = prof.id;
                  this.dragDisplay = prof.getDisplayResolved();
                  this.dragUuid = UiHelper.parseUuidOrNull(prof.uuid);
                  this.dragStartX = mx;
                  this.dragStartY = my;
                  this.dragCurX = mx;
                  this.dragCurY = my;
                  this.draggingCard = false;
               }
               return true;
            }
         }
      }

      // Modular Right Overview Column Clicks
      if (showRight && isLeft) {
         int col3X = col2X + c2W + 6;
         int c3W = this.canvasW - col3X - 8;
         int curY = bodyY;
         int bottomY = bodyY + bodyH;

         if (curY + 60 <= bottomY) {
            int rem = bottomY - curY;
            int wfCardH = Math.max(84, (rem * 58) / 100);
            if (UiHelper.hit(mx, my, col3X + c3W - 40, curY + 3, 35, 14)) {
               WorkflowStudioScreen.openWithGuideCheck(this.minecraft, this);
               return true;
            }
            List<FakeWorkflow> wfs = ClientStateCache.getWorkflows();
            int wfListY = curY + 20;
            int wfListH = wfCardH - 23;
            int rowH = 26;
            int vis = Math.max(1, wfListH / rowH);
            int rightPad = wfs.size() > vis ? 10 : 4;
            int tileW = c3W - 5 - rightPad;
            int btnBase = col3X + 5 + tileW - 3;
            for (int i = this.wfSummaryScroll; i < Math.min(wfs.size(), this.wfSummaryScroll + vis); i++) {
               FakeWorkflow wf = wfs.get(i);
               WorkflowRuntimeStatus st = ClientStateCache.getWorkflowStatus(wf.id);
               boolean active = st != null && st.isActive();
               int ry = wfListY + (i - this.wfSummaryScroll) * rowH;
               if (active && UiHelper.hit(mx, my, btnBase - 28, ry + 4, 28, 15)) {
                  ClientStateCache.abortWorkflow(wf.id);
                  return true;
               }
               if (!active && canOperate && UiHelper.hit(mx, my, btnBase - 38, ry + 4, 18, 15)) {
                  if (ClientStateCache.runWorkflowPhase(wf, "startup", false) && cfg.autoCloseOnWorkflowRun && this.minecraft != null) {
                     this.minecraft.setScreen(null);
                  }
                  return true;
               }
               if (!active && canOperate && UiHelper.hit(mx, my, btnBase - 18, ry + 4, 18, 15)) {
                  if (ClientStateCache.runWorkflowPhase(wf, "shutdown", false) && cfg.autoCloseOnWorkflowRun && this.minecraft != null) {
                     this.minecraft.setScreen(null);
                  }
                  return true;
               }
            }
         }
      }

      // Footer batch buttons
      boolean showBatch = cfg.moduleBatchBar && this.canvasW >= 260;
      if (isLeft && showBatch) {
         int fy = this.canvasH - footerH;
         int bw = 36;
         int gap = 3;
         int xStop = this.canvasW - bw - 8;
         int xRecall = xStop - bw - gap;
         int xDeploy = xRecall - bw - gap;
         if (canOperate && serverOk && UiHelper.hit(mx, my, xDeploy, fy + 4, bw, 16)) {
            ClientStateCache.sendPlayerAction("summon_all", "", "");
            return true;
         }
         if (canOperate && UiHelper.hit(mx, my, xRecall, fy + 4, bw, 16)) {
            ClientStateCache.sendPlayerAction("kill_all", "", "");
            return true;
         }
         if (canOperate && UiHelper.hit(mx, my, xStop, fy + 4, bw, 16)) {
            ClientStateCache.sendPlayerAction("stop_all", "", "");
            return true;
         }
      }

      return false;
   }

   private void openSaveFromOnline(OnlineFakePlayerInfo info) {
      FakePlayerProfile draft = this.profileFromOnline(info);
      FakePlayerProfile existing = ClientStateCache.findProfileById(info.id);
      if (existing != null && this.minecraft != null) {
         this.minecraft.setScreen(new OverwriteConfirmScreen(this, draft, existing));
      } else {
         ClientStateCache.saveProfile(draft, "full");
      }
   }

   private FakePlayerProfile profileFromOnline(OnlineFakePlayerInfo info) {
      FakePlayerProfile p = new FakePlayerProfile();
      p.id = info.id;
      p.numericId = info.numericId > 0 ? info.numericId : ClientStateCache.getNextNumericId();
      p.uuid = info.uuid;
      p.display = info.display;
      p.dimension = info.dimension;
      p.setPos(info.x, info.y, info.z);
      p.yaw = info.yaw;
      p.pitch = info.pitch;
      p.gameMode = info.gameMode;
      p.category = info.category != null ? info.category : "";
      return p;
   }
}
