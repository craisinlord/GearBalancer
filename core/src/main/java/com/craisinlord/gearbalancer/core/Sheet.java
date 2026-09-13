package com.craisinlord.gearbalancer.core;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

public final class Sheet {
    public static final String NAME = "name";
    public static final String MOD = "mod";
    public static final String KIND = "kind";
    public static final String TIER = "tier";
    public static final String SLOT = "slot";
    public static final String MARKS = "marks";
    public static final String ID = "id";
    public static final List<String> TEXT = List.of(NAME, MOD, KIND, TIER, SLOT, MARKS, ID);

    private Sheet() {
    }

    public static boolean isText(String column) {
        return TEXT.contains(column);
    }

    public static String text(Entry entry, String column, Notes notes) {
        return switch (column) {
            case NAME -> entry.name;
            case MOD -> entry.modLabel();
            case KIND -> String.join(" ", entry.liveKinds);
            case TIER -> notes.tier(entry);
            case SLOT -> String.join(" ", entry.slots());
            case MARKS -> String.join(" ", Marks.facts(entry.liveMarks));
            case ID -> entry.key();
            default -> "";
        };
    }

    public static Set<String> statKeys(Collection<Entry> entries) {
        Set<String> keys = new TreeSet<>();
        for (Entry entry : entries) keys.addAll(entry.stats.keySet());
        return keys;
    }

    public static Comparator<Entry> order(String column, boolean descending, Notes notes) {
        Comparator<Entry> tie = Comparator.comparing((Entry entry) -> entry.name, String.CASE_INSENSITIVE_ORDER).thenComparing(Entry::key);
        if (isText(column)) {
            Map<Entry, String> keys = new IdentityHashMap<>();
            Comparator<Entry> by = (a, b) -> {
                String left = keys.computeIfAbsent(a, entry -> text(entry, column, notes));
                String right = keys.computeIfAbsent(b, entry -> text(entry, column, notes));
                if (left.isEmpty() != right.isEmpty()) return left.isEmpty() ? 1 : -1;
                int result = left.compareToIgnoreCase(right);
                return descending ? -result : result;
            };
            return by.thenComparing(tie);
        }
        Comparator<Entry> by = (a, b) -> {
            Stat left = a.stat(column);
            Stat right = b.stat(column);
            int rankLeft = rank(a, column, left);
            int rankRight = rank(b, column, right);
            if (rankLeft != rankRight) return Integer.compare(rankLeft, rankRight);
            if (rankLeft > 0) return 0;
            int result = Double.compare(left.value(), right.value());
            return descending ? -result : result;
        };
        return by.thenComparing(tie);
    }

    private static int rank(Entry entry, String column, Stat stat) {
        if (stat.known()) return 0;
        return entry.has(column) ? 1 : 2;
    }

    public static String cell(Entry entry, String column, Notes notes) {
        return isText(column) ? text(entry, column, notes) : shown(entry, column);
    }

    private static String shown(Entry entry, String key) {
        if (!entry.has(key)) return "";
        Stat stat = entry.stat(key);
        return stat.known() ? Csv.number(stat.value()) : "?";
    }

    public static String csv(List<Entry> rows, List<String> columns, List<String> titles, Notes notes) {
        StringBuilder out = new StringBuilder();
        line(out, titles);
        for (Entry entry : rows) {
            for (int index = 0; index < columns.size(); index++) {
                String column = columns.get(index);
                if (index > 0) out.append(',');
                out.append(isText(column) ? Csv.cell(text(entry, column, notes)) : shown(entry, column));
            }
            out.append('\n');
        }
        return out.toString();
    }

    private static void line(StringBuilder out, List<String> cells) {
        for (int index = 0; index < cells.size(); index++) {
            if (index > 0) out.append(',');
            out.append(Csv.cell(cells.get(index)));
        }
        out.append('\n');
    }

    public static List<String> comparedKeys(List<Entry> entries) {
        List<String> keys = new ArrayList<>();
        for (Entry entry : entries) for (String key : entry.stats.keySet()) if (!keys.contains(key)) keys.add(key);
        return keys;
    }

    public static boolean differs(List<Entry> entries, String key) {
        String first = null;
        for (Entry entry : entries) {
            String value = shown(entry, key);
            if (first == null) first = value;
            else if (!first.equals(value)) return true;
        }
        return false;
    }

    public static Entry best(List<Entry> entries, String key) {
        Entry best = null;
        boolean varied = false;
        Double first = null;
        for (Entry entry : entries) {
            Stat stat = entry.stat(key);
            if (!stat.known()) continue;
            if (first == null) first = stat.value();
            else if (!StatMath.near(first, stat.value())) varied = true;
        }
        if (!varied) return null;
        for (Entry entry : entries) {
            Stat stat = entry.stat(key);
            if (stat.known() && (best == null || stat.value() > best.stat(key).value())) best = entry;
        }
        return best;
    }
}
