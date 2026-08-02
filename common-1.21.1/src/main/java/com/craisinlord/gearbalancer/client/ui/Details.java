package com.craisinlord.gearbalancer.client.ui;

import com.craisinlord.gearbalancer.core.Csv;
import com.craisinlord.gearbalancer.core.Entry;
import com.craisinlord.gearbalancer.core.Judge;
import com.craisinlord.gearbalancer.core.Keys;
import com.craisinlord.gearbalancer.core.Notes;
import com.craisinlord.gearbalancer.core.Stat;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.network.chat.Component;

final class Details {
    private static final Map<String, List<Double>> PLAIN = Map.of(
            Keys.MINE_STONE, List.of(1.0), Keys.MINE_LOG, List.of(1.0), Keys.MINE_DIRT, List.of(1.0),
            Keys.STACK, List.of(1.0, 64.0), Keys.FIRE, List.of(0.0), Keys.ENCHANT, List.of(0.0),
            Keys.FOOD, List.of(0.0), Keys.SATURATION, List.of(0.0));
    private static final int VALUE = 64;

    private final BalanceScreen screen;
    private String shown = "";
    private boolean allStats;
    private boolean effectsOpen;
    private boolean moreOpen;
    private int contentHeight;

    Details(BalanceScreen screen) { this.screen = screen; }

    void noted(Entry entry, Notes.Scope scope) {
        screen.catalog.saveNotes();
        if (scope == Notes.Scope.ITEM) {
            for (Entry each : screen.catalog.live()) if (each.id.equals(entry.id)) screen.catalog.rejudge(each);
        } else screen.catalog.rejudge();
    }

    static boolean plain(Entry entry, String key) {
        List<Double> values = PLAIN.get(key);
        if (values == null || entry.drafted.contains(key)) return false;
        Stat stat = entry.stat(key);
        return stat.known() && values.contains(stat.value());
    }

    void render(Kit kit, int x, int y, int w, int h, Entry entry) {
        kit.fill(x, y, w, h, Theme.panel);
        if (entry == null) return;
        if (!entry.key().equals(shown)) {
            shown = entry.key();
            kit.scrollTo("details", 0);
        }
        boolean editable = screen.catalog.viewed() == null;
        Icon.drawStack(kit, screen.catalog.stack(entry), x + 6, y + 6, 24);
        kit.text(entry.name, x + 36, y + 7, w - 42, Theme.strong);
        kit.text(entry.key(), x + 36, y + 19, w - 42, Theme.soft);
        int top = y + 35;
        kit.fill(x, top, w, 1, Theme.line);
        top++;
        int area = y + h - top;
        int offset = kit.scroll("details", x, top, w, area, contentHeight);
        kit.clip(x, top, w - 4, area);
        int at = top - offset + 4;
        int begin = at;

        at = section(kit, Words.t("details.stats"), x, at, w);
        int hidden = 0;
        for (String key : entry.stats.keySet()) {
            if (!allStats && plain(entry, key)) {
                hidden++;
                continue;
            }
            at = stat(kit, entry, key, x, at, w);
        }
        if (hidden > 0 || allStats) at = link(kit, allStats ? Words.t("details.fewer") : Words.t("details.all", hidden), x, at, w, () -> allStats = !allStats);
        if (screen.edits.on && editable && entry.variant == 0 && !entry.liveKinds.contains("mob")) at = addLink(kit, entry, x, at, w);

        if (!entry.also.isEmpty()) {
            at = section(kit, Words.t("details.also"), x, at + 4, w);
            for (String line : entry.also) {
                int space = line.indexOf(' ');
                kit.text(Words.column(line.substring(0, space)), x + 6, at, w / 2 - 4, Theme.muted);
                kit.right(kit.trim(line.substring(space + 1), w / 2 - 12), x + w - 10, at, Theme.text);
                at += 12;
            }
        }

        List<String> effects = Cells.effects(entry);
        if (!effects.isEmpty()) {
            at = fold(kit, Words.t("details.marks"), effectsOpen, x, at + 4, w, () -> effectsOpen = !effectsOpen);
            if (effectsOpen) for (String mark : effects) {
                kit.text(Words.mark(mark), x + 13, at, w - 24, Theme.soft);
                if (kit.hover(x, at - 1, w, 12) && Words.has("mark." + mark + ".tip")) kit.tooltip(Words.t("mark." + mark + ".tip"));
                at += 12;
            }
        }

        at = section(kit, Words.t("details.about"), x, at + 4, w);
        at = pair(kit, Words.t("column.mod"), entry.modLabel(), x, at, w);
        at = pair(kit, Words.t("column.kind"), String.join(", ", entry.liveKinds.stream().map(Words::kind).toList()), x, at, w);
        if (!entry.slots().isEmpty()) at = pair(kit, Words.t("column.slot"), String.join(", ", entry.slots()), x, at, w);
        if (!screen.notes().tier(entry).isEmpty()) at = pair(kit, Words.t("column.tier"), screen.notes().tier(entry), x, at, w);
        if (!entry.error.isEmpty()) at = kit.wrap(Component.literal(entry.error), x + 6, at, w - 16, Theme.error, 11);

        at = fold(kit, Words.t("details.more"), moreOpen, x, at + 4, w, () -> moreOpen = !moreOpen);
        if (moreOpen) {
            at = pair(kit, Words.t("details.class"), entry.itemClass.substring(entry.itemClass.lastIndexOf('.') + 1), x, at, w);
            if (editable) {
                Notes.Note note = screen.notes().items.get(entry.id);
                kit.focus.field("note:" + entry.id, x + 6, at + 2, w - 16, note == null || note.text == null ? "" : note.text, new Focus.Field().hint(Words.t("details.note.hint")).max(300), text -> {
                    screen.notes().edit(Notes.Scope.ITEM, entry).text = text.isBlank() ? null : text;
                    screen.catalog.noteText(entry.id);
                });
                at += 22;
                kit.controls.check(x + 6, at, Words.t("row.hide"), entry.hidden, value -> {
                    screen.notes().edit(Notes.Scope.ITEM, entry).hidden = value ? Boolean.TRUE : null;
                    noted(entry, Notes.Scope.ITEM);
                });
                at += 16;
            }
        }
        kit.unclip();
        contentHeight = at - begin + 8;
    }

    private int section(Kit kit, String title, int x, int y, int w) {
        kit.text(title, x + 6, y, w - 12, Theme.accent);
        return y + 12;
    }

    private int fold(Kit kit, String title, boolean open, int x, int y, int w, Runnable toggle) {
        boolean hover = kit.hover(x, y - 1, w - 4, 12);
        kit.arrow(x + 6, y + 2, open, hover ? Theme.accent : Theme.soft);
        kit.text(title, x + 14, y, w - 20, hover ? Theme.text : Theme.muted);
        kit.press(x, y - 1, w - 4, 12, toggle);
        return y + 12;
    }

    private int link(Kit kit, String label, int x, int y, int w, Runnable action) {
        boolean hover = kit.hover(x + 6, y - 1, kit.width(label) + 4, 12);
        kit.text(label, x + 6, y, w - 12, hover ? Theme.accent : Theme.soft);
        kit.press(x + 6, y - 1, kit.width(label) + 4, 12, action);
        return y + 12;
    }

    private int addLink(Kit kit, Entry entry, int x, int y, int w) {
        String label = Words.t("edit.add.open");
        boolean hover = kit.hover(x + 6, y - 1, kit.width(label) + 4, 12);
        kit.text(label, x + 6, y, w - 12, hover ? Theme.accent : Theme.soft);
        kit.hit("add:open " + entry.id, x + 6, y - 1, kit.width(label) + 4, 12, click -> { if (click.button() == 0) Sounds.action(() -> screen.edits.openAddAttribute(entry)); }, true);
        return y + 12;
    }

    private int pair(Kit kit, String label, String value, int x, int y, int w) {
        int size = Math.min(kit.width(label), w / 2 - 10);
        kit.text(label, x + 6, y, w / 2 - 10, Theme.soft);
        String shownValue = kit.trim(value, w - size - 24);
        kit.right(shownValue, x + w - 10, y, Theme.muted);
        if (!shownValue.equals(value) && kit.hover(x, y - 1, w, 12)) kit.tooltip(value);
        return y + 12;
    }

    private int stat(Kit kit, Entry entry, String key, int x, int y, int w) {
        Edits edits = screen.edits;
        Stat stat = entry.stat(key);
        boolean editable = edits.editable(entry, key);
        int vx = x + w - 10 - VALUE;
        if (editable && edits.editing(entry, key, "details")) {
            kit.text(Words.column(key), x + 6, y + 1, vx - x - 10, Theme.text);
            kit.focus.field(Edits.FIELD, vx, y - 2, VALUE + 4, edits.typed(), new Focus.Field().max(40).enter(edits::commit), edits::typed);
            return y + 16;
        }
        int rowH = editable ? 15 : 12;
        boolean hover = kit.hover(x, y - 1, w - 4, rowH);
        if (hover) kit.fill(x, y - 1, w - 4, rowH, Theme.hover);
        int ty = editable ? y + 2 : y;
        kit.text(Words.column(key), x + 6, ty, vx - x - 10, hover ? Theme.text : Theme.muted);
        String value = Cells.number(key, stat);
        if (editable) {
            kit.outline(vx, y - 1, VALUE + 4, rowH - 1, hover ? Theme.accent : Theme.line);
            kit.hit("detail:" + entry.id + " " + key, vx, y - 1, VALUE + 4, rowH - 1, click -> { if (click.button() == 0) edits.begin(entry, key, "details", null); }, false);
        } else if (!edits.on && edits.couldEdit(entry, key)) {
            kit.hit("detail:" + entry.id + " " + key, vx, y - 1, VALUE + 4, rowH - 1, click -> { if (click.button() == 0 && click.twice()) edits.hint(); }, false);
        }
        int right = kit.right(value, x + w - 10, ty, stat.known() ? Theme.text : Theme.soft);
        if (entry.drafted.contains(key) && entry.original != null) {
            String was = Cells.number(key, entry.original.stat(key));
            int wx = x + w - 10 - right - 6 - kit.width(was);
            if (wx > x + 6 + kit.width(Words.column(key))) {
                kit.text(was, wx, ty, kit.width(was), Theme.soft);
                kit.fill(wx, ty + 3, kit.width(was), 1, Theme.soft);
            }
        }
        if (hover) {
            List<String> lines = why(entry, key, stat);
            if (editable && !entry.drafted.contains(key)) lines.add(Words.t("edit.detail.tip"));
            if (!lines.isEmpty()) kit.tooltip(String.join("\n", lines));
        }
        return y + rowH;
    }

    private static List<String> why(Entry entry, String key, Stat stat) {
        List<String> out = new ArrayList<>();
        for (String step : Judge.why(entry, key)) {
            if (step.startsWith("reason:")) {
                String reason = step.substring(7);
                int at = reason.indexOf(':');
                String name = at < 0 ? reason : reason.substring(0, at);
                if (Cells.guess(name)) continue;
            }
            out.add(Words.why(step));
        }
        if (stat.known() && Keys.WITH_PLAYER_BASE.contains(key)) out.add(Words.t("why.raw", Csv.number(stat.raw())));
        return out;
    }
}
