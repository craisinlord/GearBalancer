package com.craisinlord.gearbalancer.core;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class Diff {
    public record Change(Entry before, Entry after, String key, double was, double now) {
        public double size() {
            if (Double.isNaN(was) || Double.isNaN(now)) return Double.POSITIVE_INFINITY;
            if (was == 0 || now == 0 || was < 0 != now < 0) return Math.abs(now - was) == 0 ? 0 : Double.MAX_VALUE;
            return Math.abs(Math.log(now / was));
        }
    }

    public final List<Entry> added = new ArrayList<>();
    public final List<Entry> removed = new ArrayList<>();
    public final List<Change> changes = new ArrayList<>();
    public final Map<String, Entry> before = new LinkedHashMap<>();
    private final Map<String, Change> index = new HashMap<>();
    public int same;

    private Diff() {
    }

    public static Diff of(Collection<Entry> before, Collection<Entry> after, List<String> keys) {
        Diff diff = new Diff();
        for (Entry entry : before) diff.before.putIfAbsent(entry.key(), entry);
        Set<String> seen = new LinkedHashSet<>();
        for (Entry entry : after) {
            if (!seen.add(entry.key())) continue;
            Entry old = diff.before.get(entry.key());
            if (old == null) {
                diff.added.add(entry);
                continue;
            }
            boolean changed = false;
            for (String key : keys) {
                if (!old.has(key) && !entry.has(key)) continue;
                double was = old.stat(key).value();
                double now = entry.stat(key).value();
                boolean equal = Double.isNaN(was) && Double.isNaN(now) && old.has(key) == entry.has(key) || !Double.isNaN(was) && !Double.isNaN(now) && StatMath.near(was, now);
                if (equal) continue;
                diff.changes.add(new Change(old, entry, key, was, now));
                changed = true;
            }
            if (!changed) diff.same++;
        }
        for (Entry entry : diff.before.values()) if (!seen.contains(entry.key())) diff.removed.add(entry);
        diff.changes.sort(Comparator.comparingDouble(Change::size).reversed().thenComparing(change -> change.after().name, String.CASE_INSENSITIVE_ORDER));
        for (Change change : diff.changes) diff.index.put(change.after().key() + "|" + change.key(), change);
        return diff;
    }

    public int changedItems() {
        Set<String> keys = new LinkedHashSet<>();
        for (Change change : changes) keys.add(change.after().key());
        return keys.size();
    }

    public Change change(Entry entry, String key) {
        return index.get(entry.key() + "|" + key);
    }
}
