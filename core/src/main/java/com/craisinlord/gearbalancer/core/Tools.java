package com.craisinlord.gearbalancer.core;

import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class Tools {
    public static final String SPEED = "tool.speed";
    public static final String TIER = "tool.tier";
    public static final List<String> FIELDS = List.of(SPEED, TIER);
    public static final List<String> NAMES = List.of("wooden", "stone", "iron", "diamond", "netherite");
    public static final List<String> MINING = List.of(Keys.MINE_STONE, Keys.MINE_LOG, Keys.MINE_DIRT);

    private Tools() {
    }

    public static boolean is(String field) {
        return FIELDS.contains(field);
    }

    public static boolean column(String column) {
        return MINING.contains(column) || column.equals(Sheet.TIER);
    }

    public static boolean validLevel(double value) {
        return value >= 0 && value < NAMES.size() && value == Math.rint(value);
    }

    public static int level(String typed) {
        String text = typed == null ? "" : typed.trim().toLowerCase(Locale.ROOT);
        if (text.equals("wood")) return 0;
        int named = NAMES.indexOf(text);
        if (named >= 0) return named;
        try {
            double number = Double.parseDouble(text);
            return validLevel(number) ? (int) number : -1;
        } catch (NumberFormatException broken) {
            return -1;
        }
    }

    public static int level(List<Rules.Change> changes) {
        int out = -1;
        for (Rules.Change change : changes) if (TIER.equals(change.field()) && validLevel(change.value())) out = (int) change.value();
        return out;
    }

    public static double normal(Map<String, Double> plain) {
        double out = 0;
        for (String key : MINING) {
            Double value = plain.get(key);
            if (value != null && value > 1 && value > out) out = value;
        }
        return out;
    }

    public static double factor(double normal, List<Rules.Change> changes) {
        if (!(normal > 1)) return 1;
        return Projectiles.factor(normal, changes, SPEED);
    }

    public static double scaled(double base, double factor, double bonus) {
        if (!(base > 1) || factor == 1) return 1;
        double total = base + bonus;
        return total > 0 ? (base * factor + bonus) / total : 1;
    }

    public static double corrected(double base, double observed, double factor, double bonus) {
        if (!(base > 1)) return 1;
        double now = observed > 1 ? observed + bonus : observed;
        return now > 0 ? (base * factor + bonus) / now : 1;
    }

    public static void read(Entry entry, List<Rules.Change> changes) {
        for (String key : MINING) if (entry.plain.containsKey(key)) entry.rulelessPlain.put(key, entry.plain.get(key));
        entry.rulelessTier = entry.tier;
        if (Projectiles.touches(changes, SPEED)) scale(entry.plain, factor(normal(entry.plain), changes));
        int level = level(changes);
        if (level >= 0) entry.tier = NAMES.get(level);
    }

    public static void preview(Entry out, Rules.Change change) {
        if (TIER.equals(change.field())) {
            if (validLevel(change.value()) && !out.tier.isEmpty()) out.tier = NAMES.get((int) change.value());
            return;
        }
        if (SPEED.equals(change.field())) scale(out.plain, factor(normal(out.plain), List.of(change)));
    }

    private static void scale(Map<String, Double> plain, double factor) {
        if (factor == 1) return;
        for (String key : MINING) {
            Double value = plain.get(key);
            if (value != null && value > 1) plain.put(key, value * factor);
        }
    }

    public static String field(Entry entry, String column) {
        if (!entry.kinds.contains("tool") && normal(entry.plain) <= 0) return null;
        if (column.equals(Sheet.TIER)) return entry.tier == null || entry.tier.isEmpty() ? null : TIER;
        if (!MINING.contains(column)) return null;
        Double value = entry.plain.get(column);
        return value != null && value > 1 ? SPEED : null;
    }

    public static Guns.Edit edit(Entry entry, String column, String op, double shown) {
        String field = field(entry, column);
        if (field == null) return null;
        if (field.equals(TIER)) return op.equals("set") && validLevel(shown) ? new Guns.Edit(TIER, "set", shown) : null;
        double unit = entry.plain.get(column) / normal(entry.plain);
        if (!(unit > 0)) return null;
        return switch (op) {
            case "set" -> shown <= 0 ? null : new Guns.Edit(SPEED, "set", shown / unit);
            case "scale" -> shown <= 0 ? null : new Guns.Edit(SPEED, "multiply", shown);
            case "add" -> new Guns.Edit(SPEED, "offset", shown / unit);
            default -> null;
        };
    }
}
