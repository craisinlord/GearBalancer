package com.craisinlord.gearbalancer.client;

import com.craisinlord.gearbalancer.Common;
import com.craisinlord.gearbalancer.Platform;
import com.craisinlord.gearbalancer.client.ui.BalanceScreen;
import com.craisinlord.gearbalancer.core.Entry;
import com.craisinlord.gearbalancer.core.Judge;
import com.craisinlord.gearbalancer.core.Notes;
import com.craisinlord.gearbalancer.core.Sheet;
import com.craisinlord.gearbalancer.core.Snapshot;
import com.craisinlord.gearbalancer.core.Worn;
import com.craisinlord.gearbalancer.rules.Hooks;
import com.craisinlord.gearbalancer.scan.MobScan;
import com.craisinlord.gearbalancer.scan.Scan;
import com.google.gson.JsonParseException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Function;
import java.util.stream.Stream;
import net.minecraft.SharedConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

public final class Catalog {
    public enum State {
        EMPTY,
        SCANNING,
        READY
    }

    public enum WornState {
        NONE,
        OLD,
        UNFINISHED,
        CURRENT
    }

    private static final Catalog INSTANCE = new Catalog();
    private static final ExecutorService DISK = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "Gear Balancer scan cache");
        thread.setDaemon(true);
        return thread;
    });

    private Scan scan;
    private State state = State.EMPTY;
    private List<Entry> live = List.of();
    private Map<String, ItemStack> stacks = Map.of();
    private final Map<String, ItemStack> fallbacks = new HashMap<>();
    private Map<String, Entry> byKey = Map.of();
    private int byKeyRevision = -1;
    private Map<String, Integer> classCounts = Map.of();
    private Map<String, Integer> modCounts = Map.of();
    private Set<String> statKeys = Set.of();
    private Notes notes = new Notes();
    private boolean notesLoaded;
    private Worn worn;
    private WornState wornState = WornState.NONE;
    private Snapshot viewed;
    private String lastSummary = "";
    private int revision;
    private boolean notesDirty;
    private List<Entry> mobs;
    private CompletableFuture<Snapshot> cached;
    private boolean checking;

    private Catalog() {
    }

    public static Catalog get() { return INSTANCE; }
    public State state() { return state; }
    public int progress() { return scan == null ? state == State.READY ? 100 : 0 : scan.progress(); }
    public int revision() { return revision; }
    public List<Entry> entries() { return viewed != null ? viewed.entries : live; }
    public List<Entry> live() { return live; }
    public Snapshot viewed() { return viewed; }
    public Set<String> statKeys() { return statKeys; }
    public WornState wornState() { return wornState; }
    public Worn worn() { return worn; }
    public String lastSummary() { return lastSummary; }
    public int sameClass(Entry entry) { return classCounts.getOrDefault(entry.itemClass, 1); }
    public int sameMod(Entry entry) { return modCounts.getOrDefault(entry.mod, 1); }
    public static Path snapshotFolder() { return Common.data().resolve("snapshots"); }
    public boolean checking() { return checking; }
    public boolean idle() { return scan == null; }
    private static Path cacheFile() { return Common.data().resolve("cache").resolve("last-scan.json.gz"); }

    public Notes notes() {
        if (!notesLoaded) loadNotes();
        return notes;
    }

    public Map<String, Entry> byKey() {
        if (byKeyRevision != revision) {
            Map<String, Entry> out = new HashMap<>();
            for (Entry entry : entries()) out.put(entry.key(), entry);
            byKey = out;
            byKeyRevision = revision;
        }
        return byKey;
    }

    public ItemStack stack(Entry entry) {
        ItemStack stack = stacks.get(entry.key());
        if (stack != null) return stack;
        return fallbacks.computeIfAbsent(entry.id, key -> {
            ResourceLocation id = ResourceLocation.tryParse(key);
            return id == null ? ItemStack.EMPTY : BuiltInRegistries.ITEM.getOptional(id).map(ItemStack::new).orElse(ItemStack.EMPTY);
        });
    }

    public void ensure() {
        if (state != State.EMPTY) return;
        String key = cacheKey();
        Path file = cacheFile();
        cached = CompletableFuture.supplyAsync(() -> {
            try {
                Snapshot snapshot = Snapshot.loadGzip(file);
                return key.equals(snapshot.name) ? snapshot : null;
            } catch (IOException | RuntimeException broken) {
                return null;
            }
        }, DISK);
        rescan();
    }

    private static String cacheKey() {
        Minecraft game = Minecraft.getInstance();
        String where = game.hasSingleplayerServer() || game.getCurrentServer() == null ? "local" : game.getCurrentServer().ip;
        return Snapshot.FORMAT + "|" + Platform.get().mods().getOrDefault(Common.ID, "") + "|" + Common.fingerprint() + "|" + where;
    }

    public void rescan() {
        Minecraft game = Minecraft.getInstance();
        if (game.level == null || game.player == null) return;
        checking = !live.isEmpty();
        mobs = null;
        scan = new Scan(game.level.enabledFeatures(), game.level.registryAccess(), true, game.player.canUseGameMasterBlocks() && game.options.operatorItemsTab().get());
        state = State.SCANNING;
        revision++;
        Hooks.set(Hooks.Kind.CLIENT_TICK, true);
    }

    public void release() {
        invalidate();
        viewed = null;
        statKeys = Set.of();
        byKey = Map.of();
        byKeyRevision = -1;
        classCounts = Map.of();
        modCounts = Map.of();
        worn = null;
        wornState = WornState.NONE;
        if (!notesDirty) {
            notes = new Notes();
            notesLoaded = false;
        }
    }

    public void invalidate() {
        scan = null;
        mobs = null;
        cached = null;
        checking = false;
        live = List.of();
        stacks = Map.of();
        fallbacks.clear();
        state = State.EMPTY;
        if (viewed == null) statKeys = Set.of();
        revision++;
    }

    public void tick() {
        if (scan == null) return;
        Minecraft game = Minecraft.getInstance();
        if (game.level == null || game.player == null) {
            invalidate();
            return;
        }
        if (!(game.screen instanceof BalanceScreen)) return;
        if (cached != null && cached.isDone()) {
            Snapshot found = cached.getNow(null);
            cached = null;
            if (found != null && live.isEmpty()) {
                install(found.entries, Map.of());
                checking = true;
                rejudge();
                return;
            }
        }
        if (!scan.done()) {
            scan.slice(game.player);
            return;
        }
        if (mobs == null) {
            lastSummary = scan.summary();
            Common.LOGGER.info("Gear Balancer scan finished\n{}", lastSummary);
            mobs = MobScan.entries(scan.stacks);
            return;
        }
        List<Entry> all = new ArrayList<>(scan.found);
        all.addAll(mobs);
        mobs = null;
        publish(all, scan.stacks);
        scan = null;
        saveCache();
    }

    private void saveCache() {
        Snapshot snapshot = new Snapshot();
        snapshot.name = cacheKey();
        snapshot.created = Instant.now().toString();
        snapshot.entries = live;
        Path file = cacheFile();
        DISK.execute(() -> {
            try {
                snapshot.saveGzip(file);
            } catch (IOException | RuntimeException broken) {
                Common.LOGGER.warn("Could not save the scan cache", broken);
            }
        });
    }

    public void publish(List<Entry> entries, Map<String, ItemStack> itemStacks) {
        install(entries, itemStacks);
        state = State.READY;
        checking = false;
        cached = null;
        rejudge();
    }

    private void install(List<Entry> entries, Map<String, ItemStack> itemStacks) {
        live = List.copyOf(entries);
        stacks = new HashMap<>(itemStacks);
        fallbacks.clear();
        Map<String, Integer> classes = new HashMap<>();
        Map<String, Integer> mods = new HashMap<>();
        for (Entry entry : live) {
            classes.merge(entry.itemClass, 1, Integer::sum);
            mods.merge(entry.mod, 1, Integer::sum);
        }
        classCounts = classes;
        modCounts = mods;
        loadWorn();
    }

    public void rejudge() {
        Notes current = notes();
        for (Entry entry : live) Judge.apply(entry, current, worn);
        if (viewed != null) for (Entry entry : viewed.entries) Judge.apply(entry, current, null);
        statKeys = Sheet.statKeys(entries());
        revision++;
    }

    public void rejudge(Entry changed) {
        Judge.apply(changed, notes(), viewed == null ? worn : null);
        revision++;
    }

    private void loadNotes() {
        notesLoaded = true;
        try {
            notes = Notes.read(Common.read(Common.config().resolve("notes.json")));
        } catch (JsonParseException broken) {
            Common.LOGGER.error("notes.json is not valid, so it was set aside as notes.json.broken", broken);
            setAside();
            notes = new Notes();
        }
    }

    private static void setAside() {
        try {
            Files.move(Common.config().resolve("notes.json"), Common.config().resolve("notes.json.broken"), StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException broken) {
            Common.LOGGER.error("Could not set notes.json aside", broken);
        }
    }

    public void saveNotes() {
        notesDirty = false;
        Common.write(Common.config().resolve("notes.json"), notes().write());
    }

    public void noteText(String id) {
        Notes current = notes();
        for (Entry entry : live) if (entry.id.equals(id)) entry.note = current.text(entry);
        notesDirty = true;
    }

    public void flushNotes() {
        if (notesDirty) saveNotes();
    }

    public void loadWorn() {
        worn = read("worn.json");
        wornState = worn == null ? WornState.NONE : WornState.CURRENT;
        Worn unfinished = worn != null && worn.fingerprint.equals(Common.fingerprint()) ? null : read("worn-partial.json");
        if (unfinished != null && unfinished.fingerprint.equals(Common.fingerprint())) {
            worn = unfinished;
            wornState = WornState.UNFINISHED;
        } else if (worn != null && !worn.fingerprint.equals(Common.fingerprint())) {
            wornState = WornState.OLD;
        }
    }

    private static Worn read(String name) {
        String text = Common.read(Common.data().resolve(name));
        if (text.isBlank()) return null;
        try {
            return Worn.read(text);
        } catch (JsonParseException broken) {
            Common.LOGGER.warn("Could not read {}", name, broken);
            return null;
        }
    }

    public Path saveSnapshot(String name) throws IOException {
        Snapshot snapshot = new Snapshot();
        snapshot.name = name;
        snapshot.created = Instant.now().toString();
        snapshot.minecraft = SharedConstants.getCurrentVersion().getName();
        snapshot.mods = new TreeMap<>(Platform.get().mods());
        snapshot.entries = new ArrayList<>(live);
        String file = name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9._-]+", "_").replaceAll("^[._]+", "");
        if (file.isEmpty()) file = "snapshot";
        Path path = snapshotFolder().resolve(file + ".json");
        snapshot.save(path);
        return path;
    }

    public static List<Path> snapshots() {
        Path folder = snapshotFolder();
        if (!Files.isDirectory(folder)) return List.of();
        try (Stream<Path> files = Files.list(folder)) {
            return files.filter(file -> file.getFileName().toString().endsWith(".json")).sorted().toList();
        } catch (IOException broken) {
            Common.LOGGER.warn("Could not list {}", folder, broken);
            return List.of();
        }
    }

    public void view(Snapshot snapshot) {
        viewed = snapshot;
        rejudge();
    }

    public static Map<String, Integer> count(List<Entry> entries, Function<Entry, ? extends Iterable<String>> values) {
        Map<String, Integer> out = new TreeMap<>();
        for (Entry entry : entries) {
            Set<String> seen = new HashSet<>();
            for (String value : values.apply(entry)) if (seen.add(value)) out.merge(value, 1, Integer::sum);
        }
        return out;
    }
}
