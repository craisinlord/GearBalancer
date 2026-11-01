package com.craisinlord.gearbalancer.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class CurioPreviewTest {
    private static double total(Entry entry, String attribute, String slot) {
        return entry.curios.stream().filter(line -> line.attribute().equals(attribute) && line.slot().equals(slot)).mapToDouble(StatLine::amount).sum();
    }

    @Test
    void curioRulesPreviewOnTheirSlot() {
        Entry ring = new Entry();
        ring.id = "a:ring";
        ring.mod = "a";
        ring.kinds.add("curio");
        ring.curios.add(new StatLine("curio:ring", Keys.ARMOR, StatLine.Op.ADD, 3, "a:ring_armor"));
        ring.curios.add(new StatLine("curio:charm", "curio", StatLine.Op.ADD, 0, "gear_balancer:slot"));
        Rules rules = Fixtures.rules("{\"id\":\"s\",\"select\":{\"items\":[\"a:ring\"]},\"change\":{\"attribute\":\"" + Keys.ARMOR + "\",\"slot\":\"curio:ring\",\"op\":\"set_shown\",\"value\":5}},"
                + "{\"id\":\"t\",\"select\":{\"items\":[\"a:ring\"]},\"change\":{\"attribute\":\"" + Keys.TOUGHNESS + "\",\"slot\":\"curio\",\"op\":\"add\",\"value\":1}}");
        assertTrue(rules.problems.stream().noneMatch(Rules.Problem::error), rules.problems.toString());
        Entry out = Fixtures.preview(ring, rules);
        assertEquals(5, total(out, Keys.ARMOR, "curio:ring"), 1e-9);
        assertEquals(1, total(out, Keys.TOUGHNESS, "curio:ring"), 1e-9);
        assertEquals(1, total(out, Keys.TOUGHNESS, "curio:charm"), 1e-9);
        assertEquals(0, total(out, Keys.ARMOR, "curio:charm"), 1e-9);
    }

    @Test
    void previewStartsFromRulelessCurios() {
        Entry ring = new Entry();
        ring.id = "a:ring";
        ring.mod = "a";
        ring.curios.add(new StatLine("curio:ring", Keys.ARMOR, StatLine.Op.ADD, 9, "a:ring_armor"));
        ring.rulelessCurios.add(new StatLine("curio:ring", Keys.ARMOR, StatLine.Op.ADD, 3, "a:ring_armor"));
        Entry out = Fixtures.preview(ring, Rules.empty());
        assertEquals(3, total(out, Keys.ARMOR, "curio:ring"), 1e-9);
    }
}
