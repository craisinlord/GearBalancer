package com.craisinlord.gearbalancer.neo;

import com.craisinlord.gearbalancer.client.ClientHooks;
import com.craisinlord.gearbalancer.client.MenuButton;
import com.craisinlord.gearbalancer.rules.Hooks;
import java.util.List;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModLoadingContext;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.TagsUpdatedEvent;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;

final class NeoClient {
    private NeoClient() {
    }

    static void register(IEventBus bus) {
        NeoPlatform.toServer = ClientPacketDistributor::sendToServer;
        ModLoadingContext.get().getActiveContainer().registerExtensionPoint(IConfigScreenFactory.class, (container, parent) -> MenuButton.config(parent));
        NeoForge.EVENT_BUS.addListener((ScreenEvent.Init.Post event) -> {
            ClientHooks.screenOpened();
            AbstractWidget button = MenuButton.pause(event.getScreen(), event.getListenersList());
            if (button != null) event.addListener(button);
        });
        bus.addListener((RegisterKeyMappingsEvent event) -> {
            event.registerCategory(ClientHooks.CATEGORY);
            event.register(ClientHooks.OPEN);
        });
        ClientHooks.init();
        NeoHooks.when(Hooks.Kind.CLIENT_TICK, ClientTickEvent.Post.class, event -> ClientHooks.work());
        NeoHooks.when(Hooks.Kind.KEYS, InputEvent.Key.class, event -> ClientHooks.keys());
        NeoHooks.when(Hooks.Kind.KEYS, InputEvent.MouseButton.Post.class, event -> ClientHooks.keys());
        NeoForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut event) -> ClientHooks.loggedOut());
        NeoHooks.when(Hooks.Kind.TOOLTIPS, EventPriority.LOWEST, ItemTooltipEvent.class, event -> {
            List<Component> out = ClientHooks.tooltip(event.getItemStack(), event.getToolTip());
            if (out == null) return;
            event.getToolTip().clear();
            event.getToolTip().addAll(out);
        });
        NeoForge.EVENT_BUS.addListener((TagsUpdatedEvent.ClientPacketReceived event) -> ClientHooks.tagsReceived());
        NeoForge.EVENT_BUS.addListener((RegisterClientCommandsEvent event) -> event.getDispatcher().register(Commands.literal("gearbalancer").executes(context -> ClientHooks.command())));
    }
}
