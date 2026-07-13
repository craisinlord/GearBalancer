package com.craisinlord.gearbalancer.core;

import java.util.ArrayList;
import java.util.Map;
import java.util.Set;

final class Fixtures {
    private Fixtures() {
    }

    static Entry entry(String id) {
        Entry entry = new Entry();
        entry.id = id;
        entry.mod = id.substring(0, id.indexOf(':'));
        entry.name = id.substring(id.indexOf(':') + 1);
        return entry;
    }

    static StatLine line(String attribute, StatLine.Op op, double amount, String id) {
        return new StatLine("mainhand", attribute, op, amount, id);
    }

    static Entry sword(String id, double damage) {
        Entry entry = entry(id);
        entry.itemClass = "com.example." + entry.name;
        entry.kinds.add("melee");
        entry.bases.put(Keys.DAMAGE, 1.0);
        entry.bases.put(Keys.SPEED, 4.0);
        entry.before.add(line(Keys.DAMAGE, StatLine.Op.ADD, damage - 1, "minecraft:base_attack_damage"));
        entry.before.add(line(Keys.SPEED, StatLine.Op.ADD, -2.4, "minecraft:base_attack_speed"));
        entry.after = new ArrayList<>(entry.before);
        entry.plain.put(Keys.DURABILITY, 250.0);
        return entry;
    }

    static double base(String attribute) {
        return attribute.equals(Keys.DAMAGE) ? 1 : attribute.equals(Keys.SPEED) ? 4 : 0;
    }

    static Rules rules(String rules) {
        return Rules.read(Map.of("a.json", "{\"format\":1,\"rules\":[" + rules + "]}"));
    }

    static Entry preview(Entry entry, Rules rules) {
        return Preview.apply(entry, rules.rules, new Rules.Facts(entry.id, entry.mod, Set.of(), entry.kinds, Set.of()), Fixtures::base, "");
    }
}
