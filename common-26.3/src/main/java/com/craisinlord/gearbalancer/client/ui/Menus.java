package com.craisinlord.gearbalancer.client.ui;

import com.craisinlord.gearbalancer.Common;
import com.craisinlord.gearbalancer.client.Catalog;
import com.craisinlord.gearbalancer.client.Drafts;
import com.google.gson.JsonObject;
import java.io.File;
import java.nio.file.Path;
import java.util.List;

final class Menus {
    private Menus() {
    }

    static void main(BalanceScreen screen, int x, int y) {
        Menu menu = new Menu(screen, x, y, Kit.CONTROL);
        menu.item(Words.t("menu.rescan"), "F5", true, false, screen::rescan);
        menu.item(Words.t("menu.check"), "", true, false, screen::askCheck);
        menu.separator();
        menu.item(Words.t("menu.snapshots"), "", true, false, () -> snapshots(screen, x, y));
        menu.item(Words.t("menu.csv.menu"), "", !screen.rows().isEmpty(), false, () -> csv(screen, x, y));
        menu.item(Words.t("menu.view"), "", true, false, () -> view(screen, x, y));
        menu.separator();
        menu.item(Words.t("menu.keys"), "F1", true, false, screen::help);
        screen.popup(menu);
    }

    static void editMore(BalanceScreen screen, int x, int y) {
        Menu menu = new Menu(screen, x, y, Kit.CONTROL);
        Edits edits = screen.edits;
        menu.item(Words.t("menu.rules"), "", true, false, () -> rules(screen, x, y));
        menu.item(Words.t("menu.import"), "", true, false, () -> imports(screen, x, y));
        menu.separator();
        menu.item(Words.t("menu.export.md"), "", screen.drafts.changed(), false, edits::exportMarkdown);
        menu.item(Words.t("menu.export.as"), "", true, false, edits::exportAttributeSetter);
        menu.separator();
        menu.danger(Words.t("menu.discard"), screen.drafts.changed(), () -> screen.confirm(Words.t("edit.discard.ask"), Words.t("menu.discard"), edits::discard));
        screen.popup(menu);
    }

    private static void snapshots(BalanceScreen screen, int x, int y) {
        Menu menu = new Menu(screen, x, y, Kit.CONTROL);
        menu.item(Words.t("menu.save"), "Ctrl S", screen.catalog.state() == Catalog.State.READY, false, screen::askSnapshot);
        if (screen.catalog.viewed() != null) menu.item(Words.t("menu.live"), "", true, false, () -> {
            screen.catalog.view(null);
            screen.table.reset();
        });
        List<Path> files = Catalog.snapshots();
        if (!files.isEmpty()) {
            menu.separator();
            menu.heading(Words.t("menu.open"));
            for (Path file : files) {
                String name = file.getFileName().toString().replaceFirst("\\.json$", "");
                menu.item(name, () -> screen.openSnapshot(file));
            }
        }
        screen.popup(menu);
    }

    private static void csv(BalanceScreen screen, int x, int y) {
        Menu menu = new Menu(screen, x, y, Kit.CONTROL);
        menu.item(Words.t("menu.copy"), "Ctrl C", true, false, screen::copy);
        menu.item(Words.t("menu.csv"), "", true, false, screen::saveCsv);
        screen.popup(menu);
    }

    private static void view(BalanceScreen screen, int x, int y) {
        Menu menu = new Menu(screen, x, y, Kit.CONTROL);
        menu.check(Words.t("menu.details"), screen.prefs.details, () -> screen.prefs.details = !screen.prefs.details);
        menu.check(Words.t("menu.removed"), screen.prefs.showRemoved, () -> {
            screen.prefs.showRemoved = !screen.prefs.showRemoved;
            screen.changed();
        });
        menu.check(Words.t("menu.hidden"), screen.prefs.showHidden, () -> {
            screen.prefs.showHidden = !screen.prefs.showHidden;
            screen.changed();
        });
        menu.separator();
        menu.item(Words.t("menu.bigger"), "Ctrl +", true, false, () -> screen.zoom(1));
        menu.item(Words.t("menu.smaller"), "Ctrl -", true, false, () -> screen.zoom(-1));
        screen.popup(menu);
    }

    private static void imports(BalanceScreen screen, int x, int y) {
        Menu menu = new Menu(screen, x, y, Kit.CONTROL);
        List<Path> files = Drafts.importable();
        if (files.isEmpty()) menu.heading(Words.t("import.none"));
        else menu.item(Words.t("import.all", files.size()), () -> screen.edits.importFiles(files));
        if (!files.isEmpty()) menu.separator();
        for (Path file : files) menu.item(Common.config().getParent().relativize(file).toString().replace(File.separatorChar, '/'), () -> screen.edits.importFiles(List.of(file)));
        screen.popup(menu);
    }

    private static void rules(BalanceScreen screen, int x, int y) {
        Menu menu = new Menu(screen, x, y, Kit.CONTROL);
        menu.item(Words.t("edit.rule.new"), screen.edits::newRule);
        List<JsonObject> rules = screen.drafts.draft().rules();
        if (!rules.isEmpty()) menu.separator();
        for (JsonObject rule : rules) {
            String id = rule.has("id") ? rule.get("id").getAsString() : "";
            menu.item(id, () -> {
                Menu one = new Menu(screen, x, y, Kit.CONTROL);
                one.heading(id);
                one.item(Words.t("edit.rule.text"), () -> screen.edits.editRule(id, rule));
                one.danger(Words.t("edit.rule.delete"), true, () -> screen.edits.remove(id));
                screen.popup(one);
            });
        }
        if (rules.isEmpty()) menu.heading(Words.t("edit.rule.empty"));
        screen.popup(menu);
    }
}
