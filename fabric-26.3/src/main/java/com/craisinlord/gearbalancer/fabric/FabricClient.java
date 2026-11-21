package com.craisinlord.gearbalancer.fabric;

import com.craisinlord.gearbalancer.client.ClientHooks;
import com.craisinlord.gearbalancer.client.MenuButton;
import com.craisinlord.gearbalancer.sync.Payloads;
import com.craisinlord.gearbalancer.sync.Sync;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.fabricmc.fabric.api.event.lifecycle.v1.CommonLifecycleEvents;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ServerboundChatCommandPacket;

public final class FabricClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        FabricPlatform.toServer = ClientPlayNetworking::send;
        ClientHooks.init();
        ScreenEvents.AFTER_INIT.register((game, screen, width, height) -> {
            AbstractWidget button = MenuButton.pause(screen, Screens.getWidgets(screen));
            if (button != null) Screens.getWidgets(screen).add(button);
        });
        KeyMapping.Category.register(ClientHooks.CATEGORY.id());
        KeyMappingHelper.registerKeyMapping(ClientHooks.OPEN);
        ClientTickEvents.END_CLIENT_TICK.register(game -> ClientHooks.tick());
        ClientPlayConnectionEvents.DISCONNECT.register((handler, game) -> ClientHooks.loggedOut());
        ItemTooltipCallback.EVENT.register((stack, context, flag, lines) -> ClientHooks.tooltip(stack, lines));
        CommonLifecycleEvents.TAGS_LOADED.register((registries, client) -> {
            if (client) ClientHooks.tagsReceived();
        });
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, context) -> dispatcher.register(ClientCommands.literal("gearbalancer").executes(command -> {
            ClientHooks.command();
            return 1;
        }).then(ClientCommands.argument("args", StringArgumentType.greedyString()).executes(command -> forward(StringArgumentType.getString(command, "args"))))));
        ClientPlayNetworking.registerGlobalReceiver(Payloads.Hello.TYPE, (payload, context) -> Sync.toClient.accept(payload));
        ClientPlayNetworking.registerGlobalReceiver(Payloads.Chunk.TYPE, (payload, context) -> Sync.toClient.accept(payload));
        ClientPlayNetworking.registerGlobalReceiver(Payloads.Originals.TYPE, (payload, context) -> Sync.toClient.accept(payload));
        ClientPlayNetworking.registerGlobalReceiver(Payloads.Result.TYPE, (payload, context) -> Sync.toClient.accept(payload));
    }

    private static int forward(String args) {
        ClientPacketListener connection = Minecraft.getInstance().getConnection();
        if (connection != null) connection.send(new ServerboundChatCommandPacket("gearbalancer " + args));
        return 1;
    }
}
