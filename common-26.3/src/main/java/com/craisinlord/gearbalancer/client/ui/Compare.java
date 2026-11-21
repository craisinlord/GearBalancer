package com.craisinlord.gearbalancer.client.ui;

import com.craisinlord.gearbalancer.core.Csv;
import com.craisinlord.gearbalancer.core.Entry;
import com.craisinlord.gearbalancer.core.Sheet;
import com.craisinlord.gearbalancer.core.Stat;
import com.craisinlord.gearbalancer.core.StatMath;
import java.util.ArrayList;
import java.util.List;
import com.mojang.blaze3d.platform.InputConstants;

final class Compare extends Popup {
    private static final int ROW = 14;

    private final BalanceScreen screen;
    private final List<Entry> entries;
    private final String scroll = "compare" + System.identityHashCode(this);
    private final List<String> keys = new ArrayList<>();
    private final List<Entry> bests = new ArrayList<>();
    private final List<Boolean> differs = new ArrayList<>();
    private Boolean keysFor;
    private int sideways;

    Compare(BalanceScreen screen, List<Entry> entries) {
        this.screen = screen;
        this.entries = entries;
    }

    @Override
    boolean shade() { return true; }

    @Override
    void layout(Kit kit) { center(kit, 130 + entries.size() * 110, Math.max(160, kit.height - 40)); }

    private void keys() {
        boolean only = screen.prefs.differencesOnly;
        if (keysFor != null && keysFor == only) return;
        keysFor = only;
        keys.clear();
        bests.clear();
        differs.clear();
        for (String key : Sheet.comparedKeys(entries)) {
            boolean different = Sheet.differs(entries, key);
            if (only && !different) continue;
            keys.add(key);
            differs.add(different);
            bests.add(different ? Sheet.best(entries, key) : null);
        }
    }

    @Override
    void render(Kit kit) {
        kit.box(x, y, w, h, Theme.window, Theme.accent);
        kit.text(Words.t("compare.title", entries.size()), x + 8, y + 7, w / 2, Theme.strong);
        String toggle = Words.t("compare.differences");
        int size = 14 + kit.width(toggle);
        kit.controls.check(x + w - size - 28, y + 4, toggle, screen.prefs.differencesOnly, value -> screen.prefs.differencesOnly = value);
        kit.controls.button(x + w - 20, y + 4, 15, 14, "X", Controls.NORMAL, true, Words.t("close"), () -> screen.closePopup(this));
        int label = Math.min(120, w / 3);
        int room = w - label - 10;
        int cell = Math.max(78, room / entries.size());
        int maximum = Math.max(0, cell * entries.size() - room);
        sideways = Math.max(0, Math.min(maximum, sideways));
        int head = y + 22;
        kit.clip(x + label, head, room, 24);
        for (int index = 0; index < entries.size(); index++) {
            Entry entry = entries.get(index);
            int left = x + label + index * cell - sideways;
            Icon.drawStack(kit, screen.catalog.stack(entry), left + 3, head + 2, 16);
            kit.text(entry.name, left + 22, head + 2, cell - 26, Theme.text);
            kit.text(entry.modLabel(), left + 22, head + 12, cell - 26, Theme.soft);
        }
        kit.unclip();
        kit.fill(x + 1, head + 24, w - 2, 1, Theme.line);
        keys();
        int top = head + 26;
        int area = y + h - 6 - top;
        int offset = kit.scroll(scroll, x + 1, top, w - 2, area, keys.size() * ROW);
        kit.clip(x + 1, top, w - 6, area);
        for (int index = Math.max(0, offset / ROW); index < keys.size() && index * ROW - offset < area; index++) {
            String key = keys.get(index);
            int row = top + index * ROW - offset;
            Entry best = bests.get(index);
            if (index % 2 == 1) kit.fill(x + 1, row, w - 6, ROW, Theme.section);
            kit.text(Words.column(key), x + 8, row + 3, label - 12, differs.get(index) ? Theme.text : Theme.soft);
            kit.clip(x + label, row, room, ROW);
            for (int column = 0; column < entries.size(); column++) value(kit, entries.get(column), key, best, column, x + label + column * cell - sideways, row, cell);
            kit.unclip();
        }
        if (keys.isEmpty()) kit.text(Words.t("compare.same"), x + 8, top + 6, w - 16, Theme.soft);
        kit.unclip();
        if (maximum > 0) kit.wheel(x, head, w, 24, amount -> sideways -= (int) (amount * 30));
    }

    private void value(Kit kit, Entry entry, String key, Entry best, int column, int x, int y, int w) {
        if (!entry.has(key)) {
            kit.text("-", x + 22, y + 3, 10, Theme.strongLine);
            return;
        }
        Stat stat = entry.stat(key);
        boolean winner = best != null && stat.known() && StatMath.near(best.stat(key).value(), stat.value());
        int color = !stat.known() ? Theme.soft : winner ? Theme.good : Theme.text;
        int used = kit.text(Cells.number(key, stat), x + 22, y + 3, w - 26, color);
        Stat first = entries.get(0).stat(key);
        if (column > 0 && first.known() && stat.known()) {
            double change = Math.round((stat.value() - first.value()) * (key.endsWith("%") ? 10000.0 : 100.0)) / 100.0;
            if (change != 0) kit.text((change > 0 ? "+" : "") + Csv.number(change), x + 22 + used + 5, y + 3, w - used - 30, Theme.soft);
        }
    }

    @Override
    boolean key(int key, int modifiers) {
        switch (key) {
            case InputConstants.KEY_DOWN -> screen.kit.scrollTo(scroll, screen.kit.scrollOf(scroll) + ROW * 2);
            case InputConstants.KEY_UP -> screen.kit.scrollTo(scroll, screen.kit.scrollOf(scroll) - ROW * 2);
            case InputConstants.KEY_RIGHT -> sideways += 40;
            case InputConstants.KEY_LEFT -> sideways -= 40;
            case InputConstants.KEY_D -> screen.prefs.differencesOnly = !screen.prefs.differencesOnly;
            default -> {
                return false;
            }
        }
        return true;
    }
}
