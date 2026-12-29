package com.fakeplayermanager.mixin;

import com.fakeplayermanager.server.FpmServerManager;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.storage.ValueInput;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Tracks whether a fake ServerPlayer actually ran vanilla Player.readAdditionalSaveData()
 * during spawn. Some Carpet additions (e.g. Carpet SDK's forcefullyGenerateOfflineFakePlayer)
 * skip EntityPlayerMPFake.loadPlayerData() on MC 26.4, leaving inventories empty until restored.
 */
@Mixin(Player.class)
public abstract class PlayerDataLoadMixin {
   @Inject(method = "readAdditionalSaveData", at = @At("TAIL"))
   private void fpm$onReadAdditionalSaveData(ValueInput input, CallbackInfo ci) {
      if ((Object)this instanceof ServerPlayer sp) {
         FpmServerManager.markPlayerDataLoaded(sp);
      }
   }
}
