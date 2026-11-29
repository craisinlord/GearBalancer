package com.craisinlord.gearbalancer.core;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

public final class Draft {
    public static final String FILE = "editor.json";
    public static final int MOST_UNDO = 200;
    public static final int KEPT_UNDO = 20;
    private static final Gson PRETTY = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    private static final Gson FLAT = new GsonBuilder().disableHtmlEscaping().create();

    private List<JsonObject> rules = new ArrayList<>();
    private String saved = text(List.of());
    private String current = saved;
    private String broken;
    private final Deque<String> undo = new ArrayDeque<>();
    private final Deque<String> redo = new ArrayDeque<>();
    private int revision;

    public static String text(List<JsonObject> rules) {
        JsonObject root = new JsonObject();
        root.addProperty("format", Rules.FORMAT);
        root.add("rules", array(rules));
        return PRETTY.toJson(root);
    }

    private static JsonArray array(Iterable<?> values) {
        JsonArray out = new JsonArray();
        for (Object value : values) {
            if (value instanceof JsonElement element) out.add(element);
            else out.add(value.toString());
        }
        return out;
    }

    private static JsonArray last(Deque<String> values) {
        List<String> all = new ArrayList<>(values);
        return array(all.subList(Math.max(0, all.size() - KEPT_UNDO), all.size()));
    }

    private static List<JsonObject> parse(String text) {
        List<JsonObject> out = new ArrayList<>();
        if (text == null || text.isBlank()) return out;
        JsonElement root = JsonParser.parseString(text);
        JsonArray list = root.isJsonArray() ? root.getAsJsonArray() : root.getAsJsonObject().getAsJsonArray("rules");
        if (list != null) for (JsonElement rule : list) if (rule.isJsonObject()) out.add(rule.getAsJsonObject());
        return out;
    }

    private void set(List<JsonObject> next) {
        set(next, text(next));
    }

    private void set(List<JsonObject> next, String nextText) {
        rules = next;
        current = nextText;
        revision++;
    }

    public void load(String savedText, String draftText) {
        broken = null;
        List<JsonObject> loaded;
        try {
            loaded = parse(savedText);
        } catch (RuntimeException error) {
            broken = error.getMessage();
            loaded = new ArrayList<>();
        }
        saved = text(loaded);
        undo.clear();
        redo.clear();
        if (broken == null && draftText != null && !draftText.isBlank()) {
            try {
                JsonObject state = JsonParser.parseString(draftText).getAsJsonObject();
                if (state.has("base") && state.get("base").getAsString().equals(saved)) {
                    loaded = parse(state.get("rules").toString());
                    for (JsonElement each : state.getAsJsonArray("undo")) undo.addLast(each.getAsString());
                    for (JsonElement each : state.getAsJsonArray("redo")) redo.addLast(each.getAsString());
                }
            } catch (RuntimeException stale) {
                undo.clear();
                redo.clear();
            }
        }
        set(loaded);
    }

    public String state() {
        JsonObject state = new JsonObject();
        state.addProperty("base", saved);
        state.add("rules", array(rules));
        state.add("undo", last(undo));
        state.add("redo", last(redo));
        return FLAT.toJson(state);
    }

    public String broken() {
        return broken;
    }

    public String fileText() {
        return current;
    }

    public boolean changed() {
        return !current.equals(saved);
    }

    public int revision() {
        return revision;
    }

    public List<JsonObject> rules() {
        return List.copyOf(rules);
    }

    public boolean canUndo() {
        return !undo.isEmpty();
    }

    public boolean canRedo() {
        return !redo.isEmpty();
    }

    public void act(Consumer<List<JsonObject>> change) {
        List<JsonObject> next = new ArrayList<>();
        for (JsonObject rule : rules) next.add(rule.deepCopy());
        change.accept(next);
        String nextText = text(next);
        if (nextText.equals(current)) return;
        undo.addLast(FLAT.toJson(array(rules)));
        while (undo.size() > MOST_UNDO) undo.removeFirst();
        redo.clear();
        set(next, nextText);
    }

    public boolean undo() {
        if (undo.isEmpty()) return false;
        redo.addLast(FLAT.toJson(array(rules)));
        set(parse(undo.removeLast()));
        return true;
    }

    public boolean redo() {
        if (redo.isEmpty()) return false;
        undo.addLast(FLAT.toJson(array(rules)));
        set(parse(redo.removeLast()));
        return true;
    }

    public void discard() {
        act(list -> {
            list.clear();
            list.addAll(parse(saved));
        });
    }

    public void saved() {
        saved = current;
        broken = null;
        undo.clear();
        redo.clear();
        revision++;
    }

    public static String cellId(String item, String key) {
        return item + "|" + key;
    }

    private static JsonObject rule(String id, String by, List<String> picks, JsonObject change) {
        JsonObject rule = new JsonObject();
        rule.addProperty("id", id);
        JsonObject select = new JsonObject();
        select.add(by, array(picks));
        rule.add("select", select);
        rule.add("change", change);
        return rule;
    }

    private static String id(JsonObject rule) {
        JsonElement id = rule.get("id");
        return id == null ? null : id.getAsString();
    }

    private static void put(List<JsonObject> list, String id, JsonObject rule) {
        for (int index = 0; index < list.size(); index++) if (id.equals(id(list.get(index)))) {
            list.set(index, rule);
            return;
        }
        list.add(rule);
    }

    public static JsonObject attributeRule(String id, List<String> items, String attribute, String slot, String op, double value, Map<String, Double> was) {
        return attributeRule(id, items, attribute, slot, op, value, was, null, null);
    }

    public static JsonObject attributeRule(String id, List<String> items, String attribute, String slot, String op, double value, Map<String, Double> was, StatLine.Op operation,
                                           String modifier) {
        JsonObject change = new JsonObject();
        change.addProperty("attribute", attribute);
        if (slot != null && !slot.equals("auto")) change.addProperty("slot", slot);
        change.addProperty("op", op);
        if (operation != null && operation != StatLine.Op.ADD) change.addProperty("operation", Rules.operationName(operation));
        if (modifier != null && !modifier.isBlank()) change.addProperty("modifier_id", modifier);
        if (!op.equals("remove")) change.addProperty("value", value);
        JsonObject rule = rule(id, "items", items, change);
        if (was != null && !was.isEmpty()) {
            JsonObject before = new JsonObject();
            was.forEach(before::addProperty);
            rule.add("was", before);
        }
        return rule;
    }

    public static JsonObject mobRule(String id, List<String> entities, String attribute, String op, double value) {
        JsonObject change = new JsonObject();
        change.addProperty("attribute", attribute);
        change.addProperty("op", op);
        change.addProperty("value", value);
        return rule(id, "entity", entities, change);
    }

    public static JsonObject fieldRule(String id, List<String> items, String field, String op, double value) {
        JsonObject change = new JsonObject();
        change.addProperty("field", field);
        change.addProperty("op", op);
        if (!op.equals("remove")) {
            if (field.equals(Rules.FIRE_RESISTANT) || field.equals(Rules.ALWAYS_EDIBLE)) change.addProperty("value", value > 0.5);
            else change.addProperty("value", value);
        }
        return rule(id, "items", items, change);
    }

    public void put(JsonObject rule) {
        act(list -> put(list, rule.get("id").getAsString(), rule));
    }

    public void putAll(List<JsonObject> rules) {
        act(list -> {
            for (JsonObject rule : rules) put(list, rule.get("id").getAsString(), rule);
        });
    }

    public void remove(String id) {
        act(list -> list.removeIf(rule -> id.equals(id(rule))));
    }

    public void replace(String id, JsonObject rule) {
        act(list -> put(list, id, rule));
    }
}
