package com.craisinlord.gearbalancer.client;

import com.craisinlord.gearbalancer.Common;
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
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.ItemStack;

public final class ClientHooks {
    public static final KeyMapping.Category CATEGORY = new KeyMapping.Category(Identifier.fromNamespaceAndPath(Common.ID, "main"));
    public static final KeyMapping OPEN = new KeyMapping("key.gear_balancer.open", InputConstants.UNKNOWN.getValue(), CATEGORY);
    private static volatile boolean tabsDirty;

    private ClientHooks() {
    }

    public static void init() {
        Sync.toClient = SyncClient::receive;
        Removal.changed = () -> {
            tabsDirty = true;
            Hooks.set(Hooks.Kind.CLIENT_TICK, true);
        };
    }

    public static void loggedOut() {
        SyncClient.loggedOut();
        Catalog.get().invalidate();
    }

    public static void tooltip(ItemStack stack, List<Component> lines) {
        List<Component> out = RuleEngine.tooltip(stack, lines, Component::getString, Component::literal);
        if (out == null) return;
        lines.clear();
        lines.addAll(out);
    }

    public static void tagsReceived() {
        Minecraft.getInstance().execute(ClientHooks::reloaded);
    }

    public static void command() {
        Minecraft.getInstance().schedule(ClientHooks::open);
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

    public static void tick() {
        if (Hooks.on(Hooks.Kind.CLIENT_TICK)) work();
        keys();
    }

    public static void work() {
        tabs();
        CheckRunner.tick();
        SyncClient.tick();
        Catalog.get().tick();
        Hooks.sleepIf(Hooks.Kind.CLIENT_TICK, () -> !tabsDirty && CheckRunner.idle() && SyncClient.idle() && Catalog.get().idle());
    }

    public static void keys() {
        Minecraft game = Minecraft.getInstance();
        while (OPEN.consumeClick()) if (game.level != null && game.gui.screen() == null) open();
    }

    public static void screenOpened() {
        Hooks.set(Hooks.Kind.KEYS, !OPEN.isUnbound());
    }

    private static void open() {
        Minecraft game = Minecraft.getInstance();
        if (!SyncClient.canView()) {
            if (game.player != null) game.player.sendSystemMessage(Component.translatable("gear_balancer.view.off"));
            return;
        }
        game.gui.setScreen(new BalanceScreen(null));
    }

    private static void reloaded() {
        SyncClient.retag();
        Catalog.get().invalidate();
        if (Minecraft.getInstance().gui.screen() instanceof BalanceScreen) Catalog.get().ensure();
    }
}
