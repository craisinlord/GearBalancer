package com.craisinlord.gearbalancer.port;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;

public final class Ids {
    private static final Pattern NAMED = Pattern.compile("[a-z0-9_.-]+:[a-z0-9_./-]+");
    private static final int KEPT_NAMES = 4096;
    private static final Map<String, UUID> NAMES = new ConcurrentHashMap<>();

    private Ids() {
    }

    public static UUID uuid(String id) {
        if (id.indexOf(':') >= 0) return named(id);
        try {
            return UUID.fromString(id);
        } catch (IllegalArgumentException broken) {
            return named(id);
        }
    }

    private static UUID named(String id) {
        UUID known = NAMES.get(id);
        if (known != null) return known;
        UUID made = UUID.nameUUIDFromBytes(id.getBytes(StandardCharsets.UTF_8));
        if (NAMES.size() >= KEPT_NAMES) NAMES.clear();
        NAMES.put(id, made);
        return made;
    }

    public static String of(AttributeModifier modifier) {
        String name = modifier.getName();
        if (name != null && NAMED.matcher(name).matches() && uuid(name).equals(modifier.getId())) return name;
        return modifier.getId().toString();
    }

    public static String namespace(AttributeModifier modifier) {
        String id = of(modifier);
        int colon = id.indexOf(':');
        return colon < 0 ? "" : id.substring(0, colon);
    }

    public static AttributeModifier modifier(String id, double amount, AttributeModifier.Operation operation) {
        return new AttributeModifier(uuid(id), id, amount, operation);
    }
}
