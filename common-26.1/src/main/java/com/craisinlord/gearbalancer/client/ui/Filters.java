package com.craisinlord.gearbalancer.client.ui;

import com.craisinlord.gearbalancer.client.Catalog;
import com.craisinlord.gearbalancer.core.Entry;
import com.craisinlord.gearbalancer.core.Sheet;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Function;

final class Filters {
    final Set<String> mods = new TreeSet<>();
    final Set<String> tags = new TreeSet<>();
    final Set<String> slots = new TreeSet<>();
    final Set<String> tiers = new TreeSet<>();
    private String namedMod;
    private int namedRevision = -1;
    private String modLabel;
    private final BalanceScreen screen;

    Filters(BalanceScreen screen) { this.screen = screen; }

    boolean inTab(Entry entry) {
        Set<String> kinds = entry.liveKinds;
        return switch (screen.prefs.tab) {
            case "weapons" -> kinds.contains("melee") || kinds.contains("weapon_guess") || kinds.contains("hook_only");
            case "ranged" -> kinds.contains("ranged") || kinds.contains("ranged_guess") || kinds.contains("arrow");
            case "armor" -> kinds.contains("armor") || kinds.contains("shield");
            case "tools" -> kinds.contains("tool");
            case "curios" -> kinds.contains("curio");
            case "mobs" -> kinds.contains("mob");
            default -> !kinds.contains("mob");
        };
    }

    boolean passes(Entry entry) {
        if (!inTab(entry)) return false;
        if (entry.removed && !screen.prefs.showRemoved) return false;
        if (entry.hidden && !screen.prefs.showHidden) return false;
        if (!mods.isEmpty() && !mods.contains(entry.mod)) return false;
        if (!tags.isEmpty() && entry.tags.stream().noneMatch(tags::contains)) return false;
        if (!slots.isEmpty() && entry.slots().stream().noneMatch(slots::contains)) return false;
        if (!tiers.isEmpty() && !tiers.contains(screen.notes().tier(entry))) return false;
        return true;
    }

    int count() {
        return (mods.isEmpty() ? 0 : 1) + (tags.isEmpty() ? 0 : 1) + (slots.isEmpty() ? 0 : 1) + (tiers.isEmpty() ? 0 : 1);
    }

    void clear() {
        mods.clear();
        tags.clear();
        slots.clear();
        tiers.clear();
        screen.changed();
    }

    int render(Kit kit, int right, int y) {
        String label = Words.t("filters") + (count() == 0 ? "" : " " + count());
        int w = kit.width(label) + 20;
        int x = right - w;
        kit.controls.drop(x, y, w, label, click -> {
            Menu menu = new Menu(screen, x, y, Kit.CONTROL);
            menu.check(Words.t("filter.mod"), !mods.isEmpty(), () -> pickMods(x));
            menu.check(Words.t("filter.slot"), !slots.isEmpty(), () -> pickSlot(x));
            menu.check(Words.t("filter.tag"), !tags.isEmpty(), () -> pickTag(x));
            menu.check(Words.t("filter.tier"), !tiers.isEmpty(), () -> pickTier(x));
            if (count() > 0) {
                menu.separator();
                menu.item(Words.t("filters.clear"), this::clear);
            }
            screen.popup(menu);
        });
        if (count() > 0) kit.outline(x, y, w, Kit.CONTROL, Theme.accent);
        right = x - 4;
        right = chip(kit, right, y, "tier", tiers, Words::pretty);
        right = chip(kit, right, y, "tag", tags, value -> value);
        right = chip(kit, right, y, "slot", slots, Words::pretty);
        right = chip(kit, right, y, "mod", mods, this::modName);
        return right;
    }

    private int chip(Kit kit, int right, int y, String id, Set<String> chosen, Function<String, String> name) {
        if (chosen.isEmpty() || right < 160) return right;
        String text = chosen.size() == 1 ? kit.trim(name.apply(chosen.iterator().next()), 70) : Words.t("filter." + id) + " " + chosen.size();
        String label = text + "  x";
        int w = kit.controls.buttonWidth(label);
        kit.controls.button(right - w, y, w, Kit.CONTROL, label, Controls.ON, true, Words.t("filter.remove"), () -> {
            chosen.clear();
            screen.changed();
        });
        return right - w - 4;
    }

    private String modName(String mod) {
        if (mod.equals(namedMod) && screen.catalog.revision() == namedRevision) return modLabel;
        String out = mod;
        for (Entry entry : screen.catalog.entries()) if (entry.mod.equals(mod)) {
            out = entry.modLabel();
            break;
        }
        namedMod = mod;
        namedRevision = screen.catalog.revision();
        modLabel = out;
        return out;
    }

    private static List<String> single(String value) { return value.isEmpty() ? List.of() : List.of(value); }

    private Map<String, Integer> values(Function<Entry, ? extends Collection<String>> function) {
        List<Entry> shown = screen.catalog.entries().stream().filter(entry -> inTab(entry) && (screen.prefs.showRemoved || !entry.removed)).toList();
        return Catalog.count(shown, function);
    }

    private void pick(int x, String id, Set<String> chosen, Map<String, Integer> options, Function<String, String> label) {
        List<PickList.Option> list = new ArrayList<>();
        options.forEach((value, count) -> list.add(new PickList.Option(value, label.apply(value), Integer.toString(count))));
        screen.popup(new PickList(screen, x, BalanceScreen.FILTERS, Words.t("filter." + id), list, chosen, screen::changed));
    }

    private void pickTier(int x) { pick(x, "tier", tiers, values(entry -> single(screen.notes().tier(entry))), Words::pretty); }
    private void pickTag(int x) { pick(x, "tag", tags, values(entry -> entry.tags), value -> value); }
    private void pickSlot(int x) { pick(x, "slot", slots, values(Entry::slots), Words::pretty); }

    private void pickMods(int x) {
        Map<String, String> names = new TreeMap<>();
        for (Entry entry : screen.catalog.entries()) names.put(entry.mod, entry.modLabel());
        Map<String, Integer> counts = values(entry -> List.of(entry.mod));
        List<PickList.Option> list = new ArrayList<>();
        counts.forEach((mod, count) -> list.add(new PickList.Option(mod, names.getOrDefault(mod, mod), Integer.toString(count))));
        list.sort((a, b) -> a.label().compareToIgnoreCase(b.label()));
        screen.popup(new PickList(screen, x, BalanceScreen.FILTERS, Words.t("filter.mod"), list, mods, screen::changed));
    }

    void pickColumns(int x, int y) {
        List<String> keys = new ArrayList<>(Sheet.TEXT);
        keys.remove(Sheet.NAME);
        List<String> stats = new ArrayList<>(screen.catalog.statKeys());
        Map<String, Integer> counts = new TreeMap<>();
        for (Entry entry : screen.catalog.entries()) if (inTab(entry)) for (String key : entry.stats.keySet()) counts.merge(key, 1, Integer::sum);
        stats.sort((a, b) -> {
            int byCount = Integer.compare(counts.getOrDefault(b, 0), counts.getOrDefault(a, 0));
            return byCount != 0 ? byCount : a.compareTo(b);
        });
        keys.addAll(stats);
        List<PickList.Option> list = new ArrayList<>();
        for (String key : keys) list.add(new PickList.Option(key, Words.column(key), counts.containsKey(key) ? counts.get(key).toString() : ""));
        Set<String> chosen = new LinkedHashSet<>(screen.prefs.view().columns);
        chosen.remove(Sheet.NAME);
        screen.popup(new PickList(screen, x, y, Words.t("columns"), list, chosen, () -> {
            List<String> columns = new ArrayList<>();
            columns.add(Sheet.NAME);
            for (String old : screen.prefs.view().columns) if (chosen.contains(old)) columns.add(old);
            for (String value : chosen) if (!columns.contains(value)) columns.add(value);
            screen.prefs.view().columns = columns;
        }).extra(Words.t("columns.reset"), () -> {
            screen.prefs.views.remove(screen.prefs.tab);
            screen.changed();
        }));
    }
}
