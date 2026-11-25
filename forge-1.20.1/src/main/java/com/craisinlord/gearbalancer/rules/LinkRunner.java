package com.craisinlord.gearbalancer.rules;

import com.craisinlord.gearbalancer.port.Ids;

import com.craisinlord.gearbalancer.Common;
import com.craisinlord.gearbalancer.core.Links;
import com.craisinlord.gearbalancer.core.RuleMath;
import com.craisinlord.gearbalancer.core.Rules;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.ObjDoubleConsumer;
import java.util.function.ToDoubleFunction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;

public final class LinkRunner {
    private static final int EVERY = 10;
    private static final AtomicInteger COUNTER = new AtomicInteger();
    public static final Map<String, ToDoubleFunction<LivingEntity>> SOURCES = new ConcurrentHashMap<>();
    public static final Map<String, ObjDoubleConsumer<LivingEntity>> TARGETS = new ConcurrentHashMap<>();

    private record Injection(ResourceLocation id, String from, String to, double factor, boolean base, long until) { }

    private record Link(ResourceLocation id, String from, String to, double factor, boolean base, boolean copy) { }

    private record Applied(String attribute, ResourceLocation id) { }

    static final class State {
        private final Map<UUID, List<Injection>> injections = new ConcurrentHashMap<>();
        private final Map<UUID, Set<Applied>> applied = new HashMap<>();
        private final Map<EntityType<?>, List<Link>> byType = new IdentityHashMap<>();
        private List<Rules.Rule> cachedFor;
        private boolean anyRules;
    }

    private LinkRunner() {
    }

    public static boolean known(String name, boolean asSource) {
        return asSource ? SOURCES.containsKey(name) : TARGETS.containsKey(name);
    }

    public static String inject(LivingEntity entity, String from, String to, double factor, boolean base, int ticks) {
        ResourceLocation id = new ResourceLocation(Common.ID, "api/" + COUNTER.incrementAndGet());
        ServerRules live = ServerRules.current();
        if (live.empty()) return id.toString();
        live.links.injections.computeIfAbsent(entity.getUUID(), k -> new CopyOnWriteArrayList<>()).add(new Injection(id, from, to, factor, base, entity.level().getGameTime() + Math.max(1, ticks)));
        Hooks.set(Hooks.Kind.SERVER_TICK, true);
        return id.toString();
    }

    public static void tick(MinecraftServer server) {
        if (server.getTickCount() % EVERY != 0) return;
        runNow(server);
    }

    public static void runNow(MinecraftServer server) {
        ServerRules live = ServerRules.current();
        if (live.empty()) return;
        State state = live.links;
        List<Rules.Rule> rules = live.mobs.rules();
        if (rules != state.cachedFor) {
            state.byType.clear();
            state.cachedFor = rules;
            state.anyRules = rules.stream().anyMatch(rule -> rule.changes().stream().anyMatch(LinkRunner::linkOp));
        }
        if (!state.anyRules && state.injections.isEmpty() && state.applied.isEmpty()) return;
        Set<UUID> seen = new HashSet<>();
        if (state.anyRules) {
            for (ServerLevel level : server.getAllLevels()) for (Entity entity : level.getAllEntities()) if (entity instanceof LivingEntity living) visit(state, living, level, seen);
        } else {
            Set<UUID> wanted = new HashSet<>(state.injections.keySet());
            wanted.addAll(state.applied.keySet());
            for (UUID id : wanted) for (ServerLevel level : server.getAllLevels()) if (level.getEntity(id) instanceof LivingEntity living) {
                visit(state, living, level, seen);
                break;
            }
        }
        state.applied.keySet().retainAll(seen);
        state.injections.keySet().retainAll(seen);
        if (!state.anyRules && state.injections.isEmpty() && state.applied.isEmpty()) Hooks.refresh();
    }

    static boolean active(ServerRules live) {
        State state = live.links;
        return !state.injections.isEmpty() || !state.applied.isEmpty() || live.mobs.rules().stream().anyMatch(rule -> rule.changes().stream().anyMatch(LinkRunner::linkOp));
    }

    private static void visit(State state, LivingEntity entity, ServerLevel level, Set<UUID> seen) {
        List<Link> links = state.anyRules ? state.byType.computeIfAbsent(entity.getType(), type -> links(entity)) : List.of();
        List<Injection> injections = state.injections.getOrDefault(entity.getUUID(), List.of());
        if (links.isEmpty() && injections.isEmpty() && !state.applied.containsKey(entity.getUUID())) return;
        seen.add(entity.getUUID());
        update(state, entity, links, injections, level.getGameTime());
    }

    static boolean linkOp(Rules.Change change) {
        return change.op().equals("copy") || change.op().equals("inject");
    }

    private static List<Link> links(LivingEntity entity) {
        Map<String, List<String>> graph = new LinkedHashMap<>();
        List<Link> out = new ArrayList<>();
        for (RuleMath.Step step : MobRules.steps(entity)) {
            Rules.Change change = step.change();
            if (!linkOp(change)) continue;
            out.add(new Link(new ResourceLocation(step.modifierId()), change.target(), change.attribute(), change.value(), "base".equals(change.text()), change.op().equals("copy")));
            graph.computeIfAbsent(change.target(), k -> new ArrayList<>()).add(change.attribute());
        }
        List<String> order = Links.order(graph);
        out.sort((a, b) -> Integer.compare(order.indexOf(a.from()), order.indexOf(b.from())));
        return out;
    }

    private static void update(State state, LivingEntity entity, List<Link> links, List<Injection> injections, long now) {
        Set<Applied> wanted = new HashSet<>();
        for (Link link : links) apply(entity, link.id(), link.from(), link.to(), link.factor(), link.base(), link.copy(), wanted);
        for (Injection injection : injections) {
            if (injection.until() <= now) injections.remove(injection);
            else apply(entity, injection.id(), injection.from(), injection.to(), injection.factor(), injection.base(), false, wanted);
        }
        for (Applied old : state.applied.getOrDefault(entity.getUUID(), Set.of())) {
            if (wanted.contains(old)) continue;
            AttributeInstance instance = RuleEngine.instance(entity, old.attribute());
            if (instance != null) instance.removeModifier(Ids.uuid(old.id().toString()));
        }
        if (wanted.isEmpty()) state.applied.remove(entity.getUUID());
        else state.applied.put(entity.getUUID(), wanted);
    }

    private static void apply(LivingEntity entity, ResourceLocation id, String from, String to, double factor, boolean base, boolean copy, Set<Applied> wanted) {
        double source;
        ToDoubleFunction<LivingEntity> named = SOURCES.get(from);
        if (named != null) source = named.applyAsDouble(entity);
        else {
            AttributeInstance instance = RuleEngine.instance(entity, from);
            if (instance == null) return;
            source = base ? instance.getBaseValue() : instance.getValue();
        }
        double value = Links.value(source, factor);
        ObjDoubleConsumer<LivingEntity> target = TARGETS.get(to);
        if (target != null) {
            target.accept(entity, value);
            return;
        }
        AttributeInstance instance = RuleEngine.instance(entity, to);
        if (instance == null) return;
        if (copy) {
            if (instance.getBaseValue() != value) instance.setBaseValue(value);
            return;
        }
        AttributeModifier current = instance.getModifier(Ids.uuid(id.toString()));
        if (current == null || current.getAmount() != value) {
            if (current != null) instance.removeModifier(current.getId());
            instance.addTransientModifier(Ids.modifier(id.toString(), value, AttributeModifier.Operation.ADDITION));
        }
        wanted.add(new Applied(to, id));
    }
}
