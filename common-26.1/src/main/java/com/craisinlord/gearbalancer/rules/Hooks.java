package com.craisinlord.gearbalancer.rules;

import com.craisinlord.gearbalancer.scan.WornRun;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;

public final class Hooks {
    public enum Kind {
        SERVER_TICK,
        ATTRIBUTES,
        CURIOS,
        TOOLTIPS,
        MINING,
        CHUNKS,
        MOBS,
        VILLAGERS,
        HURT,
        TOOLS,
        CLIENT_TICK,
        KEYS
    }

    private static volatile boolean[] on = new boolean[Kind.values().length];
    private static BiConsumer<Kind, Boolean> toggle = (kind, active) -> { };

    private Hooks() {
    }

    public static boolean on(Kind kind) {
        return on[kind.ordinal()];
    }

    public static synchronized void toggle(BiConsumer<Kind, Boolean> next) {
        toggle = next;
        for (Kind kind : Kind.values()) if (on(kind)) next.accept(kind, true);
    }

    public static synchronized void set(Kind kind, boolean active) {
        if (on(kind) == active) return;
        boolean[] next = on.clone();
        next[kind.ordinal()] = active;
        on = next;
        toggle.accept(kind, active);
    }

    public static synchronized void sleepIf(Kind kind, BooleanSupplier idle) {
        if (on(kind) && idle.getAsBoolean()) set(kind, false);
    }

    public static synchronized void refresh() {
        ServerRules live = ServerRules.current();
        RuleEngine.Compiled compiled = live.compiled;
        Removal.Sets sets = live.removal.sets;
        set(Kind.ATTRIBUTES, !compiled.attributes().isEmpty());
        set(Kind.CURIOS, !compiled.curios().isEmpty());
        set(Kind.TOOLTIPS, !compiled.tooltips().isEmpty());
        set(Kind.HURT, compiled.trident());
        set(Kind.TOOLS, compiled.tools());
        set(Kind.MINING, WorldRules.mining());
        set(Kind.CHUNKS, WorldRules.replacesBlocks());
        set(Kind.VILLAGERS, !sets.removed().isEmpty());
        set(Kind.MOBS, !sets.mobs().isEmpty() || !sets.mobLimits().isEmpty() || !live.mobs.rules().isEmpty() || compiled.arrows() || live.mobData);
        set(Kind.SERVER_TICK, WornRun.running() || !sets.purged().isEmpty() || !sets.itemLimits().isEmpty() || !sets.mobLimits().isEmpty() || LinkRunner.active(live));
    }
}
