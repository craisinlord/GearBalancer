package com.craisinlord.gearbalancer.forge;

import com.craisinlord.gearbalancer.Common;
import com.craisinlord.gearbalancer.Platform;
import com.craisinlord.gearbalancer.port.ItemAttributeModifiers;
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
import com.craisinlord.gearbalancer.sync.Sync;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.npc.VillagerTrades;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.loot.IGlobalLootModifier;
import net.minecraftforge.event.BuildCreativeModeTabContentsEvent;
import net.minecraftforge.event.ItemAttributeModifierEvent;
import net.minecraftforge.event.OnDatapackSyncEvent;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TagsUpdatedEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.PermissionsChangedEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.level.ChunkEvent;
import net.minecraftforge.event.server.ServerAboutToStartEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.event.village.VillagerTradesEvent;
import net.minecraftforge.event.village.WandererTradesEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.server.ServerLifecycleHooks;

@Mod(Common.ID)
public final class GearBalancerForge {
    private static final int SAVE_EVERY = 100;
    private static final DeferredRegister<Codec<? extends IGlobalLootModifier>> LOOT = DeferredRegister.create(ForgeRegistries.Keys.GLOBAL_LOOT_MODIFIER_SERIALIZERS, Common.ID);

    public GearBalancerForge() {
        IEventBus bus = FMLJavaModLoadingContext.get().getModEventBus();
        IEventBus game = MinecraftForge.EVENT_BUS;
        Platform.set(new ForgePlatform());
        ForgeNetwork.register();
        ForgeListeners.when(Hooks.Kind.SERVER_TICK, TickEvent.ServerTickEvent.class, event -> {
            if (event.phase == TickEvent.Phase.END) tick(event.getServer());
        });
        game.addListener((ServerAboutToStartEvent event) -> {
            ServerRules.start();
            Sync.reload(event.getServer());
        });
        game.addListener((ServerStoppedEvent event) -> {
            WornRun.stop();
            ServerRules.stop();
        });
        ForgeListeners.when(Hooks.Kind.ATTRIBUTES, EventPriority.LOWEST, ItemAttributeModifierEvent.class, GearBalancerForge::attributes);
        game.addListener((TagsUpdatedEvent event) -> {
            MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
            if (event.getUpdateCause() == TagsUpdatedEvent.UpdateCause.SERVER_DATA_LOAD && server != null) Sync.reload(server, false);
        });
        game.addListener(EventPriority.HIGHEST, (OnDatapackSyncEvent event) -> Platform.get().applyGuns(RuleEngine.current().fields(), event.getPlayerList().getServer(), false));
        game.addListener((RegisterCommandsEvent event) -> RuleCommands.register(event.getDispatcher()));
        ForgeListeners.when(Hooks.Kind.MINING, PlayerEvent.BreakSpeed.class, event -> event.setNewSpeed(WorldRules.breakSpeed(event.getState(), event.getNewSpeed())));
        ForgeListeners.when(Hooks.Kind.TOOLS, PlayerEvent.BreakSpeed.class, event -> event.setNewSpeed(ToolRules.speed(event.getEntity(), event.getState(), event.getNewSpeed())));
        ForgeListeners.when(Hooks.Kind.TOOLS, PlayerEvent.HarvestCheck.class, event -> event.setCanHarvest(ToolRules.harvest(event.getEntity(), event.getTargetBlock(), event.canHarvest())));
        ForgeListeners.when(Hooks.Kind.CHUNKS, ChunkEvent.Load.class, event -> {
            if (!event.getLevel().isClientSide() && event.getChunk() instanceof LevelChunk chunk && WorldRules.replacesBlocks()) WorldRules.convert(chunk, Sync.settings().allow_world_changes);
        });
        ForgeListeners.when(Hooks.Kind.MOBS, EventPriority.LOW, EntityJoinLevelEvent.class, GearBalancerForge::joined);
        ForgeListeners.when(Hooks.Kind.HURT, EventPriority.HIGHEST, LivingHurtEvent.class, event -> event.setAmount(ProjectileRules.hurt(event.getSource(), event.getAmount())));
        game.addListener((VillagerTradesEvent event) -> event.getTrades().values().forEach(GearBalancerForge::wrap));
        game.addListener((WandererTradesEvent event) -> {
            wrap(event.getGenericTrades());
            wrap(event.getRareTrades());
        });
        ForgeListeners.when(Hooks.Kind.VILLAGERS, PlayerInteractEvent.EntityInteract.class, event -> {
            if (Removal.anyRemoved() && !event.getLevel().isClientSide() && event.getTarget() instanceof AbstractVillager trader) trader.getOffers().removeIf(Removal::offerRemoved);
        });
        game.addListener((PlayerEvent.PlayerLoggedInEvent event) -> {
            if (event.getEntity() instanceof ServerPlayer player) {
                RuleEngine.dropStaleDamage(player);
                Sync.hello(player);
            }
        });
        game.addListener((PlayerEvent.PlayerLoggedOutEvent event) -> {
            if (event.getEntity() instanceof ServerPlayer player) Sync.loggedOut(player);
        });
        game.addListener((PermissionsChangedEvent event) -> {
            if (event.getEntity() instanceof ServerPlayer player) Sync.permissionsChanged(player);
        });
        LOOT.register("remove_items", () -> RemoveItemsModifier.CODEC);
        LOOT.register(bus);
        bus.addListener(GearBalancerForge::tabs);
        if (ModList.get().isLoaded("curios")) CuriosCompat.listen();
        if (FMLEnvironment.dist.isClient()) ForgeClient.register(bus);
        ForgeListeners.start();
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
        List<ItemStack> hidden = new ArrayList<>();
        for (Map.Entry<ItemStack, CreativeModeTab.TabVisibility> each : event.getEntries()) if (Removal.hidden(each.getKey().getItem())) hidden.add(each.getKey());
        for (ItemStack stack : hidden) event.getEntries().remove(stack);
    }

    private static void wrap(List<VillagerTrades.ItemListing> listings) {
        listings.replaceAll(listing -> (entity, random) -> {
            MerchantOffer offer = listing.getOffer(entity, random);
            return Removal.offerRemoved(offer) ? null : offer;
        });
    }

    private static void attributes(ItemAttributeModifierEvent event) {
        if (!RuleEngine.attributeRules(event.getItemStack().getItem())) return;
        List<ItemAttributeModifiers.Entry> out = RuleEngine.modify(event.getItemStack(), event.getSlotType(), event.getModifiers());
        if (out == null) return;
        event.clearModifiers();
        for (ItemAttributeModifiers.Entry entry : out) event.addModifier(entry.attribute(), entry.modifier());
    }
}
