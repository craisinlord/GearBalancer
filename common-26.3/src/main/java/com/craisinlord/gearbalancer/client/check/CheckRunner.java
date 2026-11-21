package com.craisinlord.gearbalancer.client.check;

import com.craisinlord.gearbalancer.Common;
import com.craisinlord.gearbalancer.client.Catalog;
import com.craisinlord.gearbalancer.client.SyncClient;
import com.craisinlord.gearbalancer.rules.Hooks;
import com.craisinlord.gearbalancer.scan.WornRun;
import com.craisinlord.gearbalancer.sync.Sync;
import java.io.IOException;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.DisconnectedScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.level.storage.LevelStorageSource;

public final class CheckRunner {
    private enum Stage {
        IDLE,
        LEAVE,
        CREATE,
        JOIN,
        RUN,
        DONE
    }

    private static Stage stage = Stage.IDLE;
    private static String folder = "";
    private static int waited;
    private static boolean success;
    private static int result;
    private static volatile WornRun run;
    private static volatile boolean startFailed;

    private CheckRunner() {
    }

    static int checked() {
        WornRun current = run;
        return current == null ? 0 : current.checked;
    }

    static int total() {
        WornRun current = run;
        return current == null ? 0 : current.total;
    }

    public static void begin() {
        if (stage != Stage.IDLE) return;
        folder = WornRun.PREFIX + Long.toString(System.currentTimeMillis(), 36);
        success = false;
        startFailed = false;
        run = null;
        waited = 0;
        Sync.checkRules(SyncClient.local() ? null : SyncClient.files());
        stage = Stage.LEAVE;
        Hooks.set(Hooks.Kind.CLIENT_TICK, true);
    }

    public static boolean idle() {
        return stage == Stage.IDLE;
    }

    static void cancel() {
        if (stage == Stage.JOIN || stage == Stage.RUN) stage = Stage.DONE;
    }

    public static void tick() {
        if (stage == Stage.IDLE) return;
        Minecraft game = Minecraft.getInstance();
        waited++;
        switch (stage) {
            case LEAVE -> {
                if (game.level != null) leave(game);
                waited = 0;
                stage = Stage.CREATE;
            }
            case CREATE -> {
                if (game.gui.overlay() != null || game.level != null || waited < 20) return;
                waited = 0;
                stage = Stage.JOIN;
                create(game);
            }
            case JOIN -> {
                if (game.gui.screen() instanceof DisconnectedScreen || waited > 20 * 180) {
                    Common.LOGGER.error("The player check world did not open");
                    stage = Stage.DONE;
                    return;
                }
                IntegratedServer server = game.getSingleplayerServer();
                if (game.level == null || game.player == null || server == null) return;
                stage = Stage.RUN;
                waited = 0;
                String expected = folder;
                server.execute(() -> {
                    try {
                        GameRules rules = server.getGameRules();
                        rules.set(GameRules.SPAWN_MOBS, false, server);
                        rules.set(GameRules.MOB_GRIEFING, false, server);
                        rules.set(GameRules.FIRE_SPREAD_RADIUS_AROUND_PLAYER, 0, server);
                        rules.set(GameRules.KEEP_INVENTORY, true, server);
                        rules.set(GameRules.SHOW_ADVANCEMENT_MESSAGES, false, server);
                        run = WornRun.start(server, expected);
                    } catch (RuntimeException broken) {
                        Common.LOGGER.error("The player check did not start", broken);
                        startFailed = true;
                    }
                });
            }
            case RUN -> {
                WornRun current = run;
                if (startFailed || game.level == null || game.gui.screen() instanceof DisconnectedScreen) {
                    stage = Stage.DONE;
                    return;
                }
                if (!(game.gui.screen() instanceof CheckScreen)) game.gui.setScreen(new CheckScreen());
                if (current != null && current.finished) {
                    success = !current.failed;
                    result = current.checked;
                    stage = Stage.DONE;
                }
            }
            case DONE -> finish(game);
        }
    }

    private static void leave(Minecraft game) {
        game.disconnectFromWorld(ClientLevel.DEFAULT_QUIT_MESSAGE);
        game.gui.setScreen(new TitleScreen());
    }

    private static void create(Minecraft game) {
        LevelSettings settings = new LevelSettings(Component.translatable("gear_balancer.check.world").getString(), GameType.CREATIVE,
                new LevelSettings.DifficultySettings(Difficulty.PEACEFUL, false, false), true, WorldDataConfiguration.DEFAULT);
        game.createWorldOpenFlows().createFreshLevel(folder, settings, new WorldOptions(1, false, false),
                access -> access.lookupOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), new TitleScreen());
    }

    private static void finish(Minecraft game) {
        stage = Stage.IDLE;
        WornRun.stop();
        Sync.checkRules(null);
        run = null;
        if (game.level != null) leave(game);
        delete(game);
        Catalog.get().invalidate();
        Component message = success ? Component.translatable("gear_balancer.check.done", result) : Component.translatable("gear_balancer.check.failed");
        Common.LOGGER.info("Player check: {}", message.getString());
        game.gui.setScreen(new CheckResultScreen(message));
    }

    private static void delete(Minecraft game) {
        if (!folder.startsWith(WornRun.PREFIX)) return;
        try (LevelStorageSource.LevelStorageAccess access = game.getLevelSource().createAccess(folder)) {
            access.deleteLevel();
        } catch (IOException | RuntimeException broken) {
            Common.LOGGER.warn("Could not delete the check world {}", folder, broken);
        }
        folder = "";
    }
}
