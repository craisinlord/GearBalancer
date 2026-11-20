package com.craisinlord.gearbalancer.fabric;

import com.craisinlord.gearbalancer.client.ClientHooks;
import com.craisinlord.gearbalancer.client.MenuButton;
import com.craisinlord.gearbalancer.sync.Payloads;
import com.craisinlord.gearbalancer.sync.Sync;
import com.mojang.brigadier.arguments.StringArgumentType;
import java.util.List;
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
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.protocol.game.ServerboundChatCommandPacket;

public final class FabricClient implements ClientModInitializer {
    @Override
    @SuppressWarnings("deprecation")
    public void onInitializeClient() {
        ClientHooks.init();
        ScreenEvents.AFTER_INIT.register((game, screen, width, height) -> {
            AbstractWidget button = MenuButton.pause(screen, Screens.getWidgets(screen));
            if (button != null) Screens.getWidgets(screen).add(button);
        });
        FabricPlatform.toServer = ClientPlayNetworking::send;
        KeyMapping.Category.register(ClientHooks.CATEGORY.id());
        KeyMappingHelper.registerKeyMapping(ClientHooks.OPEN);
        ClientTickEvents.END_CLIENT_TICK.register(client -> ClientHooks.tick());
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> ClientHooks.loggedOut());
        ItemTooltipCallback.EVENT.register((stack, context, flag, lines) -> {
            List<Component> out = ClientHooks.tooltip(stack, lines);
            if (out == null) return;
            lines.clear();
            lines.addAll(out);
        });
        CommonLifecycleEvents.TAGS_LOADED.register((registries, client) -> {
            if (client) ClientHooks.tagsReceived();
        });
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, context) -> dispatcher.register(ClientCommands.literal("gearbalancer").executes(command -> ClientHooks.command())
                .then(ClientCommands.argument("args", StringArgumentType.greedyString()).executes(command -> forward(StringArgumentType.getString(command, "args"))))));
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
}
