package com.craisinlord.gearbalancer.core;

import java.util.List;
import java.util.Map;

public final class Projectiles {
    public static final String ARROW = "arrow.damage";
    public static final String BOW = "bow.full_draw";
    public static final String TRIDENT = "trident.damage";
    public static final List<String> FIELDS = List.of(ARROW, BOW, TRIDENT);
    public static final double TRIDENT_BASE = 8;
    private static final double SHAVE = 1.0e-6;

    private Projectiles() {
    }

    public static boolean is(String field) {
        return FIELDS.contains(field);
    }

    public static double apply(double current, List<Rules.Change> changes, String field) {
        double out = current;
        for (Rules.Change change : changes) {
            if (!field.equals(change.field())) continue;
            double next = RuleMath.field(out, change);
            if (!Double.isNaN(next) && !Double.isInfinite(next)) out = Math.max(0, next);
        }
        return out;
    }

    public static double factor(double original, List<Rules.Change> changes, String field) {
        if (!(original > 0)) return 1;
        return apply(original, changes, field) / original;
    }

    public static double shave(double factor) {
        return factor == 1 ? 1 : factor * (1 - SHAVE);
    }

    public static boolean hooked(String field) {
        return is(field) || Tools.is(field);
    }

    public static boolean column(String column) {
        return Guns.field(column) != null || Tools.column(column);
    }

    public static boolean touches(List<Rules.Change> changes, String field) {
        for (Rules.Change change : changes) if (field.equals(change.field())) return true;
        return false;
    }

    public static void read(Map<String, Double> plain, Map<String, Double> ruleless, List<Rules.Change> changes) {
        if (plain.containsKey(Bows.ARROW_ITEM)) {
            ruleless.put(Bows.ARROW_ITEM, plain.get(Bows.ARROW_ITEM));
            if (touches(changes, ARROW)) plain.put(Bows.ARROW_ITEM, apply(plain.get(Bows.ARROW_ITEM), changes, ARROW));
        }
        if (plain.containsKey(Bows.SPEED) || plain.containsKey(Bows.DAMAGE)) {
            ruleless.put(Bows.SCALE, 1.0);
            plain.put(Bows.SCALE, factor(Bows.normal(plain), changes, BOW));
        }
        if (plain.containsKey(Bows.TRIDENT)) {
            ruleless.put(Bows.TRIDENT, plain.get(Bows.TRIDENT));
            if (touches(changes, TRIDENT)) plain.put(Bows.TRIDENT, apply(plain.get(Bows.TRIDENT), changes, TRIDENT));
        }
    }

    public static void preview(Map<String, Double> plain, Rules.Change change) {
        List<Rules.Change> one = List.of(change);
        switch (change.field()) {
            case ARROW -> {
                if (plain.containsKey(Bows.ARROW_ITEM)) plain.put(Bows.ARROW_ITEM, apply(plain.get(Bows.ARROW_ITEM), one, ARROW));
            }
            case BOW -> {
                double normal = Bows.normal(plain);
                if (!(normal > 0)) return;
                double scale = plain.getOrDefault(Bows.SCALE, 1.0);
                plain.put(Bows.SCALE, apply(normal * scale, one, BOW) / normal);
            }
            case TRIDENT -> {
                if (plain.containsKey(Bows.TRIDENT)) plain.put(Bows.TRIDENT, apply(plain.get(Bows.TRIDENT), one, TRIDENT));
            }
            default -> {
            }
        }
    }

    public static String field(Entry entry, String column) {
        if (Tools.column(column)) return Tools.field(entry, column);
        if (Guns.is(entry)) return Guns.editable(entry.plain) ? Guns.field(column) : null;
        if (!column.equals(Keys.RANGED)) return null;
        if (Bows.is(entry)) return BOW;
        if (Bows.isArrow(entry)) return ARROW;
        if (Bows.isTrident(entry)) return TRIDENT;
        return null;
    }

    public static Guns.Edit edit(Entry entry, String column, String op, double shown) {
        if (Tools.column(column)) return Tools.edit(entry, column, op, shown);
        if (Guns.is(entry)) return Guns.editable(entry.plain) ? Guns.cell(column, op, shown, entry.plain) : null;
        String field = field(entry, column);
        if (field == null) return null;
        double unit = switch (field) {
            case ARROW -> Bows.BOW_SPEED;
            case BOW -> {
                double now = Bows.unscaled(entry.plain);
                yield now > 0 ? now / Bows.normal(entry.plain) : 0;
            }
            default -> 1;
        };
        if (!(unit > 0)) return null;
        return switch (op) {
            case "set" -> shown < 0 ? null : new Guns.Edit(field, "set", shown / unit);
            case "scale" -> shown < 0 ? null : new Guns.Edit(field, "multiply", shown);
            case "add" -> new Guns.Edit(field, "offset", shown / unit);
            default -> null;
        };
    }
}
