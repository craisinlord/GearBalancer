package com.craisinlord.gearbalancer.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.DoublePredicate;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class Query implements Predicate<Entry> {
    private static final Pattern STAT = Pattern.compile("([a-zA-Z_][a-zA-Z0-9_.:%]*)(>=|<=|!=|>|<|=)(-?\\d+(?:\\.\\d+)?|\\?)");

    private final List<Predicate<Entry>> parts = new ArrayList<>();
    public final List<String> problems = new ArrayList<>();

    public static Query parse(String text, Set<String> known) {
        Query query = new Query();
        for (String token : tokens(text)) query.add(token, known);
        return query;
    }

    private static List<String> tokens(String text) {
        List<String> out = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean quoted = false;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '"') {
                quoted = !quoted;
            } else if (Character.isWhitespace(c) && !quoted) {
                if (current.length() > 0) out.add(current.toString());
                current.setLength(0);
            } else {
                current.append(c);
            }
        }
        if (current.length() > 0) out.add(current.toString());
        return out;
    }

    private void add(String token, Set<String> known) {
        boolean not = token.length() > 1 && token.startsWith("-") && !Character.isDigit(token.charAt(1));
        String body = not ? token.substring(1) : token;
        Predicate<Entry> part = part(body, known);
        if (part != null) parts.add(not ? part.negate() : part);
    }

    private Predicate<Entry> part(String body, Set<String> known) {
        String lower = body.toLowerCase(Locale.ROOT);
        if (lower.startsWith("@") && lower.length() > 1) {
            String mod = lower.substring(1);
            return entry -> entry.mod.contains(mod) || entry.modText.contains(mod);
        }
        if (lower.startsWith("#") && lower.length() > 1) {
            String tag = lower.substring(1);
            return entry -> anyContains(entry.tags, tag);
        }
        if (lower.startsWith("slot:")) {
            String slot = lower.substring(5);
            return entry -> anyContains(entry.liveSlots, slot);
        }
        if (lower.startsWith("kind:")) {
            String kind = lower.substring(5);
            return entry -> {
                for (String each : entry.liveKinds) if (each.startsWith(kind)) return true;
                return false;
            };
        }
        if (lower.startsWith("has:")) {
            String mark = lower.substring(4);
            if (mark.equals(Marks.NOTHING)) return entry -> Marks.facts(entry.liveMarks).isEmpty();
            return entry -> anyContains(entry.liveMarks, mark);
        }
        Matcher matcher = STAT.matcher(body);
        if (matcher.matches()) {
            String key = Keys.resolve(matcher.group(1), known);
            if (key == null) {
                problems.add(matcher.group(1));
                return entry -> false;
            }
            return compare(key, matcher.group(2), matcher.group(3));
        }
        return entry -> entry.searchText.contains(lower);
    }

    private static boolean anyContains(Set<String> values, String part) {
        for (String each : values) if (each.contains(part)) return true;
        return false;
    }

    private static Predicate<Entry> compare(String key, String op, String number) {
        if (number.equals("?")) {
            boolean wantUnknown = !op.equals("!=");
            return entry -> entry.has(key) && entry.stat(key).known() != wantUnknown;
        }
        double value = Double.parseDouble(number);
        DoublePredicate test = switch (op) {
            case ">" -> actual -> actual > value && !same(actual, value);
            case "<" -> actual -> actual < value && !same(actual, value);
            case ">=" -> actual -> actual >= value || same(actual, value);
            case "<=" -> actual -> actual <= value || same(actual, value);
            case "!=" -> actual -> !same(actual, value);
            default -> actual -> same(actual, value);
        };
        return entry -> {
            Stat stat = entry.stat(key);
            return stat.known() && test.test(stat.value());
        };
    }

    private static boolean same(double actual, double value) {
        return Math.abs(actual - value) < 1.0e-6;
    }

    @Override
    public boolean test(Entry entry) {
        for (Predicate<Entry> part : parts) if (!part.test(entry)) return false;
        return true;
    }
}
