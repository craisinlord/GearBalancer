package com.craisinlord.gearbalancer.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class MobMath {
    public record Modifier(String attribute, String id, StatLine.Op op, double amount) { }

    public record Result(Map<String, Double> bases, List<Modifier> modifiers, Double explosion) { }

    private MobMath() {
    }

    public static List<RuleMath.Step> steps(List<Rules.Rule> rules, Rules.MobFacts facts) {
        List<RuleMath.Step> out = new ArrayList<>();
        for (Rules.Rule rule : rules) {
            if (!rule.select().mob()) continue;
            if (!rule.select().testMob(facts)) continue;
            out.addAll(RuleMath.steps(rule));
        }
        return out;
    }

    public static Result apply(Map<String, Double> originalBases, Double originalExplosion, List<RuleMath.Step> steps) {
        Map<String, Double> bases = new LinkedHashMap<>();
        List<Modifier> modifiers = new ArrayList<>();
        Double explosion = null;
        for (RuleMath.Step step : steps) {
            Rules.Change change = step.change();
            if (change.isField()) {
                if (!Rules.EXPLOSION.equals(change.field())) continue;
                double current = explosion != null ? explosion : originalExplosion == null ? 3 : originalExplosion;
                explosion = Math.max(0, RuleMath.field(current, change));
                continue;
            }
            String attribute = change.attribute();
            double current = bases.containsKey(attribute) ? bases.get(attribute) : originalBases.getOrDefault(attribute, 0.0);
            switch (change.op()) {
                case "set_base" -> bases.put(attribute, change.value());
                case "scale_base" -> bases.put(attribute, current * change.value());
                case "offset_base" -> bases.put(attribute, current + change.value());
                case "add" -> modifiers.add(new Modifier(attribute, step.modifierId(), StatLine.Op.ADD, change.value()));
                case "multiply_base" -> modifiers.add(new Modifier(attribute, step.modifierId(), StatLine.Op.MULTIPLY_BASE, change.value()));
                case "multiply_total" -> modifiers.add(new Modifier(attribute, step.modifierId(), StatLine.Op.MULTIPLY_TOTAL, change.value()));
                case "copy" -> bases.putIfAbsent(attribute, current);
                default -> {
                }
            }
        }
        return new Result(bases, modifiers, explosion);
    }

    public static double keepShare(double health, double oldMax, double newMax) {
        if (!(oldMax > 0) || !(newMax > 0)) return Math.min(health, Math.max(newMax, 0));
        return Math.max(Math.min(newMax, health / oldMax * newMax), health > 0 ? Math.min(newMax, 1.0e-3) : 0);
    }
}
