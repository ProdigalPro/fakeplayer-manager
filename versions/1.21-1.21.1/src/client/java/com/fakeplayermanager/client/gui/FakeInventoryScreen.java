package com.fakeplayermanager.client.gui;

import com.fakeplayermanager.client.compat.QuickShulkerCompat;
import com.fakeplayermanager.client.config.ClientConfig;
import com.fakeplayermanager.client.config.ThemeManager;
import com.fakeplayermanager.client.state.ClientStateCache;
import com.fakeplayermanager.menu.FakeInventoryMenu;
import com.fakeplayermanager.menu.FakeInventoryOpenData;
import com.fakeplayermanager.model.FpmGson;
import com.fakeplayermanager.model.OnlineFakePlayerInfo;
import com.fakeplayermanager.model.QuickActionEntry;
import com.mojang.blaze3d.platform.InputConstants;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import com.fakeplayermanager.client.compat.KeyEvent;
import com.fakeplayermanager.client.compat.MouseButtonEvent;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.ShulkerBoxBlock;

/**
 * Compact 1:1 native GCA-aligned fake player inventory screen.
 * Supports configurable floating Ender Chest drawer placement (`right` vs `left_below_quick`),
 * configurable default-open states, scrollable Quick Actions drawer, JEI exclusion areas,
 * IPN-clear header, and smart return-to-manager navigation.
 */
public class FakeInventoryScreen extends AbstractContainerScreen<FakeInventoryMenu> {
   private static final int TAB_W = 76;
   private static final int TAB_H = 19;
   private static final int QUICK_DRAWER_W = 136;
   private static final int QUICK_DRAWER_H = 170;

   private boolean verificationTriggered = false;
   private boolean defaultsApplied = false;
   private boolean quickDrawerOpen = false;
   private boolean openingChildModal = false;
   private int quickScrollRow = 0;
   private final UiHelper.Scrollbar quickScrollbar = new UiHelper.Scrollbar();
   private List<Component> pendingTooltip = null;

   // Draggable floating QuickShulker window state
   private int shulkerWinX = 0;
   private int shulkerWinY = 0;
   private boolean shulkerPosInitialized = false;
   private boolean draggingShulker = false;
   private double shulkerDragOffX = 0.0;
   private double shulkerDragOffY = 0.0;
   private boolean skipNextShulkerRelease = false;
   private int lastKnownShulkerSlot = -1;

   public FakeInventoryScreen(FakeInventoryMenu menu, Inventory viewerInventory, Component title) {
      super(menu, viewerInventory, title);
      this.imageWidth = FakeInventoryMenu.GUI_WIDTH;
      this.imageHeight = FakeInventoryMenu.GUI_HEIGHT;
   }

   private boolean openedFromManager() {
      String src = this.menu.getOpenData().sourceLabel();
      return src != null && src.startsWith("管理器");
   }

   @Override
   protected void init() {
      super.init();
      int clampedLeft = Math.max(4, (this.width - this.imageWidth) / 2);
      int clampedTop = Math.max(4, (this.height - this.imageHeight) / 2);
      if (clampedLeft != this.leftPos || clampedTop != this.topPos) {
         this.leftPos = clampedLeft;
         this.topPos = clampedTop;
      }
      if (!this.shulkerPosInitialized) {
         this.positionDefaultShulkerWindow();
      } else {
         this.clampShulkerWindow();
      }

      if (!this.verificationTriggered) {
         this.verificationTriggered = true;
         if (!this.menu.isOfflineMode()) {
            ClientStateCache.beginInventoryVerification(this.menu.getOpenData().targetUuid());
         }
      }

      if (!this.defaultsApplied) {
         this.defaultsApplied = true;
         ClientConfig cfg = ClientConfig.get();
         boolean anyLeftEnderDefault = this.menu.isEnderDrawerOnLeft()
            && cfg.moduleEnderChestDrawer
            && (cfg.defaultOpenFakeEnderChest || cfg.defaultOpenViewerEnderChest);

         if (cfg.moduleQuickActions && !this.menu.isOfflineMode() && cfg.defaultOpenQuickDrawer && !anyLeftEnderDefault) {
            this.quickDrawerOpen = true;
         }
         if (cfg.moduleEnderChestDrawer) {
            if (cfg.defaultOpenFakeEnderChest) {
               this.menu.setFakeEnderChestOpen(true);
               this.sendMenuButton(FakeInventoryMenu.BTN_OPEN_FAKE_ENDER);
            }
            if (cfg.defaultOpenViewerEnderChest) {
               this.menu.setViewerEnderChestOpen(true);
               this.sendMenuButton(FakeInventoryMenu.BTN_OPEN_VIEWER_ENDER);
            }
         }
      }
   }

   private int enderTabX(int baseLeft) {
      return this.menu.isEnderDrawerOnLeft()
         ? baseLeft - 6 - TAB_W
         : baseLeft + FakeInventoryMenu.DRAWER_RIGHT_X;
   }

   private int enderDrawerX(int baseLeft) {
      return baseLeft + this.menu.getEnderDrawerX();
   }

   private int fakeEnderY(int baseTop) {
      return baseTop + this.menu.getFakeEnderDrawerY();
   }

   private int viewerEnderY(int baseTop) {
      return baseTop + this.menu.getViewerEnderDrawerY();
   }

   /**
    * When Ender Chest drawers are docked on the left AND Quick Actions drawer is open,
    * keep both Ender Chest tab buttons cleanly visible directly beneath the Quick Actions drawer
    * instead of hiding them.
    */
   private int fakeEnderTabY(int baseTop) {
      return (this.menu.isEnderDrawerOnLeft() && this.quickDrawerOpen)
         ? (baseTop + 201)
         : this.fakeEnderY(baseTop);
   }

   private int viewerEnderTabY(int baseTop) {
      return (this.menu.isEnderDrawerOnLeft() && this.quickDrawerOpen)
         ? (baseTop + 223)
         : this.viewerEnderY(baseTop);
   }

   private void positionDefaultShulkerWindow() {
      int sw = FakeInventoryMenu.SHULKER_WIN_W;
      int sh = FakeInventoryMenu.SHULKER_WIN_H;
      if (this.menu.isEnderDrawerOnLeft()) {
         this.shulkerWinX = this.leftPos + this.imageWidth + 6;
         this.shulkerWinY = this.topPos + 64;
      } else if (!this.quickDrawerOpen && this.leftPos - 6 - sw >= 4) {
         this.shulkerWinX = this.leftPos - 6 - sw;
         this.shulkerWinY = this.topPos + 54;
      } else {
         this.shulkerWinX = this.leftPos + (this.imageWidth - sw) / 2;
         this.shulkerWinY = this.topPos + 40;
      }
      this.shulkerPosInitialized = true;
      this.clampShulkerWindow();
   }

   private void clampShulkerWindow() {
      int maxX = Math.max(4, this.width - FakeInventoryMenu.SHULKER_WIN_W - 4);
      int maxY = Math.max(4, this.height - FakeInventoryMenu.SHULKER_WIN_H - 4);
      this.shulkerWinX = Math.max(4, Math.min(this.shulkerWinX, maxX));
      this.shulkerWinY = Math.max(4, Math.min(this.shulkerWinY, maxY));
   }

   boolean isPointInFloatingShulker(double mx, double my) {
      return this.menu.isShulkerOpen()
         && UiHelper.hit(mx, my, this.shulkerWinX, this.shulkerWinY, FakeInventoryMenu.SHULKER_WIN_W, FakeInventoryMenu.SHULKER_WIN_H);
   }

   private Slot findFloatingShulkerSlotAt(double mx, double my) {
      if (!this.menu.isShulkerOpen()) {
         return null;
      }
      for (Slot slot : this.menu.slots) {
         if (slot.index >= FakeInventoryMenu.SHULKER_START && slot.isActive()) {
            int sx = this.shulkerWinX + slot.x;
            int sy = this.shulkerWinY + slot.y;
            if (mx >= (double)(sx - 1) && mx < (double)(sx + 17) && my >= (double)(sy - 1) && my < (double)(sy + 17)) {
               return slot;
            }
         }
      }
      return null;
   }

   private Slot findBaseSlotAt(double mx, double my) {
      if (this.isPointInFloatingShulker(mx, my)) {
         return null;
      }
      for (Slot slot : this.menu.slots) {
         if (slot.index < FakeInventoryMenu.SHULKER_START && slot.isActive()) {
            int sx = this.leftPos + slot.x;
            int sy = this.topPos + slot.y;
            if (mx >= (double)(sx - 1) && mx < (double)(sx + 17) && my >= (double)(sy - 1) && my < (double)(sy + 17)) {
               return slot;
            }
         }
      }
      return null;
   }

   public int getJeiMainLeft() {
      return this.leftPos;
   }

   public int getJeiMainTop() {
      return this.topPos;
   }

   public int getJeiMainWidth() {
      return this.imageWidth;
   }

   public int getJeiMainHeight() {
      return this.imageHeight;
   }

   /**
    * Reports exact 1:1 screen-space bounds of ALL visible floating drawers, tabs & floating shulker window to JEI.
    */
   public List<Rect2i> getJeiExtraAreas() {
      List<Rect2i> areas = new ArrayList<>();
      ClientConfig cfg = ClientConfig.get();
      int x = this.leftPos;
      int y = this.topPos;

      if (cfg.moduleEnderChestDrawer) {
         boolean fakeOpen = this.menu.isFakeEnderChestOpen() && !(this.menu.isEnderDrawerOnLeft() && this.quickDrawerOpen);
         int fy = fakeOpen ? this.fakeEnderY(y) : this.fakeEnderTabY(y);
         int fx = fakeOpen ? this.enderDrawerX(x) : this.enderTabX(x);
         int fw = fakeOpen ? FakeInventoryMenu.DRAWER_W : TAB_W;
         int fh = fakeOpen ? FakeInventoryMenu.DRAWER_H : TAB_H;
         if (fx + fw > 0) {
            areas.add(new Rect2i(Math.max(0, fx - 3), Math.max(0, fy - 3), fw + 6, fh + 6));
         }

         boolean viewerOpen = this.menu.isViewerEnderChestOpen() && !(this.menu.isEnderDrawerOnLeft() && this.quickDrawerOpen);
         int vy = viewerOpen ? this.viewerEnderY(y) : this.viewerEnderTabY(y);
         int vx = viewerOpen ? this.enderDrawerX(x) : this.enderTabX(x);
         int vw = viewerOpen ? FakeInventoryMenu.DRAWER_W : TAB_W;
         int vh = viewerOpen ? FakeInventoryMenu.DRAWER_H : TAB_H;
         if (vx + vw > 0) {
            areas.add(new Rect2i(Math.max(0, vx - 3), Math.max(0, vy - 3), vw + 6, vh + 6));
         }
      }

      if (cfg.moduleQuickActions && !this.menu.isOfflineMode()) {
         int qy = y + 26;
         if (this.quickDrawerOpen) {
            int qx = x - 6 - QUICK_DRAWER_W;
            areas.add(new Rect2i(Math.max(0, qx - 3), Math.max(0, qy - 3), QUICK_DRAWER_W + 6, QUICK_DRAWER_H + 6));
         } else {
            int qx = x - 6 - TAB_W;
            if (qx >= 2) {
               areas.add(new Rect2i(Math.max(0, qx - 3), Math.max(0, qy - 3), TAB_W + 6, TAB_H + 6));
            }
         }
      }

      if (this.menu.isShulkerOpen()) {
         areas.add(new Rect2i(
            Math.max(0, this.shulkerWinX - 3),
            Math.max(0, this.shulkerWinY - 3),
            FakeInventoryMenu.SHULKER_WIN_W + 6,
            FakeInventoryMenu.SHULKER_WIN_H + 6
         ));
      }

      return areas;
   }

   @Override
   protected void renderBg(GuiGraphics g, float delta, int mouseX, int mouseY) {
      this.drawLayout(g, mouseX, mouseY);
      this.drawOpenShulkerSourceHighlight(g);
   }

   @Override
   public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float delta) {
      UiHelper.drawBackdrop(g, this.width, this.height, ThemeManager.current());
   }

   private boolean renderingFloatingShulkerSlots = false;

   @Override
   protected void renderSlot(GuiGraphics g, Slot slot) {
      if (slot.index >= FakeInventoryMenu.SHULKER_START && !this.renderingFloatingShulkerSlots) {
         return;
      }
      super.renderSlot(g, slot);
   }

   private void renderFloatingShulkerSlots(GuiGraphics g, int mouseX, int mouseY) {
      this.renderingFloatingShulkerSlots = true;
      g.pose().pushPose();
      g.pose().translate((float)this.shulkerWinX, (float)this.shulkerWinY, 0.0F);
      int localMx = mouseX - this.shulkerWinX;
      int localMy = mouseY - this.shulkerWinY;
      try {
         for (Slot slot : this.menu.slots) {
            if (slot.index >= FakeInventoryMenu.SHULKER_START && slot.isActive()) {
               super.renderSlot(g, slot);
               if (mouseX >= 0 && localMx >= slot.x - 1 && localMx < slot.x + 17 && localMy >= slot.y - 1 && localMy < slot.y + 17) {
                  g.fill(slot.x, slot.y, slot.x + 16, slot.y + 16, 0x60FFFFFF);
               }
            }
         }
      } finally {
         g.pose().popPose();
         this.renderingFloatingShulkerSlots = false;
      }
   }

   @Override
   public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
      int curShulkerSlot = this.menu.getOpenShulkerSourceSlot();
      if (curShulkerSlot != this.lastKnownShulkerSlot) {
         this.lastKnownShulkerSlot = curShulkerSlot;
         if (curShulkerSlot >= 0) {
            if (!this.shulkerPosInitialized) {
               this.positionDefaultShulkerWindow();
            } else {
               this.clampShulkerWindow();
            }
         } else {
            this.draggingShulker = false;
         }
      }

      this.pendingTooltip = null;
      boolean overShulker = this.isPointInFloatingShulker(mouseX, mouseY);
      int baseMx = overShulker ? -9999 : mouseX;
      int baseMy = overShulker ? -9999 : mouseY;
      super.render(g, baseMx, baseMy, delta);
      if (this.menu.isShulkerOpen()) {
         g.flush();
         g.pose().pushPose();
         g.pose().translate(0.0F, 0.0F, 260.0F);
         this.drawFloatingShulkerWindow(g, mouseX, mouseY);
         this.renderFloatingShulkerSlots(g, mouseX, mouseY);
         g.flush();
         ItemStack carried = this.menu.getCarried();
         if (!carried.isEmpty()) {
            g.pose().translate(0.0F, 0.0F, 120.0F);
            g.renderItem(carried, mouseX - 8, mouseY - 8);
            g.renderItemDecorations(this.font, carried, mouseX - 8, mouseY - 8);
            g.flush();
         }
         g.pose().popPose();
         if (overShulker) {
            this.hoveredSlot = this.findFloatingShulkerSlotAt(mouseX, mouseY);
         }
      }
      this.renderTooltip(g, mouseX, mouseY);
   }

   /**
    * Renders this inventory screen passively underneath a child modal popup (e.g. QuickActionEditScreen)
    * without triggering hover highlights or tooltips.
    */
   public void renderAsModalParent(GuiGraphics g, float delta) {
      this.pendingTooltip = null;
      super.render(g, -9999, -9999, delta);
      if (this.menu.isShulkerOpen()) {
         g.flush();
         g.pose().pushPose();
         g.pose().translate(0.0F, 0.0F, 260.0F);
         this.drawFloatingShulkerWindow(g, -9999, -9999);
         this.renderFloatingShulkerSlots(g, -9999, -9999);
         g.flush();
         g.pose().popPose();
      }
   }

   /**
    * Flushes custom button/drawer hover tooltips strictly above JEI via ScreenEvents.afterRender.
    */
   public void renderPostJeiTooltip(GuiGraphics g, int mouseX, int mouseY, float delta) {
      if (this.pendingTooltip != null && this.hoveredSlot == null) {
         g.flush();
         g.renderComponentTooltip(this.font, this.pendingTooltip, mouseX, mouseY);
         
      }
   }

   private void drawLayout(GuiGraphics g, int mouseX, int mouseY) {
      ThemeManager.Theme theme = ThemeManager.current();
      ClientConfig cfg = ClientConfig.get();
      FakeInventoryOpenData data = this.menu.getOpenData();
      boolean offline = this.menu.isOfflineMode();
      boolean onLeft = this.menu.isEnderDrawerOnLeft();
      int x = this.leftPos;
      int y = this.topPos;
      int w = this.imageWidth;
      int h = this.imageHeight;

      // ==================== CENTER MAIN PANEL (COMPACT GCA-ALIGNED) ====================
      UiHelper.drawWindow(g, x, y, w, h, theme);
      UiHelper.drawHeader(g, x + 1, y + 1, w - 2, 21, theme);

      UiHelper.drawPlayerHead(g, data.targetUuid(), data.targetName(), x + 7, y + 5, 12);
      boolean showRecallBtn = !offline && ClientStateCache.canOperateFakePlayers();
      int nameMaxW = showRecallBtn ? (w - 82) : (w - 32);
      g.drawString(this.font, UiHelper.truncate(this.font, data.displayName(), nameMaxW), x + 23, y + 7, theme.text(), false);

      if (showRecallBtn) {
         int recW = 48;
         int recX = x + w - 6 - recW;
         int recY = y + 4;
         boolean recHov = UiHelper.hit((double)mouseX, (double)mouseY, recX, recY, recW, 14);
         UiHelper.drawButton(
            g, this.font, recX, recY, recW, 14, "一键下线",
            theme.panelAlt(), recHov ? theme.danger() : UiHelper.blend(theme.border(), theme.danger(), 0.55F),
            theme.danger(), recHov, false
         );
         if (recHov) {
            this.pendingTooltip = UiHelper.buildCommandTooltip(
               "一键下线假人",
               "/player " + data.targetName() + " kill",
               "立即召回下线该假人并保存其背包，关闭当前背包界面"
            );
         }
      }

      // Equipment row (4 armor + offhand) + live HP/Food or Offline tag
      for (int i = 0; i < 4; i++) {
         UiHelper.drawSlot(g, x + FakeInventoryMenu.GRID_X + i * 18 - 1, y + FakeInventoryMenu.FAKE_EQUIP_Y - 1, false, theme);
      }
      UiHelper.drawSlot(g, x + FakeInventoryMenu.GRID_X + 5 * 18 - 1, y + FakeInventoryMenu.FAKE_EQUIP_Y - 1, false, theme);

      int statX = x + FakeInventoryMenu.GRID_X + 6 * 18 + 2;
      if (offline) {
         UiHelper.drawPill(g, this.font, statX, y + FakeInventoryMenu.FAKE_EQUIP_Y + 2, "休眠存档", UiHelper.blend(theme.panelAlt(), theme.gold(), 0.22F), theme.gold());
      } else {
         OnlineFakePlayerInfo live = ClientStateCache.getOnlineInfoForTab(data.targetUuid(), data.targetName());
         if (live != null) {
            g.drawString(this.font, String.format(Locale.ROOT, "生命 %.0f", live.health), statX, y + FakeInventoryMenu.FAKE_EQUIP_Y, theme.text(), false);
            g.drawString(this.font, "饱食 " + live.food, statX, y + FakeInventoryMenu.FAKE_EQUIP_Y + 9, theme.muted(), false);
         } else {
            g.drawString(this.font, UiHelper.truncate(this.font, data.targetName(), 52), statX, y + FakeInventoryMenu.FAKE_EQUIP_Y + 4, theme.muted(), false);
         }
      }

      // Fake Player 9x3 main inventory + 9x1 hotbar
      int selectedSlot = this.menu.getFakeSelectedHotbar();
      this.drawSlotGrid(g, x + FakeInventoryMenu.GRID_X, y + FakeInventoryMenu.FAKE_INV_Y, 9, 3, -1, theme);
      this.drawSlotGrid(g, x + FakeInventoryMenu.GRID_X, y + FakeInventoryMenu.FAKE_HOTBAR_Y, 9, 1, selectedSlot, theme);

      // 1..9 active hand selector strip
      int selY = y + FakeInventoryMenu.FAKE_SELECTOR_Y;
      for (int col = 0; col < 9; col++) {
         int bx = x + FakeInventoryMenu.GRID_X + col * 18;
         boolean active = col == selectedSlot;
         boolean hov = UiHelper.hit((double)mouseX, (double)mouseY, bx, selY, 16, 12);
         UiHelper.drawSelectableButton(g, this.font, bx, selY, 16, 12, String.valueOf(col + 1), theme.accent(), active, hov, false);
         if (hov) {
            this.pendingTooltip = UiHelper.buildCommandTooltip("切换假人主手", "快捷栏第 " + (col + 1) + " 格", "点击立即将假人主手切换到该快捷栏格");
         }
      }

      // Divider between Fake Inventory & My Inventory
      g.fill(x + 8, y + 137, x + w - 8, y + 138, theme.border());
      g.drawString(this.font, "我的背包", x + FakeInventoryMenu.GRID_X, y + 141, theme.muted(), false);
      String statusTag = offline ? "离线编辑 · 关闭自动保存" : ClientStateCache.getLastVerifyStatus();
      if (!statusTag.isEmpty()) {
         String clipped = UiHelper.truncate(this.font, statusTag, 116);
         int tagColor = offline ? theme.gold() : theme.accent();
         g.drawString(this.font, clipped, x + w - FakeInventoryMenu.GRID_X - this.font.width(clipped), y + 141, tagColor, false);
      }

      // Viewer 9x3 main inventory + 9x1 hotbar
      this.drawSlotGrid(g, x + FakeInventoryMenu.GRID_X, y + FakeInventoryMenu.VIEWER_INV_Y, 9, 3, -1, theme);
      this.drawSlotGrid(g, x + FakeInventoryMenu.GRID_X, y + FakeInventoryMenu.VIEWER_HOTBAR_Y, 9, 1, -1, theme);

      // Bottom footer (with quick Ender Chest side-swap button!)
      g.drawString(this.font, cfg.moduleEnderChestDrawer ? "Shift+点击转移" : "Shift+点击快捷转移", x + FakeInventoryMenu.GRID_X, y + h - 14, theme.muted(), false);
      int mgrBtnW = 48;
      int mgrBtnX = x + w - FakeInventoryMenu.GRID_X - mgrBtnW;
      int mgrBtnY = y + h - 18;
      if (cfg.moduleEnderChestDrawer) {
         int swapBtnW = 40;
         int swapBtnX = mgrBtnX - 4 - swapBtnW;
         boolean swapHov = UiHelper.hit((double)mouseX, (double)mouseY, swapBtnX, mgrBtnY, swapBtnW, 14);
         UiHelper.drawButton(
            g, this.font, swapBtnX, mgrBtnY, swapBtnW, 14, "⇄ 换边",
            theme.panelAlt(), swapHov ? theme.accent() : theme.border(), theme.text(), swapHov, false
         );
         if (swapHov) {
            this.pendingTooltip = UiHelper.buildCommandTooltip(
               onLeft ? "末影箱移至右侧悬浮" : "末影箱移至快捷指令下方",
               "当前位置：" + (onLeft ? "左侧 · 快捷指令下方" : "右侧悬浮"),
               "点击立即切换假人与我的末影箱悬浮开关停靠位置"
            );
         }
      }
      boolean mgrHov = UiHelper.hit((double)mouseX, (double)mouseY, mgrBtnX, mgrBtnY, mgrBtnW, 14);
      UiHelper.drawButton(
         g, this.font, mgrBtnX, mgrBtnY, mgrBtnW, 14, this.openedFromManager() ? "返回主页" : "管理中枢",
         theme.panelAlt(), mgrHov ? theme.accent() : theme.border(), theme.text(), mgrHov, false
      );
      if (mgrHov) {
         this.pendingTooltip = UiHelper.buildCommandTooltip(
            this.openedFromManager() ? "返回假人综合管理中枢" : "打开假人综合管理中枢",
            "快捷键 E / Esc / F7",
            this.openedFromManager() ? "保存并关闭背包，返回管理中枢主页" : "关闭背包并打开假人综合管理中枢主界面"
         );
      }

      // ==================== FLOATING ENDER CHEST SWITCHES & DRAWERS (RIGHT OR LEFT-BELOW-QUICK) ====================
      if (cfg.moduleEnderChestDrawer) {
         int tabX = this.enderTabX(x);
         int drwX = this.enderDrawerX(x);
         String fakeArrow = onLeft ? "◂ 假人末影箱" : "假人末影箱 ▸";
         String myArrow = onLeft ? "◂ 我的末影箱" : "我的末影箱 ▸";
         boolean leftQuickBlockingDrawer = onLeft && this.quickDrawerOpen;

         // 1. Fake Ender Chest floating switch / drawer
         boolean fakeDrawerOpen = this.menu.isFakeEnderChestOpen() && !leftQuickBlockingDrawer;
         if (!fakeDrawerOpen) {
            int fy = this.fakeEnderTabY(y);
            boolean hov = UiHelper.hit((double)mouseX, (double)mouseY, tabX, fy, TAB_W, TAB_H);
            UiHelper.drawButton(
               g, this.font, tabX, fy, TAB_W, TAB_H, fakeArrow,
               theme.panel(), theme.border(), theme.text(), hov, false
            );
            if (hov) {
               this.pendingTooltip = UiHelper.buildCommandTooltip("展开假人末影箱", "", "展开该假人的 27 格末影箱（可在设置中调整左右位置与默认展开）");
            }
         } else {
            int fy = this.fakeEnderY(y);
            UiHelper.drawWindow(g, drwX, fy, FakeInventoryMenu.DRAWER_W, FakeInventoryMenu.DRAWER_H, theme, theme.accent());
            UiHelper.drawHeader(g, drwX + 1, fy + 1, FakeInventoryMenu.DRAWER_W - 2, 15, theme);
            g.drawString(this.font, "假人末影箱 (27)", drwX + 7, fy + 4, theme.accent(), false);
            boolean closeHov = UiHelper.hit((double)mouseX, (double)mouseY, drwX + FakeInventoryMenu.DRAWER_W - 34, fy + 2, 30, 12);
            UiHelper.drawButton(
               g, this.font, drwX + FakeInventoryMenu.DRAWER_W - 34, fy + 2, 30, 12, "收起",
               theme.panelAlt(), theme.border(), theme.text(), closeHov, false
            );
            if (closeHov) {
               this.pendingTooltip = UiHelper.buildCommandTooltip("收起假人末影箱", "", "折叠假人末影箱面板");
            }
            this.drawSlotGrid(g, drwX + 8, fy + 18, 9, 3, -1, theme);
         }

         // 2. Viewer Ender Chest floating switch / drawer
         boolean viewerDrawerOpen = this.menu.isViewerEnderChestOpen() && !leftQuickBlockingDrawer;
         if (!viewerDrawerOpen) {
            int vy = this.viewerEnderTabY(y);
            boolean hov = UiHelper.hit((double)mouseX, (double)mouseY, tabX, vy, TAB_W, TAB_H);
            UiHelper.drawButton(
               g, this.font, tabX, vy, TAB_W, TAB_H, myArrow,
               theme.panel(), theme.border(), theme.text(), hov, false
            );
            if (hov) {
               this.pendingTooltip = UiHelper.buildCommandTooltip("展开我的末影箱", "", "展开你的 27 格末影箱，支持直接互传（可在设置中调整位置与默认展开）");
            }
         } else {
            int vy = this.viewerEnderY(y);
            UiHelper.drawWindow(g, drwX, vy, FakeInventoryMenu.DRAWER_W, FakeInventoryMenu.DRAWER_H, theme, theme.accent());
            UiHelper.drawHeader(g, drwX + 1, vy + 1, FakeInventoryMenu.DRAWER_W - 2, 15, theme);
            g.drawString(this.font, "我的末影箱 (27)", drwX + 7, vy + 4, theme.accent(), false);
            boolean closeHov = UiHelper.hit((double)mouseX, (double)mouseY, drwX + FakeInventoryMenu.DRAWER_W - 34, vy + 2, 30, 12);
            UiHelper.drawButton(
               g, this.font, drwX + FakeInventoryMenu.DRAWER_W - 34, vy + 2, 30, 12, "收起",
               theme.panelAlt(), theme.border(), theme.text(), closeHov, false
            );
            if (closeHov) {
               this.pendingTooltip = UiHelper.buildCommandTooltip("收起我的末影箱", "", "折叠我的末影箱面板");
            }
            this.drawSlotGrid(g, drwX + 8, vy + 18, 9, 3, -1, theme);
         }
      }

      // ==================== FLOATING LEFT-SIDE QUICK ACTIONS DRAWER ====================
      if (cfg.moduleQuickActions && !offline) {
         int qy = y + 26;
         if (!this.quickDrawerOpen) {
            int qx = x - 6 - TAB_W;
            if (qx >= 2) {
               boolean hov = UiHelper.hit((double)mouseX, (double)mouseY, qx, qy, TAB_W, TAB_H);
               UiHelper.drawButton(
                  g, this.font, qx, qy, TAB_W, TAB_H, "◂ 快捷指令",
                  theme.panel(), theme.border(), theme.text(), hov, false
               );
               if (hov) {
                  this.pendingTooltip = UiHelper.buildCommandTooltip("展开快捷指令", "", "在左侧悬浮展开快捷指令栏（滚轮翻页 · 悬停查看指令 · 右键编辑/删除）");
               }
            }
         } else {
            int qx = x - 6 - QUICK_DRAWER_W;
            UiHelper.drawWindow(g, qx, qy, QUICK_DRAWER_W, QUICK_DRAWER_H, theme);
            UiHelper.drawHeader(g, qx + 1, qy + 1, QUICK_DRAWER_W - 2, 15, theme);
            g.drawString(this.font, "快捷指令", qx + 6, qy + 4, theme.accent(), false);

            boolean addHov = UiHelper.hit((double)mouseX, (double)mouseY, qx + QUICK_DRAWER_W - 52, qy + 2, 18, 12);
            UiHelper.drawButton(
               g, this.font, qx + QUICK_DRAWER_W - 52, qy + 2, 18, 12, "+",
               theme.panelAlt(), addHov ? theme.accent() : theme.border(), theme.text(), addHov, false
            );
            if (addHov) {
               this.pendingTooltip = UiHelper.buildCommandTooltip("添加快捷指令", "", "点击自由新增一条自定义中文快捷指令");
            }

            boolean closeHov = UiHelper.hit((double)mouseX, (double)mouseY, qx + QUICK_DRAWER_W - 32, qy + 2, 28, 12);
            UiHelper.drawButton(
               g, this.font, qx + QUICK_DRAWER_W - 32, qy + 2, 28, 12, "收起",
               theme.panelAlt(), theme.border(), theme.text(), closeHov, false
            );

            List<QuickActionEntry> actions = ClientStateCache.getQuickActions();
            int totalRows = (actions.size() + 1) / 2;
            int visibleRows = 6;
            this.quickScrollRow = Math.max(0, Math.min(this.quickScrollRow, Math.max(0, totalRows - visibleRows)));

            String execName = (this.minecraft != null && this.minecraft.player != null) ? this.minecraft.player.getGameProfile().getName() : "@s";
            double lx = (this.minecraft != null && this.minecraft.player != null) ? this.minecraft.player.getX() : Double.NaN;
            double ly = (this.minecraft != null && this.minecraft.player != null) ? this.minecraft.player.getEyeY() : Double.NaN;
            double lz = (this.minecraft != null && this.minecraft.player != null) ? this.minecraft.player.getZ() : Double.NaN;

            int startIdx = this.quickScrollRow * 2;
            int endIdx = Math.min(actions.size(), startIdx + visibleRows * 2);
            for (int i = startIdx; i < endIdx; i++) {
               QuickActionEntry qa = actions.get(i);
               int rel = i - startIdx;
               int col = rel % 2;
               int row = rel / 2;
               int bx = qx + 6 + col * 62;
               int by = qy + 20 + row * 24;
               boolean hov = UiHelper.hit((double)mouseX, (double)mouseY, bx, by, 58, 20);
               UiHelper.drawButton(
                  g, this.font, bx, by, 58, 20, qa.getChineseLabel(),
                  theme.panelAlt(), theme.border(), theme.text(), hov, false
               );
               if (hov) {
                  this.pendingTooltip = UiHelper.buildQuickActionTooltip(qa, data.targetName(), execName, lx, ly, lz, true);
               }
            }
            this.quickScrollbar.render(g, qx + QUICK_DRAWER_W - 2, qy + 20, visibleRows * 24 - 4, this.quickScrollRow, visibleRows, totalRows, mouseX, mouseY, true, theme);
         }
      }
   }

   private void drawOpenShulkerSourceHighlight(GuiGraphics g) {
      if (!this.menu.isShulkerOpen()) {
         return;
      }
      int srcIdx = this.menu.getOpenShulkerSourceSlot();
      if (srcIdx < 0 || srcIdx >= FakeInventoryMenu.SHULKER_START || srcIdx >= this.menu.slots.size()) {
         return;
      }
      Slot src = this.menu.slots.get(srcIdx);
      if (!src.isActive()) {
         return;
      }
      ThemeManager.Theme theme = ThemeManager.current();
      int sx = this.leftPos + src.x - 1;
      int sy = this.topPos + src.y - 1;
      int accent = resolveShulkerAccent(this.menu.getOpenShulkerStack(), theme.gold());
      g.fill(sx, sy, sx + 18, sy + 18, UiHelper.withAlpha(accent, 52));
      UiHelper.drawOutline(g, sx, sy, 18, 18, accent);
   }

   private void drawFloatingShulkerWindow(GuiGraphics g, int mouseX, int mouseY) {
      ThemeManager.Theme theme = ThemeManager.current();
      int sx = this.shulkerWinX;
      int sy = this.shulkerWinY;
      int sw = FakeInventoryMenu.SHULKER_WIN_W;
      int sh = FakeInventoryMenu.SHULKER_WIN_H;
      ItemStack shulkerStack = this.menu.getOpenShulkerStack();
      int accent = resolveShulkerAccent(shulkerStack, theme.accent());

      UiHelper.drawWindow(g, sx, sy, sw, sh, theme, accent);
      UiHelper.drawHeader(g, sx + 1, sy + 1, sw - 2, 16, theme);
      g.fill(sx + 1, sy + 1, sx + 4, sy + 17, accent);

      String title = !shulkerStack.isEmpty() ? shulkerStack.getHoverName().getString() : "潜影盒";
      String region = this.menu.getOpenShulkerRegionLabel();
      int closeX = sx + sw - 17;
      int closeY = sy + 1;
      int regionW = this.font.width(region) + 6;
      int regionX = closeX - 3 - regionW;
      g.fill(regionX, sy + 3, regionX + regionW, sy + 14, UiHelper.blend(theme.panelAlt(), accent, 0.22F));
      UiHelper.drawOutline(g, regionX, sy + 3, regionW, 11, UiHelper.blend(theme.border(), accent, 0.45F));
      UiHelper.drawCenteredText(g, this.font, region, regionX, sy + 3, regionW, 11, theme.text());

      int titleMaxW = Math.max(30, regionX - (sx + 7) - 3);
      g.drawString(this.font, UiHelper.truncate(this.font, title, titleMaxW), sx + 7, sy + 5, theme.text(), false);

      boolean closeHov = UiHelper.hit((double)mouseX, (double)mouseY, closeX, closeY, 16, 16);
      UiHelper.drawCloseButton(g, this.font, closeX, closeY, closeHov, theme);
      if (closeHov) {
         this.pendingTooltip = UiHelper.buildCommandTooltip("关闭潜影盒悬浮窗", "快捷键 Esc", "关闭当前悬浮潜影盒（自动保存并解锁原潜影盒格）");
      } else if (UiHelper.hit((double)mouseX, (double)mouseY, sx + 1, sy + 1, closeX - sx - 1, 16)) {
         this.pendingTooltip = UiHelper.buildCommandTooltip(title + " · " + region, "按住标题栏可自由拖动", "支持直接拖拽、Shift+点击转移物品；点击其他潜影盒可快速切换");
      }

      this.drawSlotGrid(g, sx + 8, sy + 18, 9, 3, -1, theme);
   }

   private static int resolveShulkerAccent(ItemStack stack, int fallback) {
      if (stack != null && !stack.isEmpty() && stack.getItem() instanceof BlockItem bi && bi.getBlock() instanceof ShulkerBoxBlock sb) {
         DyeColor color = sb.getColor();
         if (color == null) {
            return 0xFF976997; // classic undyed shulker purple
         }
         return switch (color) {
            case WHITE -> 0xFFD8DEE9;
            case ORANGE -> 0xFFE88A38;
            case MAGENTA -> 0xFFC755B8;
            case LIGHT_BLUE -> 0xFF56B4E9;
            case YELLOW -> 0xFFE6C24C;
            case LIME -> 0xFF79C43B;
            case PINK -> 0xFFE887A8;
            case GRAY -> 0xFF6B7280;
            case LIGHT_GRAY -> 0xFFA3ABB8;
            case CYAN -> 0xFF2EA3A8;
            case PURPLE -> 0xFF8B5CF6;
            case BLUE -> 0xFF4A78D6;
            case BROWN -> 0xFF9C6644;
            case GREEN -> 0xFF4F8A3E;
            case RED -> 0xFFD9534F;
            case BLACK -> 0xFF4B5563;
         };
      }
      return fallback;
   }

   private void playShulkerSound(boolean open) {
      if (QuickShulkerCompat.isPlaySoundEnabled() && this.minecraft != null && this.minecraft.player != null) {
         this.minecraft.player.playSound(open ? SoundEvents.SHULKER_BOX_OPEN : SoundEvents.SHULKER_BOX_CLOSE, 0.5F, 1.0F);
      }
   }

   private boolean triggerToggleShulkerForSlot(Slot slot) {
      if (slot == null || slot.index < 0 || slot.index >= FakeInventoryMenu.SHULKER_START || !slot.isActive()) {
         return false;
      }
      ItemStack stack = slot.getItem();
      if (!FakeInventoryMenu.isShulkerBox(stack) || stack.getCount() != 1) {
         return false;
      }
      boolean wasSameOpen = this.menu.getOpenShulkerSourceSlot() == slot.index;
      if (wasSameOpen) {
         this.menu.closeShulkerClientPreview();
         this.lastKnownShulkerSlot = -1;
         this.draggingShulker = false;
         this.sendMenuButton(FakeInventoryMenu.BTN_CLOSE_SHULKER);
         this.playShulkerSound(false);
         return true;
      }
      this.menu.openShulkerClientPreview(slot.index);
      this.lastKnownShulkerSlot = slot.index;
      if (!this.shulkerPosInitialized) {
         this.positionDefaultShulkerWindow();
      } else {
         this.clampShulkerWindow();
      }
      this.sendMenuButton(FakeInventoryMenu.BTN_OPEN_SHULKER_BASE + slot.index);
      this.playShulkerSound(true);
      return true;
   }

   private void closeFloatingShulker() {
      if (!this.menu.isShulkerOpen()) {
         return;
      }
      this.menu.closeShulkerClientPreview();
      this.lastKnownShulkerSlot = -1;
      this.draggingShulker = false;
      this.sendMenuButton(FakeInventoryMenu.BTN_CLOSE_SHULKER);
      this.playShulkerSound(false);
   }

   private void drawSlotGrid(GuiGraphics g, int startX, int startY, int cols, int rows, int highlightCol, ThemeManager.Theme theme) {
      for (int r = 0; r < rows; r++) {
         for (int c = 0; c < cols; c++) {
            UiHelper.drawSlot(g, startX + c * 18 - 1, startY + r * 18 - 1, c == highlightCol, theme);
         }
      }
   }

   @Override
   protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
   }

   @Override
   protected boolean hasClickedOutside(double mouseX, double mouseY, int leftPos, int topPos, int mouseButton) {
      if (this.isPointInFloatingShulker(mouseX, mouseY)) {
         return false;
      }
      boolean outsideMain = super.hasClickedOutside(mouseX, mouseY, leftPos, topPos, mouseButton);
      if (!outsideMain) {
         return false;
      }
      int left = this.leftPos;
      int top = this.topPos;
      ClientConfig cfg = ClientConfig.get();
      if (cfg.moduleEnderChestDrawer) {
         boolean leftQuickBlocking = this.menu.isEnderDrawerOnLeft() && this.quickDrawerOpen;
         boolean fakeOpen = this.menu.isFakeEnderChestOpen() && !leftQuickBlocking;
         int fy = fakeOpen ? this.fakeEnderY(top) : this.fakeEnderTabY(top);
         int fx = fakeOpen ? this.enderDrawerX(left) : this.enderTabX(left);
         int fw = fakeOpen ? FakeInventoryMenu.DRAWER_W : TAB_W;
         int fh = fakeOpen ? FakeInventoryMenu.DRAWER_H : TAB_H;
         if (UiHelper.hit(mouseX, mouseY, fx, fy, fw, fh)) {
            return false;
         }
         boolean viewerOpen = this.menu.isViewerEnderChestOpen() && !leftQuickBlocking;
         int vy = viewerOpen ? this.viewerEnderY(top) : this.viewerEnderTabY(top);
         int vx = viewerOpen ? this.enderDrawerX(left) : this.enderTabX(left);
         int vw = viewerOpen ? FakeInventoryMenu.DRAWER_W : TAB_W;
         int vh = viewerOpen ? FakeInventoryMenu.DRAWER_H : TAB_H;
         if (UiHelper.hit(mouseX, mouseY, vx, vy, vw, vh)) {
            return false;
         }
      }
      if (cfg.moduleQuickActions && !this.menu.isOfflineMode()) {
         int qy = top + 26;
         if (!this.quickDrawerOpen) {
            if (UiHelper.hit(mouseX, mouseY, left - 6 - TAB_W, qy, TAB_W, TAB_H)) {
               return false;
            }
         } else if (UiHelper.hit(mouseX, mouseY, left - 6 - QUICK_DRAWER_W, qy, QUICK_DRAWER_W, QUICK_DRAWER_H)) {
            return false;
         }
      }
      return true;
   }

   private void sendMenuButton(int buttonId) {
      if (this.minecraft != null && this.minecraft.gameMode != null) {
         this.minecraft.gameMode.handleInventoryButtonClick(this.menu.containerId, buttonId);
      }
   }

   @Override
   public boolean mouseScrolled(double mx, double my, double sx, double sy) {
      if (this.quickDrawerOpen && !this.menu.isOfflineMode()) {
         int qx = this.leftPos - 6 - QUICK_DRAWER_W;
         int qy = this.topPos + 26;
         if (UiHelper.hit(mx, my, qx, qy, QUICK_DRAWER_W, QUICK_DRAWER_H)) {
            this.quickScrollRow = Math.max(0, this.quickScrollRow - (int)Math.signum(sy));
            return true;
         }
      }
      return super.mouseScrolled(mx, my, sx, sy);
   }

   @Override
   public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
      if (this.draggingShulker) {
         this.shulkerWinX = (int)Math.round(mx - this.shulkerDragOffX);
         this.shulkerWinY = (int)Math.round(my - this.shulkerDragOffY);
         this.clampShulkerWindow();
         return true;
      }
      int next = this.quickScrollbar.mouseDragged(my);
      if (next >= 0) {
         this.quickScrollRow = next;
         return true;
      }
      return super.mouseDragged(mx, my, button, dx, dy);
   }

   @Override
   public boolean mouseReleased(double mx, double my, int button) {
      if (this.draggingShulker) {
         this.draggingShulker = false;
         return true;
      }
      if (this.skipNextShulkerRelease) {
         this.skipNextShulkerRelease = false;
         return true;
      }
      if (this.quickScrollbar.mouseReleased()) {
         return true;
      }
      return super.mouseReleased(mx, my, button);
   }

   @Override
   public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
      if (keyCode == InputConstants.KEY_ESCAPE && this.menu.isShulkerOpen()) {
         this.closeFloatingShulker();
         return true;
      }
      if (QuickShulkerCompat.matchesOpenKeybind(keyCode, InputConstants.Type.KEYSYM)) {
         if (this.hoveredSlot != null && this.triggerToggleShulkerForSlot(this.hoveredSlot)) {
            return true;
         }
      }
      return super.keyPressed(keyCode, scanCode, modifiers);
   }

   private long lastInvClickMs = 0L;
   private int lastInvClickBtn = -1;
   private double lastInvClickX = -9999.0;
   private double lastInvClickY = -9999.0;

   @Override
   public boolean mouseClicked(double mx, double my, int button) {
      long now = System.currentTimeMillis();
      boolean doubled = button == this.lastInvClickBtn
         && (now - this.lastInvClickMs) < 250L
         && Math.hypot(mx - this.lastInvClickX, my - this.lastInvClickY) < 4.0;
      this.lastInvClickMs = now;
      this.lastInvClickBtn = button;
      this.lastInvClickX = mx;
      this.lastInvClickY = my;

      MouseButtonEvent event = new MouseButtonEvent(mx, my, button);
      boolean isLeft = UiHelper.isLeftMouse(event);
      boolean isRight = UiHelper.isRightMouse(event);

      // 1. Draggable Floating Shulker Window takes top priority (zero click-through!)
      if (this.isPointInFloatingShulker(mx, my)) {
         int sx = this.shulkerWinX;
         int sy = this.shulkerWinY;
         int sw = FakeInventoryMenu.SHULKER_WIN_W;
         if (isLeft && UiHelper.hit(mx, my, sx + sw - 17, sy + 1, 16, 16)) {
            this.closeFloatingShulker();
            return true;
         }
         if (isLeft && UiHelper.hit(mx, my, sx + 1, sy + 1, sw - 18, 16)) {
            this.draggingShulker = true;
            this.shulkerDragOffX = mx - sx;
            this.shulkerDragOffY = my - sy;
            return true;
         }
         Slot hoveredShulkerSlot = this.findFloatingShulkerSlotAt(mx, my);
         if (hoveredShulkerSlot != null) {
            this.hoveredSlot = hoveredShulkerSlot;
            if (isLeft || isRight) {
               int clickButton = isRight ? 1 : 0;
               ClickType inputType = event.hasShiftDown() ? ClickType.QUICK_MOVE : (doubled && isLeft ? ClickType.PICKUP_ALL : ClickType.PICKUP);
               this.slotClicked(hoveredShulkerSlot, hoveredShulkerSlot.index, clickButton, inputType);
               this.skipNextShulkerRelease = true;
               return true;
            }
            if (event.button() == InputConstants.MOUSE_BUTTON_MIDDLE) {
               this.slotClicked(hoveredShulkerSlot, hoveredShulkerSlot.index, 2, ClickType.CLONE);
               this.skipNextShulkerRelease = true;
               return true;
            }
         }
         return true;
      }

      // 2. QuickShulker open trigger on ANY of the 4 inventory regions (before QuickShulker's ScreenMixin runs!)
      Slot baseSlot = this.findBaseSlotAt(mx, my);
      if (baseSlot != null) {
         ItemStack stack = baseSlot.getItem();
         if (FakeInventoryMenu.isShulkerBox(stack) && stack.getCount() == 1) {
            boolean rightClickTrigger = isRight && this.menu.getCarried().isEmpty() && QuickShulkerCompat.isRightClickOpenEnabled();
            boolean mouseBindTrigger = QuickShulkerCompat.matchesOpenKeybind(event.button(), InputConstants.Type.MOUSE);
            if (rightClickTrigger || mouseBindTrigger) {
               if (this.triggerToggleShulkerForSlot(baseSlot)) {
                  this.skipNextShulkerRelease = true;
                  return true;
               }
            }
         }
      }

      if (isLeft && this.quickDrawerOpen && !this.menu.isOfflineMode()) {
         int sb = this.quickScrollbar.mouseClicked(mx, my);
         if (sb >= 0) {
            this.quickScrollRow = sb;
            return true;
         }
      }
      int x = this.leftPos;
      int y = this.topPos;
      int w = this.imageWidth;
      int h = this.imageHeight;
      ClientConfig cfg = ClientConfig.get();

      // Header "一键下线" button (online fake players only)
      if (isLeft && !this.menu.isOfflineMode() && ClientStateCache.canOperateFakePlayers()) {
         int recW = 48;
         int recX = x + w - 6 - recW;
         int recY = y + 4;
         if (UiHelper.hit(mx, my, recX, recY, recW, 14)) {
            boolean returnToMgr = this.openedFromManager();
            ClientStateCache.sendPlayerAction("kill", this.menu.getOpenData().targetName(), "");
            if (this.minecraft != null) {
               if (this.minecraft.player != null) {
                  this.minecraft.player.closeContainer();
               }
               if (returnToMgr) {
                  this.minecraft.setScreen(new FakePlayerManagerScreen());
               }
            }
            return true;
         }
      }

      // Footer "⇄ 换边" & "返回主页 / 管理中枢" buttons
      int mgrBtnW = 48;
      int mgrBtnX = x + w - FakeInventoryMenu.GRID_X - mgrBtnW;
      int mgrBtnY = y + h - 18;
      if (isLeft && cfg.moduleEnderChestDrawer) {
         int swapBtnW = 40;
         int swapBtnX = mgrBtnX - 4 - swapBtnW;
         if (UiHelper.hit(mx, my, swapBtnX, mgrBtnY, swapBtnW, 14)) {
            cfg.enderDrawerPosition = this.menu.isEnderDrawerOnLeft() ? "right" : "left_below_quick";
            ClientConfig.save();
            ClientStateCache.syncInterceptPref();
            ClientStateCache.sendPlayerAction("open_inventory", this.menu.getOpenData().targetName(), this.openedFromManager() ? "force_fpm" : "force_fpm_world");
            return true;
         }
      }
      if (isLeft && UiHelper.hit(mx, my, mgrBtnX, mgrBtnY, mgrBtnW, 14)) {
         if (this.minecraft != null) {
            if (this.minecraft.player != null) {
               this.minecraft.player.closeContainer();
            }
            this.minecraft.setScreen(new FakePlayerManagerScreen());
         }
         return true;
      }

      // 1..9 active hand selector strip
      int selY = y + FakeInventoryMenu.FAKE_SELECTOR_Y;
      if (isLeft && my >= selY && my < selY + 12) {
         for (int col = 0; col < 9; col++) {
            int bx = x + FakeInventoryMenu.GRID_X + col * 18;
            if (UiHelper.hit(mx, my, bx, selY, 16, 12)) {
               this.sendMenuButton(FakeInventoryMenu.BTN_SELECT_HOTBAR_BASE + col);
               return true;
            }
         }
      }

      // Floating Ender Chest toggles (always visible even when Quick Actions is open on the left!)
      if (isLeft && cfg.moduleEnderChestDrawer) {
         int tabX = this.enderTabX(x);
         int drwX = this.enderDrawerX(x);
         boolean leftQuickBlocking = this.menu.isEnderDrawerOnLeft() && this.quickDrawerOpen;

         boolean fakeDrawerOpen = this.menu.isFakeEnderChestOpen() && !leftQuickBlocking;
         if (!fakeDrawerOpen) {
            int fy = this.fakeEnderTabY(y);
            if (UiHelper.hit(mx, my, tabX, fy, TAB_W, TAB_H)) {
               if (leftQuickBlocking) {
                  this.quickDrawerOpen = false;
               }
               this.menu.setFakeEnderChestOpen(true);
               this.sendMenuButton(FakeInventoryMenu.BTN_OPEN_FAKE_ENDER);
               return true;
            }
         } else {
            int fy = this.fakeEnderY(y);
            if (UiHelper.hit(mx, my, drwX + FakeInventoryMenu.DRAWER_W - 34, fy + 2, 30, 12)) {
               this.menu.setFakeEnderChestOpen(false);
               this.sendMenuButton(FakeInventoryMenu.BTN_CLOSE_FAKE_ENDER);
               return true;
            }
         }

         boolean viewerDrawerOpen = this.menu.isViewerEnderChestOpen() && !leftQuickBlocking;
         if (!viewerDrawerOpen) {
            int vy = this.viewerEnderTabY(y);
            if (UiHelper.hit(mx, my, tabX, vy, TAB_W, TAB_H)) {
               if (leftQuickBlocking) {
                  this.quickDrawerOpen = false;
               }
               this.menu.setViewerEnderChestOpen(true);
               this.sendMenuButton(FakeInventoryMenu.BTN_OPEN_VIEWER_ENDER);
               return true;
            }
         } else {
            int vy = this.viewerEnderY(y);
            if (UiHelper.hit(mx, my, drwX + FakeInventoryMenu.DRAWER_W - 34, vy + 2, 30, 12)) {
               this.menu.setViewerEnderChestOpen(false);
               this.sendMenuButton(FakeInventoryMenu.BTN_CLOSE_VIEWER_ENDER);
               return true;
            }
         }
      }

      // Left-side Quick Actions drawer (live fake players only)
      if (cfg.moduleQuickActions && !this.menu.isOfflineMode()) {
         int qy = y + 26;
         if (!this.quickDrawerOpen) {
            int qx = x - 6 - TAB_W;
            if (isLeft && qx >= 2 && UiHelper.hit(mx, my, qx, qy, TAB_W, TAB_H)) {
               // If ender chests are positioned on left, auto-collapse them so Quick Actions has clean space
               if (this.menu.isEnderDrawerOnLeft()) {
                  int openShulker = this.menu.getOpenShulkerSourceSlot();
                  if (this.menu.isFakeEnderChestOpen()) {
                     this.menu.setFakeEnderChestOpen(false);
                     if (openShulker >= FakeInventoryMenu.FAKE_ENDER_START && openShulker < FakeInventoryMenu.FAKE_ENDER_END) {
                        this.menu.closeShulkerClientPreview();
                        this.lastKnownShulkerSlot = -1;
                        this.draggingShulker = false;
                     }
                     this.sendMenuButton(FakeInventoryMenu.BTN_CLOSE_FAKE_ENDER);
                  }
                  if (this.menu.isViewerEnderChestOpen()) {
                     this.menu.setViewerEnderChestOpen(false);
                     if (openShulker >= FakeInventoryMenu.VIEWER_ENDER_START && openShulker < FakeInventoryMenu.VIEWER_ENDER_END) {
                        this.menu.closeShulkerClientPreview();
                        this.lastKnownShulkerSlot = -1;
                        this.draggingShulker = false;
                     }
                     this.sendMenuButton(FakeInventoryMenu.BTN_CLOSE_VIEWER_ENDER);
                  }
               }
               this.quickDrawerOpen = true;
               return true;
            }
         } else {
            int qx = x - 6 - QUICK_DRAWER_W;
            if (isLeft && UiHelper.hit(mx, my, qx + QUICK_DRAWER_W - 52, qy + 2, 18, 12)) {
               if (this.minecraft != null) {
                  this.openingChildModal = true;
                  this.minecraft.setScreen(new QuickActionEditScreen(this, -1, null));
               }
               return true;
            }
            if (isLeft && UiHelper.hit(mx, my, qx + QUICK_DRAWER_W - 32, qy + 2, 28, 12)) {
               this.quickDrawerOpen = false;
               return true;
            }
            List<QuickActionEntry> actions = ClientStateCache.getQuickActions();
            int startIdx = this.quickScrollRow * 2;
            int endIdx = Math.min(actions.size(), startIdx + 12);
            for (int i = startIdx; i < endIdx; i++) {
               int rel = i - startIdx;
               int col = rel % 2;
               int row = rel / 2;
               int bx = qx + 6 + col * 62;
               int by = qy + 20 + row * 24;
               if (UiHelper.hit(mx, my, bx, by, 58, 20)) {
                  QuickActionEntry qa = actions.get(i);
                  if (isRight) {
                     if (this.minecraft != null) {
                        this.openingChildModal = true;
                        this.minecraft.setScreen(new QuickActionEditScreen(this, i, qa));
                     }
                     return true;
                  } else if (isLeft) {
                     ClientStateCache.sendPlayerAction("quick_cmd", this.menu.getOpenData().targetName(), FpmGson.COMPACT.toJson(qa));
                     return true;
                  }
               }
            }
         }
      }

      return super.mouseClicked(mx, my, button);
   }

   @Override
   public void removed() {
      if (this.openingChildModal) {
         this.openingChildModal = false;
         return;
      }
      super.removed();
   }

   @Override
   public void onClose() {
      boolean returnToManager = this.openedFromManager();
      super.onClose();
      if (returnToManager && this.minecraft != null) {
         this.minecraft.setScreen(new FakePlayerManagerScreen());
      }
   }
}
