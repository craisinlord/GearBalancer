package com.craisinlord.gearbalancer.neo;

import com.craisinlord.gearbalancer.Common;
import com.craisinlord.gearbalancer.Platform;
import com.craisinlord.gearbalancer.rules.Hooks;
import com.craisinlord.gearbalancer.rules.LinkRunner;
import com.craisinlord.gearbalancer.rules.MobRules;
import com.craisinlord.gearbalancer.rules.ProjectileRules;
import com.craisinlord.gearbalancer.rules.Removal;
import com.craisinlord.gearbalancer.rules.RuleCommands;
import com.craisinlord.gearbalancer.rules.RuleEngine;
import com.craisinlord.gearbalancer.rules.ServerRules;
import com.craisinlord.gearbalancer.rules.ToolRules;
import com.craisinlord.gearbalancer.rules.WorldRules;
import com.craisinlord.gearbalancer.scan.WornRun;
import com.craisinlord.gearbalancer.sync.Payloads;
import com.craisinlord.gearbalancer.sync.Sync;
import com.mojang.serialization.MapCodec;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.npc.VillagerTrades;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.level.chunk.LevelChunk;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.loot.IGlobalLootModifier;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.event.ItemAttributeModifierEvent;
import net.neoforged.neoforge.event.OnDatapackSyncEvent;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.TagsUpdatedEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PermissionsChangedEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.server.ServerAboutToStartEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.event.village.VillagerTradesEvent;
import net.neoforged.neoforge.event.village.WandererTradesEvent;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import net.neoforged.neoforge.server.ServerLifecycleHooks;

@Mod(Common.ID)
public final class GearBalancerNeo {
    private static final int SAVE_EVERY = 100;
    private static final DeferredRegister<MapCodec<? extends IGlobalLootModifier>> LOOT = DeferredRegister.create(NeoForgeRegistries.Keys.GLOBAL_LOOT_MODIFIER_SERIALIZERS, Common.ID);

    public GearBalancerNeo(IEventBus bus, Dist dist) {
        Platform.set(new NeoPlatform());
        NeoHooks.when(Hooks.Kind.SERVER_TICK, ServerTickEvent.Post.class, event -> tick(event.getServer()));
        NeoForge.EVENT_BUS.addListener((ServerAboutToStartEvent event) -> {
            ServerRules.start();
            Sync.reload(event.getServer());
        });
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent event) -> {
            WornRun.stop();
            ServerRules.stop();
        });
        NeoHooks.when(Hooks.Kind.ATTRIBUTES, EventPriority.LOWEST, ItemAttributeModifierEvent.class, GearBalancerNeo::attributes);
        NeoForge.EVENT_BUS.addListener((TagsUpdatedEvent event) -> {
            MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
            if (event.getUpdateCause() == TagsUpdatedEvent.UpdateCause.SERVER_DATA_LOAD && server != null) Sync.reload(server, false);
        });
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, (OnDatapackSyncEvent event) -> Platform.get().applyGuns(RuleEngine.current().fields(), event.getPlayerList().getServer(), false));
        NeoForge.EVENT_BUS.addListener((RegisterCommandsEvent event) -> RuleCommands.register(event.getDispatcher()));
        NeoHooks.when(Hooks.Kind.MINING, PlayerEvent.BreakSpeed.class, event -> event.setNewSpeed(WorldRules.breakSpeed(event.getState(), event.getNewSpeed())));
        NeoHooks.when(Hooks.Kind.TOOLS, PlayerEvent.BreakSpeed.class, event -> event.setNewSpeed(ToolRules.speed(event.getEntity(), event.getState(), event.getNewSpeed())));
        NeoHooks.when(Hooks.Kind.TOOLS, PlayerEvent.HarvestCheck.class, event -> event.setCanHarvest(ToolRules.harvest(event.getEntity(), event.getTargetBlock(), event.canHarvest())));
        NeoHooks.when(Hooks.Kind.CHUNKS, ChunkEvent.Load.class, event -> {
            if (!event.getLevel().isClientSide() && event.getChunk() instanceof LevelChunk chunk && WorldRules.replacesBlocks()) WorldRules.convert(chunk, Sync.settings().allow_world_changes);
        });
        NeoHooks.when(Hooks.Kind.MOBS, EventPriority.LOW, EntityJoinLevelEvent.class, GearBalancerNeo::joined);
        NeoHooks.when(Hooks.Kind.HURT, EventPriority.HIGHEST, LivingIncomingDamageEvent.class, event -> event.setAmount(ProjectileRules.hurt(event.getSource(), event.getAmount())));
        NeoForge.EVENT_BUS.addListener((VillagerTradesEvent event) -> event.getTrades().values().forEach(GearBalancerNeo::wrap));
        NeoForge.EVENT_BUS.addListener((WandererTradesEvent event) -> {
            wrap(event.getGenericTrades());
            wrap(event.getRareTrades());
        });
        NeoHooks.when(Hooks.Kind.VILLAGERS, PlayerInteractEvent.EntityInteract.class, event -> {
            if (Removal.anyRemoved() && !event.getLevel().isClientSide() && event.getTarget() instanceof AbstractVillager trader) trader.getOffers().removeIf(Removal::offerRemoved);
        });
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedInEvent event) -> {
            if (event.getEntity() instanceof ServerPlayer player) Sync.hello(player);
        });
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedOutEvent event) -> {
            if (event.getEntity() instanceof ServerPlayer player) Sync.loggedOut(player);
        });
        NeoForge.EVENT_BUS.addListener((PermissionsChangedEvent event) -> {
            if (event.getEntity() instanceof ServerPlayer player) Sync.permissionsChanged(player);
        });
        LOOT.register("remove_items", () -> RemoveItemsModifier.CODEC);
        LOOT.register(bus);
        bus.addListener(GearBalancerNeo::tabs);
        bus.addListener(GearBalancerNeo::payloads);
        if (ModList.get().isLoaded("curios")) CuriosCompat.listen();
        if (dist.isClient()) NeoClient.register(bus);
        NeoHooks.start();
    }

    private static void tick(MinecraftServer server) {
        WornRun.tick(server);
        if (server.getTickCount() % 20 == 0 && Removal.anyItems()) server.getPlayerList().getPlayers().forEach(Removal::scan);
        if (server.getTickCount() % SAVE_EVERY == 0) Removal.save();
        LinkRunner.tick(server);
    }

    private static void joined(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide() || event.getEntity() instanceof Player) return;
        Entity entity = event.getEntity();
        if (Removal.blocksMob(entity) || !Removal.allowMob(entity, entity.getServer())) {
            event.setCanceled(true);
            return;
        }
        ProjectileRules.joined(entity);
        if (entity instanceof LivingEntity living) MobRules.apply(living);
    }

    private static void tabs(BuildCreativeModeTabContentsEvent event) {
        for (ItemStack stack : new ArrayList<>(event.getParentEntries())) if (Removal.hidden(stack.getItem())) event.remove(stack, CreativeModeTab.TabVisibility.PARENT_AND_SEARCH_TABS);
        for (ItemStack stack : new ArrayList<>(event.getSearchEntries())) if (Removal.hidden(stack.getItem())) event.remove(stack, CreativeModeTab.TabVisibility.SEARCH_TAB_ONLY);
    }

    private static void wrap(List<VillagerTrades.ItemListing> listings) {
        listings.replaceAll(listing -> (entity, random) -> {
            MerchantOffer offer = listing.getOffer(entity, random);
            return Removal.offerRemoved(offer) ? null : offer;
        });
    }

    private static void payloads(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar("1").optional();
        toClient(registrar, Payloads.Hello.TYPE, Payloads.Hello.CODEC);
        toClient(registrar, Payloads.Chunk.TYPE, Payloads.Chunk.CODEC);
        toClient(registrar, Payloads.Originals.TYPE, Payloads.Originals.CODEC);
        toClient(registrar, Payloads.Result.TYPE, Payloads.Result.CODEC);
        registrar.playToServer(Payloads.Want.TYPE, Payloads.Want.CODEC, (payload, context) -> context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer player) Sync.want(player, payload.hash());
        }));
        registrar.playToServer(Payloads.Edit.TYPE, Payloads.Edit.CODEC, (payload, context) -> context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer player) Sync.edit(player, payload);
        }));
    }

    private static <T extends CustomPacketPayload> void toClient(PayloadRegistrar registrar, CustomPacketPayload.Type<T> type, StreamCodec<? super RegistryFriendlyByteBuf, T> codec) {
        registrar.playToClient(type, codec, (payload, context) -> context.enqueueWork(() -> Sync.toClient.accept(payload)));
    }

    private static void attributes(ItemAttributeModifierEvent event) {
        List<ItemAttributeModifiers.Entry> out = RuleEngine.modify(event.getItemStack(), event.getModifiers());
        if (out == null) return;
        event.clearModifiers();
        for (ItemAttributeModifiers.Entry entry : out) event.addModifier(entry.attribute(), entry.modifier(), entry.slot());
    }
}
