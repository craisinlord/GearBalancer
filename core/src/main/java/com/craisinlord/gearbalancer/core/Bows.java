package com.craisinlord.gearbalancer.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public final class Bows {
    public static final String DAMAGE = "bow.damage";
    public static final String DRAW = "bow.draw";
    public static final String LOAD = "bow.load";
    public static final String GAP = "bow.gap";
    public static final String ARROW = "bow.arrow";
    public static final String SPEED = "bow.speed";
    public static final String ARROW_ITEM = "arrow.base";
    public static final String SCALE = "bow.scale";
    public static final String TRIDENT = "trident.throw";
    public static final double BOW_DAMAGE = 6;
    public static final double BOW_DRAW = 20;
    public static final double CROSSBOW_DAMAGE = 7;
    public static final double CROSSBOW_DRAW = 25;
    public static final double BOW_SPEED = 3.0;
    public static final double CROSSBOW_SPEED = 3.15;
    public static final double ARROW_BASE = 2.0;
    public static final double API_BOW_DAMAGE = 6;
    public static final double API_CROSSBOW_DAMAGE = 9;
    private static volatile double chosen = ARROW_BASE;

    private Bows() {
    }

    public static double apiSpeed(boolean crossbow, double damage, double baseline) {
        if (!(baseline > 0)) return 0;
        return (crossbow ? CROSSBOW_SPEED : BOW_SPEED) * damage / baseline;
    }

    public static int apiCharge(int pull) {
        return (int) Math.floor(pull / 20f * 20f);
    }

    public static double attribute(double base, List<Double> add, List<Double> multiplyBase, List<Double> multiplyTotal) {
        double value = base;
        for (double each : add) value += each;
        double out = value;
        for (double each : multiplyBase) out += value * each;
        for (double each : multiplyTotal) out *= 1 + each;
        return out;
    }

    public static double reload(double needed) {
        return Math.floor(needed) + 2;
    }

    public static double arrow(double speed) {
        return arrow(speed, ARROW_BASE);
    }

    public static double arrow(double speed, double base) {
        return Math.ceil((float) speed * base * (1 - 1.0e-6));
    }

    public static double chosen() {
        return chosen;
    }

    public static void choose(double base) {
        chosen = base > 0 ? base : ARROW_BASE;
    }

    public static boolean is(Entry entry) {
        return entry.plain.containsKey(DAMAGE) || entry.plain.containsKey(SPEED);
    }

    public static boolean isArrow(Entry entry) {
        return entry.plain.containsKey(ARROW_ITEM);
    }

    public static boolean isTrident(Entry entry) {
        return entry.plain.containsKey(TRIDENT);
    }

    public static double normal(Map<String, Double> plain) {
        if (plain.containsKey(DAMAGE)) return plain.get(DAMAGE);
        if (!plain.containsKey(SPEED)) return 0;
        return arrow(plain.get(SPEED), plain.getOrDefault(ARROW, ARROW_BASE));
    }

    public static double unscaled(Map<String, Double> plain) {
        if (plain.containsKey(DAMAGE)) return plain.get(DAMAGE);
        if (!plain.containsKey(SPEED)) return 0;
        return arrow(plain.get(SPEED), plain.containsKey(ARROW) ? plain.get(ARROW) : chosen);
    }

    public static Map<String, Double> bowSpeed(double speed, double draw) {
        return Map.of(SPEED, speed, DRAW, Math.max(1, draw));
    }

    public static Map<String, Double> crossbowSpeed(double speed, double draw, double load, double gap) {
        return Map.of(SPEED, speed, DRAW, Math.max(1, draw), LOAD, Math.max(1, load), GAP, Math.max(0, gap));
    }

    public static Map<String, Double> bow(double damage, double draw) {
        return Map.of(DAMAGE, damage, DRAW, Math.max(1, draw));
    }

    public static Map<String, Double> crossbow(double damage, double draw, double load, double gap) {
        return Map.of(DAMAGE, damage, DRAW, Math.max(1, draw), LOAD, Math.max(1, load), GAP, Math.max(0, gap));
    }

    public static Map<String, Double> withArrow(Map<String, Double> values, double base) {
        Map<String, Double> out = new java.util.HashMap<>(values);
        out.put(ARROW, base);
        return Map.copyOf(out);
    }

    public static double shots(double draw, double load, double gap) {
        return load * Guns.TICKS / Math.max(1, draw + load * gap);
    }

    public static void stats(Entry entry) {
        Map<String, Double> plain = entry.plain;
        double base = plain.containsKey(ARROW) ? plain.get(ARROW) : chosen;
        double scale = plain.getOrDefault(SCALE, 1.0);
        double damage = plain.containsKey(DAMAGE) ? plain.get(DAMAGE) * scale : arrow(plain.get(SPEED), base * Projectiles.shave(scale));
        double draw = plain.getOrDefault(DRAW, BOW_DRAW);
        double load = plain.getOrDefault(LOAD, 1.0);
        double gap = plain.getOrDefault(GAP, 0.0);
        double shots = shots(draw, load, gap);
        List<String> hit = !plain.containsKey(DAMAGE) && base != ARROW_BASE
                ? List.of("bow_full_draw", "bow_arrow:" + Csv.number(StatMath.round(base)))
                : List.of("bow_full_draw");
        List<String> rate = new ArrayList<>();
        rate.add("bow_draw:" + Csv.number(StatMath.round(draw)));
        if (load > 1) {
            rate.add("bow_load:" + Csv.number(load));
            rate.add("bow_gap:" + Csv.number(gap));
        }
        entry.stats.put(Keys.RANGED, new Stat(damage, damage, Confidence.EXACT, hit));
        entry.stats.put(Guns.SHOTS, new Stat(shots, draw, Confidence.EXACT, List.copyOf(rate)));
        entry.stats.put(Keys.DPS, new Stat(damage * shots, damage * shots, Confidence.EXACT, hit));
    }

    public static void arrowStats(Entry entry) {
        double base = entry.plain.get(ARROW_ITEM);
        double damage = arrow(BOW_SPEED, base);
        entry.stats.put(Keys.RANGED, new Stat(damage, damage, Confidence.EXACT, List.of("arrow_from_bow", "bow_arrow:" + Csv.number(StatMath.round(base)))));
    }

    public static void tridentStats(Entry entry) {
        double damage = entry.plain.get(TRIDENT);
        entry.stats.put(Keys.RANGED, new Stat(damage, damage, Confidence.EXACT, List.of("trident_throw")));
    }
}
