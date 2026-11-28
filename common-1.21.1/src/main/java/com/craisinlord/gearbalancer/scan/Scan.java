package com.craisinlord.gearbalancer.scan;

import com.craisinlord.gearbalancer.Common;
import com.craisinlord.gearbalancer.core.Entry;
import com.craisinlord.gearbalancer.core.Guns;
import com.craisinlord.gearbalancer.core.Marks;
import com.craisinlord.gearbalancer.core.Once;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.flag.FeatureFlagSet;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackLinkedSet;
import net.minecraft.world.item.Items;

public final class Scan {
    private static final long SLICE = 3_000_000L;
    private static final long LIMIT = 4_000_000L;
    private static final long SLOW = 1_000_000L;
    private static final Once LOGGED = new Once();

    private final List<Item> items = new ArrayList<>();
    private final List<ItemStack> tabStacks = new ArrayList<>();
    private final Map<Item, List<ItemStack>> variants = new HashMap<>();
    private final Map<Item, Set<ItemStack>> kept = new HashMap<>();
    private final Removed removed = new Removed();
    private int nextStack;
    private int nextItem;

    public final List<Entry> found = new ArrayList<>();
    public final Map<String, ItemStack> stacks = new LinkedHashMap<>();
    public final List<String> tabErrors = new ArrayList<>();
    public final Map<String, Long> slowItems = new LinkedHashMap<>();
    public int scanned;
    public int slices;
    public int longSlices;
    public int unexplainedLongSlices;
    public long totalNanos;
    public long longestSlice;
    public long tabNanos;

    public Scan(FeatureFlagSet features, HolderLookup.Provider registries, boolean buildTabs, boolean operatorTabs) {
        BuiltInRegistries.ITEM.forEach(items::add);
        long start = System.nanoTime();
        try {
            // Vanilla only rebuilds its creative search index when its own rebuild runs, so let it run again
            if (buildTabs && CreativeModeTabs.tryRebuildTabContents(features, operatorTabs, registries)) CreativeModeTabs.CACHED_PARAMETERS = null;
        } catch (Throwable broken) {
            tabErrors.add("rebuild: " + broken);
        }
        for (CreativeModeTab tab : BuiltInRegistries.CREATIVE_MODE_TAB) {
            try {
                if (tab.getType() == CreativeModeTab.Type.CATEGORY) tabStacks.addAll(tab.getDisplayItems());
            } catch (Throwable broken) {
                tabErrors.add(BuiltInRegistries.CREATIVE_MODE_TAB.getKey(tab) + ": " + broken);
            }
        }
        tabNanos = System.nanoTime() - start;
    }

    public boolean done() {
        return nextItem >= items.size();
    }

    public int progress() {
        return items.isEmpty() ? 100 : 100 * nextItem / items.size();
    }

    public void slice(LivingEntity wearer) {
        long start = System.nanoTime();
        boolean slow = false;
        while (!done()) {
            long before = System.nanoTime();
            boolean tab = nextStack < tabStacks.size();
            Item item;
            if (tab) {
                ItemStack stack = tabStacks.get(nextStack++);
                item = stack.getItem();
                try {
                    variant(stack);
                } catch (Throwable broken) {
                    if (LOGGED.first("variant " + item.getClass().getName())) tabErrors.add("variant " + BuiltInRegistries.ITEM.getKey(item) + ": " + broken);
                }
            } else {
                item = items.get(nextItem++);
                item(item, wearer);
            }
            long now = System.nanoTime();
            if (now - before >= SLOW) {
                slow = true;
                String name = BuiltInRegistries.ITEM.getKey(item).toString();
                slowItems.merge(tab ? "creative tab " + name : name, now - before, Math::max);
            }
            if (now - start >= SLICE) break;
        }
        long spent = System.nanoTime() - start;
        slices++;
        totalNanos += spent;
        longestSlice = Math.max(longestSlice, spent);
        if (spent > LIMIT) {
            longSlices++;
            if (!slow) unexplainedLongSlices++;
        }
    }

    private void variant(ItemStack stack) {
        if (stack.getComponentsPatch().isEmpty() || stack.has(DataComponents.STORED_ENCHANTMENTS) || stack.has(DataComponents.POTION_CONTENTS)) return;
        ItemStack copy = stack.copy();
        if (!kept.computeIfAbsent(stack.getItem(), k -> ItemStackLinkedSet.createTypeAndComponentsSet()).add(copy)) return;
        variants.computeIfAbsent(stack.getItem(), k -> new ArrayList<>()).add(copy);
    }

    private void item(Item item, LivingEntity wearer) {
        if (item == Items.AIR) return;
        scanned++;
        ItemStack stack;
        try {
            stack = new ItemStack(item);
        } catch (Throwable broken) {
            if (LOGGED.first(item.getClass().getName())) Common.LOGGER.warn("Could not make a stack of {}", BuiltInRegistries.ITEM.getKey(item), broken);
            return;
        }
        Entry main = Reader.read(item, stack, 0, wearer);
        List<Entry> others = new ArrayList<>();
        List<ItemStack> otherStacks = new ArrayList<>();
        for (ItemStack variant : variants.getOrDefault(item, List.of())) {
            Entry entry = Reader.read(item, variant, others.size() + 1, wearer);
            if (entry.reasons.isEmpty() || !differs(main, entry) || others.stream().anyMatch(other -> !differs(other, entry))) continue;
            others.add(entry);
            otherStacks.add(variant);
        }
        if (main.reasons.isEmpty() && others.isEmpty()) return;
        if (!others.isEmpty()) {
            main.marks.add(Marks.VARIES);
            others.forEach(entry -> entry.marks.add(Marks.VARIES));
        }
        add(main, stack);
        for (int i = 0; i < others.size(); i++) add(others.get(i), otherStacks.get(i));
    }

    private void add(Entry entry, ItemStack stack) {
        entry.removed = removed.test(entry.id, stack);
        if (entry.name.isEmpty()) entry.name = entry.id;
        found.add(entry);
        stacks.put(entry.key(), stack);
    }

    private static boolean differs(Entry a, Entry b) {
        return !Reader.same(a.after, b.after) || !a.plain.getOrDefault("durability", 0.0).equals(b.plain.getOrDefault("durability", 0.0))
                || !a.curios.equals(b.curios) || (Guns.is(a) || Guns.is(b)) && !a.name.equals(b.name);
    }

    public String summary() {
        StringBuilder out = new StringBuilder();
        out.append("items scanned: ").append(scanned).append('\n');
        out.append("rows found: ").append(found.size()).append('\n');
        out.append("removed from the pack: ").append(found.stream().filter(entry -> entry.removed).count()).append('\n');
        out.append("failed to read: ").append(found.stream().filter(entry -> entry.failed).count()).append('\n');
        out.append("creative tabs ms: ").append(tabNanos / 1_000_000.0).append('\n');
        out.append("scan ms: ").append(totalNanos / 1_000_000.0).append('\n');
        out.append("slices: ").append(slices).append('\n');
        out.append("longest slice ms: ").append(longestSlice / 1_000_000.0).append('\n');
        out.append("slices over 4 ms: ").append(longSlices).append(", without a slow item: ").append(unexplainedLongSlices).append('\n');
        out.append("items over 1 ms: ").append(slowItems.size()).append('\n');
        slowItems.entrySet().stream().sorted(Map.Entry.<String, Long>comparingByValue().reversed()).limit(20)
                .forEach(slow -> out.append("  ").append(slow.getKey()).append(' ').append(slow.getValue() / 1_000_000.0).append(" ms\n"));
        for (String error : tabErrors) out.append("tab error: ").append(error).append('\n');
        return out.toString();
    }
}
