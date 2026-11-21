package com.craisinlord.gearbalancer.neo;

import com.craisinlord.gearbalancer.rules.Hooks;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.EventPriority;

final class NeoHooks {
    private record Listener<T extends Event>(EventPriority priority, Class<T> type, Consumer<T> body) {
        void add() {
            NeoForge.EVENT_BUS.addListener(priority, false, type, body);
        }

        void remove() {
            NeoForge.EVENT_BUS.unregister(body);
        }
    }

    private static final Map<Hooks.Kind, List<Listener<?>>> LISTENERS = new EnumMap<>(Hooks.Kind.class);

    private NeoHooks() {
    }

    static <T extends Event> void when(Hooks.Kind kind, Class<T> type, Consumer<T> body) {
        when(kind, EventPriority.NORMAL, type, body);
    }

    static <T extends Event> void when(Hooks.Kind kind, EventPriority priority, Class<T> type, Consumer<T> body) {
        LISTENERS.computeIfAbsent(kind, key -> new ArrayList<>()).add(new Listener<>(priority, type, body));
    }

    static void start() {
        Hooks.toggle((kind, active) -> {
            for (Listener<?> listener : LISTENERS.getOrDefault(kind, List.of())) {
                if (active) listener.add();
                else listener.remove();
            }
        });
    }
}
