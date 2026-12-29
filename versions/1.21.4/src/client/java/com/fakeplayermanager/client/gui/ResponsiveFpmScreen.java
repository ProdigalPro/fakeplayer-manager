package com.fakeplayermanager.client.gui;

import com.fakeplayermanager.client.config.ClientConfig;
import com.fakeplayermanager.client.config.ThemeManager;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import com.fakeplayermanager.client.compat.KeyEvent;
import com.fakeplayermanager.client.compat.MouseButtonEvent;
import net.minecraft.network.chat.Component;

public abstract class ResponsiveFpmScreen extends Screen {
   private static final boolean JEI_LOADED = FabricLoader.getInstance().isModLoaded("jei");
   protected final int minCanvasW;
   protected final int minCanvasH;
   protected final int maxCanvasW;
   protected final int maxCanvasH;
   protected int canvasW;
   protected int canvasH;
   protected float uiScale = 1.0F;
   protected int offsetX = 0;
   protected int offsetY = 0;

   private boolean inPostJeiPass = false;
   private boolean preJeiCapturedPress = false;
   private long lastPreJeiClickMs = 0L;
   private int lastPreJeiClickButton = -1;
   private double lastPreJeiClickX = -9999.0;
   private double lastPreJeiClickY = -9999.0;

   protected ResponsiveFpmScreen(Component title, int minCanvasW, int minCanvasH, int maxCanvasW, int maxCanvasH) {
      super(title);
      this.minCanvasW = minCanvasW;
      this.minCanvasH = minCanvasH;
      this.maxCanvasW = Math.max(minCanvasW, maxCanvasW);
      this.maxCanvasH = Math.max(minCanvasH, maxCanvasH);
   }

   protected int getPreferredMinCanvasW() {
      return this.minCanvasW;
   }

   protected int getPreferredMaxCanvasW() {
      return this.maxCanvasW;
   }

   protected int getPreferredMinCanvasH() {
      return this.minCanvasH;
   }

   protected int getPreferredMaxCanvasH() {
      return this.maxCanvasH;
   }

   /**
    * Override to return an explicit target width (used by width presets so Narrow/Standard/Wide
    * genuinely produce visibly different screen widths on EVERY monitor resolution!).
    */
   protected int getTargetCanvasW(int availW, float userScale) {
      int minW = this.getPreferredMinCanvasW();
      int maxW = Math.max(minW, this.getPreferredMaxCanvasW());
      return Math.max(minW, Math.min(maxW, Math.round(availW / userScale)));
   }

   @Override
   public boolean isPauseScreen() {
      return ClientConfig.get().pauseInSingleplayerOnOpen;
   }

   /**
    * Whether this screen is a modal popup that should render strictly above JEI
    * without shifting JEI's layout.
    */
   public boolean isAboveJeiModal() {
      return false;
   }

   /**
    * Parent screen whose JEI anchor bounds are preserved while this modal is open
    * so JEI keeps its exact columns without reflowing.
    */
   public Screen getModalParentScreen() {
      return null;
   }

   /**
    * Returns [guiLeft, guiTop, guiXSize, guiYSize] in 1:1 Minecraft screen space for JEI.
    * Modals reuse their parent page's bounds (when viewport dimensions match) so opening a popup
    * never alters JEI's layout.
    */
   public int[] getJeiAnchorBounds() {
      if (this.isAboveJeiModal()) {
         Screen parent = this.getModalParentScreen();
         if (parent instanceof ResponsiveFpmScreen pFpm
            && pFpm.width == this.width
            && pFpm.height == this.height
            && pFpm.getGuiScreenWidth() > 0
            && pFpm.getGuiScreenHeight() > 0) {
            return pFpm.getJeiAnchorBounds();
         }
         if (parent instanceof FakeInventoryScreen inv
            && inv.width == this.width
            && inv.height == this.height
            && inv.getJeiMainWidth() > 0
            && inv.getJeiMainHeight() > 0) {
            return new int[]{inv.getJeiMainLeft(), inv.getJeiMainTop(), inv.getJeiMainWidth(), inv.getJeiMainHeight()};
         }
      }
      return new int[]{this.getGuiScreenLeft(), this.getGuiScreenTop(), this.getGuiScreenWidth(), this.getGuiScreenHeight()};
   }

   protected final void computeResponsiveLayout() {
      // Match the actual game GUI page dimensions with safe adaptive margins and JEI side reservation
      int margin = Math.min(14, Math.max(6, Math.min(this.width, this.height) / 28));
      int horizMargin = margin;
      if (JEI_LOADED) {
         int jeiReserve;
         if (this.width >= 600) {
            jeiReserve = 114;
         } else if (this.width >= 440) {
            jeiReserve = 72 + ((this.width - 440) * 42) / 160;
         } else if (this.width >= 360) {
            jeiReserve = 56 + ((this.width - 360) * 16) / 80;
         } else {
            jeiReserve = margin;
         }
         horizMargin = Math.max(margin, jeiReserve);
      }
      int availW = Math.max(220, this.width - horizMargin * 2);
      int availH = Math.max(170, this.height - margin * 2);
      float userScale = ClientConfig.get().resolveUiScaleFactor();

      int minW = this.getPreferredMinCanvasW();
      int maxW = Math.max(minW, this.getPreferredMaxCanvasW());
      int minH = this.getPreferredMinCanvasH();
      int maxH = Math.max(minH, this.getPreferredMaxCanvasH());

      int logicalAvailW = Math.max(210, Math.round(availW / userScale));
      int logicalAvailH = Math.max(160, Math.round(availH / userScale));

      int preferredW = Math.max(minW, Math.min(maxW, this.getTargetCanvasW(availW, userScale)));
      // Shrink canvas width cleanly down toward minW when game GUI page is narrower so text stays crisp at 1:1
      this.canvasW = Math.max(minW, Math.min(preferredW, logicalAvailW));
      this.canvasH = Math.max(minH, Math.min(maxH, logicalAvailH));

      float maxFitScale = Math.min((float)availW / (float)this.canvasW, (float)availH / (float)this.canvasH);
      this.uiScale = Math.max(0.45F, Math.min(userScale, maxFitScale));

      int drawnW = Math.round((float)this.canvasW * this.uiScale);
      int drawnH = Math.round((float)this.canvasH * this.uiScale);
      this.offsetX = Math.max(0, (this.width - drawnW) / 2);
      this.offsetY = Math.max(0, (this.height - drawnH) / 2);
   }

   @Override
   protected void init() {
      this.computeResponsiveLayout();
      this.initScaledWidgets();
   }

   protected void initScaledWidgets() {
   }

   protected double toVirtualX(double screenX) {
      return (screenX - (double)this.offsetX) / (double)this.uiScale;
   }

   protected double toVirtualY(double screenY) {
      return (screenY - (double)this.offsetY) / (double)this.uiScale;
   }

   protected int viewportMinVirtualX() {
      return (int)Math.ceil(this.toVirtualX(4.0));
   }

   protected int viewportMinVirtualY() {
      return (int)Math.ceil(this.toVirtualY(4.0));
   }

   protected int viewportMaxVirtualX() {
      return (int)Math.floor(this.toVirtualX((double)Math.max(8, this.width - 4)));
   }

   protected int viewportMaxVirtualY() {
      return (int)Math.floor(this.toVirtualY((double)Math.max(8, this.height - 4)));
   }

   public int getGuiScreenLeft() {
      return this.offsetX;
   }

   public int getGuiScreenTop() {
      return this.offsetY;
   }

   public int getGuiScreenWidth() {
      return Math.max(1, Math.round((float)this.canvasW * this.uiScale));
   }

   public int getGuiScreenHeight() {
      return Math.max(1, Math.round((float)this.canvasH * this.uiScale));
   }

   private MouseButtonEvent toVirtualEvent(MouseButtonEvent event) {
      return new MouseButtonEvent(this.toVirtualX(event.x()), this.toVirtualY(event.y()), event.button(), event.hasShiftDown(), event.hasControlDown(), event.hasAltDown());
   }

   @Override
   public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float delta) {
      UiHelper.drawBackdrop(g, this.width, this.height, ThemeManager.current());
   }

   @Override
   public final void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
      if (this.isAboveJeiModal()) {
         this.renderModalParentUnderneath(g, delta);
         return;
      }
      int vmx = (int)Math.round(this.toVirtualX((double)mouseX));
      int vmy = (int)Math.round(this.toVirtualY((double)mouseY));
      g.pose().pushPose();
      g.pose().translate((float)this.offsetX, (float)this.offsetY, 0.0F);
      if (this.uiScale != 1.0F) {
         g.pose().scale(this.uiScale, this.uiScale, 1.0F);
      }

      this.renderScaled(g, vmx, vmy, delta);
      super.render(g, vmx, vmy, delta);
      this.renderScaledForeground(g, vmx, vmy, delta);
      g.pose().popPose();
   }

   private void renderModalParentUnderneath(GuiGraphics g, float delta) {
      Screen parent = this.getModalParentScreen();
      if (parent == null || parent == this) {
         return;
      }
      if (parent.width != this.width || parent.height != this.height) {
         parent.resize(this.minecraft, this.width, this.height);
      }
      if (parent instanceof ResponsiveFpmScreen pFpm) {
         pFpm.renderAsModalParent(g, delta);
      } else if (parent instanceof FakeInventoryScreen pInv) {
         pInv.renderAsModalParent(g, delta);
      }
   }

   /**
    * Renders this screen passively as the visible parent page behind an open modal popup
    * (no hover highlight, no tooltips, no unscaled context menu overlay).
    */
   public final void renderAsModalParent(GuiGraphics g, float delta) {
      if (this.isAboveJeiModal()) {
         this.renderModalParentUnderneath(g, delta);
         g.flush();
      }
      g.pose().pushPose();
      g.pose().translate((float)this.offsetX, (float)this.offsetY, 0.0F);
      if (this.uiScale != 1.0F) {
         g.pose().scale(this.uiScale, this.uiScale, 1.0F);
      }
      this.renderScaled(g, -9999, -9999, delta);
      super.render(g, -9999, -9999, delta);
      this.renderScaledForeground(g, -9999, -9999, delta);
      g.pose().popPose();
   }

   /**
    * Executed via Fabric ScreenEvents.afterRender strictly AFTER JEI has rendered its overlays & tooltips.
    * Draws modal popups, context menus, secondary submenus, dropdowns, drag ghosts, and hover tooltips
    * on a fresh top stratum strictly above JEI without altering JEI's layout.
    */
   public final void renderPostJeiLayer(GuiGraphics g, int mouseX, int mouseY, float delta) {
      this.inPostJeiPass = true;
      try {
         int vmx = (int)Math.round(this.toVirtualX((double)mouseX));
         int vmy = (int)Math.round(this.toVirtualY((double)mouseY));

         g.flush();
         g.pose().pushPose();
         g.pose().setIdentity();
         g.pose().translate(0.0F, 0.0F, 350.0F);
         try {
            if (this.isAboveJeiModal()) {
               Screen parent = this.getModalParentScreen();
               if (parent instanceof ResponsiveFpmScreen pFpm && pFpm.getGuiScreenWidth() > 0 && pFpm.getGuiScreenHeight() > 0) {
                  int px = pFpm.getGuiScreenLeft();
                  int py = pFpm.getGuiScreenTop();
                  g.fill(px, py, px + pFpm.getGuiScreenWidth(), py + pFpm.getGuiScreenHeight(), 0x48000000);
               } else if (parent instanceof FakeInventoryScreen pInv && pInv.getJeiMainWidth() > 0 && pInv.getJeiMainHeight() > 0) {
                  int px = pInv.getJeiMainLeft();
                  int py = pInv.getJeiMainTop();
                  g.fill(px, py, px + pInv.getJeiMainWidth(), py + pInv.getJeiMainHeight(), 0x48000000);
               }
               g.pose().pushPose();
               g.pose().translate((float)this.offsetX, (float)this.offsetY, 0.0F);
               if (this.uiScale != 1.0F) {
                  g.pose().scale(this.uiScale, this.uiScale, 1.0F);
               }
               this.renderScaled(g, vmx, vmy, delta);
               super.render(g, vmx, vmy, delta);
               this.renderScaledForeground(g, vmx, vmy, delta);
               g.pose().popPose();
            }
            this.renderUnscaledOverlay(g, mouseX, mouseY, delta);
         } finally {
            g.pose().popPose();
         }
         
      } finally {
         this.inPostJeiPass = false;
      }
   }

   /**
    * Whether virtual point (vmx, vmy) lies inside an active above-JEI element (modal window, context menu,
    * secondary submenu, dropdown). Used to shield clicks/scrolls/hover tooltips from JEI underneath.
    */
   protected boolean isVirtualPointOverAboveJeiOverlay(double vmx, double vmy) {
      return this.isAboveJeiModal() && UiHelper.hit(vmx, vmy, 0, 0, this.canvasW, this.canvasH);
   }

   /**
    * Whether an ephemeral blocking popup (context menu or open dropdown) is active so clicking outside
    * dismisses it instead of triggering JEI items underneath.
    */
   protected boolean hasBlockingAboveJeiOverlay() {
      return false;
   }

   /**
    * Whether an active card/block drag is in progress so drag & release events are never stolen by JEI.
    */
   protected boolean hasActiveAboveJeiDrag() {
      return false;
   }

   public final boolean isScreenPointOverAboveJeiOverlay(double screenX, double screenY) {
      return this.isVirtualPointOverAboveJeiOverlay(this.toVirtualX(screenX), this.toVirtualY(screenY));
   }

   public static boolean shouldSuppressPreJeiTooltip(Minecraft mc, int screenMouseX, int screenMouseY) {
      if (mc == null || !(mc.screen instanceof ResponsiveFpmScreen fpm)) {
         return false;
      }
      if (fpm.inPostJeiPass) {
         return false;
      }
      return fpm.isScreenPointOverAboveJeiOverlay((double)screenMouseX, (double)screenMouseY);
   }

   public final boolean allowPreJeiMouseClick(double mx, double my, int btn) {
      if (this.hasBlockingAboveJeiOverlay() || this.isScreenPointOverAboveJeiOverlay(mx, my)) {
         this.preJeiCapturedPress = true;
         this.mouseClicked(mx, my, btn);
         return false;
      }
      this.preJeiCapturedPress = false;
      return true;
   }

   public final boolean allowPreJeiMouseRelease(double mx, double my, int btn) {
      if (this.preJeiCapturedPress || this.hasActiveAboveJeiDrag() || this.isScreenPointOverAboveJeiOverlay(mx, my)) {
         this.preJeiCapturedPress = false;
         this.mouseReleased(mx, my, btn);
         return false;
      }
      return true;
   }

   public final boolean allowPreJeiMouseScroll(double mx, double my, double sx, double sy) {
      if (this.hasBlockingAboveJeiOverlay() || this.isScreenPointOverAboveJeiOverlay(mx, my)) {
         this.mouseScrolled(mx, my, sx, sy);
         return false;
      }
      return true;
   }

   protected abstract void renderScaled(GuiGraphics g, int mouseX, int mouseY, float delta);

   protected void renderScaledForeground(GuiGraphics g, int mouseX, int mouseY, float delta) {
   }

   protected void renderUnscaledOverlay(GuiGraphics g, int screenMouseX, int screenMouseY, float delta) {
   }

   @Override
   public final boolean keyPressed(int keyCode, int scanCode, int modifiers) {
      return this.keyPressed(new KeyEvent(keyCode, scanCode, modifiers));
   }

   public boolean keyPressed(KeyEvent event) {
      if (super.keyPressed(event.key(), event.scancode(), event.modifiers())) {
         return true;
      }
      if (this.minecraft != null && this.minecraft.options.keyInventory.matches(event.key(), event.scancode())) {
         if (!(this.getFocused() instanceof EditBox editBox && editBox.canConsumeInput())) {
            this.onClose();
            return true;
         }
      }
      return false;
   }

   @Override
   public boolean mouseClicked(double mx, double my, int button) {
      long now = System.currentTimeMillis();
      boolean doubled = button == this.lastPreJeiClickButton
         && (now - this.lastPreJeiClickMs) < 250L
         && Math.hypot(mx - this.lastPreJeiClickX, my - this.lastPreJeiClickY) < 4.0;
      this.lastPreJeiClickMs = now;
      this.lastPreJeiClickButton = button;
      this.lastPreJeiClickX = mx;
      this.lastPreJeiClickY = my;

      MouseButtonEvent event = new MouseButtonEvent(mx, my, button);
      MouseButtonEvent vEvent = this.toVirtualEvent(event);
      if (this.onScaledMouseClicked(vEvent, doubled)) {
         if (this.getFocused() instanceof EditBox) {
            this.setFocused(null);
         }
         return true;
      }
      boolean handled = super.mouseClicked(vEvent.x(), vEvent.y(), vEvent.button());
      if (!handled && this.getFocused() instanceof EditBox) {
         this.setFocused(null);
      }
      return handled;
   }

   protected boolean onScaledMouseClicked(MouseButtonEvent event, boolean doubled) {
      return false;
   }

   @Override
   public boolean mouseReleased(double mx, double my, int button) {
      MouseButtonEvent vEvent = this.toVirtualEvent(new MouseButtonEvent(mx, my, button));
      return this.onScaledMouseReleased(vEvent) || super.mouseReleased(vEvent.x(), vEvent.y(), vEvent.button());
   }

   protected boolean onScaledMouseReleased(MouseButtonEvent event) {
      return false;
   }

   @Override
   public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
      MouseButtonEvent vEvent = this.toVirtualEvent(new MouseButtonEvent(mx, my, button));
      double vdx = dx / (double)this.uiScale;
      double vdy = dy / (double)this.uiScale;
      return this.onScaledMouseDragged(vEvent, vdx, vdy) || super.mouseDragged(vEvent.x(), vEvent.y(), vEvent.button(), vdx, vdy);
   }

   protected boolean onScaledMouseDragged(MouseButtonEvent event, double dx, double dy) {
      return false;
   }

   @Override
   public boolean mouseScrolled(double mx, double my, double sx, double sy) {
      double vmx = this.toVirtualX(mx);
      double vmy = this.toVirtualY(my);
      return this.onScaledMouseScrolled(vmx, vmy, sx, sy) || super.mouseScrolled(vmx, vmy, sx, sy);
   }

   protected boolean onScaledMouseScrolled(double mx, double my, double sx, double sy) {
      return false;
   }
}
