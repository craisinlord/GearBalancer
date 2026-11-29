package com.craisinlord.gearbalancer.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.ToDoubleFunction;
import java.util.regex.Pattern;

public final class RuleMath {
    public static final String NAMESPACE = "gear_balancer";
    private static final Pattern UNSAFE = Pattern.compile("[^a-z0-9_.-]");

    public record Step(Rules.Rule rule, Rules.Change change, String modifierId) { }

    public record Drift(String rule, String item, String attribute, double was, double now) { }

    public interface DriftSink {
        void drift(Drift drift);
    }

    private RuleMath() {
    }

    public static List<Step> steps(Rules.Rule rule) {
        List<Step> out = new ArrayList<>(rule.changes().size());
        for (int index = 0; index < rule.changes().size(); index++) out.add(new Step(rule, rule.changes().get(index), modifierId(rule, rule.changes().get(index), index)));
        return out;
    }

    public static String modifierId(Rules.Rule rule, Rules.Change change, int index) {
        if (change.modifier() != null) return change.modifier();
        String clean = UNSAFE.matcher(rule.id().toLowerCase(Locale.ROOT)).replaceAll("_");
        return NAMESPACE + ":" + clean + "/" + index;
    }

    public static String slotFor(List<StatLine> lines, String attribute, String wanted, String worn) {
        if (!wanted.equals("auto")) return wanted;
        List<StatLine> own = new ArrayList<>();
        for (StatLine line : lines) if (line.attribute().equals(attribute)) own.add(line);
        if (!own.isEmpty()) return Slots.primary(own, worn);
        return Slots.primary(lines, worn);
    }

    public static double shown(List<StatLine> lines, String attribute, String slot, double base) {
        return StatMath.total(base, matching(lines, attribute, slot));
    }

    private static List<StatLine> matching(List<StatLine> lines, String attribute, String slot) {
        List<StatLine> out = new ArrayList<>();
        for (StatLine line : lines) if (covers(line, attribute, slot)) out.add(line);
        return out;
    }

    private static boolean covers(StatLine line, String attribute, String slot) {
        return line.attribute().equals(attribute) && (line.slot().equals(slot) || Slots.matches(line.slot(), slot));
    }

    public static boolean withBase(String attribute, String slot) {
        return Keys.WITH_PLAYER_BASE.contains(attribute) && slot.equals("mainhand");
    }

    public static double tableValue(List<StatLine> lines, String attribute, String slot, double base) {
        if (withBase(attribute, slot)) return shown(lines, attribute, slot, base);
        double adds = 0;
        for (StatLine line : matching(lines, attribute, slot)) if (line.op() == StatLine.Op.ADD) adds += line.amount();
        return adds;
    }

    public static List<StatLine> apply(List<StatLine> lines, List<Step> steps, ToDoubleFunction<String> base, String worn, String item, DriftSink drift) {
        List<StatLine> out = new ArrayList<>(lines);
        for (Step step : steps) {
            Rules.Change change = step.change();
            if (change.isField()) continue;
            String attribute = change.attribute();
            String slot = slotFor(out, attribute, change.slot(), worn);
            double b = base.applyAsDouble(attribute);
            Double was = step.rule().was().get(item);
            if (was != null && drift != null) {
                double now = tableValue(out, attribute, slot, b);
                if (!StatMath.nearShown(now, was, 2)) drift.drift(new Drift(step.rule().id(), item, attribute, was, now));
            }
            one(out, step, attribute, slot, b, base);
        }
        return out;
    }

    private static String lineId(Step step, String slot) {
        if (step.change().modifier() != null) return step.modifierId();
        return step.modifierId() + "/" + UNSAFE.matcher(slot.toLowerCase(Locale.ROOT)).replaceAll("_");
    }

    private static void one(List<StatLine> out, Step step, String attribute, String slot, double base, ToDoubleFunction<String> bases) {
        Rules.Change change = step.change();
        double value = change.value();
        String own = change.modifier();
        if (change.operation() != null) {
            multiplied(out, step, attribute, slot, change.operation());
            return;
        }
        switch (change.op()) {
            case "remove" -> out.removeIf(line -> covers(line, attribute, slot) && (own == null || line.modifierId().equals(own)));
            case "set_raw" -> {
                String keep = null;
                for (StatLine line : out) if (keep == null && line.attribute().equals(attribute) && line.slot().equals(slot) && line.op() == StatLine.Op.ADD) keep = line.modifierId();
                out.removeIf(line -> covers(line, attribute, slot));
                out.add(new StatLine(slot, attribute, StatLine.Op.ADD, value, own != null ? own : keep != null ? keep : lineId(step, slot)));
            }
            case "add" -> fold(out, step, attribute, slot, value);
            case "depends_on" -> {
                String from = change.target();
                double part = shown(out, from, slot, bases.applyAsDouble(from)) - bases.applyAsDouble(from);
                if (Math.abs(part * value) > 1.0e-12) fold(out, step, attribute, slot, part * value);
            }
            case "convert" -> {
                String to = change.target();
                double part = shown(out, attribute, slot, base) - base;
                out.removeIf(line -> covers(line, attribute, slot));
                if (Math.abs(part * value) > 1.0e-12) fold(out, step, to, slot, part * value);
            }
            case "multiply_base", "multiply_total" -> {
                if (own != null) out.removeIf(line -> covers(line, attribute, slot) && line.modifierId().equals(own));
                out.add(new StatLine(slot, attribute, change.op().equals("multiply_base") ? StatLine.Op.MULTIPLY_BASE : StatLine.Op.MULTIPLY_TOTAL, value, lineId(step, slot)));
            }
            case "set_shown", "scale_shown" -> {
                if (change.op().equals("scale_shown") && matching(out, attribute, slot).isEmpty()) break;
                if (!withBase(attribute, slot)) {
                    double now = tableValue(out, attribute, slot, 0);
                    double delta = (change.op().equals("set_shown") ? value : now * value) - now;
                    if (Math.abs(delta) > 1.0e-12) fold(out, step, attribute, slot, delta);
                    break;
                }
                double now = shown(out, attribute, slot, base);
                double wanted = change.op().equals("set_shown") ? value : now * value;
                List<StatLine> lines = matching(out, attribute, slot);
                double adds = 0;
                double multiplyBase = 0;
                double multiplyTotal = 1;
                for (StatLine line : lines) {
                    switch (line.op()) {
                        case ADD -> adds += line.amount();
                        case MULTIPLY_BASE -> multiplyBase += line.amount();
                        case MULTIPLY_TOTAL -> multiplyTotal *= 1 + line.amount();
                    }
                }
                double factor = (1 + multiplyBase) * multiplyTotal;
                if (Math.abs(factor) < 1.0e-9) {
                    out.removeIf(line -> covers(line, attribute, slot));
                    out.add(new StatLine(slot, attribute, StatLine.Op.ADD, wanted - base, lineId(step, slot)));
                } else {
                    double delta = wanted / factor - (base + adds);
                    if (Math.abs(delta) > 1.0e-12) fold(out, step, attribute, slot, delta);
                }
            }
            default -> {
            }
        }
    }

    // A change with its own percent operation works on the sum of the item's lines of that operation
    private static void multiplied(List<StatLine> out, Step step, String attribute, String slot, StatLine.Op op) {
        Rules.Change change = step.change();
        String own = change.modifier();
        double now = 0;
        boolean any = false;
        for (StatLine line : out) {
            if (covers(line, attribute, slot) && line.op() == op && (own == null || line.modifierId().equals(own))) {
                now += line.amount();
                any = true;
            }
        }
        double delta = switch (change.op()) {
            case "set_shown" -> change.value() - now;
            case "scale_shown" -> any ? now * change.value() - now : 0;
            default -> change.value();
        };
        if (Math.abs(delta) > 1.0e-12) fold(out, step, attribute, slot, op, delta);
    }

    private static void fold(List<StatLine> out, Step step, String attribute, String slot, double delta) {
        fold(out, step, attribute, slot, StatLine.Op.ADD, delta);
    }

    private static void fold(List<StatLine> out, Step step, String attribute, String slot, StatLine.Op op, double delta) {
        String own = step.change().modifier();
        for (int index = 0; index < out.size(); index++) {
            StatLine line = out.get(index);
            if (line.attribute().equals(attribute) && line.slot().equals(slot) && (own != null ? line.modifierId().equals(own) : line.op() == op)) {
                out.set(index, new StatLine(line.slot(), attribute, op, (line.op() == op ? line.amount() : 0) + delta, line.modifierId()));
                return;
            }
        }
        out.add(new StatLine(slot, attribute, op, delta, lineId(step, slot)));
    }

    public static boolean scales(Rules.Change change) {
        return change.op().equals("multiply") || change.op().equals("offset");
    }

    public static double field(double current, Rules.Change change) {
        double value = change.value();
        return switch (change.op()) {
            case "set" -> value;
            case "multiply" -> current * value;
            case "offset" -> current + value;
            default -> Double.NaN;
        };
    }
}
