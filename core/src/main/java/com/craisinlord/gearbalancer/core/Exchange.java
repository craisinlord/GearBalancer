package com.craisinlord.gearbalancer.core;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.regex.Pattern;

public final class Exchange {
    public static final int AS_FILE_LIMIT = 8000;
    private static final Gson PRETTY = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    private static final List<String> AS_KEYS = List.of("attribute", "value", "operation", "slot");
    private static final Pattern UNSAFE = Pattern.compile("[^a-z0-9_.:-]");

    public record Result(List<JsonObject> rules, List<String> skipped, List<String> renamed) { }

    private record Line(String key, String value, int number) { }

    public static final String OLD_APOTHIC = "attributeslib:";
    public static final String APOTHIC = "apothic_attributes:";

    private Exchange() {
    }

    private static String clean(String text) {
        return UNSAFE.matcher(text.toLowerCase(Locale.ROOT)).replaceAll("_");
    }

    private static JsonObject select(String key) {
        JsonObject select = new JsonObject();
        if (key.startsWith("#")) select.addProperty("tag", key.substring(1));
        else {
            JsonArray items = new JsonArray();
            items.add(key);
            select.add("items", items);
        }
        return select;
    }

    public static Result attributeSetter(String file, String json) {
        List<JsonObject> rules = new ArrayList<>();
        List<String> skipped = new ArrayList<>();
        List<String> renamed = new ArrayList<>();
        JsonElement root;
        try {
            root = JsonParser.parseString(json);
        } catch (RuntimeException broken) {
            skipped.add(file + ": not valid JSON: " + broken.getMessage());
            return new Result(rules, skipped, renamed);
        }
        if (!root.isJsonObject()) {
            skipped.add(file + ": not an object of item ids");
            return new Result(rules, skipped, renamed);
        }
        String base = file.replaceFirst("\\.json$", "");
        for (Map.Entry<String, JsonElement> item : root.getAsJsonObject().entrySet()) {
            List<JsonElement> entries = new ArrayList<>();
            if (item.getValue().isJsonArray()) item.getValue().getAsJsonArray().forEach(entries::add);
            else entries.add(item.getValue());
            JsonArray changes = new JsonArray();
            int index = 0;
            for (JsonElement element : entries) {
                index++;
                String where = file + " " + item.getKey() + " #" + index;
                if (!element.isJsonObject()) {
                    skipped.add(where + ": not an object");
                    continue;
                }
                JsonObject entry = element.getAsJsonObject();
                for (String key : entry.keySet()) if (!AS_KEYS.contains(key)) skipped.add(where + ": field \"" + key + "\" was not imported");
                if (Rules.text(entry, "attribute").isEmpty() || !entry.has("value")) {
                    skipped.add(where + ": needs attribute and value");
                    continue;
                }
                String operation = entry.has("operation") ? Rules.text(entry, "operation").toUpperCase(Locale.ROOT) : "ADDITION";
                String op = switch (operation) {
                    case "ADDITION", "ADD_VALUE" -> "add";
                    case "MULTIPLY_BASE", "ADD_MULTIPLIED_BASE" -> "multiply_base";
                    case "MULTIPLY_TOTAL", "ADD_MULTIPLIED_TOTAL" -> "multiply_total";
                    case "BASE" -> "set_raw";
                    default -> null;
                };
                if (op == null) {
                    skipped.add(where + ": operation " + operation + " is not known");
                    continue;
                }
                double value;
                try {
                    value = entry.get("value").getAsDouble();
                } catch (RuntimeException broken) {
                    skipped.add(where + ": value is not a number");
                    continue;
                }
                JsonObject change = new JsonObject();
                String attribute = Rules.text(entry, "attribute");
                if (attribute.startsWith(OLD_APOTHIC)) {
                    String next = APOTHIC + attribute.substring(OLD_APOTHIC.length());
                    renamed.add(where + ": " + attribute + " > " + next);
                    attribute = next;
                }
                change.addProperty("attribute", attribute);
                if (!Rules.text(entry, "slot").isEmpty()) change.addProperty("slot", Rules.text(entry, "slot").toLowerCase(Locale.ROOT));
                change.addProperty("op", op);
                change.addProperty("value", value);
                changes.add(change);
            }
            if (changes.isEmpty()) continue;
            JsonObject rule = new JsonObject();
            rule.addProperty("id", "as_" + clean(base) + "_" + clean(item.getKey()));
            rule.addProperty("note", "Imported from Attribute Setter " + file);
            rule.add("select", select(item.getKey()));
            rule.add("change", changes.size() == 1 ? changes.get(0) : changes);
            rules.add(rule);
        }
        return new Result(rules, skipped, renamed);
    }

    private static Map<String, List<Line>> toml(String text, List<String> skipped) {
        Map<String, List<Line>> out = new LinkedHashMap<>();
        String section = "";
        int number = 0;
        for (String raw : text.split("\n", -1)) {
            number++;
            String line = raw.strip();
            if (line.isEmpty() || line.startsWith("#")) continue;
            if (line.startsWith("[") && line.endsWith("]")) {
                section = line.substring(1, line.length() - 1).trim();
                continue;
            }
            int equals = line.indexOf('=');
            if (equals < 0) {
                skipped.add("line " + number + ": not a value: " + line);
                continue;
            }
            String key = line.substring(0, equals).trim();
            if (key.startsWith("\"") && key.endsWith("\"") && key.length() >= 2) key = key.substring(1, key.length() - 1);
            String value = line.substring(equals + 1).trim();
            int comment = value.indexOf(" #");
            if (comment >= 0 && !value.startsWith("\"")) value = value.substring(0, comment).trim();
            out.computeIfAbsent(section, k -> new ArrayList<>()).add(new Line(key, value, number));
        }
        return out;
    }

    private static boolean flag(String value) {
        String clean = value.replace("\"", "").trim();
        if (clean.equals("true")) return true;
        if (clean.equals("false")) return false;
        throw new NumberFormatException(value);
    }

    public static Result propertyModifier(String text) {
        List<JsonObject> rules = new ArrayList<>();
        List<String> skipped = new ArrayList<>();
        for (Map.Entry<String, List<Line>> section : toml(text, skipped).entrySet()) {
            String name = section.getKey();
            boolean items = name.startsWith("items.");
            for (Line line : section.getValue()) {
                String key = line.key();
                int number = line.number();
                String value = line.value();
                if (key.equals("test")) continue;
                if (!items) {
                    if (!name.equals("logging") && !name.equals("generating")) skipped.add("line " + number + ": [" + name + "] " + key + " = " + value + " is not an item stat");
                    continue;
                }
                JsonObject change = new JsonObject();
                String id = "pm_" + clean(key) + "_" + name.substring("items.".length()).replace('.', '_');
                try {
                    switch (name) {
                        case "items.max_damage" -> set(change, Rules.MAX_DAMAGE, new JsonPrimitive(Double.parseDouble(value)));
                        case "items.fire_resistant" -> set(change, Rules.FIRE_RESISTANT, new JsonPrimitive(flag(value)));
                        case "items.max_stack_size" -> set(change, Rules.MAX_STACK_SIZE, new JsonPrimitive(Double.parseDouble(value)));
                        case "items.armor.defense" -> raw(change, Keys.ARMOR, value);
                        case "items.armor.toughness" -> raw(change, Keys.TOUGHNESS, value);
                        case "items.armor.knockback_resistance" -> raw(change, Keys.KNOCKBACK_RESISTANCE, value);
                        case "items.tools.attack_damage" -> {
                            raw(change, Keys.DAMAGE, value);
                            change.addProperty("slot", "mainhand");
                        }
                        case "items.tools.attack_speed" -> {
                            raw(change, Keys.SPEED, value);
                            change.addProperty("slot", "mainhand");
                        }
                        default -> {
                            skipped.add("line " + number + ": [" + name + "] " + key + " = " + value + " has no Gear Balancer equal");
                            continue;
                        }
                    }
                } catch (NumberFormatException broken) {
                    skipped.add("line " + number + ": " + key + " = " + value + (name.equals("items.fire_resistant") ? " is not true or false" : " is not a number"));
                    continue;
                }
                JsonObject rule = new JsonObject();
                rule.addProperty("id", id);
                rule.addProperty("note", "Imported from Property Modifier, line " + number);
                if (key.contains("*") || key.contains("(") || key.contains("[") || key.contains("|")) {
                    JsonObject select = new JsonObject();
                    select.addProperty("regex", key);
                    rule.add("select", select);
                } else rule.add("select", select(key));
                rule.add("change", change);
                rules.add(rule);
            }
        }
        return new Result(rules, skipped, List.of());
    }

    private static void set(JsonObject change, String field, JsonPrimitive value) {
        change.addProperty("field", field);
        change.addProperty("op", "set");
        change.add("value", value);
    }

    private static void raw(JsonObject change, String attribute, String value) {
        change.addProperty("attribute", attribute);
        change.addProperty("op", "set_raw");
        change.addProperty("value", Double.parseDouble(value));
    }

    public record AsFile(String name, String text) { }

    public static List<AsFile> attributeSetterExport(List<Entry> previewed, String prefix) {
        Map<String, JsonArray> byItem = new LinkedHashMap<>();
        for (Entry entry : previewed) {
            if (entry.variant != 0 || entry.original == null) continue;
            for (StatLine line : entry.after) {
                StatLine old = find(entry.original.bare(), line);
                if (old != null && StatMath.near(old.amount(), line.amount())) continue;
                JsonObject out = new JsonObject();
                out.addProperty("attribute", line.attribute());
                out.addProperty("value", Math.round(line.amount() * 1.0e6) / 1.0e6);
                out.addProperty("operation", line.op() == StatLine.Op.ADD ? (old != null ? "BASE" : "ADDITION") : line.op() == StatLine.Op.MULTIPLY_BASE ? "MULTIPLY_BASE" : "MULTIPLY_TOTAL");
                if (!Slots.REAL.contains(line.slot()) || !line.slot().equals(Slots.primary(entry.after, entry.wornSlot))) out.addProperty("slot", line.slot());
                byItem.computeIfAbsent(entry.id, k -> new JsonArray()).add(out);
            }
        }
        return split(byItem, prefix);
    }

    private static StatLine find(List<StatLine> lines, StatLine wanted) {
        for (StatLine line : lines) if (line.attribute().equals(wanted.attribute()) && line.slot().equals(wanted.slot()) && line.modifierId().equals(wanted.modifierId())) return line;
        return null;
    }

    static List<AsFile> split(Map<String, JsonArray> byItem, String prefix) {
        List<AsFile> out = new ArrayList<>();
        JsonObject current = new JsonObject();
        int length = 0;
        for (Map.Entry<String, JsonArray> item : byItem.entrySet()) {
            JsonObject alone = new JsonObject();
            alone.add(item.getKey(), item.getValue());
            int member = PRETTY.toJson(alone).length() - 4;
            if (current.size() > 0 && length + member + 2 > AS_FILE_LIMIT) {
                out.add(new AsFile(prefix + "_" + (out.size() + 1) + ".json", PRETTY.toJson(current)));
                current = new JsonObject();
            }
            length = current.size() == 0 ? member + 4 : length + member + 2;
            current.add(item.getKey(), item.getValue());
        }
        if (current.size() > 0) out.add(new AsFile(prefix + "_" + (out.size() + 1) + ".json", PRETTY.toJson(current)));
        return out;
    }

    public static String markdown(String title, List<Entry> previewed, Function<String, String> columnName, Function<Double, String> number) {
        StringBuilder out = new StringBuilder("# ").append(title).append("\n\n| Item | Stat | Before | After |\n| --- | --- | --- | --- |\n");
        int rows = 0;
        for (Entry entry : previewed) {
            if (entry.drafted.isEmpty() || entry.original == null) continue;
            for (String key : entry.drafted) {
                Stat before = entry.original.stat(key);
                Stat after = entry.stat(key);
                out.append("| ").append(entry.name.replace("|", "/")).append(" | ").append(columnName.apply(key)).append(" | ")
                        .append(before.known() ? number.apply(before.value()) : "?").append(" | ").append(after.known() ? number.apply(after.value()) : entry.has(key) ? "?" : "none").append(" |\n");
                rows++;
            }
        }
        if (rows == 0) out.append("| | No stat changes | | |\n");
        return out.toString();
    }
}
