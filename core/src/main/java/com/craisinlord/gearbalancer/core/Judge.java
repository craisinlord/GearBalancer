package com.craisinlord.gearbalancer.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

public final class Judge {
    public static final double HITS_A_SECOND = 2;
    private static final List<String> PARTIAL_MARKS = List.of(Marks.STACK, Marks.VARIES, Marks.PARTLY_UNREAD);
    private static final List<String> UNSURE_MARKS = List.of(Marks.WORN, Marks.WORN_DIFFERENT, Marks.CURIO_UNREAD, Marks.SWAPS, Marks.HIT, Marks.BONUS, Marks.ATTACK);
    private static final List<String> GUESSES = List.of("weapon_guess", "ranged_guess", "hook_only");

    private Judge() {
    }

    public static void apply(Entry entry, Notes notes, Worn worn) {
        entry.stats = new LinkedHashMap<>();
        entry.also = new ArrayList<>();
        entry.hidden = notes.hidden(entry);
        entry.note = notes.text(entry);
        entry.liveMarks = new TreeSet<>(entry.marks);
        entry.liveMarks.removeIf(mark -> notes.cosmetic(entry, mark));
        entry.liveKinds = new TreeSet<>(entry.kinds);
        Boolean weapon = notes.weapon(entry);
        if (Boolean.FALSE.equals(weapon)) {
            GUESSES.forEach(entry.liveKinds::remove);
            if (entry.liveKinds.isEmpty()) entry.liveKinds.add("other");
        }
        if (Boolean.TRUE.equals(weapon) && !entry.liveKinds.contains("melee") && !entry.liveKinds.contains("ranged") && !entry.liveKinds.contains("ranged_guess")) {
            entry.liveKinds.remove("other");
            entry.liveKinds.add("weapon_guess");
        }

        List<Worn.Row> rows = entry.variant == 0 && worn != null ? worn.rows(entry.id) : List.of();
        Map<String, Worn.Row> mismatches = new TreeMap<>();
        Set<String> extras = new TreeSet<>();
        for (Worn.Row row : rows) {
            switch (row.result) {
                case Worn.MISMATCH -> mismatches.put(row.attribute, row);
                case Worn.EXTRA -> {
                    extras.add(row.attribute);
                    entry.also.add(row.attribute + " " + Csv.number(StatMath.round(row.expected)) + " > " + Csv.number(StatMath.round(row.actual)));
                }
                case Worn.GONE -> entry.liveMarks.add(entry.removed ? Marks.REMOVED : Marks.SWAPS);
                default -> {
                }
            }
        }
        if (!extras.isEmpty()) entry.liveMarks.add(Marks.WORN);
        if (!mismatches.isEmpty()) entry.liveMarks.add(Marks.WORN_DIFFERENT);
        if (entry.removed) entry.liveMarks.add(Marks.REMOVED);

        attributes(entry, mismatches);
        plain(entry);
        derived(entry);
        entry.overall = overall(entry);
        if (entry.failed) entry.liveMarks.add(Marks.UNREADABLE);
        else if (entry.has(Keys.RANGED) && !entry.stat(Keys.RANGED).known()) entry.liveMarks.add(Marks.RANGED_UNREAD);
        else if (entry.overall == Confidence.UNKNOWN) entry.liveMarks.add(Marks.NO_DAMAGE);
        String tier = notes.tier(entry);
        entry.searchText = (entry.name + " " + entry.id + " " + entry.modName + " " + tier).toLowerCase(Locale.ROOT);
        entry.modText = entry.modName.toLowerCase(Locale.ROOT);
        entry.liveSlots = entry.slots();
    }

    private static void attributes(Entry entry, Map<String, Worn.Row> mismatches) {
        if (entry.failed) return;
        String slot = Slots.primary(entry.after, entry.wornSlot);
        Map<String, List<StatLine>> groups = new LinkedHashMap<>();
        for (StatLine line : entry.after) {
            if (Slots.matches(line.slot(), slot)) groups.computeIfAbsent(line.attribute(), k -> new ArrayList<>()).add(line);
        }
        boolean curio = groups.isEmpty();
        for (StatLine line : entry.curios) {
            if (line.attribute().equals("curio")) continue;
            if (curio || !groups.containsKey(line.attribute())) groups.computeIfAbsent(line.attribute(), k -> new ArrayList<>()).add(line);
        }
        for (Map.Entry<String, List<StatLine>> group : groups.entrySet()) {
            String attribute = group.getKey();
            List<StatLine> lines = dedupe(group.getValue());
            List<String> reasons = new ArrayList<>();
            Confidence confidence = Confidence.EXACT;
            for (String mark : PARTIAL_MARKS) {
                if (entry.liveMarks.contains(mark)) {
                    confidence = Confidence.PARTIAL;
                    reasons.add(mark);
                }
            }
            if (attribute.equals(Keys.DAMAGE) && slot.equals("mainhand")) {
                for (String mark : Marks.COMBAT_HOOKS) {
                    if (entry.liveMarks.contains(mark)) {
                        confidence = Confidence.PARTIAL;
                        reasons.add(mark);
                    }
                }
            }
            Worn.Row worn = mismatches.get(attribute);
            if (worn != null) {
                confidence = Confidence.PARTIAL;
                reasons.add(Marks.WORN_DIFFERENT + ":" + Csv.number(StatMath.round(worn.actual)));
            }
            boolean base = Keys.WITH_PLAYER_BASE.contains(attribute) && slot.equals("mainhand") && !lines.get(0).slot().startsWith("curio:");
            double adds = 0;
            boolean hasAdd = false;
            double multiplies = 0;
            boolean hasMultiply = false;
            for (StatLine line : lines) {
                if (line.op() == StatLine.Op.ADD) {
                    adds += line.amount();
                    hasAdd = true;
                } else {
                    multiplies += line.amount();
                    hasMultiply = true;
                }
            }
            if (base) {
                double value = StatMath.total(entry.bases.getOrDefault(attribute, 0.0), lines);
                Double cap = entry.caps.get(attribute);
                if (cap != null && value > cap) {
                    reasons.add("capped:" + Csv.number(value));
                    value = cap;
                }
                entry.stats.put(attribute, new Stat(value, adds, confidence, reasons));
            } else {
                if (hasAdd || !hasMultiply) entry.stats.put(attribute, new Stat(adds, adds, confidence, reasons));
                if (hasMultiply) entry.stats.put(Keys.percent(attribute), new Stat(multiplies, multiplies, confidence, reasons));
            }
        }
    }

    private static List<StatLine> dedupe(List<StatLine> lines) {
        Map<String, StatLine> byId = new LinkedHashMap<>();
        for (StatLine line : lines) byId.put(line.slot() + "|" + line.modifierId() + "|" + line.op(), line);
        return new ArrayList<>(byId.values());
    }

    private static void plain(Entry entry) {
        for (String key : entry.liveKinds.contains("mob") ? List.copyOf(entry.plain.keySet()) : Keys.PLAIN) {
            Double value = entry.plain.get(key);
            if (value == null) continue;
            boolean partial = key.equals(Keys.DURABILITY) && entry.liveMarks.contains(Marks.DURABILITY);
            entry.stats.put(key, new Stat(value, value, partial ? Confidence.PARTIAL : Confidence.EXACT, partial ? List.of(Marks.DURABILITY) : List.of()));
        }
    }

    private static void derived(Entry entry) {
        boolean melee = entry.liveKinds.contains("melee");
        boolean ranged = entry.liveKinds.contains("ranged");
        boolean guess = guessed(entry);
        if (Guns.is(entry) && !entry.failed) {
            Guns.stats(entry);
            return;
        }
        if (Bows.is(entry) && !entry.failed) {
            Bows.stats(entry);
            return;
        }
        if (Bows.isArrow(entry) && !entry.failed) {
            Bows.arrowStats(entry);
            return;
        }
        Stat damage = entry.stats.get(Keys.DAMAGE);
        Stat speed = entry.stats.get(Keys.SPEED);
        if (damage == null && (melee || guess || entry.failed)) {
            entry.stats.put(Keys.DAMAGE, Stat.unknown(entry.failed ? "reader_failed" : "no_number"));
        }
        if (Bows.isTrident(entry) && !entry.failed) Bows.tridentStats(entry);
        else if (ranged || entry.liveKinds.contains("ranged_guess")) entry.stats.put(Keys.RANGED, Stat.unknown(Marks.RANGED_UNREAD));
        if (damage == null || !damage.known() || entry.after.stream().noneMatch(line -> Slots.matches(line.slot(), "mainhand") && line.attribute().equals(Keys.DAMAGE))) {
            if (melee || guess) entry.stats.put(Keys.DPS, Stat.unknown("no_number"));
            return;
        }
        double rate = speed != null && speed.known() ? speed.value() : entry.bases.getOrDefault(Keys.SPEED, 4.0);
        Set<String> reasons = new LinkedHashSet<>(damage.reasons());
        Confidence confidence = damage.confidence();
        if (speed != null) {
            reasons.addAll(speed.reasons());
            confidence = confidence.worse(speed.confidence());
        }
        double hits = Math.min(rate, HITS_A_SECOND);
        if (rate > HITS_A_SECOND) reasons.add("hit_limit:" + Csv.number(StatMath.round(rate)));
        entry.stats.put(Keys.DPS, new Stat(damage.value() * hits, damage.value() * hits, confidence, new ArrayList<>(reasons)));
    }

    private static boolean guessed(Entry entry) {
        for (String kind : GUESSES) if (entry.liveKinds.contains(kind)) return true;
        return false;
    }

    private static Confidence overall(Entry entry) {
        if (entry.failed) return Confidence.UNKNOWN;
        boolean fights = entry.liveKinds.contains("melee") || entry.liveKinds.contains("ranged") || guessed(entry);
        boolean damage = entry.stat(Keys.DAMAGE).known() || entry.stat(Keys.RANGED).known();
        if (fights && !damage) return Confidence.UNKNOWN;
        Confidence worst = entry.liveKinds.contains("ranged") ? Confidence.PARTIAL : Confidence.EXACT;
        for (Stat stat : entry.stats.values()) if (stat.confidence() == Confidence.PARTIAL) worst = Confidence.PARTIAL;
        for (String mark : UNSURE_MARKS) {
            if (entry.liveMarks.contains(mark)) worst = Confidence.PARTIAL;
        }
        return worst;
    }

    public static List<String> why(Entry entry, String key) {
        List<String> out = new ArrayList<>();
        Stat stat = entry.stat(key);
        String attribute = key.endsWith("%") ? key.substring(0, key.length() - 1) : key;
        if (key.equals(Keys.DPS) && Guns.is(entry)) {
            out.add("gun_formula:");
            attribute = Keys.RANGED;
        } else if (key.equals(Keys.DPS) && Bows.is(entry)) {
            out.add("bow_formula:");
            attribute = Keys.RANGED;
        } else if (key.equals(Keys.DPS)) {
            out.add("formula:dps");
            attribute = Keys.DAMAGE;
        } else if (entry.plain.containsKey(key)) {
            out.add("source:item");
        }
        List<StatLine> before = of(entry.before, attribute);
        List<StatLine> after = of(entry.after, attribute);
        Double base = entry.bases.get(attribute);
        if (Keys.WITH_PLAYER_BASE.contains(attribute) && base != null && !after.isEmpty()) out.add("base:" + Csv.number(base));
        for (StatLine line : before) out.add((contains(after, line) ? "default:" : "dropped:") + describe(line));
        for (StatLine line : after) if (!contains(before, line)) out.add("added:" + describe(line) + " [" + source(line) + "]");
        for (StatLine line : of(entry.curios, attribute)) out.add("curio:" + describe(line));
        for (String reason : stat.reasons()) out.add("reason:" + reason);
        if (!entry.error.isEmpty()) out.add("error:" + entry.error);
        return out;
    }

    private static List<StatLine> of(List<StatLine> lines, String attribute) {
        return lines.stream().filter(line -> line.attribute().equals(attribute)).toList();
    }

    private static boolean contains(List<StatLine> lines, StatLine line) {
        return lines.stream().anyMatch(other -> other.slot().equals(line.slot()) && other.op() == line.op() && StatMath.near(other.amount(), line.amount()));
    }

    private static String describe(StatLine line) {
        String amount = line.op() == StatLine.Op.ADD ? (line.amount() >= 0 ? "+" : "") + Csv.number(line.amount())
                : (line.amount() >= 0 ? "+" : "") + Csv.number(line.amount() * 100) + (line.op() == StatLine.Op.MULTIPLY_BASE ? "% of base" : "% of total");
        return amount + " (" + line.slot() + ", " + line.modifierId() + ")";
    }

    private static String source(StatLine line) {
        String namespace = line.modifierId().contains(":") ? line.modifierId().substring(0, line.modifierId().indexOf(':')) : "";
        return namespace.isEmpty() || namespace.equals("minecraft") ? "a mod's code" : "looks like " + namespace;
    }
}
