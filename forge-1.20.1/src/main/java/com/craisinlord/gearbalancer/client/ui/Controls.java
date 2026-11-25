package com.craisinlord.gearbalancer.client.ui;

import java.util.List;
import java.util.function.Consumer;
import java.util.function.IntConsumer;

final class Controls {
    static final int NORMAL = 0;
    static final int ON = 1;
    static final int PRIMARY = 2;
    static final int GHOST = 3;

    private final Kit kit;

    Controls(Kit kit) { this.kit = kit; }

    int buttonWidth(String label) { return kit.width(label) + 12; }

    int rightButton(int right, int y, String label, int style, boolean enabled, String tip, Runnable action) {
        int w = buttonWidth(label);
        button(right - w, y, w, Kit.CONTROL, label, style, enabled, tip, action);
        return right - w;
    }

    int button(int x, int y, int w, int h, String label, int style, boolean enabled, String tip, Runnable action) {
        return button(x, y, w, h, label, style, enabled, tip, click -> { if (click.button() == 0) Sounds.action(action); });
    }

    int button(int x, int y, int w, int h, String label, int style, boolean enabled, String tip, Kit.Action action) {
        boolean hover = enabled && kit.hover(x, y, w, h);
        int fill = style == PRIMARY ? hover ? Theme.strong : Theme.accent : style == ON ? Theme.hover : hover ? Theme.hover : Theme.button;
        int border = style == ON || style == PRIMARY || hover ? Theme.accent : Theme.line;
        int color = style == PRIMARY ? Theme.ink : style == ON || hover ? Theme.accent : style == GHOST ? Theme.muted : Theme.text;
        if (!enabled) {
            fill = Theme.section;
            border = Theme.line;
            color = Theme.strongLine;
        }
        if (style != GHOST) kit.box(x, y, w, h, fill, border);
        else if (hover) kit.fill(x, y, w, h, Theme.hover);
        String shown = kit.trim(label, w - 4);
        kit.g().drawString(kit.font(), shown, x + (w - kit.width(shown) + 1) / 2, y + (h - 8) / 2, color, false);
        if (kit.hover(x, y, w, h)) {
            if (!tip.isEmpty()) kit.tooltip(tip);
            else if (!shown.equals(label)) kit.tooltip(label);
        }
        if (enabled) kit.hit(kit.autoId("button:" + label), x, y, w, h, action, true);
        return w;
    }

    int drop(int x, int y, int w, String label, Kit.Action action) {
        boolean hover = kit.hover(x, y, w, Kit.CONTROL);
        kit.box(x, y, w, Kit.CONTROL, hover ? Theme.hover : Theme.button, hover ? Theme.accent : Theme.line);
        int left = x + 5;
        kit.text(label, left, y + 4, x + w - 13 - left, hover ? Theme.accent : Theme.text);
        kit.arrow(x + w - 10, y + 6, true, Theme.soft);
        kit.hit(kit.autoId("drop:" + label), x, y, w, Kit.CONTROL, action, true);
        return w;
    }

    int check(int x, int y, String label, boolean on, Consumer<Boolean> action) {
        int w = 14 + kit.width(label);
        boolean hover = kit.hover(x, y, w, 13);
        kit.box(x, y + 2, 9, 9, on ? Theme.accent : Theme.desk, hover ? Theme.accent : Theme.strongLine);
        if (on) {
            kit.fill(x + 2, y + 6, 2, 2, Theme.ink);
            kit.fill(x + 4, y + 7, 1, 2, Theme.ink);
            kit.fill(x + 5, y + 5, 1, 2, Theme.ink);
            kit.fill(x + 6, y + 4, 1, 2, Theme.ink);
        }
        kit.g().drawString(kit.font(), label, x + 13, y + 3, hover ? Theme.accent : Theme.text, false);
        kit.hit(kit.autoId("check:" + label), x, y, w, 13, click -> { if (click.button() == 0) Sounds.action(() -> action.accept(!on)); }, true);
        return w;
    }

    int segmentsWidth(List<String> labels) {
        int total = 2;
        for (String label : labels) total += kit.width(label) + 10;
        return total;
    }

    int segments(int x, int y, List<String> labels, int selected, IntConsumer action) { return segments(x, y, labels, selected, -1, action); }

    int segments(int x, int y, List<String> labels, int selected, int off, IntConsumer action) {
        int total = segmentsWidth(labels);
        kit.outline(x, y, total, Kit.CONTROL, Theme.line);
        int left = x + 1;
        for (int index = 0; index < labels.size(); index++) {
            int choice = index;
            String label = labels.get(index);
            int w = kit.width(label) + 10;
            boolean hover = index != off && kit.hover(left, y + 1, w, 14);
            kit.fill(left, y + 1, w, 14, index == selected ? Theme.hover : Theme.button);
            int color = index == off ? Theme.strongLine : index == selected || hover ? Theme.accent : Theme.muted;
            kit.g().drawString(kit.font(), label, left + 5, y + 4, color, false);
            if (index == selected && index != off) kit.fill(left + 3, y + 13, w - 6, 1, Theme.accent);
            kit.press(left, y + 1, w, 14, () -> action.accept(choice));
            left += w;
        }
        return total;
    }
}
