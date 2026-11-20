package com.craisinlord.gearbalancer.client.ui;

import com.craisinlord.gearbalancer.client.Prefs;
import com.craisinlord.gearbalancer.core.Csv;
import com.craisinlord.gearbalancer.core.Entry;
import com.craisinlord.gearbalancer.core.Keys;
import com.craisinlord.gearbalancer.core.Plot;
import com.craisinlord.gearbalancer.core.Rank;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

final class Ranking {
    static final List<String> KEYS = List.of(Keys.DPS, Keys.DAMAGE, Keys.SPEED);
    private static final List<String> LABELS = List.of("dps", "damage", "speed");
    private static final String SCROLL = "chart:rank";
    private static final double PLAYER = 20;
    private static final int ROW = 18;
    private static final int HEAD = 14;
    private static final int GAP = 16;
    private static final int BAR = 2 * Kit.CONTROL + 6;

    private final BalanceScreen screen;
    private final Chart chart;
    private List<Entry> builtRows;
    private String builtKey = "";
    private int builtRevision = -1;
    private Rank rank;
    private String[] values = new String[0];
    private String[] numbers = new String[0];
    private String[] outliers = new String[0];
    private String[] facts = new String[0];
    private String[] hitTexts = new String[0];
    private double[] hitTargets = new double[0];
    private Map<String, Integer> colors = Map.of();
    private List<String> mods = List.of();
    private Map<String, String> modNames = Map.of();
    private Map<String, Plot.Far> far = Map.of();
    private boolean builtFar;
    private boolean all;
    int drawn;

    Ranking(BalanceScreen screen, Chart chart) {
        this.screen = screen;
        this.chart = chart;
    }

    private Prefs prefs() { return screen.prefs; }

    private String key() { return KEYS.contains(prefs().rankBy) ? prefs().rankBy : Keys.DPS; }

    void forget() { builtRows = null; }

    private void build() {
        List<Entry> rows = screen.rows();
        if (rows == builtRows && key().equals(builtKey) && screen.catalog.revision() == builtRevision && prefs().rankTier == builtFar) return;
        builtRows = rows;
        builtKey = key();
        builtRevision = screen.catalog.revision();
        builtFar = prefs().rankTier;
        rank = Rank.of(rows, key(), entry -> entry.has(Keys.DAMAGE) || entry.has(Keys.SPEED) || entry.has(Keys.DPS));
        List<Entry> ranked = rank.rows.stream().map(Rank.Row::entry).toList();
        mods = Chart.topMods(ranked);
        colors = Chart.modColors(mods);
        modNames = Chart.modNames(ranked);
        far = builtFar ? rank.outliers(screen.notes()::tier, Chart.GROUP_SMALLEST, Chart.FAR) : Map.of();
        values = new String[rank.rows.size()];
        numbers = new String[rank.rows.size()];
        outliers = new String[rank.rows.size()];
        facts = new String[rank.rows.size()];
        hitTexts = new String[rank.rows.size()];
        hitTargets = new double[rank.rows.size()];
    }

    void render(Kit kit, int x, int y, int w, int h) {
        build();
        drawn = 0;
        toolbar(kit, x, y, w);
        int top = y + BAR;
        int body = h - BAR - 14;
        if (rank.rows.isEmpty()) kit.middle(Words.t("chart.empty"), x, top + body / 2 - 4, w, Theme.soft);
        else list(kit, x, top, w, body);
        footer(kit, x, y + h - 13, w);
    }

    private void toolbar(Kit kit, int x, int y, int w) {
        kit.fill(x, y, w, BAR - 1, Theme.section);
        kit.fill(x, y + BAR - 1, w, 1, Theme.line);
        int at = x + 6;
        at += kit.text(Words.t("rank.by"), at, y + 6, 80, Theme.soft) + 6;
        List<String> labels = Words.all("rank.", LABELS);
        kit.controls.segments(at, y + 2, labels, KEYS.indexOf(key()), index -> {
            prefs().rankBy = KEYS.get(index);
            forget();
        });
        chart.trayButton(kit, x + w - 6, y + 2, rank.tray);
        int line = y + Kit.CONTROL + 5;
        at = x + 6;
        at += kit.text(Words.t("rank.more"), at, line + 3, 80, Theme.soft) + 6;
        at += kit.controls.check(at, line, Words.t("rank.hits"), prefs().rankHits, on -> {
            prefs().rankHits = on;
            if (on && prefs().target <= 0) prefs().target = PLAYER;
        }) + 4;
        if (prefs().rankHits) {
            String label = prefs().target <= 0 ? Words.t("chart.target.off") : Words.t("chart.target.number", Csv.number(prefs().target));
            int size = Math.min(130, kit.width(label) + 20);
            int dropX = at;
            kit.controls.drop(dropX, line - 1, size, label, click -> chart.targetMenu(dropX, line - 1));
            at += size + 4;
        }
        at += 6;
        at += kit.controls.check(at, line, Words.t("rank.mods"), prefs().rankMods, on -> prefs().rankMods = on) + 10;
        at += kit.controls.check(at, line, Words.t("rank.tier"), prefs().rankTier, on -> {
            prefs().rankTier = on;
            forget();
        }) + 10;
        kit.controls.check(at, line, Words.t("rank.can"), prefs().rankCan, on -> prefs().rankCan = on);
    }

    private void list(Kit kit, int x, int y, int w, int h) {
        int size = rank.rows.size();
        int each = Math.max(3, (h - 2 * HEAD - GAP) / (2 * ROW));
        boolean ends = !all && size > 2 * each;
        int content = ends ? 2 * HEAD + GAP + 2 * each * ROW : (size > 2 * each ? GAP : 0) + size * ROW;
        int offset = kit.scroll(SCROLL, x, y, w, h, content);
        kit.clip(x, y, w - 4, h);
        int at = y - offset;
        Columns columns = new Columns(kit, x, w - 6);
        double most = rank.most();
        if (ends) {
            at = heading(kit, Words.t("rank.strongest"), x, at, w);
            for (int index = 0; index < each; index++, at += ROW) row(kit, index, columns, at, most);
            at = gap(kit, Words.t("rank.between", size - 2 * each), x, at, w, true);
            at = heading(kit, Words.t("rank.weakest"), x, at, w);
            for (int index = size - each; index < size; index++, at += ROW) row(kit, index, columns, at, most);
        } else {
            if (size > 2 * each) at = gap(kit, Words.t("rank.ends"), x, at, w, false);
            int first = Math.max(0, (y - at) / ROW);
            at += first * ROW;
            for (int index = first; index < size && at < y + h; index++, at += ROW) row(kit, index, columns, at, most);
        }
        kit.unclip();
    }

    private int heading(Kit kit, String text, int x, int y, int w) {
        kit.text(text, x + 8, y + 4, w - 16, Theme.muted);
        return y + HEAD;
    }

    private int gap(Kit kit, String text, int x, int y, int w, boolean open) {
        boolean hover = kit.hover(x, y, w - 4, GAP);
        for (int dash = 6; dash < w - 10; dash += 6) {
            kit.fill(x + dash, y + 1, 3, 1, Theme.line);
            kit.fill(x + dash, y + GAP - 2, 3, 1, Theme.line);
        }
        kit.middle(text, x, y + 4, w, hover ? Theme.accent : Theme.soft);
        kit.hit(x, y, w - 4, GAP, click -> {
            if (click.button() != 0) return;
            all = open;
            kit.scrollTo(SCROLL, 0);
        });
        return y + GAP;
    }

    private final class Columns {
        final int left;
        final int number;
        final int icon;
        final int name;
        final int nameWidth;
        final int bar;
        final int barWidth;
        final int value;
        final int notes;
        final int notesWidth;

        Columns(Kit kit, int x, int w) {
            left = x;
            number = x + 4 + kit.width(String.valueOf(rank.rows.size()));
            icon = number + 4;
            name = icon + 20;
            nameWidth = Math.max(70, Math.min(180, w * 28 / 100));
            notesWidth = prefs().rankHits || prefs().rankTier || prefs().rankCan ? Math.max(70, Math.min(200, w / 4)) : 0;
            value = x + w - notesWidth - (notesWidth > 0 ? 6 : 0);
            bar = name + nameWidth + 6;
            barWidth = Math.max(16, value - 52 - bar);
            notes = value + 6;
        }
    }

    private void row(Kit kit, int index, Columns at, int y, double most) {
        Rank.Row row = rank.rows.get(index);
        Entry entry = row.entry();
        drawn++;
        int x = at.left;
        int w = at.value + at.notesWidth + 6 - x;
        Entry current = screen.table.current();
        boolean mine = current != null && current.key().equals(entry.key());
        boolean chosen = screen.table.selected.contains(entry.key());
        boolean hover = kit.hover(x, y, w, ROW);
        if (mine) kit.fill(x, y, w, ROW, Theme.selected);
        else if (chosen) kit.fill(x, y, w, ROW, Theme.picked);
        else if (hover) kit.fill(x, y, w, ROW, Theme.hover);
        if (numbers[index] == null) numbers[index] = String.valueOf(index + 1);
        kit.right(numbers[index], at.number, y + 5, Theme.soft);
        Icon.drawStack(kit, screen.catalog.stack(entry), at.icon, y + 1, 16);
        int used = kit.text(entry.name, at.name, y + 5, at.nameWidth, Theme.text);
        if (prefs().rankMods && used + 12 < at.nameWidth) kit.text(entry.modLabel(), at.name + used + 6, y + 5, at.nameWidth - used - 6, Theme.soft);
        int color = prefs().rankMods ? colors.getOrDefault(entry.mod, Theme.soft) : Theme.accent;
        int size = row.value() > 0 ? Math.max(2, (int) Math.round(Rank.share(row.value(), most) * at.barWidth)) : 0;
        if (prefs().rankCan && row.hollow()) kit.outline(at.bar, y + 5, size, 8, color);
        else kit.fill(at.bar, y + 5, size, 8, color);
        if (values[index] == null) values[index] = Cells.number(rank.key, entry.stat(rank.key));
        kit.right(values[index], at.value, y + 5, Theme.text);
        if (at.notesWidth > 0) notes(kit, index, entry, row, at.notes, y + 5, at.notesWidth);
        kit.hit(x, y, w, ROW, click -> chart.pieceClicked(entry, click));
        if (hover) kit.tooltip(tip(row));
    }

    private void notes(Kit kit, int index, Entry entry, Rank.Row row, int x, int y, int w) {
        int end = x + w;
        int at = x;
        int hits = prefs().rankHits && prefs().target > 0 && entry.stat(Keys.DAMAGE).known() ? Plot.hits(prefs().target, entry.stat(Keys.DAMAGE).value()) : -1;
        if (hits > 0) {
            if (hitTexts[index] == null || hitTargets[index] != prefs().target) {
                hitTexts[index] = Words.t(hits == 1 ? "chart.hit" : "chart.hits", hits);
                hitTargets[index] = prefs().target;
            }
            at += kit.text(hitTexts[index], at, y, end - at, Theme.error) + 8;
        }
        Plot.Far distance = far.get(entry.key());
        if (distance != null && at < end) {
            if (outliers[index] == null) outliers[index] = outlier(distance);
            at += kit.text(outliers[index], at, y, end - at, Theme.warning) + 8;
        }
        if (prefs().rankCan && row.hollow() && at < end) {
            if (facts[index] == null) facts[index] = Words.t("chart.tip.hollow", Words.facts(entry));
            kit.text(facts[index], at, y, end - at, Theme.soft);
        }
    }

    private static String outlier(Plot.Far distance) {
        boolean above = distance.times() >= 1;
        double size = above ? distance.times() : 1 / distance.times();
        String times = Csv.number(size >= 10 ? Math.rint(size) : Math.round(size * 10) / 10.0);
        return Words.t(above ? "rank.above" : "rank.below", times, Words.pretty(distance.group()));
    }

    private String tip(Rank.Row row) {
        Entry entry = row.entry();
        List<String> lines = new ArrayList<>();
        lines.add(entry.name);
        lines.add(entry.modLabel());
        for (String key : KEYS) if (entry.has(key)) lines.add(Words.column(key) + ": " + Cells.number(key, entry.stat(key)));
        String tier = screen.notes().tier(entry);
        if (!tier.isEmpty()) lines.add(Words.t("column.tier") + ": " + Words.pretty(tier));
        if (prefs().target > 0 && entry.stat(Keys.DAMAGE).known()) lines.add(Words.t("chart.tip.hits", Plot.hits(prefs().target, entry.stat(Keys.DAMAGE).value()), Csv.number(prefs().target)));
        if (row.hollow()) lines.add(Words.t("chart.tip.hollow", Words.facts(entry)));
        Plot.Far distance = far.get(entry.key());
        if (distance != null) lines.add(outlier(distance));
        return String.join("\n", lines);
    }

    private void footer(Kit kit, int x, int y, int w) {
        kit.fill(x, y - 1, w, 1, Theme.line);
        int at = x + 6;
        int right = x + w - 6;
        if (!prefs().rankMods) {
            kit.text(Words.t("rank.count", rank.rows.size(), Words.t("rank." + LABELS.get(KEYS.indexOf(key())))), at, y + 2, right - at, Theme.soft);
            return;
        }
        int start = at;
        for (String mod : mods) {
            if (at + 30 >= right) break;
            kit.fill(at, y + 4, 5, 5, colors.get(mod));
            at += 7;
            at += kit.text(modNames.getOrDefault(mod, mod), at, y + 2, Math.min(70, right - at), Theme.soft) + 8;
        }
        if (at > start && kit.hover(start, y, at - start, 12)) kit.tooltip(Words.t("chart.legend.mods"));
    }

    int count() { return rank == null ? 0 : rank.rows.size(); }
    int trayCount() { return rank == null ? 0 : rank.tray.size(); }
    int farCount() { return far.size(); }
    boolean showingAll() { return all; }
    void showAll(boolean on) { all = on; }
}
