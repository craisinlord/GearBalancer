package com.craisinlord.gearbalancer.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public final class Guns {
    public static final String DAMAGE = "gun.damage";
    public static final String MULTIPLIER = "gun.multiplier";
    public static final String RATE = "gun.rate";
    public static final String PELLETS = "gun.pellets";
    public static final String PEN = "gun.armor_pen";
    public static final String SPREAD = "gun.spread";
    public static final String CRIT = "gun.crit_chance";
    public static final String BURST = "gun.burst";
    public static final String FALLOFF_START = "gun.falloff_start";
    public static final String FALLOFF_END = "gun.falloff_end";
    public static final String FALLOFF_MIN = "gun.falloff_min";
    public static final String EXTRA = "gun.extra_projectiles";
    public static final String SCALING = "gun.scaling";
    public static final String SHOTS = "gun.shots";
    public static final String EACH = "gun.each";
    public static final String PER_SECOND = "gun.per_second";
    public static final String RPM = "gun.rpm";
    public static final String FIXED = "gun.fixed";
    public static final double TICKS = 20;

    public static final List<String> FIELDS = List.of(DAMAGE, RATE, PELLETS, PEN, SPREAD, CRIT);
    public static final List<String> COLUMNS = List.of(Keys.RANGED, PELLETS, SHOTS, PEN, CRIT, SPREAD);

    public record Edit(String field, String op, double value) { }

    private Guns() {
    }

    public static boolean is(Entry entry) {
        return entry.plain.containsKey(DAMAGE);
    }

    public static boolean editable(Map<String, Double> plain) {
        return plain.containsKey(DAMAGE) && !plain.containsKey(FIXED);
    }

    public static double shots(double rate) {
        return TICKS / Math.max(1, rate);
    }

    public static double apply(String field, double current, Rules.Change change) {
        double next = RuleMath.field(current, change);
        if (Double.isNaN(next)) return current;
        return clamp(field, next);
    }

    public static double clamp(String field, double value) {
        return switch (field) {
            case RATE, PELLETS -> Math.max(1, Math.round(value));
            case CRIT -> Math.max(0, Math.min(1, value));
            default -> Math.max(0, value);
        };
    }

    public static void stats(Entry entry) {
        Map<String, Double> plain = entry.plain;
        double damage = plain.get(DAMAGE);
        double multiplier = plain.getOrDefault(MULTIPLIER, 1.0);
        double pellets = plain.getOrDefault(PELLETS, 1.0);
        boolean each = plain.getOrDefault(EACH, 0.0) > 0;
        List<String> reasons = new ArrayList<>();
        if (multiplier != 1) reasons.add("gun_multiplier:" + Csv.number(StatMath.round(damage)) + " × " + Csv.number(StatMath.round(multiplier)));
        if (plain.getOrDefault(SCALING, 0.0) > 0) reasons.add("gun_scaling");
        if (plain.getOrDefault(EXTRA, 0.0) > 0) reasons.add("gun_extra:" + Csv.number(plain.get(EXTRA)));
        if (pellets > 1) reasons.add((each ? "gun_each:" : "gun_split:") + Csv.number(pellets));
        if (plain.containsKey(FIXED)) reasons.add("gun_fixed");
        double shot = damage * multiplier * (each ? pellets : 1);
        entry.stats.put(Keys.RANGED, new Stat(shot, damage, Confidence.EXACT, List.copyOf(reasons)));
        entry.stats.put(PELLETS, new Stat(pellets, pellets, Confidence.EXACT, List.of()));
        if (plain.containsKey(PEN)) entry.stats.put(PEN, new Stat(plain.get(PEN), plain.get(PEN), Confidence.EXACT, List.of()));
        if (plain.containsKey(CRIT)) entry.stats.put(CRIT, new Stat(plain.get(CRIT) * 100, plain.get(CRIT), Confidence.EXACT, List.of()));
        if (plain.containsKey(SPREAD)) entry.stats.put(SPREAD, new Stat(plain.get(SPREAD), plain.get(SPREAD), Confidence.EXACT, List.of()));
        List<String> rate = new ArrayList<>();
        double shots;
        if (plain.containsKey(PER_SECOND)) {
            shots = plain.get(PER_SECOND);
            if (plain.containsKey(RPM)) rate.add("gun_rpm:" + Csv.number(plain.get(RPM)));
        } else if (plain.containsKey(RATE)) {
            shots = shots(plain.get(RATE));
            rate.add("gun_rate:" + Csv.number(plain.get(RATE)));
        } else {
            return;
        }
        if (plain.getOrDefault(BURST, 0.0) > 1) rate.add("gun_burst:" + Csv.number(plain.get(BURST)));
        entry.stats.put(SHOTS, new Stat(shots, plain.getOrDefault(RATE, shots), Confidence.EXACT, List.copyOf(rate)));
        entry.stats.put(Keys.DPS, new Stat(shot * shots, shot * shots, Confidence.EXACT, List.copyOf(reasons)));
    }

    public static double tacz(int rpm) {
        long interval = 60000L / Math.max(1, Math.min(1200, rpm));
        return 1000.0 / interval;
    }

    public static int hits(double health, double shot) {
        return Plot.hits(health, shot);
    }

    public static Edit cell(String column, String op, double shown, Map<String, Double> plain) {
        double multiplier = plain.getOrDefault(MULTIPLIER, 1.0);
        String field = field(column);
        if (field == null) return null;
        if (op.equals("set")) {
            double value = switch (column) {
                case Keys.RANGED -> shown / (multiplier == 0 ? 1 : multiplier);
                case SHOTS -> shown <= 0 ? -1 : Math.max(1, Math.round(TICKS / shown));
                case CRIT -> shown / 100;
                default -> shown;
            };
            return value < 0 ? null : new Edit(field, "set", value);
        }
        if (op.equals("scale")) {
            if (shown <= 0 && column.equals(SHOTS)) return null;
            return new Edit(field, "multiply", column.equals(SHOTS) ? 1 / shown : shown);
        }
        if (op.equals("add")) {
            return switch (column) {
                case SHOTS -> null;
                case Keys.RANGED -> new Edit(field, "offset", shown / (multiplier == 0 ? 1 : multiplier));
                case CRIT -> new Edit(field, "offset", shown / 100);
                default -> new Edit(field, "offset", shown);
            };
        }
        return null;
    }

    public static String field(String column) {
        return switch (column) {
            case Keys.RANGED -> DAMAGE;
            case SHOTS -> RATE;
            case PELLETS, PEN, CRIT, SPREAD -> column;
            default -> null;
        };
    }
}
