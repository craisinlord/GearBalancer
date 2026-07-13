package com.craisinlord.gearbalancer.core;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Pattern;

public final class ArmorSets {
    public static final List<String> PIECES = List.of("head", "chest", "legs", "feet", "body");
    private static final Set<String> PIECE_WORDS = Set.of("helmet", "helm", "hat", "cap", "hood", "mask", "crown", "headgear", "chestplate", "chest", "tunic", "plate", "robe", "jacket",
            "cuirass", "breastplate", "vest", "leggings", "legs", "pants", "greaves", "trousers", "boots", "shoes", "sabatons", "feet", "armor", "armour");

    private static final Pattern WORD_BREAK = Pattern.compile("[_/]");
    private static final Pattern SPACES = Pattern.compile("\\s+");

    public record Group(String key, String name, String mod, Map<String, Entry> pieces, double armor, double toughness, boolean missing) { }

    private ArmorSets() {
    }

    public static String piece(Entry entry) {
        String slot = Slots.primary(entry.after, entry.wornSlot);
        return PIECES.contains(slot) ? slot : "";
    }

    public static String setKey(Entry entry) {
        String path = entry.id.substring(entry.id.indexOf(':') + 1);
        List<String> words = new ArrayList<>(Arrays.asList(WORD_BREAK.split(path)));
        words.removeIf(PIECE_WORDS::contains);
        String rest = words.isEmpty() ? path : String.join("_", words);
        return entry.mod + ":" + rest;
    }

    public static List<Group> of(Collection<Entry> entries) {
        return of(entries, ArmorSets::piece, ArmorSets::setKey);
    }

    public static List<Group> of(Collection<Entry> entries, Function<Entry, String> pieceOf, Function<Entry, String> setOf) {
        Map<String, Map<String, Entry>> found = new LinkedHashMap<>();
        for (Entry entry : entries) {
            String piece = pieceOf.apply(entry);
            if (piece.isEmpty()) continue;
            String key = setOf.apply(entry);
            Map<String, Entry> pieces = found.get(key);
            int copy = 1;
            while (pieces != null && pieces.containsKey(piece)) {
                copy++;
                pieces = found.get(key + "#" + copy);
            }
            if (copy > 1) key = key + "#" + copy;
            found.computeIfAbsent(key, k -> new LinkedHashMap<>()).put(piece, entry);
        }
        List<Group> out = new ArrayList<>();
        found.forEach((key, pieces) -> {
            Map<String, Entry> ordered = new LinkedHashMap<>();
            for (String piece : PIECES) if (pieces.containsKey(piece)) ordered.put(piece, pieces.get(piece));
            double armor = 0;
            double toughness = 0;
            boolean missing = false;
            for (Entry entry : ordered.values()) {
                Stat a = entry.stat(Keys.ARMOR);
                Stat t = entry.stat(Keys.TOUGHNESS);
                if (a.known()) armor += a.value();
                else if (entry.has(Keys.ARMOR)) missing = true;
                if (t.known()) toughness += t.value();
                else if (entry.has(Keys.TOUGHNESS)) missing = true;
            }
            Entry first = ordered.values().iterator().next();
            out.add(new Group(key, name(ordered.values()), first.modLabel(), ordered, armor, toughness, missing));
        });
        out.sort(Comparator.comparingDouble(Group::armor).reversed().thenComparing(Group::name, String.CASE_INSENSITIVE_ORDER));
        return out;
    }

    static String name(Collection<Entry> pieces) {
        List<String> first = null;
        List<List<String>> all = new ArrayList<>();
        for (Entry entry : pieces) {
            List<String> words = Arrays.asList(SPACES.split(entry.name.trim()));
            all.add(words);
            if (first == null) first = words;
        }
        if (first == null) return "";
        if (all.size() == 1) return String.join(" ", first);
        List<String> shared = new ArrayList<>();
        for (String word : first) {
            String lower = word.toLowerCase(Locale.ROOT);
            if (all.stream().allMatch(words -> words.stream().anyMatch(other -> other.toLowerCase(Locale.ROOT).equals(lower)))) shared.add(word);
        }
        return shared.isEmpty() ? String.join(" ", first) : String.join(" ", shared);
    }
}
