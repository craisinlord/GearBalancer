package com.craisinlord.gearbalancer.client.ui;

import com.craisinlord.gearbalancer.Common;
import com.craisinlord.gearbalancer.client.Catalog;
import com.craisinlord.gearbalancer.client.Drafts;
import com.craisinlord.gearbalancer.client.Prefs;
import com.craisinlord.gearbalancer.client.check.CheckRunner;
import com.craisinlord.gearbalancer.core.Bows;
import com.craisinlord.gearbalancer.core.Csv;
import com.craisinlord.gearbalancer.core.Entry;
import com.craisinlord.gearbalancer.core.Notes;
import com.craisinlord.gearbalancer.core.Query;
import com.craisinlord.gearbalancer.core.Sheet;
import com.craisinlord.gearbalancer.core.Snapshot;
import com.craisinlord.gearbalancer.core.StatMath;
import com.mojang.blaze3d.platform.InputConstants;
import java.io.IOException;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

public final class BalanceScreen extends Screen {
    public static final int MOST_COMPARED = 6;
    static final String SEARCH = "search";
    static final int FILTERS = 28;
    static final int STRIP = 46;

    private final Screen parent;
    final Kit kit = new Kit();
    final Prefs prefs = Prefs.get();
    final Catalog catalog = Catalog.get();
    final Drafts drafts = Drafts.get();
    final Table table = new Table(this);
    final Details details = new Details(this);
    final Chart chart = new Chart(this);
    final Edits edits = new Edits(this);
    final Filters filters = new Filters(this);
    private final List<Popup> popups = new ArrayList<>();
    private String search = "";
    private List<String> searchProblems = List.of();
    private List<Entry> rows = List.of();
    private int seenRevision = -1;
    private int seenDraft = -1;
    private List<Entry> sortedSource;
    private List<Entry> sorted = List.of();
    private String sortedColumn;
    private boolean sortedDescending;
    private int sortedRevision = -1;
    private Notes sortedNotes;
    private boolean dirty = true;
    String status = "";
    private long statusUntil;
    int failures;
    float pose = 1.0F;
    int vw;
    int vh;
    private int totalRevision = -1;
    private boolean totalMobs;
    private long total;
    long totalFrames;
    long frames;
    long worstFrame;

    public BalanceScreen(Screen parent) {
        super(Component.translatable("gear_balancer.title"));
        this.parent = parent;
    }

    Notes notes() { return catalog.notes(); }

    @Override
    protected void init() {
        super.init();
        double pixelsW = minecraft.getWindow().getWidth();
        double pixelsH = minecraft.getWindow().getHeight();
        int natural = (int) Math.max(1, Math.floor(Math.min(pixelsW / 640.0, pixelsH / 360.0) + 0.001));
        int scale = Math.max(1, natural + prefs.zoom);
        while (scale > 1 && (pixelsW / scale < 300 || pixelsH / scale < 190)) scale--;
        pose = scale / (float) minecraft.getWindow().getGuiScale();
        vw = (int) Math.ceil(pixelsW / scale);
        vh = (int) Math.ceil(pixelsH / scale);
        catalog.ensure();
        drafts.open();
    }

    void say(String text) {
        status = text;
        statusUntil = System.currentTimeMillis() + 6000;
    }

    void changed() { dirty = true; }
    private int arrowRevision = -1;
    private String arrowChoice = "";

    void popup(Popup popup) {
        popups.add(popup);
        String field = popup.field();
        if (!field.isEmpty()) kit.focus.select(field);
        else kit.focus.blur();
    }

    void closePopup(Popup popup) {
        int index = popups.indexOf(popup);
        if (index < 0) return;
        while (popups.size() > index) popups.remove(popups.size() - 1).closed();
        kit.focus.blur();
    }

    Popup topPopup() { return popups.isEmpty() ? null : popups.get(popups.size() - 1); }

    void confirm(String message, String yes, Runnable action) { popup(new Dialogs.Confirm(this, message, yes, true, action)); }

    List<Entry> rows() {
        syncArrow();
        if (dirty || seenRevision != catalog.revision() || seenDraft != drafts.draft().revision()) refresh();
        return rows;
    }

    private void refresh() {
        dirty = false;
        if (seenRevision != catalog.revision() && !table.selected.isEmpty()) table.selected.retainAll(catalog.byKey().keySet());
        seenRevision = catalog.revision();
        seenDraft = drafts.draft().revision();
        Query query = Query.parse(search, catalog.statKeys());
        searchProblems = List.copyOf(query.problems);
        Prefs.View view = prefs.view();
        List<Entry> out = new ArrayList<>();
        List<Entry> source = drafts.rows(catalog.entries());
        for (Entry entry : sorted(source, view)) if (filters.passes(entry) && query.test(entry)) out.add(entry);
        rows = out;
        table.rowsChanged(out, source, catalog.revision());
    }

    private List<Entry> sorted(List<Entry> source, Prefs.View view) {
        Notes current = notes();
        if (source != sortedSource || !view.sort.equals(sortedColumn) || view.descending != sortedDescending || catalog.revision() != sortedRevision || current != sortedNotes) {
            List<Entry> out = new ArrayList<>(source);
            out.sort(Sheet.order(view.sort, view.descending, current));
            sorted = out;
            sortedSource = source;
            sortedColumn = view.sort;
            sortedDescending = view.descending;
            sortedRevision = catalog.revision();
            sortedNotes = current;
        }
        return sorted;
    }

    boolean charting() { return Chart.supports(prefs.tab) && prefs.charts.contains(prefs.tab); }

    void toggleChart() {
        if (!Chart.supports(prefs.tab)) return;
        if (!prefs.charts.remove(prefs.tab)) prefs.charts.add(prefs.tab);
    }

    void search(String value) {
        search = value;
        changed();
    }

    String search() { return search; }

    void tab(String tab) {
        prefs.tab = tab;
        table.reset();
        changed();
    }

    void sort(String column) {
        Prefs.View view = prefs.view();
        if (view.sort.equals(column)) view.descending = !view.descending;
        else {
            view.sort = column;
            view.descending = !Sheet.isText(column);
        }
        changed();
    }

    boolean showDetails() { return prefs.details && vw >= 520 && table.current() != null; }
    private int detailsWidth() { return showDetails() ? Math.max(170, Math.min(230, vw / 3)) : 0; }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        graphics.fill(0, 0, width, height, Theme.window);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        long start = System.nanoTime();
        int mx = (int) Math.floor(mouseX / pose);
        int my = (int) Math.floor(mouseY / pose);
        graphics.pose().pushMatrix();
        graphics.pose().scale(pose, pose);
        try {
            kit.begin(graphics, mx, my, vw, vh);
            renderTop();
            edits.frame();
            renderFilters();
            renderStrip();
            renderBody();
            renderFoot();
            renderPopups();
            kit.end();
            failures = 0;
        } catch (RuntimeException broken) {
            if (failures++ == 0) Common.LOGGER.error("Gear Balancer could not draw a frame", broken);
            kit.unwind();
            if (!popups.isEmpty() && failures > 5) popups.clear();
            if (failures > 20) minecraft.execute(this::onClose);
        } finally {
            graphics.pose().popMatrix();
        }
        long frame = System.nanoTime() - start;
        worstFrame = Math.max(worstFrame, frame);
        totalFrames += frame;
        frames++;
    }

    int body() { return edits.on ? STRIP + 22 : STRIP + 2; }

    private void renderTop() {
        kit.fill(0, 0, vw, 24, Theme.panel);
        kit.fill(0, 24, vw, 1, Theme.line);
        int right = vw - 20;
        kit.controls.button(right, 4, Kit.CONTROL, Kit.CONTROL, "X", Controls.NORMAL, true, Words.t("close"), this::onClose);
        String menu = Words.t("menu");
        int menuX = right - 4 - kit.controls.buttonWidth(menu);
        kit.controls.button(menuX, 4, kit.controls.buttonWidth(menu), Kit.CONTROL, menu, Controls.NORMAL, true, "", () -> Menus.main(this, menuX, 4));
        List<String> modes = List.of(Words.t("mode.view"), Words.t("mode.edit"));
        int modeW = kit.controls.segmentsWidth(modes);
        int modeX = menuX - 8 - modeW;
        String denied = edits.denied();
        kit.controls.segments(modeX, 4, modes, edits.on ? 1 : 0, denied.isEmpty() ? -1 : 1, index -> edits.set(index == 1));
        int editX = modeX + modeW - kit.width(modes.get(1)) - 11;
        if (kit.hover(editX, 4, modeX + modeW - editX, Kit.CONTROL)) kit.tooltip(denied.isEmpty() ? Words.t("mode.edit.tip") : denied);
        if (edits.hinting()) {
            kit.outline(editX, 4, modeX + modeW - editX, Kit.CONTROL, Theme.accent);
            kit.outline(editX - 1, 3, modeX + modeW - editX + 2, Kit.CONTROL + 2, Theme.accent);
        }
        right = modeX - 4;
        int left = 6;
        String title = Words.t("title");
        if (vw >= 600) {
            kit.text(title, left, 8, 90, Theme.strong);
            left += kit.width(title) + 10;
        }
        List<String> labels = Words.all("tab.", Prefs.tabs());
        int total = kit.controls.segmentsWidth(labels);
        if (left + total <= right - 4) kit.controls.segments(left, 4, labels, Prefs.tabs().indexOf(prefs.tab), index -> tab(Prefs.tabs().get(index)));
        else kit.controls.drop(left, 4, Math.max(40, Math.min(110, right - left - 6)), Words.t("tab." + prefs.tab), click -> {
            Menu tabs = new Menu(this, 6, 4, Kit.CONTROL);
            for (String tab : Prefs.tabs()) tabs.check(Words.t("tab." + tab), tab.equals(prefs.tab), () -> tab(tab));
            popup(tabs);
        });
    }

    private void syncArrow() {
        if (arrowRevision == catalog.revision() && prefs.arrow.equals(arrowChoice)) return;
        double base = Bows.ARROW_BASE;
        for (Entry entry : catalog.entries()) {
            if (entry.variant == 0 && entry.id.equals(prefs.arrow) && Bows.isArrow(entry)) base = entry.plain.get(Bows.ARROW_ITEM);
        }
        arrowChoice = prefs.arrow;
        if (base != Bows.chosen()) {
            Bows.choose(base);
            catalog.rejudge();
        }
        arrowRevision = catalog.revision();
    }

    private int renderArrow(int right) {
        List<Entry> arrows = new ArrayList<>();
        String chosenName = Words.t("arrow.plain");
        for (Entry entry : catalog.entries()) {
            if (entry.variant != 0 || !Bows.isArrow(entry) || entry.plain.get(Bows.ARROW_ITEM) == Bows.ARROW_BASE) continue;
            arrows.add(entry);
            if (entry.id.equals(prefs.arrow)) chosenName = entry.name;
        }
        if (arrows.isEmpty() || right < 260) return right;
        arrows.sort((a, b) -> {
            int byBase = Double.compare(a.plain.get(Bows.ARROW_ITEM), b.plain.get(Bows.ARROW_ITEM));
            return byBase != 0 ? byBase : a.name.compareToIgnoreCase(b.name);
        });
        String label = kit.trim(Words.t("arrow.pick", chosenName), 140);
        int w = kit.width(label) + 20;
        int x = right - w;
        kit.controls.drop(x, FILTERS, w, label, click -> {
            Menu menu = new Menu(this, x, FILTERS, Kit.CONTROL);
            menu.check(Words.t("arrow.plain") + "  " + Csv.number(Bows.ARROW_BASE), prefs.arrow.isEmpty(), () -> pickArrow(""));
            for (Entry entry : arrows) menu.check(entry.name + "  " + Csv.number(StatMath.round(entry.plain.get(Bows.ARROW_ITEM))), entry.id.equals(prefs.arrow), () -> pickArrow(entry.id));
            popup(menu);
        });
        if (!prefs.arrow.isEmpty()) kit.outline(x, FILTERS, w, Kit.CONTROL, Theme.accent);
        if (kit.hover(x, FILTERS, w, Kit.CONTROL)) kit.tooltip(Words.t("arrow.tip"));
        return x - 4;
    }

    private void pickArrow(String id) {
        prefs.arrow = id;
        changed();
    }

    private void renderFilters() {
        int right = vw - 6;
        if (Chart.supports(prefs.tab)) {
            List<String> views = List.of(Words.t("view.table"), Words.t("view.chart"));
            int w = kit.controls.segmentsWidth(views);
            right -= w;
            kit.controls.segments(right, FILTERS, views, charting() ? 1 : 0, -1, index -> { if ((index == 1) != charting()) toggleChart(); });
            if (kit.hover(right, FILTERS, w, Kit.CONTROL)) kit.tooltip(Words.t("view.tip"));
            right -= 4;
        }
        String columns = Words.t("columns");
        int columnsX = right - kit.controls.buttonWidth(columns);
        kit.controls.button(columnsX, FILTERS, kit.controls.buttonWidth(columns), Kit.CONTROL, columns, Controls.NORMAL, true, "", () -> filters.pickColumns(columnsX, FILTERS));
        right = filters.render(kit, columnsX - 4, FILTERS);
        if (prefs.tab.equals("ranged")) right = renderArrow(right);
        kit.focus.field(SEARCH, 6, FILTERS, Math.max(60, right - 10), search, new Focus.Field().hint(Words.t("search.hint")).max(200).bad(!searchProblems.isEmpty()).enter(() -> {
            kit.focus.blur();
            table.focusFirst();
        }), this::search);
        if (!searchProblems.isEmpty() && kit.hover(6, FILTERS, Math.max(60, right - 10), Kit.CONTROL)) kit.tooltip(Words.t("search.problem", String.join(", ", searchProblems)));
    }

    private void renderStrip() {
        if (!edits.on) return;
        int y = STRIP;
        kit.fill(0, y, vw, 20, Theme.section);
        kit.fill(0, y + 20, vw, 1, Theme.line);
        int left = 6;
        left += kit.text(Words.t("edit.strip", drafts.changeCount()), left, y + 6, 120, Theme.accent) + 10;
        String undo = Words.t("edit.undo");
        String redo = Words.t("edit.redo");
        left += kit.controls.button(left, y + 2, kit.controls.buttonWidth(undo), Kit.CONTROL, undo, Controls.GHOST, drafts.draft().canUndo(), "Ctrl Z", edits::undo) + 2;
        left += kit.controls.button(left, y + 2, kit.controls.buttonWidth(redo), Kit.CONTROL, redo, Controls.GHOST, drafts.draft().canRedo(), "Ctrl Y", edits::redo) + 6;
        String bulk = Words.t("menu.bulk");
        left += kit.controls.button(left, y + 2, kit.controls.buttonWidth(bulk), Kit.CONTROL, bulk, Controls.NORMAL, !table.selected.isEmpty(),
                table.selected.isEmpty() ? Words.t("edit.bulk.none") : "Ctrl B", this::bulk) + 4;
        String more = Words.t("edit.more");
        int moreX = left;
        kit.controls.drop(moreX, y + 2, kit.width(more) + 20, more, click -> Menus.editMore(this, moreX, y + 2));
        String save = edits.saving() ? Words.t("edit.saving") : Words.t("edit.save.count", drafts.changeCount());
        kit.controls.rightButton(vw - 6, y + 2, save, Controls.PRIMARY, drafts.changed() && !edits.saving(), "", this::askSave);
    }

    private void renderBody() {
        int bottom = vh - 14;
        int panel = detailsWidth();
        int tableWidth = vw - panel;
        int top = body();
        if (catalog.state() == Catalog.State.SCANNING && catalog.viewed() == null && !catalog.checking()) {
            kit.fill(0, top, vw, bottom - top, Theme.desk);
            String text = Words.t("scanning", catalog.progress());
            kit.text(text, (vw - kit.width(text)) / 2, (top + bottom) / 2 - 12, vw, Theme.text);
            int w = Math.min(200, vw - 40);
            kit.box((vw - w) / 2, (top + bottom) / 2 + 2, w, 6, Theme.section, Theme.line);
            kit.fill((vw - w) / 2 + 1, (top + bottom) / 2 + 3, (w - 2) * catalog.progress() / 100, 4, Theme.accent);
            return;
        }
        if (charting()) chart.render(kit, 0, top, tableWidth, bottom - top);
        else table.render(kit, 0, top, tableWidth, bottom - top);
        if (panel > 0) {
            kit.fill(tableWidth, top, 1, bottom - top, Theme.line);
            details.render(kit, tableWidth + 1, top, panel - 1, bottom - top, table.current());
        }
    }

    private long total(boolean mobs) {
        if (totalRevision != catalog.revision() || totalMobs != mobs) {
            total = catalog.entries().stream().filter(entry -> entry.kinds.contains("mob") == mobs).count();
            totalRevision = catalog.revision();
            totalMobs = mobs;
        }
        return total;
    }

    private void renderFoot() {
        int y = vh - 14;
        kit.fill(0, y, vw, 14, Theme.panel);
        kit.fill(0, y, vw, 1, Theme.line);
        int shown = rows().size();
        boolean mobs = prefs.tab.equals("mobs");
        String left = Words.t(mobs ? "footer.mobs" : "footer.rows", shown, total(mobs));
        int used = 6 + kit.text(left, 6, y + 3, vw / 2, Theme.muted);
        if (!table.selected.isEmpty()) {
            used += 10 + kit.text(Words.t("footer.selected", table.selected.size()), used + 10, y + 3, 100, Theme.accent);
            int count = table.selected.size();
            boolean can = count >= 2 && count <= MOST_COMPARED;
            used += 6 + footButton(used + 6, y, Words.t("compare"), can, can ? "Ctrl E" : Words.t("compare.need", MOST_COMPARED), this::compare);
            if (edits.on) used += 2 + footButton(used + 2, y, Words.t("menu.bulk"), true, "Ctrl B", this::bulk);
            used += 2 + footButton(used + 2, y, Words.t("menu.unselect"), true, "Del", this::unselect);
        }
        boolean say = System.currentTimeMillis() < statusUntil;
        String right = say ? status : catalog.viewed() != null ? Words.t("footer.snapshot", catalog.viewed().name)
                : catalog.checking() ? Words.t("footer.checking", catalog.progress())
                : !minecraft.isLocalServer() ? Words.t("footer.client")
                : catalog.wornState() == Catalog.WornState.NONE ? "" : Words.t("footer.worn." + catalog.wornState().name().toLowerCase(Locale.ROOT));
        int space = vw - used - 24;
        String trimmed = kit.trim(right, space);
        kit.right(trimmed, vw - 6, y + 3, say ? Theme.accent : catalog.viewed() != null ? Theme.warning : Theme.soft);
        if (kit.hover(vw / 2, y, vw / 2, 14) && !trimmed.equals(right)) kit.tooltip(right);
    }

    private int footButton(int x, int y, String label, boolean enabled, String tip, Runnable action) {
        return kit.controls.button(x, y + 1, kit.controls.buttonWidth(label), 12, label, Controls.NORMAL, enabled, tip, action);
    }

    void unselect() { table.selected.clear(); }

    void bulk() {
        if (!edits.on) return;
        List<Entry> chosen = picked();
        if (chosen.isEmpty()) {
            say(Words.t("edit.bulk.none"));
            return;
        }
        popup(new EditDialogs.Bulk(this, chosen, EditDialogs.editableColumns(this)));
    }

    void askSave() {
        edits.commit();
        if (!drafts.changed()) return;
        popup(new EditDialogs.Diff(this, drafts.changes()));
    }

    void openSnapshot(Path file) {
        try {
            Snapshot snapshot = Snapshot.load(file);
            catalog.view(snapshot);
            table.reset();
            say(Words.t("snapshot.opened", snapshot.entries.size()));
        } catch (IOException broken) {
            Common.LOGGER.warn("Could not open {}", file, broken);
            say(Words.t("snapshot.bad", broken.getMessage()));
        }
    }

    void askSnapshot() {
        if (catalog.state() != Catalog.State.READY) return;
        popup(new Dialogs.Prompt(this, Words.t("menu.save"), Words.t("snapshot.note"), LocalDate.now().toString(), this::saveSnapshot));
    }

    void saveSnapshot(String name) {
        try {
            say(Words.t("snapshot.saved", catalog.saveSnapshot(name).getFileName()));
        } catch (IOException broken) {
            Common.LOGGER.error("Could not save a snapshot", broken);
            say(Words.t("snapshot.bad", broken.getMessage()));
        }
    }

    void rescan() {
        catalog.view(null);
        catalog.rescan();
    }

    void askCheck() { confirm(Words.t(minecraft.isLocalServer() ? "check.ask" : "check.ask_server"), Words.t("check.go"), CheckRunner::begin); }

    void help() { popup(new Dialogs.Confirm(this, Words.t("keys.text"), Words.t("ok"), false, () -> { })); }

    List<Entry> picked() {
        Map<String, Entry> byKey = catalog.byKey();
        return table.selected.stream().map(byKey::get).filter(Objects::nonNull).toList();
    }

    List<Entry> chosen() {
        List<Entry> out = picked();
        return out.isEmpty() ? rows() : out;
    }

    String csv() {
        List<String> columns = prefs.view().columns;
        List<String> all = new ArrayList<>(columns);
        if (!all.contains(Sheet.ID)) all.add(Sheet.ID);
        return Sheet.csv(chosen(), all, all.stream().map(Words::column).toList(), notes());
    }

    void copy() {
        minecraft.keyboardHandler.setClipboard(csv());
        say(Words.t("copied", chosen().size()));
    }

    void saveCsv() {
        Path file = Common.data().resolve("table-" + prefs.tab + ".csv");
        if (Common.write(file, csv())) say(Words.t("csv.saved", chosen().size(), file.getFileName()));
    }

    void compare() {
        List<Entry> chosen = picked();
        if (chosen.size() < 2 || chosen.size() > MOST_COMPARED) {
            say(Words.t("compare.need", MOST_COMPARED));
            return;
        }
        popup(new Compare(this, chosen));
    }

    void zoom(int change) {
        prefs.zoom = Math.max(-3, Math.min(3, prefs.zoom + change));
        init();
    }

    private void renderPopups() {
        for (int index = 0; index < popups.size(); index++) {
            Popup popup = popups.get(index);
            kit.layer(index + 1);
            kit.push();
            popup.layout(kit);
            if (popup.shade()) kit.fill(0, 0, vw, vh, Theme.shadow);
            kit.block(popup.x, popup.y, popup.w, popup.h);
            try {
                popup.render(kit);
            } finally {
                kit.pop();
            }
            if (index >= popups.size()) break;
        }
        if (popups.isEmpty()) kit.layer(0);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        int x = (int) Math.floor(event.x() / pose);
        int y = (int) Math.floor(event.y() / pose);
        Popup top = topPopup();
        if (top != null && !Kit.inside(top.x, top.y, top.w, top.h, x, y)) {
            closePopup(top);
            return true;
        }
        kit.mouseDown(x, y, button(event.button()), event.modifiers());
        return true;
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        kit.mouseMove((int) Math.floor(event.x() / pose), (int) Math.floor(event.y() / pose));
        return true;
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        kit.mouseUp((int) Math.floor(event.x() / pose), (int) Math.floor(event.y() / pose));
        return true;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontal, double vertical) {
        return kit.mouseWheel((int) Math.floor(mouseX / pose), (int) Math.floor(mouseY / pose), vertical != 0 ? vertical : horizontal);
    }

    @Override
    public boolean charTyped(CharacterEvent event) {
        int character = event.codepoint();
        if (topPopup() == null && !kit.focus.typing() && (Character.isDigit(character) || character == '.' || character == '-')) {
            Entry row = table.current();
            if (row != null && !edits.picked().isEmpty()) {
                edits.begin(row, edits.picked(), "table", Character.toString(character));
                return true;
            }
        }
        return kit.focus.type(event);
    }

    private static int button(int button) {
        return switch (button) {
            case InputConstants.MOUSE_BUTTON_LEFT -> 0;
            case InputConstants.MOUSE_BUTTON_RIGHT -> 1;
            case InputConstants.MOUSE_BUTTON_MIDDLE -> 2;
            default -> button;
        };
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        int key = event.key();
        int modifiers = event.modifiers();
        boolean control = (modifiers & (InputConstants.MOD_CONTROL | InputConstants.MOD_SUPER)) != 0;
        boolean shift = (modifiers & InputConstants.MOD_SHIFT) != 0;
        Popup top = topPopup();
        if (top != null) {
            if (key == InputConstants.KEY_ESCAPE) {
                closePopup(top);
                return true;
            }
            boolean moves = key == InputConstants.KEY_UP || key == InputConstants.KEY_DOWN || key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER;
            boolean onButton = !kit.focus.id().isEmpty() && !kit.focus.typing();
            boolean pass = onButton ? key == InputConstants.KEY_UP || key == InputConstants.KEY_DOWN : moves || !kit.focus.typing();
            if (pass && top.key(key, modifiers)) return true;
            kit.key(event);
            return true;
        }
        if (key == InputConstants.KEY_ESCAPE && kit.focus.id().equals(Edits.FIELD)) {
            edits.cancel();
            return true;
        }
        if (control && !(kit.focus.typing() && (key == InputConstants.KEY_A || key == InputConstants.KEY_C || key == InputConstants.KEY_V || key == InputConstants.KEY_X))) switch (key) {
            case InputConstants.KEY_F -> { kit.focus.select(SEARCH); return true; }
            case InputConstants.KEY_S -> { askSnapshot(); return true; }
            case InputConstants.KEY_C -> { copy(); return true; }
            case InputConstants.KEY_A -> { table.selectAll(); return true; }
            case InputConstants.KEY_E -> { compare(); return true; }
            case InputConstants.KEY_G -> { toggleChart(); return true; }
            case InputConstants.KEY_Z -> {
                if (shift) edits.redo();
                else edits.undo();
                return true;
            }
            case InputConstants.KEY_Y -> { edits.redo(); return true; }
            case InputConstants.KEY_B -> { bulk(); return true; }
            case InputConstants.KEY_EQUALS, InputConstants.KEY_ADD -> { zoom(1); return true; }
            case InputConstants.KEY_MINUS, Kit.KEY_SUBTRACT -> { zoom(-1); return true; }
            case InputConstants.KEY_TAB -> {
                int step = shift ? -1 : 1;
                tab(Prefs.tabs().get(Math.floorMod(Prefs.tabs().indexOf(prefs.tab) + step, Prefs.tabs().size())));
                return true;
            }
            default -> { }
        }
        if (key == InputConstants.KEY_F1) { help(); return true; }
        if (key == InputConstants.KEY_F5) { rescan(); return true; }
        if (kit.focus.typing() && (key == InputConstants.KEY_DOWN || key == InputConstants.KEY_UP) && kit.focus.id().equals(SEARCH)) {
            kit.focus.blur();
            table.focusFirst();
            return true;
        }
        if (kit.focus.id().isEmpty() || !kit.focus.typing() && table.navigates(key)) if (table.key(key, shift, control)) return true;
        if (!kit.key(event) && key == InputConstants.KEY_ESCAPE) onClose();
        return true;
    }

    @Override
    public boolean isPauseScreen() { return false; }

    @Override
    public void onClose() { minecraft.gui.setScreen(parent); }

    @Override
    public void removed() {
        kit.cancel();
        catalog.flushNotes();
        drafts.flush();
        prefs.save();
        super.removed();
        minecraft.schedule(() -> {
            if (minecraft.gui.screen() instanceof BalanceScreen) return;
            catalog.release();
            drafts.release();
        });
    }
}
