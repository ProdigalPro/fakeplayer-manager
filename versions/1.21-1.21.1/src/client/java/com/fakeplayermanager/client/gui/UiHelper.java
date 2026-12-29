package com.fakeplayermanager.client.gui;

import com.fakeplayermanager.client.config.ThemeManager;
import com.fakeplayermanager.client.state.FakeSkinCache;
import com.fakeplayermanager.model.QuickActionEntry;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import com.fakeplayermanager.client.compat.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/**
 * High-precision 2D UI toolkit:
 * - Sharp right-angled windows, panels, popups, inputs, and buttons.
 * - 8x supersampled bilinear-filtered SDF PNG textures for ultra-smooth rounded fake-player entries,
 *   workflow blocks, and tactile capsule toggle switches.
 * - Interactive hover-widening, mouse-draggable {@link Scrollbar} widget.
 * - Exact ink-box centered typography.
 */
public final class UiHelper {
   public static final ResourceLocation HUB_ANIM_ICON = ResourceLocation.fromNamespaceAndPath("fakeplayer-manager", "textures/gui/hub_icon_anim.png");
   private static final int HUB_ANIM_FRAMES = 8;
   private static final int HUB_FRAME_PX = 256;

   // 8x supersampled SDF textures with blur=true, clamp=true (.png.mcmeta)
   public static final ResourceLocation TEX_RRECT_FILL = ResourceLocation.fromNamespaceAndPath("fakeplayer-manager", "textures/gui/shape_rrect_fill.png");
   public static final ResourceLocation TEX_RRECT_FILL_INSET = ResourceLocation.fromNamespaceAndPath("fakeplayer-manager", "textures/gui/shape_rrect_fill_inset.png");
   public static final ResourceLocation TEX_RRECT_BORDER = ResourceLocation.fromNamespaceAndPath("fakeplayer-manager", "textures/gui/shape_rrect_border.png");
   public static final ResourceLocation TEX_TOGGLE_TRACK = ResourceLocation.fromNamespaceAndPath("fakeplayer-manager", "textures/gui/shape_toggle_track.png");
   public static final ResourceLocation TEX_TOGGLE_BORDER = ResourceLocation.fromNamespaceAndPath("fakeplayer-manager", "textures/gui/shape_toggle_border.png");
   public static final ResourceLocation TEX_TOGGLE_KNOB = ResourceLocation.fromNamespaceAndPath("fakeplayer-manager", "textures/gui/shape_toggle_knob.png");

   private static final int RRECT_TEX_SIZE = 128;
   private static final int RRECT_CORNER_PX = 48; // 6 logical px * 8x supersampling
   private static final int TOGGLE_W = 26;
   private static final int TOGGLE_H = 14;
   private static final int TOGGLE_TEX_W = 208;
   private static final int TOGGLE_TEX_H = 112;

   private UiHelper() {
   }

   public static boolean isLeftMouse(MouseButtonEvent event) {
      return event != null && event.button() == InputConstants.MOUSE_BUTTON_LEFT;
   }

   public static boolean isRightMouse(MouseButtonEvent event) {
      return event != null && event.button() == InputConstants.MOUSE_BUTTON_RIGHT;
   }

   private static int clampRadius(int r, int w, int h) {
      int maxBySize = Math.min(w, h) / 2;
      return Math.max(0, Math.min(8, Math.min(r, maxBySize)));
   }

   private static void blitTinted(
      GuiGraphics g,
      ResourceLocation tex,
      int x,
      int y,
      float u,
      float v,
      int w,
      int h,
      int uW,
      int vH,
      int texW,
      int texH,
      int argb
   ) {
      float a = ((argb >>> 24) & 0xFF) / 255.0F;
      float r = ((argb >>> 16) & 0xFF) / 255.0F;
      float gr = ((argb >>> 8) & 0xFF) / 255.0F;
      float b = (argb & 0xFF) / 255.0F;
      RenderSystem.enableBlend();
      RenderSystem.setShaderColor(r, gr, b, a);
      g.blit(tex, x, y, w, h, u, v, uW, vH, texW, texH);
      RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
   }

   /**
    * Renders the 8-frame high-pixel animated emblem for 「假人综合管理中枢」.
    */
   public static void drawAnimatedHubIcon(GuiGraphics g, int x, int y, int size) {
      int frame = (int)((System.currentTimeMillis() / 180L) % HUB_ANIM_FRAMES);
      float v = (float)(frame * HUB_FRAME_PX);
      RenderSystem.enableBlend();
      g.blit(HUB_ANIM_ICON, x, y, size, size, 0.0F, v, HUB_FRAME_PX, HUB_FRAME_PX, HUB_FRAME_PX, HUB_FRAME_PX * HUB_ANIM_FRAMES);
   }

   public static void drawOutline(GuiGraphics g, int x, int y, int w, int h, int color) {
      if (w <= 0 || h <= 0) {
         return;
      }
      g.fill(x, y, x + w, y + 1, color);
      g.fill(x, y + h - 1, x + w, y + h, color);
      g.fill(x, y + 1, x + 1, y + h - 1, color);
      g.fill(x + w - 1, y + 1, x + w, y + h - 1, color);
   }

   public static void drawBackdrop(GuiGraphics g, int width, int height, ThemeManager.Theme theme) {
      g.fill(0, 0, width, height, theme.backdrop());
   }

   // ==================== 8x HIGH-DPI BILINEAR SMOOTH ROUNDED PRIMITIVES ====================

   public static void fillRoundedRect(GuiGraphics g, int x, int y, int w, int h, int color) {
      fillRoundedRect(g, x, y, w, h, 6, color);
   }

   public static void fillRoundedRect(GuiGraphics g, int x, int y, int w, int h, int radius, int color) {
      fillRoundedRectInternal(g, x, y, w, h, radius, color, false);
   }

   private static void fillRoundedRectInternal(GuiGraphics g, int x, int y, int w, int h, int radius, int color, boolean insetForBorder) {
      if (w <= 0 || h <= 0 || ((color >>> 24) & 0xFF) == 0) {
         return;
      }
      int r = clampRadius(radius, w, h);
      if (r <= 1) {
         g.fill(x, y, x + w, y + h, color);
         return;
      }
      ResourceLocation tex = insetForBorder ? TEX_RRECT_FILL_INSET : TEX_RRECT_FILL;
      int inset = insetForBorder ? 1 : 0;

      // 3 strictly disjoint interior spans (no double-blend on translucent colors)
      if (w > r * 2) {
         g.fill(x + r, y + inset, x + w - r, y + r, color);
         g.fill(x + r, y + h - r, x + w - r, y + h - inset, color);
      }
      if (h > r * 2) {
         g.fill(x + inset, y + r, x + w - inset, y + h - r, color);
      }

      // 4 high-DPI bilinear anti-aliased corners
      int cOff = RRECT_TEX_SIZE - RRECT_CORNER_PX;
      blitTinted(g, tex, x, y, 0.0F, 0.0F, r, r, RRECT_CORNER_PX, RRECT_CORNER_PX, RRECT_TEX_SIZE, RRECT_TEX_SIZE, color);
      blitTinted(g, tex, x + w - r, y, (float)cOff, 0.0F, r, r, RRECT_CORNER_PX, RRECT_CORNER_PX, RRECT_TEX_SIZE, RRECT_TEX_SIZE, color);
      blitTinted(g, tex, x, y + h - r, 0.0F, (float)cOff, r, r, RRECT_CORNER_PX, RRECT_CORNER_PX, RRECT_TEX_SIZE, RRECT_TEX_SIZE, color);
      blitTinted(g, tex, x + w - r, y + h - r, (float)cOff, (float)cOff, r, r, RRECT_CORNER_PX, RRECT_CORNER_PX, RRECT_TEX_SIZE, RRECT_TEX_SIZE, color);
   }

   public static void drawRoundedOutline(GuiGraphics g, int x, int y, int w, int h, int color) {
      drawRoundedOutline(g, x, y, w, h, 6, color);
   }

   public static void drawRoundedOutline(GuiGraphics g, int x, int y, int w, int h, int radius, int color) {
      if (w <= 0 || h <= 0 || ((color >>> 24) & 0xFF) == 0) {
         return;
      }
      int r = clampRadius(radius, w, h);
      if (r <= 1) {
         UiHelper.drawOutline(g, x, y, w, h, color);
         return;
      }
      if (w > r * 2) {
         g.fill(x + r, y, x + w - r, y + 1, color);
         g.fill(x + r, y + h - 1, x + w - r, y + h, color);
      }
      if (h > r * 2) {
         g.fill(x, y + r, x + 1, y + h - r, color);
         g.fill(x + w - 1, y + r, x + w, y + h - r, color);
      }
      int cOff = RRECT_TEX_SIZE - RRECT_CORNER_PX;
      blitTinted(g, TEX_RRECT_BORDER, x, y, 0.0F, 0.0F, r, r, RRECT_CORNER_PX, RRECT_CORNER_PX, RRECT_TEX_SIZE, RRECT_TEX_SIZE, color);
      blitTinted(g, TEX_RRECT_BORDER, x + w - r, y, (float)cOff, 0.0F, r, r, RRECT_CORNER_PX, RRECT_CORNER_PX, RRECT_TEX_SIZE, RRECT_TEX_SIZE, color);
      blitTinted(g, TEX_RRECT_BORDER, x, y + h - r, 0.0F, (float)cOff, r, r, RRECT_CORNER_PX, RRECT_CORNER_PX, RRECT_TEX_SIZE, RRECT_TEX_SIZE, color);
      blitTinted(g, TEX_RRECT_BORDER, x + w - r, y + h - r, (float)cOff, (float)cOff, r, r, RRECT_CORNER_PX, RRECT_CORNER_PX, RRECT_TEX_SIZE, RRECT_TEX_SIZE, color);
   }

   /**
    * Draws a filled high-DPI smooth rounded box with an anti-aliased 1px rounded border and zero halo bleed.
    */
   public static void drawRoundedBox(GuiGraphics g, int x, int y, int w, int h, int radius, int fillColor, int borderColor) {
      fillRoundedRectInternal(g, x, y, w, h, radius, fillColor, true);
      drawRoundedOutline(g, x, y, w, h, radius, borderColor);
   }

   // ==================== SHARP RIGHT-ANGLED WINDOWS, PANELS & SHARP CARDS ====================

   public static void drawWindow(GuiGraphics g, int x, int y, int w, int h, ThemeManager.Theme theme) {
      drawWindow(g, x, y, w, h, theme, theme.border());
   }

   public static void drawWindow(GuiGraphics g, int x, int y, int w, int h, ThemeManager.Theme theme, int borderColor) {
      g.fill(x, y, x + w, y + h, theme.bg());
      UiHelper.drawOutline(g, x, y, w, h, borderColor);
   }

   public static void drawFloatingWindow(GuiGraphics g, int x, int y, int w, int h, ThemeManager.Theme theme, int borderColor) {
      g.fill(x, y, x + w, y + h, theme.bg());
      UiHelper.drawOutline(g, x, y, w, h, borderColor);
   }

   public record TwoLevelMenuLayout(int rx, int ry, int rw, int rh, int sx, int sy, int sw, int sh) {
      public boolean hasSubmenu() {
         return this.sw > 0 && this.sh > 0;
      }

      public boolean hitPrimary(double x, double y) {
         return hit(x, y, this.rx, this.ry, this.rw, this.rh);
      }

      public boolean hitSubmenu(double x, double y) {
         return this.hasSubmenu() && hit(x, y, this.sx, this.sy, this.sw, this.sh);
      }

      public boolean hitAny(double x, double y) {
         if (this.hitPrimary(x, y) || this.hitSubmenu(x, y)) {
            return true;
         }
         if (this.hasSubmenu()) {
            int bridgeLeft = Math.min(this.rx + this.rw, this.sx + this.sw);
            int bridgeRight = Math.max(this.rx, this.sx);
            int bridgeTop = Math.min(this.ry, this.sy);
            int bridgeBottom = Math.max(this.ry + this.rh, this.sy + this.sh);
            if (bridgeRight >= bridgeLeft && x >= (double)bridgeLeft && x <= (double)bridgeRight && y >= (double)bridgeTop && y < (double)bridgeBottom) {
               return true;
            }
         }
         return false;
      }
   }

   /**
    * Computes strictly non-overlapping bounds for a primary context menu and optional secondary submenu
    * within the full available viewport (minX..maxX, minY..maxY).
    */
   public static TwoLevelMenuLayout computeTwoLevelMenuLayout(
      int anchorX, int anchorY,
      int rw, int rh,
      int sw, int sh,
      int hoveredRootRowY,
      int minX, int minY, int maxX, int maxY
   ) {
      int safeMaxX = Math.max(minX + rw, maxX);
      int safeMaxY = Math.max(minY + rh, maxY);
      int rx = Math.max(minX, Math.min(anchorX, safeMaxX - rw));
      int ry = Math.max(minY, Math.min(anchorY, safeMaxY - rh));

      if (sw <= 0 || sh <= 0) {
         return new TwoLevelMenuLayout(rx, ry, rw, rh, 0, 0, 0, 0);
      }

      int gap = 2;
      int sx;
      if (rx + rw + gap + sw <= safeMaxX) {
         sx = rx + rw + gap;
      } else if (rx - gap - sw >= minX) {
         sx = rx - gap - sw;
      } else {
         int spaceRight = safeMaxX - (rx + rw);
         int spaceLeft = rx - minX;
         if (spaceRight >= spaceLeft) {
            rx = Math.max(minX, safeMaxX - sw - gap - rw);
            sx = rx + rw + gap;
         } else {
            rx = Math.min(safeMaxX - rw, minX + sw + gap);
            sx = rx - gap - sw;
         }
      }

      int subSafeMaxY = Math.max(minY + sh, maxY);
      int sy = Math.max(minY, Math.min(hoveredRootRowY, subSafeMaxY - sh));
      return new TwoLevelMenuLayout(rx, ry, rw, rh, sx, sy, sw, sh);
   }

   public static void drawHeader(GuiGraphics g, int x, int y, int w, int h, ThemeManager.Theme theme) {
      int fill = brighten(theme.panel(), theme.isLightTheme() ? 2 : 4);
      g.fill(x, y, x + w, y + h, fill);
      if (h > 4) {
         g.fill(x, y, x + 2, y + h - 1, theme.accent());
      }
      g.fill(x, y + h - 1, x + w, y + h, theme.border());
   }

   public static void drawPanel(GuiGraphics g, int x, int y, int w, int h, int fillColor, int borderColor) {
      g.fill(x, y, x + w, y + h, fillColor);
      UiHelper.drawOutline(g, x, y, w, h, borderColor);
   }

   /**
    * Draws a crisp sharp-angled selectable item row/card (used for Settings theme cards, Carpet rule rows, confirm options).
    */
   public static void drawSharpCard(
      GuiGraphics g, int x, int y, int w, int h, int accentColor, boolean selected, boolean hovered, ThemeManager.Theme theme
   ) {
      int bg = selected
         ? blend(theme.panelAlt(), accentColor, theme.isLightTheme() ? 0.14F : 0.20F)
         : (hovered ? theme.panelAlt() : theme.panel());
      int border = selected
         ? accentColor
         : (hovered ? blend(theme.border(), accentColor, 0.62F) : theme.border());
      g.fill(x, y, x + w, y + h, bg);
      UiHelper.drawOutline(g, x, y, w, h, border);
      if (selected && h > 6) {
         g.fill(x, y + 1, x + 2, y + h - 1, accentColor);
      } else if (hovered && h > 6) {
         g.fill(x, y + 2, x + 2, y + h - 2, withAlpha(accentColor, 165));
      }
   }

   // ==================== SMOOTH ROUNDED FAKE-PLAYER ENTRIES & WORKFLOW BLOCKS ====================

   /**
    * Smooth high-DPI rounded card exclusively for Fake Player entries (假人条目).
    */
   public static void drawCard(GuiGraphics g, int x, int y, int w, int h, boolean selected, boolean hovered, ThemeManager.Theme theme) {
      int r = 6;
      int bg = selected
         ? blend(theme.panelAlt(), theme.accent(), theme.isLightTheme() ? 0.14F : 0.20F)
         : (hovered ? theme.panelAlt() : theme.panel());
      int border = selected
         ? theme.accent()
         : (hovered ? blend(theme.border(), theme.accent(), 0.65F) : theme.border());
      drawRoundedBox(g, x, y, w, h, r, bg, border);
      if (selected && h > 12) {
         g.fill(x + 2, y + 6, x + 4, y + h - 6, theme.accent());
      } else if (hovered && h > 12) {
         g.fill(x + 2, y + 7, x + 3, y + h - 7, withAlpha(theme.accent(), 180));
      }
   }

   /**
    * Smooth high-DPI rounded block card exclusively for Workflow Studio blocks & workflow entry tiles (工坊积木).
    */
   public static void drawBlockCard(
      GuiGraphics g, int x, int y, int w, int h, int accentColor, boolean selected, boolean hovered, ThemeManager.Theme theme
   ) {
      int r = 6;
      int baseBg = theme.isLightTheme()
         ? (selected ? blend(0xFFFFFFFF, accentColor, 0.16F) : (hovered ? 0xFFFFFFFF : 0xFFFDFEFF))
         : (selected ? blend(theme.panelAlt(), accentColor, 0.24F) : (hovered ? brighten(theme.panelAlt(), 10) : brighten(theme.panel(), 8)));
      int bdrCol = selected
         ? accentColor
         : (hovered ? blend(accentColor, theme.text(), 0.20F) : blend(theme.border(), accentColor, theme.isLightTheme() ? 0.44F : 0.50F));

      drawRoundedBox(g, x, y, w, h, r, baseBg, bdrCol);

      if (h > 12) {
         int barTop = y + Math.min(6, h / 4);
         int barBot = y + h - Math.min(6, h / 4);
         g.fill(x + 2, barTop, x + 5, barBot, accentColor);
      }
   }

   // ==================== EXACT TEXT CENTERING & SHARP BUTTON SYSTEM ====================

   /**
    * Draws text centered within (x, y, w, h) using exact ink-box metrics:
    * compensates for Minecraft Font's 1px trailing glyph advance and aligns vertically symmetrically.
    */
   public static void drawCenteredText(GuiGraphics g, Font font, String text, int x, int y, int w, int h, int color) {
      if (text == null || text.isEmpty()) {
         return;
      }
      String trimmed = text.trim();
      if (trimmed.isEmpty()) {
         return;
      }
      int pad = w <= 24 ? 4 : 6;
      String clipped = truncate(font, trimmed, Math.max(6, w - pad));
      int tw = font.width(clipped);
      int inkW = Math.max(0, tw - 1);
      int textX = x + (w - inkW) / 2;
      int textY = y + (h - 7) / 2;
      g.drawString(font, clipped, textX, textY, color, false);
   }

   /**
    * Crisp sharp-angled selectable/active-state button (tabs, filters, size/width presets, mode toggles).
    */
   public static void drawSelectableButton(
      GuiGraphics g,
      Font font,
      int x,
      int y,
      int w,
      int h,
      String label,
      int activeColor,
      boolean selected,
      boolean hovered,
      boolean disabled
   ) {
      ThemeManager.Theme theme = ThemeManager.current();
      int fill;
      int bdr;
      int txt;

      if (disabled) {
         fill = blend(theme.panel(), theme.bg(), 0.45F);
         bdr = withAlpha(theme.border(), 115);
         txt = withAlpha(theme.muted(), 140);
      } else if (selected) {
         if (theme.isLightTheme()) {
            fill = blend(0xFFFFFFFF, activeColor, hovered ? 0.24F : 0.17F);
            bdr = hovered ? brighten(activeColor, -14) : activeColor;
            txt = blend(activeColor, 0xFF0E1520, 0.36F);
         } else {
            fill = blend(theme.panelAlt(), activeColor, hovered ? 0.34F : 0.26F);
            bdr = hovered ? brighten(activeColor, 20) : activeColor;
            txt = blend(activeColor, 0xFFFFFFFF, 0.72F);
         }
      } else {
         int delta = theme.isLightTheme() ? -8 : 12;
         fill = hovered ? brighten(theme.panelAlt(), delta) : theme.panelAlt();
         bdr = hovered ? blend(theme.border(), activeColor, 0.72F) : theme.border();
         txt = hovered ? (theme.isLightTheme() ? theme.text() : brighten(theme.text(), 10)) : theme.text();
      }

      g.fill(x, y, x + w, y + h, fill);
      UiHelper.drawOutline(g, x, y, w, h, bdr);

      // Crisp inner bottom active bar
      if (!disabled && selected && w >= 12 && h >= 12) {
         g.fill(x + 1, y + h - 2, x + w - 1, y + h - 1, activeColor);
      }

      drawCenteredText(g, font, label, x, y, w, h, txt);
   }

   /**
    * Crisp sharp-angled primary CTA button (Save, Create, Run, Abort, Delete).
    */
   public static void drawPrimaryButton(
      GuiGraphics g,
      Font font,
      int x,
      int y,
      int w,
      int h,
      String label,
      int toneColor,
      boolean hovered,
      boolean disabled
   ) {
      ThemeManager.Theme theme = ThemeManager.current();
      if (disabled) {
         int fill = blend(theme.panel(), theme.bg(), 0.45F);
         int bdr = withAlpha(theme.border(), 115);
         int txt = withAlpha(theme.muted(), 140);
         g.fill(x, y, x + w, y + h, fill);
         UiHelper.drawOutline(g, x, y, w, h, bdr);
         drawCenteredText(g, font, label, x, y, w, h, txt);
         return;
      }

      int base = theme.isLightTheme()
         ? blend(toneColor, 0xFF0A1220, 0.08F)
         : blend(toneColor, 0xFF0C111B, 0.22F);
      int fill = hovered ? brighten(base, theme.isLightTheme() ? -12 : 16) : base;
      int bdr = hovered ? brighten(toneColor, theme.isLightTheme() ? -18 : 26) : brighten(toneColor, theme.isLightTheme() ? -6 : 12);
      int txt = contrastTextOn(fill);

      g.fill(x, y, x + w, y + h, fill);
      UiHelper.drawOutline(g, x, y, w, h, bdr);
      drawCenteredText(g, font, label, x, y, w, h, txt);
   }

   /**
    * General crisp sharp-angled button helper with exact ink centering and clean per-hue hover states.
    */
   public static void drawButton(
      GuiGraphics g,
      Font font,
      int x,
      int y,
      int w,
      int h,
      String label,
      int bgColor,
      int borderColor,
      int textColor,
      boolean hovered,
      boolean disabled
   ) {
      ThemeManager.Theme theme = ThemeManager.current();
      boolean isSolidAccent = (bgColor == theme.accent() || bgColor == theme.danger() || bgColor == theme.gold());
      if (isSolidAccent) {
         drawPrimaryButton(g, font, x, y, w, h, label, bgColor, hovered, disabled);
         return;
      }

      int fill;
      int bdr;
      int txt;

      if (disabled) {
         fill = blend(theme.panel(), theme.bg(), 0.45F);
         bdr = withAlpha(theme.border(), 115);
         txt = withAlpha(theme.muted(), 140);
      } else {
         int delta = theme.isLightTheme() ? -8 : 12;
         fill = hovered ? brighten(bgColor, delta) : bgColor;
         if (hovered) {
            bdr = (borderColor != theme.border())
               ? brighten(borderColor, theme.isLightTheme() ? -12 : 20)
               : blend(borderColor, theme.accent(), 0.68F);
         } else {
            bdr = borderColor;
         }
         txt = textColor;
      }

      g.fill(x, y, x + w, y + h, fill);
      UiHelper.drawOutline(g, x, y, w, h, bdr);
      drawCenteredText(g, font, label, x, y, w, h, txt);
   }

   /**
    * Crisp sharp-angled centered close button with mathematically symmetric 8x8 geometric 'X'
    * inside a 16x16 box (4px equal margin on all 4 sides; zero font glyph descent drift).
    */
   public static void drawCloseButton(GuiGraphics g, Font font, int x, int y, boolean hovered, ThemeManager.Theme theme) {
      int s = 16;
      if (hovered) {
         int fill = blend(theme.panelAlt(), theme.danger(), theme.isLightTheme() ? 0.16F : 0.24F);
         g.fill(x, y, x + s, y + s, fill);
         UiHelper.drawOutline(g, x, y, s, s, theme.danger());
      }
      int col = hovered ? theme.danger() : theme.muted();
      int aa = withAlpha(col, hovered ? 115 : 85);
      int x0 = x + 4;
      int y0 = y + 4;
      int span = 8;
      for (int i = 0; i < span; i++) {
         g.fill(x0 + i, y0 + i, x0 + i + 1, y0 + i + 1, col);
         g.fill(x0 + (span - 1 - i), y0 + i, x0 + (span - i), y0 + i + 1, col);
         if (i < span - 1) {
            g.fill(x0 + i + 1, y0 + i, x0 + i + 2, y0 + i + 1, aa);
            g.fill(x0 + i, y0 + i + 1, x0 + i + 1, y0 + i + 2, aa);
            g.fill(x0 + (span - 2 - i), y0 + i, x0 + (span - 1 - i), y0 + i + 1, aa);
            g.fill(x0 + (span - 1 - i), y0 + i + 1, x0 + (span - i), y0 + i + 2, aa);
         }
      }
   }

   /**
    * Crisp sharp-angled compact status/mod tag.
    */
   public static void drawPill(GuiGraphics g, Font font, int x, int y, String text, int bgColor, int textColor) {
      ThemeManager.Theme theme = ThemeManager.current();
      int w = font.width(text) + 8;
      int h = 14;
      g.fill(x, y, x + w, y + h, bgColor);
      UiHelper.drawOutline(g, x, y, w, h, blend(theme.border(), textColor, 0.38F));
      drawCenteredText(g, font, text, x, y, w, h, textColor);
   }

   // ==================== 8x HIGH-DPI SILKY-SMOOTH TOGGLE SWITCH ====================

   public static void drawToggle(GuiGraphics g, int x, int y, boolean on, boolean disabled, ThemeManager.Theme theme) {
      drawToggle(g, x, y, on, false, disabled, theme);
   }

   public static void drawToggle(GuiGraphics g, int x, int y, boolean on, boolean hovered, boolean disabled, ThemeManager.Theme theme) {
      int trackCol;
      int borderCol;
      int knobCol;

      if (disabled) {
         trackCol = blend(theme.panel(), theme.bg(), 0.55F);
         borderCol = withAlpha(theme.border(), 110);
         knobCol = withAlpha(theme.muted(), 165);
      } else if (on) {
         int baseOn = theme.isLightTheme()
            ? blend(theme.accent(), 0xFF0A1424, 0.06F)
            : blend(theme.accent(), 0xFF0B121D, 0.18F);
         trackCol = hovered ? brighten(baseOn, theme.isLightTheme() ? -10 : 14) : baseOn;
         borderCol = hovered ? brighten(theme.accent(), theme.isLightTheme() ? -14 : 24) : theme.accent();
         knobCol = 0xFFFFFFFF;
      } else {
         trackCol = hovered
            ? brighten(theme.panelAlt(), theme.isLightTheme() ? -8 : 10)
            : (theme.isLightTheme() ? blend(theme.bg(), theme.border(), 0.42F) : blend(theme.bg(), theme.panelAlt(), 0.72F));
         borderCol = hovered ? blend(theme.border(), theme.accent(), 0.65F) : theme.border();
         knobCol = theme.isLightTheme() ? 0xFFFFFFFF : blend(theme.text(), 0xFFFFFFFF, 0.35F);
      }

      // 1. High-DPI smooth stadium capsule track fill
      blitTinted(g, TEX_TOGGLE_TRACK, x, y, 0.0F, 0.0F, TOGGLE_W, TOGGLE_H, TOGGLE_TEX_W, TOGGLE_TEX_H, TOGGLE_TEX_W, TOGGLE_TEX_H, trackCol);
      // 2. High-DPI smooth 1px capsule track border
      blitTinted(g, TEX_TOGGLE_BORDER, x, y, 0.0F, 0.0F, TOGGLE_W, TOGGLE_H, TOGGLE_TEX_W, TOGGLE_TEX_H, TOGGLE_TEX_W, TOGGLE_TEX_H, borderCol);

      // 3. Silky-smooth 8x circular thumb (flat, shadow-free)
      int knobX = on ? (x + TOGGLE_W - 13) : (x + 1);
      int knobY = y + 1;
      blitTinted(g, TEX_TOGGLE_KNOB, knobX, knobY, 0.0F, 0.0F, 12, 12, 96, 96, 96, 96, knobCol);
   }

   public static void drawCheckbox(GuiGraphics g, int x, int y, boolean checked, boolean disabled, ThemeManager.Theme theme) {
      int s = 12;
      int bg = disabled
         ? blend(theme.panel(), theme.bg(), 0.5F)
         : (checked ? blend(theme.panelAlt(), theme.accent(), theme.isLightTheme() ? 0.82F : 0.32F) : theme.panelAlt());
      int bdr = disabled ? withAlpha(theme.border(), 110) : (checked ? theme.accent() : theme.border());
      g.fill(x, y, x + s, y + s, bg);
      UiHelper.drawOutline(g, x, y, s, s, bdr);
      if (checked) {
         int mark = theme.isLightTheme() ? 0xFFFFFFFF : brighten(theme.accent(), 24);
         g.fill(x + 3, y + 3, x + s - 3, y + s - 3, mark);
      }
   }

   public static void drawProgressBar(GuiGraphics g, int x, int y, int w, int h, float ratio, int fillColor, ThemeManager.Theme theme) {
      float clamped = Math.max(0.0F, Math.min(1.0F, ratio));
      g.fill(x, y, x + w, y + h, theme.bg());
      UiHelper.drawOutline(g, x, y, w, h, theme.border());
      int innerW = Math.max(0, w - 2);
      int fw = Math.round(innerW * clamped);
      if (fw > 0 && h > 2) {
         g.fill(x + 1, y + 1, x + 1 + fw, y + h - 1, fillColor);
      }
   }

   public static void drawScrollbar(
      GuiGraphics g, int x, int y, int h, int scrollOffset, int visibleCount, int totalCount, ThemeManager.Theme theme
   ) {
      if (totalCount <= visibleCount || h < 14) {
         return;
      }
      int trackW = 3;
      g.fill(x, y, x + trackW, y + h, withAlpha(blend(theme.bg(), theme.border(), 0.45F), 150));
      int maxScroll = Math.max(1, totalCount - visibleCount);
      int thumbH = Math.max(14, Math.round((float)visibleCount / (float)totalCount * (float)h));
      int thumbY = y + Math.round((float)scrollOffset / (float)maxScroll * (float)(h - thumbH));
      g.fill(x, thumbY, x + trackW, thumbY + thumbH, blend(theme.border(), theme.accent(), 0.55F));
   }

   /**
    * Interactive scrollbar with smooth hover widening (3px -> 6px), thumb dragging, and track click jump.
    */
   public static final class Scrollbar {
      private int trackRightX;
      private int trackY;
      private int trackH;
      private int currentScroll;
      private int maxScroll;
      private int thumbY;
      private int thumbH;
      private boolean activeVisible = false;
      private boolean dragging = false;
      private double dragGrabOffsetY = 0.0;
      private float widthAnim = 0.0F;
      private long lastFrameNs = 0L;

      public boolean isVisible() {
         return this.activeVisible;
      }

      public boolean isDragging() {
         return this.dragging;
      }

      public void resetDrag() {
         this.dragging = false;
      }

      public void render(
         GuiGraphics g,
         int trackRightX,
         int y,
         int h,
         int scrollOffset,
         int visibleSpan,
         int totalSpan,
         int mouseX,
         int mouseY,
         boolean allowHover,
         ThemeManager.Theme theme
      ) {
         if (totalSpan <= visibleSpan || h < 14) {
            this.activeVisible = false;
            this.dragging = false;
            this.widthAnim = 0.0F;
            return;
         }
         this.activeVisible = true;
         this.trackRightX = trackRightX;
         this.trackY = y;
         this.trackH = h;
         this.maxScroll = Math.max(1, totalSpan - visibleSpan);
         this.currentScroll = Math.max(0, Math.min(scrollOffset, this.maxScroll));
         this.thumbH = Math.max(16, Math.min(h, Math.round((float)visibleSpan / (float)totalSpan * (float)h)));
         int travel = Math.max(1, h - this.thumbH);
         this.thumbY = y + Math.round((float)this.currentScroll / (float)this.maxScroll * (float)travel);

         boolean hovered = this.dragging || (allowHover && this.hitGutter(mouseX, mouseY));
         long now = System.nanoTime();
         float dt = this.lastFrameNs == 0L ? 0.016F : Math.min(0.1F, (float)(now - this.lastFrameNs) / 1.0E9F);
         this.lastFrameNs = now;
         float target = hovered ? 1.0F : 0.0F;
         float speed = hovered ? 16.0F : 10.0F;
         this.widthAnim += (target - this.widthAnim) * Math.min(1.0F, dt * speed);
         if (Math.abs(this.widthAnim - target) < 0.02F) {
            this.widthAnim = target;
         }

         int barW = Math.round(3.0F + 3.0F * this.widthAnim);
         int barX = trackRightX - barW;

         int trackCol = hovered
            ? blend(theme.bg(), theme.panelAlt(), 0.80F)
            : withAlpha(blend(theme.bg(), theme.border(), 0.42F), 145);
         g.fill(barX, y, trackRightX, y + h, trackCol);

         int thumbCol;
         if (this.dragging) {
            thumbCol = brighten(theme.accent(), theme.isLightTheme() ? -16 : 24);
         } else if (hovered) {
            thumbCol = theme.accent();
         } else {
            thumbCol = blend(theme.border(), theme.accent(), theme.isLightTheme() ? 0.56F : 0.48F);
         }
         g.fill(barX, this.thumbY, trackRightX, this.thumbY + this.thumbH, thumbCol);

         if (barW >= 5 && this.thumbH >= 20) {
            int midY = this.thumbY + this.thumbH / 2;
            int notchCol = withAlpha(contrastTextOn(thumbCol), 125);
            g.fill(barX + 1, midY - 2, trackRightX - 1, midY - 1, notchCol);
            g.fill(barX + 1, midY + 1, trackRightX - 1, midY + 2, notchCol);
         }
      }

      public boolean hitGutter(double mx, double my) {
         return this.activeVisible
            && mx >= (double)(this.trackRightX - 9)
            && mx <= (double)(this.trackRightX + 2)
            && my >= (double)this.trackY
            && my < (double)(this.trackY + this.trackH);
      }

      /**
       * Handles left-click on scrollbar gutter/thumb. Returns new scroll value (>= 0) if consumed, or -1 if missed.
       */
      public int mouseClicked(double mx, double my) {
         if (!this.hitGutter(mx, my)) {
            return -1;
         }
         this.dragging = true;
         if (my >= (double)this.thumbY && my < (double)(this.thumbY + this.thumbH)) {
            this.dragGrabOffsetY = my - (double)this.thumbY;
            return this.currentScroll;
         }
         this.dragGrabOffsetY = (double)this.thumbH * 0.5;
         return this.computeScrollForMouseY(my);
      }

      /**
       * Handles drag while this scrollbar is active. Returns updated scroll value (>= 0) or -1 if not dragging.
       */
      public int mouseDragged(double my) {
         if (!this.dragging || !this.activeVisible) {
            return -1;
         }
         return this.computeScrollForMouseY(my);
      }

      public boolean mouseReleased() {
         if (this.dragging) {
            this.dragging = false;
            return true;
         }
         return false;
      }

      private int computeScrollForMouseY(double my) {
         int travel = Math.max(1, this.trackH - this.thumbH);
         double top = my - this.dragGrabOffsetY - (double)this.trackY;
         double ratio = Math.max(0.0, Math.min(1.0, top / (double)travel));
         this.currentScroll = Math.max(0, Math.min(this.maxScroll, (int)Math.round(ratio * (double)this.maxScroll)));
         return this.currentScroll;
      }
   }

   public static void drawSlot(GuiGraphics g, int x, int y, boolean highlighted, ThemeManager.Theme theme) {
      int fill = highlighted
         ? blend(theme.bg(), theme.accent(), 0.24F)
         : (theme.isLightTheme() ? blend(theme.bg(), theme.panel(), 0.35F) : blend(theme.bg(), 0xFF000000, 0.28F));
      int bdr = highlighted ? theme.accent() : theme.border();
      g.fill(x, y, x + 18, y + 18, fill);
      UiHelper.drawOutline(g, x, y, 18, 18, bdr);
   }

   public static List<Component> buildQuickActionTooltip(
      QuickActionEntry qa, String fakeId, String executorName, double lookX, double lookY, double lookZ, boolean canRun
   ) {
      List<Component> lines = new ArrayList<>();
      String title = qa.getChineseLabel();
      if (QuickActionEntry.supportsMode(qa.cmd)) {
         title = title + " · " + QuickActionEntry.modeDisplayName(qa.mode);
         if ("interval".equals(qa.mode)) {
            title = title + " (" + Math.max(1, qa.ticks) + " 刻)";
         }
      }
      lines.add(Component.literal(title).withStyle(ChatFormatting.WHITE, ChatFormatting.BOLD));
      String sampleTarget = (fakeId != null && !fakeId.isBlank()) ? fakeId : "<假人名>";
      String cmd = qa.buildCommand(sampleTarget, executorName, lookX, lookY, lookZ);
      if (cmd != null && !cmd.isBlank()) {
         lines.add(Component.literal("完整指令: /" + cmd).withStyle(ChatFormatting.GRAY));
      }
      lines.add(Component.literal("作用: " + qa.getEffectiveNote()).withStyle(ChatFormatting.WHITE));
      lines.add(Component.literal(canRun ? "左键立即执行 · 右键编辑或删除" : "请先派遣并选中在场假人 · 右键可编辑或删除").withStyle(ChatFormatting.DARK_GRAY));
      return lines;
   }

   public static List<Component> buildCommandTooltip(String title, String fullCommand, String description) {
      List<Component> lines = new ArrayList<>();
      lines.add(Component.literal(title).withStyle(ChatFormatting.WHITE, ChatFormatting.BOLD));
      if (fullCommand != null && !fullCommand.isBlank()) {
         lines.add(Component.literal("说明/指令: " + fullCommand).withStyle(ChatFormatting.GRAY));
      }
      if (description != null && !description.isBlank()) {
         lines.add(Component.literal("作用: " + description).withStyle(ChatFormatting.WHITE));
      }
      return lines;
   }

   public static void drawPlayerHead(GuiGraphics g, UUID uuid, String fallbackName, int x, int y, int size) {
      ResourceLocation tex = resolveSkinTexture(uuid, fallbackName);
      RenderSystem.enableBlend();
      g.blit(tex, x, y, size, size, 8.0F, 8.0F, 8, 8, 64, 64);
      g.blit(tex, x, y, size, size, 40.0F, 8.0F, 8, 8, 64, 64);
   }

   public static ResourceLocation resolveSkinTexture(UUID uuid, String name) {
      return FakeSkinCache.resolveSkin(uuid, name).texture();
   }

   public static boolean hit(double mx, double my, int x, int y, int w, int h) {
      return mx >= x && mx < x + w && my >= y && my < y + h;
   }

   public static List<String> wrapText(Font font, String text, int maxWidthPx) {
      List<String> out = new ArrayList<>();
      if (text == null || text.isEmpty()) {
         return out;
      }
      int limit = Math.max(24, maxWidthPx);
      StringBuilder cur = new StringBuilder();
      for (int i = 0; i < text.length(); i++) {
         char c = text.charAt(i);
         if (c == '\n') {
            out.add(cur.toString());
            cur.setLength(0);
            continue;
         }
         cur.append(c);
         if (font.width(cur.toString()) > limit && cur.length() > 1) {
            cur.setLength(cur.length() - 1);
            out.add(cur.toString());
            cur.setLength(0);
            cur.append(c);
         }
      }
      if (!cur.isEmpty()) {
         out.add(cur.toString());
      }
      return out;
   }

   public static String truncate(Font font, String s, int maxWidth) {
      if (s == null) {
         return "";
      }
      if (font.width(s) <= maxWidth) {
         return s;
      }
      String ellipsis = "...";
      int ew = font.width(ellipsis);
      if (maxWidth <= ew) {
         return "";
      }
      StringBuilder sb = new StringBuilder();
      for (int i = 0; i < s.length(); i++) {
         sb.append(s.charAt(i));
         if (font.width(sb.toString()) + ew > maxWidth) {
            sb.setLength(Math.max(0, sb.length() - 1));
            break;
         }
      }
      return sb + ellipsis;
   }

   public static int contrastTextOn(int bgColor) {
      int r = (bgColor >>> 16) & 0xFF;
      int g = (bgColor >>> 8) & 0xFF;
      int b = bgColor & 0xFF;
      int lum = (r * 299 + g * 587 + b * 114) / 1000;
      return lum > 172 ? 0xFF14181F : 0xFFF8FAFF;
   }

   public static int withAlpha(int argb, int alpha) {
      return ((alpha & 0xFF) << 24) | (argb & 0xFFFFFF);
   }

   public static int brighten(int argb, int delta) {
      int a = argb >>> 24 & 0xFF;
      int r = Math.min(255, Math.max(0, (argb >>> 16 & 0xFF) + delta));
      int g = Math.min(255, Math.max(0, (argb >>> 8 & 0xFF) + delta));
      int b = Math.min(255, Math.max(0, (argb & 0xFF) + delta));
      return a << 24 | r << 16 | g << 8 | b;
   }

   public static int blend(int c1, int c2, float t) {
      float cl = Math.max(0.0F, Math.min(1.0F, t));
      int a1 = c1 >>> 24 & 0xFF;
      int r1 = c1 >>> 16 & 0xFF;
      int g1 = c1 >>> 8 & 0xFF;
      int b1 = c1 & 0xFF;
      int a2 = c2 >>> 24 & 0xFF;
      int r2 = c2 >>> 16 & 0xFF;
      int g2 = c2 >>> 8 & 0xFF;
      int b2 = c2 & 0xFF;
      int a = (int)(a1 + (a2 - a1) * cl);
      int r = (int)(r1 + (r2 - r1) * cl);
      int g = (int)(g1 + (g2 - g1) * cl);
      int b = (int)(b1 + (b2 - b1) * cl);
      return a << 24 | r << 16 | g << 8 | b;
   }

   public static UUID parseUuidOrNull(String s) {
      if (s != null && !s.isBlank()) {
         try {
            return UUID.fromString(s);
         } catch (Exception ignored) {
         }
      }
      return null;
   }
}
