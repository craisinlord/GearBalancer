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
import net.minecraft.client.gui.screens.GenericMessageScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameRules;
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
                if (game.getOverlay() != null || game.level != null || waited < 20) return;
                waited = 0;
                stage = Stage.JOIN;
                create(game);
            }
            case JOIN -> {
                if (game.screen instanceof DisconnectedScreen || waited > 20 * 180) {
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
                        run = WornRun.start(server, expected);
                    } catch (RuntimeException broken) {
                        Common.LOGGER.error("The player check did not start", broken);
                        startFailed = true;
                    }
                });
            }
            case RUN -> {
                WornRun current = run;
                if (startFailed || game.level == null || game.screen instanceof DisconnectedScreen) {
                    stage = Stage.DONE;
                    return;
                }
                if (!(game.screen instanceof CheckScreen)) game.setScreen(new CheckScreen());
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
        boolean local = game.isLocalServer();
        game.level.disconnect();
        if (local) game.disconnect(new GenericMessageScreen(Component.translatable("menu.savingLevel")));
        else game.disconnect();
        game.setScreen(new TitleScreen());
    }

    private static void create(Minecraft game) {
        GameRules rules = new GameRules();
        rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
        rules.getRule(GameRules.RULE_MOBGRIEFING).set(false, null);
        rules.getRule(GameRules.RULE_DOFIRETICK).set(false, null);
        rules.getRule(GameRules.RULE_KEEPINVENTORY).set(true, null);
        rules.getRule(GameRules.RULE_ANNOUNCE_ADVANCEMENTS).set(false, null);
        LevelSettings settings = new LevelSettings(Component.translatable("gear_balancer.check.world").getString(), GameType.CREATIVE, false,
                Difficulty.PEACEFUL, true, rules, WorldDataConfiguration.DEFAULT);
        game.createWorldOpenFlows().createFreshLevel(folder, settings, new WorldOptions(1, false, false),
                access -> access.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), new TitleScreen());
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
        game.setScreen(new CheckResultScreen(message));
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
