package com.craisinlord.gearbalancer.core;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Predicate;

public final class Rank {
    public record Row(Entry entry, double value, boolean hollow) { }

    public final String key;
    public final List<Row> rows = new ArrayList<>();
    public final List<Plot.Tray> tray = new ArrayList<>();

    private Rank(String key) {
        this.key = key;
    }

    public static Rank of(Collection<Entry> entries, String key, Predicate<Entry> relevant) {
        Rank rank = new Rank(key);
        for (Entry entry : entries) {
            if (!relevant.test(entry)) continue;
            Stat stat = entry.stat(key);
            if (!stat.known()) rank.tray.add(new Plot.Tray(entry, Plot.NO_NUMBER));
            else rank.rows.add(new Row(entry, stat.value(), stat.confidence() != Confidence.EXACT || entry.overall != Confidence.EXACT));
        }
        rank.rows.sort(Comparator.comparingDouble(Row::value).reversed().thenComparing(row -> row.entry().name, String.CASE_INSENSITIVE_ORDER).thenComparing(row -> row.entry().key()));
        return rank;
    }

    public double most() {
        return rows.isEmpty() ? 0 : Math.max(0, rows.get(0).value());
    }

    public static double share(double value, double most) {
        return most <= 0 || value <= 0 ? 0 : Math.sqrt(Math.min(1, value / most));
    }

    public Map<String, Plot.Far> outliers(Function<Entry, String> tier, int smallest, double limit) {
        List<Plot.Point> points = new ArrayList<>(rows.size());
        for (Row row : rows) points.add(new Plot.Point(row.entry(), 0, row.value(), row.hollow()));
        return Plot.far(points, tier, smallest, limit);
    }
}
