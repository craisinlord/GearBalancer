package com.craisinlord.gearbalancer.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

public final class Entry {
    public String id = "";
    public int variant;
    public String name = "";
    public String mod = "";
    public String modName = "";
    public String itemClass = "";
    public String tier = "";
    public String rulelessTier;
    public String wornSlot = "";
    public Set<String> kinds = new TreeSet<>();
    public Set<String> reasons = new TreeSet<>();
    public Set<String> tags = new TreeSet<>();
    public Set<String> marks = new TreeSet<>();
    public List<StatLine> before = new ArrayList<>();
    public List<StatLine> after = new ArrayList<>();
    public List<StatLine> curios = new ArrayList<>();
    public List<StatLine> ruleless = new ArrayList<>();
    public List<StatLine> rulelessCurios = new ArrayList<>();
    public Map<String, Double> rulelessPlain = new TreeMap<>();
    public Map<String, Double> bases = new TreeMap<>();
    public Map<String, Double> caps = new TreeMap<>();
    public Map<String, Double> plain = new TreeMap<>();
    public boolean failed;
    public boolean removed;
    public boolean shownInTooltip = true;
    public String error = "";

    public transient Map<String, Stat> stats = new LinkedHashMap<>();
    public transient Set<String> liveMarks = new TreeSet<>();
    public transient Set<String> liveKinds = new TreeSet<>();
    public transient List<String> also = new ArrayList<>();
    public transient Confidence overall = Confidence.UNKNOWN;
    public transient boolean hidden;
    public transient String note = "";
    public transient String searchText = "";
    public transient String modText = "";
    public transient Set<String> liveSlots = Set.of();
    public transient Set<String> drafted = Set.of();
    public transient Entry original;

    public String key() {
        return variant == 0 ? id : id + "@" + variant;
    }

    public Stat stat(String key) {
        return stats.getOrDefault(key, Stat.MISSING);
    }

    public boolean has(String key) {
        return stats.containsKey(key);
    }

    public Set<String> slots() {
        Set<String> out = Slots.used(after);
        out.addAll(Slots.used(curios));
        return out;
    }

    public String modLabel() {
        return modName.isEmpty() ? mod : modName;
    }

    public List<StatLine> bare() {
        return ruleless.isEmpty() ? after : ruleless;
    }

    public List<StatLine> bareCurios() {
        return rulelessCurios.isEmpty() ? curios : rulelessCurios;
    }

    public String bareTier() {
        return rulelessTier != null ? rulelessTier : tier;
    }

    public Double barePlain(String key) {
        return rulelessPlain.containsKey(key) ? rulelessPlain.get(key) : plain.get(key);
    }

    public Entry copy() {
        Entry out = new Entry();
        out.id = id;
        out.variant = variant;
        out.name = name;
        out.mod = mod;
        out.modName = modName;
        out.itemClass = itemClass;
        out.tier = tier;
        out.rulelessTier = rulelessTier;
        out.wornSlot = wornSlot;
        out.kinds = new TreeSet<>(kinds);
        out.reasons = new TreeSet<>(reasons);
        out.tags = new TreeSet<>(tags);
        out.marks = new TreeSet<>(marks);
        out.before = new ArrayList<>(before);
        out.after = new ArrayList<>(after);
        out.curios = new ArrayList<>(curios);
        out.ruleless = new ArrayList<>(ruleless);
        out.rulelessCurios = new ArrayList<>(rulelessCurios);
        out.rulelessPlain = new TreeMap<>(rulelessPlain);
        out.bases = new TreeMap<>(bases);
        out.caps = new TreeMap<>(caps);
        out.plain = new TreeMap<>(plain);
        out.failed = failed;
        out.removed = removed;
        out.shownInTooltip = shownInTooltip;
        out.error = error;
        return out;
    }
}
