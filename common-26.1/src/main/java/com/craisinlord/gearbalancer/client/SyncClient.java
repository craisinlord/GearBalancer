package com.craisinlord.gearbalancer.client;

import com.craisinlord.gearbalancer.Common;
import com.craisinlord.gearbalancer.Platform;
import com.craisinlord.gearbalancer.client.ui.BalanceScreen;
import com.craisinlord.gearbalancer.core.SyncCodec;
import com.craisinlord.gearbalancer.rules.Hooks;
import com.craisinlord.gearbalancer.rules.RuleEngine;
import com.craisinlord.gearbalancer.sync.GunOriginals;
import com.craisinlord.gearbalancer.sync.Payloads;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.stream.Stream;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;

public final class SyncClient {
    private static final int KEPT_CACHES = 5;
    private static final Map<String, Consumer<Payloads.Result>> WAITING = new HashMap<>();
    private static String applied;
    private static Map<String, String> files = Map.of();
    private static boolean view = true;
    private static boolean edit;
    private static boolean heard;
    private static SyncCodec.Assembler assembler;

    private SyncClient() {
    }

    public static void receive(CustomPacketPayload payload) {
        if (payload instanceof Payloads.Hello hello) hello(hello);
        else if (payload instanceof Payloads.Chunk chunk) chunk(chunk);
        else if (payload instanceof Payloads.Result result) result(result);
        else if (payload instanceof Payloads.Originals originals) GunOriginals.received(originals.json());
    }

    public static boolean canView() { return !heard || view; }
    public static boolean local() { return Minecraft.getInstance().hasSingleplayerServer(); }
    public static Map<String, String> files() { return files; }

    public static boolean canEdit() {
        Minecraft game = Minecraft.getInstance();
        if (!heard) return game.hasSingleplayerServer() && game.player != null && Common.permits(game.player.permissions(), 2);
        return edit;
    }

    private static Path cache(String hash) {
        return Common.data().resolve("sync-cache").resolve(hash + ".bin");
    }

    private static void hello(Payloads.Hello hello) {
        heard = true;
        view = hello.view();
        edit = hello.edit();
        if (local() || hello.hash().equals(applied) || !SyncCodec.isHash(hello.hash())) return;
        Path cached = cache(hello.hash());
        if (Files.exists(cached)) {
            try {
                byte[] data = Files.readAllBytes(cached);
                if (SyncCodec.hash(data).equals(hello.hash())) {
                    Files.setLastModifiedTime(cached, FileTime.fromMillis(System.currentTimeMillis()));
                    use(data, hello.hash());
                    return;
                }
            } catch (IOException broken) {
                Common.LOGGER.warn("Gear Balancer could not read its rule cache", broken);
            }
        }
        assembler = new SyncCodec.Assembler(hello.hash(), hello.count(), SyncCodec.MOST_BYTES, System.currentTimeMillis());
        Hooks.set(Hooks.Kind.CLIENT_TICK, true);
        Platform.get().sendToServer(new Payloads.Want(hello.hash()));
    }

    private static void chunk(Payloads.Chunk chunk) {
        if (assembler == null || !assembler.hash().equals(chunk.hash())) return;
        if (!assembler.add(chunk.index(), chunk.count(), chunk.data())) {
            warn("broken");
            assembler = null;
            return;
        }
        if (!assembler.complete()) return;
        SyncCodec.Assembler done = assembler;
        assembler = null;
        try {
            byte[] data = done.join();
            use(data, done.hash());
            Path file = cache(done.hash());
            Files.createDirectories(file.getParent());
            Files.write(file, data);
            prune(file.getParent());
        } catch (IOException broken) {
            warn("broken");
        }
    }

    private static void prune(Path folder) {
        try (Stream<Path> files = Files.list(folder)) {
            List<Path> old = files.filter(file -> file.toString().endsWith(".bin")).sorted(Comparator.comparingLong(SyncClient::modified).reversed()).skip(KEPT_CACHES).toList();
            for (Path file : old) Files.deleteIfExists(file);
        } catch (IOException broken) {
            Common.LOGGER.warn("Gear Balancer could not clean its rule cache", broken);
        }
    }

    private static long modified(Path file) {
        try {
            return Files.getLastModifiedTime(file).toMillis();
        } catch (IOException gone) {
            return 0;
        }
    }

    private static void use(byte[] data, String hash) throws IOException {
        Map<String, String> files = SyncCodec.unpack(data, SyncCodec.MOST_BYTES);
        RuleEngine.Report report = apply(files);
        if (report.kept()) {
            warn("rejected");
            return;
        }
        applied = hash;
        SyncClient.files = Map.copyOf(files);
        Catalog.get().invalidate();
        if (Minecraft.getInstance().screen instanceof BalanceScreen) Catalog.get().ensure();
    }

    private static void warn(String reason) {
        Component text = Component.translatable("gear_balancer.sync.warning", Component.translatable("gear_balancer.sync." + reason));
        Common.LOGGER.warn(text.getString());
        Minecraft game = Minecraft.getInstance();
        if (game.player != null) game.player.sendSystemMessage(text.copy().withStyle(ChatFormatting.YELLOW));
    }

    private static void result(Payloads.Result result) {
        Consumer<Payloads.Result> done = WAITING.remove(result.id());
        if (done != null) done.accept(result);
    }

    public static void requestEdit(Map<String, String> files, Consumer<Payloads.Result> done) {
        byte[] data = SyncCodec.pack(files);
        String id = SyncCodec.hash(data);
        List<byte[]> parts = SyncCodec.split(data, SyncCodec.EDIT_CHUNK);
        WAITING.put(id, done);
        for (int index = 0; index < parts.size(); index++) Platform.get().sendToServer(new Payloads.Edit(id, index, parts.size(), parts.get(index)));
    }

    public static boolean idle() {
        return assembler == null;
    }

    public static void tick() {
        if (assembler != null && System.currentTimeMillis() - assembler.started() > 60_000) {
            assembler = null;
            warn("late");
        }
    }

    public static void retag() {
        if (local() || applied == null) return;
        apply(files);
    }

    private static RuleEngine.Report apply(Map<String, String> files) {
        Minecraft game = Minecraft.getInstance();
        if (game.level != null) RuleEngine.lookup(game.level.registryAccess());
        List<Player> players = game.player == null ? List.of() : List.of(game.player);
        Set<Item> before = RuleEngine.patchedIn(players);
        RuleEngine.Report report = RuleEngine.loadSynced(files);
        if (game.player != null) RuleEngine.rebuild(game.player.getInventory(), before);
        return report;
    }

    public static void loggedOut() {
        if (applied != null) RuleEngine.clear();
        RuleEngine.lookup(null);
        applied = null;
        files = Map.of();
        assembler = null;
        heard = false;
        view = true;
        edit = false;
        WAITING.clear();
        GunOriginals.clear();
    }
}
