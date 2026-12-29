package com.fakeplayermanager.mixin;

import com.fakeplayermanager.server.FpmServerManager;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Player.class)
public abstract class PlayerDataLoadMixin {
   @Inject(method = "readAdditionalSaveData", at = @At("TAIL"))
   private void fpm$onReadAdditionalSaveData(CompoundTag tag, CallbackInfo ci) {
      if ((Object)this instanceof ServerPlayer sp) {
         FpmServerManager.markPlayerDataLoaded(sp);
      }
   }
}
