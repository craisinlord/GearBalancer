package com.craisinlord.gearbalancer.scan;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.resources.Identifier;

public final class Names {
    private static final Map<String, String> LEGACY = new HashMap<>();
    private static final Map<String, String> MODERN = new HashMap<>();

    static {
        for (String path : List.of("armor", "armor_toughness", "attack_damage", "attack_knockback", "attack_speed", "burning_time", "explosion_knockback_resistance",
                "fall_damage_multiplier", "flying_speed", "follow_range", "gravity", "jump_strength", "knockback_resistance", "luck", "max_absorption", "max_health",
                "movement_efficiency", "movement_speed", "oxygen_bonus", "safe_fall_distance", "scale", "step_height", "water_movement_efficiency")) {
            pair(path, "generic." + path);
        }
        for (String path : List.of("block_break_speed", "block_interaction_range", "entity_interaction_range", "mining_efficiency", "sneaking_speed",
                "submerged_mining_speed", "sweeping_damage_ratio")) {
            pair(path, "player." + path);
        }
        pair("spawn_reinforcements", "zombie.spawn_reinforcements");
    }

    private Names() {
    }

    private static void pair(String modern, String legacy) {
        LEGACY.put("minecraft:" + modern, "minecraft:" + legacy);
        MODERN.put("minecraft:" + legacy, "minecraft:" + modern);
    }

    public static String attribute(Identifier id) {
        String name = id.toString();
        return LEGACY.getOrDefault(name, name);
    }

    public static Identifier attributeId(String name) {
        Identifier id = Identifier.tryParse(name);
        if (id == null) return null;
        String modern = MODERN.get(id.toString());
        return modern == null ? id : Identifier.parse(modern);
    }
}
