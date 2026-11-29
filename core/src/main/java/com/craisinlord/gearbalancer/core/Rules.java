package com.craisinlord.gearbalancer.core;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import java.io.IOException;
import java.io.StringReader;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

public final class Rules {
    public static final int FORMAT = 1;
    public static final List<String> ATTRIBUTE_OPS = List.of("set_shown", "set_raw", "add", "multiply_base", "multiply_total", "scale_shown", "remove", "depends_on", "convert");
    public static final String MAX_DAMAGE = "max_damage";
    public static final String MAX_STACK_SIZE = "max_stack_size";
    public static final String FIRE_RESISTANT = "fire_resistant";
    public static final String FOOD = "food";
    public static final String NUTRITION = "food.nutrition";
    public static final String SATURATION = "food.saturation";
    public static final String EAT_SECONDS = "food.eat_seconds";
    public static final String ALWAYS_EDIBLE = "food.always_edible";
    public static final String EFFECT = "food.effect";
    public static final String LEFTOVER = "food.leftover";
    public static final String TOOLTIP = "tooltip";
    public static final String REMOVAL = "removal";
    public static final String LIMIT = "limit";
    private static final List<String> NUMBER = List.of("set", "multiply", "offset");
    public static final Map<String, List<String>> FIELD_OPS = fieldOps();
    public static final List<String> KINDS = List.of("melee", "tool", "armor", "ranged", "gun", "food", "potion", "dyeable", "fire_resistant", "shield", "animal_armor");
    public static final List<String> FIELDS = List.copyOf(FIELD_OPS.keySet());
    public static final List<String> MOB_OPS = List.of("set_base", "scale_base", "offset_base", "add", "multiply_base", "multiply_total", "copy", "inject");
    public static final String EXPLOSION = "explosion_power";
    public static final List<String> CATEGORIES = List.of("monster", "creature", "ambient", "axolotls", "underground_water_creature", "water_creature", "water_ambient", "misc");

    public record MobFacts(String id, String mod, Set<String> tags, String category, boolean hostile) { }

    public record RecipeFacts(String id, String type, String result, Set<String> ingredients) { }

    public static final String HARDNESS = "hardness";
    public static final String BLAST = "blast_resistance";
    public static final String MINING = "mining_speed";
    public static final String PLACED = "placed";
    public static final String RECIPE = "recipe";
    public static final String INGREDIENT = "ingredient";
    public static final String RESULT = "result";
    public static final Map<String, List<String>> BLOCK_FIELDS = Map.of(HARDNESS, List.of("set", "multiply", "offset"), BLAST, List.of("set", "multiply", "offset"),
            MINING, List.of("set", "multiply"), PLACED, List.of("replace", "remove"));
    public static final Map<String, List<String>> RECIPE_FIELDS = Map.of(RECIPE, List.of("remove"), INGREDIENT, List.of("replace"), RESULT, List.of("replace"));
    private static final Map<String, List<String>> MOB_FIELDS = Map.of(REMOVAL, List.of("remove"), LIMIT, List.of("set"));
    public static final List<String> OPERATIONS = List.of("add_value", "add_multiplied_base", "add_multiplied_total");
    private static final List<String> OPERATION_OPS = List.of("set_shown", "scale_shown", "add");
    private static final List<String> MODIFIER_OPS = List.of("set_shown", "scale_shown", "add", "set_raw", "multiply_base", "multiply_total", "remove");
    private static final Pattern MODIFIER_ID = Pattern.compile("[a-z0-9_.-]+:[a-z0-9_./-]+");
    private static final Map<String, String> OP_TARGETS = Map.of("depends_on", "from", "copy", "from", "inject", "from", "convert", "to");
    private static final Map<String, String> FIELD_TARGETS = Map.of(INGREDIENT, "from", EFFECT, "effect", PLACED, "block", LIMIT, "group");
    private static final Map<String, String> FIELD_WORDS = Map.of(INGREDIENT, "to", LIMIT, "message");
    private static final Map<String, String> OP_NEEDS = Map.of("depends_on", "from", "convert", "to");
    private static final Pattern LINE = Pattern.compile("line (\\d+)");

    public record Facts(String id, String mod, Set<String> tags, Set<String> kinds, Set<String> components) {
        public Facts(String id, String mod, Set<String> tags) {
            this(id, mod, tags, Set.of(), Set.of());
        }
    }

    public record Select(Set<String> items, Set<String> mods, Set<String> tags, Pattern regex, Set<String> kinds, Set<String> components, Boolean enchanted,
                         Set<String> stackComponents, Select except, Set<String> entities, Set<String> categories, Boolean hostile, Set<String> blocks, Set<String> recipes,
                         Set<String> recipeTypes, Set<String> results, Set<String> ingredients) {
        @Override
        public boolean equals(Object other) {
            return other instanceof Select that && items.equals(that.items) && mods.equals(that.mods) && tags.equals(that.tags) && samePattern(regex, that.regex)
                    && kinds.equals(that.kinds) && components.equals(that.components) && Objects.equals(enchanted, that.enchanted) && stackComponents.equals(that.stackComponents)
                    && Objects.equals(except, that.except) && entities.equals(that.entities) && categories.equals(that.categories) && Objects.equals(hostile, that.hostile)
                    && blocks.equals(that.blocks) && recipes.equals(that.recipes) && recipeTypes.equals(that.recipeTypes) && results.equals(that.results) && ingredients.equals(that.ingredients);
        }

        @Override
        public int hashCode() {
            return Objects.hash(items, mods, tags, patternKey(regex), kinds, components, enchanted, stackComponents, except, entities, categories,
                    hostile, blocks, recipes, recipeTypes, results, ingredients);
        }

        public boolean block() {
            return !blocks.isEmpty();
        }

        public boolean recipe() {
            return !recipes.isEmpty() || !recipeTypes.isEmpty() || !results.isEmpty() || !ingredients.isEmpty();
        }

        public boolean testBlock(String id, String mod, Set<String> blockTags) {
            if (!block()) return false;
            if (!blocks.contains("*") && !blocks.contains(id)) return false;
            if (!mods.isEmpty() && !mods.contains(mod)) return false;
            if (!tags.isEmpty() && !shares(tags, blockTags)) return false;
            if (regex != null && !regex.matcher(id).matches()) return false;
            return except == null || !except.testBlock(id, mod, blockTags);
        }

        public boolean testRecipe(RecipeFacts facts) {
            if (!recipe()) return false;
            if (!recipes.isEmpty() && !recipes.contains("*") && !recipes.contains(facts.id())) return false;
            if (!recipeTypes.isEmpty() && !recipeTypes.contains(facts.type())) return false;
            if (!results.isEmpty() && !results.contains(facts.result())) return false;
            if (!ingredients.isEmpty() && !shares(ingredients, facts.ingredients())) return false;
            if (!mods.isEmpty() && !fromMod(facts.id())) return false;
            if (regex != null && !regex.matcher(facts.id()).matches()) return false;
            return except == null || !except.testRecipe(facts);
        }

        public boolean mob() {
            return !entities.isEmpty() || !categories.isEmpty() || hostile != null;
        }

        public boolean testMob(MobFacts facts) {
            if (!mob() && mods.isEmpty() && tags.isEmpty() && regex == null) return false;
            if (!entities.isEmpty() && !entities.contains("*") && !entities.contains(facts.id())) return false;
            if (!mods.isEmpty() && !mods.contains(facts.mod())) return false;
            if (!tags.isEmpty() && !shares(tags, facts.tags())) return false;
            if (regex != null && !regex.matcher(facts.id()).matches()) return false;
            if (!categories.isEmpty() && !categories.contains(facts.category())) return false;
            if (hostile != null && hostile != facts.hostile()) return false;
            return except == null || !except.testMob(facts);
        }

        public boolean empty() {
            return items.isEmpty() && mods.isEmpty() && tags.isEmpty() && regex == null && kinds.isEmpty() && components.isEmpty() && enchanted == null && stackComponents.isEmpty()
                    && !mob() && !block() && !recipe();
        }

        public boolean test(Facts facts) {
            if (empty() || mob() || block() || recipe()) return false;
            if (!itemMatches(facts)) return false;
            return except == null || except.needsStack() || !except.test(facts);
        }

        private boolean itemMatches(Facts facts) {
            if (!items.isEmpty() && !items.contains(facts.id())) return false;
            if (!mods.isEmpty() && !mods.contains(facts.mod())) return false;
            if (!tags.isEmpty() && !shares(tags, facts.tags())) return false;
            if (regex != null && !regex.matcher(facts.id()).matches()) return false;
            if (!kinds.isEmpty() && !shares(kinds, facts.kinds())) return false;
            return components.isEmpty() || facts.components().containsAll(components);
        }

        public Select forItem(Facts facts) {
            if (except == null || !except.needsStack() || except.itemMatches(facts)) return this;
            return new Select(items, mods, tags, regex, kinds, components, enchanted, stackComponents, null, entities, categories, hostile, blocks, recipes, recipeTypes, results, ingredients);
        }

        public boolean needsStack() {
            return enchanted != null || !stackComponents.isEmpty() || except != null && except.needsStack();
        }

        public boolean testStack(Set<String> components, boolean isEnchanted) {
            if (enchanted != null && enchanted != isEnchanted) return false;
            if (!stackComponents.isEmpty() && !components.containsAll(stackComponents)) return false;
            if (except != null && except.needsStack() && except.testStackOnly(components, isEnchanted)) return false;
            return true;
        }

        private boolean testStackOnly(Set<String> components, boolean isEnchanted) {
            return (enchanted == null || enchanted == isEnchanted) && components.containsAll(stackComponents);
        }

        private boolean fromMod(String id) {
            for (String mod : mods) if (id.startsWith(mod) && id.length() > mod.length() && id.charAt(mod.length()) == ':') return true;
            return false;
        }

        private static boolean shares(Set<String> wanted, Set<String> have) {
            for (String each : wanted) if (have.contains(each)) return true;
            return false;
        }

        public boolean broad() {
            return items.isEmpty() && entities.isEmpty() && (blocks.isEmpty() || blocks.contains("*"));
        }
    }

    public record Change(String attribute, String field, String slot, String op, double value, String target, String text, Pattern match, int line, int duration, int amplifier,
                         StatLine.Op operation, String modifier) {
        public Change(String attribute, String field, String slot, String op, double value) {
            this(attribute, field, slot, op, value, null, null, null, -1, 0, 0, null, null);
        }

        public StatLine.Op lineOp() {
            return operation == null ? StatLine.Op.ADD : operation;
        }

        @Override
        public boolean equals(Object other) {
            return other instanceof Change that && Objects.equals(attribute, that.attribute) && Objects.equals(field, that.field) && Objects.equals(slot, that.slot)
                    && Objects.equals(op, that.op) && Double.compare(value, that.value) == 0 && Objects.equals(target, that.target) && Objects.equals(text, that.text)
                    && samePattern(match, that.match) && line == that.line && duration == that.duration && amplifier == that.amplifier
                    && operation == that.operation && Objects.equals(modifier, that.modifier);
        }

        @Override
        public int hashCode() {
            return Objects.hash(attribute, field, slot, op, value, target, text, patternKey(match), line, duration, amplifier, operation, modifier);
        }

        public Change withSlot(String next) {
            return new Change(attribute, field, next, op, value, target, text, match, line, duration, amplifier, operation, modifier);
        }

        public boolean isField() {
            return field != null;
        }

        public boolean isTooltip() {
            return TOOLTIP.equals(field);
        }
    }

    public record Rule(String file, int line, int fileIndex, int index, String id, String note, double priority, Select select, List<Change> changes, Map<String, Double> was) { }

    public record Problem(String file, int line, String message, boolean error) {
        public static Problem of(Rule rule, String text, boolean error) {
            return new Problem(rule.file(), rule.line(), "rule \"" + rule.id() + "\": " + text, error);
        }

        @Override
        public String toString() {
            return file + (line > 0 ? ":" + line : "") + " " + (error ? "error: " : "warning: ") + message;
        }
    }

    public final List<Rule> rules = new ArrayList<>();
    public final List<Problem> problems = new ArrayList<>();

    private Rules() {
    }

    public static Rules empty() {
        return new Rules();
    }

    public boolean hasErrors() {
        return problems.stream().anyMatch(Problem::error);
    }

    public static Rules read(Map<String, String> files) {
        Rules out = new Rules();
        int fileIndex = 0;
        for (Map.Entry<String, String> file : files.entrySet()) out.readFile(file.getKey(), file.getValue(), fileIndex++);
        out.rules.sort(order());
        out.loops();
        return out;
    }

    private void loops() {
        Map<String, List<String>> graph = new LinkedHashMap<>();
        Map<String, Rule> where = new LinkedHashMap<>();
        for (Rule rule : rules) for (Change change : rule.changes()) {
            if (!change.op().equals("copy") && !change.op().equals("inject")) continue;
            graph.computeIfAbsent(change.target(), k -> new ArrayList<>()).add(change.attribute());
            where.putIfAbsent(change.target() + ">" + change.attribute(), rule);
        }
        List<String> loop = Links.loop(graph);
        if (loop.isEmpty()) return;
        Rule rule = where.get(loop.get(0) + ">" + loop.get(1));
        problems.add(new Problem(rule == null ? "" : rule.file(), rule == null ? 0 : rule.line(), "attribute links make a loop: " + String.join(" > ", loop), true));
    }

    public static Comparator<Rule> order() {
        return Comparator.comparingDouble(Rule::priority).thenComparing(rule -> rule.select().broad() ? 0 : 1).thenComparingInt(Rule::fileIndex).thenComparingInt(Rule::index);
    }

    private record Pending(int line, JsonElement element) { }

    private static Map<String, List<String>> fieldOps() {
        Map<String, List<String>> out = new LinkedHashMap<>();
        out.put(MAX_DAMAGE, List.of("set", "multiply", "offset", "remove"));
        out.put(MAX_STACK_SIZE, NUMBER);
        out.put(FIRE_RESISTANT, List.of("set", "remove"));
        out.put(FOOD, List.of("remove"));
        out.put(NUTRITION, NUMBER);
        out.put(SATURATION, NUMBER);
        out.put(EAT_SECONDS, NUMBER);
        out.put(ALWAYS_EDIBLE, List.of("set"));
        out.put(EFFECT, List.of("add", "remove"));
        out.put(LEFTOVER, List.of("set", "remove"));
        out.put(TOOLTIP, List.of("add", "replace", "remove"));
        out.put(REMOVAL, List.of("hide", "remove"));
        out.put(LIMIT, List.of("set"));
        for (String field : Guns.FIELDS) out.put(field, NUMBER);
        for (String field : Projectiles.FIELDS) out.put(field, NUMBER);
        out.put(Tools.SPEED, NUMBER);
        out.put(Tools.TIER, List.of("set"));
        return Collections.unmodifiableMap(out);
    }

    private void readFile(String file, String text, int fileIndex) {
        try (JsonReader reader = new JsonReader(new StringReader(text))) {
            if (reader.peek() != JsonToken.BEGIN_OBJECT) {
                problems.add(new Problem(file, line(reader), "The file must be one object with a \"rules\" list", true));
                return;
            }
            reader.beginObject();
            boolean sawRules = false;
            double filePriority = 0;
            List<Pending> pending = new ArrayList<>();
            while (reader.hasNext()) {
                String name = reader.nextName();
                switch (name) {
                    case "format" -> {
                        int line = line(reader);
                        int format = reader.nextInt();
                        if (format > FORMAT) problems.add(new Problem(file, line, "Made by a newer version (format " + format + ")", true));
                    }
                    case "priority" -> filePriority = reader.nextDouble();
                    case "rules" -> {
                        sawRules = true;
                        reader.beginArray();
                        while (reader.hasNext()) {
                            int line = line(reader);
                            pending.add(new Pending(line, JsonParser.parseReader(reader)));
                        }
                        reader.endArray();
                    }
                    default -> {
                        problems.add(new Problem(file, line(reader), "Unknown field \"" + name + "\" was ignored", false));
                        reader.skipValue();
                    }
                }
            }
            reader.endObject();
            if (!sawRules) problems.add(new Problem(file, 1, "No \"rules\" list", true));
            int index = 0;
            for (Pending each : pending) {
                try {
                    rule(file, each.line(), fileIndex, index, each.element(), filePriority);
                } catch (RuntimeException broken) {
                    problems.add(new Problem(file, each.line(), "rule " + (index + 1) + " has a value of the wrong type", true));
                }
                index++;
            }
        } catch (IOException | JsonParseException | IllegalStateException | NumberFormatException broken) {
            problems.add(new Problem(file, lineOf(broken.getMessage()), "Not valid JSON: " + clean(broken.getMessage()), true));
        }
    }

    private static int line(JsonReader reader) {
        return lineOf(reader.toString());
    }

    private static int lineOf(String text) {
        if (text == null) return 0;
        Matcher matcher = LINE.matcher(text);
        return matcher.find() ? Integer.parseInt(matcher.group(1)) : 0;
    }

    private static String clean(String message) {
        if (message == null) return "";
        int see = message.indexOf("\nSee ");
        return see < 0 ? message : message.substring(0, see);
    }

    private void rule(String file, int line, int fileIndex, int index, JsonElement element, double filePriority) {
        if (!element.isJsonObject()) {
            problems.add(new Problem(file, line, "Each rule must be an object", true));
            return;
        }
        JsonObject object = element.getAsJsonObject();
        String id = text(object, "id");
        if (id.isEmpty()) id = "rule" + (index + 1);
        String where = "rule \"" + id + "\": ";
        if (!object.has("select") || !object.get("select").isJsonObject()) {
            problems.add(new Problem(file, line, where + "needs a \"select\" object", true));
            return;
        }
        Select select = Selects.read(file, line, where, object.getAsJsonObject("select"), problems);
        if (select == null) return;
        if (select.empty()) {
            problems.add(new Problem(file, line, where + "\"select\" needs items, mod, tag, regex, kind or component", true));
            return;
        }
        List<Change> changes = new ArrayList<>();
        JsonElement change = object.get("change");
        if (change == null) {
            problems.add(new Problem(file, line, where + "needs a \"change\"", true));
            return;
        }
        List<JsonElement> list = new ArrayList<>();
        if (change.isJsonArray()) change.getAsJsonArray().forEach(list::add);
        else list.add(change);
        for (JsonElement each : list) {
            Change parsed = change(file, line, where, each, select);
            if (parsed == null) return;
            changes.add(parsed);
        }
        Map<String, Double> was = new LinkedHashMap<>();
        if (object.has("was") && object.get("was").isJsonObject()) {
            for (Map.Entry<String, JsonElement> entry : object.getAsJsonObject("was").entrySet()) {
                try {
                    was.put(entry.getKey(), entry.getValue().getAsDouble());
                } catch (RuntimeException broken) {
                    problems.add(new Problem(file, line, where + "\"was\" for " + entry.getKey() + " is not a number", false));
                }
            }
        }
        double priority = filePriority;
        if (object.has("priority")) {
            try {
                priority = object.get("priority").getAsDouble();
            } catch (RuntimeException broken) {
                problems.add(new Problem(file, line, where + "\"priority\" is not a number", true));
                return;
            }
        }
        rules.add(new Rule(file, line, fileIndex, index, id, text(object, "note"), priority, select, List.copyOf(changes), was));
    }

    private Change change(String file, int line, String where, JsonElement element, Select select) {
        if (!element.isJsonObject()) {
            problems.add(new Problem(file, line, where + "each change must be an object", true));
            return null;
        }
        JsonObject object = element.getAsJsonObject();
        String attribute = text(object, "attribute");
        String field = text(object, "field");
        String op = text(object, "op").toLowerCase(Locale.ROOT);
        if (attribute.isEmpty() == field.isEmpty()) {
            problems.add(new Problem(file, line, where + "a change needs either \"attribute\" or \"field\"", true));
            return null;
        }
        boolean mobRule = select.mob();
        boolean blockRule = select.block();
        boolean recipeRule = select.recipe();
        if ((blockRule || recipeRule) && field.isEmpty()) {
            problems.add(new Problem(file, line, where + (blockRule ? "block" : "recipe") + " rules change a field: " + String.join(", ", (blockRule ? BLOCK_FIELDS : RECIPE_FIELDS).keySet()), true));
            return null;
        }
        if (blockRule != BLOCK_FIELDS.containsKey(field) || recipeRule != RECIPE_FIELDS.containsKey(field)) {
            problems.add(new Problem(file, line, where + "field \"" + field + "\" does not fit this rule's select", true));
            return null;
        }
        if (!field.isEmpty() && !FIELDS.contains(field) && !field.equals(EXPLOSION) && !BLOCK_FIELDS.containsKey(field) && !RECIPE_FIELDS.containsKey(field)) {
            problems.add(new Problem(file, line, where + "unknown field \"" + field + "\". Known: " + String.join(", ", FIELDS), true));
            return null;
        }
        if (mobRule && !field.isEmpty() && !field.equals(EXPLOSION) && !field.equals(REMOVAL) && !field.equals(LIMIT)) {
            problems.add(new Problem(file, line, where + "mob rules change attributes, explosion_power, removal or limit", true));
            return null;
        }
        if (!mobRule && field.equals(EXPLOSION)) {
            problems.add(new Problem(file, line, where + "explosion_power is for mob rules", true));
            return null;
        }
        List<String> ops = ops(select, field);
        if (!ops.contains(op)) {
            problems.add(new Problem(file, line, where + "unknown op \"" + op + "\". Known: " + String.join(", ", ops), true));
            return null;
        }
        boolean link = op.equals("copy") || op.equals("inject");
        String target = text(object, OP_TARGETS.getOrDefault(op, FIELD_TARGETS.getOrDefault(field, "item")));
        String words = text(object, link ? "source" : FIELD_WORDS.getOrDefault(field, "text"));
        if (link && words.isEmpty()) words = "final";
        if (link && !words.equals("final") && !words.equals("base")) {
            problems.add(new Problem(file, line, where + "\"source\" must be base or final", true));
            return null;
        }
        Pattern match = null;
        String pattern = text(object, "match");
        if (!pattern.isEmpty()) {
            try {
                match = Pattern.compile(pattern);
            } catch (PatternSyntaxException broken) {
                problems.add(new Problem(file, line, where + "match is not valid: " + broken.getDescription(), true));
                return null;
            }
        }
        String need = null;
        boolean wantsTarget = OP_TARGETS.containsKey(op) || field.equals(EFFECT) || field.equals(LEFTOVER) && op.equals("set");
        if (wantsTarget && target.isEmpty()) need = OP_NEEDS.getOrDefault(op, field.equals(EFFECT) ? "effect" : "item");
        if (field.equals(PLACED) && op.equals("replace") && target.isEmpty()) need = "block";
        if (field.equals(INGREDIENT) && target.isEmpty()) need = "from";
        if (field.equals(INGREDIENT) && words.isEmpty()) need = "to";
        if (field.equals(RESULT) && target.isEmpty()) need = "item";
        if (field.equals(TOOLTIP) && !op.equals("add") && match == null) need = "match";
        if (field.equals(TOOLTIP) && !op.equals("remove") && words.isEmpty()) need = "text";
        if (need != null) {
            problems.add(new Problem(file, line, where + "this change needs \"" + need + "\"", true));
            return null;
        }
        int lineAt = object.has("line") ? object.get("line").getAsInt() : -1;
        int duration = object.has("duration") ? object.get("duration").getAsInt() : 0;
        int amplifier = object.has("amplifier") ? object.get("amplifier").getAsInt() : 0;
        if (field.equals(LIMIT)) amplifier = object.has("broadcast") && object.get("broadcast").getAsBoolean() ? 1 : 0;
        if (field.equals(REMOVAL) && object.has("purge") && object.get("purge").getAsBoolean()) {
            if (op.equals("hide")) {
                problems.add(new Problem(file, line, where + "purge needs op remove", true));
                return null;
            }
            duration = 1;
        }
        if (field.equals(EFFECT) && op.equals("add") && duration <= 0) {
            problems.add(new Problem(file, line, where + "an effect needs a \"duration\" in ticks", true));
            return null;
        }
        boolean needsValue = !op.equals("remove") && !op.equals("replace") && !op.equals("hide") && !link
                && !field.equals(TOOLTIP) && !field.equals(LEFTOVER) && !field.equals(EFFECT) && !field.equals(REMOVAL);
        double value = op.equals("depends_on") || op.equals("convert") || link || field.equals(EFFECT) ? 1 : 0;
        if (needsValue || object.has("value")) {
            JsonElement raw = object.get("value");
            try {
                if (raw == null) throw new IllegalStateException();
                value = raw.isJsonPrimitive() && raw.getAsJsonPrimitive().isBoolean() ? (raw.getAsBoolean() ? 1 : 0) : raw.getAsDouble();
            } catch (RuntimeException broken) {
                problems.add(new Problem(file, line, where + "\"value\" must be a number", true));
                return null;
            }
            if (Double.isNaN(value) || Double.isInfinite(value)) {
                problems.add(new Problem(file, line, where + "\"value\" must be a finite number", true));
                return null;
            }
        }
        if (field.equals(Tools.TIER) && !Tools.validLevel(value)) {
            problems.add(new Problem(file, line, where + "tool.tier needs a value from 0 to " + (Tools.NAMES.size() - 1) + ": " + String.join(", ", Tools.NAMES), true));
            return null;
        }
        String slot = text(object, "slot").toLowerCase(Locale.ROOT);
        StatLine.Op operation = null;
        String modifier = null;
        String operationText = text(object, "operation");
        String modifierText = text(object, "modifier_id");
        if (!operationText.isEmpty() || !modifierText.isEmpty()) {
            if (mobRule || attribute.isEmpty()) {
                problems.add(new Problem(file, line, where + "\"operation\" and \"modifier_id\" are for item attribute changes", true));
                return null;
            }
            if (!operationText.isEmpty()) {
                operation = operation(operationText);
                if (operation == null) {
                    problems.add(new Problem(file, line, where + "unknown operation \"" + operationText + "\". Known: " + String.join(", ", OPERATIONS), true));
                    return null;
                }
                if (!OPERATION_OPS.contains(op)) {
                    problems.add(new Problem(file, line, where + "\"operation\" works with ops " + String.join(", ", OPERATION_OPS), true));
                    return null;
                }
                if (operation == StatLine.Op.ADD) operation = null;
            }
            if (!modifierText.isEmpty()) {
                modifier = modifierId(modifierText);
                if (modifier == null) {
                    problems.add(new Problem(file, line, where + "\"modifier_id\" must look like namespace:path, using a-z, 0-9, _ . - and / in the path", true));
                    return null;
                }
                if (!MODIFIER_OPS.contains(op)) {
                    problems.add(new Problem(file, line, where + "\"modifier_id\" works with ops " + String.join(", ", MODIFIER_OPS), true));
                    return null;
                }
            }
        }
        return new Change(attribute.isEmpty() ? null : attribute, field.isEmpty() ? null : field, slot.isEmpty() ? "auto" : slot, op, value, target.isEmpty() ? null : target,
                words.isEmpty() ? null : words, match, lineAt, duration, amplifier, operation, modifier);
    }

    public static StatLine.Op operation(String text) {
        return switch (text.trim().toLowerCase(Locale.ROOT)) {
            case "add_value", "addition", "add" -> StatLine.Op.ADD;
            case "add_multiplied_base", "multiply_base" -> StatLine.Op.MULTIPLY_BASE;
            case "add_multiplied_total", "multiply_total" -> StatLine.Op.MULTIPLY_TOTAL;
            default -> null;
        };
    }

    public static String operationName(StatLine.Op op) {
        return OPERATIONS.get(op.ordinal());
    }

    public static String modifierId(String text) {
        String clean = text.trim();
        if (!clean.contains(":")) clean = "minecraft:" + clean;
        return MODIFIER_ID.matcher(clean).matches() ? clean : null;
    }

    private static List<String> ops(Select select, String field) {
        if (select.block()) return BLOCK_FIELDS.get(field);
        if (select.recipe()) return RECIPE_FIELDS.get(field);
        if (select.mob()) return field.isEmpty() ? MOB_OPS : MOB_FIELDS.getOrDefault(field, NUMBER);
        return field.isEmpty() ? ATTRIBUTE_OPS : FIELD_OPS.get(field);
    }

    private static boolean samePattern(Pattern one, Pattern two) {
        return Objects.equals(patternKey(one), patternKey(two));
    }

    private static String patternKey(Pattern pattern) {
        return pattern == null ? null : pattern.flags() + ":" + pattern.pattern();
    }

    static String text(JsonObject object, String key) {
        JsonElement value = object.get(key);
        return value != null && value.isJsonPrimitive() ? value.getAsString().trim() : "";
    }
}
