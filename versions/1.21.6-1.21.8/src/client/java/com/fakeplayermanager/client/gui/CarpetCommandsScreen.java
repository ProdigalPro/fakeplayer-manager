package com.fakeplayermanager.client.gui;

import com.fakeplayermanager.client.config.ClientConfig;
import com.fakeplayermanager.client.config.ThemeManager;
import com.fakeplayermanager.client.state.ClientStateCache;
import com.fakeplayermanager.model.CarpetRuleStatus;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import com.fakeplayermanager.client.compat.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/**
 * Compact, sharp-angled Carpet Commands Center ("地毯指令中心").
 * Dynamically syncs ONLY verified mod/workflow-required rules from installed Carpet mods,
 * categorized into 4 balanced Chinese groups (核心 / 工作 / 防护 / 性能),
 * with technical command details tucked cleanly into hover tooltips and a draggable scrollbar.
 */
public class CarpetCommandsScreen extends ResponsiveFpmScreen {
   private static final String[] FILTER_KEYS = new String[]{"all", "core", "workflow", "protect", "perf", "enabled"};
   private static final String[] FILTER_LABELS = new String[]{"全部", "核心", "工作", "防护", "性能", "已开"};

   private static final int SECTION_ROW_H = 19;
   private static final int RULE_ROW_H = 26;

   private final Screen parent;
   private EditBox searchBox;
   private String searchQuery = "";
   private String activeFilter = "all";
   private boolean persistDefault = true;
   private int scrollPx = 0;
   private final UiHelper.Scrollbar scrollbar = new UiHelper.Scrollbar();
   private List<Component> pendingTooltip = null;
   private boolean initialRefreshRequested = false;

   private sealed interface ListRow permits SectionRow, RuleRow {
      int height();
   }

   private record SectionRow(String sectionKey, String title, int enabledCount, int totalCount) implements ListRow {
      @Override
      public int height() {
         return SECTION_ROW_H;
      }
   }

   private record RuleRow(CarpetRuleStatus rule) implements ListRow {
      @Override
      public int height() {
         return RULE_ROW_H;
      }
   }

   public CarpetCommandsScreen(Screen parent) {
      super(Component.literal("地毯指令中心"), 290, 264, 376, 404);
      this.parent = parent;
   }

   @Override
   protected int getTargetCanvasW(int availW, float userScale) {
      return switch (ClientConfig.normalizeWidthMode(ClientConfig.get().uiWidthMode)) {
         case "narrow" -> 296;
         case "wide" -> 368;
         default -> 324;
      };
   }

   @Override
   public boolean isPauseScreen() {
      return false;
   }

   @Override
   protected void initScaledWidgets() {
      int searchW = Math.max(100, this.canvasW - 148);
      this.searchBox = new EditBox(this.font, 8, 49, searchW, 16, Component.literal("搜索地毯规则..."));
      this.searchBox.setHint(Component.literal("搜索规则 / 功能 / 模组..."));
      this.searchBox.setValue(this.searchQuery);
      this.searchBox.setResponder(v -> {
         this.searchQuery = v;
         this.scrollPx = 0;
      });
      this.addRenderableWidget(this.searchBox);

      if (!this.initialRefreshRequested) {
         this.initialRefreshRequested = true;
         ClientStateCache.sendPlayerAction("refresh", "", "");
      }
   }

   private List<ListRow> buildDisplayRows(List<CarpetRuleStatus> synced) {
      String q = this.searchQuery == null ? "" : this.searchQuery.trim().toLowerCase(Locale.ROOT);
      List<CarpetRuleStatus> core = new ArrayList<>();
      List<CarpetRuleStatus> workflow = new ArrayList<>();
      List<CarpetRuleStatus> protect = new ArrayList<>();
      List<CarpetRuleStatus> perf = new ArrayList<>();

      for (CarpetRuleStatus st : synced) {
         if (st == null || !st.ruleAvailable) {
            continue;
         }
         String cat = st.category != null ? st.category : "core";
         if ("work".equals(cat)) {
            cat = "workflow";
         }
         boolean passFilter = switch (this.activeFilter) {
            case "core" -> "core".equals(cat);
            case "workflow" -> "workflow".equals(cat);
            case "protect" -> "protect".equals(cat);
            case "perf" -> "perf".equals(cat);
            case "enabled" -> st.enabled;
            default -> true;
         };
         if (!passFilter) {
            continue;
         }
         if (!q.isEmpty()) {
            boolean match = containsIgnoreCase(st.ruleName, q)
               || containsIgnoreCase(st.displayName, q)
               || containsIgnoreCase(st.description, q)
               || containsIgnoreCase(st.modShortName, q)
               || containsIgnoreCase(st.modDisplayName, q);
            if (!match) {
               continue;
            }
         }
         switch (cat) {
            case "core" -> core.add(st);
            case "workflow" -> workflow.add(st);
            case "protect" -> protect.add(st);
            default -> perf.add(st);
         }
      }

      List<ListRow> rows = new ArrayList<>();
      appendSection(rows, "core", "核心必开", core);
      appendSection(rows, "workflow", "工坊工作（按需开启）", workflow);
      appendSection(rows, "protect", "驻留防护", protect);
      appendSection(rows, "perf", "性能与定位", perf);
      return rows;
   }

   private static boolean containsIgnoreCase(String s, String lowerQ) {
      return s != null && s.toLowerCase(Locale.ROOT).contains(lowerQ);
   }

   private static void appendSection(List<ListRow> rows, String key, String title, List<CarpetRuleStatus> items) {
      if (items.isEmpty()) {
         return;
      }
      int enabled = 0;
      for (CarpetRuleStatus st : items) {
         if (st.enabled) {
            enabled++;
         }
      }
      rows.add(new SectionRow(key, title, enabled, items.size()));
      for (CarpetRuleStatus st : items) {
         rows.add(new RuleRow(st));
      }
   }

   private int[] countSummary(List<CarpetRuleStatus> synced) {
      int total = 0;
      int core = 0;
      int workflow = 0;
      int protect = 0;
      int perf = 0;
      int enabled = 0;
      for (CarpetRuleStatus st : synced) {
         if (st == null || !st.ruleAvailable) {
            continue;
         }
         total++;
         if (st.enabled) {
            enabled++;
         }
         String cat = st.category != null ? st.category : "core";
         switch (cat) {
            case "core" -> core++;
            case "workflow", "work" -> workflow++;
            case "protect" -> protect++;
            default -> perf++;
         }
      }
      return new int[]{total, core, workflow, protect, perf, enabled};
   }

   private String activeBatchScope() {
      return switch (this.activeFilter) {
         case "core" -> "core";
         case "workflow" -> "workflow";
         case "protect" -> "protect";
         case "perf" -> "perf";
         default -> "recommended";
      };
   }

   private String activeBatchLabel() {
      return switch (this.activeFilter) {
         case "core" -> "开核心";
         case "workflow" -> "开工作";
         case "protect" -> "开防护";
         case "perf" -> "开性能";
         default -> "一键推荐";
      };
   }

   @Override
   protected void renderScaled(GuiGraphics g, int mouseX, int mouseY, float delta) {
      ThemeManager.Theme theme = ThemeManager.current();
      this.pendingTooltip = null;

      boolean carpetOk = ClientStateCache.isCarpetPresent();
      boolean canModify = ClientStateCache.canModifyCarpetRules();
      List<CarpetRuleStatus> synced = ClientStateCache.getSyncedCarpetRules();
      int[] stats = this.countSummary(synced);
      boolean allowHover = !this.scrollbar.isDragging();

      UiHelper.drawWindow(g, 0, 0, this.canvasW, this.canvasH, theme);
      UiHelper.drawHeader(g, 1, 1, this.canvasW - 2, 24, theme);

      UiHelper.drawAnimatedHubIcon(g, 8, 5, 14);
      String title = "地毯指令";
      g.drawString(this.font, title, 25, 8, theme.text(), false);
      int subX = 25 + this.font.width(title) + 6;
      String summary = carpetOk ? (stats[5] + "/" + stats[0]) : "未装Carpet";

      int backBtnX = this.canvasW - 40;
      int refBtnX = backBtnX - 35;
      int wfBtnX = refBtnX - 35;
      int headerRightLimit = (ClientConfig.get().moduleWorkflowStudio ? wfBtnX : refBtnX) - 6;
      if (headerRightLimit - subX > 22) {
         g.drawString(this.font, UiHelper.truncate(this.font, summary, headerRightLimit - subX), subX, 8, carpetOk ? theme.accent() : theme.danger(), false);
      }

      if (ClientConfig.get().moduleWorkflowStudio) {
         boolean wfHov = allowHover && UiHelper.hit((double)mouseX, (double)mouseY, wfBtnX, 4, 32, 16);
         UiHelper.drawButton(g, this.font, wfBtnX, 4, 32, 16, "工坊", theme.panelAlt(), wfHov ? theme.gold() : theme.border(), theme.gold(), wfHov, false);
      }

      boolean refHov = allowHover && UiHelper.hit((double)mouseX, (double)mouseY, refBtnX, 4, 32, 16);
      UiHelper.drawButton(g, this.font, refBtnX, 4, 32, 16, "刷新", theme.panelAlt(), theme.border(), theme.text(), refHov, false);

      boolean backHov = allowHover && UiHelper.hit((double)mouseX, (double)mouseY, backBtnX, 4, 32, 16);
      UiHelper.drawButton(g, this.font, backBtnX, 4, 32, 16, "返回", theme.panelAlt(), theme.border(), theme.text(), backHov, false);

      // Row 1 (y = 28, h = 16): Filter Tabs + Smart Batch Enable Button
      int barY = 28;
      int fx = 8;
      for (int i = 0; i < FILTER_KEYS.length; i++) {
         String lbl = FILTER_LABELS[i];
         int fw = this.font.width(lbl) + 8;
         boolean active = FILTER_KEYS[i].equals(this.activeFilter);
         boolean isWorkTab = "workflow".equals(FILTER_KEYS[i]);
         boolean hov = allowHover && UiHelper.hit((double)mouseX, (double)mouseY, fx, barY, fw, 16);
         UiHelper.drawSelectableButton(
            g, this.font, fx, barY, fw, 16, lbl,
            isWorkTab ? theme.gold() : theme.accent(), active, hov, false
         );
         fx += fw + 2;
      }

      int batchW = 48;
      int batchX = this.canvasW - 8 - batchW;
      boolean isWorkBatch = "workflow".equals(this.activeFilter);
      boolean batchDisabled = !carpetOk || !canModify || stats[0] == 0;
      boolean batchHov = allowHover && UiHelper.hit((double)mouseX, (double)mouseY, batchX, barY, batchW, 16);
      UiHelper.drawPrimaryButton(g, this.font, batchX, barY, batchW, 16, this.activeBatchLabel(), isWorkBatch ? theme.gold() : theme.accent(), batchHov, batchDisabled);
      if (batchHov) {
         this.pendingTooltip = UiHelper.buildCommandTooltip(
            this.activeBatchLabel(),
            isWorkBatch ? "批量开启已安装的「工坊工作」规则" : "批量开启当前分组（全部页开启核心+防护+性能）",
            this.persistDefault ? "将同步写入服务器默认配置 (setDefault)" : "仅在本次运行生效（未勾选写入默认）"
         );
      }

      // Row 2 (y = 49): Search box + setDefault checkbox + compact perm dot/badge
      int cbX = 8 + (this.searchBox != null ? this.searchBox.getWidth() : 120) + 6;
      int cbY = 51;
      UiHelper.drawCheckbox(g, cbX, cbY, this.persistDefault, false, theme);
      g.drawString(this.font, "写默认", cbX + 15, cbY + 2, theme.text(), false);
      if (allowHover && UiHelper.hit((double)mouseX, (double)mouseY, cbX, cbY - 2, 16 + this.font.width("写默认"), 16)) {
         this.pendingTooltip = UiHelper.buildCommandTooltip("写入服务端默认配置", "/carpet setDefault <规则> <值>", "勾选后重启存档或服务端依然保持规则状态");
      }

      String permBadge = !carpetOk ? "无Carpet" : (canModify ? "可改" : "需OP");
      int permW = this.font.width(permBadge);
      g.drawString(this.font, permBadge, this.canvasW - 8 - permW, 53, !carpetOk || !canModify ? theme.danger() : theme.accent(), false);

      // Main scrollable list
      int listX = 8;
      int listY = 69;
      int footerH = 19;
      int listW = this.canvasW - 16;
      int listH = this.canvasH - listY - footerH - 4;
      UiHelper.drawPanel(g, listX, listY, listW, listH, theme.panel(), theme.border());

      List<ListRow> rows = this.buildDisplayRows(synced);
      int contentH = 0;
      for (ListRow r : rows) {
         contentH += r.height();
      }
      int clipTop = listY + 2;
      int clipBottom = listY + listH - 2;
      int viewH = Math.max(1, clipBottom - clipTop);
      this.scrollPx = Math.max(0, Math.min(this.scrollPx, Math.max(0, contentH - viewH)));

      if (rows.isEmpty()) {
         String emptyMsg = !carpetOk ? "当前环境未安装 Carpet 模组" : "当前已安装地毯中没有匹配的规则";
         UiHelper.drawCenteredText(g, this.font, emptyMsg, listX, listY, listW, listH, theme.muted());
         this.scrollbar.render(g, listX + listW - 2, clipTop, viewH, 0, viewH, viewH, mouseX, mouseY, false, theme);
      } else {
         boolean hasScroll = contentH > viewH;
         int rightPad = hasScroll ? 10 : 4;
         int cardW = listW - 6 - rightPad;
         g.enableScissor(listX + 2, clipTop, listX + listW - rightPad, clipBottom);
         int curY = clipTop - this.scrollPx;
         boolean inClip = allowHover && mouseY >= clipTop && mouseY < clipBottom && mouseX < listX + listW - rightPad;

         for (ListRow row : rows) {
            int rh = row.height();
            if (curY + rh < clipTop) {
               curY += rh;
               continue;
            }
            if (curY > clipBottom) {
               break;
            }
            if (row instanceof SectionRow sec) {
               int accentCol = switch (sec.sectionKey()) {
                  case "core" -> theme.accent();
                  case "workflow" -> theme.gold();
                  case "protect" -> UiHelper.blend(theme.accent(), theme.gold(), 0.45F);
                  default -> UiHelper.blend(theme.accent(), theme.text(), 0.35F);
               };
               int sy = curY + 2;
               int sh = rh - 4;
               g.fill(listX + 4, sy, listX + 4 + cardW, sy + sh, UiHelper.blend(theme.panelAlt(), accentCol, 0.14F));
               g.fill(listX + 4, sy, listX + 6, sy + sh, accentCol);
               g.drawString(this.font, sec.title(), listX + 10, sy + 4, accentCol, false);
               String cTag = sec.enabledCount() + "/" + sec.totalCount();
               g.drawString(this.font, cTag, listX + 4 + cardW - this.font.width(cTag) - 5, sy + 4, theme.muted(), false);
            } else if (row instanceof RuleRow rr) {
               CarpetRuleStatus st = rr.rule();
               int ry = curY + 1;
               int cardH = rh - 2;
               boolean hov = inClip && UiHelper.hit((double)mouseX, (double)mouseY, listX + 4, ry, cardW, cardH);
               boolean isOn = st.enabled;
               int catColor = "workflow".equals(st.category) ? theme.gold() : theme.accent();

               UiHelper.drawSharpCard(g, listX + 4, ry, cardW, cardH, isOn ? catColor : theme.border(), isOn, hov, theme);

               int tx = listX + 9;
               String modShort = (st.modShortName != null && !st.modShortName.isBlank()) ? st.modShortName : "Carpet";
               UiHelper.drawPill(g, this.font, tx, ry + (cardH - 14) / 2, modShort, UiHelper.blend(theme.panelAlt(), catColor, 0.20F), catColor);
               tx += this.font.width(modShort) + 12;

               int toggleX = listX + 4 + cardW - 31;
               int toggleY = ry + (cardH - 14) / 2;

               int titleMaxW = Math.max(40, toggleX - tx - 6);
               g.drawString(this.font, UiHelper.truncate(this.font, st.getResolvedDisplayName(), titleMaxW), tx, ry + (cardH - 7) / 2, theme.text(), false);

               UiHelper.drawToggle(g, toggleX, toggleY, isOn, hov && canModify, !canModify, theme);

               if (hov) {
                  this.pendingTooltip = this.buildRuleTooltip(st, canModify);
               }
            }
            curY += rh;
         }
         g.disableScissor();
         this.scrollbar.render(g, listX + listW - 2, clipTop, viewH, this.scrollPx, viewH, contentH, mouseX, mouseY, true, theme);
      }

      // Footer
      int fy = this.canvasH - footerH;
      g.fill(2, fy, this.canvasW - 2, fy + 1, theme.border());
      String banner = ClientStateCache.getActiveBannerMessage();
      String foot = !banner.isEmpty() ? banner : "悬停条目查看完整指令与说明 · 点击即时开关";
      g.drawString(this.font, UiHelper.truncate(this.font, foot, this.canvasW - 16), 8, fy + 6, !banner.isEmpty() && ClientStateCache.isActiveBannerError() ? theme.danger() : theme.muted(), false);
   }

   private List<Component> buildRuleTooltip(CarpetRuleStatus st, boolean canModify) {
      List<Component> lines = new ArrayList<>();
      lines.add(Component.literal("[" + st.modShortName + "] " + st.getResolvedDisplayName()).withStyle(ChatFormatting.WHITE, ChatFormatting.BOLD));
      lines.add(Component.literal("规则: " + st.ruleName + "  (" + st.modDisplayName + ")").withStyle(ChatFormatting.GREEN));
      lines.add(Component.literal("当前值: " + (st.currentValue.isBlank() ? (st.enabled ? st.getResolvedEnableValue() : st.getResolvedDisableValue()) : st.currentValue))
         .withStyle(st.enabled ? ChatFormatting.AQUA : ChatFormatting.GRAY));
      lines.add(Component.literal("开启: " + st.formatCommand(true)).withStyle(ChatFormatting.GOLD));
      lines.add(Component.literal("关闭: " + st.formatCommand(false)).withStyle(ChatFormatting.GRAY));
      if (st.description != null && !st.description.isBlank()) {
         for (String wrapped : UiHelper.wrapText(this.font, "说明: " + st.description, 196)) {
            lines.add(Component.literal(wrapped).withStyle(ChatFormatting.WHITE));
         }
      }
      if (st.adaptedFeature != null && !st.adaptedFeature.isBlank()) {
         for (String wrapped : UiHelper.wrapText(this.font, st.adaptedFeature, 196)) {
            lines.add(Component.literal(wrapped).withStyle(ChatFormatting.GRAY));
         }
      }
      lines.add(Component.literal(canModify ? "左键点击切换开关状态" : "需要 OP 2+ 权限或单人开启作弊")
         .withStyle(canModify ? ChatFormatting.DARK_GRAY : ChatFormatting.RED));
      return lines;
   }

   @Override
   protected void renderUnscaledOverlay(GuiGraphics g, int screenMouseX, int screenMouseY, float delta) {
      if (this.pendingTooltip != null && !this.scrollbar.isDragging()) {
         g.setComponentTooltipForNextFrame(this.font, this.pendingTooltip, screenMouseX, screenMouseY);
      }
   }

   @Override
   protected boolean onScaledMouseScrolled(double mx, double my, double sx, double sy) {
      this.scrollPx = Math.max(0, this.scrollPx - (int)Math.signum(sy) * 26);
      return true;
   }

   @Override
   protected boolean onScaledMouseDragged(MouseButtonEvent event, double dx, double dy) {
      int nextScroll = this.scrollbar.mouseDragged(event.y());
      if (nextScroll >= 0) {
         this.scrollPx = nextScroll;
         return true;
      }
      return false;
   }

   @Override
   protected boolean onScaledMouseReleased(MouseButtonEvent event) {
      return this.scrollbar.mouseReleased();
   }

   @Override
   protected boolean onScaledMouseClicked(MouseButtonEvent event, boolean doubled) {
      if (!UiHelper.isLeftMouse(event)) {
         return false;
      }
      double mx = event.x();
      double my = event.y();

      int sbScroll = this.scrollbar.mouseClicked(mx, my);
      if (sbScroll >= 0) {
         this.scrollPx = sbScroll;
         return true;
      }

      int backBtnX = this.canvasW - 40;
      int refBtnX = backBtnX - 35;
      int wfBtnX = refBtnX - 35;

      if (UiHelper.hit(mx, my, backBtnX, 4, 32, 16)) {
         this.onClose();
         return true;
      }
      if (UiHelper.hit(mx, my, refBtnX, 4, 32, 16)) {
         ClientStateCache.sendPlayerAction("refresh", "", "");
         return true;
      }
      if (ClientConfig.get().moduleWorkflowStudio && UiHelper.hit(mx, my, wfBtnX, 4, 32, 16)) {
         WorkflowStudioScreen.openWithGuideCheck(this.minecraft, this);
         return true;
      }

      boolean carpetOk = ClientStateCache.isCarpetPresent();
      boolean canModify = ClientStateCache.canModifyCarpetRules();
      List<CarpetRuleStatus> synced = ClientStateCache.getSyncedCarpetRules();
      int[] stats = this.countSummary(synced);

      int barY = 28;
      int fx = 8;
      for (int i = 0; i < FILTER_KEYS.length; i++) {
         int fw = this.font.width(FILTER_LABELS[i]) + 8;
         if (UiHelper.hit(mx, my, fx, barY, fw, 16)) {
            this.activeFilter = FILTER_KEYS[i];
            this.scrollPx = 0;
            return true;
         }
         fx += fw + 2;
      }

      int batchW = 48;
      int batchX = this.canvasW - 8 - batchW;
      if (carpetOk && canModify && stats[0] > 0 && UiHelper.hit(mx, my, batchX, barY, batchW, 16)) {
         ClientStateCache.enableCarpetRulesByScope(this.activeBatchScope(), this.persistDefault);
         return true;
      }

      int cbX = 8 + (this.searchBox != null ? this.searchBox.getWidth() : 120) + 6;
      if (UiHelper.hit(mx, my, cbX, 49, 16 + this.font.width("写默认"), 16)) {
         this.persistDefault = !this.persistDefault;
         return true;
      }

      int listX = 8;
      int listY = 69;
      int listW = this.canvasW - 16;
      int listH = this.canvasH - listY - 23;
      int clipTop = listY + 2;
      int clipBottom = listY + listH - 2;
      if (my >= clipTop && my < clipBottom && mx >= listX + 4 && mx < listX + listW - 8) {
         List<ListRow> rows = this.buildDisplayRows(synced);
         int curY = clipTop - this.scrollPx;
         for (ListRow row : rows) {
            int rh = row.height();
            if (my >= curY && my < curY + rh) {
               if (row instanceof RuleRow rr && canModify) {
                  CarpetRuleStatus st = rr.rule();
                  ClientStateCache.setCarpetRule(st, !st.enabled, this.persistDefault);
                  return true;
               }
               break;
            }
            curY += rh;
         }
      }
      return false;
   }

   @Override
   public void onClose() {
      if (this.minecraft != null) {
         this.minecraft.setScreen(this.parent);
      }
   }
}
