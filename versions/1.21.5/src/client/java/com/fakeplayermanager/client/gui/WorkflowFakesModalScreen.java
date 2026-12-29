package com.fakeplayermanager.client.gui;

import com.fakeplayermanager.client.config.ClientConfig;
import com.fakeplayermanager.client.config.ThemeManager;
import com.fakeplayermanager.client.state.ClientStateCache;
import com.fakeplayermanager.model.FakePlayerProfile;
import com.fakeplayermanager.model.OnlineFakePlayerInfo;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import com.fakeplayermanager.client.compat.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/**
 * Above-JEI modal popup for selecting which fake players participate in a workflow.
 * Keeps the underlying WorkflowStudioScreen visible while editing the required fake player roster.
 */
public class WorkflowFakesModalScreen extends ResponsiveFpmScreen {
   private static final int ROW_H = 26;

   private final Screen parent;
   private final String workflowName;
   private final List<String> selectedIds = new ArrayList<>();
   private final Consumer<List<String>> onConfirm;
   private String categoryFilter = "all";
   private int scrollPx = 0;
   private final UiHelper.Scrollbar scrollbar = new UiHelper.Scrollbar();

   private record Candidate(String id, String display, UUID uuid, String category, boolean online, String subtitle) {
   }

   public WorkflowFakesModalScreen(Screen parent, String workflowName, List<String> currentSelected, Consumer<List<String>> onConfirm) {
      super(Component.literal("选择所需假人"), 256, 236, 278, 286);
      this.parent = parent;
      this.workflowName = (workflowName != null && !workflowName.isBlank()) ? workflowName : "工作流";
      if (currentSelected != null) {
         for (String s : currentSelected) {
            if (s != null && !s.isBlank() && !this.containsId(s.trim())) {
               this.selectedIds.add(s.trim());
            }
         }
      }
      this.onConfirm = onConfirm;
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
   protected boolean hasActiveAboveJeiDrag() {
      return this.scrollbar.isDragging();
   }

   private boolean containsId(String id) {
      for (String s : this.selectedIds) {
         if (s.equalsIgnoreCase(id)) {
            return true;
         }
      }
      return false;
   }

   private void toggleId(String id) {
      for (int i = 0; i < this.selectedIds.size(); i++) {
         if (this.selectedIds.get(i).equalsIgnoreCase(id)) {
            this.selectedIds.remove(i);
            return;
         }
      }
      this.selectedIds.add(id);
   }

   private List<String> availableCategories() {
      List<String> cats = new ArrayList<>();
      cats.add("all");
      Set<String> set = new LinkedHashSet<>();
      for (FakePlayerProfile p : ClientStateCache.getProfiles()) {
         String c = p.getCategoryTrimmed();
         if (!c.isEmpty()) {
            set.add(c);
         }
      }
      List<String> sorted = new ArrayList<>(set);
      sorted.sort(String.CASE_INSENSITIVE_ORDER);
      cats.addAll(sorted);
      return cats;
   }

   private List<Candidate> collectCandidates() {
      Map<String, Candidate> map = new LinkedHashMap<>();
      Set<String> onlineSet = new LinkedHashSet<>();
      for (OnlineFakePlayerInfo o : ClientStateCache.getOnlineFakePlayers()) {
         if (o.id != null) {
            onlineSet.add(o.id.toLowerCase());
         }
      }
      for (FakePlayerProfile p : ClientStateCache.getProfiles()) {
         if (p.id == null || p.id.isBlank()) {
            continue;
         }
         String cat = p.getCategoryTrimmed();
         if (!"all".equals(this.categoryFilter) && !this.categoryFilter.equals(cat)) {
            continue;
         }
         boolean on = onlineSet.contains(p.id.toLowerCase());
         String sub = FakePlayerProfile.formatDimensionName(p.dimension) + " · " + p.formatCoords();
         map.put(p.id.toLowerCase(), new Candidate(p.id, p.getDisplayResolved(), UiHelper.parseUuidOrNull(p.uuid), cat, on, sub));
      }
      for (OnlineFakePlayerInfo o : ClientStateCache.getOnlineFakePlayers()) {
         if (o.id == null || o.id.isBlank()) {
            continue;
         }
         String key = o.id.toLowerCase();
         if (map.containsKey(key)) {
            continue;
         }
         String cat = o.getCategoryTrimmed();
         if (!"all".equals(this.categoryFilter) && !this.categoryFilter.equals(cat)) {
            continue;
         }
         String sub = FakePlayerProfile.formatDimensionName(o.dimension) + " · " + o.formatCoords();
         map.put(key, new Candidate(o.id, o.getDisplayResolved(), UiHelper.parseUuidOrNull(o.uuid), cat, true, sub));
      }
      return new ArrayList<>(map.values());
   }

   @Override
   protected void renderScaled(GuiGraphics g, int mouseX, int mouseY, float delta) {
      ThemeManager.Theme theme = ThemeManager.current();
      boolean allowHover = !this.scrollbar.isDragging();

      UiHelper.drawWindow(g, 0, 0, this.canvasW, this.canvasH, theme, theme.accent());
      UiHelper.drawHeader(g, 1, 1, this.canvasW - 2, 24, theme);
      g.drawString(this.font, UiHelper.truncate(this.font, "所需假人 · " + this.workflowName, this.canvasW - 44), 10, 8, theme.text(), false);
      UiHelper.drawCloseButton(g, this.font, this.canvasW - 20, 4, allowHover && UiHelper.hit((double)mouseX, (double)mouseY, this.canvasW - 20, 4, 16, 16), theme);

      int y = 29;
      List<String> cats = ClientConfig.get().moduleCategoryBar ? this.availableCategories() : List.of("all");
      if (!cats.contains(this.categoryFilter)) {
         this.categoryFilter = "all";
      }
      if (cats.size() > 1) {
         int cx = 10;
         for (String c : cats) {
            String lbl = "all".equals(c) ? "全部" : c;
            int cw = this.font.width(lbl) + 8;
            if (cx + cw > this.canvasW - 10) {
               break;
            }
            boolean act = this.categoryFilter.equals(c);
            boolean hov = allowHover && UiHelper.hit((double)mouseX, (double)mouseY, cx, y, cw, 15);
            UiHelper.drawSelectableButton(g, this.font, cx, y, cw, 15, lbl, theme.gold(), act, hov, false);
            cx += cw + 3;
         }
         y += 18;
      }

      int listX = 10;
      int listW = this.canvasW - 20;
      int footerH = 30;
      int listH = this.canvasH - y - footerH - 4;
      UiHelper.drawPanel(g, listX, y, listW, listH, theme.panel(), theme.border());

      List<Candidate> items = this.collectCandidates();
      if (items.isEmpty()) {
         UiHelper.drawCenteredText(g, this.font, "暂无已保存假人档案", listX, y, listW, listH - 12, theme.muted());
         UiHelper.drawCenteredText(g, this.font, "请先在主界面或用快捷键新建假人", listX, y + 14, listW, listH - 12, theme.muted());
         this.scrollbar.render(g, listX + listW - 2, y + 3, listH - 6, 0, listH - 6, listH - 6, mouseX, mouseY, false, theme);
      } else {
         int innerTop = y + 3;
         int innerH = listH - 6;
         int totalH = items.size() * ROW_H;
         this.scrollPx = Math.max(0, Math.min(this.scrollPx, Math.max(0, totalH - innerH)));
         boolean hasScroll = totalH > innerH;
         int rightPad = hasScroll ? 10 : 4;
         int rowW = listW - 4 - rightPad;

         g.enableScissor(listX + 2, y + 2, listX + listW - rightPad, y + listH - 2);
         for (int i = 0; i < items.size(); i++) {
            Candidate c = items.get(i);
            int ry = innerTop + i * ROW_H - this.scrollPx;
            if (ry + ROW_H < y || ry > y + listH) {
               continue;
            }
            boolean sel = this.containsId(c.id());
            boolean hov = allowHover && mouseY >= y + 2 && mouseY < y + listH - 2 && mouseX < listX + listW - rightPad
               && UiHelper.hit((double)mouseX, (double)mouseY, listX + 3, ry, rowW, ROW_H - 2);
            UiHelper.drawSharpCard(g, listX + 3, ry, rowW, ROW_H - 2, theme.accent(), sel, hov, theme);
            UiHelper.drawCheckbox(g, listX + 8, ry + 6, sel, false, theme);
            UiHelper.drawPlayerHead(g, c.uuid(), c.id(), listX + 23, ry + 5, 14);

            String tag = c.online() ? "在场" : "休眠";
            int tagW = this.font.width(tag) + 8;
            int tagX = listX + 3 + rowW - tagW - 4;
            UiHelper.drawPill(
               g, this.font, tagX, ry + 5, tag,
               c.online() ? UiHelper.blend(theme.panelAlt(), theme.accent(), 0.25F) : theme.panelAlt(),
               c.online() ? theme.accent() : theme.muted()
            );

            int textW = Math.max(40, tagX - (listX + 41) - 4);
            g.drawString(this.font, UiHelper.truncate(this.font, c.display() + " (" + c.id() + ")", textW), listX + 41, ry + 3, sel ? theme.accent() : theme.text(), false);
            g.drawString(this.font, UiHelper.truncate(this.font, c.subtitle(), textW), listX + 41, ry + 13, theme.muted(), false);
         }
         g.disableScissor();
         this.scrollbar.render(g, listX + listW - 2, innerTop, innerH, this.scrollPx, innerH, totalH, mouseX, mouseY, true, theme);
      }

      int fy = this.canvasH - footerH;
      g.fill(2, fy, this.canvasW - 2, fy + 1, theme.border());
      g.drawString(this.font, "已选 " + this.selectedIds.size() + " 个", 10, fy + 10, this.selectedIds.isEmpty() ? theme.muted() : theme.accent(), false);

      int okW = 48;
      int okX = this.canvasW - 10 - okW;
      int canW = 42;
      int canX = okX - 4 - canW;
      int clrW = 34;
      int clrX = canX - 4 - clrW;

      UiHelper.drawButton(g, this.font, clrX, fy + 6, clrW, 18, "清空", theme.panelAlt(), theme.border(), theme.muted(), allowHover && UiHelper.hit((double)mouseX, (double)mouseY, clrX, fy + 6, clrW, 18), this.selectedIds.isEmpty());
      UiHelper.drawButton(g, this.font, canX, fy + 6, canW, 18, "取消", theme.panelAlt(), theme.border(), theme.text(), allowHover && UiHelper.hit((double)mouseX, (double)mouseY, canX, fy + 6, canW, 18), false);
      UiHelper.drawPrimaryButton(g, this.font, okX, fy + 6, okW, 18, "确定", theme.accent(), allowHover && UiHelper.hit((double)mouseX, (double)mouseY, okX, fy + 6, okW, 18), false);
   }

   @Override
   protected boolean onScaledMouseScrolled(double mx, double my, double sx, double sy) {
      this.scrollPx = Math.max(0, this.scrollPx - (int)Math.signum(sy) * 24);
      return true;
   }

   @Override
   protected boolean onScaledMouseDragged(MouseButtonEvent event, double dx, double dy) {
      int next = this.scrollbar.mouseDragged(event.y());
      if (next >= 0) {
         this.scrollPx = next;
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

      int sb = this.scrollbar.mouseClicked(mx, my);
      if (sb >= 0) {
         this.scrollPx = sb;
         return true;
      }

      if (UiHelper.hit(mx, my, this.canvasW - 22, 4, 18, 18)) {
         this.onClose();
         return true;
      }

      int y = 29;
      List<String> cats = ClientConfig.get().moduleCategoryBar ? this.availableCategories() : List.of("all");
      if (cats.size() > 1) {
         int cx = 10;
         for (String c : cats) {
            String lbl = "all".equals(c) ? "全部" : c;
            int cw = this.font.width(lbl) + 8;
            if (cx + cw > this.canvasW - 10) {
               break;
            }
            if (UiHelper.hit(mx, my, cx, y, cw, 15)) {
               this.categoryFilter = c;
               this.scrollPx = 0;
               return true;
            }
            cx += cw + 3;
         }
         y += 18;
      }

      int listX = 10;
      int listW = this.canvasW - 20;
      int footerH = 30;
      int listH = this.canvasH - y - footerH - 4;
      List<Candidate> items = this.collectCandidates();
      int innerTop = y + 3;
      int innerH = listH - 6;
      boolean hasScroll = items.size() * ROW_H > innerH;
      int rightPad = hasScroll ? 10 : 4;
      if (my >= y + 2 && my < y + listH - 2 && mx >= listX + 2 && mx < listX + listW - rightPad) {
         int idx = (int)((my - innerTop + this.scrollPx) / ROW_H);
         if (idx >= 0 && idx < items.size()) {
            this.toggleId(items.get(idx).id());
            return true;
         }
      }

      int fy = this.canvasH - footerH;
      int okW = 48;
      int okX = this.canvasW - 10 - okW;
      int canW = 42;
      int canX = okX - 4 - canW;
      int clrW = 34;
      int clrX = canX - 4 - clrW;

      if (!this.selectedIds.isEmpty() && UiHelper.hit(mx, my, clrX, fy + 6, clrW, 18)) {
         this.selectedIds.clear();
         return true;
      }
      if (UiHelper.hit(mx, my, canX, fy + 6, canW, 18)) {
         this.onClose();
         return true;
      }
      if (UiHelper.hit(mx, my, okX, fy + 6, okW, 18)) {
         if (this.onConfirm != null) {
            this.onConfirm.accept(new ArrayList<>(this.selectedIds));
         }
         this.onClose();
         return true;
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
