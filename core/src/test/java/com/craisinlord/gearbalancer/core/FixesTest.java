package com.craisinlord.gearbalancer.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class FixesTest {
    private static Rules read(String text) {
        return Rules.read(Map.of("f.json", text));
    }

    @Test
    void limitRuleLeavesExplosionAlone() {
        Rules rules = read("{\"rules\":[{\"id\":\"l\",\"select\":{\"entity\":\"minecraft:creeper\"},\"change\":{\"field\":\"limit\",\"op\":\"set\",\"value\":10,\"group\":\"g\"}}]}");
        assertFalse(rules.hasErrors(), rules.problems.toString());
        List<RuleMath.Step> steps = MobMath.steps(rules.rules, new Rules.MobFacts("minecraft:creeper", "minecraft", Set.of(), "monster", true));
        assertEquals(1, steps.size());
        assertNull(MobMath.apply(Map.of(), 3.0, steps).explosion());
    }

    @Test
    void wrongTypeValueSkipsOnlyThatRule() {
        Rules rules = read("{\"rules\":[{\"id\":\"bad\",\"select\":{\"items\":[\"a:b\"]},\"change\":{\"attribute\":\"" + Keys.DAMAGE + "\",\"op\":\"add\",\"value\":1,\"amplifier\":{}}},"
                + "{\"id\":\"good\",\"select\":{\"items\":[\"a:b\"]},\"change\":{\"attribute\":\"" + Keys.DAMAGE + "\",\"op\":\"add\",\"value\":1}}]}");
        assertTrue(rules.hasErrors());
        assertEquals(1, rules.rules.size());
        assertEquals("good", rules.rules.get(0).id());
    }

    @Test
    void deepZoomTicksEnd() {
        Scale scale = new Scale(5, 15, false);
        for (int step = 0; step < 2000; step++) scale = scale.zoom(0.5, 0.8);
        assertTrue(scale.max() > scale.min());
        assertTrue(scale.ticks(6).size() < 100);
        assertTrue(new Scale(5, 5 + 1.0e-300, false).ticks(6).size() < 100);
    }

    @Test
    void regexRulesEqualAcrossReads() {
        String text = "{\"rules\":[{\"id\":\"r\",\"select\":{\"regex\":\".*_sword\"},\"change\":{\"field\":\"max_damage\",\"op\":\"set\",\"value\":3000}}]}";
        Rules one = read(text);
        Rules two = read(text);
        assertFalse(one.hasErrors(), one.problems.toString());
        assertEquals(one.rules, two.rules);
        assertEquals(one.rules.hashCode(), two.rules.hashCode());
    }

    @Test
    void stackExceptOnlyExcludesItsOwnItems() {
        Rules rules = read("{\"rules\":[{\"id\":\"e\",\"select\":{\"kind\":\"melee\",\"except\":{\"mod\":\"apo\",\"enchanted\":true}},\"change\":{\"attribute\":\"" + Keys.DAMAGE + "\",\"op\":\"add\",\"value\":1}}]}");
        assertFalse(rules.hasErrors(), rules.problems.toString());
        Rules.Select select = rules.rules.get(0).select();
        Rules.Facts plain = new Rules.Facts("a:sword", "a", Set.of(), Set.of("melee"), Set.of());
        Rules.Facts apo = new Rules.Facts("apo:sword", "apo", Set.of(), Set.of("melee"), Set.of());
        Rules.Select forPlain = select.forItem(plain);
        assertNull(forPlain.except());
        assertTrue(forPlain.testStack(Set.of(), true));
        assertSame(select, select.forItem(apo));
        assertFalse(select.forItem(apo).testStack(Set.of(), true));
    }

    @Test
    void indexedPreviewMatchesFullPreview() {
        String change = "\"change\":{\"attribute\":\"" + Keys.DAMAGE + "\",\"op\":\"add\",\"value\":1}";
        Rules rules = read("{\"rules\":[{\"id\":\"a\",\"select\":{\"items\":[\"a:sword\"]}," + change + "},{\"id\":\"b\",\"select\":{\"kind\":\"melee\"}," + change + "},"
                + "{\"id\":\"c\",\"select\":{\"items\":[\"a:sword\",\"a:axe\"]}," + change + "},{\"id\":\"d\",\"select\":{\"mod\":\"a\"}," + change + "}]}");
        assertFalse(rules.hasErrors(), rules.problems.toString());
        List<List<RuleMath.Step>> built = Preview.build(rules.rules);
        Preview.Index index = Preview.Index.of(rules.rules);
        for (String id : List.of("a:sword", "a:axe", "a:bow", "b:sword")) {
            Rules.Facts facts = new Rules.Facts(id, id.substring(0, 1), Set.of(), Set.of("melee"), Set.of());
            assertEquals(Preview.steps(rules.rules, facts), Preview.steps(rules.rules, built, index, facts), id);
        }
    }

    @Test
    void gzipSnapshotRoundTrips(@org.junit.jupiter.api.io.TempDir java.nio.file.Path folder) throws java.io.IOException {
        Snapshot snapshot = new Snapshot();
        snapshot.name = "key";
        Entry entry = new Entry();
        entry.id = "a:bow";
        entry.kinds.add("ranged");
        entry.plain.put(Bows.DAMAGE, 6.0);
        snapshot.entries.add(entry);
        java.nio.file.Path file = folder.resolve("cache").resolve("last-scan.json.gz");
        snapshot.saveGzip(file);
        Snapshot back = Snapshot.loadGzip(file);
        assertEquals("key", back.name);
        assertEquals(1, back.entries.size());
        assertEquals(Set.of("ranged"), back.entries.get(0).kinds);
        assertEquals(6.0, back.entries.get(0).plain.get(Bows.DAMAGE));
    }

    @Test
    void oddImportValuesAreSkipped() {
        Exchange.Result result = Exchange.attributeSetter("odd.json", "{\"a:sword\":[{\"attribute\":\"a:b\",\"value\":1,\"operation\":null},{\"attribute\":[\"x\"],\"value\":1}]}");
        assertTrue(result.rules().isEmpty());
        assertEquals(2, result.skipped().size(), result.skipped().toString());
        Exchange.Result fire = Exchange.propertyModifier("[items.fire_resistant]\n\"a:b\" = yes\n");
        assertTrue(fire.rules().isEmpty());
    }
    @Test
    void scalingAStatAnItemLacksLeavesItAlone() {
        Rules rules = read("{\"rules\":[{\"id\":\"s\",\"select\":{\"items\":[\"minecraft:arrow\"]},\"change\":["
                + "{\"field\":\"max_damage\",\"op\":\"multiply\",\"value\":2},{\"field\":\"max_damage\",\"op\":\"offset\",\"value\":50},"
                + "{\"field\":\"food.nutrition\",\"op\":\"multiply\",\"value\":2},{\"field\":\"food.saturation\",\"op\":\"offset\",\"value\":1},"
                + "{\"field\":\"max_stack_size\",\"op\":\"set\",\"value\":32}]}]}");
        assertFalse(rules.hasErrors(), rules.problems.toString());
        Entry arrow = new Entry();
        arrow.id = "minecraft:arrow";
        arrow.plain.put(Keys.STACK, 64.0);
        Entry out = Preview.apply(arrow, rules.rules, new Rules.Facts("minecraft:arrow", "minecraft", Set.of()), Fixtures::base, "");
        assertFalse(out.plain.containsKey(Keys.DURABILITY));
        assertFalse(out.plain.containsKey(Keys.FOOD));
        assertFalse(out.plain.containsKey(Keys.SATURATION));
        assertEquals(32.0, out.plain.get(Keys.STACK));
        Rules set = read("{\"rules\":[{\"id\":\"d\",\"select\":{\"items\":[\"minecraft:arrow\"]},\"change\":{\"field\":\"max_damage\",\"op\":\"set\",\"value\":10}}]}");
        Entry durable = Preview.apply(arrow, set.rules, new Rules.Facts("minecraft:arrow", "minecraft", Set.of()), Fixtures::base, "");
        assertFalse(durable.plain.containsKey(Keys.DURABILITY));
        assertEquals(64.0, durable.plain.get(Keys.STACK));
        Rules single = read("{\"rules\":[{\"id\":\"d\",\"select\":{\"items\":[\"minecraft:arrow\"]},\"change\":[{\"field\":\"max_stack_size\",\"op\":\"set\",\"value\":1},"
                + "{\"field\":\"max_damage\",\"op\":\"set\",\"value\":10}]}]}");
        Entry worn = Preview.apply(arrow, single.rules, new Rules.Facts("minecraft:arrow", "minecraft", Set.of()), Fixtures::base, "");
        assertEquals(10.0, worn.plain.get(Keys.DURABILITY));
        assertEquals(1.0, worn.plain.get(Keys.STACK));
    }
}
