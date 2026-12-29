package com.fakeplayermanager.client.gui;

import com.fakeplayermanager.client.config.ClientConfig;
import com.fakeplayermanager.client.config.ThemeManager;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import com.fakeplayermanager.client.compat.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/**
 * "使用前必读与操作指南" Modal Popup for FakePlayer Workflow Studio.
 * Emphasizes:
 * 1) Clearing retained fake player actions before spawning
 * 2) Optional Redstone State Detection & explicit NoteBlock limitation
 * 3) Online fake player alerts & highlight tracking
 * 4) Full step-by-step user manual
 * Includes "Don't show again" checkbox and "Open / Enter Studio" button.
 */
public class WorkflowGuideModalScreen extends ResponsiveFpmScreen {
   private final Screen returnTarget;
   private final Runnable onConfirmOpen;
   private String activeTab = "must_read"; // "must_read" or "manual"
   private int scrollPx = 0;
   private final UiHelper.Scrollbar scrollbar = new UiHelper.Scrollbar();

   private record GuideCard(String badge, String title, List<String> lines, int accentKind) {
      // accentKind: 0 = accent, 1 = gold, 2 = danger
   }

   public WorkflowGuideModalScreen(Screen returnTarget, Runnable onConfirmOpen) {
      super(Component.literal("使用前必读与操作指南"), 296, 270, 328, 366);
      this.returnTarget = returnTarget;
      this.onConfirmOpen = onConfirmOpen;
   }

   @Override
   public boolean isAboveJeiModal() {
      return true;
   }

   @Override
   public Screen getModalParentScreen() {
      return this.returnTarget;
   }

   @Override
   public boolean isPauseScreen() {
      return false;
   }

   private List<GuideCard> currentCards() {
      List<GuideCard> list = new ArrayList<>();
      if ("must_read".equals(this.activeTab)) {
         list.add(new GuideCard(
            "重点 1 · 必看",
            "假人上线前残留动作清除（防时序错乱）",
            List.of(
               "• 上线假人前请务必保证假人没有动作保留！若开启了 GCA 动作持久化 (fakePlayerReloadAction)，假人上线瞬间可能会误拉拉杆或误挖方块。",
               "• 强烈建议保持编辑器顶部「清动作」为开启状态（默认开启），系统会在上线后连续清理 /player stop 与 /playerAction stop。",
               "• 如需对某个上线步骤例外处理，可点击该步骤积木在属性弹窗中单独切换。"
            ),
            2
         ));
         list.add(new GuideCard(
            "重点 2 · 必看",
            "红石开关判断与音符盒说明",
            List.of(
               "• 红石判断为左侧面板独立的可拖动积木（切换到「红石」标签拖入画布），支持直接看假人面前的方块或手动指定坐标。",
               "• 支持判断的方块：拉杆（开/关）、红石灯与铜灯（亮/灭）、门/活板门/栅栏门（开/闭）、中继器/比较器/红石粉（有无信号）。例如：如果拉杆已经打开，就跳过下一步，避免误把机器关掉！",
               "• 【音符盒特别提示】音符盒没有固定的开关状态，无法用来判断机器开没开！系统遇到音符盒会自动提示并直接继续下一步，请改用拉杆或红石灯/铜灯。"
            ),
            1
         ));
         list.add(new GuideCard(
            "重点 3 · 提示",
            "假人在线状态提示与高亮追踪",
            List.of(
               "• 若当前工作区所需的假人已经在场，编辑器顶部会实时显示在线提示条，避免重复派遣或干扰正在挂机的假人。",
               "• 可点击「高亮追踪」为所需在线假人附加 30 秒发光高亮并播报维度、坐标与距离。"
            ),
            0
         ));
      } else {
         list.add(new GuideCard(
            "步骤 1",
            "准备已保存的假人档案",
            List.of(
               "• 在主界面点击「+ 新增假人」，保存你的开关机假人与工作假人，确保站位与准星朝向准确对准拉杆或工作区。",
               "• 右键假人卡片可自由设置自定义分类、查看详情与定位或直接执行动作。"
            ),
            0
         ));
         list.add(new GuideCard(
            "步骤 2",
            "先选所需假人，再拖积木编排流程",
            List.of(
               "• 在编辑页顶部「所需假人」栏点击「+ 选择」勾选本工作流用到的假人；左侧「假人」积木栏只显示已选假人。",
               "• 拖入画布的假人积木，左键打开弹窗即可直接切换「上线假人 / 下线假人」；拖入的指令和红石积木，在左键弹窗里从已选假人中挑选执行目标。",
               "• 总览页支持「本地工作流」与「服务端工作流」切换，本地工作流可一键上传服务端，服务端工作流可直接操作运行。"
            ),
            0
         ));
         list.add(new GuideCard(
            "步骤 3",
            "自定义命名、排序与定时运行",
            List.of(
               "• 工坊不自带工作流，支持自由新建、自定义名称与两个开关按钮名称，并可在总览页按住卡片拖动调序。",
               "• 左键点击总览页卡片上的「定时」按钮打开弹窗完成定时配置后，即可解锁「定时运行」按钮。"
            ),
            1
         ));
      }
      return list;
   }

   private int computeCardsTotalHeight(List<GuideCard> cards, int contentW) {
      int total = 4;
      int textMaxW = Math.max(120, contentW - 22);
      for (GuideCard c : cards) {
         int linesCount = 0;
         for (String raw : c.lines()) {
            linesCount += UiHelper.wrapText(this.font, raw, textMaxW).size();
         }
         total += 24 + linesCount * 11 + 10;
      }
      return total;
   }

   @Override
   protected void renderScaled(GuiGraphics g, int mouseX, int mouseY, float delta) {
      ThemeManager.Theme theme = ThemeManager.current();
      ClientConfig cfg = ClientConfig.get();

      UiHelper.drawWindow(g, 0, 0, this.canvasW, this.canvasH, theme, theme.gold());
      UiHelper.drawHeader(g, 1, 1, this.canvasW - 2, 26, theme);

      UiHelper.drawAnimatedHubIcon(g, 9, 6, 14);
      g.drawString(this.font, "自动工坊 · 使用前必读与操作指南", 28, 9, theme.text(), false);

      boolean closeHov = UiHelper.hit((double)mouseX, (double)mouseY, this.canvasW - 22, 5, 16, 16);
      UiHelper.drawCloseButton(g, this.font, this.canvasW - 22, 5, closeHov, theme);

      int tabY = 31;
      int tabW = (this.canvasW - 24) / 2;
      boolean mAct = "must_read".equals(this.activeTab);
      boolean uAct = "manual".equals(this.activeTab);

      boolean mHov = !this.scrollbar.isDragging() && UiHelper.hit((double)mouseX, (double)mouseY, 10, tabY, tabW, 16);
      UiHelper.drawSelectableButton(g, this.font, 10, tabY, tabW, 16, "使用前必读", theme.gold(), mAct, mHov, false);

      boolean uHov = !this.scrollbar.isDragging() && UiHelper.hit((double)mouseX, (double)mouseY, 14 + tabW, tabY, this.canvasW - 24 - tabW, 16);
      UiHelper.drawSelectableButton(g, this.font, 14 + tabW, tabY, this.canvasW - 24 - tabW, 16, "操作指南", theme.accent(), uAct, uHov, false);

      int boxX = 10;
      int boxY = 51;
      int boxW = this.canvasW - 20;
      int footerH = 30;
      int boxH = this.canvasH - boxY - footerH - 4;
      UiHelper.drawPanel(g, boxX, boxY, boxW, boxH, theme.panel(), theme.border());

      List<GuideCard> cards = this.currentCards();
      int innerW = boxW - 16;
      int textMaxW = Math.max(100, innerW - 18);
      int totalH = this.computeCardsTotalHeight(cards, innerW);
      int viewH = boxH - 6;
      int maxScroll = Math.max(0, totalH - viewH);
      this.scrollPx = Math.max(0, Math.min(this.scrollPx, maxScroll));

      g.enableScissor(boxX + 2, boxY + 3, boxX + boxW - 10, boxY + boxH - 3);
      int curY = boxY + 5 - this.scrollPx;
      for (GuideCard c : cards) {
         List<String> wrappedAll = new ArrayList<>();
         for (String raw : c.lines()) {
            wrappedAll.addAll(UiHelper.wrapText(this.font, raw, textMaxW));
         }
         int cardH = 21 + wrappedAll.size() * 11 + 5;
         int col = c.accentKind() == 2 ? theme.danger() : (c.accentKind() == 1 ? theme.gold() : theme.accent());

         g.fill(boxX + 4, curY, boxX + 4 + innerW, curY + cardH, UiHelper.blend(theme.bg(), col, 0.08F));
         UiHelper.drawOutline(g, boxX + 4, curY, innerW, cardH, UiHelper.blend(theme.border(), col, 0.55F));
         g.fill(boxX + 4, curY, boxX + 7, curY + cardH, col);

         UiHelper.drawPill(g, this.font, boxX + 10, curY + 3, c.badge(), UiHelper.blend(theme.panelAlt(), col, 0.24F), col);
         int titleX = boxX + 10 + this.font.width(c.badge()) + 12;
         g.drawString(this.font, UiHelper.truncate(this.font, c.title(), Math.max(40, boxX + 4 + innerW - titleX - 5)), titleX, curY + 6, col, false);

         int ly = curY + 20;
         for (String line : wrappedAll) {
            boolean isNoteWarn = line.contains("音符盒");
            g.drawString(this.font, line, boxX + 11, ly, isNoteWarn ? theme.danger() : theme.text(), false);
            ly += 11;
         }
         curY += cardH + 5;
      }
      g.disableScissor();
      this.scrollbar.render(g, boxX + boxW - 2, boxY + 3, viewH, this.scrollPx, viewH, totalH, mouseX, mouseY, true, theme);

      int fy = this.canvasH - footerH;
      g.fill(2, fy, this.canvasW - 2, fy + 1, theme.border());

      int okW = 78;
      int okX = this.canvasW - 10 - okW;
      int backW = 38;
      int backX = okX - 4 - backW;

      UiHelper.drawCheckbox(g, 10, fy + 9, cfg.hideWorkflowGuidePopup, false, theme);
      g.drawString(this.font, UiHelper.truncate(this.font, "下次不再弹出", backX - 28), 26, fy + 11, theme.text(), false);

      boolean backHov = !this.scrollbar.isDragging() && UiHelper.hit((double)mouseX, (double)mouseY, backX, fy + 6, backW, 18);
      UiHelper.drawButton(g, this.font, backX, fy + 6, backW, 18, "返回", theme.panelAlt(), theme.border(), theme.text(), backHov, false);

      boolean okHov = !this.scrollbar.isDragging() && UiHelper.hit((double)mouseX, (double)mouseY, okX, fy + 6, okW, 18);
      UiHelper.drawPrimaryButton(g, this.font, okX, fy + 6, okW, 18, "了解 · 进入", theme.accent(), okHov, false);
   }

   @Override
   protected boolean onScaledMouseScrolled(double mx, double my, double sx, double sy) {
      this.scrollPx = Math.max(0, this.scrollPx - (int)Math.signum(sy) * 22);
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

      if (UiHelper.hit(mx, my, this.canvasW - 24, 4, 20, 18)) {
         this.onClose();
         return true;
      }

      int tabY = 31;
      int tabW = (this.canvasW - 24) / 2;
      if (UiHelper.hit(mx, my, 10, tabY, tabW, 16)) {
         this.activeTab = "must_read";
         this.scrollPx = 0;
         return true;
      }
      if (UiHelper.hit(mx, my, 14 + tabW, tabY, this.canvasW - 24 - tabW, 16)) {
         this.activeTab = "manual";
         this.scrollPx = 0;
         return true;
      }

      int fy = this.canvasH - 30;
      int okW = 78;
      int okX = this.canvasW - 10 - okW;
      int backW = 38;
      int backX = okX - 4 - backW;
      if (UiHelper.hit(mx, my, 10, fy + 5, backX - 14, 20)) {
         ClientConfig cfg = ClientConfig.get();
         cfg.hideWorkflowGuidePopup = !cfg.hideWorkflowGuidePopup;
         ClientConfig.save();
         return true;
      }
      if (UiHelper.hit(mx, my, backX, fy + 6, backW, 18)) {
         this.onClose();
         return true;
      }
      if (UiHelper.hit(mx, my, okX, fy + 6, okW, 18)) {
         this.confirmAndProceed();
         return true;
      }
      return false;
   }

   private void confirmAndProceed() {
      if (this.onConfirmOpen != null) {
         this.onConfirmOpen.run();
      } else {
         this.onClose();
      }
   }

   @Override
   public void onClose() {
      if (this.minecraft != null) {
         this.minecraft.setScreen(this.returnTarget);
      }
   }
}
