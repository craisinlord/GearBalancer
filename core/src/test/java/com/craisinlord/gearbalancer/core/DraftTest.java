package com.craisinlord.gearbalancer.core;

import static com.craisinlord.gearbalancer.core.Fixtures.sword;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class DraftTest {
    private static Entry preview(Entry entry, Draft draft) {
        Rules rules = Rules.read(Map.of(Draft.FILE, draft.fileText()));
        assertFalse(rules.hasErrors(), rules.problems.toString());
        Entry out = Fixtures.preview(entry, rules);
        Judge.apply(out, new Notes(), null);
        return out;
    }

    @Test
    void jobAScalesFiveToolsAndUndoes() {
        Map<String, Double> damages = Map.of("antarchy:ultimate_sword", 100.0, "antarchy:ultimate_axe", 380.0 / 3, "antarchy:ultimate_pickaxe", 220.0 / 3,
                "antarchy:ultimate_shovel", 80.0, "antarchy:ultimate_hoe", 80.0 / 3);
        Map<String, Double> expected = Map.of("antarchy:ultimate_sword", 80.0, "antarchy:ultimate_axe", 101.3, "antarchy:ultimate_pickaxe", 58.7,
                "antarchy:ultimate_shovel", 64.0, "antarchy:ultimate_hoe", 21.3);
        Draft draft = new Draft();
        draft.load("", "");
        List<String> items = new ArrayList<>(damages.keySet());
        draft.put(Draft.attributeRule("scale_ultimate", items, Keys.DAMAGE, "mainhand", "scale_shown", 0.8, damages));
        assertTrue(draft.changed());
        for (String id : items) {
            double now = preview(sword(id, damages.get(id)), draft).stat(Keys.DAMAGE).value();
            assertEquals(expected.get(id), Math.round(now * 10) / 10.0, 1.0e-9, id);
        }
        assertTrue(draft.undo());
        assertFalse(draft.changed());
        assertEquals(100, preview(sword("antarchy:ultimate_sword", 100), draft).stat(Keys.DAMAGE).value(), 1.0e-9);
        assertTrue(draft.redo());
        assertTrue(draft.changed());
    }

    @Test
    void putAllAddsANewAttributeToEveryPieceInOneUndo() {
        String luck = "minecraft:generic.luck";
        Draft draft = new Draft();
        draft.load("", "");
        List<String> ids = List.of("a:one", "a:two");
        List<JsonObject> rules = new ArrayList<>();
        for (String id : ids) rules.add(Draft.attributeRule(Draft.cellId(id, luck), List.of(id), luck, "mainhand", "set_shown", 3, null));
        draft.putAll(rules);
        for (String id : ids) assertEquals(3, preview(sword(id, 6), draft).stat(luck).value(), 1.0e-9, id);
        assertTrue(draft.undo());
        assertFalse(draft.changed());
        for (String id : ids) assertFalse(preview(sword(id, 6), draft).stat(luck).known(), id);
    }

    @Test
    void previewStartsFromValuesWithoutRules() {
        Entry sword = sword("a:sword", 80);
        sword.ruleless = List.of(new StatLine("mainhand", Keys.DAMAGE, StatLine.Op.ADD, 99, "minecraft:base_attack_damage"));
        sword.rulelessPlain.put(Keys.DURABILITY, 1000.0);
        Draft draft = new Draft();
        draft.load("", "");
        draft.put(Draft.fieldRule("a:sword|durability", List.of("a:sword"), Rules.MAX_DAMAGE, "multiply", 3));
        Entry out = preview(sword, draft);
        assertEquals(100, out.stat(Keys.DAMAGE).value(), 1.0e-9);
        assertEquals(3000, out.stat(Keys.DURABILITY).value(), 1.0e-9);
    }

    @Test
    void putReplacesTheSameCell() {
        Draft draft = new Draft();
        draft.load("", "");
        draft.put(Draft.attributeRule(Draft.cellId("a:x", Keys.DAMAGE), List.of("a:x"), Keys.DAMAGE, "auto", "set_shown", 10, null));
        draft.put(Draft.attributeRule(Draft.cellId("a:x", Keys.DAMAGE), List.of("a:x"), Keys.DAMAGE, "auto", "set_shown", 12, null));
        assertEquals(1, draft.rules().size());
        assertEquals(12, draft.rules().get(0).getAsJsonObject("change").get("value").getAsDouble());
        draft.remove(Draft.cellId("a:x", Keys.DAMAGE));
        assertTrue(draft.rules().isEmpty());
    }

    @Test
    void stateSurvivesARestartAndAChangedFile() {
        Draft draft = new Draft();
        String saved = Draft.text(List.of(Draft.fieldRule("keep", List.of("a:x"), Rules.MAX_STACK_SIZE, "set", 16)));
        draft.load(saved, "");
        draft.put(Draft.fieldRule("new", List.of("a:y"), Rules.FIRE_RESISTANT, "set", 1));
        String state = draft.state();
        Draft again = new Draft();
        again.load(saved, state);
        assertEquals(2, again.rules().size());
        assertTrue(again.canUndo());
        assertTrue(again.undo());
        assertEquals(1, again.rules().size());
        Draft moved = new Draft();
        moved.load(Draft.text(List.of()), state);
        assertTrue(moved.rules().isEmpty(), "a draft made against another file is dropped");
        assertTrue(Rules.read(Map.of(Draft.FILE, again.fileText())).problems.isEmpty());
    }

    @Test
    void undoIsCapped() {
        Draft draft = new Draft();
        draft.load("", "");
        for (int index = 0; index < 250; index++) draft.put(Draft.fieldRule("r" + index, List.of("a:x"), Rules.MAX_STACK_SIZE, "set", index + 2));
        int steps = 0;
        while (draft.undo()) steps++;
        assertEquals(Draft.MOST_UNDO, steps);
        assertEquals(50, draft.rules().size());
        Draft many = new Draft();
        many.load("", "");
        for (int index = 0; index < 30; index++) many.put(Draft.fieldRule("r" + index, List.of("a:x"), Rules.MAX_STACK_SIZE, "set", index + 2));
        Draft again = new Draft();
        again.load("", many.state());
        int kept = 0;
        while (again.undo()) kept++;
        assertEquals(Draft.KEPT_UNDO, kept);
    }

    @Test
    void brokenSavedFileIsFlagged() {
        Draft draft = new Draft();
        draft.load("{\"rules\": [", "");
        assertNotNull(draft.broken());
        assertTrue(draft.rules().isEmpty());
        draft.load(Draft.text(List.of()), "");
        assertNull(draft.broken());
    }
}
