package com.craisinlord.gearbalancer.client.ui;

import com.craisinlord.gearbalancer.client.Drafts;
import com.craisinlord.gearbalancer.core.Csv;
import com.craisinlord.gearbalancer.core.Entry;
import com.craisinlord.gearbalancer.core.Keys;
import com.craisinlord.gearbalancer.core.Projectiles;
import com.craisinlord.gearbalancer.core.Sheet;
import com.craisinlord.gearbalancer.core.Stat;
import com.craisinlord.gearbalancer.core.StatLine;
import com.craisinlord.gearbalancer.core.Tools;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

final class Edits {
    private final BalanceScreen screen;
    private final Drafts drafts = Drafts.get();
    static final String FIELD = "edit:value";
    boolean on;
    private boolean saving;
    private String picked = "";
    private Entry cell;
    private String cellColumn = "";
    private String cellWhere = "";
    private String typed = "";
    private long hintUntil;

    Edits(BalanceScreen screen) { this.screen = screen; }

    boolean saving() { return saving; }

    void toggle() { set(!on); }

    String denied() {
        if (drafts.allowed()) return "";
        return Words.t(screen.catalog.viewed() != null ? "edit.snapshot" : "edit.denied");
    }

    void set(boolean value) {
        if (value == on) return;
        if (value && !drafts.allowed()) {
            screen.say(denied());
            return;
        }
        if (value) {
            drafts.open();
            screen.say(Words.t("edit.hint"));
        } else cancel();
        on = value;
        picked = "";
    }

    private void said(Drafts.Said said) {
        screen.changed();
        if (said != null) screen.say(Words.t(said.key(), said.args()));
    }

    void undo() {
        drafts.undo();
        screen.changed();
    }

    void redo() {
        drafts.redo();
        screen.changed();
    }

    void remove(String id) {
        drafts.remove(id);
        screen.changed();
    }

    void discard() {
        drafts.discard();
        screen.changed();
    }

    void importFiles(List<Path> files) {
        Drafts.Imported done = drafts.importFiles(files);
        if (done == null) return;
        List<String> report = new ArrayList<>();
        report.add(Words.t("import.report.rules", done.rules(), done.files()));
        report.add(Words.t("import.report.skipped", done.skipped().size()));
        done.skipped().forEach(line -> report.add("  " + line));
        if (!done.renamed().isEmpty()) {
            report.add(Words.t("import.report.renamed", done.renamed().size()));
            done.renamed().forEach(line -> report.add("  " + line));
        }
        drafts.report(report);
        screen.changed();
        screen.say(Words.t("import.done", done.rules(), done.skipped().size()));
    }

    void exportMarkdown() {
        if (drafts.exportMarkdown(Words.t("export.title"), Words::column)) screen.say(Words.t("export.saved", "gear_balancer/exports/patch-notes.md"));
    }

    void exportAttributeSetter() { screen.say(Words.t("export.as", drafts.exportAttributeSetter())); }

    boolean editable(Entry entry, String column) {
        return on && couldEdit(entry, column);
    }

    boolean couldEdit(Entry entry, String column) {
        return Drafts.editable(column) && entry.variant == 0 && screen.catalog.viewed() == null && (!Projectiles.column(column) || Projectiles.field(entry, column) != null);
    }

    void hint() {
        String denied = denied();
        screen.say(denied.isEmpty() ? Words.t("edit.hint") : denied);
        hintUntil = System.currentTimeMillis() + 2500;
    }

    boolean hinting() { return !on && System.currentTimeMillis() < hintUntil; }

    void pick(Entry entry, String column) {
        picked = editable(entry, column) ? column : "";
    }

    String picked() { return on ? picked : ""; }

    boolean editing(Entry entry, String column, String where) {
        return cell != null && cell.key().equals(entry.key()) && column.equals(cellColumn) && where.equals(cellWhere);
    }

    String typed() { return typed; }

    void typed(String text) { typed = text; }

    void begin(Entry entry, String column, String where, String start) {
        if (!editable(entry, column)) return;
        if (cell != null) commit();
        cell = entry;
        cellColumn = column;
        cellWhere = where;
        typed = start != null ? start : current(entry, column);
        screen.kit.focus.start(FIELD, start == null);
    }

    void frame() {
        if (cell != null && !screen.kit.focus.id().equals(FIELD)) commit();
    }

    void cancel() {
        cell = null;
        if (screen.kit.focus.id().equals(FIELD)) screen.kit.focus.blur();
    }

    void commit() {
        Entry entry = cell;
        String column = cellColumn;
        String text = typed;
        cancel();
        if (entry == null) return;
        if (text.trim().equals(current(entry, column))) return;
        if (text.isBlank()) {
            drafts.clear(entry, column);
            screen.changed();
            return;
        }
        if (column.equals(Sheet.TIER)) {
            int level = Tools.level(text);
            if (level >= 0 && drafts.cell(entry, column, level)) screen.changed();
            else screen.say(Words.t("edit.tier", String.join(", ", Tools.NAMES)));
            return;
        }
        double value;
        try {
            value = Double.parseDouble(text.trim().replace("%", ""));
        } catch (NumberFormatException broken) {
            screen.say(Words.t("edit.number"));
            return;
        }
        double scale = Cells.typed(column);
        if (scale > 0) value /= scale;
        if (drafts.cell(entry, column, value)) screen.changed();
        else screen.say(Words.t("edit.number"));
    }

    private static String current(Entry entry, String column) {
        if (column.equals(Sheet.TIER)) return entry.tier == null ? "" : entry.tier;
        Stat now = entry.stat(column);
        double scale = Cells.typed(column);
        return now.known() ? Csv.number(Math.round(now.value() * (scale > 0 ? scale : 1) * 1000.0) / 1000.0) : "";
    }

    void bulk(List<Entry> chosen, String column, String op, double value) {
        double scale = Cells.typed(column);
        said(drafts.bulk(chosen, column, op, scale > 0 && !op.equals("scale") ? value / scale : value));
    }

    void openAddAttribute(Entry entry) {
        if (!on || entry.variant != 0 || screen.catalog.viewed() != null) return;
        screen.popup(new EditDialogs.AddAttribute(screen, entry, EditDialogs.armorSet(screen, entry)));
    }

    void addAttribute(List<Entry> targets, String attribute, double value, StatLine.Op operation, String modifier) {
        double scale = Cells.typed(operation == StatLine.Op.ADD ? attribute : Keys.percent(attribute));
        int count = drafts.added(targets, attribute, scale > 0 ? value / scale : value, operation, modifier);
        screen.changed();
        screen.say(count == 0 ? Words.t("edit.number") : Words.t("edit.add.done", Words.column(attribute), count));
    }

    void editRule(String id, JsonObject rule) {
        screen.popup(new Dialogs.Prompt(screen, Words.t("edit.rule", id), Words.t("edit.rule.note"), rule.toString(), text -> said(drafts.rule(id, text))).longer());
    }

    void newRule() {
        String template = "{\"id\":\"new_rule\",\"select\":{\"items\":[\"minecraft:iron_sword\"]},\"change\":{\"attribute\":\"" + Keys.DAMAGE + "\",\"op\":\"add\",\"value\":1}}";
        editRule("", JsonParser.parseString(template).getAsJsonObject());
    }

    void save() {
        if (saving || !drafts.changed()) return;
        if (drafts.draft().broken() != null) {
            screen.say(Words.t("edit.broken", drafts.draft().broken()));
            return;
        }
        saving = true;
        drafts.save(message -> {
            saving = false;
            screen.say(message);
        });
        screen.say(Words.t("edit.saving"));
    }
}
