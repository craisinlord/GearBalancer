package com.craisinlord.gearbalancer.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Stream;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

class ExchangeTest {
    private static final Path PACKS = Path.of("..", "handoff", "pack-files");

    @Test
    void attributeSetterEntriesMap() {
        String json = "{\"a:sword\":[{\"attribute\":\"" + Keys.DAMAGE + "\",\"value\":5,\"operation\":\"ADDITION\"},{\"attribute\":\"" + Keys.SPEED + "\",\"value\":0.1,\"operation\":\"MULTIPLY_BASE\"}],"
                + "\"a:ring\":[{\"attribute\":\"" + Keys.ARMOR + "\",\"value\":2,\"operation\":\"BASE\",\"slot\":\"curio:ring\"}],"
                + "\"#c:swords\":[{\"attribute\":\"" + Keys.DAMAGE + "\",\"value\":1,\"operation\":\"MULTIPLY_TOTAL\"}],"
                + "\"a:odd\":[{\"attribute\":\"" + Keys.DAMAGE + "\",\"value\":1,\"operation\":\"SQUARE\",\"extra\":1}]}";
        Exchange.Result result = Exchange.attributeSetter("weapons.json", json);
        assertEquals(3, result.rules().size());
        assertEquals(2, result.skipped().size(), result.skipped().toString());
        Rules rules = Rules.read(Map.of("x.json", Draft.text(result.rules())));
        assertFalse(rules.hasErrors(), rules.problems.toString());
        Rules.Rule ring = rules.rules.stream().filter(rule -> rule.id().contains("ring")).findFirst().orElseThrow();
        assertEquals("curio:ring", ring.changes().get(0).slot());
        assertEquals("set_raw", ring.changes().get(0).op());
        assertTrue(rules.rules.stream().anyMatch(rule -> rule.select().tags().contains("c:swords")));
    }

    @Test
    void oldApothicNameIsRenamed() {
        Exchange.Result result = Exchange.attributeSetter("old.json", "{\"a:sword\":[{\"attribute\":\"attributeslib:crit_chance\",\"value\":0.1}]}");
        Rules rules = Rules.read(Map.of("x.json", Draft.text(result.rules())));
        assertEquals("apothic_attributes:crit_chance", rules.rules.get(0).changes().get(0).attribute());
        assertEquals(1, result.renamed().size());
        assertTrue(result.skipped().isEmpty());
    }

    @Test
    void realAttributeSetterFilesImport() throws IOException {
        Assumptions.assumeTrue(Files.isDirectory(PACKS), "No pack files on this computer");
        int entries = 0;
        List<String> skipped = new ArrayList<>();
        Map<String, Integer> slots = new TreeMap<>();
        try (Stream<Path> files = Files.walk(PACKS)) {
            for (Path file : files.filter(path -> path.toString().replace('\\', '/').contains("attributesetter/item/") && path.toString().endsWith(".json")).toList()) {
                Exchange.Result result = Exchange.attributeSetter(file.getFileName().toString(), Files.readString(file));
                Rules parsed = Rules.read(Map.of("x.json", Draft.text(result.rules())));
                assertFalse(parsed.hasErrors(), file + " " + parsed.problems);
                for (Rules.Rule rule : parsed.rules) {
                    entries += rule.changes().size();
                    for (Rules.Change change : rule.changes()) if (!change.slot().equals("auto")) slots.merge(change.slot(), 1, Integer::sum);
                }
                skipped.addAll(result.skipped());
            }
        }
        assertEquals(1484, entries);
        assertEquals(Map.of("curio:spellbook", 20, "curio:bracelet", 17, "curio:body", 2, "chest", 9, "offhand", 4), slots);
        assertTrue(skipped.isEmpty(), skipped.toString());
    }

    @Test
    void realPropertyModifierFileImports() throws IOException {
        Path file = PACKS.resolve("integrated-mc").resolve("propertymodifier-common.toml");
        Assumptions.assumeTrue(Files.exists(file), "No pack files on this computer");
        Exchange.Result result = Exchange.propertyModifier(Files.readString(file));
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (JsonObject rule : result.rules()) {
            JsonObject change = rule.getAsJsonObject("change");
            String what = change.has("field") ? change.get("field").getAsString() : change.get("attribute").getAsString();
            counts.merge(what, 1, Integer::sum);
        }
        assertEquals(44, counts.get(Rules.MAX_DAMAGE));
        assertEquals(95, counts.get(Rules.FIRE_RESISTANT));
        assertEquals(45, counts.get(Keys.ARMOR));
        assertEquals(45, counts.get(Keys.TOUGHNESS));
        assertEquals(53, counts.get(Keys.KNOCKBACK_RESISTANCE));
        assertEquals(44, counts.get(Keys.DAMAGE));
        assertEquals(326, result.rules().size());
        assertTrue(result.skipped().stream().anyMatch(line -> line.contains("apotheosis:knowledge")), result.skipped().toString());
        Rules parsed = Rules.read(Map.of("pm.json", Draft.text(result.rules())));
        assertFalse(parsed.hasErrors(), parsed.problems.toString());
    }

    @Test
    void exportSplitsUnderTheLimit() {
        Map<String, JsonArray> byItem = new LinkedHashMap<>();
        for (int index = 0; index < 300; index++) {
            JsonArray list = new JsonArray();
            JsonObject entry = new JsonObject();
            entry.addProperty("attribute", Keys.DAMAGE);
            entry.addProperty("value", index);
            entry.addProperty("operation", "BASE");
            list.add(entry);
            byItem.put("pack:item_" + index, list);
        }
        List<Exchange.AsFile> files = Exchange.split(byItem, "gear_balancer");
        assertTrue(files.size() > 1);
        int items = 0;
        for (Exchange.AsFile file : files) {
            assertTrue(file.text().length() <= Exchange.AS_FILE_LIMIT, file.name() + " " + file.text().length());
            Exchange.Result back = Exchange.attributeSetter(file.name(), file.text());
            assertTrue(back.skipped().isEmpty());
            items += back.rules().size();
        }
        assertEquals(300, items);
    }

    @Test
    void markdownListsDraftChanges() {
        Entry before = new Entry();
        before.id = "a:sword";
        before.name = "Sword";
        before.stats.put(Keys.DAMAGE, new Stat(100, 100, Confidence.EXACT, List.of()));
        Entry after = before.copy();
        after.stats = new LinkedHashMap<>(Map.of(Keys.DAMAGE, new Stat(80, 80, Confidence.EXACT, List.of())));
        after.drafted = Set.of(Keys.DAMAGE);
        after.original = before;
        String text = Exchange.markdown("Patch", List.of(after), key -> "Damage", value -> Csv.number(value));
        assertTrue(text.contains("| Sword | Damage | 100 | 80 |"), text);
    }
}
