package com.craisinlord.gearbalancer.forge;

import com.craisinlord.gearbalancer.rules.Hooks;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.EventPriority;

final class ForgeListeners {
    private record Listener<T extends Event>(EventPriority priority, Class<T> type, Consumer<T> body) {
        void add() {
            MinecraftForge.EVENT_BUS.addListener(priority, false, type, body);
        }

        void remove() {
            MinecraftForge.EVENT_BUS.unregister(body);
        }
    }

    private static final Map<Hooks.Kind, List<Listener<?>>> LISTENERS = new EnumMap<>(Hooks.Kind.class);

    private ForgeListeners() {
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
