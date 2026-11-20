package com.craisinlord.gearbalancer.client.ui;

import com.craisinlord.gearbalancer.core.ArmorSets;
import com.craisinlord.gearbalancer.core.Confidence;
import com.craisinlord.gearbalancer.core.Csv;
import com.craisinlord.gearbalancer.core.Entry;
import com.craisinlord.gearbalancer.core.Keys;
import com.craisinlord.gearbalancer.core.Stat;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

final class ArmorChart {
    private static final int[] PIECE_COLORS = {0xFF6FB7FF, 0xFF7BE08A, 0xFFFFD54F, 0xFFFF8A65, 0xFFE57CFF};
    private static final int ROW = 13;

    private final BalanceScreen screen;
    private final Chart chart;
    private List<ArmorSets.Group> sets = List.of();
    private final Map<Entry, String> pieces = new IdentityHashMap<>();
    private final Map<Entry, String> setKeys = new IdentityHashMap<>();
    private int keysRevision = -1;
    private double most = 1;
    private double tough = 1;
    private String[] values = new String[0];

    ArmorChart(BalanceScreen screen, Chart chart) {
        this.screen = screen;
        this.chart = chart;
    }

    int count() { return sets.size(); }

    void build(List<Entry> rows) {
        List<Entry> armor = rows.stream().filter(entry -> entry.liveKinds.contains("armor")).toList();
        if (keysRevision != screen.catalog.revision() || pieces.size() > 4 * armor.size() + 64) {
            pieces.clear();
            setKeys.clear();
            keysRevision = screen.catalog.revision();
        }
        List<ArmorSets.Group> all = ArmorSets.of(armor, entry -> pieces.computeIfAbsent(entry, ArmorSets::piece), entry -> setKeys.computeIfAbsent(entry, ArmorSets::setKey));
        sets = screen.prefs.singlePieces ? all : all.stream().filter(set -> set.pieces().size() > 1).toList();
        most = 1;
        tough = 1;
        values = new String[sets.size()];
        for (int index = 0; index < sets.size(); index++) {
            ArmorSets.Group set = sets.get(index);
            most = Math.max(most, set.armor());
            tough = Math.max(tough, set.toughness());
            values[index] = Csv.number(Chart.round(set.armor())) + (set.toughness() > 0 ? " / " + Csv.number(Chart.round(set.toughness())) : "") + (set.missing() ? " ?" : "");
        }
    }

    void render(Kit kit, int x, int y, int w, int h) {
        int legendY = y + h - 13;
        int area = h - 14;
        if (sets.isEmpty()) {
            kit.middle(Words.t("chart.empty"), x, y + area / 2 - 4, w, Theme.soft);
            legend(kit, x, legendY, w);
            return;
        }
        int nameWidth = Math.max(80, Math.min(170, w / 3));
        int valueWidth = 70;
        int barX = x + 6 + nameWidth + 6;
        int barW = Math.max(20, x + w - 10 - valueWidth - barX);
        int offset = kit.scroll("chart:armor", x, y + 2, w, area - 2, sets.size() * ROW);
        kit.clip(x, y + 2, w - 4, area - 2);
        Entry current = screen.table.current();
        Set<String> selected = screen.table.selected;
        for (int index = Math.max(0, offset / ROW); index < sets.size() && index * ROW - offset < area; index++) {
            ArmorSets.Group set = sets.get(index);
            int row = y + 2 + index * ROW - offset;
            boolean mine = current != null && set.pieces().values().stream().anyMatch(entry -> entry.key().equals(current.key()));
            if (mine) kit.fill(x, row, w - 4, ROW, Theme.selected);
            else if (kit.hover(x, row, w - 4, ROW)) kit.fill(x, row, w - 4, ROW, Theme.hover);
            kit.text(set.name(), x + 6, row + 3, nameWidth, Theme.text);
            int at = barX;
            for (Map.Entry<String, Entry> piece : set.pieces().entrySet()) {
                Entry entry = piece.getValue();
                Stat stat = entry.stat(Keys.ARMOR);
                int size = stat.known() ? (int) Math.round(stat.value() / most * barW) : 0;
                if (size <= 0) continue;
                int color = PIECE_COLORS[ArmorSets.PIECES.indexOf(piece.getKey())];
                boolean hollow = stat.confidence() != Confidence.EXACT || entry.overall != Confidence.EXACT;
                if (hollow) kit.outline(at, row + 2, size, 7, color);
                else kit.fill(at, row + 2, size, 7, color);
                if (selected.contains(entry.key())) kit.outline(at, row + 1, size, 9, Theme.accent);
                if (kit.hover(at, row, size, ROW)) kit.tooltip(entry.name + "\n" + Words.column(Keys.ARMOR) + ": " + Cells.number(Keys.ARMOR, stat) + "   " + Words.column(Keys.TOUGHNESS) + ": "
                        + Cells.number(Keys.TOUGHNESS, entry.stat(Keys.TOUGHNESS)) + (hollow ? "\n" + Words.t("chart.tip.hollow", Words.facts(entry)) : ""));
                kit.hit(at, row, size, ROW, click -> chart.pieceClicked(entry, click));
                at += size;
            }
            int toughSize = (int) Math.round(set.toughness() / tough * barW);
            if (toughSize > 0) kit.fill(barX, row + 10, toughSize, 2, Theme.muted);
            kit.text(values[index], x + w - 6 - valueWidth, row + 3, valueWidth, Theme.text);
            Entry first = set.pieces().values().iterator().next();
            kit.hit(x, row, nameWidth + 12, ROW, click -> chart.pieceClicked(first, click));
            if (kit.hover(x, row, nameWidth + 12, ROW)) kit.tooltip(set.name() + "\n" + set.mod() + "\n" + Words.t("chart.pieces", set.pieces().size()));
        }
        kit.unclip();
        legend(kit, x, legendY, w);
    }

    private void legend(Kit kit, int x, int y, int w) {
        kit.fill(x, y - 1, w, 1, Theme.line);
        int at = x + 6;
        int right = x + w - 6;
        for (int index = 0; index < 4; index++) {
            if (at + 30 >= right) return;
            kit.fill(at, y + 4, 5, 5, PIECE_COLORS[index]);
            at += 7;
            at += kit.text(Words.t("chart.piece." + ArmorSets.PIECES.get(index)), at, y + 2, right - at, Theme.soft) + 8;
        }
        if (at + 30 < right) {
            kit.outline(at, y + 4, 9, 5, Theme.muted);
            at += 11;
            at += kit.text(Words.t("chart.legend.hollow"), at, y + 2, right - at, Theme.soft) + 8;
        }
        if (at + 30 < right) {
            kit.fill(at, y + 6, 9, 2, Theme.muted);
            at += 11;
            kit.text(Words.t("chart.legend.tough"), at, y + 2, right - at, Theme.soft);
        }
    }
}
