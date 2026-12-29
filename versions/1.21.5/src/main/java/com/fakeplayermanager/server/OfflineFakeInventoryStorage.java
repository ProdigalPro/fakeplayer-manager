package com.fakeplayermanager.server;

import com.fakeplayermanager.FakePlayerManagerMod;
import com.fakeplayermanager.model.FakePlayerProfile;
import com.mojang.authlib.GameProfile;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.Util;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.RegistryOps;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.EntityEquipment;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.PlayerEnderChestContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.LevelResource;

public final class OfflineFakeInventoryStorage {
   private static final String TAG_EQUIPMENT = "equipment";

   private OfflineFakeInventoryStorage() {
   }

   public static UUID resolveTargetUuid(MinecraftServer server, FakePlayerProfile profile) {
      if (profile.uuid != null && !profile.uuid.isBlank()) {
         try {
            return UUID.fromString(profile.uuid.trim());
         } catch (Exception ignored) {
         }
      }
      if (server != null && profile.id != null && !profile.id.isBlank()) {
         try {
            var cache = server.getProfileCache();
            Optional<GameProfile> cached = cache != null ? cache.get(profile.id) : Optional.empty();
            if (cached.isPresent()) {
               return cached.get().getId();
            }
         } catch (Exception ignored) {
         }
      }
      return FakePlayerProfile.offlineUuidForName(profile.id != null ? profile.id : "Fake");
   }

   public static boolean hasSavedDataFile(MinecraftServer server, UUID uuid) {
      if (server == null || uuid == null) {
         return false;
      }
      Path playerDir = server.getWorldPath(LevelResource.PLAYER_DATA_DIR);
      return Files.isRegularFile(playerDir.resolve(uuid + ".dat"))
         || Files.isRegularFile(playerDir.resolve(uuid + ".dat_old"));
   }

   public static boolean restoreInventoryIfPresent(MinecraftServer server, ServerPlayer onlineFake) {
      if (server == null || onlineFake == null || onlineFake.isRemoved()) {
         return false;
      }
      UUID uuid = onlineFake.getUUID();
      if (!hasSavedDataFile(server, uuid)) {
         return false;
      }
      OfflineSession session = load(server, uuid, onlineFake.getGameProfile().getName());
      if (session.isEmptyContent() && session.getSelectedHotbar() == 0) {
         return false;
      }
      session.applyToLivePlayer(onlineFake);
      return true;
   }

   public static OfflineSession load(MinecraftServer server, UUID uuid, String playerName) {
      Path playerDir = server.getWorldPath(LevelResource.PLAYER_DATA_DIR);
      Path datPath = playerDir.resolve(uuid.toString() + ".dat");
      Path oldPath = playerDir.resolve(uuid.toString() + ".dat_old");

      CompoundTag root = null;
      Path sourcePath = Files.isRegularFile(datPath) ? datPath : (Files.isRegularFile(oldPath) ? oldPath : null);
      if (sourcePath != null) {
         try {
            CompoundTag raw = NbtIo.readCompressed(sourcePath, NbtAccounter.unlimitedHeap());
            int dataVer = NbtUtils.getDataVersion(raw, -1);
            root = DataFixTypes.PLAYER.updateToCurrentVersion(server.getFixerUpper(), raw, dataVer);
         } catch (Exception e) {
            FakePlayerManagerMod.LOGGER.warn("Failed to read offline playerdata for {} ({}): {}", playerName, uuid, e.getMessage());
         }
      }
      if (root == null) {
         root = new CompoundTag();
      }

      final boolean[] dirtyFlag = new boolean[]{false};
      SimpleContainer invContainer = new SimpleContainer(41) {
         @Override
         public void setChanged() {
            super.setChanged();
            dirtyFlag[0] = true;
         }

         @Override
         public ItemStack removeItemNoUpdate(int slot) {
            ItemStack removed = super.removeItemNoUpdate(slot);
            if (!removed.isEmpty()) {
               dirtyFlag[0] = true;
            }
            return removed;
         }
      };
      PlayerEnderChestContainer enderContainer = new PlayerEnderChestContainer() {
         @Override
         public void setChanged() {
            super.setChanged();
            dirtyFlag[0] = true;
         }
      };
      EntityEquipment baseEquipment = new EntityEquipment();
      int selectedSlot = 0;

      try {
         RegistryOps<Tag> ops = server.registryAccess().createSerializationContext(NbtOps.INSTANCE);
         selectedSlot = Math.max(0, Math.min(8, root.getIntOr("SelectedItemSlot", 0)));

         ListTag invList = root.getListOrEmpty("Inventory");
         for (int i = 0; i < invList.size(); i++) {
            Optional<CompoundTag> optTag = invList.getCompound(i);
            if (optTag.isEmpty()) {
               continue;
            }
            CompoundTag entry = optTag.get();
            int slot = entry.getByteOr("Slot", (byte)-1) & 0xFF;
            if (slot >= 0 && slot < 36) {
               ItemStack.CODEC.parse(ops, entry).result().ifPresent(stack -> invContainer.setItem(slot, stack.copy()));
            }
         }

         Optional<EntityEquipment> loadedEq = root.read(TAG_EQUIPMENT, EntityEquipment.CODEC, ops);
         if (loadedEq.isPresent()) {
            baseEquipment.setAll(loadedEq.get());
            invContainer.setItem(EquipmentSlot.FEET.getIndex(36), baseEquipment.get(EquipmentSlot.FEET).copy());
            invContainer.setItem(EquipmentSlot.LEGS.getIndex(36), baseEquipment.get(EquipmentSlot.LEGS).copy());
            invContainer.setItem(EquipmentSlot.CHEST.getIndex(36), baseEquipment.get(EquipmentSlot.CHEST).copy());
            invContainer.setItem(EquipmentSlot.HEAD.getIndex(36), baseEquipment.get(EquipmentSlot.HEAD).copy());
            invContainer.setItem(Inventory.SLOT_OFFHAND, baseEquipment.get(EquipmentSlot.OFFHAND).copy());
         }

         enderContainer.fromTag(root.getListOrEmpty("EnderItems"), server.registryAccess());
      } catch (Exception e) {
         FakePlayerManagerMod.LOGGER.warn("Failed to decode offline inventory for {} ({}): {}", playerName, uuid, e.getMessage());
      }

      dirtyFlag[0] = false;
      return new OfflineSession(server, uuid, playerName, root, baseEquipment, invContainer, enderContainer, selectedSlot, dirtyFlag);
   }

   public static final class OfflineSession {
      private final MinecraftServer server;
      private final UUID uuid;
      private final String playerName;
      private final CompoundTag preservedRoot;
      private final EntityEquipment preservedEquipment;
      public final SimpleContainer inventoryContainer;
      public final PlayerEnderChestContainer enderChestContainer;
      private int selectedHotbar;
      private final boolean[] dirtyFlag;

      OfflineSession(
         MinecraftServer server,
         UUID uuid,
         String playerName,
         CompoundTag preservedRoot,
         EntityEquipment preservedEquipment,
         SimpleContainer inventoryContainer,
         PlayerEnderChestContainer enderChestContainer,
         int selectedHotbar,
         boolean[] dirtyFlag
      ) {
         this.server = server;
         this.uuid = uuid;
         this.playerName = playerName;
         this.preservedRoot = preservedRoot;
         this.preservedEquipment = preservedEquipment;
         this.inventoryContainer = inventoryContainer;
         this.enderChestContainer = enderChestContainer;
         this.selectedHotbar = selectedHotbar;
         this.dirtyFlag = dirtyFlag;
      }

      public int getSelectedHotbar() {
         return this.selectedHotbar;
      }

      public void setSelectedHotbar(int slot) {
         this.selectedHotbar = Math.max(0, Math.min(8, slot));
         this.dirtyFlag[0] = true;
      }

      public void save() {
         if (!this.dirtyFlag[0]) {
            return;
         }
         this.dirtyFlag[0] = false;

         ServerPlayer online = this.server.getPlayerList().getPlayer(this.uuid);
         if (online == null && this.playerName != null && !this.playerName.isBlank()) {
            online = this.server.getPlayerList().getPlayerByName(this.playerName);
         }
         if (online != null && !online.isRemoved()) {
            applyToLivePlayer(online);
            return;
         }

         try {
            RegistryOps<Tag> ops = this.server.registryAccess().createSerializationContext(NbtOps.INSTANCE);
            CompoundTag merged = this.preservedRoot.copy();
            NbtUtils.addCurrentDataVersion(merged);
            merged.remove("Inventory");
            merged.remove(TAG_EQUIPMENT);
            merged.remove("EnderItems");

            ListTag invList = new ListTag();
            for (int i = 0; i < 36; i++) {
               ItemStack stack = this.inventoryContainer.getItem(i);
               if (!stack.isEmpty()) {
                  Optional<Tag> encoded = ItemStack.CODEC.encodeStart(ops, stack.copy()).result();
                  if (encoded.isPresent() && encoded.get() instanceof CompoundTag ct) {
                     ct.putByte("Slot", (byte)i);
                     invList.add(ct);
                  }
               }
            }
            merged.put("Inventory", invList);

            EntityEquipment updatedEq = new EntityEquipment();
            updatedEq.setAll(this.preservedEquipment);
            updatedEq.set(EquipmentSlot.FEET, this.inventoryContainer.getItem(EquipmentSlot.FEET.getIndex(36)).copy());
            updatedEq.set(EquipmentSlot.LEGS, this.inventoryContainer.getItem(EquipmentSlot.LEGS.getIndex(36)).copy());
            updatedEq.set(EquipmentSlot.CHEST, this.inventoryContainer.getItem(EquipmentSlot.CHEST.getIndex(36)).copy());
            updatedEq.set(EquipmentSlot.HEAD, this.inventoryContainer.getItem(EquipmentSlot.HEAD.getIndex(36)).copy());
            updatedEq.set(EquipmentSlot.OFFHAND, this.inventoryContainer.getItem(Inventory.SLOT_OFFHAND).copy());
            if (!updatedEq.isEmpty()) {
               merged.store(TAG_EQUIPMENT, EntityEquipment.CODEC, ops, updatedEq);
            }

            merged.put("EnderItems", this.enderChestContainer.createTag(this.server.registryAccess()));
            merged.putInt("SelectedItemSlot", this.selectedHotbar);

            Path playerDir = this.server.getWorldPath(LevelResource.PLAYER_DATA_DIR);
            Files.createDirectories(playerDir);
            Path tmpPath = Files.createTempFile(playerDir, this.uuid + "-", ".dat");
            NbtIo.writeCompressed(merged, tmpPath);
            Path datPath = playerDir.resolve(this.uuid + ".dat");
            Path oldPath = playerDir.resolve(this.uuid + ".dat_old");
            Util.safeReplaceFile(datPath, tmpPath, oldPath);
         } catch (Exception e) {
            FakePlayerManagerMod.LOGGER.error("Failed to save offline playerdata for {} ({}): {}", this.playerName, this.uuid, e.getMessage());
         }
      }

      public boolean isEmptyContent() {
         if (!this.inventoryContainer.isEmpty()) {
            return false;
         }
         return this.enderChestContainer.isEmpty();
      }

      private void applyToLivePlayer(ServerPlayer online) {
         Inventory liveInv = online.getInventory();
         for (int i = 0; i < 36; i++) {
            liveInv.setItem(i, this.inventoryContainer.getItem(i).copy());
         }
         liveInv.setItem(EquipmentSlot.FEET.getIndex(36), this.inventoryContainer.getItem(EquipmentSlot.FEET.getIndex(36)).copy());
         liveInv.setItem(EquipmentSlot.LEGS.getIndex(36), this.inventoryContainer.getItem(EquipmentSlot.LEGS.getIndex(36)).copy());
         liveInv.setItem(EquipmentSlot.CHEST.getIndex(36), this.inventoryContainer.getItem(EquipmentSlot.CHEST.getIndex(36)).copy());
         liveInv.setItem(EquipmentSlot.HEAD.getIndex(36), this.inventoryContainer.getItem(EquipmentSlot.HEAD.getIndex(36)).copy());
         liveInv.setItem(Inventory.SLOT_OFFHAND, this.inventoryContainer.getItem(Inventory.SLOT_OFFHAND).copy());
         liveInv.setSelectedSlot(this.selectedHotbar);
         liveInv.setChanged();

         Container liveEnder = online.getEnderChestInventory();
         for (int i = 0; i < Math.min(liveEnder.getContainerSize(), this.enderChestContainer.getContainerSize()); i++) {
            liveEnder.setItem(i, this.enderChestContainer.getItem(i).copy());
         }
         liveEnder.setChanged();
         online.inventoryMenu.broadcastFullState();
      }
   }
}
