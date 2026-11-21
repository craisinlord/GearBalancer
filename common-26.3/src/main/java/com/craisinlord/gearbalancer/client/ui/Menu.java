package com.craisinlord.gearbalancer.client.ui;

import java.util.ArrayList;
import java.util.List;
import com.mojang.blaze3d.platform.InputConstants;

final class Menu extends Popup {
    private record Item(String label, String shortcut, boolean enabled, boolean checked, boolean danger, boolean separator, boolean heading, Runnable action) { }

    private final BalanceScreen screen;
    private final int anchorX;
    private final int anchorY;
    private final int anchorH;
    private final List<Item> items = new ArrayList<>();
    private final String scroll = "menu" + System.identityHashCode(this);
    private int selected = -1;
    private boolean reveal;
    private int measured = -1;
    private int measuredWidth;
    private int measuredHeight;

    Menu(BalanceScreen screen, int anchorX, int anchorY, int anchorH) {
        this.screen = screen;
        this.anchorX = anchorX;
        this.anchorY = anchorY;
        this.anchorH = anchorH;
    }

    Menu item(String label, Runnable action) { return item(label, "", true, false, action); }
    Menu check(String label, boolean checked, Runnable action) { return item(label, "", true, checked, action); }

    Menu item(String label, String shortcut, boolean enabled, boolean checked, Runnable action) {
        items.add(new Item(label, shortcut, enabled, checked, false, false, false, action));
        return this;
    }

    Menu danger(String label, boolean enabled, Runnable action) {
        items.add(new Item(label, "", enabled, false, true, false, false, action));
        return this;
    }

    Menu separator() {
        if (!items.isEmpty() && !items.get(items.size() - 1).separator()) items.add(new Item("", "", false, false, false, true, false, null));
        return this;
    }

    Menu heading(String label) {
        items.add(new Item(label, "", false, false, false, false, true, null));
        return this;
    }

    @Override
    void layout(Kit kit) {
        if (measured != items.size()) {
            int width = 70;
            int height = 4;
            for (Item item : items) {
                width = Math.max(width, kit.width(item.label()) + 22 + (item.shortcut().isEmpty() ? 0 : kit.width(item.shortcut()) + 12));
                height += item.separator() ? 5 : 14;
            }
            measuredWidth = width;
            measuredHeight = height;
            measured = items.size();
        }
        near(kit, anchorX, anchorY, anchorH, Math.min(230, measuredWidth), measuredHeight);
    }

    @Override
    void render(Kit kit) {
        kit.box(x, y, w, h, Theme.window, Theme.accent);
        int total = measuredHeight - 4;
        int offset = kit.scroll(scroll, x + 1, y + 2, w - 2, h - 4, total);
        if (reveal && selected >= 0) {
            reveal = false;
            int at = 0;
            for (int index = 0; index < selected; index++) at += items.get(index).separator() ? 5 : 14;
            if (at < offset) kit.scrollTo(scroll, at);
            else if (at + 14 > offset + h - 4) kit.scrollTo(scroll, at + 14 - (h - 4));
            offset = kit.scrollOf(scroll);
        }
        kit.clip(x + 1, y + 2, w - 2, h - 4);
        int top = y + 2 - offset;
        for (int index = 0; index < items.size(); index++) {
            Item item = items.get(index);
            int size = item.separator() ? 5 : 14;
            if (!kit.visible(top, size)) {
                top += size;
                continue;
            }
            if (item.separator()) {
                kit.fill(x + 6, top + 2, w - 12, 1, Theme.line);
                top += 5;
                continue;
            }
            if (item.heading()) {
                kit.text(item.label(), x + 8, top + 3, w - 16, Theme.soft);
                top += 14;
                continue;
            }
            boolean hover = item.enabled() && kit.hover(x + 1, top, w - 2, 14);
            if (item.enabled() && kit.pointed(x + 1, top, w - 2, 14)) selected = index;
            if (item.enabled() && (hover || selected == index)) kit.fill(x + 1, top, w - 2, 14, Theme.selected);
            if (item.checked()) kit.fill(x + 5, top + 5, 4, 4, Theme.accent);
            int left = x + 13;
            int color = !item.enabled() ? Theme.strongLine : item.danger() ? Theme.error : Theme.text;
            int reserved = item.shortcut().isEmpty() ? 6 : kit.width(item.shortcut()) + 12;
            kit.text(item.label(), left, top + 3, x + w - reserved - left, color);
            if (!item.shortcut().isEmpty()) kit.right(item.shortcut(), x + w - 6, top + 3, Theme.soft);
            if (item.enabled()) kit.hit(scroll + ":" + index, x + 1, top, w - 2, 14, click -> { if (click.button() == 0) Sounds.action(() -> run(item)); }, true);
            top += 14;
        }
        kit.unclip();
    }

    private void run(Item item) {
        screen.closePopup(this);
        item.action().run();
    }

    @Override
    boolean key(int key, int modifiers) {
        if (key == InputConstants.KEY_DOWN || key == InputConstants.KEY_UP) {
            int step = key == InputConstants.KEY_DOWN ? 1 : -1;
            for (int tries = 0; tries < items.size(); tries++) {
                selected = Math.floorMod(selected < 0 && step < 0 ? items.size() - 1 : selected + step, items.size());
                if (items.get(selected).enabled()) {
                    reveal = true;
                    return true;
                }
            }
            return true;
        }
        if ((key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER) && selected >= 0 && items.get(selected).enabled()) {
            run(items.get(selected));
            return true;
        }
        return false;
    }
}
