package com.fakeplayermanager.menu;

import java.util.function.BooleanSupplier;
import java.util.function.IntConsumer;
import net.minecraft.core.NonNullList;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.world.Container;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.DataSlot;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.item.equipment.Equippable;
import net.minecraft.world.level.block.ShulkerBoxBlock;

/**
 * Compact GCA-aligned fake player inventory menu (supports live online, recalled offline,
 * and configurable right-side OR left-below-quick-actions floating Ender Chest drawers!).
 */
public class FakeInventoryMenu extends AbstractContainerMenu {
   // Client-registered hook so client menu knows whether Ender Chest drawers open on the left side
   public static BooleanSupplier clientEnderOnLeftSupplier = () -> false;

   // Compact 1:1 native panel dimensions
   public static final int GUI_WIDTH = 190;
   public static final int GUI_HEIGHT = 248;

   // Shared horizontal start for ALL 9-column rows (strict vertical alignment!)
   public static final int GRID_X = 14;

   // Top section: Fake player equipment & inventory
   public static final int FAKE_EQUIP_Y = 27;
   public static final int FAKE_INV_Y = 48;
   public static final int FAKE_HOTBAR_Y = 104;
   public static final int FAKE_SELECTOR_Y = 123;

   // Bottom section: Viewer inventory (exact same GRID_X as fake inventory!)
   public static final int VIEWER_INV_Y = 152;
   public static final int VIEWER_HOTBAR_Y = 210;

   // Floating drawer dimensions
   public static final int DRAWER_W = 178;
   public static final int DRAWER_H = 78;

   // Right-side layout (default)
   public static final int DRAWER_RIGHT_X = GUI_WIDTH + 6;
   public static final int FAKE_ENDER_RIGHT_Y = 26;
   public static final int VIEWER_ENDER_RIGHT_Y = 148;

   // Left-side layout (below Quick Actions tab on left, leaving right 100% clear for JEI!)
   public static final int DRAWER_LEFT_X = -6 - DRAWER_W;
   public static final int FAKE_ENDER_LEFT_Y = 52;
   public static final int VIEWER_ENDER_LEFT_Y = 136;

   // Legacy constants kept for readability
   public static final int DRAWER_X = DRAWER_RIGHT_X;
   public static final int FAKE_ENDER_DRAWER_Y = FAKE_ENDER_RIGHT_Y;
   public static final int VIEWER_ENDER_DRAWER_Y = VIEWER_ENDER_RIGHT_Y;

   // Native clickMenuButton IDs
   public static final int BTN_TOGGLE_VIEWER_ENDER = 0;
   public static final int BTN_TOGGLE_FAKE_ENDER = 1;
   public static final int BTN_OPEN_FAKE_ENDER = 2;
   public static final int BTN_CLOSE_FAKE_ENDER = 3;
   public static final int BTN_OPEN_VIEWER_ENDER = 4;
   public static final int BTN_CLOSE_VIEWER_ENDER = 5;
   public static final int BTN_SELECT_HOTBAR_BASE = 10; // 10..18 -> hotbar 0..8
   public static final int BTN_CLOSE_SHULKER = 20;
   public static final int BTN_OPEN_SHULKER_BASE = 100; // 100..230 -> source slot 0..130

   // Floating Shulker window dimensions (matches 9x3 chest layout)
   public static final int SHULKER_WIN_W = 178;
   public static final int SHULKER_WIN_H = 78;

   // Slot index constants
   public static final int FAKE_ARMOR_START = 0;
   public static final int FAKE_ARMOR_END = 4;
   public static final int FAKE_OFFHAND_SLOT = 4;
   public static final int FAKE_INV_START = 5;
   public static final int FAKE_INV_END = 41;
   public static final int FAKE_ENDER_START = 41;
   public static final int FAKE_ENDER_END = 68;
   public static final int VIEWER_INV_START = 68;
   public static final int VIEWER_INV_END = 104;
   public static final int VIEWER_ENDER_START = 104;
   public static final int VIEWER_ENDER_END = 131;
   public static final int SHULKER_START = 131;
   public static final int SHULKER_END = 158;

   private static final EquipmentSlot[] ARMOR_ORDER = new EquipmentSlot[]{
      EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET
   };
   private static final Identifier[] ARMOR_ICONS = new Identifier[]{
      InventoryMenu.EMPTY_ARMOR_SLOT_HELMET,
      InventoryMenu.EMPTY_ARMOR_SLOT_CHESTPLATE,
      InventoryMenu.EMPTY_ARMOR_SLOT_LEGGINGS,
      InventoryMenu.EMPTY_ARMOR_SLOT_BOOTS
   };

   private final FakeInventoryOpenData openData;
   private final Player targetPlayer;
   private final Runnable onCloseCallback;
   private final IntConsumer onHotbarChangeCallback;
   private final boolean enderOnLeft;
   private int fakeEnderChestOpen = 0;
   private int viewerEnderChestOpen = 0;
   private int fakeSelectedHotbar = 0;
   private int openShulkerSourceSlot = -1;
   private final NonNullList<ItemStack> shulkerItems = NonNullList.withSize(27, ItemStack.EMPTY);
   private final ShulkerBackingContainer shulkerContainer;
   private boolean flushingShulker = false;

   public FakeInventoryMenu(int syncId, Inventory viewerInventory, FakeInventoryOpenData data) {
      this(
         syncId,
         viewerInventory,
         new SimpleContainer(41),
         new SimpleContainer(27),
         new SimpleContainer(27),
         null,
         0,
         null,
         null,
         data,
         clientEnderOnLeftSupplier.getAsBoolean(),
         false,
         false
      );
   }

   public FakeInventoryMenu(
      int syncId,
      Inventory viewerInventory,
      Container fakeInvRaw,
      Container fakeEnder,
      Container viewerEnder,
      Player targetPlayer,
      FakeInventoryOpenData data,
      boolean initialFakeEnderOpen,
      boolean initialViewerEnderOpen
   ) {
      this(
         syncId,
         viewerInventory,
         fakeInvRaw,
         fakeEnder,
         viewerEnder,
         targetPlayer,
         targetPlayer != null ? targetPlayer.getInventory().getSelectedSlot() : 0,
         null,
         null,
         data,
         false,
         initialFakeEnderOpen,
         initialViewerEnderOpen
      );
   }

   public FakeInventoryMenu(
      int syncId,
      Inventory viewerInventory,
      Container fakeInvRaw,
      Container fakeEnder,
      Container viewerEnder,
      Player targetPlayer,
      int initialSelectedHotbar,
      IntConsumer onHotbarChangeCallback,
      Runnable onCloseCallback,
      FakeInventoryOpenData data,
      boolean initialFakeEnderOpen,
      boolean initialViewerEnderOpen
   ) {
      this(
         syncId,
         viewerInventory,
         fakeInvRaw,
         fakeEnder,
         viewerEnder,
         targetPlayer,
         initialSelectedHotbar,
         onHotbarChangeCallback,
         onCloseCallback,
         data,
         false,
         initialFakeEnderOpen,
         initialViewerEnderOpen
      );
   }

   private FakeInventoryMenu(
      int syncId,
      Inventory viewerInventory,
      Container fakeInvRaw,
      Container fakeEnder,
      Container viewerEnder,
      Player targetPlayer,
      int initialSelectedHotbar,
      IntConsumer onHotbarChangeCallback,
      Runnable onCloseCallback,
      FakeInventoryOpenData data,
      boolean enderOnLeft,
      boolean initialFakeEnderOpen,
      boolean initialViewerEnderOpen
   ) {
      super(FakePlayerMenus.FAKE_INVENTORY, syncId);
      this.openData = data;
      this.targetPlayer = targetPlayer;
      this.fakeSelectedHotbar = Math.max(0, Math.min(8, initialSelectedHotbar));
      this.onHotbarChangeCallback = onHotbarChangeCallback;
      this.onCloseCallback = onCloseCallback;
      this.enderOnLeft = enderOnLeft;
      this.fakeEnderChestOpen = initialFakeEnderOpen ? 1 : 0;
      this.viewerEnderChestOpen = initialViewerEnderOpen ? 1 : 0;
      this.shulkerContainer = new ShulkerBackingContainer();

      Container fakeInv = (fakeInvRaw instanceof Inventory) ? new FakeInventoryContainerWrapper(fakeInvRaw) : fakeInvRaw;

      // 0..3: Fake player armor (HEAD, CHEST, LEGS, FEET)
      for (int i = 0; i < 4; i++) {
         EquipmentSlot eqSlot = ARMOR_ORDER[i];
         int invIdx = eqSlot.getIndex(36);
         this.addSlot(new ArmorSlot(fakeInv, invIdx, GRID_X + i * 18, FAKE_EQUIP_Y, eqSlot, ARMOR_ICONS[i]));
      }

      // 4: Fake player offhand at col 5
      this.addSlot(new OffhandSlot(fakeInv, Inventory.SLOT_OFFHAND, GRID_X + 5 * 18, FAKE_EQUIP_Y, this::isSlotLockedAsOpenShulker));

      // 5..31: Fake player main inventory (9..35)
      for (int row = 0; row < 3; row++) {
         for (int col = 0; col < 9; col++) {
            int invIndex = 9 + row * 9 + col;
            this.addSlot(new LockableSlot(fakeInv, invIndex, GRID_X + col * 18, FAKE_INV_Y + row * 18, Slot.Section.CONTAINER, this::isSlotLockedAsOpenShulker));
         }
      }

      // 32..40: Fake player hotbar (0..8)
      for (int col = 0; col < 9; col++) {
         this.addSlot(new LockableSlot(fakeInv, col, GRID_X + col * 18, FAKE_HOTBAR_Y, Slot.Section.CONTAINER, this::isSlotLockedAsOpenShulker));
      }

      int enderDrawerX = enderOnLeft ? DRAWER_LEFT_X : DRAWER_RIGHT_X;
      int fakeEnderY = enderOnLeft ? FAKE_ENDER_LEFT_Y : FAKE_ENDER_RIGHT_Y;
      int viewerEnderY = enderOnLeft ? VIEWER_ENDER_LEFT_Y : VIEWER_ENDER_RIGHT_Y;

      // 41..67: Fake player ender chest (floating drawer, toggleable)
      for (int row = 0; row < 3; row++) {
         for (int col = 0; col < 9; col++) {
            int idx = row * 9 + col;
            this.addSlot(new ToggleableSlot(
               fakeEnder, idx, enderDrawerX + 8 + col * 18, fakeEnderY + 18 + row * 18, this::isFakeEnderChestOpen, this::isSlotLockedAsOpenShulker
            ));
         }
      }

      // 68..94: Viewer main inventory (9..35)
      for (int row = 0; row < 3; row++) {
         for (int col = 0; col < 9; col++) {
            int invIndex = 9 + row * 9 + col;
            this.addSlot(new LockableSlot(viewerInventory, invIndex, GRID_X + col * 18, VIEWER_INV_Y + row * 18, Slot.Section.INVENTORY, this::isSlotLockedAsOpenShulker));
         }
      }

      // 95..103: Viewer hotbar (0..8)
      for (int col = 0; col < 9; col++) {
         this.addSlot(new LockableSlot(viewerInventory, col, GRID_X + col * 18, VIEWER_HOTBAR_Y, Slot.Section.HOTBAR, this::isSlotLockedAsOpenShulker));
      }

      // 104..130: Viewer ender chest (floating drawer, toggleable)
      for (int row = 0; row < 3; row++) {
         for (int col = 0; col < 9; col++) {
            int idx = row * 9 + col;
            this.addSlot(new ToggleableSlot(
               viewerEnder, idx, enderDrawerX + 8 + col * 18, viewerEnderY + 18 + row * 18, this::isViewerEnderChestOpen, this::isSlotLockedAsOpenShulker
            ));
         }
      }

      // 131..157: Floating QuickShulker 27-slot window (coordinates relative to shulker window origin)
      for (int row = 0; row < 3; row++) {
         for (int col = 0; col < 9; col++) {
            int idx = row * 9 + col;
            this.addSlot(new ShulkerSlot(
               this.shulkerContainer, idx, 8 + col * 18, 18 + row * 18, this::isShulkerOpen
            ));
         }
      }

      // DataSlot 0: viewerEnderChestOpen
      this.addDataSlot(new DataSlot() {
         @Override
         public int get() {
            return FakeInventoryMenu.this.viewerEnderChestOpen;
         }

         @Override
         public void set(int value) {
            FakeInventoryMenu.this.viewerEnderChestOpen = value != 0 ? 1 : 0;
         }
      });

      // DataSlot 1: fakeEnderChestOpen
      this.addDataSlot(new DataSlot() {
         @Override
         public int get() {
            return FakeInventoryMenu.this.fakeEnderChestOpen;
         }

         @Override
         public void set(int value) {
            FakeInventoryMenu.this.fakeEnderChestOpen = value != 0 ? 1 : 0;
         }
      });

      // DataSlot 2: fakeSelectedHotbar
      this.addDataSlot(new DataSlot() {
         @Override
         public int get() {
            return FakeInventoryMenu.this.targetPlayer != null
               ? FakeInventoryMenu.this.targetPlayer.getInventory().getSelectedSlot()
               : FakeInventoryMenu.this.fakeSelectedHotbar;
         }

         @Override
         public void set(int value) {
            FakeInventoryMenu.this.fakeSelectedHotbar = Math.max(0, Math.min(8, value));
         }
      });

      // DataSlot 3: openShulkerSourceSlot (-1 = closed, 0..130 = open source slot)
      this.addDataSlot(new DataSlot() {
         @Override
         public int get() {
            return FakeInventoryMenu.this.openShulkerSourceSlot;
         }

         @Override
         public void set(int value) {
            if (value < 0 || value >= SHULKER_START) {
               FakeInventoryMenu.this.openShulkerSourceSlot = -1;
            } else {
               FakeInventoryMenu.this.openShulkerSourceSlot = value;
            }
         }
      });
   }

   public FakeInventoryOpenData getOpenData() {
      return this.openData;
   }

   public boolean isEnderDrawerOnLeft() {
      return this.enderOnLeft;
   }

   public int getEnderDrawerX() {
      return this.enderOnLeft ? DRAWER_LEFT_X : DRAWER_RIGHT_X;
   }

   public int getFakeEnderDrawerY() {
      return this.enderOnLeft ? FAKE_ENDER_LEFT_Y : FAKE_ENDER_RIGHT_Y;
   }

   public int getViewerEnderDrawerY() {
      return this.enderOnLeft ? VIEWER_ENDER_LEFT_Y : VIEWER_ENDER_RIGHT_Y;
   }

   public boolean isOfflineMode() {
      return "离线存档".equals(this.openData.verifyMethod());
   }

   public boolean isFakeEnderChestOpen() {
      return this.fakeEnderChestOpen != 0;
   }

   public void setFakeEnderChestOpen(boolean open) {
      this.fakeEnderChestOpen = open ? 1 : 0;
   }

   public boolean isViewerEnderChestOpen() {
      return this.viewerEnderChestOpen != 0;
   }

   public void setViewerEnderChestOpen(boolean open) {
      this.viewerEnderChestOpen = open ? 1 : 0;
   }

   public int getFakeSelectedHotbar() {
      return this.targetPlayer != null ? this.targetPlayer.getInventory().getSelectedSlot() : this.fakeSelectedHotbar;
   }

   public static boolean isShulkerBox(ItemStack stack) {
      return stack != null
         && !stack.isEmpty()
         && stack.getItem() instanceof BlockItem bi
         && bi.getBlock() instanceof ShulkerBoxBlock;
   }

   public boolean isShulkerOpen() {
      return this.openShulkerSourceSlot >= 0 && this.openShulkerSourceSlot < SHULKER_START;
   }

   public int getOpenShulkerSourceSlot() {
      return this.openShulkerSourceSlot;
   }

   public ItemStack getOpenShulkerStack() {
      if (!this.isShulkerOpen() || this.openShulkerSourceSlot >= this.slots.size()) {
         return ItemStack.EMPTY;
      }
      ItemStack stack = this.slots.get(this.openShulkerSourceSlot).getItem();
      return isShulkerBox(stack) ? stack : ItemStack.EMPTY;
   }

   public String getOpenShulkerRegionLabel() {
      int idx = this.openShulkerSourceSlot;
      if (idx >= FAKE_ENDER_START && idx < FAKE_ENDER_END) {
         return "假人末影箱";
      }
      if (idx >= VIEWER_ENDER_START && idx < VIEWER_ENDER_END) {
         return "我的末影箱";
      }
      if (idx >= VIEWER_INV_START && idx < VIEWER_INV_END) {
         return "我的背包";
      }
      return "假人背包";
   }

   private boolean isSlotLockedAsOpenShulker(int slotIndex) {
      return this.openShulkerSourceSlot >= 0 && this.openShulkerSourceSlot == slotIndex;
   }

   private void clearShulkerItems() {
      for (int i = 0; i < this.shulkerItems.size(); i++) {
         this.shulkerItems.set(i, ItemStack.EMPTY);
      }
   }

   private void flushShulkerToSource() {
      if (this.flushingShulker || !this.isShulkerOpen()) {
         return;
      }
      if (this.openShulkerSourceSlot >= this.slots.size()) {
         this.openShulkerSourceSlot = -1;
         return;
      }
      Slot src = this.slots.get(this.openShulkerSourceSlot);
      ItemStack stack = src.getItem();
      if (!isShulkerBox(stack) || stack.getCount() != 1) {
         this.openShulkerSourceSlot = -1;
         this.clearShulkerItems();
         return;
      }
      this.flushingShulker = true;
      try {
         stack.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(this.shulkerItems));
         src.setChanged();
      } finally {
         this.flushingShulker = false;
      }
   }

   private void closeShulkerInternal(boolean flush) {
      if (flush) {
         this.flushShulkerToSource();
      }
      this.openShulkerSourceSlot = -1;
      this.clearShulkerItems();
   }

   private boolean openShulkerServer(int slotIdx) {
      if (slotIdx < 0 || slotIdx >= SHULKER_START || slotIdx >= this.slots.size()) {
         return false;
      }
      if (this.openShulkerSourceSlot == slotIdx) {
         this.closeShulkerInternal(true);
         this.broadcastChanges();
         return true;
      }
      Slot slot = this.slots.get(slotIdx);
      if (!slot.isActive()) {
         return false;
      }
      ItemStack stack = slot.getItem();
      if (!isShulkerBox(stack) || stack.getCount() != 1) {
         return false;
      }
      if (this.isShulkerOpen()) {
         this.flushShulkerToSource();
      }
      this.clearShulkerItems();
      ItemContainerContents contents = stack.getOrDefault(DataComponents.CONTAINER, ItemContainerContents.EMPTY);
      contents.copyInto(this.shulkerItems);
      this.openShulkerSourceSlot = slotIdx;
      this.broadcastFullState();
      return true;
   }

   /**
    * Client-side instant preview when clicking/hotkeying a shulker slot (authoritative sync follows from server).
    */
   public boolean openShulkerClientPreview(int slotIdx) {
      if (slotIdx < 0 || slotIdx >= SHULKER_START || slotIdx >= this.slots.size()) {
         return false;
      }
      if (this.openShulkerSourceSlot == slotIdx) {
         this.openShulkerSourceSlot = -1;
         this.clearShulkerItems();
         return false;
      }
      Slot slot = this.slots.get(slotIdx);
      if (!slot.isActive()) {
         return false;
      }
      ItemStack stack = slot.getItem();
      if (!isShulkerBox(stack) || stack.getCount() != 1) {
         return false;
      }
      this.clearShulkerItems();
      ItemContainerContents contents = stack.getOrDefault(DataComponents.CONTAINER, ItemContainerContents.EMPTY);
      contents.copyInto(this.shulkerItems);
      this.openShulkerSourceSlot = slotIdx;
      return true;
   }

   public void closeShulkerClientPreview() {
      this.openShulkerSourceSlot = -1;
      this.clearShulkerItems();
   }

   private void closeShulkerIfInRange(int startInclusive, int endExclusive) {
      if (this.openShulkerSourceSlot >= startInclusive && this.openShulkerSourceSlot < endExclusive) {
         this.closeShulkerInternal(true);
      }
   }

   @Override
   public void clicked(int slotId, int button, ContainerInput containerInput, Player player) {
      if (this.isShulkerOpen()) {
         // Validate source shulker still exists intact; close if vanished
         ItemStack srcStack = this.getOpenShulkerStack();
         if (srcStack.isEmpty() || srcStack.getCount() != 1) {
            this.closeShulkerInternal(false);
            this.broadcastChanges();
         } else {
            if (slotId == this.openShulkerSourceSlot) {
               return;
            }
            // Prevent hotbar SWAP (1..9) from moving the locked viewer hotbar shulker box
            if (containerInput == ContainerInput.SWAP && button >= 0 && button < 9) {
               int viewerHotbarSlotIdx = VIEWER_INV_START + 27 + button;
               if (viewerHotbarSlotIdx == this.openShulkerSourceSlot) {
                  return;
               }
            }
         }
      }
      super.clicked(slotId, button, containerInput, player);
   }

   @Override
   public boolean clickMenuButton(Player player, int buttonId) {
      if (buttonId == BTN_TOGGLE_VIEWER_ENDER) {
         this.viewerEnderChestOpen = this.viewerEnderChestOpen == 0 ? 1 : 0;
         if (this.viewerEnderChestOpen == 0) {
            this.closeShulkerIfInRange(VIEWER_ENDER_START, VIEWER_ENDER_END);
         }
         this.broadcastChanges();
         return true;
      }
      if (buttonId == BTN_TOGGLE_FAKE_ENDER) {
         this.fakeEnderChestOpen = this.fakeEnderChestOpen == 0 ? 1 : 0;
         if (this.fakeEnderChestOpen == 0) {
            this.closeShulkerIfInRange(FAKE_ENDER_START, FAKE_ENDER_END);
         }
         this.broadcastChanges();
         return true;
      }
      if (buttonId == BTN_OPEN_FAKE_ENDER) {
         this.fakeEnderChestOpen = 1;
         this.broadcastChanges();
         return true;
      }
      if (buttonId == BTN_CLOSE_FAKE_ENDER) {
         this.fakeEnderChestOpen = 0;
         this.closeShulkerIfInRange(FAKE_ENDER_START, FAKE_ENDER_END);
         this.broadcastChanges();
         return true;
      }
      if (buttonId == BTN_OPEN_VIEWER_ENDER) {
         this.viewerEnderChestOpen = 1;
         this.broadcastChanges();
         return true;
      }
      if (buttonId == BTN_CLOSE_VIEWER_ENDER) {
         this.viewerEnderChestOpen = 0;
         this.closeShulkerIfInRange(VIEWER_ENDER_START, VIEWER_ENDER_END);
         this.broadcastChanges();
         return true;
      }
      if (buttonId == BTN_CLOSE_SHULKER) {
         this.closeShulkerInternal(true);
         this.broadcastChanges();
         return true;
      }
      if (buttonId >= BTN_OPEN_SHULKER_BASE && buttonId < BTN_OPEN_SHULKER_BASE + SHULKER_START) {
         return this.openShulkerServer(buttonId - BTN_OPEN_SHULKER_BASE);
      }
      if (buttonId >= BTN_SELECT_HOTBAR_BASE && buttonId < BTN_SELECT_HOTBAR_BASE + 9) {
         int slot = buttonId - BTN_SELECT_HOTBAR_BASE;
         this.fakeSelectedHotbar = slot;
         if (this.targetPlayer != null) {
            this.targetPlayer.getInventory().setSelectedSlot(slot);
            this.targetPlayer.getInventory().setChanged();
         } else if (this.onHotbarChangeCallback != null) {
            this.onHotbarChangeCallback.accept(slot);
         }
         this.broadcastChanges();
         return true;
      }
      return false;
   }

   @Override
   public void removed(Player player) {
      if (this.isShulkerOpen()) {
         this.closeShulkerInternal(true);
      }
      super.removed(player);
      if (this.onCloseCallback != null) {
         this.onCloseCallback.run();
      }
   }

   @Override
   public boolean stillValid(Player player) {
      return this.targetPlayer == null || (this.targetPlayer.isAlive() && !this.targetPlayer.isRemoved());
   }

   @Override
   public ItemStack quickMoveStack(Player player, int slotIndex) {
      if (slotIndex < 0 || slotIndex >= this.slots.size() || slotIndex == this.openShulkerSourceSlot) {
         return ItemStack.EMPTY;
      }
      Slot slot = this.slots.get(slotIndex);
      if (!slot.hasItem() || !slot.isActive()) {
         return ItemStack.EMPTY;
      }

      ItemStack stack = slot.getItem();
      ItemStack copy = stack.copy();

      if (slotIndex >= SHULKER_START && slotIndex < SHULKER_END) {
         boolean moved = this.moveItemStackTo(stack, VIEWER_INV_START, VIEWER_INV_END, true);
         if (!moved) {
            moved = this.moveItemStackTo(stack, FAKE_INV_START, FAKE_INV_END, false);
         }
         if (!moved) {
            return ItemStack.EMPTY;
         }
      } else if (slotIndex < FAKE_ENDER_END) {
         boolean moved = false;
         if (this.isShulkerOpen() && stack.getItem().canFitInsideContainerItems() && this.openShulkerSourceSlot >= VIEWER_INV_START) {
            moved = this.moveItemStackTo(stack, SHULKER_START, SHULKER_END, false);
         }
         if (!moved && !this.moveItemStackTo(stack, VIEWER_INV_START, VIEWER_INV_END, true)) {
            return ItemStack.EMPTY;
         }
      } else if (slotIndex < VIEWER_INV_END) {
         boolean moved = false;
         if (this.isShulkerOpen() && stack.getItem().canFitInsideContainerItems()) {
            moved = this.moveItemStackTo(stack, SHULKER_START, SHULKER_END, false);
         }
         if (!moved) {
            int armorIdx = getMatchingArmorSlotIndex(stack);
            if (armorIdx >= 0 && !this.slots.get(armorIdx).hasItem()) {
               moved = this.moveItemStackTo(stack, armorIdx, armorIdx + 1, false);
            }
            if (!moved && isOffhandPreferred(stack) && !this.slots.get(FAKE_OFFHAND_SLOT).hasItem()) {
               moved = this.moveItemStackTo(stack, FAKE_OFFHAND_SLOT, FAKE_OFFHAND_SLOT + 1, false);
            }
            if (!moved) {
               moved = this.moveItemStackTo(stack, FAKE_INV_START, FAKE_INV_END, false);
               if (!moved && this.isFakeEnderChestOpen()) {
                  moved = this.moveItemStackTo(stack, FAKE_ENDER_START, FAKE_ENDER_END, false);
               }
            }
         }
         if (!moved) {
            return ItemStack.EMPTY;
         }
      } else {
         boolean moved = false;
         if (this.isShulkerOpen() && stack.getItem().canFitInsideContainerItems()) {
            moved = this.moveItemStackTo(stack, SHULKER_START, SHULKER_END, false);
         }
         if (!moved && !this.moveItemStackTo(stack, VIEWER_INV_START, VIEWER_INV_END, true)) {
            return ItemStack.EMPTY;
         }
      }

      if (stack.isEmpty()) {
         slot.setByPlayer(ItemStack.EMPTY);
      } else {
         slot.setChanged();
      }

      if (stack.getCount() == copy.getCount()) {
         return ItemStack.EMPTY;
      }
      slot.onTake(player, stack);
      return copy;
   }

   private static int getMatchingArmorSlotIndex(ItemStack stack) {
      Equippable eq = stack.get(DataComponents.EQUIPPABLE);
      if (eq == null) {
         return -1;
      }
      return switch (eq.slot()) {
         case HEAD -> 0;
         case CHEST -> 1;
         case LEGS -> 2;
         case FEET -> 3;
         default -> -1;
      };
   }

   private static boolean isOffhandPreferred(ItemStack stack) {
      return stack.is(Items.SHIELD) || stack.is(Items.TOTEM_OF_UNDYING);
   }

   private static final class FakeInventoryContainerWrapper implements Container {
      private final Container delegate;

      FakeInventoryContainerWrapper(Container delegate) {
         this.delegate = delegate;
      }

      @Override
      public int getContainerSize() {
         return this.delegate.getContainerSize();
      }

      @Override
      public boolean isEmpty() {
         return this.delegate.isEmpty();
      }

      @Override
      public ItemStack getItem(int slot) {
         return this.delegate.getItem(slot);
      }

      @Override
      public ItemStack removeItem(int slot, int amount) {
         return this.delegate.removeItem(slot, amount);
      }

      @Override
      public ItemStack removeItemNoUpdate(int slot) {
         return this.delegate.removeItemNoUpdate(slot);
      }

      @Override
      public void setItem(int slot, ItemStack stack) {
         this.delegate.setItem(slot, stack);
      }

      @Override
      public int getMaxStackSize() {
         return this.delegate.getMaxStackSize();
      }

      @Override
      public void setChanged() {
         this.delegate.setChanged();
      }

      @Override
      public boolean stillValid(Player player) {
         return true;
      }

      @Override
      public void clearContent() {
         this.delegate.clearContent();
      }
   }

   public static class ArmorSlot extends Slot {
      private final EquipmentSlot equipmentSlot;
      private final Identifier emptyIcon;

      public ArmorSlot(Container container, int slot, int x, int y, EquipmentSlot equipmentSlot, Identifier emptyIcon) {
         super(container, slot, x, y, Slot.Section.EQUIPMENT);
         this.equipmentSlot = equipmentSlot;
         this.emptyIcon = emptyIcon;
      }

      @Override
      public int getMaxStackSize() {
         return 1;
      }

      @Override
      public boolean mayPlace(ItemStack stack) {
         Equippable eq = stack.get(DataComponents.EQUIPPABLE);
         return eq != null && eq.slot() == this.equipmentSlot;
      }

      @Override
      public Identifier getNoItemIcon() {
         return this.emptyIcon;
      }
   }

   private final class ShulkerBackingContainer implements Container {
      @Override
      public int getContainerSize() {
         return 27;
      }

      @Override
      public boolean isEmpty() {
         for (ItemStack s : FakeInventoryMenu.this.shulkerItems) {
            if (!s.isEmpty()) {
               return false;
            }
         }
         return true;
      }

      @Override
      public ItemStack getItem(int slot) {
         return slot >= 0 && slot < 27 ? FakeInventoryMenu.this.shulkerItems.get(slot) : ItemStack.EMPTY;
      }

      @Override
      public ItemStack removeItem(int slot, int amount) {
         ItemStack removed = ContainerHelper.removeItem(FakeInventoryMenu.this.shulkerItems, slot, amount);
         if (!removed.isEmpty()) {
            this.setChanged();
         }
         return removed;
      }

      @Override
      public ItemStack removeItemNoUpdate(int slot) {
         ItemStack removed = ContainerHelper.takeItem(FakeInventoryMenu.this.shulkerItems, slot);
         if (!removed.isEmpty()) {
            this.setChanged();
         }
         return removed;
      }

      @Override
      public void setItem(int slot, ItemStack stack) {
         if (slot >= 0 && slot < 27) {
            FakeInventoryMenu.this.shulkerItems.set(slot, stack);
            stack.limitSize(this.getMaxStackSize(stack));
            this.setChanged();
         }
      }

      @Override
      public void setChanged() {
         FakeInventoryMenu.this.flushShulkerToSource();
      }

      @Override
      public boolean stillValid(Player player) {
         return FakeInventoryMenu.this.isShulkerOpen();
      }

      @Override
      public void clearContent() {
         FakeInventoryMenu.this.clearShulkerItems();
         this.setChanged();
      }
   }

   public static class OffhandSlot extends Slot {
      private final java.util.function.IntPredicate lockPredicate;

      public OffhandSlot(Container container, int slot, int x, int y, java.util.function.IntPredicate lockPredicate) {
         super(container, slot, x, y, Slot.Section.EQUIPMENT);
         this.lockPredicate = lockPredicate;
      }

      @Override
      public Identifier getNoItemIcon() {
         return InventoryMenu.EMPTY_ARMOR_SLOT_SHIELD;
      }

      @Override
      public boolean mayPickup(Player player) {
         return !this.lockPredicate.test(this.index) && super.mayPickup(player);
      }

      @Override
      public boolean mayPlace(ItemStack stack) {
         return !this.lockPredicate.test(this.index) && super.mayPlace(stack);
      }
   }

   public static class LockableSlot extends Slot {
      private final java.util.function.IntPredicate lockPredicate;

      public LockableSlot(Container container, int slot, int x, int y, Slot.Section section, java.util.function.IntPredicate lockPredicate) {
         super(container, slot, x, y, section);
         this.lockPredicate = lockPredicate;
      }

      @Override
      public boolean mayPickup(Player player) {
         return !this.lockPredicate.test(this.index) && super.mayPickup(player);
      }

      @Override
      public boolean mayPlace(ItemStack stack) {
         return !this.lockPredicate.test(this.index) && super.mayPlace(stack);
      }
   }

   public static class ToggleableSlot extends Slot {
      private final BooleanSupplier activeSupplier;
      private final java.util.function.IntPredicate lockPredicate;

      public ToggleableSlot(Container container, int slot, int x, int y, BooleanSupplier activeSupplier, java.util.function.IntPredicate lockPredicate) {
         super(container, slot, x, y, Slot.Section.CONTAINER);
         this.activeSupplier = activeSupplier;
         this.lockPredicate = lockPredicate;
      }

      @Override
      public boolean isActive() {
         return this.activeSupplier.getAsBoolean();
      }

      @Override
      public boolean mayPickup(Player player) {
         return !this.lockPredicate.test(this.index) && super.mayPickup(player);
      }

      @Override
      public boolean mayPlace(ItemStack stack) {
         return !this.lockPredicate.test(this.index) && super.mayPlace(stack);
      }
   }

   public static class ShulkerSlot extends Slot {
      private final BooleanSupplier activeSupplier;

      public ShulkerSlot(Container container, int slot, int x, int y, BooleanSupplier activeSupplier) {
         super(container, slot, x, y, Slot.Section.CONTAINER);
         this.activeSupplier = activeSupplier;
      }

      @Override
      public boolean isActive() {
         return this.activeSupplier.getAsBoolean();
      }

      @Override
      public boolean mayPlace(ItemStack stack) {
         return this.isActive() && stack.getItem().canFitInsideContainerItems();
      }
   }
}
