package com.craisinlord.gearbalancer;

import com.craisinlord.gearbalancer.rules.LinkRunner;
import com.craisinlord.gearbalancer.rules.MobRules;
import com.craisinlord.gearbalancer.rules.ProjectileRules;
import com.craisinlord.gearbalancer.rules.Removal;
import com.craisinlord.gearbalancer.rules.RuleEngine;
import com.craisinlord.gearbalancer.rules.ServerRules;
import com.craisinlord.gearbalancer.rules.WorldRules;
import com.craisinlord.gearbalancer.scan.WornRun;
import com.craisinlord.gearbalancer.sync.Sync;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.chunk.LevelChunk;

public final class ServerHooks {
    private static final int SAVE_EVERY = 100;

    private ServerHooks() {
    }

    public static void tick(MinecraftServer server) {
        WornRun.tick(server);
        if (server.getTickCount() % 20 == 0 && Removal.anyItems()) server.getPlayerList().getPlayers().forEach(Removal::scan);
        if (server.getTickCount() % SAVE_EVERY == 0) Removal.save();
        LinkRunner.tick(server);
    }

    public static void starting() {
        ServerRules.start();
    }

    public static void stopped() {
        WornRun.stop();
        ServerRules.stop();
    }

    public static void datapackSync(MinecraftServer server) {
        Platform.get().applyGuns(RuleEngine.current().fields(), server, false);
    }

    public static void chunkLoaded(LevelChunk chunk) {
        if (WorldRules.replacesBlocks()) WorldRules.convert(chunk, Sync.settings().allow_world_changes);
    }

    public static boolean blocksJoin(Entity entity) {
        if (entity.level().isClientSide() || entity instanceof Player) return false;
        if (Removal.blocksMob(entity) || !Removal.allowMob(entity, ((ServerLevel) entity.level()).getServer())) return true;
        ProjectileRules.joined(entity);
        if (entity instanceof LivingEntity living) MobRules.apply(living);
        return false;
    }

    public static void interacted(Entity target) {
        if (Removal.anyRemoved() && !target.level().isClientSide() && target instanceof AbstractVillager trader) trader.getOffers().removeIf(Removal::offerRemoved);
    }
}
