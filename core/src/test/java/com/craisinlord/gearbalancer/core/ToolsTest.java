package com.craisinlord.gearbalancer.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class ToolsTest {
    private static Rules rules(String field, String op, double value) {
        return Rules.read(Map.of(Draft.FILE, Draft.text(List.of(Draft.fieldRule("r", List.of("a:pick"), field, op, value)))));
    }

    private static Entry pickaxe() {
        Entry entry = new Entry();
        entry.id = "a:pick";
        entry.kinds.add("tool");
        entry.tier = "iron";
        entry.plain.putAll(Map.of(Keys.MINE_STONE, 6.0, Keys.MINE_LOG, 1.0, Keys.MINE_DIRT, 1.0));
        return entry;
    }

    private static Entry read(List<Rules.Change> changes) {
        Entry entry = pickaxe();
        Tools.read(entry, changes);
        Judge.apply(entry, new Notes(), null);
        return entry;
    }

    @Test
    void savedSpeedEditScalesOnlyMatchingBlocks() {
        Entry entry = read(rules(Tools.SPEED, "set", 9).rules.get(0).changes());
        assertEquals(9, entry.stat(Keys.MINE_STONE).value(), 1.0e-9);
        assertEquals(1, entry.stat(Keys.MINE_LOG).value(), 1.0e-9);
        assertEquals(6, entry.barePlain(Keys.MINE_STONE), 1.0e-9);
    }

    @Test
    void savedTierEditRenamesTheTier() {
        Entry entry = read(rules(Tools.TIER, "set", 3).rules.get(0).changes());
        assertEquals("diamond", entry.tier);
        assertEquals("iron", entry.bareTier());
    }

    @Test
    void tierNeedsAKnownLevel() {
        assertTrue(rules(Tools.TIER, "set", 5).hasErrors());
        assertTrue(rules(Tools.TIER, "set", 1.5).hasErrors());
        assertTrue(rules(Tools.TIER, "multiply", 2).hasErrors());
        assertEquals(List.of(), rules(Tools.TIER, "set", 4).problems);
        assertEquals(2, Tools.level("Iron"));
        assertEquals(0, Tools.level("wood"));
        assertEquals(4, Tools.level("4"));
        assertEquals(-1, Tools.level("gold"));
    }

    @Test
    void previewMatchesTheSavedRead() {
        Entry bare = read(List.of());
        Rules speed = rules(Tools.SPEED, "multiply", 1.5);
        Entry shown = Preview.apply(bare, speed.rules, new Rules.Facts("a:pick", "a", Set.of(), Set.of("tool"), Set.of()), name -> 0, "");
        Judge.apply(shown, new Notes(), null);
        assertEquals(9, shown.stat(Keys.MINE_STONE).value(), 1.0e-9);
        Rules tier = rules(Tools.TIER, "set", 0);
        Entry lower = Preview.apply(bare, tier.rules, new Rules.Facts("a:pick", "a", Set.of(), Set.of("tool"), Set.of()), name -> 0, "");
        assertEquals("wooden", lower.tier);
        Entry back = Preview.apply(read(tier.rules.get(0).changes()), List.of(), name -> 0, "");
        assertEquals("iron", back.tier);
    }

    @Test
    void cellsMapToToolFields() {
        Entry entry = read(List.of());
        assertEquals(new Guns.Edit(Tools.SPEED, "set", 12), Projectiles.edit(entry, Keys.MINE_STONE, "set", 12));
        assertNull(Projectiles.edit(entry, Keys.MINE_LOG, "set", 12));
        assertEquals(new Guns.Edit(Tools.TIER, "set", 3), Projectiles.edit(entry, Sheet.TIER, "set", 3));
        assertNull(Projectiles.edit(entry, Sheet.TIER, "scale", 2));
        assertTrue(Projectiles.column(Keys.MINE_DIRT) && Projectiles.column(Sheet.TIER));
        Entry sword = new Entry();
        sword.id = "a:sword";
        assertNull(Projectiles.field(sword, Sheet.TIER));
    }

    @Test
    void efficiencyKeepsItsShare() {
        assertEquals(1, Tools.scaled(1, 2, 26), 0);
        assertEquals(2, Tools.scaled(8, 2, 0), 1.0e-12);
        assertEquals((16 + 26) / 34.0, Tools.scaled(8, 2, 26), 1.0e-12);
    }

    @Test
    void correctionMatchesTheOldHookWhenNothingIsPatched() {
        for (double bonus : new double[] {0, 5, 26}) {
            assertEquals(Tools.scaled(8, 2, bonus), Tools.corrected(8, 8, 2, bonus), 1.0e-12);
            assertEquals(Tools.scaled(6, 0.5, bonus), Tools.corrected(6, 6, 0.5, bonus), 1.0e-12);
        }
        assertEquals(1, Tools.corrected(1, 1, 2, 26), 0);
    }

    @Test
    void patchedItemNeedsNoCorrection() {
        assertEquals(1, Tools.corrected(6, 12, 2, 0), 1.0e-12);
        assertEquals(1, Tools.corrected(6, 12, 2, 5), 1.0e-12);
    }

    @Test
    void patchedBelowOneStillGetsEfficiency() {
        double speed = 0.6;
        assertEquals((0.6 + 5) / 0.6, Tools.corrected(6, speed, 0.1, 5), 1.0e-9);
        assertEquals(Tools.scaled(6, 0.1, 5) * (6 + 5), speed * Tools.corrected(6, speed, 0.1, 5), 1.0e-9);
    }
}
