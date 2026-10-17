package com.craisinlord.gearbalancer.core;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

public final class RemoverRules {
    private static final List<String> CONDITIONS = List.of("dimensions", "entities", "nbt", "enchantments", "registry", "tagType");

    private final Rule list = new Rule();
    private final List<Rule> rules = new ArrayList<>();
    private final Set<String> tags = new LinkedHashSet<>();
    private final List<String> problems = new ArrayList<>();

    public void blacklist(String text) {
        if (text == null || text.isBlank()) return;
        if (JsonParser.parseString(text) instanceof JsonObject object) {
            for (String each : strings(object.get("blacklistedItems"))) list.select(each);
            tags.addAll(list.tags);
        }
    }

    public void rules(String text) {
        if (text == null || text.isBlank()) return;
        JsonElement json = JsonParser.parseString(text);
        List<JsonElement> found = new ArrayList<>();
        if (json instanceof JsonArray array) array.forEach(found::add);
        else if (json instanceof JsonObject object) found.add(object);
        for (JsonElement each : found) {
            if (each instanceof JsonObject object && removes(object) && CONDITIONS.stream().noneMatch(key -> present(object.get(key)))) {
                Rule rule = Rule.of(object, problems);
                rules.add(rule);
                rule.collect(tags);
            }
        }
    }

    public Set<String> tags() {
        return tags;
    }

    public List<String> problems() {
        return problems;
    }

    public boolean test(String id, Predicate<String> inTag) {
        if (list.matches(id, inTag)) return true;
        for (Rule rule : rules) if (rule.matches(id, inTag)) return true;
        return false;
    }

    private static boolean removes(JsonObject object) {
        JsonElement action = object.has("actions") ? object.get("actions") : object.get("action");
        if (action == null || action.isJsonNull()) return true;
        return strings(action).stream().anyMatch(each -> each.equalsIgnoreCase("remove"));
    }

    private static boolean present(JsonElement json) {
        if (json == null || json.isJsonNull()) return false;
        if (json instanceof JsonArray array) return !array.isEmpty();
        if (json.isJsonPrimitive()) return !json.getAsString().isEmpty();
        return true;
    }

    private static List<String> strings(JsonElement json) {
        List<String> out = new ArrayList<>();
        if (json == null || json.isJsonNull()) return out;
        if (json instanceof JsonArray array) {
            for (JsonElement each : array) if (each.isJsonPrimitive()) out.add(each.getAsString());
        } else if (json.isJsonPrimitive()) {
            out.add(json.getAsString());
        }
        return out;
    }

    private static final class Rule {
        final Set<String> ids = new HashSet<>();
        final Set<String> tags = new LinkedHashSet<>();
        final List<Pattern> patterns = new ArrayList<>();
        final Set<String> mods = new HashSet<>();
        Rule not;

        static Rule of(JsonObject object, List<String> problems) {
            Rule rule = new Rule();
            for (String each : strings(object.get("items"))) rule.select(each);
            for (String each : strings(object.get("blocks"))) rule.select(each);
            for (String each : strings(object.get("tags"))) rule.tags.add(each.startsWith("#") ? each.substring(1) : each);
            for (String each : strings(object.get("pattern"))) rule.pattern(each, problems);
            for (String each : strings(object.get("patterns"))) rule.pattern(each, problems);
            rule.mods.addAll(strings(object.get("mod")));
            if (object.get("not") instanceof JsonObject not) rule.not = of(not, problems);
            return rule;
        }

        void select(String each) {
            if (each.startsWith("#")) tags.add(each.substring(1));
            else ids.add(each);
        }

        void pattern(String text, List<String> problems) {
            String body = text.length() > 1 && text.startsWith("/") && text.endsWith("/") ? text.substring(1, text.length() - 1) : text;
            try {
                patterns.add(Pattern.compile(body));
            } catch (PatternSyntaxException broken) {
                problems.add("bad pattern \"" + text + "\" skipped: " + broken.getDescription());
            }
        }

        void collect(Set<String> into) {
            into.addAll(tags);
            if (not != null) not.collect(into);
        }

        boolean matches(String id, Predicate<String> inTag) {
            if (not != null && not.matches(id, inTag)) return false;
            boolean picks = !ids.isEmpty() || !tags.isEmpty() || !patterns.isEmpty();
            if (!mods.isEmpty()) {
                int colon = id.indexOf(':');
                if (colon < 0 || !mods.contains(id.substring(0, colon))) return false;
                if (!picks) return true;
            }
            if (ids.contains(id)) return true;
            for (String tag : tags) if (inTag.test(tag)) return true;
            for (Pattern pattern : patterns) if (pattern.matcher(id).matches()) return true;
            return false;
        }
    }
}
