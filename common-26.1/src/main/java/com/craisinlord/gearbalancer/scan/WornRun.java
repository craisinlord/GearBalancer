package com.craisinlord.gearbalancer.scan;

import com.craisinlord.gearbalancer.Common;
import com.craisinlord.gearbalancer.core.Worn;
import com.craisinlord.gearbalancer.rules.Hooks;
import java.time.Instant;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.storage.LevelResource;

public final class WornRun {
    public static final String PREFIX = "gear_balancer_check_";

    private static volatile WornRun current;

    private final MinecraftServer server;
    private final Scan scan;
    private WornCheck check;
    private int settle = 100;
    private int lastSaved;
    public volatile int checked;
    public volatile int total;
    public volatile boolean finished;
    public volatile boolean failed;

    private WornRun(MinecraftServer server) {
        this.server = server;
        this.scan = new Scan(server.overworld().enabledFeatures(), server.registryAccess(), false, false);
    }

    public static WornRun start(MinecraftServer server, String expectedFolder) {
        String folder = server.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize().getFileName().toString();
        if (!folder.startsWith(PREFIX) || !folder.equals(expectedFolder)) throw new IllegalStateException("Not a check world: " + folder);
        GameRules rules = server.getGameRules();
        rules.set(GameRules.SPAWN_MOBS, false, server);
        rules.set(GameRules.MOB_GRIEFING, false, server);
        rules.set(GameRules.FIRE_SPREAD_RADIUS_AROUND_PLAYER, 0, server);
        rules.set(GameRules.KEEP_INVENTORY, true, server);
        rules.set(GameRules.SHOW_ADVANCEMENT_MESSAGES, false, server);
        current = new WornRun(server);
        Hooks.refresh();
        return current;
    }

    public static void stop() {
        current = null;
        WornCheck.forget();
        Hooks.refresh();
    }

    public static boolean running() {
        WornRun run = current;
        return run != null && !run.finished;
    }

    public static void tick(MinecraftServer server) {
        WornRun run = current;
        if (run == null || run.server != server || run.finished) return;
        try {
            run.step();
        } catch (Throwable broken) {
            Common.LOGGER.error("The player check failed", broken);
            run.failed = true;
            run.finished = true;
        }
        if (run.finished) Hooks.refresh();
    }

    private void step() {
        if (settle-- > 0) return;
        if (server.getPlayerList().getPlayers().isEmpty()) return;
        ServerPlayer player = server.getPlayerList().getPlayers().get(0);
        if (!scan.done()) {
            scan.slice(player);
            if (!scan.done()) return;
            check = new WornCheck(scan.found, scan.stacks);
            total = check.total();
            server.tickRateManager().setTickRate(100);
            return;
        }
        if (!player.isAlive()) {
            server.getPlayerList().respawn(player, false, Entity.RemovalReason.KILLED);
            return;
        }
        player.setInvulnerable(true);
        check.tick(player);
        checked = check.checked();
        if (checked - lastSaved >= 250) save(false);
        if (check.done()) {
            save(true);
            finished = true;
        }
    }

    private void save(boolean complete) {
        lastSaved = checked;
        Worn worn = check.worn;
        worn.fingerprint = Common.fingerprint();
        worn.created = Instant.now().toString();
        worn.complete = complete;
        Common.write(Common.data().resolve(complete ? "worn.json" : "worn-partial.json"), worn.write());
    }
}
