package com.craisinlord.gearbalancer.client.ui;

import com.craisinlord.gearbalancer.client.Prefs;
import com.craisinlord.gearbalancer.core.Csv;
import com.craisinlord.gearbalancer.core.Entry;
import com.craisinlord.gearbalancer.core.Guns;
import com.craisinlord.gearbalancer.core.Keys;
import com.craisinlord.gearbalancer.core.Notes;
import com.craisinlord.gearbalancer.core.Sheet;
import com.craisinlord.gearbalancer.core.Stat;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.Minecraft;
import com.mojang.blaze3d.platform.InputConstants;

final class Table {
    static final int ROW = 18;
    static final int HEAD = 16;
    private static final String SCROLL = "table";

    private final BalanceScreen screen;
    final Set<String> selected = new LinkedHashSet<>();
    private final Map<Entry, Map<String, String>> texts = new IdentityHashMap<>();
    private final Map<String, Integer> sizes = new HashMap<>();
    private List<Entry> textSource;
    private int textRevision = -1;
    private List<Entry> rows = List.of();
    private String current = "";
    private String anchor = "";
    private int cursor = -1;
    private int viewHeight = ROW;
    private int sideways;
    int drawn;

    Table(BalanceScreen screen) { this.screen = screen; }

    void reset() {
        current = "";
        cursor = -1;
        sideways = 0;
        screen.kit.scrollTo(SCROLL, 0);
    }

    void rowsChanged(List<Entry> now, List<Entry> source, int revision) {
        rows = now;
        if (source != textSource || revision != textRevision) {
            texts.clear();
            textSource = source;
            textRevision = revision;
        }
        cursor = -1;
        for (int index = 0; index < now.size(); index++) if (now.get(index).key().equals(current)) cursor = index;
    }

    Entry current() { return cursor >= 0 && cursor < rows.size() ? rows.get(cursor) : null; }

    void select(int index) {
        if (rows.isEmpty()) return;
        cursor = Math.max(0, Math.min(rows.size() - 1, index));
        current = rows.get(cursor).key();
        int top = cursor * ROW;
        int offset = screen.kit.scrollOf(SCROLL);
        if (top < offset) screen.kit.scrollTo(SCROLL, top);
        else if (top + ROW > offset + viewHeight) screen.kit.scrollTo(SCROLL, top + ROW - viewHeight);
    }

    void show(Entry entry) {
        for (int index = 0; index < rows.size(); index++) if (rows.get(index).key().equals(entry.key())) {
            select(index);
            anchor = entry.key();
            return;
        }
    }

    void focusFirst() { if (cursor < 0) select(0); }

    void selectAll() {
        if (!rows.isEmpty() && rows.stream().allMatch(entry -> selected.contains(entry.key()))) rows.forEach(entry -> selected.remove(entry.key()));
        else rows.forEach(entry -> selected.add(entry.key()));
    }

    void toggle(Entry entry) { if (!selected.remove(entry.key())) selected.add(entry.key()); }

    private void range(int to) {
        int from = -1;
        for (int index = 0; index < rows.size(); index++) if (rows.get(index).key().equals(anchor)) from = index;
        if (from < 0) from = to;
        for (int index = Math.min(from, to); index <= Math.max(from, to); index++) selected.add(rows.get(index).key());
    }

    private int width(Kit kit, String column) {
        return switch (column) {
            case Sheet.NAME -> 150;
            case Sheet.MOD, Sheet.KIND -> 92;
            case Sheet.MARKS, Sheet.ID -> 150;
            case Sheet.TIER, Sheet.SLOT -> 70;
            default -> sizes.computeIfAbsent(column, key -> Math.max(52, Math.min(88, kit.width(Words.column(key)) + 18)));
        };
    }

    void render(Kit kit, int x, int y, int w, int h) {
        screen.rows();
        drawn = 0;
        kit.fill(x, y, w, h, Theme.desk);
        List<String> columns = screen.prefs.view().columns;
        int[] widths = new int[columns.size()];
        int nameWidth = Math.min(width(kit, Sheet.NAME) + 30, Math.max(110, w / 2));
        int fixed = 0;
        for (int index = 0; index < widths.length; index++) {
            widths[index] = width(kit, columns.get(index));
            if (!columns.get(index).equals(Sheet.NAME)) fixed += widths[index];
        }
        int space = w - 4 - nameWidth;
        if (fixed < space) nameWidth += Math.min(90, space - fixed);
        int room = w - 4 - nameWidth;
        int maximum = Math.max(0, fixed - room);
        sideways = Math.max(0, Math.min(maximum, sideways));
        int bar = maximum > 0 ? 6 : 0;
        viewHeight = Math.max(ROW, h - HEAD - bar);

        header(kit, x, y, nameWidth, room, columns, widths);
        int offset = kit.scroll(SCROLL, x, y + HEAD, w, viewHeight, rows.size() * ROW);
        kit.clip(x, y + HEAD, w - 4, viewHeight);
        int first = Math.max(0, offset / ROW);
        int last = Math.min(rows.size(), (offset + viewHeight + ROW - 1) / ROW);
        for (int index = first; index < last; index++) row(kit, rows.get(index), index, x, y + HEAD + index * ROW - offset, w - 4, nameWidth);
        kit.clip(x + nameWidth, y + HEAD, room, viewHeight);
        for (int index = first; index < last; index++) cells(kit, rows.get(index), index, x, y + HEAD + index * ROW - offset, nameWidth, room, columns, widths);
        kit.unclip();
        kit.unclip();
        if (rows.isEmpty()) {
            kit.middle(Words.t(screen.catalog.entries().isEmpty() ? "empty.none" : "empty.filtered"), x, y + HEAD + 20, w, Theme.soft);
            if (screen.filters.count() > 0 || !screen.search().isEmpty()) {
                int size = kit.controls.buttonWidth(Words.t("filters.clear"));
                kit.controls.button(x + (w - size) / 2, y + HEAD + 36, size, Kit.CONTROL, Words.t("filters.clear"), Controls.NORMAL, true, "", () -> {
                    screen.filters.clear();
                    screen.search("");
                });
            }
        }
        if (bar > 0) sidewaysBar(kit, x + nameWidth, y + h - 5, room, fixed, maximum);
        kit.wheel(x, y, w, HEAD, amount -> sideways = Math.max(0, Math.min(maximum, sideways - (int) (amount * 30))));
    }

    private void sidewaysBar(Kit kit, int x, int y, int w, int total, int maximum) {
        int thumb = Math.max(14, w * w / Math.max(w, total));
        int left = x + (w - thumb) * sideways / Math.max(1, maximum);
        kit.fill(x, y, w, 3, Theme.section);
        kit.fill(left, y, thumb, 3, kit.hover(x, y - 1, w, 5) || kit.captured() ? Theme.muted : Theme.strongLine);
        kit.hit(x, y - 1, w, 5, click -> {
            int grab = click.x() >= left && click.x() < left + thumb ? click.x() - left : thumb / 2;
            Kit.Capture drag = (px, py) -> sideways = Math.max(0, Math.min(maximum, Math.round((px - grab - x) * maximum / (float) Math.max(1, w - thumb))));
            drag.move(click.x(), click.y());
            kit.capture(drag);
        });
    }

    private void header(Kit kit, int x, int y, int nameWidth, int room, List<String> columns, int[] widths) {
        kit.fill(x, y, nameWidth + room + 4, HEAD, Theme.panel);
        headCell(kit, Sheet.NAME, x, y, nameWidth);
        kit.clip(x + nameWidth, y, room, HEAD);
        int left = x + nameWidth - sideways;
        for (int index = 0; index < widths.length; index++) {
            String column = columns.get(index);
            if (column.equals(Sheet.NAME)) continue;
            headCell(kit, column, left, y, widths[index]);
            left += widths[index];
        }
        kit.unclip();
        kit.fill(x, y + HEAD - 1, nameWidth + room + 4, 1, Theme.line);
    }

    private void headCell(Kit kit, String column, int x, int y, int w) {
        boolean sorted = screen.prefs.view().sort.equals(column);
        boolean hover = kit.hover(x, y, w, HEAD);
        if (hover) kit.fill(x, y, w, HEAD - 1, Theme.hover);
        String label = Words.column(column);
        int color = sorted ? Theme.accent : hover ? Theme.text : Theme.muted;
        boolean text = Sheet.isText(column);
        int inner = w - 8 - (sorted ? 8 : 0);
        String shown = kit.trim(label, inner);
        int tx = text ? x + 5 : x + w - 5 - kit.width(shown);
        kit.g().text(kit.font(), shown, tx, y + 4, color, false);
        if (!shown.equals(label) && hover) kit.tooltip(label);
        if (sorted) triangle(kit, text ? tx + kit.width(shown) + 3 : tx - 8, y + 6, screen.prefs.view().descending, Theme.accent);
        kit.hit(x, y, w, HEAD, click -> {
            if (click.button() == 0) Sounds.action(() -> screen.sort(column));
            else if (click.button() == 1) headMenu(column, click.x(), click.y());
        });
    }

    private static void triangle(Kit kit, int x, int y, boolean down, int color) {
        for (int row = 0; row < 3; row++) kit.fill(x + row, down ? y + row : y + 2 - row, 5 - row * 2, 1, color);
    }

    private void headMenu(String column, int x, int y) {
        Menu menu = new Menu(screen, x, y, 2);
        menu.item(Words.t("head.high"), () -> sort(column, true));
        menu.item(Words.t("head.low"), () -> sort(column, false));
        if (!column.equals(Sheet.NAME)) {
            List<String> columns = screen.prefs.view().columns;
            int at = columns.indexOf(column);
            menu.separator();
            menu.item(Words.t("head.left"), "", at > 1, false, () -> move(column, -1));
            menu.item(Words.t("head.right"), "", at < columns.size() - 1, false, () -> move(column, 1));
            menu.item(Words.t("head.hide"), () -> {
                List<String> next = new ArrayList<>(columns);
                next.remove(column);
                screen.prefs.view().columns = next;
            });
        }
        screen.popup(menu);
    }

    private void sort(String column, boolean descending) {
        screen.prefs.view().sort = column;
        screen.prefs.view().descending = descending;
        screen.changed();
    }

    private void sortMenu() {
        Menu menu = new Menu(screen, 60, 64, 2);
        Prefs.View view = screen.prefs.view();
        for (String column : view.columns) {
            boolean now = view.sort.equals(column);
            menu.item(Words.column(column), now ? Words.t(view.descending ? "head.high" : "head.low") : "", true, now, () -> screen.sort(column));
        }
        screen.popup(menu);
    }

    private void move(String column, int step) {
        List<String> next = new ArrayList<>(screen.prefs.view().columns);
        int at = next.indexOf(column);
        next.remove(at);
        next.add(Math.max(1, Math.min(next.size(), at + step)), column);
        screen.prefs.view().columns = next;
    }

    private void row(Kit kit, Entry entry, int index, int x, int y, int w, int nameWidth) {
        drawn++;
        boolean chosen = selected.contains(entry.key());
        boolean hover = kit.hover(x, y, w, ROW);
        int fill = index == cursor ? Theme.selected : chosen ? Theme.picked : hover ? Theme.hover : index % 2 == 0 ? Theme.desk : Theme.stripe;
        kit.fill(x, y, w, ROW, fill);
        if (index == cursor) kit.fill(x, y, 2, ROW, Theme.accent);
        kit.hit(x, y, w, ROW, click -> clicked(entry, index, click));

        boolean boxHover = kit.hover(x + 3, y, 14, ROW);
        kit.box(x + 5, y + 5, 8, 8, chosen ? Theme.accent : Theme.desk, boxHover ? Theme.accent : chosen ? Theme.accent : Theme.line);
        kit.hit(x + 2, y, 14, ROW, click -> {
            select(index);
            anchor = entry.key();
            toggle(entry);
        });
        Icon.drawStack(kit, screen.catalog.stack(entry), x + 17, y + 1, 16);
        int color = entry.removed || entry.hidden ? Theme.soft : Theme.text;
        kit.text(entry.name, x + 36, y + 5, nameWidth - 40, color);
        if (entry.removed) {
            int size = Math.min(kit.width(entry.name), nameWidth - 40);
            kit.fill(x + 36, y + 9, size, 1, Theme.soft);
        }
    }

    private void cells(Kit kit, Entry entry, int index, int x, int y, int nameWidth, int room, List<String> columns, int[] widths) {
        int left = x + nameWidth - sideways;
        for (int at = 0; at < widths.length; at++) {
            String column = columns.get(at);
            if (column.equals(Sheet.NAME)) continue;
            int cell = widths[at];
            if (left + cell > x + nameWidth && left < x + nameWidth + room) cell(kit, entry, index, column, left, y, cell);
            left += cell;
        }
    }

    private void cell(Kit kit, Entry entry, int index, String column, int x, int y, int w) {
        Edits edits = screen.edits;
        boolean editable = edits.editable(entry, column);
        if (editable) {
            kit.hit("cell:" + entry.id + " " + column, x, y, w, ROW, click -> {
                clicked(entry, index, click);
                if (click.button() != 0) return;
                edits.pick(entry, column);
                if (click.twice()) edits.begin(entry, column, "table", null);
            }, false);
            if (edits.editing(entry, column, "table")) {
                kit.focus.field(Edits.FIELD, x + 1, y + 1, w - 2, edits.typed(), new Focus.Field().max(40).enter(edits::commit), edits::typed);
                return;
            }
            boolean picked = index == cursor && column.equals(edits.picked());
            kit.outline(x + 1, y + 1, w - 2, ROW - 2, picked ? Theme.accent : Theme.line);
        } else if (!edits.on && edits.couldEdit(entry, column)) {
            kit.hit("cell:" + entry.id + " " + column, x, y, w, ROW, click -> {
                clicked(entry, index, click);
                if (click.button() == 0 && click.twice()) edits.hint();
            }, false);
        }
        if (entry.drafted.contains(column)) {
            kit.fill(x + 3, y + ROW - 3, w - 6, 1, Theme.accent);
            if (entry.original != null && kit.hover(x, y, w, ROW)) kit.tooltip(Words.t("edit.cell.was", column.equals(Sheet.TIER)
                    ? entry.original.tier : Cells.number(column, entry.original.stat(column))) + (column.equals(Keys.DURABILITY)
                    || column.equals(Keys.STACK) ? "\n" + Words.t("edit.cell.later") : ""));
        }
        if (Sheet.isText(column)) {
            kit.text(shown(entry, column), x + 5, y + 5, w - 8, column.equals(Sheet.MARKS) || column.equals(Sheet.KIND) ? Theme.soft : Theme.muted);
            return;
        }
        if (!entry.has(column)) {
            if (editable && kit.hover(x, y, w, ROW)) kit.tooltip(Words.t("edit.cell.tip"));
            return;
        }
        Stat stat = entry.stat(column);
        kit.right(shown(entry, column), x + w - 7, y + 5, stat.known() ? Theme.text : Theme.soft);
        if (!kit.hover(x, y, w, ROW)) return;
        List<String> tip = new ArrayList<>(Cells.reasons(stat));
        if (column.equals(Keys.RANGED) && Guns.is(entry) && screen.prefs.target > 0 && stat.known()) {
            int shots = Guns.hits(screen.prefs.target, stat.value());
            if (shots > 0) tip.add(Words.t(shots == 1 ? "gun.shot" : "gun.shots", shots, Csv.number(screen.prefs.target)));
        }
        if (editable && !entry.drafted.contains(column) && tip.isEmpty()) tip.add(Words.t("edit.cell.tip"));
        if (!tip.isEmpty() && !entry.drafted.contains(column)) kit.tooltip(String.join("\n", tip));
    }

    private String shown(Entry entry, String column) {
        Map<String, String> known = texts.computeIfAbsent(entry, ignored -> new HashMap<>());
        String text = known.get(column);
        if (text == null) {
            text = column.equals(Sheet.MARKS) ? String.join(", ", Cells.effects(entry).stream().map(Words::mark).toList())
                    : column.equals(Sheet.KIND) ? String.join(", ", entry.liveKinds.stream().map(Words::kind).toList())
                    : Sheet.isText(column) ? Sheet.text(entry, column, screen.notes())
                    : Cells.number(column, entry.stat(column));
            known.put(column, text);
        }
        return text;
    }

    private void clicked(Entry entry, int index, Kit.Click click) {
        select(index);
        screen.edits.pick(entry, "");
        if (click.button() == 1) {
            rowMenu(entry, click.x(), click.y());
            return;
        }
        if (click.button() != 0) return;
        if (click.shift()) range(index);
        else if (click.control()) toggle(entry);
        else if (click.twice()) screen.prefs.details = true;
        if (!click.shift()) anchor = entry.key();
    }

    void rowMenu(Entry entry, int x, int y) {
        Menu menu = new Menu(screen, x, y, 2);
        menu.check(Words.t("row.select"), selected.contains(entry.key()), () -> toggle(entry));
        menu.item(Words.t("compare"), "Ctrl E", selected.size() >= 2 && selected.size() <= BalanceScreen.MOST_COMPARED, false, screen::compare);
        menu.separator();
        menu.item(Words.t("row.copy_id"), () -> {
            Minecraft.getInstance().keyboardHandler.setClipboard(entry.id);
            screen.say(Words.t("copied_id", entry.id));
        });
        menu.item(Words.t("row.only_mod"), () -> {
            screen.filters.mods.clear();
            screen.filters.mods.add(entry.mod);
            screen.changed();
        });
        if (screen.catalog.viewed() == null) {
            menu.separator();
            if (entry.kinds.contains("weapon_guess") || entry.kinds.contains("ranged_guess") || entry.kinds.contains("hook_only")) {
                Boolean answer = screen.notes().weapon(entry);
                menu.check(Words.t("row.weapon"), Boolean.TRUE.equals(answer), () -> weapon(entry, Boolean.TRUE.equals(answer) ? null : Boolean.TRUE));
                menu.check(Words.t("row.not_weapon"), Boolean.FALSE.equals(answer), () -> weapon(entry, Boolean.FALSE.equals(answer) ? null : Boolean.FALSE));
            }
            menu.check(Words.t("row.hide"), entry.hidden, () -> {
                screen.notes().edit(Notes.Scope.ITEM, entry).hidden = entry.hidden ? null : Boolean.TRUE;
                screen.details.noted(entry, Notes.Scope.ITEM);
            });
        }
        screen.popup(menu);
    }

    private void weapon(Entry entry, Boolean answer) {
        screen.notes().edit(Notes.Scope.ITEM, entry).weapon = answer;
        screen.details.noted(entry, Notes.Scope.ITEM);
    }

    boolean navigates(int key) {
        return key == InputConstants.KEY_UP || key == InputConstants.KEY_DOWN || key == InputConstants.KEY_PAGEUP || key == InputConstants.KEY_PAGEDOWN
                || key == InputConstants.KEY_HOME || key == InputConstants.KEY_END || key == InputConstants.KEY_LEFT || key == InputConstants.KEY_RIGHT;
    }

    boolean key(int key, boolean shift, boolean control) {
        screen.rows();
        int page = Math.max(1, viewHeight / ROW - 1);
        int before = cursor;
        switch (key) {
            case InputConstants.KEY_DOWN -> select(cursor + 1);
            case InputConstants.KEY_UP -> select(Math.max(0, cursor - 1));
            case InputConstants.KEY_PAGEDOWN -> select(cursor + page);
            case InputConstants.KEY_PAGEUP -> select(Math.max(0, cursor - page));
            case InputConstants.KEY_HOME -> select(0);
            case InputConstants.KEY_END -> select(rows.size() - 1);
            case InputConstants.KEY_LEFT -> sideways = Math.max(0, sideways - 40);
            case InputConstants.KEY_RIGHT -> sideways += 40;
            case InputConstants.KEY_SPACE -> {
                if (current() == null) return false;
                toggle(current());
                anchor = current;
            }
            case InputConstants.KEY_RETURN, InputConstants.KEY_NUMPADENTER -> {
                if (current() == null) return false;
                if (!screen.edits.picked().isEmpty()) screen.edits.begin(current(), screen.edits.picked(), "table", null);
                else screen.prefs.details = !screen.prefs.details;
            }
            case Kit.KEY_MENU -> {
                if (current() == null) return false;
                rowMenu(current(), 60, 70);
            }
            case InputConstants.KEY_S -> sortMenu();
            case InputConstants.KEY_DELETE, InputConstants.KEY_BACKSPACE -> selected.clear();
            default -> {
                return false;
            }
        }
        if (shift && navigates(key) && cursor >= 0) {
            if (anchor.isEmpty() && before >= 0 && before < rows.size()) anchor = rows.get(before).key();
            range(cursor);
        }
        return true;
    }
}
