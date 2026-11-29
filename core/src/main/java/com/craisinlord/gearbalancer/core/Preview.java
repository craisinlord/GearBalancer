package com.craisinlord.gearbalancer.core;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.ToDoubleFunction;

public final class Preview {
    private static final List<String> PLAIN = plain();

    private Preview() {
    }

    public static List<RuleMath.Step> steps(List<Rules.Rule> rules, Rules.Facts facts) {
        List<RuleMath.Step> out = new ArrayList<>();
        for (Rules.Rule rule : rules) {
            if (rule.select().test(facts) && !rule.select().needsStack()) out.addAll(RuleMath.steps(rule));
        }
        return out;
    }

    public static List<RuleMath.Step> steps(List<Rules.Rule> rules, List<List<RuleMath.Step>> built, Rules.Facts facts) {
        List<RuleMath.Step> out = new ArrayList<>();
        for (int index = 0; index < rules.size(); index++) {
            Rules.Rule rule = rules.get(index);
            if (rule.select().test(facts) && !rule.select().needsStack()) out.addAll(built.get(index));
        }
        return out;
    }

    public static List<RuleMath.Step> steps(List<Rules.Rule> rules, List<List<RuleMath.Step>> built, Index index, Rules.Facts facts) {
        List<RuleMath.Step> out = new ArrayList<>();
        for (int at : index.candidates(facts.id())) {
            Rules.Rule rule = rules.get(at);
            if (rule.select().test(facts) && !rule.select().needsStack()) out.addAll(built.get(at));
        }
        return out;
    }

    public record Index(Map<String, int[]> byId, int[] broad) {
        public static Index of(List<Rules.Rule> rules) {
            Map<String, List<Integer>> ids = new HashMap<>();
            List<Integer> wide = new ArrayList<>();
            for (int at = 0; at < rules.size(); at++) {
                Rules.Select select = rules.get(at).select();
                if (select.empty() || select.mob() || select.block() || select.recipe()) continue;
                if (select.items().isEmpty()) wide.add(at);
                else for (String id : select.items()) ids.computeIfAbsent(id, key -> new ArrayList<>()).add(at);
            }
            Map<String, int[]> byId = new HashMap<>();
            ids.forEach((id, list) -> byId.put(id, list.stream().mapToInt(Integer::intValue).toArray()));
            return new Index(byId, wide.stream().mapToInt(Integer::intValue).toArray());
        }

        public int[] candidates(String id) {
            int[] named = byId.get(id);
            if (named == null) return broad;
            int[] out = new int[named.length + broad.length];
            int one = 0;
            int two = 0;
            int at = 0;
            while (one < named.length || two < broad.length) {
                if (two >= broad.length || one < named.length && named[one] < broad[two]) out[at++] = named[one++];
                else out[at++] = broad[two++];
            }
            return out;
        }
    }

    public static List<List<RuleMath.Step>> build(List<Rules.Rule> rules) {
        List<List<RuleMath.Step>> out = new ArrayList<>(rules.size());
        for (Rules.Rule rule : rules) out.add(RuleMath.steps(rule));
        return out;
    }

    private static List<String> plain() {
        List<String> out = new ArrayList<>(List.of(Keys.DURABILITY, Keys.STACK, Keys.FOOD, Keys.SATURATION, Keys.FIRE));
        out.addAll(Guns.FIELDS);
        out.addAll(List.of(Bows.ARROW_ITEM, Bows.SCALE, Bows.TRIDENT));
        out.addAll(Tools.MINING);
        return List.copyOf(out);
    }

    private static List<StatLine> curios(Entry entry, List<RuleMath.Step> steps, ToDoubleFunction<String> base) {
        List<StatLine> start = entry.bareCurios();
        if (start.isEmpty()) return new ArrayList<>(entry.curios);
        Map<String, List<StatLine>> slots = new LinkedHashMap<>();
        for (StatLine line : start) slots.computeIfAbsent(line.slot(), key -> new ArrayList<>()).add(line);
        List<StatLine> out = new ArrayList<>();
        slots.forEach((slot, lines) -> {
            List<RuleMath.Step> here = new ArrayList<>();
            for (RuleMath.Step step : steps) {
                String wanted = step.change().slot();
                if (step.change().isField() || wanted == null || !(wanted.equals("curio") || wanted.equals(slot))) continue;
                here.add(new RuleMath.Step(step.rule(), step.change().withSlot(slot), step.modifierId()));
            }
            List<StatLine> real = new ArrayList<>();
            for (StatLine line : lines) if (!line.attribute().equals("curio")) real.add(line);
            List<StatLine> next = here.isEmpty() ? real : RuleMath.apply(real, here, base, slot, entry.id, null);
            if (next.isEmpty()) out.add(new StatLine(slot, "curio", StatLine.Op.ADD, 0, "gear_balancer:slot"));
            else out.addAll(next);
        });
        return out;
    }

    public static Entry apply(Entry entry, List<Rules.Rule> rules, Rules.Facts facts, ToDoubleFunction<String> base, String worn) {
        return apply(entry, steps(rules, facts), base, worn);
    }

    public static Entry apply(Entry entry, List<RuleMath.Step> steps, ToDoubleFunction<String> base, String worn) {
        Entry out = entry.copy();
        List<RuleMath.Step> attributes = new ArrayList<>();
        for (RuleMath.Step step : steps) if (!step.change().isField() && !step.change().slot().startsWith("curio")) attributes.add(step);
        out.after = RuleMath.apply(entry.bare(), attributes, base, worn, entry.id, null);
        out.curios = curios(entry, steps, base);
        for (String key : PLAIN) {
            Double original = entry.barePlain(key);
            if (original != null) out.plain.put(key, original);
            else out.plain.remove(key);
        }
        out.tier = entry.bareTier();
        for (RuleMath.Step step : steps) {
            Rules.Change change = step.change();
            if (!change.isField()) continue;
            if (Projectiles.is(change.field())) {
                Projectiles.preview(out.plain, change);
                continue;
            }
            if (Tools.is(change.field())) {
                Tools.preview(out, change);
                continue;
            }
            if (Guns.FIELDS.contains(change.field())) {
                Double current = out.plain.get(change.field());
                if (current != null && Guns.editable(out.plain)) out.plain.put(change.field(), Guns.apply(change.field(), current, change));
                continue;
            }
            String key = switch (change.field()) {
                case Rules.MAX_DAMAGE -> Keys.DURABILITY;
                case Rules.MAX_STACK_SIZE -> Keys.STACK;
                case Rules.NUTRITION -> Keys.FOOD;
                case Rules.SATURATION -> Keys.SATURATION;
                case Rules.FIRE_RESISTANT -> Keys.FIRE;
                default -> null;
            };
            if (key == null) {
                if (change.field().equals(Rules.FOOD)) {
                    out.plain.remove(Keys.FOOD);
                    out.plain.remove(Keys.SATURATION);
                }
                continue;
            }
            if (!out.plain.containsKey(key) && !key.equals(Keys.STACK) && !key.equals(Keys.FIRE) && RuleMath.scales(change)) continue;
            double current = out.plain.getOrDefault(key, key.equals(Keys.STACK) ? 1.0 : 0.0);
            double next = key.equals(Keys.FIRE) ? (change.op().equals("remove") ? 0 : change.value()) : RuleMath.field(current, change);
            if (Double.isNaN(next) || key.equals(Keys.FIRE) && next < 0.5) out.plain.remove(key);
            else out.plain.put(key, key.equals(Keys.SATURATION) ? next : Math.round(next));
        }
        if (out.plain.containsKey(Keys.DURABILITY)) {
            if (entry.barePlain(Keys.DURABILITY) == null && out.plain.getOrDefault(Keys.STACK, 1.0) > 1) out.plain.remove(Keys.DURABILITY);
            else out.plain.put(Keys.STACK, 1.0);
        }
        return out;
    }
}
