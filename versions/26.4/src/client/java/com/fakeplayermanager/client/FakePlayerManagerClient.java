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
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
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
import net.minecraft.client.core.registries.BuiltInClientRegistries;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

public class FakePlayerManagerClient implements ClientModInitializer {
   public static KeyMapping OPEN_MANAGER_KEY;
   public static KeyMapping CREATE_PROFILE_KEY;
   public static KeyMapping OPEN_WORKFLOW_KEY;
   private static final Identifier FPM_ABOVE_JEI_PHASE = Identifier.fromNamespaceAndPath("fakeplayer-manager", "above_jei_overlay");

   public void onInitializeClient() {
      ClientConfig.load();
      ThemeManager.reload();
      SilencedMessageLog.ensureLoaded();
      com.fakeplayermanager.menu.FakeInventoryMenu.clientEnderOnLeftSupplier =
         () -> "left_below_quick".equals(ClientConfig.get().enderDrawerPosition);
      Category category = Category.register(Identifier.fromNamespaceAndPath("fakeplayer-manager", "category"));
      OPEN_MANAGER_KEY = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.fakeplayer-manager.open", Type.KEYBOARD, InputConstants.KEY_F7, category));
      CREATE_PROFILE_KEY = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.fakeplayer-manager.create_profile", Type.KEYBOARD, InputConstants.KEY_F8, category));
      OPEN_WORKFLOW_KEY = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.fakeplayer-manager.open_workflow", Type.KEYBOARD, InputConstants.KEY_F9, category));
      Registry.register(
         BuiltInClientRegistries.MENU_SCREEN,
         Objects.requireNonNull(BuiltInRegistries.MENU.getKey(FakePlayerMenus.FAKE_INVENTORY)),
         (MenuScreens.ScreenConstructor<FakeInventoryMenu, FakeInventoryScreen>)FakeInventoryScreen::new
      );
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
               client.gui.chatListener().handleSystemMessage(Component.literal("§c[假人综合管理中枢] " + FakePlayerManagerMod.versionMismatchMessage), false);
            }
         }));
      ClientPlayConnectionEvents.DISCONNECT.register((Disconnect)(handler, client) -> client.execute(ClientStateCache::resetOnDisconnect));
      ClientReceiveMessageEvents.ALLOW_GAME
         .register((AllowGame)(message, overlay) -> overlay ? true : SilencedMessageLog.shouldAllowIncomingGameMessage(message.getString()));
      ScreenEvents.AFTER_INIT.register((client, screen, scaledWidth, scaledHeight) -> {
         if (screen instanceof ResponsiveFpmScreen fpm) {
            ScreenEvents.afterExtract(screen).register((s, g) -> fpm.renderPostJeiLayer(g));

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
            ScreenEvents.afterExtract(screen).register((s, g) -> inv.renderPostJeiTooltip(g));
         }
      });
      ClientTickEvents.END_CLIENT_TICK.register((EndTick)client -> {
         ClientStateCache.tickVerification();

         while (OPEN_MANAGER_KEY.consumeClick()) {
            if (client.gui.screen() instanceof FakePlayerManagerScreen) {
               client.gui.setScreen(null);
            } else {
               client.gui.setScreen(new FakePlayerManagerScreen());
            }
         }
         while (CREATE_PROFILE_KEY.consumeClick()) {
            if (client.gui.screen() == null) {
               client.gui.setScreen(new EditProfileModalScreen(null, null, true));
            }
         }
         while (OPEN_WORKFLOW_KEY.consumeClick()) {
            if (client.gui.screen() instanceof com.fakeplayermanager.client.gui.WorkflowStudioScreen) {
               client.gui.setScreen(null);
            } else if (client.gui.screen() == null) {
               com.fakeplayermanager.client.gui.WorkflowStudioScreen.openWithGuideCheck(client, null);
            }
         }
      });
   }
}
