package com.craisinlord.gearbalancer.scan;

import com.craisinlord.gearbalancer.Platform;
import com.craisinlord.gearbalancer.core.Entry;
import com.craisinlord.gearbalancer.core.Slots;
import com.craisinlord.gearbalancer.core.StatLine;
import com.craisinlord.gearbalancer.core.StatMath;
import com.craisinlord.gearbalancer.core.Worn;
import com.craisinlord.gearbalancer.rules.RuleEngine;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.item.ItemStack;

public final class WornCheck {
    private static ServerPlayer attributesFor;
    private static List<Holder<Attribute>> attributeList = List.of();
    private record State(double base, double value, List<StatLine> lines) {
    }

    private static final int WAIT = 1;

    private final List<Entry> queue = new ArrayList<>();
    private final Map<String, ItemStack> stacks;
    private int next;
    private int wait;
    private boolean holding;
    private EquipmentSlot slot;
    private String curio;
    private Map<String, State> empty = Map.of();
    private final Map<Holder<Attribute>, Set<ResourceLocation>> ambient = new HashMap<>();
    private int warmup = 10;
    public final Worn worn = new Worn();

    public WornCheck(List<Entry> entries, Map<String, ItemStack> stacks) {
        this.stacks = stacks;
        for (Entry entry : entries) if (entry.variant == 0 && (!entry.after.isEmpty() || curioSlot(entry) != null) && !entry.failed
                && stacks.containsKey(entry.key()) && named(stacks.get(entry.key()))) queue.add(entry);
    }

    private static boolean named(ItemStack stack) {
        try {
            stack.getHoverName().getString();
            return true;
        } catch (Throwable broken) {
            return false;
        }
    }

    public boolean includes(String id) {
        for (Entry entry : queue) if (entry.id.equals(id)) return true;
        return false;
    }

    public boolean done() {
        return next >= queue.size() && !holding;
    }

    public int total() {
        return queue.size();
    }

    public int checked() {
        return next;
    }

    public void tick(ServerPlayer player) {
        if (warmup > 0) {
            modifiers(player, true);
            warmup--;
            return;
        }
        if (wait-- > 0) return;
        wait = WAIT;
        if (!holding) {
            modifiers(player, true);
            if (next >= queue.size()) return;
            Entry entry = queue.get(next);
            try {
                empty = read(player);
                ItemStack stack = stacks.get(entry.key()).copy();
                curio = entry.after.isEmpty() ? curioSlot(entry) : null;
                if (curio != null) {
                    slot = EquipmentSlot.MAINHAND;
                    if (!Platform.get().wearCurio(player, curio.substring("curio:".length()), stack)) throw new IllegalStateException("no curio slot " + curio);
                } else {
                    slot = slotFor(player, entry, stack);
                    player.setItemSlot(slot, stack);
                }
                holding = true;
            } catch (Throwable broken) {
                worn.add(entry.id, new Worn.Row("", "", 0, 0, 0, Worn.ERROR));
                Platform.get().clearCurios(player);
                next++;
            }
            return;
        }
        Entry entry = queue.get(next++);
        holding = false;
        try {
            if (curio != null) compare(entry, read(player), entry.curios, curio);
            else if (!player.getItemBySlot(slot).is(stacks.get(entry.key()).getItem())) worn.add(entry.id, new Worn.Row(slot.getName(), "", 0, 0, 0, Worn.GONE));
            else compare(entry, read(player), entry.after, slot.getName());
        } catch (Throwable broken) {
            worn.add(entry.id, new Worn.Row(curio != null ? curio : slot.getName(), "", 0, 0, 0, Worn.ERROR));
        }
        clear(player);
    }

    private void clear(ServerPlayer player) {
        for (EquipmentSlot each : EquipmentSlot.values()) if (each != EquipmentSlot.BODY) player.setItemSlot(each, ItemStack.EMPTY);
        player.getInventory().clearContent();
        Platform.get().clearCurios(player);
        player.removeAllEffects();
        modifiers(player, false);
        player.setHealth(player.getMaxHealth());
    }

    private void modifiers(ServerPlayer player, boolean learn) {
        attributes(player).forEach(holder -> {
            AttributeInstance instance = player.getAttribute(holder);
            if (instance == null) return;
            Set<ResourceLocation> known = ambient.computeIfAbsent(holder, k -> new HashSet<>());
            if (learn) {
                for (AttributeModifier modifier : instance.getModifiers()) known.add(modifier.id());
                return;
            }
            for (AttributeModifier modifier : List.copyOf(instance.getModifiers())) if (!known.contains(modifier.id())) instance.removeModifier(modifier.id());
        });
    }

    private static EquipmentSlot slotFor(ServerPlayer player, Entry entry, ItemStack stack) {
        EquipmentSlot worn = player.getEquipmentSlotForItem(stack);
        if (worn != EquipmentSlot.BODY && uses(entry, worn)) return worn;
        for (EquipmentSlot each : EquipmentSlot.values()) if (each != EquipmentSlot.BODY && uses(entry, each)) return each;
        return EquipmentSlot.MAINHAND;
    }

    private static String curioSlot(Entry entry) {
        if (!Platform.get().hasCurios() || entry.curios.isEmpty()) return null;
        return entry.curios.get(0).slot().startsWith("curio:") ? entry.curios.get(0).slot() : null;
    }

    private static boolean uses(Entry entry, EquipmentSlot slot) {
        return entry.after.stream().anyMatch(line -> Slots.matches(line.slot(), slot.getName()));
    }

    static synchronized void forget() {
        attributesFor = null;
        attributeList = List.of();
    }

    private static synchronized List<Holder<Attribute>> attributes(ServerPlayer player) {
        if (player != attributesFor) {
            List<Holder<Attribute>> out = new ArrayList<>();
            BuiltInRegistries.ATTRIBUTE.holders().forEach(holder -> {
                if (player.getAttribute(holder) != null) out.add(holder);
            });
            attributeList = List.copyOf(out);
            attributesFor = player;
        }
        return attributeList;
    }

    private static Map<String, State> read(ServerPlayer player) {
        Map<String, State> out = new LinkedHashMap<>();
        attributes(player).forEach(holder -> {
            AttributeInstance instance = player.getAttribute(holder);
            if (instance == null) return;
            List<StatLine> lines = new ArrayList<>();
            for (AttributeModifier modifier : instance.getModifiers()) lines.add(Reader.line("", holder, modifier));
            out.put(Reader.name(holder), new State(instance.getBaseValue(), instance.getValue(), lines));
        });
        return out;
    }

    private void compare(Entry entry, Map<String, State> now, List<StatLine> wornLines, String where) {
        for (Map.Entry<String, State> each : now.entrySet()) {
            String attribute = each.getKey();
            State before = empty.get(attribute);
            if (before == null) continue;
            Map<String, StatLine> lines = new LinkedHashMap<>();
            for (StatLine line : before.lines()) lines.put(line.modifierId(), line);
            boolean listed = false;
            for (StatLine line : wornLines) {
                if (!line.attribute().equals(attribute) || !matches(line.slot(), where)) continue;
                listed = true;
                lines.put(line.modifierId(), line);
            }
            double expected = clamp(attribute, StatMath.total(before.base(), new ArrayList<>(lines.values())));
            double actual = each.getValue().value();
            boolean match = StatMath.near(expected, actual);
            if (match && !listed) continue;
            worn.add(entry.id, new Worn.Row(where, attribute, expected, actual, before.value(), match ? Worn.MATCH : listed ? Worn.MISMATCH : Worn.EXTRA));
        }
        for (StatLine line : wornLines) {
            if (matches(line.slot(), where) && !line.attribute().equals("curio") && !now.containsKey(line.attribute())) {
                worn.add(entry.id, new Worn.Row(where, line.attribute(), 0, 0, 0, Worn.LACKS));
            }
        }
    }

    private static boolean matches(String line, String where) {
        return where.startsWith("curio:") ? line.equals(where) : Slots.matches(line, where);
    }

    private static double clamp(String attribute, double value) {
        Holder<Attribute> holder = RuleEngine.holder(attribute);
        return holder == null ? value : holder.value().sanitizeValue(value);
    }
}
