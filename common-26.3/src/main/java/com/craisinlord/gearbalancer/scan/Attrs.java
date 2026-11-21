package com.craisinlord.gearbalancer.scan;

import java.util.List;
import java.util.Set;
import net.minecraft.resources.Identifier;

public final class Attrs {
    private static final List<String> PREFIXES = List.of("generic.", "horse.", "player.", "zombie.");
    private static final Set<String> PLAYER = Set.of("block_break_speed", "block_interaction_range", "entity_interaction_range", "mining_efficiency",
            "sneaking_speed", "submerged_mining_speed", "sweeping_damage_ratio");

    private Attrs() {
    }

    public static String name(Identifier id) {
        if (!id.getNamespace().equals("minecraft")) return id.toString();
        String path = id.getPath();
        if (PLAYER.contains(path)) return "minecraft:player." + path;
        if (path.equals("spawn_reinforcements")) return "minecraft:zombie." + path;
        return "minecraft:generic." + path;
    }

    public static Identifier id(String name) {
        Identifier id = name == null ? null : Identifier.tryParse(name);
        if (id == null || !id.getNamespace().equals("minecraft")) return id;
        for (String prefix : PREFIXES) if (id.getPath().startsWith(prefix)) return Identifier.withDefaultNamespace(id.getPath().substring(prefix.length()));
        return id;
    }
}
