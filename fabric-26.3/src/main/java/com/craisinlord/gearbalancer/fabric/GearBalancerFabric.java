package com.craisinlord.gearbalancer.fabric;

import com.craisinlord.gearbalancer.Platform;
import com.craisinlord.gearbalancer.ServerHooks;
import com.craisinlord.gearbalancer.rules.Hooks;
import com.craisinlord.gearbalancer.rules.Removal;
import com.craisinlord.gearbalancer.rules.RuleCommands;
import com.craisinlord.gearbalancer.sync.Payloads;
import com.craisinlord.gearbalancer.sync.Sync;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.CommonLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerChunkEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.loot.v3.LootTableEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.world.InteractionResult;

public final class GearBalancerFabric implements ModInitializer {
    @Override
    public void onInitialize() {
        Platform.set(new FabricPlatform());
        payloads();
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (Hooks.on(Hooks.Kind.SERVER_TICK)) ServerHooks.tick(server);
        });
        ServerLifecycleEvents.SERVER_STARTING.register(server -> ServerHooks.starting());
        ServerLifecycleEvents.SERVER_STARTED.register(Sync::reload);
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> ServerHooks.stopped());
        ServerLifecycleEvents.START_DATA_PACK_RELOAD.register((server, resources) -> Sync.reloadStarted(server));
        CommonLifecycleEvents.TAGS_LOADED.register((registries, client) -> {
            if (!client) Sync.tagsLoaded();
        });
        ServerLifecycleEvents.END_DATA_PACK_RELOAD.register((server, resources, success) -> Sync.reloadEnded(server, success));
        CommandRegistrationCallback.EVENT.register((dispatcher, context, selection) -> RuleCommands.register(dispatcher));
        ServerChunkEvents.CHUNK_LOAD.register((level, chunk, fresh) -> ServerHooks.chunkLoaded(chunk));
        ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
            if (Hooks.on(Hooks.Kind.MOBS) && ServerHooks.blocksJoin(entity)) entity.discard();
        });
        UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
            ServerHooks.interacted(entity);
            return InteractionResult.PASS;
        });
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> Sync.hello(handler.player));
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> Sync.loggedOut(handler.player));
        LootTableEvents.MODIFY_DROPS.register((table, context, drops) -> {
            if (Removal.anyRemoved()) drops.removeIf(stack -> Removal.removed(stack.getItem()));
        });
        CreativeModeTabEvents.MODIFY_OUTPUT_ALL.register((tab, output) -> {
            output.getDisplayStacks().removeIf(stack -> Removal.hidden(stack.getItem()));
            output.getSearchTabStacks().removeIf(stack -> Removal.hidden(stack.getItem()));
        });
    }

    private static void payloads() {
        PayloadTypeRegistry.clientboundPlay().register(Payloads.Hello.TYPE, Payloads.Hello.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(Payloads.Chunk.TYPE, Payloads.Chunk.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(Payloads.Originals.TYPE, Payloads.Originals.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(Payloads.Result.TYPE, Payloads.Result.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(Payloads.Want.TYPE, Payloads.Want.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(Payloads.Edit.TYPE, Payloads.Edit.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(Payloads.Want.TYPE, (payload, context) -> Sync.want(context.player(), payload.hash()));
        ServerPlayNetworking.registerGlobalReceiver(Payloads.Edit.TYPE, (payload, context) -> Sync.edit(context.player(), payload));
    }
}
