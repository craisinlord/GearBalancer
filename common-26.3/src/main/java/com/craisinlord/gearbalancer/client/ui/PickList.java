package com.craisinlord.gearbalancer.client.ui;

import java.util.List;
import java.util.Locale;
import java.util.Set;
import com.mojang.blaze3d.platform.InputConstants;

final class PickList extends Popup {
    record Option(String value, String label, String count) { }

    private static final int ROW = 13;

    private final BalanceScreen screen;
    private final int anchorX;
    private final int anchorY;
    private final String title;
    private final List<Option> options;
    private final Set<String> chosen;
    private final Runnable changed;
    private final String scroll = "pick" + System.identityHashCode(this);
    private String extra = "";
    private Runnable extraAction;
    private String filter = "";
    private List<Option> shown;
    private int widest = -1;
    private int cursor = -1;
    private boolean reveal;

    PickList(BalanceScreen screen, int anchorX, int anchorY, String title, List<Option> options, Set<String> chosen, Runnable changed) {
        this.screen = screen;
        this.anchorX = anchorX;
        this.anchorY = anchorY;
        this.title = title;
        this.options = options;
        this.chosen = chosen;
        this.changed = changed;
        this.shown = options;
    }

    PickList extra(String label, Runnable action) {
        extra = label;
        extraAction = action;
        return this;
    }

    @Override
    String field() { return "pick:filter"; }

    private void filter(String value) {
        filter = value;
        cursor = -1;
        String text = value.toLowerCase(Locale.ROOT);
        shown = options.stream().filter(option -> text.isEmpty() || option.label().toLowerCase(Locale.ROOT).contains(text) || option.value().contains(text)).toList();
    }

    @Override
    void layout(Kit kit) {
        if (widest < 0) {
            widest = 150;
            for (Option option : options) widest = Math.max(widest, kit.width(option.label()) + kit.width(option.count()) + 46);
        }
        near(kit, anchorX, anchorY, Kit.CONTROL, Math.min(250, widest), Math.min(260, 64 + Math.max(3, options.size()) * ROW));
    }

    @Override
    void render(Kit kit) {
        kit.box(x, y, w, h, Theme.window, Theme.accent);
        kit.text(title, x + 7, y + 6, w - 14, Theme.strong);
        kit.focus.field(field(), x + 5, y + 18, w - 10, filter, new Focus.Field().hint(Words.t("pick.hint")).max(80), this::filter);
        List<Option> list = shown;
        int top = y + 38;
        int area = h - 38 - 22;
        int offset = kit.scroll(scroll, x + 2, top, w - 4, area, list.size() * ROW);
        if (reveal && cursor >= 0) {
            reveal = false;
            if (cursor * ROW < offset) kit.scrollTo(scroll, cursor * ROW);
            else if (cursor * ROW + ROW > offset + area) kit.scrollTo(scroll, cursor * ROW + ROW - area);
            offset = kit.scrollOf(scroll);
        }
        kit.clip(x + 2, top, w - 8, area);
        for (int index = Math.max(0, offset / ROW); index < list.size() && index * ROW - offset < area; index++) {
            Option option = list.get(index);
            int row = top + index * ROW - offset;
            boolean on = chosen.contains(option.value());
            if (kit.pointed(x + 2, row, w - 8, ROW)) cursor = index;
            if (index == cursor) kit.fill(x + 2, row, w - 8, ROW, Theme.selected);
            kit.box(x + 6, row + 2, 8, 8, on ? Theme.accent : Theme.desk, on ? Theme.accent : Theme.strongLine);
            int count = kit.right(option.count(), x + w - 10, row + 3, Theme.soft);
            kit.text(option.label(), x + 18, row + 3, w - 34 - count, on ? Theme.strong : Theme.text);
            kit.hit(x + 2, row, w - 8, ROW, click -> Sounds.action(() -> toggle(option)));
        }
        if (list.isEmpty()) kit.text(Words.t("pick.none"), x + 8, top + 4, w - 16, Theme.soft);
        kit.unclip();
        int bottom = y + h - 19;
        kit.controls.button(x + 5, bottom, kit.controls.buttonWidth(Words.t("pick.clear")), 15, Words.t("pick.clear"), Controls.GHOST, !chosen.isEmpty(), "", () -> {
            chosen.clear();
            changed.run();
        });
        if (extraAction != null) {
            int size = kit.controls.buttonWidth(extra);
            kit.controls.button(x + 9 + kit.controls.buttonWidth(Words.t("pick.clear")), bottom, size, 15, extra, Controls.GHOST, true, "", () -> {
                screen.closePopup(this);
                extraAction.run();
            });
        }
        int done = kit.controls.buttonWidth(Words.t("ok"));
        kit.controls.button(x + w - done - 5, bottom, done, 15, Words.t("ok"), Controls.PRIMARY, true, "", () -> screen.closePopup(this));
    }

    private void toggle(Option option) {
        if (!chosen.remove(option.value())) chosen.add(option.value());
        changed.run();
    }

    @Override
    boolean key(int key, int modifiers) {
        List<Option> list = shown;
        if (key == InputConstants.KEY_DOWN || key == InputConstants.KEY_UP) {
            if (list.isEmpty()) return true;
            cursor = cursor < 0 ? key == InputConstants.KEY_DOWN ? 0 : list.size() - 1 : Math.floorMod(cursor + (key == InputConstants.KEY_DOWN ? 1 : -1), list.size());
            reveal = true;
            return true;
        }
        if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER) {
            if (cursor >= 0 && cursor < list.size()) toggle(list.get(cursor));
            else if (list.size() == 1) toggle(list.get(0));
            else screen.closePopup(this);
            return true;
        }
        return false;
    }
}
