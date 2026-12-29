package com.fakeplayermanager.client.gui;

import com.fakeplayermanager.client.config.ThemeManager;
import com.fakeplayermanager.client.state.ClientStateCache;
import com.fakeplayermanager.model.FakePlayerProfile;
import com.fakeplayermanager.model.ServerSettingsData;
import com.mojang.blaze3d.platform.InputConstants;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import com.fakeplayermanager.client.compat.KeyEvent;
import com.fakeplayermanager.client.compat.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/**
 * Streamlined fake player profile editor (display name, game ID, dimension, game mode, position, facing, note).
 * Category assignment and live actions are managed via the right-click context submenu in the main manager.
 */
public class EditProfileModalScreen extends ResponsiveFpmScreen {
   private static final double[] STEPS = new double[]{0.1, 1.0, 15.0, 45.0};
   private static final String[] STEP_LABELS = new String[]{"0.1°", "1°", "15°", "45°"};
   private static final String[] GAME_MODES = new String[]{"survival", "creative", "adventure", "spectator"};
   private final Screen parent;
   private final FakePlayerProfile draft;
   private final boolean creatingNew;
   private EditBox displayBox;
   private EditBox idBox;
   private EditBox xBox;
   private EditBox yBox;
   private EditBox zBox;
   private EditBox yawBox;
   private EditBox pitchBox;
   private EditBox noteBox;
   private String displayVal;
   private String idVal;
   private String xVal;
   private String yVal;
   private String zVal;
   private String yawVal;
   private String pitchVal;
   private String noteVal;
   private int stepIndex = 1;
   private int dimIndex = 0;
   private int gameModeIndex = 0;
   private String validationError = "";
   private String openDropdown = null;
   private List<Component> pendingTooltip = null;

   public EditProfileModalScreen(Screen parent, FakePlayerProfile initial, boolean creatingNew) {
      super(Component.literal(creatingNew ? "新增假人" : "编辑假人档案"), 268, 238, 288, 250);
      this.parent = parent;
      this.creatingNew = creatingNew;
      this.draft = initial != null ? initial.copy() : createDefaultDraft();
      this.displayVal = this.draft.display != null ? this.draft.display : "";
      this.idVal = this.draft.id != null ? this.draft.id : "";
      this.xVal = fmt3(this.draft.x());
      this.yVal = fmt3(this.draft.y());
      this.zVal = fmt3(this.draft.z());
      this.yawVal = fmt3(this.draft.yaw);
      this.pitchVal = fmt3(this.draft.pitch);
      this.noteVal = this.draft.note != null ? this.draft.note : "";

      List<String> dims = ClientStateCache.getDimensions();
      for (int i = 0; i < dims.size(); i++) {
         if (dims.get(i).equals(this.draft.dimension)) {
            this.dimIndex = i;
            break;
         }
      }
      for (int i = 0; i < GAME_MODES.length; i++) {
         if (GAME_MODES[i].equalsIgnoreCase(this.draft.gameMode)) {
            this.gameModeIndex = i;
            break;
         }
      }
   }

   private static FakePlayerProfile createDefaultDraft() {
      FakePlayerProfile p = new FakePlayerProfile();
      int nextId = ClientStateCache.getNextNumericId();
      p.numericId = nextId;
      p.id = "Fake_" + nextId;
      Minecraft mc = Minecraft.getInstance();
      if (mc.player != null && mc.level != null) {
         p.dimension = mc.level.dimension().location().toString();
         p.setPos(mc.player.getX(), mc.player.getY(), mc.player.getZ());
         double y = (double)mc.player.getYRot() % 360.0;
         if (y >= 180.0) {
            y -= 360.0;
         }
         if (y < -180.0) {
            y += 360.0;
         }
         p.yaw = y;
         p.pitch = Math.max(-90.0, Math.min(90.0, (double)mc.player.getXRot()));
      }
      return p;
   }

   @Override
   protected void initScaledWidgets() {
      int halfW = (this.canvasW - 30) / 2;
      this.displayBox = this.addBox(12, 39, halfW, 16, this.displayVal, "默认 假人_" + this.draft.numericId);
      this.displayBox.setResponder(v -> this.displayVal = v);
      this.idBox = this.addBox(18 + halfW, 39, this.canvasW - 30 - halfW, 16, this.idVal, "如 Fake_1");
      this.idBox.setResponder(v -> this.idVal = v);

      int grabW = 54;
      int coordTotalW = this.canvasW - 24 - grabW - 4;
      int coordW = (coordTotalW - 6) / 3;
      this.xBox = this.addBox(12, 114, coordW, 16, this.xVal, "X");
      this.xBox.setResponder(v -> this.xVal = v);
      this.yBox = this.addBox(15 + coordW, 114, coordW, 16, this.yVal, "Y");
      this.yBox.setResponder(v -> this.yVal = v);
      this.zBox = this.addBox(18 + coordW * 2, 114, coordTotalW - coordW * 2 - 6, 16, this.zVal, "Z");
      this.zBox.setResponder(v -> this.zVal = v);

      int rotBoxW = Math.max(42, halfW - 34);
      this.yawBox = this.addBox(29, 151, rotBoxW, 16, this.yawVal, "左右");
      this.yawBox.setResponder(v -> this.yawVal = v);
      int rightX = 18 + halfW;
      this.pitchBox = this.addBox(rightX + 17, 151, this.canvasW - 12 - (rightX + 17) - 17, 16, this.pitchVal, "上下");
      this.pitchBox.setResponder(v -> this.pitchVal = v);

      this.noteBox = this.addBox(12, 185, this.canvasW - 24, 16, this.noteVal, "备注（分类与动作请右键假人）");
      this.noteBox.setResponder(v -> this.noteVal = v);
   }

   private EditBox addBox(int x, int y, int w, int h, String val, String hint) {
      EditBox box = new EditBox(this.font, x, y, w, h, Component.literal(hint));
      box.setMaxLength(128);
      box.setValue(val != null ? val : "");
      box.setHint(Component.literal(hint));
      this.addRenderableWidget(box);
      return box;
   }

   private static String fmt3(double v) {
      return String.format(Locale.ROOT, "%.3f", v);
   }

   @Override
   protected void renderScaled(GuiGraphics g, int mouseX, int mouseY, float delta) {
      ThemeManager.Theme theme = ThemeManager.current();
      boolean hasDropdown = this.openDropdown != null;
      this.pendingTooltip = null;

      UiHelper.drawWindow(g, 0, 0, this.canvasW, this.canvasH, theme);
      UiHelper.drawHeader(g, 1, 1, this.canvasW - 2, 24, theme);
      String titleStr = this.creatingNew ? "新增假人" : "编辑假人档案";
      g.drawString(this.font, titleStr, 10, 8, theme.text(), false);
      g.drawString(this.font, "#" + this.draft.numericId, 10 + this.font.width(titleStr) + 6, 8, theme.muted(), false);
      UiHelper.drawCloseButton(g, this.font, this.canvasW - 20, 4, !hasDropdown && UiHelper.hit((double)mouseX, (double)mouseY, this.canvasW - 20, 4, 16, 16), theme);

      int halfW = (this.canvasW - 30) / 2;
      int rightX = 18 + halfW;
      g.drawString(this.font, "中文显示名", 12, 29, theme.muted(), false);
      g.drawString(this.font, "游戏名 (英文/数字)", rightX, 29, theme.muted(), false);

      g.drawString(this.font, "所属维度", 12, 62, theme.muted(), false);
      g.drawString(this.font, "游戏模式", rightX, 62, theme.muted(), false);

      List<String> dims = ClientStateCache.getDimensions();
      String curDim = dims.isEmpty() ? "minecraft:overworld" : dims.get(Math.min(this.dimIndex, dims.size() - 1));
      boolean dimOpen = "dimension".equals(this.openDropdown);
      boolean dimHov = !hasDropdown && UiHelper.hit((double)mouseX, (double)mouseY, 12, 73, halfW, 16);
      this.drawDropdownBox(g, 12, 73, halfW, 16, FakePlayerProfile.formatDimensionName(curDim), dimOpen, dimHov, theme);

      String curGm = GAME_MODES[this.gameModeIndex];
      boolean gmOpen = "gamemode".equals(this.openDropdown);
      boolean gmHov = !hasDropdown && UiHelper.hit((double)mouseX, (double)mouseY, rightX, 73, this.canvasW - 30 - halfW, 16);
      this.drawDropdownBox(g, rightX, 73, this.canvasW - 30 - halfW, 16, FakePlayerProfile.formatGameModeName(curGm), gmOpen, gmHov, theme);

      g.drawString(this.font, "召唤坐标 X / Y / Z", 12, 103, theme.muted(), false);
      int grabW = 54;
      int grabX = this.canvasW - 12 - grabW;
      boolean grabHov = !hasDropdown && UiHelper.hit((double)mouseX, (double)mouseY, grabX, 114, grabW, 16);
      UiHelper.drawButton(
         g, this.font, grabX, 114, grabW, 16, "读当前位",
         theme.panelAlt(), theme.accent(), theme.accent(), grabHov, false
      );
      if (grabHov) {
         this.pendingTooltip = UiHelper.buildCommandTooltip("读取我的当前位置与朝向", "", "自动填入你此刻所在的维度、精确坐标与视线朝向");
      }

      g.drawString(this.font, "朝向 Yaw / Pitch", 12, 139, theme.muted(), false);
      int stepW = 24;
      int stepStartX = this.canvasW - 12 - (stepW * STEPS.length + (STEPS.length - 1) * 2);
      for (int i = 0; i < STEPS.length; i++) {
         int sx = stepStartX + i * (stepW + 2);
         boolean sel = i == this.stepIndex;
         UiHelper.drawSelectableButton(
            g, this.font, sx, 135, stepW, 14, STEP_LABELS[i],
            theme.accent(), sel,
            !hasDropdown && UiHelper.hit((double)mouseX, (double)mouseY, sx, 135, stepW, 14),
            false
         );
      }

      int rotBoxW = Math.max(42, halfW - 34);
      UiHelper.drawButton(g, this.font, 12, 151, 15, 16, "-", theme.panelAlt(), theme.border(), theme.text(), !hasDropdown && UiHelper.hit((double)mouseX, (double)mouseY, 12, 151, 15, 16), false);
      UiHelper.drawButton(g, this.font, 31 + rotBoxW, 151, 15, 16, "+", theme.panelAlt(), theme.border(), theme.text(), !hasDropdown && UiHelper.hit((double)mouseX, (double)mouseY, 31 + rotBoxW, 151, 15, 16), false);
      UiHelper.drawButton(g, this.font, rightX, 151, 15, 16, "-", theme.panelAlt(), theme.border(), theme.text(), !hasDropdown && UiHelper.hit((double)mouseX, (double)mouseY, rightX, 151, 15, 16), false);
      UiHelper.drawButton(g, this.font, this.canvasW - 27, 151, 15, 16, "+", theme.panelAlt(), theme.border(), theme.text(), !hasDropdown && UiHelper.hit((double)mouseX, (double)mouseY, this.canvasW - 27, 151, 15, 16), false);

      g.drawString(this.font, "备注说明", 12, 174, theme.muted(), false);

      if (!this.validationError.isEmpty()) {
         g.drawString(this.font, "⚠ " + UiHelper.truncate(this.font, this.validationError, this.canvasW - 24), 12, this.canvasH - 36, theme.danger(), false);
      }

      int btnY = this.canvasH - 24;
      if (this.creatingNew) {
         UiHelper.drawButton(g, this.font, this.canvasW - 196, btnY, 46, 18, "取消", theme.panelAlt(), theme.border(), theme.text(), !hasDropdown && UiHelper.hit((double)mouseX, (double)mouseY, this.canvasW - 196, btnY, 46, 18), false);
         UiHelper.drawButton(g, this.font, this.canvasW - 146, btnY, 62, 18, "仅存档案", theme.panelAlt(), theme.border(), theme.text(), !hasDropdown && UiHelper.hit((double)mouseX, (double)mouseY, this.canvasW - 146, btnY, 62, 18), false);
         UiHelper.drawPrimaryButton(g, this.font, this.canvasW - 80, btnY, 68, 18, "创建派遣", theme.accent(), !hasDropdown && UiHelper.hit((double)mouseX, (double)mouseY, this.canvasW - 80, btnY, 68, 18), false);
      } else {
         UiHelper.drawButton(g, this.font, this.canvasW - 122, btnY, 50, 18, "取消", theme.panelAlt(), theme.border(), theme.text(), !hasDropdown && UiHelper.hit((double)mouseX, (double)mouseY, this.canvasW - 122, btnY, 50, 18), false);
         UiHelper.drawPrimaryButton(g, this.font, this.canvasW - 68, btnY, 56, 18, "保存档案", theme.accent(), !hasDropdown && UiHelper.hit((double)mouseX, (double)mouseY, this.canvasW - 68, btnY, 56, 18), false);
      }
   }

   private void drawDropdownBox(GuiGraphics g, int x, int y, int w, int h, String value, boolean open, boolean hovered, ThemeManager.Theme theme) {
      int bg = (open || hovered) ? theme.panelAlt() : theme.panel();
      int bdr = open ? theme.accent() : (hovered ? UiHelper.blend(theme.border(), theme.accent(), 0.6F) : theme.border());
      g.fill(x, y, x + w, y + h, bg);
      UiHelper.drawOutline(g, x, y, w, h, bdr);
      g.drawString(this.font, UiHelper.truncate(this.font, value, w - 16), x + 5, y + (h - 7) / 2, theme.text(), false);
      g.drawString(this.font, open ? "▲" : "▼", x + w - 11, y + (h - 7) / 2, open ? theme.accent() : theme.muted(), false);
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
   protected boolean hasBlockingAboveJeiOverlay() {
      return this.openDropdown != null;
   }

   @Override
   protected boolean isVirtualPointOverAboveJeiOverlay(double vmx, double vmy) {
      if (super.isVirtualPointOverAboveJeiOverlay(vmx, vmy)) {
         return true;
      }
      if (this.openDropdown != null) {
         int halfW = (this.canvasW - 30) / 2;
         int rightX = 18 + halfW;
         int itemH = 19;
         if ("dimension".equals(this.openDropdown)) {
            int h = Math.max(itemH, ClientStateCache.getDimensions().size() * itemH) + 2;
            return UiHelper.hit(vmx, vmy, 12, 90, halfW, h);
         } else if ("gamemode".equals(this.openDropdown)) {
            int h = Math.max(itemH, GAME_MODES.length * itemH) + 2;
            return UiHelper.hit(vmx, vmy, rightX, 90, this.canvasW - 30 - halfW, h);
         }
      }
      return false;
   }

   @Override
   protected void renderUnscaledOverlay(GuiGraphics g, int screenMouseX, int screenMouseY, float delta) {
      if (this.openDropdown != null) {
         ThemeManager.Theme theme = ThemeManager.current();
         int vmx = (int)Math.round(this.toVirtualX((double)screenMouseX));
         int vmy = (int)Math.round(this.toVirtualY((double)screenMouseY));
         int halfW = (this.canvasW - 30) / 2;
         int rightX = 18 + halfW;

         g.nextStratum();
         g.pose().pushMatrix();
         g.pose().translate((float)this.offsetX, (float)this.offsetY);
         if (this.uiScale != 1.0F) {
            g.pose().scale(this.uiScale, this.uiScale);
         }

         if ("dimension".equals(this.openDropdown)) {
            List<String> dims = ClientStateCache.getDimensions();
            this.drawDropdownMenu(g, 12, 90, halfW, dims.stream().map(FakePlayerProfile::formatDimensionName).toList(), this.dimIndex, vmx, vmy, theme);
         } else if ("gamemode".equals(this.openDropdown)) {
            List<String> labels = new ArrayList<>();
            int perm = ClientStateCache.getViewerPermissionLevel();
            ServerSettingsData srvSet = ClientStateCache.getServerSettings();
            for (String m : GAME_MODES) {
               boolean locked = "creative".equals(m) && (perm < 4 || !srvSet.allowCreativeFakePlayers);
               labels.add(FakePlayerProfile.formatGameModeName(m) + (locked ? " (受限)" : ""));
            }
            this.drawDropdownMenu(g, rightX, 90, this.canvasW - 30 - halfW, labels, this.gameModeIndex, vmx, vmy, theme);
         }
         g.pose().popMatrix();
      } else if (this.pendingTooltip != null) {
         g.setComponentTooltipForNextFrame(this.font, this.pendingTooltip, screenMouseX, screenMouseY);
      }
   }

   private void drawDropdownMenu(GuiGraphics g, int x, int y, int w, List<String> items, int selectedIdx, int mx, int my, ThemeManager.Theme theme) {
      int itemH = 19;
      int h = Math.max(itemH, items.size() * itemH) + 2;
      UiHelper.drawFloatingWindow(g, x, y, w, h, theme, theme.accent());
      for (int i = 0; i < items.size(); i++) {
         int iy = y + 1 + i * itemH;
         boolean sel = i == selectedIdx;
         boolean hov = UiHelper.hit((double)mx, (double)my, x + 1, iy, w - 2, itemH);
         if (sel) {
            g.fill(x + 1, iy, x + w - 1, iy + itemH, theme.accent());
         } else if (hov) {
            g.fill(x + 1, iy, x + w - 1, iy + itemH, theme.panelAlt());
         }
         int txtColor = sel ? UiHelper.contrastTextOn(theme.accent()) : theme.text();
         g.drawString(this.font, UiHelper.truncate(this.font, items.get(i), w - 12), x + 6, iy + 5, txtColor, false);
      }
   }

   @Override
   public boolean keyPressed(KeyEvent event) {
      if (this.openDropdown != null && event.key() == InputConstants.KEY_ESCAPE) {
         this.openDropdown = null;
         return true;
      }
      return super.keyPressed(event);
   }

   @Override
   protected boolean onScaledMouseClicked(MouseButtonEvent event, boolean doubled) {
      if (!UiHelper.isLeftMouse(event)) {
         return false;
      }
      double mx = event.x();
      double my = event.y();
      int halfW = (this.canvasW - 30) / 2;
      int rightX = 18 + halfW;

      if (this.openDropdown != null) {
         int itemH = 19;
         if ("dimension".equals(this.openDropdown)) {
            List<String> dims = ClientStateCache.getDimensions();
            for (int i = 0; i < dims.size(); i++) {
               if (UiHelper.hit(mx, my, 12, 91 + i * itemH, halfW, itemH)) {
                  this.dimIndex = i;
                  this.openDropdown = null;
                  return true;
               }
            }
         } else if ("gamemode".equals(this.openDropdown)) {
            int gw = this.canvasW - 30 - halfW;
            for (int i = 0; i < GAME_MODES.length; i++) {
               if (UiHelper.hit(mx, my, rightX, 91 + i * itemH, gw, itemH)) {
                  this.gameModeIndex = i;
                  this.openDropdown = null;
                  return true;
               }
            }
         }
         this.openDropdown = null;
         return true;
      }

      if (UiHelper.hit(mx, my, this.canvasW - 22, 4, 18, 18)) {
         this.onClose();
         return true;
      }

      if (UiHelper.hit(mx, my, 12, 73, halfW, 16)) {
         this.openDropdown = "dimension";
         return true;
      }
      if (UiHelper.hit(mx, my, rightX, 73, this.canvasW - 30 - halfW, 16)) {
         this.openDropdown = "gamemode";
         return true;
      }

      int grabW = 54;
      int grabX = this.canvasW - 12 - grabW;
      if (UiHelper.hit(mx, my, grabX, 114, grabW, 16)) {
         Minecraft mc = Minecraft.getInstance();
         if (mc.player != null && mc.level != null) {
            this.xBox.setValue(fmt3(mc.player.getX()));
            this.yBox.setValue(fmt3(mc.player.getY()));
            this.zBox.setValue(fmt3(mc.player.getZ()));
            double yaw = (double)mc.player.getYRot() % 360.0;
            if (yaw >= 180.0) {
               yaw -= 360.0;
            }
            if (yaw < -180.0) {
               yaw += 360.0;
            }
            this.yawBox.setValue(fmt3(yaw));
            this.pitchBox.setValue(fmt3(Math.max(-90.0, Math.min(90.0, (double)mc.player.getXRot()))));
            String dim = mc.level.dimension().location().toString();
            List<String> dims = ClientStateCache.getDimensions();
            for (int i = 0; i < dims.size(); i++) {
               if (dims.get(i).equals(dim)) {
                  this.dimIndex = i;
                  break;
               }
            }
         }
         return true;
      }

      int stepW = 24;
      int stepStartX = this.canvasW - 12 - (stepW * STEPS.length + (STEPS.length - 1) * 2);
      for (int i = 0; i < STEPS.length; i++) {
         int sx = stepStartX + i * (stepW + 2);
         if (UiHelper.hit(mx, my, sx, 135, stepW, 14)) {
            this.stepIndex = i;
            return true;
         }
      }

      int rotBoxW = Math.max(42, halfW - 34);
      if (UiHelper.hit(mx, my, 12, 151, 15, 16)) {
         this.nudgeBox(this.yawBox, -STEPS[this.stepIndex], true);
         return true;
      }
      if (UiHelper.hit(mx, my, 31 + rotBoxW, 151, 15, 16)) {
         this.nudgeBox(this.yawBox, STEPS[this.stepIndex], true);
         return true;
      }
      if (UiHelper.hit(mx, my, rightX, 151, 15, 16)) {
         this.nudgeBox(this.pitchBox, -STEPS[this.stepIndex], false);
         return true;
      }
      if (UiHelper.hit(mx, my, this.canvasW - 27, 151, 15, 16)) {
         this.nudgeBox(this.pitchBox, STEPS[this.stepIndex], false);
         return true;
      }

      int btnY = this.canvasH - 24;
      if (this.creatingNew) {
         if (UiHelper.hit(mx, my, this.canvasW - 196, btnY, 46, 18)) {
            this.onClose();
            return true;
         }
         if (UiHelper.hit(mx, my, this.canvasW - 146, btnY, 62, 18)) {
            this.attemptSave(false);
            return true;
         }
         if (UiHelper.hit(mx, my, this.canvasW - 80, btnY, 68, 18)) {
            this.attemptSave(true);
            return true;
         }
      } else {
         if (UiHelper.hit(mx, my, this.canvasW - 122, btnY, 50, 18)) {
            this.onClose();
            return true;
         }
         if (UiHelper.hit(mx, my, this.canvasW - 68, btnY, 56, 18)) {
            this.attemptSave(false);
            return true;
         }
      }
      return false;
   }

   private void nudgeBox(EditBox box, double delta, boolean isYaw) {
      try {
         double v = Double.parseDouble(box.getValue().trim()) + delta;
         if (!isYaw) {
            v = Math.max(-90.0, Math.min(90.0, v));
         } else {
            while (v >= 180.0) {
               v -= 360.0;
            }
            while (v < -180.0) {
               v += 360.0;
            }
         }
         box.setValue(fmt3(v));
         this.validationError = "";
      } catch (NumberFormatException ignored) {
         this.validationError = isYaw ? "左右朝向格式无效" : "上下朝向格式无效";
      }
   }

   private void attemptSave(boolean autoSummon) {
      String id = this.idBox.getValue().trim();
      if (id.isEmpty() || !id.matches("[A-Za-z0-9_]{1,16}")) {
         this.validationError = "游戏名必须为 1-16 位字母/数字/下划线";
         return;
      }

      double x;
      double y;
      double z;
      try {
         x = Double.parseDouble(this.xBox.getValue().trim());
         y = Double.parseDouble(this.yBox.getValue().trim());
         z = Double.parseDouble(this.zBox.getValue().trim());
      } catch (NumberFormatException ignored) {
         this.validationError = "坐标 X / Y / Z 必须为有效数字";
         return;
      }

      String coordErrX = FakePlayerProfile.validateCoordinate(x, "X");
      String coordErrY = FakePlayerProfile.validateCoordinate(y, "Y");
      String coordErrZ = FakePlayerProfile.validateCoordinate(z, "Z");
      if (coordErrX != null || coordErrY != null || coordErrZ != null) {
         this.validationError = coordErrX != null ? coordErrX : (coordErrY != null ? coordErrY : coordErrZ);
         return;
      }

      double yaw;
      double pitch;
      try {
         yaw = Double.parseDouble(this.yawBox.getValue().trim());
         pitch = Double.parseDouble(this.pitchBox.getValue().trim());
      } catch (NumberFormatException ignored) {
         this.validationError = "朝向 左右 / 上下 必须为有效数字";
         return;
      }

      String yawErr = FakePlayerProfile.validateYawPitch(yaw, pitch);
      if (yawErr != null) {
         this.validationError = yawErr;
         return;
      }

      String gm = GAME_MODES[this.gameModeIndex];
      int perm = ClientStateCache.getViewerPermissionLevel();
      ServerSettingsData srvSet = ClientStateCache.getServerSettings();
      if ("creative".equals(gm) && (perm < 4 || !srvSet.allowCreativeFakePlayers)) {
         this.validationError = "创造模式假人需要 OP 4 级并在“权限与同步”中开启允许创造假人";
         return;
      }

      FakePlayerProfile out = this.draft.copy();
      out.id = id;
      out.display = this.displayBox.getValue().trim();
      List<String> dims = ClientStateCache.getDimensions();
      out.dimension = dims.isEmpty() ? "minecraft:overworld" : dims.get(Math.min(this.dimIndex, dims.size() - 1));
      out.setPos(x, y, z);
      out.yaw = yaw;
      out.pitch = pitch;
      out.gameMode = gm;
      out.actions = new ArrayList<>();
      out.note = this.noteBox.getValue().trim();

      FakePlayerProfile existing = ClientStateCache.findProfileById(out.id);
      if (existing != null && this.creatingNew && autoSummon) {
         this.validationError = "已存在同名档案 (" + out.id + ")，请更换游戏名或点击“仅保存档案”选择覆盖";
         return;
      }
      if (existing != null && !autoSummon) {
         if (this.minecraft != null) {
            this.minecraft.setScreen(new OverwriteConfirmScreen(this.parent, out, existing));
         }
      } else {
         ClientStateCache.saveProfile(out, autoSummon ? "create_and_summon" : "full");
         this.onClose();
      }
   }

   @Override
   public void onClose() {
      if (this.minecraft != null) {
         this.minecraft.setScreen(this.parent);
      }
   }
}
