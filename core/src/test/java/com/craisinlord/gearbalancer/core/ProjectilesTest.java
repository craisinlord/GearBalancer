package com.craisinlord.gearbalancer.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class ProjectilesTest {
    private static List<Rules.Change> changes(String item, String field, String op, double value) {
        Rules rules = Rules.read(Map.of(Draft.FILE, Draft.text(List.of(Draft.fieldRule("r", List.of(item), field, op, value)))));
        assertEquals(List.of(), rules.problems);
        return rules.rules.get(0).changes();
    }

    private static Entry judged(Map<String, Double> plain, Map<String, Double> ruleless) {
        Entry entry = new Entry();
        entry.id = "a:thing";
        entry.plain.putAll(plain);
        entry.rulelessPlain.putAll(ruleless);
        Judge.apply(entry, new Notes(), null);
        return entry;
    }

    private static Entry read(Map<String, Double> values, List<Rules.Change> changes) {
        Map<String, Double> plain = new HashMap<>(values);
        Map<String, Double> ruleless = new HashMap<>();
        Projectiles.read(plain, ruleless, changes);
        return judged(plain, ruleless);
    }

    @Test
    void savedArrowEditChangesTheRow() {
        Entry arrow = read(Map.of(Bows.ARROW_ITEM, 2.0), changes("a:arrow", Projectiles.ARROW, "set", 3));
        assertEquals(3, arrow.plain.get(Bows.ARROW_ITEM), 1.0e-9);
        assertEquals(2, arrow.barePlain(Bows.ARROW_ITEM), 1.0e-9);
        assertEquals(9, arrow.stat(Keys.RANGED).value(), 1.0e-9);
    }

    @Test
    void savedBowEditScalesFullDraw() {
        Entry bow = read(Bows.bowSpeed(Bows.BOW_SPEED, Bows.BOW_DRAW), changes("a:bow", Projectiles.BOW, "set", 10));
        assertEquals(10, bow.stat(Keys.RANGED).value(), 1.0e-9);
        assertEquals(10, bow.stat(Keys.DPS).value(), 1.0e-9);
        Entry fixed = read(Bows.bow(60, Bows.BOW_DRAW), changes("a:bow", Projectiles.BOW, "multiply", 0.5));
        assertEquals(30, fixed.stat(Keys.RANGED).value(), 1.0e-9);
        Entry plain = read(Bows.bowSpeed(Bows.BOW_SPEED, Bows.BOW_DRAW), List.of());
        assertEquals(6, plain.stat(Keys.RANGED).value(), 1.0e-9);
        assertEquals(1, plain.plain.get(Bows.SCALE), 1.0e-9);
    }

    @Test
    void typedNumbersComeBackWhole() {
        for (int typed = 1; typed <= 200; typed++) {
            Entry bow = read(Bows.bowSpeed(Bows.BOW_SPEED, Bows.BOW_DRAW), changes("a:bow", Projectiles.BOW, "set", typed));
            assertEquals(typed, bow.stat(Keys.RANGED).value(), 1.0e-9, "bow " + typed);
            Guns.Edit edit = Projectiles.edit(read(Map.of(Bows.ARROW_ITEM, 2.0), List.of()), Keys.RANGED, "set", typed);
            Entry arrow = read(Map.of(Bows.ARROW_ITEM, 2.0), changes("a:arrow", edit.field(), edit.op(), edit.value()));
            assertEquals(typed, arrow.stat(Keys.RANGED).value(), 1.0e-9, "arrow " + typed);
        }
    }

    @Test
    void bowCellUsesTheChosenArrow() {
        try {
            Bows.choose(10);
            Entry bow = read(Bows.bowSpeed(Bows.BOW_SPEED, Bows.BOW_DRAW), List.of());
            assertEquals(30, bow.stat(Keys.RANGED).value(), 1.0e-9);
            Guns.Edit edit = Projectiles.edit(bow, Keys.RANGED, "set", 40);
            assertEquals(Projectiles.BOW, edit.field());
            assertEquals(8, edit.value(), 1.0e-9);
            Entry after = read(Bows.bowSpeed(Bows.BOW_SPEED, Bows.BOW_DRAW), changes("a:bow", edit.field(), edit.op(), edit.value()));
            assertEquals(40, after.stat(Keys.RANGED).value(), 1.0e-9);
        } finally {
            Bows.choose(Bows.ARROW_BASE);
        }
    }

    @Test
    void previewMatchesTheSavedRead() {
        Map<String, Double> values = Bows.bowSpeed(Bows.BOW_SPEED, Bows.BOW_DRAW);
        Entry bare = read(values, List.of());
        Rules rules = Rules.read(Map.of(Draft.FILE, Draft.text(List.of(Draft.fieldRule("r", List.of("a:thing"), Projectiles.BOW, "set", 12)))));
        Entry shown = Preview.apply(bare, rules.rules, new Rules.Facts("a:thing", "a", java.util.Set.of()), name -> 0, "");
        Judge.apply(shown, new Notes(), null);
        assertEquals(12, shown.stat(Keys.RANGED).value(), 1.0e-9);
        Entry trident = judged(Map.of(Bows.TRIDENT, 8.0), Map.of(Bows.TRIDENT, 8.0));
        assertEquals(8, trident.stat(Keys.RANGED).value(), 1.0e-9);
        Rules more = Rules.read(Map.of(Draft.FILE, Draft.text(List.of(Draft.fieldRule("t", List.of("a:thing"), Projectiles.TRIDENT, "offset", 4)))));
        Entry thrown = Preview.apply(trident, more.rules, new Rules.Facts("a:thing", "a", java.util.Set.of()), name -> 0, "");
        Judge.apply(thrown, new Notes(), null);
        assertEquals(12, thrown.stat(Keys.RANGED).value(), 1.0e-9);
    }

    @Test
    void onlyRangedDamageMapsToAField() {
        Entry bow = read(Bows.bowSpeed(Bows.BOW_SPEED, Bows.BOW_DRAW), List.of());
        assertNull(Projectiles.field(bow, Guns.SHOTS));
        assertNull(Projectiles.field(judged(Map.of(), Map.of()), Keys.RANGED));
        assertEquals(Projectiles.TRIDENT, Projectiles.field(judged(Map.of(Bows.TRIDENT, 8.0), Map.of()), Keys.RANGED));
        assertEquals(new Guns.Edit(Projectiles.TRIDENT, "multiply", 2), Projectiles.edit(judged(Map.of(Bows.TRIDENT, 8.0), Map.of()), Keys.RANGED, "scale", 2));
        assertEquals(new Guns.Edit(Projectiles.ARROW, "offset", 1), Projectiles.edit(judged(Map.of(Bows.ARROW_ITEM, 2.0), Map.of()), Keys.RANGED, "add", 3));
    }

    @Test
    void factorsAndShave() {
        assertEquals(1, Projectiles.factor(2, List.of(), Projectiles.ARROW), 1.0e-12);
        assertEquals(1.5, Projectiles.factor(2, changes("a:arrow", Projectiles.ARROW, "set", 3), Projectiles.ARROW), 1.0e-12);
        assertEquals(1, Projectiles.shave(1), 0);
        assertEquals(0, Projectiles.apply(5, changes("a:arrow", Projectiles.ARROW, "offset", -9), Projectiles.ARROW), 1.0e-12);
    }
}
