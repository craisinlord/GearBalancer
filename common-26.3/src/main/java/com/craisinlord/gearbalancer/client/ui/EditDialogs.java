package com.craisinlord.gearbalancer.client.ui;

import com.craisinlord.gearbalancer.client.Drafts;
import com.craisinlord.gearbalancer.core.ArmorSets;
import com.craisinlord.gearbalancer.core.Csv;
import com.craisinlord.gearbalancer.core.Entry;
import com.craisinlord.gearbalancer.core.Keys;
import com.craisinlord.gearbalancer.core.Rules;
import com.craisinlord.gearbalancer.core.Sheet;
import com.craisinlord.gearbalancer.core.Stat;
import com.craisinlord.gearbalancer.core.StatLine;
import com.craisinlord.gearbalancer.core.Tools;
import com.craisinlord.gearbalancer.scan.Attrs;
import com.mojang.blaze3d.platform.InputConstants;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;

final class EditDialogs {
    private EditDialogs() {
    }

    static final class Bulk extends Popup {
        private static final List<String> OPS = List.of("set", "scale", "add", "remove");
        private final BalanceScreen screen;
        private final List<Entry> chosen;
        private final List<String> columns;
        private String column;
        private int op = 1;
        private String value = "";

        Bulk(BalanceScreen screen, List<Entry> chosen, List<String> columns) {
            this.screen = screen;
            this.chosen = chosen;
            this.columns = columns;
            this.column = columns.contains(Keys.DAMAGE) ? Keys.DAMAGE : columns.get(0);
        }

        @Override
        String field() { return "bulk:value"; }

        @Override
        boolean shade() { return true; }

        @Override
        void layout(Kit kit) { center(kit, 280, 118); }

        @Override
        void render(Kit kit) {
            kit.box(x, y, w, h, Theme.window, Theme.accent);
            kit.text(Words.t("edit.bulk.title", chosen.size()), x + 9, y + 9, w - 18, Theme.strong);
            kit.text(Words.t("edit.bulk.stat"), x + 9, y + 29, 60, Theme.soft);
            int dropX = x + 70;
            kit.controls.drop(dropX, y + 25, w - 79, Words.column(column), click -> {
                Menu menu = new Menu(screen, dropX, y + 25, Kit.CONTROL);
                for (String each : columns) menu.check(Words.column(each), each.equals(column), () -> column = each);
                screen.popup(menu);
            });
            kit.text(Words.t("edit.bulk.how"), x + 9, y + 49, 60, Theme.soft);
            kit.controls.segments(x + 70, y + 45, Words.all("edit.op.", OPS), op, index -> op = index);
            boolean needs = op != 3;
            if (needs) {
                kit.text(Words.t("edit.bulk.value"), x + 9, y + 69, 60, Theme.soft);
                kit.focus.field(field(), x + 70, y + 65, w - 79, value, new Focus.Field().max(40).hint(column.equals(Sheet.TIER) ? "iron" : op == 1
                        ? "0.8" : "10").enter(this::apply), text -> value = text);
            }
            buttons(kit, screen, Words.t("edit.bulk.apply"), !needs || parse() != null, this::apply);
        }

        private Double parse() {
            if (column.equals(Sheet.TIER)) {
                int level = Tools.level(value);
                return level < 0 ? null : (double) level;
            }
            try {
                return Double.parseDouble(value.trim());
            } catch (NumberFormatException broken) {
                return null;
            }
        }

        private void apply() {
            Double number = op == 3 ? Double.valueOf(0) : parse();
            if (number == null) return;
            screen.closePopup(this);
            screen.edits.bulk(chosen, column, OPS.get(op), number);
        }
    }

    static final class AddAttribute extends Popup {
        private static final int ROW = 13;
        private static final int ROWS = 8;
        private static final String SEARCH = "add:search";
        private static final String VALUE = "add:value";
        private static final String ID = "add:id";
        private static final List<StatLine.Op> OPERATIONS = List.of(StatLine.Op.ADD, StatLine.Op.MULTIPLY_BASE, StatLine.Op.MULTIPLY_TOTAL);
        private final BalanceScreen screen;
        private final Entry entry;
        private final List<Entry> set;
        private final List<String> attributes;
        private final String scroll = "add" + System.identityHashCode(this);
        private List<String> shown;
        private String filter = "";
        private String chosen = "";
        private String value = "";
        private String modifier = "";
        private int operation;
        private int cursor = -1;
        private boolean reveal;
        private int scope;

        AddAttribute(BalanceScreen screen, Entry entry, List<Entry> set) {
            this.screen = screen;
            this.entry = entry;
            this.set = set;
            List<String> all = new ArrayList<>();
            for (Identifier id : BuiltInRegistries.ATTRIBUTE.keySet()) all.add(Attrs.name(id));
            all.sort(Comparator.comparing((String id) -> Words.column(id).toLowerCase(Locale.ROOT)).thenComparing(id -> id));
            this.attributes = all;
            this.shown = all;
        }

        @Override
        String field() { return SEARCH; }

        @Override
        boolean shade() { return true; }

        @Override
        void layout(Kit kit) { center(kit, 300, 254 + (set.size() > 1 ? 20 : 0)); }

        private void filter(String text) {
            filter = text;
            cursor = -1;
            String lower = text.toLowerCase(Locale.ROOT).trim();
            shown = lower.isEmpty() ? attributes : attributes.stream().filter(id -> id.contains(lower) || Words.column(id).toLowerCase(Locale.ROOT).contains(lower)).toList();
        }

        private void choose(String id) {
            chosen = id;
            String column = column();
            Stat now = entry.stat(column);
            double scale = Cells.typed(column);
            if (value.isBlank() && now.known()) value = Csv.number(Math.round(now.value() * (scale > 0 ? scale : 1) * 1000.0) / 1000.0);
            screen.kit.focus.start(VALUE, true);
        }

        @Override
        void render(Kit kit) {
            kit.box(x, y, w, h, Theme.window, Theme.accent);
            kit.text(Words.t("edit.add.title", entry.name), x + 9, y + 9, w - 18, Theme.strong);
            kit.focus.field(SEARCH, x + 9, y + 24, w - 18, filter, new Focus.Field().hint(Words.t("edit.add.search")).max(80).enter(this::pickCursor), this::filter);
            int top = y + 42;
            int area = ROWS * ROW;
            int offset = kit.scroll(scroll, x + 2, top, w - 4, area, shown.size() * ROW);
            if (reveal && cursor >= 0) {
                reveal = false;
                if (cursor * ROW < offset) kit.scrollTo(scroll, cursor * ROW);
                else if (cursor * ROW + ROW > offset + area) kit.scrollTo(scroll, cursor * ROW + ROW - area);
                offset = kit.scrollOf(scroll);
            }
            kit.clip(x + 2, top, w - 8, area);
            for (int index = Math.max(0, offset / ROW); index < shown.size() && index * ROW - offset < area; index++) {
                String id = shown.get(index);
                int row = top + index * ROW - offset;
                boolean on = id.equals(chosen);
                if (kit.pointed(x + 2, row, w - 8, ROW)) cursor = index;
                if (on) kit.fill(x + 2, row, w - 8, ROW, Theme.selected);
                else if (index == cursor) kit.fill(x + 2, row, w - 8, ROW, Theme.hover);
                String namespace = id.substring(0, id.indexOf(':'));
                int right = kit.right(kit.trim(namespace, w / 3), x + w - 12, row + 3, Theme.soft);
                kit.text(Words.column(id), x + 9, row + 3, w - 30 - right, on ? Theme.strong : Theme.text);
                if (kit.hover(x + 2, row, w - 8, ROW)) kit.tooltip(id);
                kit.hit("add:row " + id, x + 2, row, w - 8, ROW, click -> { if (click.button() == 0) Sounds.action(() -> choose(id)); }, false);
            }
            if (shown.isEmpty()) kit.text(Words.t("pick.none"), x + 9, top + 4, w - 18, Theme.soft);
            kit.unclip();
            int at = top + area + 8;
            List<String> how = Words.all("edit.add.op.", List.of("add", "base", "total"));
            kit.text(Words.t("edit.add.how"), x + 9, at + 4, 60, Theme.soft);
            kit.controls.segments(x + 70, at, how, operation, index -> operation = index);
            if (kit.hover(x + 70, at, kit.controls.segmentsWidth(how), Kit.CONTROL)) kit.tooltip(Words.t("edit.add.op.tip"));
            at += 20;
            kit.text(Words.t("edit.bulk.value"), x + 9, at + 4, 60, Theme.soft);
            kit.focus.field(VALUE, x + 70, at, w - 79, value, new Focus.Field().max(40).hint(chosen.isEmpty() ? Words.t("edit.add.pick") : operation == 0 ? "10" : "15%").enter(this::apply), text -> value = text);
            at += 20;
            boolean badId = !modifier.isBlank() && Rules.modifierId(modifier) == null;
            kit.text(Words.t(badId ? "edit.add.id.bad" : "edit.add.id"), x + 9, at + 4, 60, badId ? Theme.error : Theme.soft);
            if (kit.hover(x + 9, at, 60, Kit.CONTROL)) kit.tooltip(Words.t(badId ? "edit.add.id.rule" : "edit.add.id.tip"));
            kit.focus.field(ID, x + 70, at, w - 79, modifier, new Focus.Field().max(80).hint(Words.t(scope == 1 ? "edit.add.id.set" : "edit.add.id.blank")).enter(this::apply), text -> modifier = text);
            if (set.size() > 1) {
                at += 20;
                kit.text(Words.t("edit.add.to"), x + 9, at + 4, 60, Theme.soft);
                kit.controls.segments(x + 70, at, List.of(Words.t("edit.add.item"), Words.t("edit.add.set", set.size())), scope, index -> scope = index);
                if (kit.hover(x + 70, at, kit.controls.segmentsWidth(List.of(Words.t("edit.add.item"), Words.t("edit.add.set", set.size()))), Kit.CONTROL)) {
                    List<String> names = new ArrayList<>();
                    for (Entry piece : set) names.add(piece.name);
                    kit.tooltip(String.join("\n", names));
                }
            }
            buttons(kit, screen, Words.t("edit.bulk.apply"), ready(), this::apply);
        }

        private void pickCursor() {
            if (cursor >= 0 && cursor < shown.size()) choose(shown.get(cursor));
            else if (shown.size() == 1) choose(shown.get(0));
        }

        List<String> shown() { return shown; }
        int setSize() { return set.size(); }
        void wholeSet(boolean on) { scope = on && set.size() > 1 ? 1 : 0; }
        void type(int index) { operation = Math.max(0, Math.min(OPERATIONS.size() - 1, index)); }

        private boolean ready() { return !chosen.isEmpty() && parse() != null && (modifier.isBlank() || Rules.modifierId(modifier) != null); }

        private String column() { return operation == 0 ? chosen : Keys.percent(chosen); }

        private Double parse() {
            try {
                return Double.parseDouble(value.trim().replace("%", ""));
            } catch (NumberFormatException broken) {
                return null;
            }
        }

        private void apply() {
            if (!ready()) return;
            screen.closePopup(this);
            screen.edits.addAttribute(scope == 1 ? set : List.of(entry), chosen, parse(), OPERATIONS.get(operation), modifier.isBlank() ? "" : Rules.modifierId(modifier));
        }

        @Override
        boolean key(int key, int modifiers) {
            if (!screen.kit.focus.id().equals(SEARCH)) return false;
            if (key == InputConstants.KEY_DOWN || key == InputConstants.KEY_UP) {
                if (shown.isEmpty()) return true;
                cursor = cursor < 0 ? key == InputConstants.KEY_DOWN ? 0 : shown.size() - 1 : Math.floorMod(cursor + (key == InputConstants.KEY_DOWN ? 1 : -1), shown.size());
                reveal = true;
                return true;
            }
            return false;
        }
    }

    static List<Entry> armorSet(BalanceScreen screen, Entry entry) {
        Entry base = entry.original != null ? entry.original : entry;
        if (base.variant != 0 || ArmorSets.piece(base).isEmpty()) return List.of();
        String key = ArmorSets.setKey(base);
        String tier = screen.notes().tier(base);
        List<Entry> out = new ArrayList<>();
        Set<String> ids = new HashSet<>();
        for (String piece : ArmorSets.PIECES) {
            for (Entry each : screen.catalog.live()) {
                if (each.variant != 0 || each.liveKinds.contains("mob") || !piece.equals(ArmorSets.piece(each))) continue;
                if (!key.equals(ArmorSets.setKey(each)) || !tier.equals(screen.notes().tier(each)) || !ids.add(each.id)) continue;
                out.add(each);
            }
        }
        return out;
    }

    static final class Diff extends Popup {
        private static final int ROW = 12;
        private final BalanceScreen screen;
        private final List<Drafts.Change> changes;
        private final String scroll = "diff" + System.identityHashCode(this);

        Diff(BalanceScreen screen, List<Drafts.Change> changes) {
            this.screen = screen;
            this.changes = changes;
        }

        List<Drafts.Change> changes() { return changes; }

        @Override
        boolean shade() { return true; }

        @Override
        void layout(Kit kit) { center(kit, 360, Math.min(300, 64 + Math.max(1, changes.size()) * ROW)); }

        @Override
        void render(Kit kit) {
            kit.box(x, y, w, h, Theme.window, Theme.accent);
            kit.text(Words.t("edit.diff.title", changes.size()), x + 9, y + 9, w - 18, Theme.strong);
            int top = y + 24;
            int area = h - 24 - 28;
            int offset = kit.scroll(scroll, x + 2, top, w - 4, area, changes.size() * ROW);
            kit.clip(x + 2, top, w - 8, area);
            for (int index = Math.max(0, offset / ROW); index < changes.size() && index * ROW - offset < area; index++) {
                Drafts.Change change = changes.get(index);
                int row = top + index * ROW - offset;
                boolean tier = change.column().equals(Sheet.TIER) && change.entry().original != null;
                String before = tier ? change.entry().original.tier : Cells.number(change.column(), change.before());
                String after = tier ? change.entry().tier : change.after().known() || change.entry().has(change.column()) ? Cells.number(change.column(), change.after()) : Words.t("edit.diff.gone");
                int right = kit.right(before + " > " + after, x + w - 12, row + 2, Theme.text);
                kit.text(change.entry().name + "  " + Words.column(change.column()), x + 9, row + 2, w - 26 - right, Theme.muted);
            }
            if (changes.isEmpty()) kit.text(Words.t("edit.diff.none"), x + 9, top + 4, w - 18, Theme.soft);
            kit.unclip();
            int used = buttons(kit, screen, Words.t("edit.save"), !screen.edits.saving(), this::accept);
            kit.text(Words.t("edit.diff.later"), x + 9, y + h - 18, w - used - 30, Theme.soft);
        }

        private void accept() {
            screen.closePopup(this);
            if (screen.drafts.worldChanging()) screen.confirm(Words.t("edit.world.ask"), Words.t("edit.save"), screen.edits::save);
            else screen.edits.save();
        }

        @Override
        boolean key(int key, int modifiers) {
            if (key != InputConstants.KEY_RETURN && key != InputConstants.KEY_NUMPADENTER) return false;
            accept();
            return true;
        }
    }

    static List<String> editableColumns(BalanceScreen screen) {
        List<String> out = new ArrayList<>();
        for (String column : screen.prefs.view().columns) if (Drafts.editable(column)) out.add(column);
        for (String key : List.of(Keys.DAMAGE, Keys.SPEED, Keys.ARMOR, Keys.TOUGHNESS, Keys.DURABILITY, Keys.STACK)) if (!out.contains(key)) out.add(key);
        return out;
    }
}
