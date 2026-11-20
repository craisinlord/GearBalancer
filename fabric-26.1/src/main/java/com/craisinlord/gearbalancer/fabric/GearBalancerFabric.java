package com.craisinlord.gearbalancer.fabric;

import com.craisinlord.gearbalancer.Platform;
import com.craisinlord.gearbalancer.rules.Hooks;
import com.craisinlord.gearbalancer.rules.LinkRunner;
import com.craisinlord.gearbalancer.rules.MobRules;
import com.craisinlord.gearbalancer.rules.ProjectileRules;
import com.craisinlord.gearbalancer.rules.Removal;
import com.craisinlord.gearbalancer.rules.RuleCommands;
import com.craisinlord.gearbalancer.rules.ServerRules;
import com.craisinlord.gearbalancer.rules.WorldRules;
import com.craisinlord.gearbalancer.scan.WornRun;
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
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.entity.player.Player;

public final class GearBalancerFabric implements ModInitializer {
    private static final int SAVE_EVERY = 100;
    private static final int LARGEST = 1 << 22;

    @Override
    public void onInitialize() {
        Platform.set(new FabricPlatform());
        payloads();
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (Hooks.on(Hooks.Kind.SERVER_TICK)) tick(server);
        });
        ServerLifecycleEvents.SERVER_STARTING.register(server -> ServerRules.start());
        ServerLifecycleEvents.SERVER_STARTED.register(Sync::reload);
        ServerLifecycleEvents.START_DATA_PACK_RELOAD.register((server, resources) -> Sync.reloadStarted(server));
        CommonLifecycleEvents.TAGS_LOADED.register((registries, client) -> {
            if (!client) Sync.tagsLoaded();
        });
        ServerLifecycleEvents.END_DATA_PACK_RELOAD.register((server, resources, success) -> Sync.reloadEnded(server, success));
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            WornRun.stop();
            ServerRules.stop();
        });
        CommandRegistrationCallback.EVENT.register((dispatcher, context, selection) -> RuleCommands.register(dispatcher));
        ServerChunkEvents.CHUNK_LOAD.register((level, chunk, generated) -> {
            if (WorldRules.replacesBlocks()) WorldRules.convert(chunk, Sync.settings().allow_world_changes);
        });
        ServerEntityEvents.ENTITY_LOAD.register(GearBalancerFabric::joined);
        UseEntityCallback.EVENT.register((player, level, hand, target, hit) -> {
            if (Removal.anyRemoved() && !level.isClientSide() && target instanceof AbstractVillager trader) trader.getOffers().removeIf(Removal::offerRemoved);
            return InteractionResult.PASS;
        });
        LootTableEvents.MODIFY_DROPS.register((table, context, drops) -> {
            if (Removal.anyRemoved()) drops.removeIf(stack -> Removal.removed(stack.getItem()));
        });
        CreativeModeTabEvents.MODIFY_OUTPUT_ALL.register((tab, output) -> {
            output.getDisplayStacks().removeIf(stack -> Removal.hidden(stack.getItem()));
            output.getSearchTabStacks().removeIf(stack -> Removal.hidden(stack.getItem()));
        });
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> Sync.hello(handler.getPlayer()));
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> Sync.loggedOut(handler.getPlayer()));
    }

    private static void tick(MinecraftServer server) {
        WornRun.tick(server);
        if (server.getTickCount() % 20 == 0 && Removal.anyItems()) server.getPlayerList().getPlayers().forEach(Removal::scan);
        if (server.getTickCount() % SAVE_EVERY == 0) Removal.save();
        LinkRunner.tick(server);
    }

    private static void joined(Entity entity, ServerLevel level) {
        if (!Hooks.on(Hooks.Kind.MOBS) || entity instanceof Player) return;
        if (Removal.blocksMob(entity) || !Removal.allowMob(entity, level.getServer())) {
            entity.discard();
            return;
        }
        ProjectileRules.joined(entity);
        if (entity instanceof LivingEntity living) MobRules.apply(living);
    }

    private static void payloads() {
        PayloadTypeRegistry.clientboundPlay().register(Payloads.Hello.TYPE, Payloads.Hello.CODEC);
        PayloadTypeRegistry.clientboundPlay().registerLarge(Payloads.Chunk.TYPE, Payloads.Chunk.CODEC, LARGEST);
        PayloadTypeRegistry.clientboundPlay().registerLarge(Payloads.Originals.TYPE, Payloads.Originals.CODEC, LARGEST);
        PayloadTypeRegistry.clientboundPlay().register(Payloads.Result.TYPE, Payloads.Result.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(Payloads.Want.TYPE, Payloads.Want.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(Payloads.Edit.TYPE, Payloads.Edit.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(Payloads.Want.TYPE, (payload, context) -> context.server().execute(() -> Sync.want(context.player(), payload.hash())));
        ServerPlayNetworking.registerGlobalReceiver(Payloads.Edit.TYPE, (payload, context) -> context.server().execute(() -> Sync.edit(context.player(), payload)));
    }
}
