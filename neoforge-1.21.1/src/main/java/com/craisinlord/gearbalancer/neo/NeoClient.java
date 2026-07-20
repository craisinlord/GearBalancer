package com.craisinlord.gearbalancer.neo;

import com.craisinlord.gearbalancer.client.Catalog;
import com.craisinlord.gearbalancer.client.MenuButton;
import com.craisinlord.gearbalancer.client.SyncClient;
import com.craisinlord.gearbalancer.client.check.CheckRunner;
import com.craisinlord.gearbalancer.client.ui.BalanceScreen;
import com.craisinlord.gearbalancer.rules.Hooks;
import com.craisinlord.gearbalancer.rules.Removal;
import com.craisinlord.gearbalancer.rules.RuleEngine;
import com.craisinlord.gearbalancer.sync.Sync;
import com.mojang.blaze3d.platform.InputConstants;
import java.util.List;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTabs;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModLoadingContext;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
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
    private static final KeyMapping OPEN = new KeyMapping("key.gear_balancer.open", InputConstants.UNKNOWN.getValue(), "key.categories.gear_balancer");
    private static volatile boolean tabsDirty;

    private NeoClient() {
    }

    static void register(IEventBus bus) {
        ModLoadingContext.get().getActiveContainer().registerExtensionPoint(IConfigScreenFactory.class, (container, parent) -> MenuButton.config(parent));
        NeoForge.EVENT_BUS.addListener((ScreenEvent.Init.Post event) -> {
            Hooks.set(Hooks.Kind.KEYS, !OPEN.isUnbound());
            AbstractWidget button = MenuButton.pause(event.getScreen(), event.getListenersList());
            if (button != null) event.addListener(button);
        });
        bus.addListener((RegisterKeyMappingsEvent event) -> event.register(OPEN));
        NeoHooks.when(Hooks.Kind.CLIENT_TICK, ClientTickEvent.Post.class, event -> work());
        Sync.toClient = SyncClient::receive;
        Removal.changed = () -> {
            tabsDirty = true;
            Hooks.set(Hooks.Kind.CLIENT_TICK, true);
        };
        NeoHooks.when(Hooks.Kind.KEYS, InputEvent.Key.class, event -> keys());
        NeoHooks.when(Hooks.Kind.KEYS, InputEvent.MouseButton.Post.class, event -> keys());
        NeoForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut event) -> {
            SyncClient.loggedOut();
            Catalog.get().invalidate();
        });
        NeoHooks.when(Hooks.Kind.TOOLTIPS, EventPriority.LOWEST, ItemTooltipEvent.class, event -> {
            List<Component> out = RuleEngine.tooltip(event.getItemStack(), event.getToolTip(), Component::getString, Component::literal);
            if (out == null) return;
            event.getToolTip().clear();
            event.getToolTip().addAll(out);
        });
        NeoForge.EVENT_BUS.addListener((TagsUpdatedEvent event) -> {
            if (event.getUpdateCause() == TagsUpdatedEvent.UpdateCause.CLIENT_PACKET_RECEIVED) Minecraft.getInstance().execute(NeoClient::reloaded);
        });
        NeoForge.EVENT_BUS.addListener((RegisterClientCommandsEvent event) -> event.getDispatcher().register(Commands.literal("gearbalancer").executes(context -> {
            Minecraft.getInstance().tell(NeoClient::open);
            return 1;
        })));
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
