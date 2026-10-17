package com.craisinlord.gearbalancer.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import org.junit.jupiter.api.Test;

class RemoverRulesTest {
    private static final Map<String, Set<String>> TAGS = Map.of(
            "c:gems", Set.of("a:ruby", "b:sapphire"),
            "a:tools", Set.of("a:pick"));

    private static Predicate<String> tagsOf(String id) {
        return tag -> TAGS.getOrDefault(tag, Set.of()).contains(id);
    }

    private static boolean gone(RemoverRules rules, String id) {
        return rules.test(id, tagsOf(id));
    }

    @Test
    void blacklistTakesIdsAndTags() {
        RemoverRules rules = new RemoverRules();
        rules.blacklist("{\"blacklistedItems\": [\"a:sword\", \"#c:gems\"]}");
        assertTrue(gone(rules, "a:sword"));
        assertTrue(gone(rules, "a:ruby"));
        assertTrue(gone(rules, "b:sapphire"));
        assertFalse(gone(rules, "a:pick"));
        assertEquals(Set.of("c:gems"), rules.tags());
    }

    @Test
    void ruleFilesTakeTagsPatternsAndMods() {
        RemoverRules rules = new RemoverRules();
        rules.rules("""
                [
                  {"action": "remove", "items": ["#a:tools"]},
                  {"action": "remove", "tags": ["c:gems"]},
                  {"action": "remove", "pattern": "/x:.*_sword/"},
                  {"action": "remove", "patterns": ["y:old_.*"]},
                  {"action": "remove", "mod": "z"}
                ]
                """);
        assertTrue(gone(rules, "a:pick"));
        assertTrue(gone(rules, "a:ruby"));
        assertTrue(gone(rules, "x:iron_sword"));
        assertFalse(gone(rules, "x:iron_sword_case"));
        assertTrue(gone(rules, "y:old_helmet"));
        assertTrue(gone(rules, "z:anything"));
        assertFalse(gone(rules, "a:sword"));
    }

    @Test
    void modWithPickersNeedsBoth() {
        RemoverRules rules = new RemoverRules();
        rules.rules("[{\"action\": \"remove\", \"mod\": [\"a\"], \"pattern\": \"a:.*_sword\"}]");
        assertTrue(gone(rules, "a:gold_sword"));
        assertFalse(gone(rules, "b:gold_sword"));
        assertFalse(gone(rules, "a:gold_axe"));
    }

    @Test
    void notKeepsItems() {
        RemoverRules rules = new RemoverRules();
        rules.rules("[{\"action\": \"remove\", \"mod\": \"a\", \"not\": {\"items\": [\"a:keep\", \"#c:gems\"]}}]");
        assertTrue(gone(rules, "a:sword"));
        assertFalse(gone(rules, "a:keep"));
        assertFalse(gone(rules, "a:ruby"));
        assertEquals(Set.of("c:gems"), rules.tags());
    }

    @Test
    void onlyPlainRemovalsCount() {
        RemoverRules rules = new RemoverRules();
        rules.rules("""
                [
                  {"action": "remove_trade", "items": ["a:one"]},
                  {"actions": ["remove_loot", "REMOVE"], "items": ["a:two"]},
                  {"action": "remove", "items": ["a:three"], "dimensions": ["minecraft:the_nether"]},
                  {"action": "remove", "items": ["a:four"], "nbt": ["[damage=0]"]},
                  {"items": ["a:five"]},
                  {"action": "remove", "items": ["a:six"], "replaceWith": "a:seven"}
                ]
                """);
        assertFalse(gone(rules, "a:one"));
        assertTrue(gone(rules, "a:two"));
        assertFalse(gone(rules, "a:three"));
        assertFalse(gone(rules, "a:four"));
        assertTrue(gone(rules, "a:five"));
        assertTrue(gone(rules, "a:six"));
    }

    @Test
    void badPatternsAreSkipped() {
        RemoverRules rules = new RemoverRules();
        rules.rules("{\"action\": \"remove\", \"patterns\": [\"/a:[/\", \"a:ok\"]}");
        assertTrue(gone(rules, "a:ok"));
        assertFalse(gone(rules, "a:["));
        assertEquals(1, rules.problems().size());
        assertTrue(rules.problems().get(0).contains("/a:[/"));
    }
}
