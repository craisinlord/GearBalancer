package com.craisinlord.gearbalancer.core;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Predicate;

public final class Notes {
    public static final class Note {
        public String text;
        public Boolean hidden;
        public Boolean weapon;
        public String tier;
        public Set<String> cosmetic;

        public boolean empty() {
            return (text == null || text.isBlank()) && hidden == null && weapon == null && (tier == null || tier.isBlank()) && (cosmetic == null || cosmetic.isEmpty());
        }
    }

    public enum Scope {
        ITEM,
        CLASS,
        MOD
    }

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    public int format = 1;
    public Map<String, Note> items = new TreeMap<>();
    public Map<String, Note> classes = new TreeMap<>();
    public Map<String, Note> mods = new TreeMap<>();

    public static Notes read(String json) {
        Notes notes = GSON.fromJson(json, Notes.class);
        if (notes == null) return new Notes();
        if (notes.items == null) notes.items = new TreeMap<>();
        if (notes.classes == null) notes.classes = new TreeMap<>();
        if (notes.mods == null) notes.mods = new TreeMap<>();
        return notes;
    }

    public String write() {
        items.values().removeIf(Note::empty);
        classes.values().removeIf(Note::empty);
        mods.values().removeIf(Note::empty);
        return GSON.toJson(this);
    }

    private Map<String, Note> map(Scope scope) {
        return switch (scope) {
            case ITEM -> items;
            case CLASS -> classes;
            case MOD -> mods;
        };
    }

    public static String key(Scope scope, Entry entry) {
        return switch (scope) {
            case ITEM -> entry.id;
            case CLASS -> entry.itemClass;
            case MOD -> entry.mod;
        };
    }

    public Note edit(Scope scope, Entry entry) {
        return map(scope).computeIfAbsent(key(scope, entry), k -> new Note());
    }

    private Note find(Scope scope, Entry entry) {
        return map(scope).get(key(scope, entry));
    }

    private Note first(Entry entry, Predicate<Note> wanted) {
        for (Scope scope : Scope.values()) {
            Note note = find(scope, entry);
            if (note != null && wanted.test(note)) return note;
        }
        return null;
    }

    public boolean hidden(Entry entry) {
        Note note = first(entry, each -> each.hidden != null);
        return note != null && note.hidden;
    }

    public Boolean weapon(Entry entry) {
        Note note = first(entry, each -> each.weapon != null);
        return note == null ? null : note.weapon;
    }

    public String tier(Entry entry) {
        Note note = first(entry, each -> each.tier != null && !each.tier.isBlank());
        return note == null ? entry.tier : note.tier;
    }

    public String text(Entry entry) {
        StringBuilder out = new StringBuilder();
        for (Scope scope : Scope.values()) {
            Note note = find(scope, entry);
            if (note == null || note.text == null || note.text.isBlank()) continue;
            if (out.length() > 0) out.append('\n');
            out.append(note.text);
        }
        return out.toString();
    }

    public boolean cosmetic(Entry entry, String mark) {
        return cosmeticScope(entry, mark) != null;
    }

    public Scope cosmeticScope(Entry entry, String mark) {
        for (Scope scope : Scope.values()) {
            Note note = find(scope, entry);
            if (note != null && note.cosmetic != null && note.cosmetic.contains(mark)) return scope;
        }
        return null;
    }

    public void setCosmetic(Scope scope, Entry entry, String mark, boolean value) {
        if (!value) {
            for (Scope each : Scope.values()) {
                Note note = find(each, entry);
                if (note != null && note.cosmetic != null) note.cosmetic.remove(mark);
            }
            return;
        }
        Note note = edit(scope, entry);
        if (note.cosmetic == null) note.cosmetic = new TreeSet<>();
        note.cosmetic.add(mark);
    }
}
