package com.craisinlord.gearbalancer.client.ui;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

final class Focus {
    static final class Field {
        String hint = "";
        int maximum = 512;
        boolean bad;
        Runnable enter;

        Field hint(String value) { hint = value; return this; }
        Field max(int value) { maximum = value; return this; }
        Field bad(boolean value) { bad = value; return this; }
        Field enter(Runnable value) { enter = value; return this; }
    }

    private final Kit kit;
    private final Map<String, AbstractWidget> widgets = new HashMap<>();
    private final Map<String, Integer> seen = new HashMap<>();
    private final Map<String, Runnable> enters = new HashMap<>();
    private final Set<String> syncing = new HashSet<>();
    private String focus = "";
    private String pending = "";
    private String toEnd = "";
    boolean keyboard;

    Focus(Kit kit) { this.kit = kit; }

    void begin() { enters.clear(); }

    void prune(int frame) {
        widgets.keySet().removeIf(id -> frame - seen.getOrDefault(id, 0) > 60 && !id.equals(focus));
    }

    void field(String id, int x, int y, int w, String value, Field options, Consumer<String> change) {
        seen.put(id, kit.frame());
        EditBox box = widgets.get(id) instanceof EditBox existing ? existing : null;
        if (box == null) {
            box = new EditBox(kit.font(), 0, 0, 100, 12, Component.empty());
            box.setBordered(false);
            widgets.put(id, box);
        }
        EditBox current = box;
        box.setMaxLength(Math.max(options.maximum, value.length()));
        box.setResponder(text -> { if (!syncing.contains(id)) change.accept(text); });
        if (!box.getValue().equals(value)) {
            syncing.add(id);
            try {
                int cursor = box.getCursorPosition();
                box.setValue(value);
                if (!id.equals(focus)) box.moveCursorToStart(false);
                else box.moveCursorTo(Math.min(cursor, value.length()), false);
            } finally { syncing.remove(id); }
        }
        if (id.equals(toEnd) && id.equals(focus)) {
            toEnd = "";
            box.moveCursorToEnd(false);
        }
        if (id.equals(pending) && id.equals(focus)) {
            pending = "";
            syncing.add(id);
            try {
                box.moveCursorToStart(false);
                box.moveCursorToEnd(true);
            } finally { syncing.remove(id); }
        }
        box.setFocused(id.equals(focus));
        box.setTextColor(Theme.text);
        boolean hover = kit.hover(x, y, w, Kit.CONTROL);
        kit.box(x, y, w, Kit.CONTROL, Theme.desk, options.bad ? Theme.error : id.equals(focus) ? Theme.accent : hover ? Theme.strongLine : Theme.line);
        box.setX(x + 4);
        box.setY(y + 4);
        box.setWidth(Math.max(8, w - 8));
        box.setHeight(10);
        if (value.isEmpty() && !id.equals(focus) && !options.hint.isEmpty()) kit.text(options.hint, x + 4, y + 4, w - 8, Theme.soft);
        else {
            if (value.isEmpty() && !options.hint.isEmpty()) kit.text(options.hint, x + 6, y + 4, w - 10, Theme.strongLine);
            current.extractRenderState(kit.g(), kit.mx, kit.my, 0);
        }
        if (options.enter != null) enters.put(id, options.enter);
        kit.hit(id, x, y, w, Kit.CONTROL, click -> clicked(id, click), true);
    }

    private void clicked(String id, Kit.Click click) {
        AbstractWidget widget = widgets.get(id);
        if (widget == null) return;
        set(id);
        keyboard = false;
        widget.setFocused(true);
        if (widget instanceof EditBox box) {
            if (click.button() == 1) { box.setValue(""); return; }
            box.mouseClicked(new MouseButtonEvent(Math.max(box.getX(), Math.min(box.getX() + box.getWidth() - 1, click.x())), box.getY() + 2, new MouseButtonInfo(0, 0)), false);
            if (click.twice()) {
                box.moveCursorToStart(false);
                box.moveCursorToEnd(true);
            }
            int origin = box.getCursorPosition();
            kit.capture((px, py) -> {
                box.setHighlightPos(origin);
                box.mouseClicked(new MouseButtonEvent(Math.max(box.getX(), Math.min(box.getX() + box.getWidth() - 1, px)), box.getY() + 2, new MouseButtonInfo(0, 0)), false);
                box.setHighlightPos(origin);
            });
        }
    }

    void set(String id) {
        if (focus.equals(id)) return;
        AbstractWidget previous = widgets.get(focus);
        if (previous != null) previous.setFocused(false);
        focus = id;
        AbstractWidget next = widgets.get(id);
        if (next != null) next.setFocused(true);
    }

    void select(String id) {
        set(id);
        // box doesnt exist untill its drawn, hold the id till then
        if (!widgets.containsKey(id)) pending = id;
        if (widgets.get(id) instanceof EditBox box) {
            boolean added = syncing.add(id);
            try {
                box.moveCursorToStart(false);
                box.moveCursorToEnd(true);
            } finally { if (added) syncing.remove(id); }
        }
    }

    void start(String id, boolean all) {
        widgets.remove(id);
        set(id);
        pending = all ? id : "";
        toEnd = all ? "" : id;
    }

    void blur() { set(""); keyboard = false; }
    String id() { return focus; }
    boolean has(String id) { return widgets.containsKey(id); }
    boolean typing() { return widgets.containsKey(focus); }

    boolean type(CharacterEvent event) {
        AbstractWidget widget = widgets.get(focus);
        return widget != null && widget.charTyped(event);
    }

    boolean key(int key, int scan, int modifiers) {
        AbstractWidget widget = widgets.get(focus);
        if (key == GLFW.GLFW_KEY_ESCAPE) { blur(); return true; }
        if ((key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) && widget instanceof EditBox) {
            Runnable enter = enters.get(focus);
            if (enter != null) enter.run();
            else blur();
            return true;
        }
        if (widget.keyPressed(new KeyEvent(key, scan, modifiers))) return true;
        boolean command = (modifiers & (GLFW.GLFW_MOD_CONTROL | GLFW.GLFW_MOD_ALT | GLFW.GLFW_MOD_SUPER)) != 0;
        boolean special = key >= GLFW.GLFW_KEY_F1 && key <= GLFW.GLFW_KEY_F25;
        boolean vertical = key == GLFW.GLFW_KEY_UP || key == GLFW.GLFW_KEY_DOWN;
        return !command && !special && !vertical;
    }
}
