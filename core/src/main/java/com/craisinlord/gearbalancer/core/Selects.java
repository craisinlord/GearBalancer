package com.craisinlord.gearbalancer.core;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

final class Selects {
    private static final Set<String> KEYS = Set.of("items", "item", "mod", "mods", "tag", "tags", "regex", "except", "kind", "kinds", "component", "components", "enchanted",
            "stack_component", "entities", "entity", "category", "hostile", "blocks", "block", "recipes", "recipe", "recipe_type", "result", "ingredient");

    private Selects() {
    }

    static Rules.Select read(String file, int line, String where, JsonObject object, List<Rules.Problem> problems) {
        Pattern regex = null;
        String pattern = Rules.text(object, "regex");
        if (!pattern.isEmpty()) {
            try {
                regex = Pattern.compile(pattern);
            } catch (PatternSyntaxException broken) {
                problems.add(new Rules.Problem(file, line, where + "regex is not valid: " + broken.getDescription(), true));
                return null;
            }
        }
        Rules.Select except = null;
        if (object.has("except") && object.get("except").isJsonObject()) {
            except = read(file, line, where, object.getAsJsonObject("except"), problems);
            if (except == null) return null;
        }
        List<String> tags = new ArrayList<>();
        for (String tag : strings(object, "tag")) tags.add(tag.startsWith("#") ? tag.substring(1) : tag);
        tags.addAll(strings(object, "tags"));
        for (String key : object.keySet()) {
            if (!KEYS.contains(key)) problems.add(new Rules.Problem(file, line, where + "unknown selector \"" + key + "\" was ignored", false));
        }
        List<String> kinds = strings(object, "kind", "kinds");
        for (String kind : kinds) if (!Rules.KINDS.contains(kind)) {
            problems.add(new Rules.Problem(file, line, where + "unknown kind \"" + kind + "\". Known: " + String.join(", ", Rules.KINDS), true));
            return null;
        }
        List<String> categories = strings(object, "category");
        for (String category : categories) if (!Rules.CATEGORIES.contains(category)) {
            problems.add(new Rules.Problem(file, line, where + "unknown category \"" + category + "\". Known: " + String.join(", ", Rules.CATEGORIES), true));
            return null;
        }
        Rules.Select made = new Rules.Select(set(strings(object, "items", "item")), set(strings(object, "mod", "mods")), set(tags), regex, set(kinds),
                set(strings(object, "component", "components")), flag(object, "enchanted"), set(strings(object, "stack_component")), except,
                set(strings(object, "entities", "entity")), set(categories), flag(object, "hostile"), set(strings(object, "blocks", "block")),
                set(strings(object, "recipes", "recipe")), set(strings(object, "recipe_type")), set(strings(object, "result")), set(strings(object, "ingredient")));
        boolean item = !made.items().isEmpty() || !made.kinds().isEmpty() || !made.components().isEmpty() || made.enchanted() != null || !made.stackComponents().isEmpty();
        int groups = (made.mob() ? 1 : 0) + (made.block() ? 1 : 0) + (made.recipe() ? 1 : 0) + (item ? 1 : 0);
        if (groups > 1) {
            problems.add(new Rules.Problem(file, line, where + "a rule selects one of items, mobs, blocks or recipes", true));
            return null;
        }
        return made;
    }

    private static Boolean flag(JsonObject object, String key) {
        return object.has(key) && object.get(key).isJsonPrimitive() ? object.get(key).getAsBoolean() : null;
    }

    private static Set<String> set(List<String> values) {
        return Collections.unmodifiableSet(new LinkedHashSet<>(values));
    }

    private static List<String> strings(JsonObject object, String... keys) {
        List<String> out = new ArrayList<>();
        for (String key : keys) {
            JsonElement value = object.get(key);
            if (value == null) continue;
            if (value.isJsonArray()) {
                for (JsonElement each : value.getAsJsonArray()) if (each.isJsonPrimitive()) out.add(each.getAsString().trim());
            } else if (value.isJsonPrimitive()) out.add(value.getAsString().trim());
        }
        out.removeIf(String::isEmpty);
        return out;
    }
}
