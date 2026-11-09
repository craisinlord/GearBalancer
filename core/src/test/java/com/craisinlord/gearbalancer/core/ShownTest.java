package com.craisinlord.gearbalancer.core;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import org.junit.jupiter.api.Test;

class ShownTest {
    private static final String CRIT = "apothic_attributes:crit_chance";

    private static List<StatLine> apply(List<StatLine> lines, String change) {
        Rules rules = Fixtures.rules("{\"id\":\"r\",\"select\":{\"items\":[\"a:b\"]},\"change\":" + change + "}");
        return RuleMath.apply(lines, RuleMath.steps(rules.rules.get(0)), attribute -> attribute.equals(CRIT) ? 0.05 : attribute.equals(Keys.DAMAGE) ? 1 : 0, "mainhand", "a:b", null);
    }

    private static Entry judged(List<StatLine> lines) {
        Entry entry = new Entry();
        entry.id = "a:b";
        entry.kinds.add("melee");
        entry.after.addAll(lines);
        entry.bases.put(Keys.DAMAGE, 1.0);
        Judge.apply(entry, new Notes(), null);
        return entry;
    }

    @Test
    void setShownMatchesTheTableWhenThePlayerHasABase() {
        List<StatLine> out = apply(List.of(), "{\"attribute\":\"" + CRIT + "\",\"slot\":\"mainhand\",\"op\":\"set_shown\",\"value\":0.25}");
        assertEquals(0.25, judged(out).stat(CRIT).value(), 1e-9);
    }

    @Test
    void setShownSetsTheAddsWhenThereAreMultipliers() {
        List<StatLine> lines = List.of(new StatLine("mainhand", Keys.ARMOR, StatLine.Op.ADD, 4, "a:add"), new StatLine("mainhand", Keys.ARMOR, StatLine.Op.MULTIPLY_BASE, 0.5, "a:mul"));
        List<StatLine> out = apply(lines, "{\"attribute\":\"" + Keys.ARMOR + "\",\"slot\":\"mainhand\",\"op\":\"set_shown\",\"value\":10}");
        Entry entry = judged(out);
        assertEquals(10, entry.stat(Keys.ARMOR).value(), 1e-9);
        assertEquals(0.5, entry.stat(Keys.percent(Keys.ARMOR)).value(), 1e-9);
        assertEquals(20, judged(apply(lines, "{\"attribute\":\"" + Keys.ARMOR + "\",\"slot\":\"mainhand\",\"op\":\"scale_shown\",\"value\":5}")).stat(Keys.ARMOR).value(), 1e-9);
    }

    @Test
    void damageStillCountsThePlayerBase() {
        List<StatLine> out = apply(List.of(new StatLine("mainhand", Keys.DAMAGE, StatLine.Op.ADD, 5, "a:dmg")), "{\"attribute\":\"" + Keys.DAMAGE + "\",\"op\":\"set_shown\",\"value\":10}");
        assertEquals(10, judged(out).stat(Keys.DAMAGE).value(), 1e-9);
    }
}
