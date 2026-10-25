package com.craisinlord.gearbalancer.sync;

import com.craisinlord.gearbalancer.Common;
import com.craisinlord.gearbalancer.Platform;
import com.craisinlord.gearbalancer.core.Rules;
import com.craisinlord.gearbalancer.core.SyncCodec;
import com.craisinlord.gearbalancer.rules.RuleEngine;
import com.craisinlord.gearbalancer.rules.RuleFiles;
import com.craisinlord.gearbalancer.rules.ServerRules;
import com.craisinlord.gearbalancer.rules.WorldRules;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.TickTask;
import net.minecraft.server.level.ServerPlayer;

public final class Sync {
    public static volatile Consumer<CustomPacketPayload> toClient = payload -> { };
    private static final byte[] NONE = SyncCodec.pack(Map.of());
    private static final String NONE_HASH = SyncCodec.hash(NONE);
    private static final List<byte[]> NONE_CHUNKS = SyncCodec.split(NONE, SyncCodec.CHUNK);
    private static volatile MinecraftServer reloading;
    private static volatile Map<String, String> checkRules;

    public static final class State {
        private String hash = NONE_HASH;
        private List<byte[]> chunks = NONE_CHUNKS;
        private final Map<String, SyncCodec.Assembler> edits = new HashMap<>();
        private ServerSettings settings;
        private String originals;
        private final Map<UUID, String> sentOriginals = new HashMap<>();
        private final Map<UUID, String> sentRules = new HashMap<>();
    }

    private Sync() {
    }

    private static State state() {
        return ServerRules.current().sync();
    }

    public static synchronized ServerSettings settings() {
        State state = state();
        if (state.settings == null) state.settings = ServerSettings.load();
        return state.settings;
    }

    public static synchronized void reloadSettings() {
        state().settings = ServerSettings.load();
    }

    public static RuleEngine.Report reload(MinecraftServer server) {
        return reload(server, true);
    }

    public static RuleEngine.Report reload(MinecraftServer server, boolean sendRecipes) {
        RuleFiles.readme();
        Map<String, String> borrowed = checkRules;
        Map<String, String> files = borrowed != null && server != null && server.isSingleplayer() ? borrowed : RuleFiles.files();
        return load(files, Rules.read(files), server, sendRecipes);
    }

    public static void checkRules(Map<String, String> files) {
        checkRules = files;
    }

    public static void reloadStarted(MinecraftServer server) {
        reloading = server;
    }

    public static void tagsLoaded() {
        MinecraftServer server = reloading;
        reloading = null;
        if (server != null) reload(server, false);
    }

    public static void reloadEnded(MinecraftServer server, boolean success) {
        boolean waiting = reloading == server;
        reloading = null;
        if (waiting && success) reload(server);
    }

    private static RuleEngine.Report load(Map<String, String> files, Rules parsed, MinecraftServer server, boolean sendRecipes) {
        RuleEngine.Report report = RuleEngine.load(files, parsed, server, sendRecipes);
        if (server != null && !report.kept()) {
            rules(files);
            announce(server);
        }
        return report;
    }

    private static synchronized void rules(Map<String, String> next) {
        State state = state();
        byte[] packed = SyncCodec.pack(next);
        state.hash = SyncCodec.hash(packed);
        state.chunks = SyncCodec.split(packed, SyncCodec.CHUNK);
    }

    public static synchronized String hash() {
        return state().hash;
    }

    private static void announce(MinecraftServer server) {
        for (ServerPlayer player : server.getPlayerList().getPlayers()) hello(player, false);
    }

    private static boolean owner(ServerPlayer player) {
        MinecraftServer server = player.getServer();
        return server != null && server.isSingleplayerOwner(player.getGameProfile());
    }

    public static boolean canView(ServerPlayer player) {
        if (owner(player)) return true;
        return switch (settings().viewer) {
            case "off" -> false;
            case "operators" -> player.hasPermissions(2);
            default -> true;
        };
    }

    public static boolean canEdit(ServerPlayer player) {
        int level = 0;
        while (level < 4 && player.hasPermissions(level + 1)) level++;
        return allowed(settings(), owner(player), level);
    }

    public static boolean allowed(ServerSettings current, boolean owner, int level) {
        if (!current.editing) return false;
        if (owner) return level >= 2;
        return current.allow_remote_editing && level >= 2;
    }

    public static void hello(ServerPlayer player) {
        hello(player, true);
    }

    private static void withoutMod(ServerPlayer player) {
        RuleEngine.Compiled live = RuleEngine.current();
        if (live.fields().isEmpty() && live.attributes().isEmpty() && live.tooltips().isEmpty() && !WorldRules.hardness() && !WorldRules.mining()) return;
        Common.LOGGER.warn("Gear Balancer: {} joined without Gear Balancer, so changed durability, stack size, tooltips, tool speed and block hardness look wrong to them", player.getGameProfile().getName());
    }

    public static void permissionsChanged(ServerPlayer player) {
        MinecraftServer server = player.getServer();
        if (server == null) return;
        server.tell(new TickTask(server.getTickCount(), () -> {
            if (!player.hasDisconnected()) hello(player, false);
        }));
    }

    private static void hello(ServerPlayer player, boolean login) {
        if (!Platform.get().hasChannel(player, Payloads.Hello.TYPE)) {
            if (login) withoutMod(player);
            return;
        }
        String current;
        int count;
        synchronized (Sync.class) {
            State state = state();
            current = state.hash;
            count = state.chunks.size();
        }
        Platform.get().send(player, new Payloads.Hello(current, count, canView(player), canEdit(player)));
        if (!Platform.get().hasChannel(player, Payloads.Originals.TYPE)) return;
        String guns = originals();
        boolean changed = unsent(player, guns);
        if (!guns.isEmpty() && (changed || login)) Platform.get().send(player, new Payloads.Originals(guns));
    }

    private static synchronized boolean unsent(ServerPlayer player, String guns) {
        return !guns.equals(state().sentOriginals.put(player.getUUID(), guns));
    }

    private static synchronized String originals() {
        State state = state();
        if (state.originals == null) {
            Map<String, Map<String, Double>> guns = Platform.get().gunOriginals();
            state.originals = guns.isEmpty() ? "" : GunOriginals.write(guns);
        }
        return state.originals;
    }

    public static synchronized void originalsChanged() {
        state().originals = null;
    }

    public static void want(ServerPlayer player, String wanted) {
        List<byte[]> parts;
        String current;
        synchronized (Sync.class) {
            State state = state();
            parts = state.chunks;
            current = state.hash;
            if (current.equals(state.sentRules.put(player.getUUID(), wanted))) return;
        }
        if (!current.equals(wanted)) {
            hello(player, false);
            return;
        }
        for (int index = 0; index < parts.size(); index++) Platform.get().send(player, new Payloads.Chunk(current, index, parts.size(), parts.get(index)));
    }

    public static void edit(ServerPlayer player, Payloads.Edit edit) {
        String key = player.getUUID() + "/" + edit.id();
        Map<String, SyncCodec.Assembler> edits = state().edits;
        if (!canEdit(player)) {
            edits.remove(key);
            if (edit.index() == 0) {
                Common.LOGGER.warn("Gear Balancer refused an edit from {}: no permission", player.getGameProfile().getName());
                Platform.get().send(player, result(edit.id(), false, "denied"));
            }
            return;
        }
        if (!edits.containsKey(key) && edits.size() >= 64) edits.clear();
        SyncCodec.Assembler assembler = edits.computeIfAbsent(key, k -> new SyncCodec.Assembler(edit.id(), edit.count(), SyncCodec.MOST_EDIT_BYTES, System.currentTimeMillis()));
        if (!assembler.add(edit.index(), edit.count(), edit.data())) {
            edits.remove(key);
            Platform.get().send(player, result(edit.id(), false, "broken"));
            return;
        }
        if (!assembler.complete()) return;
        edits.remove(key);
        Map<String, String> changes;
        try {
            byte[] data = assembler.join();
            changes = SyncCodec.unpack(data, SyncCodec.MOST_EDIT_BYTES);
        } catch (IOException broken) {
            Platform.get().send(player, result(edit.id(), false, "unread"));
            return;
        }
        Payloads.Result result = apply(player, edit.id(), changes);
        Platform.get().send(player, result);
    }

    public static Payloads.Result apply(ServerPlayer player, String id, Map<String, String> changes) {
        if (!canEdit(player)) return result(id, false, "denied");
        return save(player.getGameProfile().getName(), player.getServer(), id, changes);
    }

    public static Payloads.Result save(String who, MinecraftServer server, String id, Map<String, String> changes) {
        for (String name : changes.keySet()) if (!SyncCodec.safeName(name)) return result(id, false, "bad_name", name);
        Map<String, String> before = RuleFiles.files();
        Map<String, String> after = new TreeMap<>(before);
        changes.forEach((name, text) -> {
            if (text.isEmpty()) after.remove(name);
            else after.put(name, text);
        });
        Rules parsed = Rules.read(after);
        List<Rules.Problem> problems = RuleEngine.validate(parsed);
        List<Rules.Problem> errors = problems.stream().filter(Rules.Problem::error).toList();
        if (!errors.isEmpty()) return result(id, false, "errors", String.valueOf(errors.size()), trim(errors.get(0).toString()));
        Path folder = RuleFiles.folder();
        try {
            Files.createDirectories(folder.resolve("backup"));
            for (Map.Entry<String, String> change : changes.entrySet()) {
                Path file = folder.resolve(change.getKey());
                if (Files.exists(file)) Files.copy(file, folder.resolve("backup").resolve(change.getKey() + ".bak"), StandardCopyOption.REPLACE_EXISTING);
                if (change.getValue().isEmpty()) Files.deleteIfExists(file);
                else if (!Common.write(file, change.getValue())) throw new IOException("Could not write " + change.getKey());
            }
        } catch (IOException broken) {
            Common.LOGGER.error("Gear Balancer could not save an edit", broken);
            return result(id, false, "not_saved", trim(String.valueOf(broken.getMessage())));
        }
        for (Map.Entry<String, String> change : changes.entrySet()) {
            Common.LOGGER.info("Gear Balancer edit by {}: {} {}", who, change.getKey(), describe(before.get(change.getKey()), change.getValue()));
        }
        RuleEngine.Report report = load(after, parsed, server, true);
        if (report.kept()) return result(id, false, "not_loaded");
        return result(id, true, "saved", String.valueOf(changes.size()), String.valueOf(report.rules()), String.valueOf(report.items()));
    }

    private static Payloads.Result result(String id, boolean ok, String key, String... args) {
        return new Payloads.Result(id, ok, key, List.of(args));
    }

    private static String trim(String text) {
        return text.length() > 2000 ? text.substring(0, 2000) : text;
    }

    static String describe(String before, String after) {
        Map<String, String> old = byId(before);
        Map<String, String> now = byId(after);
        List<String> added = new ArrayList<>();
        List<String> changed = new ArrayList<>();
        List<String> removed = new ArrayList<>();
        now.forEach((id, text) -> {
            if (!old.containsKey(id)) added.add(id);
            else if (!old.get(id).equals(text)) changed.add(id + " (" + old.get(id) + " > " + text + ")");
        });
        old.keySet().forEach(id -> {
            if (!now.containsKey(id)) removed.add(id);
        });
        return "added " + added + ", changed " + changed + ", removed " + removed;
    }

    private static Map<String, String> byId(String text) {
        Map<String, String> out = new LinkedHashMap<>();
        if (text == null || text.isEmpty()) return out;
        try {
            JsonObject root = JsonParser.parseString(text).getAsJsonObject();
            int index = 0;
            for (JsonElement rule : root.getAsJsonArray("rules")) {
                index++;
                JsonObject object = rule.getAsJsonObject();
                String id = object.has("id") ? object.get("id").getAsString() : "rule" + index;
                JsonElement change = object.get("change");
                out.put(id, change == null ? "" : change.toString());
            }
        } catch (RuntimeException ignored) {
            out.put("(unreadable)", text.length() + " characters");
        }
        return out;
    }

    public static void loggedOut(ServerPlayer player) {
        String prefix = player.getUUID() + "/";
        state().edits.keySet().removeIf(key -> key.startsWith(prefix));
        synchronized (Sync.class) {
            state().sentOriginals.remove(player.getUUID());
            state().sentRules.remove(player.getUUID());
        }
    }
}
