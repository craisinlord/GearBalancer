package com.craisinlord.gearbalancer.rules;

import com.craisinlord.gearbalancer.sync.Sync;

public final class ServerRules {
    static final ServerRules EMPTY = new ServerRules();
    // per server, dropped on stop so rules dont carry into the next world
    private static volatile ServerRules active;

    volatile RuleEngine.Compiled compiled = RuleEngine.Compiled.EMPTY;
    volatile MobRules.State mobs = MobRules.State.EMPTY;
    final Removal.State removal = new Removal.State();
    final WorldRules.State world = new WorldRules.State();
    final LinkRunner.State links = new LinkRunner.State();
    private final Sync.State sync = new Sync.State();
    volatile boolean mobData;

    private ServerRules() {
    }

    public static ServerRules current() {
        ServerRules now = active;
        return now == null ? EMPTY : now;
    }

    static synchronized ServerRules open() {
        if (active == null) active = new ServerRules();
        return active;
    }

    public static synchronized void start() {
        stop();
        active = new ServerRules();
        Hooks.refresh();
    }

    public static synchronized void stop() {
        ServerRules old = active;
        active = null;
        if (old != null) Removal.save(old.removal);
        boolean tabs = old != null && !old.removal.sets.hidden().isEmpty() || FieldPatch.any();
        WorldRules.restoreBlocks();
        FieldPatch.restore();
        FieldPatch.lookup = null;
        if (tabs) Removal.changed.run();
        Hooks.refresh();
    }

    boolean empty() {
        return this == EMPTY;
    }

    public Sync.State sync() {
        return sync;
    }
}
