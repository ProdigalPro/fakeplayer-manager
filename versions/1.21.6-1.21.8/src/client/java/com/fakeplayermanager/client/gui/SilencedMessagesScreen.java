package com.fakeplayermanager.client.gui;

import com.fakeplayermanager.client.config.ClientConfig;
import com.fakeplayermanager.client.config.SilencedMessageLog;
import com.fakeplayermanager.client.config.ThemeManager;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import com.fakeplayermanager.client.compat.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/**
 * Compact sharp-angled Silenced Messages Log with hover tooltips for full timestamps/messages
 * and an interactive hover-widening draggable scrollbar.
 */
public class SilencedMessagesScreen extends ResponsiveFpmScreen {
   private static final DateTimeFormatter SHORT_FMT = DateTimeFormatter.ofPattern("HH:mm").withZone(ZoneId.systemDefault());
   private static final DateTimeFormatter FULL_FMT = DateTimeFormatter.ofPattern("MM-dd HH:mm:ss").withZone(ZoneId.systemDefault());
   private final Screen parent;
   private EditBox searchBox;
   private String searchQuery = "";
   private int scrollOffset = 0;
   private final UiHelper.Scrollbar scrollbar = new UiHelper.Scrollbar();
   private String copiedNotice = "";
   private List<Component> pendingTooltip = null;

   public SilencedMessagesScreen(Screen parent) {
      super(Component.literal("已静默消息记录"), 294, 258, 380, 388);
      this.parent = parent;
   }

   @Override
   protected int getTargetCanvasW(int availW, float userScale) {
      return switch (ClientConfig.normalizeWidthMode(ClientConfig.get().uiWidthMode)) {
         case "narrow" -> 300;
         case "wide" -> 372;
         default -> 330;
      };
   }

   @Override
   protected void initScaledWidgets() {
      this.searchBox = new EditBox(this.font, 10, 31, Math.max(100, this.canvasW - 118), 16, Component.literal("搜索消息..."));
      this.searchBox.setHint(Component.literal("搜索关键词 / 分类..."));
      this.searchBox.setValue(this.searchQuery);
      this.searchBox.setResponder(v -> {
         this.searchQuery = v;
         this.scrollOffset = 0;
      });
      this.addRenderableWidget(this.searchBox);
   }

   @Override
   protected void renderScaled(GuiGraphics g, int mouseX, int mouseY, float delta) {
      ThemeManager.Theme theme = ThemeManager.current();
      this.pendingTooltip = null;
      boolean allowHover = !this.scrollbar.isDragging();

      UiHelper.drawWindow(g, 0, 0, this.canvasW, this.canvasH, theme);
      UiHelper.drawHeader(g, 1, 1, this.canvasW - 2, 24, theme);
      g.drawString(this.font, "静默消息 · 今日 " + SilencedMessageLog.countToday() + " 条", 10, 8, theme.text(), false);

      UiHelper.drawButton(
         g, this.font, this.canvasW - 42, 4, 34, 16, "返回",
         theme.panelAlt(), theme.border(), theme.text(),
         allowHover && UiHelper.hit((double)mouseX, (double)mouseY, this.canvasW - 42, 4, 34, 16), false
      );
      UiHelper.drawButton(
         g, this.font, this.canvasW - 102, 31, 44, 16, "复制全",
         theme.panelAlt(), theme.accent(), theme.accent(),
         allowHover && UiHelper.hit((double)mouseX, (double)mouseY, this.canvasW - 102, 31, 44, 16), false
      );
      UiHelper.drawButton(
         g, this.font, this.canvasW - 54, 31, 44, 16, "清空",
         theme.panelAlt(), theme.danger(), theme.danger(),
         allowHover && UiHelper.hit((double)mouseX, (double)mouseY, this.canvasW - 54, 31, 44, 16), false
      );

      int listX = 10;
      int listY = 53;
      int listW = this.canvasW - 20;
      int listH = this.canvasH - 72;
      UiHelper.drawPanel(g, listX, listY, listW, listH, theme.panel(), theme.border());

      List<SilencedMessageLog.Entry> entries = SilencedMessageLog.getEntries(this.searchQuery);
      int rowH = 21;
      int visibleRows = Math.max(1, (listH - 4) / rowH);
      this.scrollOffset = Math.max(0, Math.min(this.scrollOffset, Math.max(0, entries.size() - visibleRows)));

      if (entries.isEmpty()) {
         UiHelper.drawCenteredText(g, this.font, "暂无被静默的消息记录（自动保留 7 天）", listX, listY, listW, listH, theme.muted());
         this.scrollbar.render(g, listX + listW - 2, listY + 2, listH - 4, 0, visibleRows, visibleRows, mouseX, mouseY, false, theme);
      } else {
         boolean hasScroll = entries.size() > visibleRows;
         int rightPad = hasScroll ? 10 : 4;
         g.enableScissor(listX + 1, listY + 1, listX + listW - rightPad, listY + listH - 1);

         for (int i = this.scrollOffset; i < Math.min(entries.size(), this.scrollOffset + visibleRows + 1); i++) {
            SilencedMessageLog.Entry e = entries.get(i);
            int ry = listY + 2 + (i - this.scrollOffset) * rowH;
            int rowW = listW - rightPad - 3;
            boolean inView = allowHover && mouseY >= listY + 1 && mouseY < listY + listH - 1 && mouseX < listX + listW - rightPad;
            boolean hov = inView && UiHelper.hit((double)mouseX, (double)mouseY, listX + 2, ry, rowW, rowH - 1);
            if (hov) {
               g.fill(listX + 2, ry, listX + 2 + rowW, ry + rowH - 1, theme.panelAlt());
            }

            String shortTime = SHORT_FMT.format(Instant.ofEpochSecond(e.timestamp));
            g.drawString(this.font, shortTime, listX + 5, ry + 6, theme.muted(), false);

            String catShort = SilencedMessageLog.categoryShortLabel(e.category);
            int pillX = listX + 36;
            UiHelper.drawPill(g, this.font, pillX, ry + 3, catShort, theme.panelAlt(), theme.accent());
            int msgX = pillX + this.font.width(catShort) + 12;

            int copyW = 30;
            int copyX = listX + 2 + rowW - copyW - 2;
            g.drawString(this.font, UiHelper.truncate(this.font, e.message, Math.max(36, copyX - msgX - 6)), msgX, ry + 6, theme.text(), false);

            boolean copyHov = inView && UiHelper.hit((double)mouseX, (double)mouseY, copyX, ry + 2, copyW, 16);
            UiHelper.drawButton(g, this.font, copyX, ry + 2, copyW, 16, "复制", theme.panelAlt(), theme.border(), theme.text(), copyHov, false);

            if (hov) {
               List<Component> tip = new ArrayList<>();
               tip.add(Component.literal(SilencedMessageLog.categoryLabel(e.category) + "  (" + e.source + ")").withStyle(ChatFormatting.WHITE, ChatFormatting.BOLD));
               tip.add(Component.literal("时间: " + FULL_FMT.format(Instant.ofEpochSecond(e.timestamp))).withStyle(ChatFormatting.GRAY));
               for (String wLine : UiHelper.wrapText(this.font, e.message, 190)) {
                  tip.add(Component.literal(wLine).withStyle(ChatFormatting.WHITE));
               }
               this.pendingTooltip = tip;
            }
         }

         g.disableScissor();
         this.scrollbar.render(g, listX + listW - 2, listY + 2, listH - 4, this.scrollOffset, visibleRows, entries.size(), mouseX, mouseY, true, theme);
      }

      String foot = !this.copiedNotice.isEmpty() ? this.copiedNotice : "悬停查看完整消息 · 仅影响本机聊天栏";
      g.drawString(this.font, UiHelper.truncate(this.font, foot, this.canvasW - 20), 10, this.canvasH - 14, !this.copiedNotice.isEmpty() ? theme.accent() : theme.muted(), false);
   }

   @Override
   protected void renderUnscaledOverlay(GuiGraphics g, int screenMouseX, int screenMouseY, float delta) {
      if (this.pendingTooltip != null && !this.scrollbar.isDragging()) {
         g.setComponentTooltipForNextFrame(this.font, this.pendingTooltip, screenMouseX, screenMouseY);
      }
   }

   @Override
   protected boolean onScaledMouseScrolled(double mx, double my, double sx, double sy) {
      this.scrollOffset = Math.max(0, this.scrollOffset - (int)Math.signum(sy));
      return true;
   }

   @Override
   protected boolean onScaledMouseDragged(MouseButtonEvent event, double dx, double dy) {
      int next = this.scrollbar.mouseDragged(event.y());
      if (next >= 0) {
         this.scrollOffset = next;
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
         this.scrollOffset = sb;
         return true;
      }

      if (UiHelper.hit(mx, my, this.canvasW - 42, 4, 34, 16)) {
         this.onClose();
         return true;
      }
      List<SilencedMessageLog.Entry> entries = SilencedMessageLog.getEntries(this.searchQuery);
      if (UiHelper.hit(mx, my, this.canvasW - 102, 31, 44, 16)) {
         StringBuilder sbTxt = new StringBuilder();
         for (SilencedMessageLog.Entry e : entries) {
            sbTxt.append("[")
               .append(FULL_FMT.format(Instant.ofEpochSecond(e.timestamp)))
               .append("] [")
               .append(SilencedMessageLog.categoryLabel(e.category))
               .append("] ")
               .append(e.message)
               .append("\n");
         }
         if (this.minecraft != null) {
            this.minecraft.keyboardHandler.setClipboard(sbTxt.toString());
         }
         this.copiedNotice = "已复制 " + entries.size() + " 条消息";
         return true;
      }
      if (UiHelper.hit(mx, my, this.canvasW - 54, 31, 44, 16)) {
         SilencedMessageLog.clearAll();
         this.copiedNotice = "已清空消息记录";
         return true;
      }

      int listX = 10;
      int listY = 53;
      int listW = this.canvasW - 20;
      int listH = this.canvasH - 72;
      int rowH = 21;
      int visibleRows = Math.max(1, (listH - 4) / rowH);
      boolean hasScroll = entries.size() > visibleRows;
      int rightPad = hasScroll ? 10 : 4;
      int rowW = listW - rightPad - 3;
      int copyW = 30;
      int copyX = listX + 2 + rowW - copyW - 2;

      if (my >= listY + 1 && my < listY + listH - 1 && mx < listX + listW - rightPad) {
         for (int i = this.scrollOffset; i < Math.min(entries.size(), this.scrollOffset + visibleRows + 1); i++) {
            int ry = listY + 2 + (i - this.scrollOffset) * rowH;
            if (UiHelper.hit(mx, my, copyX, ry + 2, copyW, 16)) {
               if (this.minecraft != null) {
                  this.minecraft.keyboardHandler.setClipboard(entries.get(i).message);
               }
               this.copiedNotice = "已复制该条消息";
               return true;
            }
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
