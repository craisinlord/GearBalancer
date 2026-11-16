package com.craisinlord.gearbalancer.fabric;

import com.craisinlord.gearbalancer.client.Catalog;
import com.craisinlord.gearbalancer.client.MenuButton;
import com.craisinlord.gearbalancer.client.SyncClient;
import com.craisinlord.gearbalancer.client.check.CheckRunner;
import com.craisinlord.gearbalancer.client.ui.BalanceScreen;
import com.craisinlord.gearbalancer.rules.Hooks;
import com.craisinlord.gearbalancer.rules.Removal;
import com.craisinlord.gearbalancer.rules.RuleEngine;
import com.craisinlord.gearbalancer.sync.Payloads;
import com.craisinlord.gearbalancer.sync.Sync;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.brigadier.arguments.StringArgumentType;
import java.util.List;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.fabricmc.fabric.api.event.lifecycle.v1.CommonLifecycleEvents;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.protocol.game.ServerboundChatCommandPacket;
import net.minecraft.world.item.CreativeModeTabs;

public final class FabricClient implements ClientModInitializer {
    private static final KeyMapping OPEN = new KeyMapping("key.gear_balancer.open", InputConstants.UNKNOWN.getValue(), "key.categories.gear_balancer");
    private static volatile boolean tabsDirty;

    @Override
    public void onInitializeClient() {
        Sync.toClient = SyncClient::receive;
        Removal.changed = () -> {
            tabsDirty = true;
            Hooks.set(Hooks.Kind.CLIENT_TICK, true);
        };
        FabricPlatform.toServer = ClientPlayNetworking::send;
        ScreenEvents.AFTER_INIT.register((game, screen, width, height) -> {
            AbstractWidget button = MenuButton.pause(screen, Screens.getButtons(screen));
            if (button != null) Screens.getButtons(screen).add(button);
        });
        KeyBindingHelper.registerKeyBinding(OPEN);
        ClientTickEvents.END_CLIENT_TICK.register(client -> tick());
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            SyncClient.loggedOut();
            Catalog.get().invalidate();
        });
        ItemTooltipCallback.EVENT.register((stack, context, flag, lines) -> {
            List<Component> out = RuleEngine.tooltip(stack, lines, Component::getString, Component::literal);
            if (out == null) return;
            lines.clear();
            lines.addAll(out);
        });
        CommonLifecycleEvents.TAGS_LOADED.register((registries, client) -> {
            if (client) Minecraft.getInstance().execute(FabricClient::reloaded);
        });
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, context) -> dispatcher.register(ClientCommandManager.literal("gearbalancer").executes(command -> {
            Minecraft.getInstance().tell(FabricClient::open);
            return 1;
        }).then(ClientCommandManager.argument("args", StringArgumentType.greedyString()).executes(command -> forward(StringArgumentType.getString(command, "args"))))));
        receive(Payloads.Hello.TYPE);
        receive(Payloads.Chunk.TYPE);
        receive(Payloads.Originals.TYPE);
        receive(Payloads.Result.TYPE);
    }

    private static int forward(String args) {
        ClientPacketListener connection = Minecraft.getInstance().getConnection();
        if (connection != null) connection.send(new ServerboundChatCommandPacket("gearbalancer " + args));
        return 1;
    }

    private static <T extends CustomPacketPayload> void receive(CustomPacketPayload.Type<T> type) {
        ClientPlayNetworking.registerGlobalReceiver(type, (payload, context) -> context.client().execute(() -> Sync.toClient.accept(payload)));
    }

    private static void tabs() {
        Minecraft game = Minecraft.getInstance();
        if (!tabsDirty || game.player == null || game.level == null || game.getConnection() == null) return;
        tabsDirty = false;
        CreativeModeTabs.CACHED_PARAMETERS = null;
        boolean operator = game.player.canUseGameMasterBlocks() && game.options.operatorItemsTab().get();
        CreativeModeTabs.tryRebuildTabContents(game.getConnection().enabledFeatures(), operator, game.level.registryAccess());
        game.getConnection().updateSearchTrees();
    }

    private static void tick() {
        if (Hooks.on(Hooks.Kind.CLIENT_TICK)) work();
        keys();
    }

    private static void work() {
        tabs();
        CheckRunner.tick();
        SyncClient.tick();
        Catalog.get().tick();
        Hooks.sleepIf(Hooks.Kind.CLIENT_TICK, () -> !tabsDirty && CheckRunner.idle() && SyncClient.idle() && Catalog.get().idle());
    }

    private static void keys() {
        Minecraft game = Minecraft.getInstance();
        while (OPEN.consumeClick()) if (game.level != null && game.screen == null) open();
    }

    private static void open() {
        Minecraft game = Minecraft.getInstance();
        if (!SyncClient.canView()) {
            if (game.player != null) game.player.displayClientMessage(Component.translatable("gear_balancer.view.off"), false);
            return;
        }
        game.setScreen(new BalanceScreen(null));
    }

    private static void reloaded() {
        SyncClient.retag();
        Catalog.get().invalidate();
        if (Minecraft.getInstance().screen instanceof BalanceScreen) Catalog.get().ensure();
    }
}
