package com.craisinlord.gearbalancer.core;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public final class Keys {
    public static final String DAMAGE = "minecraft:generic.attack_damage";
    public static final String SPEED = "minecraft:generic.attack_speed";
    public static final String ARMOR = "minecraft:generic.armor";
    public static final String TOUGHNESS = "minecraft:generic.armor_toughness";
    public static final String KNOCKBACK_RESISTANCE = "minecraft:generic.knockback_resistance";
    public static final String HEALTH = "minecraft:generic.max_health";
    public static final String MOVE = "minecraft:generic.movement_speed";
    public static final String REACH = "minecraft:player.entity_interaction_range";
    public static final String DPS = "dps";
    public static final String RANGED = "ranged_damage";
    public static final String DURABILITY = "durability";
    public static final String STACK = "stack_size";
    public static final String ENCHANT = "enchantability";
    public static final String MINE_STONE = "mining_stone";
    public static final String MINE_LOG = "mining_log";
    public static final String MINE_DIRT = "mining_dirt";
    public static final String FOOD = "nutrition";
    public static final String SATURATION = "saturation";
    public static final String FIRE = "fire_resistant";

    public static final Set<String> WITH_PLAYER_BASE = Set.of(DAMAGE, SPEED);
    public static final List<String> PLAIN = List.of(DURABILITY, STACK, ENCHANT, MINE_STONE, MINE_LOG, MINE_DIRT, FOOD, SATURATION, FIRE);

    private static final Map<String, String> ALIASES = new LinkedHashMap<>();

    static {
        ALIASES.put("damage", DAMAGE);
        ALIASES.put("dmg", DAMAGE);
        ALIASES.put("speed", SPEED);
        ALIASES.put("armor", ARMOR);
        ALIASES.put("armour", ARMOR);
        ALIASES.put("toughness", TOUGHNESS);
        ALIASES.put("kb", KNOCKBACK_RESISTANCE);
        ALIASES.put("health", HEALTH);
        ALIASES.put("move", MOVE);
        ALIASES.put("reach", REACH);
        ALIASES.put("dura", DURABILITY);
        ALIASES.put("stack", STACK);
        ALIASES.put("enchant", ENCHANT);
        ALIASES.put("mining", MINE_STONE);
        ALIASES.put("food", FOOD);
    }

    private Keys() {
    }

    public static String percent(String attribute) {
        return attribute + "%";
    }

    public static String resolve(String word, Set<String> known) {
        String text = word.toLowerCase(Locale.ROOT);
        if (known.contains(text)) return text;
        String alias = ALIASES.get(text);
        if (alias != null) return alias;
        String found = null;
        for (String key : known) {
            String tail = tail(key);
            if (tail.equals(text)) return key;
            if (found == null && key.endsWith(text)) found = key;
        }
        return found;
    }

    public static String tail(String key) {
        String path = key.substring(key.indexOf(':') + 1);
        return path.substring(path.lastIndexOf('.') + 1);
    }
}
