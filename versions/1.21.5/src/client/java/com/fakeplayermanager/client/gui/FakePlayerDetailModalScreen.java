package com.fakeplayermanager.client.gui;

import com.fakeplayermanager.client.config.ClientConfig;
import com.fakeplayermanager.client.config.ThemeManager;
import com.fakeplayermanager.client.state.ClientStateCache;
import com.fakeplayermanager.model.FakePlayerProfile;
import com.fakeplayermanager.model.OnlineFakePlayerInfo;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import com.fakeplayermanager.client.compat.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/**
 * Floating detail & location inspection modal opened from a fake player's right-click menu.
 */
public class FakePlayerDetailModalScreen extends ResponsiveFpmScreen {
   private final Screen parent;
   private final String targetId;

   public FakePlayerDetailModalScreen(Screen parent, String targetId) {
      super(Component.literal("假人详情与定位"), 244, 198, 262, 210);
      this.parent = parent;
      this.targetId = targetId == null ? "" : targetId;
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

   private OnlineFakePlayerInfo findLiveOnline() {
      for (OnlineFakePlayerInfo o : ClientStateCache.getOnlineFakePlayers()) {
         if (o.id != null && o.id.equalsIgnoreCase(this.targetId)) {
            return o;
         }
      }
      return null;
   }

   private FakePlayerProfile findLiveSaved() {
      return ClientStateCache.findProfileById(this.targetId);
   }

   @Override
   protected void renderScaled(GuiGraphics g, int mouseX, int mouseY, float delta) {
      ThemeManager.Theme theme = ThemeManager.current();
      ClientConfig cfg = ClientConfig.get();
      boolean serverOk = ClientStateCache.isServerComponentPresent();
      boolean canOperate = ClientStateCache.canOperateFakePlayers();

      UiHelper.drawWindow(g, 0, 0, this.canvasW, this.canvasH, theme, theme.accent());
      UiHelper.drawHeader(g, 1, 1, this.canvasW - 2, 26, theme);
      g.drawString(this.font, "假人详情与定位", 12, 9, theme.text(), false);
      boolean closeHov = UiHelper.hit((double)mouseX, (double)mouseY, this.canvasW - 22, 5, 16, 16);
      UiHelper.drawCloseButton(g, this.font, this.canvasW - 22, 5, closeHov, theme);

      OnlineFakePlayerInfo online = this.findLiveOnline();
      FakePlayerProfile saved = this.findLiveSaved();
      if (online == null && saved == null) {
         g.drawCenteredString(this.font, "未找到假人信息: " + this.targetId, this.canvasW / 2, this.canvasH / 2 - 4, theme.muted());
         return;
      }

      String id = online != null ? online.id : saved.id;
      String display = online != null ? online.getDisplayResolved() : saved.getDisplayResolved();
      UUID uuid = UiHelper.parseUuidOrNull(online != null ? online.uuid : saved.uuid);
      String dim = online != null ? online.dimension : saved.dimension;
      String gm = online != null ? online.gameMode : saved.gameMode;
      String cat = online != null ? online.getCategoryTrimmed() : saved.getCategoryTrimmed();
      int numId = online != null && online.numericId > 0 ? online.numericId : (saved != null ? saved.numericId : 0);

      int ix = 10;
      int iw = this.canvasW - 20;
      int y = 32;

      UiHelper.drawPanel(g, ix, y, iw, 38, theme.panel(), theme.border());
      UiHelper.drawPlayerHead(g, uuid, id, ix + 6, y + 7, 24);
      g.drawString(this.font, UiHelper.truncate(this.font, display + " (" + id + ")", iw - 74), ix + 34, y + 7, theme.text(), false);
      UiHelper.drawPill(
         g, this.font, ix + iw - 34, y + 6, online != null ? "在场" : "休眠",
         online != null ? theme.accent() : theme.panelAlt(),
         online != null ? UiHelper.contrastTextOn(theme.accent()) : theme.muted()
      );

      String meta = (cat.isEmpty() ? "未分类" : cat)
         + " · " + FakePlayerProfile.formatDimensionName(dim)
         + " · " + FakePlayerProfile.formatGameModeName(gm);
      g.drawString(this.font, UiHelper.truncate(this.font, meta, iw - 40), ix + 34, y + 22, theme.muted(), false);

      y += 43;
      int infoH = this.canvasH - y - 34;
      UiHelper.drawPanel(g, ix, y, iw, infoH, theme.panel(), theme.border());

      int iy = y + 7;
      String coords = online != null ? online.formatCoords() : saved.formatCoords();
      g.drawString(this.font, "坐标: " + UiHelper.truncate(this.font, coords, iw - 44), ix + 8, iy, theme.text(), false);
      iy += 13;

      String facing = online != null
         ? String.format(Locale.ROOT, "%.1f° / %.1f°", online.yaw, online.pitch)
         : saved.formatFacing();
      g.drawString(this.font, "朝向: " + UiHelper.truncate(this.font, facing, iw - 44), ix + 8, iy, theme.muted(), false);
      iy += 14;

      if (online != null) {
         float maxHp = Math.max(1.0F, online.maxHealth);
         int halfBar = (iw - 24) / 2;
         g.drawString(this.font, String.format(Locale.ROOT, "生命 %.0f/%.0f", online.health, maxHp), ix + 8, iy, theme.text(), false);
         UiHelper.drawProgressBar(g, ix + 8, iy + 10, halfBar, 5, online.health / maxHp, theme.accent(), theme);

         g.drawString(this.font, "饱食 " + online.food + "/20", ix + 16 + halfBar, iy, theme.text(), false);
         UiHelper.drawProgressBar(g, ix + 16 + halfBar, iy + 10, halfBar, 5, online.food / 20.0F, theme.gold(), theme);
         iy += 20;

         g.drawString(this.font, "动作: " + UiHelper.truncate(this.font, online.activeAction, iw - 44), ix + 8, iy, theme.accent(), false);
         iy += 12;
      }

      String note = (saved != null && saved.note != null && !saved.note.isBlank()) ? saved.note : "无备注";
      g.drawString(this.font, "备注: " + UiHelper.truncate(this.font, note, iw - 44), ix + 8, iy, theme.muted(), false);

      int btnY = this.canvasH - 26;
      int gap = 4;
      int bw = (iw - gap * 3) / 4;

      boolean tpDis = !canOperate || (online == null && !serverOk);
      boolean hov0 = UiHelper.hit((double)mouseX, (double)mouseY, ix, btnY, bw, 18);
      UiHelper.drawPrimaryButton(g, this.font, ix, btnY, bw, 18, "前往", theme.accent(), hov0, tpDis);

      boolean invDis = !cfg.moduleFakeInventory || (online == null && !serverOk);
      boolean hov1 = UiHelper.hit((double)mouseX, (double)mouseY, ix + (bw + gap), btnY, bw, 18);
      UiHelper.drawButton(g, this.font, ix + (bw + gap), btnY, bw, 18, online != null ? "背包" : "离线包", theme.panelAlt(), hov1 && !invDis ? theme.accent() : theme.border(), theme.text(), hov1, invDis);

      boolean hov2 = UiHelper.hit((double)mouseX, (double)mouseY, ix + (bw + gap) * 2, btnY, bw, 18);
      if (online != null) {
         UiHelper.drawButton(g, this.font, ix + (bw + gap) * 2, btnY, bw, 18, "✦ 追踪", theme.panelAlt(), hov2 && serverOk ? theme.gold() : theme.border(), theme.gold(), hov2, !serverOk);
      } else {
         UiHelper.drawButton(g, this.font, ix + (bw + gap) * 2, btnY, bw, 18, "派遣", theme.panelAlt(), hov2 && canOperate ? theme.accent() : theme.border(), theme.text(), hov2, !canOperate);
      }

      boolean hov3 = UiHelper.hit((double)mouseX, (double)mouseY, ix + (bw + gap) * 3, btnY, bw, 18);
      UiHelper.drawButton(g, this.font, ix + (bw + gap) * 3, btnY, bw, 18, "关闭", theme.panelAlt(), theme.border(), theme.text(), hov3, false);
   }

   @Override
   protected boolean onScaledMouseClicked(MouseButtonEvent event, boolean doubled) {
      if (!UiHelper.isLeftMouse(event)) {
         return false;
      }
      double mx = event.x();
      double my = event.y();
      if (UiHelper.hit(mx, my, this.canvasW - 26, 4, 22, 20)) {
         this.onClose();
         return true;
      }

      OnlineFakePlayerInfo online = this.findLiveOnline();
      FakePlayerProfile saved = this.findLiveSaved();
      if (online == null && saved == null) {
         return false;
      }
      String id = online != null ? online.id : saved.id;
      ClientConfig cfg = ClientConfig.get();
      boolean serverOk = ClientStateCache.isServerComponentPresent();
      boolean canOperate = ClientStateCache.canOperateFakePlayers();

      int ix = 10;
      int iw = this.canvasW - 20;
      int btnY = this.canvasH - 26;
      int gap = 4;
      int bw = (iw - gap * 3) / 4;

      if (canOperate && (online != null || serverOk) && UiHelper.hit(mx, my, ix, btnY, bw, 18)) {
         ClientStateCache.sendPlayerAction("tp_to_fake", id, "");
         this.onClose();
         return true;
      }
      if (cfg.moduleFakeInventory && (online != null || serverOk) && UiHelper.hit(mx, my, ix + (bw + gap), btnY, bw, 18)) {
         boolean forceFpm = !cfg.mainButtonFollowsIntercept || cfg.interceptFakeInventory;
         ClientStateCache.sendPlayerAction("open_inventory", id, forceFpm ? "force_fpm" : "");
         return true;
      }
      if (UiHelper.hit(mx, my, ix + (bw + gap) * 2, btnY, bw, 18)) {
         if (online != null && serverOk) {
            ClientStateCache.highlightFakePlayers(List.of(online.id), false);
            return true;
         } else if (online == null && canOperate) {
            ClientStateCache.sendPlayerAction("summon", id, "");
            return true;
         }
      }
      if (UiHelper.hit(mx, my, ix + (bw + gap) * 3, btnY, bw, 18)) {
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
