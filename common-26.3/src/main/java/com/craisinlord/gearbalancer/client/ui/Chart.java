package com.craisinlord.gearbalancer.client.ui;

import com.craisinlord.gearbalancer.client.Prefs;
import com.craisinlord.gearbalancer.core.Csv;
import com.craisinlord.gearbalancer.core.Entry;
import com.craisinlord.gearbalancer.core.Keys;
import com.craisinlord.gearbalancer.core.Notes;
import com.craisinlord.gearbalancer.core.Plot;
import com.craisinlord.gearbalancer.core.Scale;
import com.craisinlord.gearbalancer.core.Stat;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

final class Chart {
    static final Set<String> TABS = Set.of("weapons", "armor", "tools");
    private static final int[] COLORS = {0xFF6FB7FF, 0xFFFF8A65, 0xFF7BE08A, 0xFFE57CFF, 0xFFFFD54F, 0xFF4DD0E1, 0xFFFF6E9C, 0xFFBCAAA4, 0xFFC5E1A5, 0xFF9FA8DA};
    private static final String[][] BIG = {
            {"#######", "#######", "#######", "#######", "#######", "#######", "#######"},
            {"...#...", "..###..", ".#####.", "#######", ".#####.", "..###..", "...#..."},
            {"..###..", ".#####.", "#######", "#######", "#######", ".#####.", "..###.."},
            {"...#...", "..###..", "..###..", ".#####.", ".#####.", "#######", "#######"},
            {"#######", "#######", ".#####.", ".#####.", "..###..", "..###..", "...#..."},
            {"..###..", "..###..", "#######", "#######", "#######", "..###..", "..###.."},
            {"#######", ".#####.", "..###..", "...#...", "..###..", ".#####.", "#######"},
            {"#.....#", "##...##", "###.###", "#######", "###.###", "##...##", "#.....#"}};
    private static final String MINING_BEST = "mining_best";
    private static final List<String> MINING = List.of(Keys.MINE_STONE, Keys.MINE_LOG, Keys.MINE_DIRT);
    private static final int[][][] BIG_FILLED = new int[BIG.length][][];
    private static final int[][][] BIG_HOLLOW = new int[BIG.length][][];
    static final double FAR = 3;
    static final int GROUP_SMALLEST = 4;

    static {
        for (int shape = 0; shape < BIG.length; shape++) {
            BIG_FILLED[shape] = runs(BIG[shape], false);
            BIG_HOLLOW[shape] = runs(BIG[shape], true);
        }
    }

    private final BalanceScreen screen;
    private final Ranking ranking;
    private final ArmorChart armor;
    private Map<String, Integer> colors = Map.of();
    private List<String> topMods = List.of();
    private final Map<String, Integer> tierShapes = new LinkedHashMap<>();
    private List<Entry> builtRows;
    private String builtTab = "";
    private boolean builtLog;
    private boolean builtFar;
    private boolean builtSingles;
    private int builtRevision;
    private String fitTab = "";
    private boolean fitLog;
    private Plot plot;
    private int[] pointColors = new int[0];
    private int[] pointShapes = new int[0];
    private boolean anyHollow;
    private Scale xs;
    private Scale ys;
    private Scale fitX;
    private Scale fitY;
    private Map<String, Plot.Far> far = Map.of();
    private Map<String, Double> middles = Map.of();
    private Plot placedPlot;
    private Map<String, Plot.Far> placedFarMap;
    private Scale placedSx;
    private Scale placedSy;
    private int placedLeft;
    private int placedTop;
    private int placedW;
    private int placedH;
    private int[] placedX = new int[0];
    private int[] placedY = new int[0];
    private boolean[] placedShown = new boolean[0];
    private boolean[] placedFar = new boolean[0];
    private boolean boxing;
    private int boxX0;
    private int boxY0;
    private int boxX1;
    private int boxY1;
    private int left;
    private int top;
    private int pw;
    private int ph;
    int drawnPoints;

    Chart(BalanceScreen screen) {
        this.screen = screen;
        ranking = new Ranking(screen, this);
        armor = new ArmorChart(screen, this);
    }

    static boolean supports(String tab) { return TABS.contains(tab); }

    private static int[][] runs(String[] mask, boolean hollow) {
        List<int[]> out = new ArrayList<>();
        for (int row = 0; row < mask.length; row++) {
            int start = -1;
            for (int column = 0; column <= mask[row].length(); column++) {
                boolean on = column < mask[row].length() && mask[row].charAt(column) == '#' && (!hollow || edge(mask, row, column));
                if (on && start < 0) start = column;
                if (!on && start >= 0) {
                    out.add(new int[] {row, start, column - start});
                    start = -1;
                }
            }
        }
        return out.toArray(new int[0][]);
    }

    private static boolean edge(String[] mask, int row, int column) {
        int[][] around = {{-1, 0}, {1, 0}, {0, -1}, {0, 1}};
        for (int[] step : around) {
            int r = row + step[0];
            int c = column + step[1];
            if (r < 0 || r >= mask.length || c < 0 || c >= mask[r].length() || mask[r].charAt(c) != '#') return true;
        }
        return false;
    }

    private Prefs prefs() { return screen.prefs; }
    private String tab() { return prefs().tab; }
    private boolean weapons() { return tab().equals("weapons"); }
    private static Stat mining(Entry entry) { return Plot.best(entry, MINING); }

    void reset() {
        xs = null;
        ys = null;
        builtRows = null;
        ranking.forget();
    }

    void forget() {
        builtRows = null;
        ranking.forget();
    }

    static List<String> topMods(List<Entry> entries) {
        Map<String, Integer> counts = new HashMap<>();
        for (Entry entry : entries) counts.merge(entry.mod, 1, Integer::sum);
        return counts.entrySet().stream().sorted(Map.Entry.<String, Integer>comparingByValue().reversed().thenComparing(Map.Entry.comparingByKey()))
                .limit(COLORS.length).map(Map.Entry::getKey).toList();
    }

    static Map<String, Integer> modColors(List<String> mods) {
        Map<String, Integer> out = new HashMap<>();
        for (int index = 0; index < mods.size(); index++) out.put(mods.get(index), COLORS[index]);
        return out;
    }

    static Map<String, String> modNames(List<Entry> entries) {
        Map<String, String> out = new HashMap<>();
        for (Entry entry : entries) out.putIfAbsent(entry.mod, entry.modLabel());
        return out;
    }

    private void build() {
        List<Entry> rows = screen.rows();
        if (rows == builtRows && tab().equals(builtTab) && prefs().logScale == builtLog && prefs().farRings == builtFar && prefs().singlePieces == builtSingles
                && screen.catalog.revision() == builtRevision) return;
        builtRows = rows;
        builtTab = tab();
        builtLog = prefs().logScale;
        builtFar = prefs().farRings;
        builtSingles = prefs().singlePieces;
        builtRevision = screen.catalog.revision();
        if (!tab().equals(fitTab) || prefs().logScale != fitLog) {
            fitTab = tab();
            fitLog = prefs().logScale;
            xs = null;
            ys = null;
        }
        if (tab().equals("armor")) {
            armor.build(rows);
            plot = null;
            return;
        }
        boolean log = prefs().logScale;
        plot = Plot.of(rows, MINING_BEST, Keys.DURABILITY, Chart::mining, entry -> entry.stat(Keys.DURABILITY), entry -> MINING.stream().anyMatch(entry::has) || entry.has(Keys.DURABILITY), log, log);
        fitX = Scale.fit(plot.xs(), log);
        fitY = Scale.fit(plot.ys(), log);
        List<Entry> plotted = plot.points.stream().map(Plot.Point::entry).toList();
        topMods = topMods(plotted);
        colors = modColors(topMods);
        Notes notes = screen.notes();
        middles = prefs().farRings ? Plot.middles(plot.points, notes::tier, GROUP_SMALLEST) : Map.of();
        far = prefs().farRings ? Plot.far(plot.points, notes::tier, middles, FAR) : Map.of();
        tierShapes.clear();
        Map<String, List<Double>> speeds = new HashMap<>();
        for (Plot.Point point : plot.points) speeds.computeIfAbsent(notes.tier(point.entry()), k -> new ArrayList<>()).add(point.x());
        Map<String, Double> medians = new HashMap<>();
        speeds.forEach((tier, list) -> {
            list.sort(null);
            medians.put(tier, list.get(list.size() / 2));
        });
        medians.entrySet().stream().sorted(Map.Entry.<String,
                Double>comparingByValue().thenComparing(Map.Entry::getKey)).forEach(entry -> tierShapes.put(entry.getKey(), tierShapes.size() % BIG.length));
        pointColors = new int[plot.points.size()];
        pointShapes = new int[plot.points.size()];
        anyHollow = plot.points.stream().anyMatch(Plot.Point::hollow);
        for (int index = 0; index < pointColors.length; index++) {
            Entry entry = plot.points.get(index).entry();
            pointColors[index] = colors.getOrDefault(entry.mod, Theme.soft);
            pointShapes[index] = tierShapes.getOrDefault(notes.tier(entry), 0);
        }
    }

    void render(Kit kit, int x, int y, int w, int h) {
        kit.fill(x, y, w, h, Theme.desk);
        if (weapons()) {
            ranking.render(kit, x, y, w, h);
            return;
        }
        build();
        drawnPoints = 0;
        toolbar(kit, x, y, w);
        if (tab().equals("armor")) armor.render(kit, x, y + 22, w, h - 22);
        else scatter(kit, x, y + 22, w, h - 22);
    }

    private void toolbar(Kit kit, int x, int y, int w) {
        kit.fill(x, y, w, 21, Theme.section);
        kit.fill(x, y + 21, w, 1, Theme.line);
        int at = x + 6;
        if (tab().equals("armor")) {
            at += kit.controls.check(at, y + 4, Words.t("chart.singles"), prefs().singlePieces, on -> {
                prefs().singlePieces = on;
                forget();
            }) + 10;
            kit.text(Words.t("chart.sets", armor.count()), at, y + 7, x + w - at - 6, Theme.soft);
            return;
        }
        at += kit.controls.check(at, y + 4, Words.t("chart.log"), prefs().logScale, on -> {
            prefs().logScale = on;
            forget();
        }) + 8;
        at += kit.controls.check(at, y + 4, Words.t("chart.far"), prefs().farRings, on -> {
            prefs().farRings = on;
            forget();
        }) + 8;
        int right = x + w - 6;
        if (xs != null) right = kit.controls.rightButton(right, y + 2, Words.t("chart.reset"), Controls.GHOST, true, "", this::reset) - 4;
        if (plot != null) trayButton(kit, right, y + 2, plot.tray);
    }

    void trayButton(Kit kit, int right, int y, List<Plot.Tray> tray) {
        if (tray.isEmpty()) return;
        String label = Words.t("chart.tray", tray.size());
        int x = right - kit.controls.buttonWidth(label);
        kit.controls.rightButton(right, y, label, Controls.NORMAL, true, Words.t("chart.tray.tip"), () -> trayMenu(x, y, tray));
    }

    private void scatter(Kit kit, int x, int y, int w, int h) {
        left = x + 38;
        top = y + 8;
        pw = Math.max(20, x + w - 12 - left);
        ph = Math.max(20, y + h - 38 - top);
        Scale sx = xs != null ? xs : fitX;
        Scale sy = ys != null ? ys : fitY;
        if (plot.points.isEmpty()) {
            kit.middle(Words.t("chart.empty"), x, y + h / 2 - 4, w, Theme.soft);
            legend(kit, x, y + h - 13, w);
            return;
        }
        axes(kit, sx, sy);
        kit.clip(left, top, pw, ph);
        Entry current = screen.table.current();
        if (current != null) {
            String name = screen.notes().tier(current);
            Double middle = name == null || name.isEmpty() ? null : middles.get(name);
            if (middle != null && sy.shows(middle)) {
                int py = py(sy, middle);
                for (int dash = 0; dash < pw; dash += 6) kit.fill(left + dash, py, Math.min(3, pw - dash), 1, Theme.strongLine);
                kit.text(Words.t("chart.middle", Words.pretty(name), Csv.number(round(middle))), left + 3, py + 2, pw - 6, Theme.soft);
            }
        }
        Plot.Point hovered = null;
        int best = 26;
        Set<String> selected = screen.table.selected;
        boolean inside = kit.hover(left, top, pw, ph);
        String currentKey = current == null ? null : current.key();
        place(sx, sy);
        boolean anySelected = !selected.isEmpty();
        for (int index = 0; index < plot.points.size(); index++) {
            if (!placedShown[index]) continue;
            Plot.Point point = plot.points.get(index);
            int px = placedX[index];
            int py = placedY[index];
            big(kit, px, py, pointShapes[index], point.hollow(), pointColors[index]);
            drawnPoints++;
            if (placedFar[index]) kit.outline(px - 4, py - 4, 9, 9, Theme.warning);
            if (anySelected || currentKey != null) {
                String key = point.entry().key();
                if (anySelected && selected.contains(key)) kit.outline(px - 3, py - 3, 7, 7, Theme.accent);
                if (key.equals(currentKey)) kit.outline(px - 5, py - 5, 11, 11, Theme.strong);
            }
            int dx = px - kit.mx;
            int dy = py - kit.my;
            if (inside && dx * dx + dy * dy <= best) {
                best = dx * dx + dy * dy;
                hovered = point;
            }
        }
        if (boxing) {
            int bx = Math.min(boxX0, boxX1);
            int by = Math.min(boxY0, boxY1);
            kit.fill(bx, by, Math.abs(boxX1 - boxX0), Math.abs(boxY1 - boxY0), Theme.alpha(Theme.accent, 0x30));
            kit.outline(bx, by, Math.abs(boxX1 - boxX0) + 1, Math.abs(boxY1 - boxY0) + 1, Theme.accent);
        }
        kit.unclip();
        Plot.Point target = hovered;
        kit.hit(left, top, pw, ph, click -> clicked(click, target, sx, sy));
        kit.wheel(left, top, pw, ph, amount -> zoom(sx, sy, amount));
        if (hovered != null) kit.tooltip(tip(hovered));
        legend(kit, x, y + h - 13, w);
    }

    private void place(Scale sx, Scale sy) {
        if (plot == placedPlot && far == placedFarMap && sx.equals(placedSx) && sy.equals(placedSy) && left == placedLeft && top == placedTop && pw == placedW && ph == placedH) return;
        int size = plot.points.size();
        placedX = new int[size];
        placedY = new int[size];
        placedShown = new boolean[size];
        placedFar = new boolean[size];
        for (int index = 0; index < size; index++) {
            Plot.Point point = plot.points.get(index);
            if (!sx.shows(point.x()) || !sy.shows(point.y())) continue;
            placedShown[index] = true;
            placedX[index] = px(sx, point.x());
            placedY[index] = py(sy, point.y());
            placedFar[index] = far.containsKey(point.entry().key());
        }
        placedPlot = plot;
        placedFarMap = far;
        placedSx = sx;
        placedSy = sy;
        placedLeft = left;
        placedTop = top;
        placedW = pw;
        placedH = ph;
    }

    private void axes(Kit kit, Scale sx, Scale sy) {
        kit.outline(left - 1, top - 1, pw + 2, ph + 2, Theme.line);
        for (double tick : sy.ticks(Math.max(2, ph / 24))) {
            int py = py(sy, tick);
            kit.fill(left, py, pw, 1, 0x18FFFFFF);
            kit.right(Csv.number(round(tick)), left - 4, py - 4, Theme.soft);
        }
        for (double tick : sx.ticks(Math.max(2, pw / 50))) {
            int px = px(sx, tick);
            kit.fill(px, top, 1, ph, 0x18FFFFFF);
            String label = Csv.number(round(tick));
            kit.text(label, px - kit.width(label) / 2, top + ph + 3, 60, Theme.soft);
        }
        String xLabel = Words.t("chart.mining") + (prefs().logScale ? " " + Words.t("chart.log.short") : "");
        kit.right(xLabel, left + pw, top + ph + 13, Theme.muted);
        String yLabel = Words.column(Keys.DURABILITY) + (prefs().logScale ? " " + Words.t("chart.log.short") : "");
        kit.text(yLabel, left + 3, top + 2, pw - 6, Theme.muted);
    }

    private static void big(Kit kit, int cx, int cy, int shape, boolean hollow, int color) {
        for (int[] run : (hollow ? BIG_HOLLOW : BIG_FILLED)[shape]) kit.fill(cx - 3 + run[1], cy - 3 + run[0], run[2], 1, color);
    }

    private int px(Scale scale, double value) { return left + (int) Math.round(scale.at(value) * (pw - 1)); }
    private int py(Scale scale, double value) { return top + ph - 1 - (int) Math.round(scale.at(value) * (ph - 1)); }

    static double round(double value) {
        double size = Math.abs(value);
        if (size >= 100) return Math.rint(value);
        if (size >= 10) return Math.round(value * 10.0) / 10.0;
        return Math.round(value * 100.0) / 100.0;
    }

    private String tip(Plot.Point point) {
        Entry entry = point.entry();
        List<String> lines = new ArrayList<>();
        lines.add(entry.name);
        lines.add(entry.modLabel());
        lines.add(Words.column(Keys.DURABILITY) + ": " + Cells.number(Keys.DURABILITY,
                entry.stat(Keys.DURABILITY)) + "   " + Words.t("chart.mining") + ": " + Cells.number(MINING_BEST, mining(entry)));
        String tier = screen.notes().tier(entry);
        if (!tier.isEmpty()) lines.add(Words.t("column.tier") + ": " + Words.pretty(tier));
        if (point.hollow()) lines.add(Words.t("chart.tip.hollow", Words.facts(entry)));
        Plot.Far distance = far.get(entry.key());
        if (distance != null) lines.add(Words.t(distance.times() >= 1 ? "chart.tip.above" : "chart.tip.below", Csv.number(round(distance.times() >= 1 ? distance.times() : 1 / distance.times())),
                Words.pretty(distance.group()), Csv.number(round(distance.middle()))));
        return String.join("\n", lines);
    }

    private void clicked(Kit.Click click, Plot.Point point, Scale sx, Scale sy) {
        if (click.button() == 2) {
            pan(click, sx, sy);
            return;
        }
        if (point != null) {
            screen.table.show(point.entry());
            if (click.button() == 1) {
                pointMenu(point.entry(), click.x(), click.y());
                return;
            }
            if (click.shift() || click.control()) screen.table.toggle(point.entry());
            else if (click.twice()) prefs().details = true;
            return;
        }
        if (click.button() != 0) return;
        if (click.twice()) {
            reset();
            return;
        }
        boolean adding = click.shift() || click.control();
        boxing = true;
        boxX0 = boxX1 = click.x();
        boxY0 = boxY1 = click.y();
        screen.kit.capture(new Kit.Capture() {
            @Override
            public void move(int mx, int my) {
                boxX1 = Math.max(left, Math.min(left + pw - 1, mx));
                boxY1 = Math.max(top, Math.min(top + ph - 1, my));
            }

            @Override
            public void release(int mx, int my) {
                boxing = false;
                if (Math.abs(boxX1 - boxX0) < 3 && Math.abs(boxY1 - boxY0) < 3) {
                    if (!adding) screen.table.selected.clear();
                    return;
                }
                select(Math.min(boxX0, boxX1), Math.min(boxY0, boxY1), Math.max(boxX0, boxX1), Math.max(boxY0, boxY1), adding, sx, sy);
            }
        });
    }

    private void select(int x0, int y0, int x1, int y1, boolean adding, Scale sx, Scale sy) {
        Set<String> selected = screen.table.selected;
        if (!adding) selected.clear();
        int count = 0;
        for (Plot.Point point : plot.points) {
            if (!sx.shows(point.x()) || !sy.shows(point.y())) continue;
            int px = px(sx, point.x());
            int py = py(sy, point.y());
            if (px >= x0 && px <= x1 && py >= y0 && py <= y1) {
                selected.add(point.entry().key());
                count++;
            }
        }
        screen.say(Words.t("chart.boxed", count));
    }

    private void pan(Kit.Click click, Scale sx, Scale sy) {
        Scale startX = sx;
        Scale startY = sy;
        int fromX = click.x();
        int fromY = click.y();
        screen.kit.capture(new Kit.Capture() {
            @Override
            public void move(int mx, int my) {
                xs = startX.pan(-(mx - fromX) / (double) Math.max(1, pw));
                ys = startY.pan((my - fromY) / (double) Math.max(1, ph));
            }
        });
    }

    private void zoom(Scale sx, Scale sy, double amount) {
        double factor = amount > 0 ? 0.8 : 1.25;
        double atX = (screen.kit.mx - left) / (double) Math.max(1, pw - 1);
        double atY = 1 - (screen.kit.my - top) / (double) Math.max(1, ph - 1);
        xs = sx.zoom(Math.max(0, Math.min(1, atX)), factor);
        ys = sy.zoom(Math.max(0, Math.min(1, atY)), factor);
    }

    private void legend(Kit kit, int x, int y, int w) {
        kit.fill(x, y - 1, w, 1, Theme.line);
        int at = x + 6;
        int right = x + w - 6;
        if (anyHollow) {
            big(kit, at + 3, y + 6, 0, false, Theme.muted);
            at += 9;
            at += kit.text(Words.t("chart.legend.filled"), at, y + 2, right - at, Theme.soft) + 10;
        }
        if (anyHollow && at < right) {
            big(kit, at + 3, y + 6, 0, true, Theme.muted);
            at += 9;
            at += kit.text(Words.t("chart.legend.hollow"), at, y + 2, right - at, Theme.soft) + 10;
        }
        if (at < right && !far.isEmpty()) {
            kit.outline(at, y + 2, 9, 9, Theme.warning);
            at += 11;
            at += kit.text(Words.t("chart.legend.far", far.size()), at, y + 2, right - at, Theme.soft) + 10;
        }
        for (Map.Entry<String, Integer> tier : tierShapes.entrySet()) {
            if (at + 30 >= right) break;
            big(kit, at + 3, y + 6, tier.getValue(), false, Theme.muted);
            at += 9;
            at += kit.text(tier.getKey().isEmpty() ? Words.t("chart.no_tier") : Words.pretty(tier.getKey()), at, y + 2, Math.min(70, right - at), Theme.soft) + 8;
        }
    }

    void pieceClicked(Entry entry, Kit.Click click) {
        screen.table.show(entry);
        if (click.button() == 1) pointMenu(entry, click.x(), click.y());
        else if (click.shift() || click.control()) screen.table.toggle(entry);
    }

    private void pointMenu(Entry entry, int x, int y) {
        Menu menu = new Menu(screen, x, y, 2);
        menu.check(Words.t("row.select"), screen.table.selected.contains(entry.key()), () -> screen.table.toggle(entry));
        menu.item(Words.t("chart.show_table"), () -> {
            prefs().charts.remove(tab());
            screen.table.show(entry);
        });
        screen.popup(menu);
    }

    void trayMenu(int x, int y, List<Plot.Tray> tray) {
        Menu menu = new Menu(screen, x, y, Kit.CONTROL);
        menu.heading(Words.t("chart.tray.title", tray.size()));
        String last = "";
        List<Plot.Tray> sorted = new ArrayList<>(tray);
        sorted.sort(Comparator.comparing(Plot.Tray::reason).thenComparing(each -> each.entry().name, String.CASE_INSENSITIVE_ORDER));
        for (Plot.Tray each : sorted) {
            if (!each.reason().equals(last)) {
                last = each.reason();
                menu.separator();
                menu.heading(Words.t("chart.tray." + each.reason()));
            }
            Entry entry = each.entry();
            menu.item(entry.name + "  " + entry.modLabel(), () -> screen.table.show(entry));
        }
        screen.popup(menu);
    }

    void targetMenu(int x, int y) {
        Menu menu = new Menu(screen, x, y, Kit.CONTROL);
        menu.check(Words.t("chart.target.none"), prefs().target <= 0, () -> prefs().target = 0);
        menu.item(Words.t("chart.target.type"), () -> screen.popup(new Dialogs.Prompt(screen, Words.t("chart.target.type"),
                Words.t("chart.target.type.note"), prefs().target > 0 ? Csv.number(prefs().target) : "", text -> {
            try {
                double value = Double.parseDouble(text.trim());
                if (value > 0 && value < 1.0e7) prefs().target = value;
            } catch (NumberFormatException ignored) {
                screen.say(Words.t("chart.target.bad"));
            }
        })));
        screen.popup(menu);
    }

    int trayCount() { return weapons() ? ranking.trayCount() : plot == null ? 0 : plot.tray.size(); }
    int pointCount() { return weapons() ? ranking.count() : plot == null ? 0 : plot.points.size(); }
    int drawn() { return weapons() ? ranking.drawn : drawnPoints; }
    int setCount() { return armor.count(); }
    int farCount() { return weapons() ? ranking.farCount() : far.size(); }
    boolean rankingAll() { return ranking.showingAll(); }
    void rankingAll(boolean on) { ranking.showAll(on); }
}
