package com.craisinlord.gearbalancer.forge;

import com.craisinlord.gearbalancer.client.Catalog;
import com.craisinlord.gearbalancer.client.MenuButton;
import com.craisinlord.gearbalancer.client.SyncClient;
import com.craisinlord.gearbalancer.client.check.CheckRunner;
import com.craisinlord.gearbalancer.client.ui.BalanceScreen;
import com.craisinlord.gearbalancer.port.Access;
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
import net.minecraftforge.client.ConfigScreenHandler;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TagsUpdatedEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.ItemTooltipEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.ModLoadingContext;

final class ForgeClient {
    private static final KeyMapping OPEN = new KeyMapping("key.gear_balancer.open", InputConstants.UNKNOWN.getValue(), "key.categories.gear_balancer");
    private static volatile boolean tabsDirty;

    private ForgeClient() {
    }

    static void register(IEventBus bus) {
        IEventBus game = MinecraftForge.EVENT_BUS;
        ModLoadingContext.get().registerExtensionPoint(ConfigScreenHandler.ConfigScreenFactory.class,
                () -> new ConfigScreenHandler.ConfigScreenFactory((minecraft, parent) -> MenuButton.config(parent)));
        game.addListener((ScreenEvent.Init.Post event) -> {
            Hooks.set(Hooks.Kind.KEYS, !OPEN.isUnbound());
            AbstractWidget button = MenuButton.pause(event.getScreen(), event.getListenersList());
            if (button != null) event.addListener(button);
        });
        bus.addListener((RegisterKeyMappingsEvent event) -> event.register(OPEN));
        ForgeListeners.when(Hooks.Kind.CLIENT_TICK, TickEvent.ClientTickEvent.class, event -> {
            if (event.phase == TickEvent.Phase.END) work();
        });
        Sync.toClient = SyncClient::receive;
        Removal.changed = () -> {
            tabsDirty = true;
            Hooks.set(Hooks.Kind.CLIENT_TICK, true);
        };
        ForgeListeners.when(Hooks.Kind.KEYS, InputEvent.Key.class, event -> keys());
        ForgeListeners.when(Hooks.Kind.KEYS, InputEvent.MouseButton.Post.class, event -> keys());
        game.addListener((ClientPlayerNetworkEvent.LoggingOut event) -> {
            SyncClient.loggedOut();
            Catalog.get().invalidate();
        });
        ForgeListeners.when(Hooks.Kind.TOOLTIPS, EventPriority.LOWEST, ItemTooltipEvent.class, event -> {
            List<Component> out = RuleEngine.tooltip(event.getItemStack(), event.getToolTip(), Component::getString, Component::literal);
            if (out == null) return;
            event.getToolTip().clear();
            event.getToolTip().addAll(out);
        });
        game.addListener((TagsUpdatedEvent event) -> {
            if (event.getUpdateCause() == TagsUpdatedEvent.UpdateCause.CLIENT_PACKET_RECEIVED) Minecraft.getInstance().execute(ForgeClient::reloaded);
        });
        game.addListener((RegisterClientCommandsEvent event) -> event.getDispatcher().register(Commands.literal("gearbalancer").executes(context -> {
            Minecraft.getInstance().tell(ForgeClient::open);
            return 1;
        })));
    }

    private static void tabs() {
        Minecraft game = Minecraft.getInstance();
        if (!tabsDirty || game.player == null || game.level == null || game.getConnection() == null) return;
        tabsDirty = false;
        Access.clearTabParameters();
        boolean operator = game.player.canUseGameMasterBlocks() && game.options.operatorItemsTab().get();
        CreativeModeTabs.tryRebuildTabContents(game.getConnection().enabledFeatures(), operator, game.level.registryAccess());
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
