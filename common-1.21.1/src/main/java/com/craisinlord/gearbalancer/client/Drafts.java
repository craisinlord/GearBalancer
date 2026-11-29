package com.craisinlord.gearbalancer.client;

import com.craisinlord.gearbalancer.Common;
import com.craisinlord.gearbalancer.core.Csv;
import com.craisinlord.gearbalancer.core.Draft;
import com.craisinlord.gearbalancer.core.Entry;
import com.craisinlord.gearbalancer.core.Exchange;
import com.craisinlord.gearbalancer.core.Guns;
import com.craisinlord.gearbalancer.core.Judge;
import com.craisinlord.gearbalancer.core.Keys;
import com.craisinlord.gearbalancer.core.MobMath;
import com.craisinlord.gearbalancer.core.Once;
import com.craisinlord.gearbalancer.core.Preview;
import com.craisinlord.gearbalancer.core.Projectiles;
import com.craisinlord.gearbalancer.core.RuleMath;
import com.craisinlord.gearbalancer.core.Rules;
import com.craisinlord.gearbalancer.core.Sheet;
import com.craisinlord.gearbalancer.core.Slots;
import com.craisinlord.gearbalancer.core.Stat;
import com.craisinlord.gearbalancer.core.StatLine;
import com.craisinlord.gearbalancer.core.StatMath;
import com.craisinlord.gearbalancer.core.Tools;
import com.craisinlord.gearbalancer.rules.MobRules;
import com.craisinlord.gearbalancer.rules.RuleEngine;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.stream.Stream;
import net.minecraft.client.Minecraft;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;

public final class Drafts {
    public record Change(Entry entry, String column, Stat before, Stat after) { }
    public record Said(String key, Object... args) { }
    public record Imported(int rules, int files, List<String> skipped, List<String> renamed) { }

    public static final Map<String, String> FIELDS = Map.of(Keys.DURABILITY, Rules.MAX_DAMAGE, Keys.STACK, Rules.MAX_STACK_SIZE, Keys.FOOD,
            Rules.NUTRITION, Keys.SATURATION, Rules.SATURATION, Keys.FIRE, Rules.FIRE_RESISTANT);
    private static final Drafts INSTANCE = new Drafts();
    private static final Once BROKEN = new Once();

    private final Draft draft = new Draft();
    private final Catalog catalog = Catalog.get();
    private String loadedFrom;
    private volatile Path target;
    private int previewRevision = -1;
    private int previewCatalog = -1;
    private List<Entry> previewSource;
    private List<Entry> previewed = List.of();
    private Rules rules = Rules.empty();
    private int rulesRevision = -1;
    private Map<String, String> rulesFiles;
    private int countRevision = -1;
    private int countCatalog = -1;
    private int count;
    private List<Rules.Rule> builtFor;
    private List<List<RuleMath.Step>> built = List.of();
    private Preview.Index index = Preview.Index.of(List.of());
    private final Map<Entry, Rules.Facts> factsCache = new IdentityHashMap<>();
    private int factsCatalog = -1;

    private static final ExecutorService WRITER = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "Gear Balancer draft writer");
        thread.setDaemon(true);
        return thread;
    });
    private final AtomicReference<String> pending = new AtomicReference<>();

    private Drafts() {
    }

    public static Drafts get() { return INSTANCE; }
    public Draft draft() { return draft; }
    private static Path file() {
        Minecraft game = Minecraft.getInstance();
        if (game.hasSingleplayerServer() || game.getCurrentServer() == null) return Common.config().resolve("draft.json");
        return Common.config().resolve("drafts").resolve(game.getCurrentServer().ip.replaceAll("[^A-Za-z0-9._-]", "_") + ".json");
    }
    public static Map<String, String> files() { return SyncClient.local() ? RuleEngine.files() : SyncClient.files(); }
    public boolean allowed() { return SyncClient.canEdit() && catalog.viewed() == null; }
    public boolean changed() { return draft.changed() && catalog.viewed() == null; }

    public void open() {
        String saved = files().getOrDefault(Draft.FILE, "");
        Path wanted = file();
        if (!saved.equals(loadedFrom) || !wanted.equals(target)) {
            flush();
            target = wanted;
            draft.load(saved, Common.read(wanted));
            loadedFrom = saved;
        }
        rulesRevision = -1;
        previewRevision = -1;
        countRevision = -1;
    }

    private void persist() {
        if (target == null) target = file();
        if (pending.getAndSet(draft.state()) == null) WRITER.execute(this::writePending);
    }

    private synchronized void writePending() {
        String text = pending.getAndSet(null);
        Path file = target;
        if (text != null && file != null) Common.write(file, text);
    }

    public void release() {
        previewRevision = -1;
        previewCatalog = -1;
        previewSource = null;
        previewed = List.of();
        rules = Rules.empty();
        rulesRevision = -1;
        rulesFiles = null;
        countRevision = -1;
        countCatalog = -1;
        count = 0;
        builtFor = null;
        built = List.of();
        index = Preview.Index.of(List.of());
        factsCache.clear();
        factsCatalog = -1;
    }

    public void flush() {
        writePending();
    }

    public void undo() {
        if (draft.undo()) persist();
    }

    public void redo() {
        if (draft.redo()) persist();
    }

    public void remove(String id) {
        draft.remove(id);
        persist();
    }

    public void discard() {
        draft.discard();
        persist();
    }

    private Rules rules() {
        Map<String, String> remote = SyncClient.local() ? null : SyncClient.files();
        if (rulesRevision != draft.revision() || remote != rulesFiles) {
            Map<String, String> all = new TreeMap<>(files());
            all.put(Draft.FILE, draft.fileText());
            rules = Rules.read(all);
            rulesRevision = draft.revision();
            rulesFiles = remote;
        }
        return rules;
    }

    public List<Entry> all() {
        List<Rules.Rule> list = rules().rules;
        List<Entry> out = new ArrayList<>();
        for (Entry entry : catalog.entries()) {
            Entry shown = preview(entry, list);
            if (shown.original == null && !entry.ruleless.isEmpty()) {
                shown = entry.copy();
                shown.stats = entry.stats;
                shown.original = entry;
                shown.drafted = Set.of("rules");
            }
            out.add(shown);
        }
        return out;
    }

    public List<Entry> rows(List<Entry> source) {
        if (!changed()) return source;
        if (previewRevision == draft.revision() && previewCatalog == catalog.revision() && previewSource == source) return previewed;
        List<Rules.Rule> list = rules().rules;
        List<Entry> out = new ArrayList<>(source.size());
        for (Entry entry : source) out.add(preview(entry, list));
        previewed = out;
        previewSource = source;
        previewRevision = draft.revision();
        previewCatalog = catalog.revision();
        return out;
    }

    private Entry previewMob(Entry entry, List<Rules.Rule> list) {
        ResourceLocation id = ResourceLocation.tryParse(entry.id);
        EntityType<?> type = id == null ? null : BuiltInRegistries.ENTITY_TYPE.get(id);
        if (type == null) return entry;
        List<RuleMath.Step> steps = MobMath.steps(list, MobRules.facts(type, false));
        if (steps.isEmpty()) return entry;
        MobMath.Result result = MobMath.apply(entry.plain, null, steps);
        Entry out = entry.copy();
        result.bases().forEach(out.plain::put);
        for (MobMath.Modifier modifier : result.modifiers()) {
            double base = out.plain.getOrDefault(modifier.attribute(), 0.0);
            double next = switch (modifier.op()) {
                case ADD -> base + modifier.amount();
                case MULTIPLY_BASE -> base + entry.plain.getOrDefault(modifier.attribute(), 0.0) * modifier.amount();
                case MULTIPLY_TOTAL -> base * (1 + modifier.amount());
            };
            out.plain.put(modifier.attribute(), next);
        }
        Judge.apply(out, catalog.notes(), null);
        Set<String> drafted = new HashSet<>();
        for (String key : out.plain.keySet()) if (!StatMath.near(out.plain.get(key), entry.plain.getOrDefault(key, Double.NaN))) drafted.add(key);
        if (drafted.isEmpty()) return entry;
        out.drafted = drafted;
        out.original = entry;
        return out;
    }

    private Entry preview(Entry entry, List<Rules.Rule> list) {
        if (entry.liveKinds.contains("mob")) return previewMob(entry, list);
        try {
            Rules.Facts facts = cachedFacts(entry);
            List<RuleMath.Step> steps = Preview.steps(list, built(list), index, facts);
            if (steps.isEmpty() && entry.ruleless.isEmpty() && entry.rulelessPlain.isEmpty()) return entry;
            Entry out = Preview.apply(entry, steps, RuleEngine::base, entry.wornSlot);
            Judge.apply(out, catalog.notes(), catalog.viewed() == null ? catalog.worn() : null);
            Set<String> drafted = new HashSet<>();
            for (String key : out.stats.keySet()) {
                Stat now = out.stat(key);
                Stat before = entry.stat(key);
                if (now.known() != before.known() || now.known() && !StatMath.near(now.value(), before.value())) drafted.add(key);
            }
            for (String key : entry.stats.keySet()) if (!out.has(key)) drafted.add(key);
            if (!Objects.equals(out.tier, entry.tier)) drafted.add(Sheet.TIER);
            if (drafted.isEmpty()) return entry;
            out.drafted = drafted;
            out.original = entry;
            return out;
        } catch (RuntimeException broken) {
            if (BROKEN.first(entry.key())) Common.LOGGER.warn("Gear Balancer could not preview {}", entry.key(), broken);
            return entry;
        }
    }

    private String bulkId() {
        String base = "bulk_" + System.currentTimeMillis();
        Set<String> taken = new HashSet<>();
        for (JsonObject rule : draft.rules()) if (rule.has("id")) taken.add(rule.get("id").getAsString());
        String id = base;
        for (int count = 2; taken.contains(id); count++) id = base + "_" + count;
        return id;
    }

    private List<List<RuleMath.Step>> built(List<Rules.Rule> list) {
        if (builtFor != list) {
            built = Preview.build(list);
            index = Preview.Index.of(list);
            builtFor = list;
        }
        return built;
    }

    private Rules.Facts cachedFacts(Entry entry) {
        if (factsCatalog != catalog.revision()) {
            factsCache.clear();
            factsCatalog = catalog.revision();
        }
        return factsCache.computeIfAbsent(entry, Drafts::facts);
    }

    private static Rules.Facts facts(Entry entry) {
        ResourceLocation id = ResourceLocation.tryParse(entry.id);
        Item item = id == null ? null : BuiltInRegistries.ITEM.get(id);
        if (item == null) return new Rules.Facts(entry.id, entry.mod, entry.tags, Set.of(), Set.of());
        DataComponentMap components = RuleEngine.original(item);
        if (components == null) components = item.components();
        Set<String> ids = new HashSet<>();
        components.keySet().forEach(type -> {
            ResourceLocation key = BuiltInRegistries.DATA_COMPONENT_TYPE.getKey(type);
            if (key != null) ids.add(key.toString());
        });
        return new Rules.Facts(entry.id, entry.mod, entry.tags, RuleEngine.kinds(item, components, entry.tags), ids);
    }

    public List<Change> changes() {
        List<Change> out = new ArrayList<>();
        for (Entry entry : rows(catalog.entries())) {
            if (entry.drafted.isEmpty() || entry.original == null) continue;
            for (String key : entry.drafted) out.add(new Change(entry, key, entry.original.stat(key), entry.stat(key)));
        }
        return out;
    }

    public int changeCount() {
        if (countRevision != draft.revision() || countCatalog != catalog.revision()) {
            count = changes().size();
            countRevision = draft.revision();
            countCatalog = catalog.revision();
        }
        return count;
    }

    public static boolean editable(String column) {
        if (FIELDS.containsKey(column) || Projectiles.column(column)) return true;
        if (column.equals(Keys.DPS)) return false;
        return column.contains(":") && !Sheet.isText(column);
    }

    private static String curioSlot(Entry entry, String column) {
        if (entry.curios.isEmpty() || entry.after.stream().anyMatch(line -> line.attribute().equals(column))) return null;
        for (StatLine line : entry.curios) if (line.attribute().equals(column)) return line.slot();
        if (!entry.after.isEmpty()) return null;
        return entry.curios.get(0).slot();
    }

    public void clear(Entry entry, String column) {
        draft.remove(Draft.cellId(entry.id, column));
        persist();
    }

    public boolean cell(Entry entry, String column, double value) {
        JsonObject rule = keepOwnId(cellRule(entry, column, value));
        if (rule == null) return false;
        draft.put(rule);
        persist();
        return true;
    }

    public int cells(List<Entry> entries, String column, double value) {
        List<JsonObject> made = new ArrayList<>();
        Set<String> ids = new HashSet<>();
        for (Entry entry : entries) {
            if (entry.variant != 0 || !ids.add(entry.id)) continue;
            JsonObject rule = keepOwnId(cellRule(entry, column, value));
            if (rule != null) made.add(rule);
        }
        if (made.isEmpty()) return 0;
        draft.putAll(made);
        persist();
        return made.size();
    }

    public int added(List<Entry> entries, String attribute, double value, StatLine.Op operation, String modifier) {
        if (operation == StatLine.Op.ADD && modifier.isBlank()) return cells(entries, attribute, value);
        String column = operation == StatLine.Op.ADD ? attribute : Keys.percent(attribute);
        List<JsonObject> made = new ArrayList<>();
        Set<String> ids = new HashSet<>();
        for (Entry entry : entries) {
            if (entry.variant != 0 || !ids.add(entry.id)) continue;
            Entry live = entry.original != null ? entry.original : entry;
            String slot = RuleMath.slotFor(live.after, attribute, "auto", live.wornSlot);
            String own = modifier.isBlank() ? null : entries.size() > 1 ? modifier + "_" + slot.replace(':', '_') : modifier;
            made.add(Draft.attributeRule(Draft.cellId(entry.id, column), List.of(entry.id), attribute, Slots.REAL.contains(slot) ? slot : "auto", "set_shown", value, null, operation, own));
        }
        if (made.isEmpty()) return 0;
        draft.putAll(made);
        persist();
        return made.size();
    }

    // Typing over a cell keeps the modifier id the pack maker gave it
    private JsonObject keepOwnId(JsonObject rule) {
        if (rule == null || !rule.has("change") || !rule.get("change").isJsonObject()) return rule;
        String id = rule.get("id").getAsString();
        for (JsonObject old : draft.rules()) {
            if (!old.has("id") || !id.equals(old.get("id").getAsString()) || !old.has("change") || !old.get("change").isJsonObject()) continue;
            JsonObject was = old.getAsJsonObject("change");
            if (was.has("modifier_id")) rule.getAsJsonObject("change").add("modifier_id", was.get("modifier_id"));
        }
        return rule;
    }

    private static StatLine.Op percentOp(List<Entry> entries, String attribute) {
        boolean total = false;
        for (Entry entry : entries) {
            Entry live = entry.original != null ? entry.original : entry;
            for (StatLine line : live.after) {
                if (!line.attribute().equals(attribute)) continue;
                if (line.op() == StatLine.Op.MULTIPLY_BASE) return StatLine.Op.MULTIPLY_BASE;
                if (line.op() == StatLine.Op.MULTIPLY_TOTAL) total = true;
            }
        }
        return total ? StatLine.Op.MULTIPLY_TOTAL : StatLine.Op.MULTIPLY_BASE;
    }

    private static JsonObject cellRule(Entry entry, String column, double value) {
        String id = Draft.cellId(entry.id, column);
        if (Projectiles.column(column)) {
            Guns.Edit edit = Projectiles.edit(entry, column, "set", value);
            if (edit == null) return null;
            return Draft.fieldRule(id, List.of(entry.id), edit.field(), edit.op(), edit.value());
        }
        if (column.endsWith("%")) {
            if (entry.liveKinds.contains("mob")) return null;
            Entry live = entry.original != null ? entry.original : entry;
            String attribute = column.substring(0, column.length() - 1);
            String slot = RuleMath.slotFor(live.after, attribute, "auto", live.wornSlot);
            return Draft.attributeRule(id, List.of(entry.id), attribute, Slots.REAL.contains(slot) ? slot : "auto", "set_shown", value, null, percentOp(List.of(entry), attribute), null);
        }
        if (entry.liveKinds.contains("mob")) return Draft.mobRule(id, List.of(entry.id), column, "set_base", value);
        if (FIELDS.containsKey(column)) return Draft.fieldRule(id, List.of(entry.id), FIELDS.get(column), "set", value);
        Entry live = entry.original != null ? entry.original : entry;
        Map<String, Double> was = live.ruleless.isEmpty() && live.stat(column).known() ? Map.of(entry.id, live.stat(column).value()) : null;
        String curio = curioSlot(live, column);
        String slot = curio != null ? curio : RuleMath.slotFor(live.after, column, "auto", live.wornSlot);
        return Draft.attributeRule(id, List.of(entry.id), column, Slots.REAL.contains(slot) || curio != null ? slot : "auto", "set_shown", value, curio != null ? null : was);
    }

    public Said bulk(List<Entry> chosen, String column, String op, double value) {
        if (chosen.isEmpty() || !editable(column)) return null;
        Set<String> ids = new LinkedHashSet<>();
        Map<String, Double> was = new LinkedHashMap<>();
        for (Entry entry : chosen) {
            if (entry.variant != 0 || !ids.add(entry.id)) continue;
            Entry live = entry.original != null ? entry.original : entry;
            if (live.ruleless.isEmpty() && live.stat(column).known()) was.put(entry.id, live.stat(column).value());
        }
        if (ids.isEmpty()) return null;
        List<String> items = List.copyOf(ids);
        String id = bulkId();
        boolean mobs = chosen.stream().allMatch(entry -> entry.liveKinds.contains("mob"));
        if (!mobs && chosen.stream().anyMatch(entry -> entry.liveKinds.contains("mob"))) return new Said("edit.bulk.mixed");
        if (Projectiles.column(column)) return ranged(chosen, column, op, value, id);
        if (mobs) {
            if (op.equals("remove") || FIELDS.containsKey(column) || column.endsWith("%")) return null;
            String mobOp = switch (op) {
                case "set" -> "set_base";
                case "scale" -> "scale_base";
                default -> "offset_base";
            };
            draft.put(Draft.mobRule(id, items, column, mobOp, value));
        } else if (column.endsWith("%")) {
            if (op.equals("remove")) return null;
            String attribute = column.substring(0, column.length() - 1);
            String attributeOp = op.equals("set") ? "set_shown" : op.equals("scale") ? "scale_shown" : "add";
            draft.put(Draft.attributeRule(id, items, attribute, "auto", attributeOp, value, null, percentOp(chosen, attribute), null));
        } else if (FIELDS.containsKey(column)) {
            String fieldOp = switch (op) {
                case "scale" -> "multiply";
                case "add" -> "offset";
                default -> op;
            };
            if (FIELDS.get(column).equals(Rules.MAX_STACK_SIZE) && fieldOp.equals("remove")) return null;
            draft.put(Draft.fieldRule(id, items, FIELDS.get(column), fieldOp, value));
        } else {
            String attributeOp = switch (op) {
                case "set" -> "set_shown";
                case "scale" -> "scale_shown";
                default -> op;
            };
            String slot = "auto";
            List<String> curios = chosen.stream().map(entry -> curioSlot(entry.original != null ? entry.original : entry, column)).distinct().toList();
            if (!curios.contains(null)) slot = curios.size() == 1 ? curios.get(0) : "curio";
            draft.put(Draft.attributeRule(id, items, column, slot, attributeOp, value, attributeOp.endsWith("_shown") && slot.equals("auto") ? was : null));
        }
        persist();
        return new Said("edit.bulk.done", items.size());
    }

    private Said ranged(List<Entry> chosen, String column, String op, double value, String id) {
        Map<Guns.Edit, List<String>> groups = new LinkedHashMap<>();
        Set<String> seen = new HashSet<>();
        for (Entry entry : chosen) {
            if (entry.variant != 0 || !seen.add(entry.id) || op.equals("remove")) continue;
            Guns.Edit edit = Projectiles.edit(entry, column, op, value);
            if (edit != null) groups.computeIfAbsent(edit, key -> new ArrayList<>()).add(entry.id);
        }
        if (groups.isEmpty()) return new Said(Tools.column(column) ? "edit.tool.cannot" : chosen.stream().anyMatch(Guns::is) ? "edit.gun.cannot" : "edit.ranged.cannot");
        List<JsonObject> made = new ArrayList<>();
        int count = 0;
        for (Map.Entry<Guns.Edit, List<String>> group : groups.entrySet()) {
            Guns.Edit edit = group.getKey();
            made.add(Draft.fieldRule(groups.size() == 1 ? id : id + "_" + (made.size() + 1), group.getValue(), edit.field(), edit.op(), edit.value()));
            count += group.getValue().size();
        }
        draft.putAll(made);
        persist();
        return new Said("edit.bulk.done", count);
    }

    public Said rule(String id, String text) {
        JsonObject next;
        try {
            next = JsonParser.parseString(text).getAsJsonObject();
        } catch (RuntimeException broken) {
            return new Said("edit.rule.bad", broken.getMessage());
        }
        if (!next.has("id")) next.addProperty("id", id);
        Rules check = Rules.read(Map.of(Draft.FILE, Draft.text(List.of(next))));
        List<Rules.Problem> errors = check.problems.stream().filter(Rules.Problem::error).toList();
        List<Rules.Problem> registry = errors.isEmpty() ? RuleEngine.validate(Map.of(Draft.FILE, Draft.text(List.of(next)))).stream().filter(Rules.Problem::error).toList() : errors;
        if (!registry.isEmpty()) return new Said("edit.rule.bad", registry.get(0).message());
        if (id.isEmpty()) draft.put(next);
        else draft.replace(id, next);
        persist();
        return null;
    }

    public boolean worldChanging() {
        for (JsonObject rule : draft.rules()) if (rule.toString().contains("\"" + Rules.PLACED + "\"")) return true;
        return false;
    }

    public void save(Consumer<String> done) {
        Map<String, String> files = new HashMap<>();
        String text = draft.fileText();
        files.put(Draft.FILE, draft.rules().isEmpty() ? "" : text);
        SyncClient.requestEdit(files, result -> {
            if (result.ok()) {
                draft.saved();
                loadedFrom = draft.rules().isEmpty() ? "" : text;
                persist();
                catalog.invalidate();
                catalog.ensure();
            }
            done.accept(Component.translatable("gear_balancer.sync.result." + result.key(), result.args().toArray()).getString());
        });
    }

    public static List<Path> importable() {
        List<Path> out = new ArrayList<>();
        Path config = Common.config().getParent();
        for (Path folder : List.of(config.resolve("attributesetter"), Common.data().resolve("import"))) {
            if (!Files.isDirectory(folder)) continue;
            try (Stream<Path> walk = Files.walk(folder, 4)) {
                walk.filter(path -> path.toString().endsWith(".json") || path.toString().endsWith(".toml")).sorted().forEach(out::add);
            } catch (IOException broken) {
                Common.LOGGER.warn("Could not list {}", folder, broken);
            }
        }
        Path property = config.resolve("propertymodifier-common.toml");
        if (Files.exists(property)) out.add(property);
        return out;
    }

    public Imported importFiles(List<Path> files) {
        List<JsonObject> found = new ArrayList<>();
        List<String> skipped = new ArrayList<>();
        List<String> renamed = new ArrayList<>();
        for (Path file : files) {
            String text = Common.read(file);
            Exchange.Result result = file.toString().endsWith(".toml") ? Exchange.propertyModifier(text) : Exchange.attributeSetter(file.getFileName().toString(), text);
            for (JsonObject rule : result.rules()) {
                JsonObject kept = knownOnly(rule, file.getFileName().toString(), skipped);
                if (kept != null) found.add(kept);
            }
            for (String line : result.skipped()) skipped.add(file.getFileName() + ": " + line);
            for (String line : result.renamed()) renamed.add(file.getFileName() + ": " + line);
        }
        if (found.isEmpty() && skipped.isEmpty()) return null;
        draft.act(list -> {
            for (JsonObject rule : found) {
                list.removeIf(each -> each.has("id") && each.get("id").getAsString().equals(rule.get("id").getAsString()));
                list.add(rule);
            }
        });
        persist();
        return new Imported(found.size(), files.size(), skipped, renamed);
    }

    private static JsonObject knownOnly(JsonObject rule, String file, List<String> skipped) {
        JsonElement change = rule.get("change");
        List<JsonElement> all = new ArrayList<>();
        if (change.isJsonArray()) change.getAsJsonArray().forEach(all::add);
        else all.add(change);
        JsonArray keep = new JsonArray();
        for (JsonElement each : all) {
            JsonObject one = each.getAsJsonObject();
            String attribute = one.has("attribute") ? one.get("attribute").getAsString() : null;
            if (attribute != null && RuleEngine.holder(attribute) == null) skipped.add(file + ": " + rule.get("id").getAsString() + ": no attribute \"" + attribute + "\", left out");
            else keep.add(one);
        }
        if (keep.isEmpty()) return null;
        rule.add("change", keep.size() == 1 ? keep.get(0) : keep);
        return rule;
    }

    public void report(List<String> lines) {
        Common.write(Common.data().resolve("import-report.txt"), String.join(System.lineSeparator(), lines) + System.lineSeparator());
    }

    public boolean exportMarkdown(String title, Function<String, String> names) {
        String text = Exchange.markdown(title, rows(catalog.entries()), names, value -> Csv.number(Math.round(value * 100.0) / 100.0));
        return Common.write(Common.data().resolve("exports").resolve("patch-notes.md"), text);
    }

    public int exportAttributeSetter() {
        List<Exchange.AsFile> files = Exchange.attributeSetterExport(all(), "gear_balancer");
        Path folder = Common.data().resolve("exports").resolve("attributesetter");
        for (Exchange.AsFile file : files) Common.write(folder.resolve(file.name()), file.text());
        return files.size();
    }
}
