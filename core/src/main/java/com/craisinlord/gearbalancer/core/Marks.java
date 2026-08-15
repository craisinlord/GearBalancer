package com.craisinlord.gearbalancer.core;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class Marks {
    public static final String HIT = "hit_hook";
    public static final String BONUS = "damage_bonus";
    public static final String ATTACK = "attack_hook";
    public static final String SWING = "swing_hook";
    public static final String USE = "use";
    public static final String TICK = "tick";
    public static final String DURABILITY = "custom_durability";
    public static final String ATTRIBUTES = "custom_attributes";
    public static final String CHANGED = "changed_by_event";
    public static final String STACK = "stack_dependent";
    public static final String VARIES = "varies_by_stack";
    public static final String PARTLY_UNREAD = "partly_unread";
    public static final String CURIO_UNREAD = "curio_unread";
    public static final String HOOKS_UNREAD = "hooks_unread";
    public static final String RANGED_UNREAD = "ranged_unread";
    public static final String WORN = "changes_wearer";
    public static final String WORN_DIFFERENT = "differs_when_worn";
    public static final String REMOVED = "removed";
    public static final String NO_DAMAGE = "no_damage";
    public static final String UNREADABLE = "unreadable";
    public static final String NOTHING = "nothing";
    public static final String SWAPS = "swaps_when_held";

    public static final Set<String> COMBAT_HOOKS = Set.of(HIT, BONUS, ATTACK);
    public static final List<String> ANSWERABLE = List.of(HIT, BONUS, ATTACK, SWING, USE, TICK, DURABILITY);

    private static final List<String> ORDER = List.of(UNREADABLE, NO_DAMAGE, RANGED_UNREAD, WORN_DIFFERENT, HIT, BONUS, ATTACK, WORN, SWAPS, STACK, VARIES, REMOVED,
            TICK, SWING, USE, DURABILITY, PARTLY_UNREAD, CURIO_UNREAD, HOOKS_UNREAD);
    private static final Map<String, Integer> PLACE = place();
    private static final Comparator<String> BY_PLACE = Comparator.comparingInt((String mark) -> PLACE.getOrDefault(mark, ORDER.size())).thenComparing(mark -> mark);
    private static final Set<String> QUIET = Set.of(CHANGED, ATTRIBUTES);

    private Marks() {
    }

    private static Map<String, Integer> place() {
        Map<String, Integer> out = new HashMap<>();
        for (int index = 0; index < ORDER.size(); index++) out.put(ORDER.get(index), index);
        return out;
    }

    public static List<String> facts(Set<String> marks) {
        List<String> out = new ArrayList<>();
        for (String mark : marks) if (!QUIET.contains(mark)) out.add(mark);
        out.sort(BY_PLACE);
        return out;
    }
}
