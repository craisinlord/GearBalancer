package com.craisinlord.gearbalancer.core;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Predicate;

public final class Plot {
    public static final String NO_NUMBER = "no_number";
    public static final String NOT_POSITIVE = "not_positive";

    public record Point(Entry entry, double x, double y, boolean hollow) { }
    public record Tray(Entry entry, String reason) { }
    public record Far(String group, double middle, double times) { }

    public final String xKey;
    public final String yKey;
    public final List<Point> points = new ArrayList<>();
    public final List<Tray> tray = new ArrayList<>();

    private Plot(String xKey, String yKey) {
        this.xKey = xKey;
        this.yKey = yKey;
    }

    public static Plot of(Collection<Entry> entries, String xKey, String yKey, boolean logX, boolean logY) {
        return of(entries, xKey, yKey, entry -> entry.stat(xKey), entry -> entry.stat(yKey), entry -> entry.has(xKey) || entry.has(yKey), logX, logY);
    }

    public static Plot of(Collection<Entry> entries, String xKey, String yKey, Function<Entry, Stat> xStat, Function<Entry, Stat> yStat, Predicate<Entry> relevant, boolean logX, boolean logY) {
        Plot plot = new Plot(xKey, yKey);
        for (Entry entry : entries) {
            if (!relevant.test(entry)) continue;
            Stat x = xStat.apply(entry);
            Stat y = yStat.apply(entry);
            if (!x.known() || !y.known()) {
                plot.tray.add(new Tray(entry, NO_NUMBER));
                continue;
            }
            if (logX && x.value() <= 0 || logY && y.value() <= 0) {
                plot.tray.add(new Tray(entry, NOT_POSITIVE));
                continue;
            }
            boolean hollow = x.confidence() != Confidence.EXACT || y.confidence() != Confidence.EXACT || entry.overall != Confidence.EXACT;
            plot.points.add(new Point(entry, x.value(), y.value(), hollow));
        }
        return plot;
    }

    public List<Double> xs() {
        return points.stream().map(Point::x).toList();
    }

    public List<Double> ys() {
        return points.stream().map(Point::y).toList();
    }

    public static Map<String, Double> middles(List<Point> points, Function<Entry, String> group, int smallest) {
        Map<String, List<Double>> values = new HashMap<>();
        for (Point point : points) {
            String name = group.apply(point.entry());
            if (name == null || name.isEmpty() || point.y() <= 0) continue;
            values.computeIfAbsent(name, k -> new ArrayList<>()).add(Math.log(point.y()));
        }
        Map<String, Double> out = new HashMap<>();
        values.forEach((name, list) -> {
            if (list.size() < smallest) return;
            list.sort(Double::compare);
            int size = list.size();
            double middle = size % 2 == 1 ? list.get(size / 2) : (list.get(size / 2 - 1) + list.get(size / 2)) / 2;
            out.put(name, Math.exp(middle));
        });
        return out;
    }

    public static Map<String, Far> far(List<Point> points, Function<Entry, String> group, int smallest, double limit) {
        return far(points, group, middles(points, group, smallest), limit);
    }

    public static Map<String, Far> far(List<Point> points, Function<Entry, String> group, Map<String, Double> middles, double limit) {
        Map<String, Far> out = new HashMap<>();
        for (Point point : points) {
            String name = group.apply(point.entry());
            Double middle = name == null ? null : middles.get(name);
            if (middle == null || point.y() <= 0) continue;
            double times = point.y() / middle;
            if (times >= limit || times <= 1 / limit) out.put(point.entry().key(), new Far(name, middle, times));
        }
        return out;
    }

    public static Stat best(Entry entry, List<String> keys) {
        Stat best = Stat.MISSING;
        boolean listed = false;
        for (String key : keys) {
            if (!entry.has(key)) continue;
            listed = true;
            Stat stat = entry.stat(key);
            if (stat.known() && (!best.known() || stat.value() > best.value())) best = stat;
        }
        return listed && !best.known() ? Stat.unknown(NO_NUMBER) : best;
    }

    public static int hits(double health, double damage) {
        if (!(damage > 0) || !(health > 0)) return -1;
        return (int) Math.ceil(health / damage - 1.0e-9);
    }
}
