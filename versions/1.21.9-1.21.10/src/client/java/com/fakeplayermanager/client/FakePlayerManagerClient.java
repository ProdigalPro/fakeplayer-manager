package com.fakeplayermanager.client;

import com.fakeplayermanager.FakePlayerManagerMod;
import com.fakeplayermanager.client.config.ClientConfig;
import com.fakeplayermanager.client.config.SilencedMessageLog;
import com.fakeplayermanager.client.config.ThemeManager;
import com.fakeplayermanager.client.gui.EditProfileModalScreen;
import com.fakeplayermanager.client.gui.FakeInventoryScreen;
import com.fakeplayermanager.client.gui.FakePlayerManagerScreen;
import com.fakeplayermanager.client.gui.ResponsiveFpmScreen;
import com.fakeplayermanager.client.state.ClientStateCache;
import com.fakeplayermanager.menu.FakeInventoryMenu;
import com.fakeplayermanager.menu.FakePlayerMenus;
import com.fakeplayermanager.network.FpmPayloads;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.InputConstants.Type;
import java.util.Objects;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents.EndTick;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents.AllowGame;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents.Disconnect;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents.Join;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.fabricmc.fabric.api.event.Event;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.KeyMapping.Category;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

public class FakePlayerManagerClient implements ClientModInitializer {
   public static KeyMapping OPEN_MANAGER_KEY;
   public static KeyMapping CREATE_PROFILE_KEY;
   public static KeyMapping OPEN_WORKFLOW_KEY;
   private static final ResourceLocation FPM_ABOVE_JEI_PHASE = ResourceLocation.fromNamespaceAndPath("fakeplayer-manager", "above_jei_overlay");

   public void onInitializeClient() {
      ClientConfig.load();
      ThemeManager.reload();
      SilencedMessageLog.ensureLoaded();
      com.fakeplayermanager.menu.FakeInventoryMenu.clientEnderOnLeftSupplier =
         () -> "left_below_quick".equals(ClientConfig.get().enderDrawerPosition);
      Category category = Category.register(ResourceLocation.fromNamespaceAndPath("fakeplayer-manager", "category"));
      OPEN_MANAGER_KEY = KeyBindingHelper.registerKeyBinding(new KeyMapping("key.fakeplayer-manager.open", Type.KEYSYM, InputConstants.KEY_F7, category));
      CREATE_PROFILE_KEY = KeyBindingHelper.registerKeyBinding(new KeyMapping("key.fakeplayer-manager.create_profile", Type.KEYSYM, InputConstants.KEY_F8, category));
      OPEN_WORKFLOW_KEY = KeyBindingHelper.registerKeyBinding(new KeyMapping("key.fakeplayer-manager.open_workflow", Type.KEYSYM, InputConstants.KEY_F9, category));
      MenuScreens.register(FakePlayerMenus.FAKE_INVENTORY, FakeInventoryScreen::new);
      ClientPlayNetworking.registerGlobalReceiver(
         FpmPayloads.SyncS2CPayload.TYPE, (payload, ctx) -> ctx.client().execute(() -> ClientStateCache.onFullSync(payload.snapshotJson()))
      );
      ClientPlayNetworking.registerGlobalReceiver(
         FpmPayloads.DeltaOnlineS2CPayload.TYPE,
         (payload, ctx) -> ctx.client().execute(() -> ClientStateCache.onDeltaOnline(payload.onlineJson(), payload.revision()))
      );
      ClientPlayNetworking.registerGlobalReceiver(
         FpmPayloads.WorkflowStatusS2CPayload.TYPE,
         (payload, ctx) -> ctx.client().execute(() -> ClientStateCache.onWorkflowStatuses(payload.statusesJson()))
      );
      ClientPlayNetworking.registerGlobalReceiver(
         FpmPayloads.RedstoneProbeS2CPayload.TYPE,
         (payload, ctx) -> ctx.client().execute(() -> ClientStateCache.onRedstoneProbes(payload.probesJson()))
      );
      ClientPlayNetworking.registerGlobalReceiver(
         FpmPayloads.ActionFeedbackS2CPayload.TYPE,
         (payload, ctx) -> ctx.client().execute(() -> ClientStateCache.onFeedback(payload.category(), payload.success(), payload.message()))
      );
      ClientPlayNetworking.registerGlobalReceiver(
         FpmPayloads.VerifyInventoryResultS2CPayload.TYPE, (payload, ctx) -> ctx.client().execute(() -> ClientStateCache.onVerifyInventoryResult(payload))
      );
      ClientPlayConnectionEvents.JOIN.register((Join)(handler, sender, client) -> client.execute(() -> {
            ClientStateCache.sendHello();
            if (FakePlayerManagerMod.versionMismatchMessage != null && client.player != null) {
               client.getChatListener().handleSystemMessage(Component.literal("§c[假人综合管理中枢] " + FakePlayerManagerMod.versionMismatchMessage), false);
            }
         }));
      ClientPlayConnectionEvents.DISCONNECT.register((Disconnect)(handler, client) -> client.execute(ClientStateCache::resetOnDisconnect));
      ClientReceiveMessageEvents.ALLOW_GAME
         .register((AllowGame)(message, overlay) -> overlay ? true : SilencedMessageLog.shouldAllowIncomingGameMessage(message.getString()));
      ScreenEvents.AFTER_INIT.register((client, screen, scaledWidth, scaledHeight) -> {
         if (screen instanceof ResponsiveFpmScreen fpm) {
            ScreenEvents.afterRender(screen).register((s, g, mx, my, delta) -> fpm.renderPostJeiLayer(g, mx, my, delta));

            Event<ScreenMouseEvents.AllowMouseClick> clickEv = ScreenMouseEvents.allowMouseClick(screen);
            clickEv.addPhaseOrdering(FPM_ABOVE_JEI_PHASE, Event.DEFAULT_PHASE);
            clickEv.register(FPM_ABOVE_JEI_PHASE, (s, event) -> fpm.allowPreJeiMouseClick(event));

            Event<ScreenMouseEvents.AllowMouseRelease> releaseEv = ScreenMouseEvents.allowMouseRelease(screen);
            releaseEv.addPhaseOrdering(FPM_ABOVE_JEI_PHASE, Event.DEFAULT_PHASE);
            releaseEv.register(FPM_ABOVE_JEI_PHASE, (s, event) -> fpm.allowPreJeiMouseRelease(event));

            Event<ScreenMouseEvents.AllowMouseDrag> dragEv = ScreenMouseEvents.allowMouseDrag(screen);
            dragEv.addPhaseOrdering(FPM_ABOVE_JEI_PHASE, Event.DEFAULT_PHASE);
            dragEv.register(FPM_ABOVE_JEI_PHASE, (s, event, dx, dy) -> fpm.allowPreJeiMouseDrag(event, dx, dy));

            Event<ScreenMouseEvents.AllowMouseScroll> scrollEv = ScreenMouseEvents.allowMouseScroll(screen);
            scrollEv.addPhaseOrdering(FPM_ABOVE_JEI_PHASE, Event.DEFAULT_PHASE);
            scrollEv.register(FPM_ABOVE_JEI_PHASE, (s, mx, my, sx, sy) -> fpm.allowPreJeiMouseScroll(mx, my, sx, sy));
         } else if (screen instanceof FakeInventoryScreen inv) {
            ScreenEvents.afterRender(screen).register((s, g, mx, my, delta) -> inv.renderPostJeiTooltip(g, mx, my, delta));
         }
      });
      ClientTickEvents.END_CLIENT_TICK.register((EndTick)client -> {
         ClientStateCache.tickVerification();

         while (OPEN_MANAGER_KEY.consumeClick()) {
            if (client.screen instanceof FakePlayerManagerScreen) {
               client.setScreen(null);
            } else {
               client.setScreen(new FakePlayerManagerScreen());
            }
         }
         while (CREATE_PROFILE_KEY.consumeClick()) {
            if (client.screen == null) {
               client.setScreen(new EditProfileModalScreen(null, null, true));
            }
         }
         while (OPEN_WORKFLOW_KEY.consumeClick()) {
            if (client.screen instanceof com.fakeplayermanager.client.gui.WorkflowStudioScreen) {
               client.setScreen(null);
            } else if (client.screen == null) {
               com.fakeplayermanager.client.gui.WorkflowStudioScreen.openWithGuideCheck(client, null);
            }
         }
      });
   }
}
