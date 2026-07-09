package com.craisinlord.gearbalancer.core;

import java.util.List;
import java.util.Set;
import java.util.TreeSet;

public final class Slots {
    public static final List<String> REAL = List.of("mainhand", "offhand", "head", "chest", "legs", "feet", "body");

    private Slots() {
    }

    public static boolean matches(String group, String slot) {
        return switch (group) {
            case "any" -> true;
            case "hand" -> slot.equals("mainhand") || slot.equals("offhand");
            case "armor" -> slot.equals("head") || slot.equals("chest") || slot.equals("legs") || slot.equals("feet") || slot.equals("body");
            default -> group.equals(slot);
        };
    }

    public static Set<String> used(List<StatLine> lines) {
        Set<String> out = new TreeSet<>();
        for (StatLine line : lines) {
            if (line.slot().startsWith("curio:")) out.add(line.slot());
            else if (line.slot().equals("any")) out.add("any");
            else for (String slot : REAL) if (matches(line.slot(), slot)) out.add(slot);
        }
        return out;
    }

    public static String primary(List<StatLine> lines, String worn) {
        Set<String> used = used(lines);
        if (!worn.isEmpty() && !worn.equals("mainhand") && used.contains(worn)) return worn;
        if (used.contains("mainhand")) return "mainhand";
        for (String slot : REAL) if (used.contains(slot)) return slot;
        return worn.isEmpty() ? "mainhand" : worn;
    }
}
