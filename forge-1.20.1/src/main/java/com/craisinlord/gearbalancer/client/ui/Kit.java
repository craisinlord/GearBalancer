package com.craisinlord.gearbalancer.client.ui;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.DoubleConsumer;
import java.util.function.IntConsumer;
import java.util.function.Predicate;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import org.lwjgl.glfw.GLFW;

final class Kit {
    static final int CONTROL = 16;

    interface Action { void run(Click click); }
    interface Capture { void move(int x, int y); default void release(int x, int y) { } }
    record Click(int button, boolean twice, boolean shift, boolean control, int x, int y) { }
    private record Hit(int layer, String id, int x, int y, int w, int h, Action action, boolean focusable) { }
    private record Zone(int layer, int x, int y, int w, int h, String id, int maximum) { }
    private record Wheel(int layer, int x, int y, int w, int h, DoubleConsumer action) { }
    private record Cut(String value, int width) { }
    private static final int CACHE = 8192;

    private final Font font = Minecraft.getInstance().font;
    private final int dots = font.width("...");
    private final Map<String, Integer> widths = new HashMap<>();
    private final Map<Cut, String> cuts = new HashMap<>();
    private final Deque<int[]> clips = new ArrayDeque<>();
    private final Map<String, Integer> scrolls = new HashMap<>();
    private final Map<String, Integer> autoIds = new HashMap<>();
    private List<Hit> hits = new ArrayList<>();
    private List<Zone> zones = new ArrayList<>();
    private List<Wheel> wheels = new ArrayList<>();
    private List<Hit> liveHits = new ArrayList<>();
    private List<Zone> liveZones = new ArrayList<>();
    private List<Wheel> liveWheels = new ArrayList<>();
    private GuiGraphics g;
    private int frame;
    private int layer;
    private int topLayer;
    private int nextTop;
    private float pose = 1.0F;
    private String tooltip = "";
    private Capture capture;
    private long lastClick;
    private String lastClickId = "";
    private Click lastPress = new Click(0, false, false, false, 0, 0);
    private int lastX = Integer.MIN_VALUE;
    private int lastY = Integer.MIN_VALUE;
    private boolean pointed;
    int mx;
    int my;
    int width;
    int height;

    final Focus focus = new Focus(this);
    final Controls controls = new Controls(this);

    Font font() { return font; }
    GuiGraphics g() { return g; }
    int frame() { return frame; }

    void begin(GuiGraphics graphics, int mouseX, int mouseY, int width, int height, float pose) {
        g = graphics;
        pointed = mouseX != lastX || mouseY != lastY;
        lastX = mouseX;
        lastY = mouseY;
        mx = mouseX;
        my = mouseY;
        this.width = width;
        this.height = height;
        this.pose = pose;
        frame++;
        hits.clear();
        zones.clear();
        wheels.clear();
        clips.clear();
        autoIds.clear();
        focus.begin();
        tooltip = "";
        layer = 0;
        nextTop = 0;
    }

    void end() {
        g.flush();
        topLayer = nextTop;
        List<Hit> oldHits = liveHits;
        liveHits = hits;
        hits = oldHits;
        List<Zone> oldZones = liveZones;
        liveZones = zones;
        zones = oldZones;
        List<Wheel> oldWheels = liveWheels;
        liveWheels = wheels;
        wheels = oldWheels;
        focus.prune(frame);
        String id = focus.id();
        if (!id.isEmpty() && focus.keyboard && liveHits.stream().noneMatch(hit -> hit.id().equals(id)) && !focus.has(id)) focus.set("");
        if (focus.keyboard && !focus.id().isEmpty()) for (Hit hit : liveHits) if (hit.id().equals(focus.id()) && hit.layer() == topLayer) {
            push(Math.min(1500, overlayZ()));
            outline(hit.x() - 1, hit.y() - 1, hit.w() + 2, hit.h() + 2, Theme.strong);
            pop();
            break;
        }
        if (!tooltip.isEmpty() && capture == null) drawTooltip();
    }

    void layer(int value) {
        layer = value;
        nextTop = Math.max(nextTop, value);
        g.flush();
    }

    private int overlayZ() { return Math.min(2000, (int) (9500.0F / pose) - 200); }

    void push(int z) {
        g.flush();
        g.pose().pushPose();
        g.pose().translate(0.0F, 0.0F, z);
    }

    void pop() {
        g.flush();
        g.pose().popPose();
    }

    private boolean live() { return layer >= topLayer; }

    void clip(int x, int y, int w, int h) {
        int left = x;
        int top = y;
        int right = x + Math.max(0, w);
        int bottom = y + Math.max(0, h);
        int[] outer = clips.peek();
        if (outer != null) {
            left = Math.max(left, outer[0]);
            top = Math.max(top, outer[1]);
            right = Math.max(left, Math.min(right, outer[2]));
            bottom = Math.max(top, Math.min(bottom, outer[3]));
        }
        clips.push(new int[]{left, top, right, bottom});
        g.flush();
        g.enableScissor((int) Math.floor(left * pose), (int) Math.floor(top * pose), (int) Math.ceil(right * pose), (int) Math.ceil(bottom * pose));
    }

    void unclip() {
        g.flush();
        clips.pop();
        g.disableScissor();
    }

    boolean visible(int y, int h) {
        int[] clip = clips.peek();
        return clip == null || y + h > clip[1] && y < clip[3];
    }

    private boolean clipped(int x, int y) {
        int[] clip = clips.peek();
        return clip != null && (x < clip[0] || x >= clip[2] || y < clip[1] || y >= clip[3]);
    }

    boolean hover(int x, int y, int w, int h) {
        return live() && capture == null && inside(x, y, w, h, mx, my) && !clipped(mx, my);
    }

    boolean pointed(int x, int y, int w, int h) { return pointed && hover(x, y, w, h); }

    static boolean inside(int x, int y, int w, int h, double px, double py) { return px >= x && px < x + w && py >= y && py < y + h; }

    String autoId(String base) {
        int count = autoIds.merge(base, 1, Integer::sum);
        return layer + ":" + base + "#" + count;
    }

    void hit(int x, int y, int w, int h, Action action) { hit(autoId("hit"), x, y, w, h, action, false); }

    void press(int x, int y, int w, int h, Runnable action) {
        hit(autoId("press"), x, y, w, h, click -> { if (click.button() == 0) Sounds.action(action); }, true);
    }

    void block(int x, int y, int w, int h) { hit(autoId("block"), x, y, w, h, click -> { }, false); }

    void hit(String id, int x, int y, int w, int h, Action action, boolean focusable) {
        int[] clip = clips.peek();
        int left = x;
        int top = y;
        int right = x + w;
        int bottom = y + h;
        if (clip != null) {
            left = Math.max(left, clip[0]);
            top = Math.max(top, clip[1]);
            right = Math.min(right, clip[2]);
            bottom = Math.min(bottom, clip[3]);
        }
        if (right <= left || bottom <= top) return;
        hits.add(new Hit(layer, id, left, top, right - left, bottom - top, action, focusable));
    }

    void capture(Capture value) { capture = value; }
    boolean captured() { return capture != null; }

    void fill(int x, int y, int w, int h, int color) { g.fill(x, y, x + w, y + h, color); }

    void outline(int x, int y, int w, int h, int color) {
        g.fill(x, y, x + w, y + 1, color);
        g.fill(x, y + h - 1, x + w, y + h, color);
        g.fill(x, y + 1, x + 1, y + h - 1, color);
        g.fill(x + w - 1, y + 1, x + w, y + h - 1, color);
    }

    void box(int x, int y, int w, int h, int fill, int border) {
        fill(x, y, w, h, fill);
        outline(x, y, w, h, border);
    }

    String trim(String value, int width) {
        if (width <= 0) return "";
        return measure(value) <= width ? value : cut(value, width);
    }

    private String cut(String value, int width) {
        Cut key = new Cut(value, width);
        String done = cuts.get(key);
        if (done != null) return done;
        if (cuts.size() > CACHE) cuts.clear();
        done = width <= dots ? font.plainSubstrByWidth(value, width) : font.plainSubstrByWidth(value, width - dots) + "...";
        cuts.put(key, done);
        return done;
    }

    private int measure(String value) {
        Integer known = widths.get(value);
        if (known != null) return known;
        if (widths.size() > CACHE) widths.clear();
        int width = font.width(value);
        widths.put(value, width);
        return width;
    }

    int text(String value, int x, int y, int width, int color) {
        if (width <= 0) return 0;
        int full = measure(value);
        if (full <= width) {
            g.drawString(font, value, x, y, color, false);
            return full;
        }
        String shown = cut(value, width);
        g.drawString(font, shown, x, y, color, false);
        if (hover(x, y - 2, width, 12)) tooltip(value);
        return measure(shown);
    }

    int middle(String value, int x, int y, int width, int color) {
        return text(value, x + Math.max(6, (width - measure(value)) / 2), y, width - 12, color);
    }

    int right(String value, int x, int y, int color) {
        int w = measure(value);
        g.drawString(font, value, x - w, y, color, false);
        return w;
    }

    int width(String value) { return measure(value); }

    int wrap(String value, int x, int y, int width, int color) { return wrap(Component.literal(value), x, y, width, color, 11); }

    int wrap(Component value, int x, int y, int width, int color, int lineHeight) {
        for (FormattedCharSequence line : font.split(value, Math.max(10, width))) {
            if (visible(y, lineHeight)) g.drawString(font, line, x, y, color, false);
            y += lineHeight;
        }
        return y;
    }

    int wrapHeight(Component value, int width, int lineHeight) { return font.split(value, Math.max(10, width)).size() * lineHeight; }

    void tooltip(String value) { tooltip = value; }

    private void drawTooltip() {
        List<FormattedCharSequence> lines = font.split(Component.literal(tooltip), Math.min(220, Math.max(60, width - 20)));
        int w = lines.stream().mapToInt(font::width).max().orElse(0) + 8;
        int h = lines.size() * 10 + 5;
        int x = Math.max(2, Math.min(width - w - 2, mx + 8));
        int y = my + 12 + h > height ? my - h - 4 : my + 12;
        push(overlayZ());
        box(x, Math.max(2, y), w, h, Theme.panel, Theme.strongLine);
        for (int index = 0; index < lines.size(); index++) g.drawString(font, lines.get(index), x + 4, Math.max(2, y) + 3 + index * 10, Theme.text, false);
        pop();
    }

    void arrow(int x, int y, boolean down, int color) {
        if (down) for (int row = 0; row < 3; row++) fill(x + row, y + row, 5 - row * 2, 1, color);
        else for (int column = 0; column < 3; column++) fill(x + column + 1, y - 1 + column, 1, 5 - column * 2, color);
    }

    void scrollbar(int x, int y, int h, int total, int offset, int maximum, IntConsumer setter) {
        if (maximum <= 0 || h < 8) return;
        int thumb = Math.max(10, h * h / Math.max(h, total));
        int top = y + (h - thumb) * offset / Math.max(1, maximum);
        boolean hover = hover(x - 1, y, 5, h);
        fill(x, y, 3, h, Theme.section);
        fill(x, top, 3, thumb, hover || captured() ? Theme.muted : Theme.strongLine);
        hit(x - 2, y, 7, h, click -> {
            if (click.button() != 0) return;
            int grab = click.y() >= top && click.y() < top + thumb ? click.y() - top : thumb / 2;
            Capture drag = (px, py) -> setter.accept(Math.max(0, Math.min(maximum, Math.round((py - grab - y) * maximum / (float) Math.max(1, h - thumb)))));
            drag.move(click.x(), click.y());
            capture(drag);
        });
    }

    int scroll(String id, int x, int y, int w, int h, int content) {
        int maximum = Math.max(0, content - h);
        int offset = Math.max(0, Math.min(maximum, scrolls.getOrDefault(id, 0)));
        scrolls.put(id, offset);
        zones.add(new Zone(layer, x, y, w, h, id, maximum));
        scrollbar(x + w - 3, y, h, content, offset, maximum, value -> scrolls.put(id, value));
        return offset;
    }

    void scrollTo(String id, int value) { scrolls.put(id, Math.max(0, value)); }
    int scrollOf(String id) { return scrolls.getOrDefault(id, 0); }
    void wheel(int x, int y, int w, int h, DoubleConsumer action) { wheels.add(new Wheel(layer, x, y, w, h, action)); }

    boolean mouseDown(int x, int y, int button) {
        long now = System.currentTimeMillis();
        for (int index = liveHits.size() - 1; index >= 0; index--) {
            Hit hit = liveHits.get(index);
            if (hit.layer() < topLayer || !inside(hit.x(), hit.y(), hit.w(), hit.h(), x, y)) continue;
            boolean twice = now - lastClick < 300 && lastClickId.equals(hit.id()) && Math.abs(lastPress.x() - x) < 4 && Math.abs(lastPress.y() - y) < 4;
            lastClick = twice ? 0 : now;
            lastClickId = hit.id();
            Click click = new Click(button, twice, Screen.hasShiftDown(), Screen.hasControlDown(), x, y);
            lastPress = click;
            if (!focus.has(hit.id()) && button != 2) focus.blur();
            hit.action().run(click);
            return true;
        }
        focus.blur();
        return false;
    }

    void mouseMove(int x, int y) {
        mx = x;
        my = y;
        if (capture != null) capture.move(x, y);
    }

    void mouseUp(int x, int y) {
        if (capture == null) return;
        Capture ended = capture;
        capture = null;
        ended.release(x, y);
    }

    void cancel() { capture = null; }

    int[] spot(Predicate<String> match) {
        for (int index = liveHits.size() - 1; index >= 0; index--) {
            Hit hit = liveHits.get(index);
            if (hit.layer() >= topLayer && match.test(hit.id())) return new int[]{hit.x() + hit.w() / 2, hit.y() + hit.h() / 2};
        }
        return null;
    }

    boolean mouseWheel(int x, int y, double amount) {
        for (int index = liveWheels.size() - 1; index >= 0; index--) {
            Wheel wheel = liveWheels.get(index);
            if (wheel.layer() >= topLayer && inside(wheel.x(), wheel.y(), wheel.w(), wheel.h(), x, y)) {
                wheel.action().accept(amount);
                return true;
            }
        }
        for (int index = liveZones.size() - 1; index >= 0; index--) {
            Zone zone = liveZones.get(index);
            if (zone.layer() < topLayer || !inside(zone.x(), zone.y(), zone.w(), zone.h(), x, y) || zone.maximum() <= 0) continue;
            scrolls.put(zone.id(), Math.max(0, Math.min(zone.maximum(), scrolls.getOrDefault(zone.id(), 0) - (int) Math.round(amount * 20))));
            return true;
        }
        return false;
    }

    boolean key(int key, int scan, int modifiers) {
        if (key == GLFW.GLFW_KEY_TAB) {
            List<Hit> order = liveHits.stream().filter(hit -> hit.focusable() && hit.layer() >= topLayer).toList();
            if (order.isEmpty()) return true;
            int index = -1;
            for (int at = 0; at < order.size(); at++) if (order.get(at).id().equals(focus.id())) index = at;
            int step = (modifiers & GLFW.GLFW_MOD_SHIFT) != 0 ? -1 : 1;
            Hit next = order.get(Math.floorMod(index < 0 ? step > 0 ? 0 : order.size() - 1 : index + step, order.size()));
            focus.keyboard = true;
            if (focus.has(next.id())) focus.select(next.id());
            else focus.set(next.id());
            return true;
        }
        if (focus.typing()) return focus.key(key, scan, modifiers);
        String id = focus.id();
        if (!id.isEmpty() && (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER || key == GLFW.GLFW_KEY_SPACE)) {
            for (Hit hit : liveHits) if (hit.id().equals(id) && hit.layer() >= topLayer) {
                hit.action().run(new Click(0, false, false, false, hit.x() + hit.w() / 2, hit.y() + hit.h() / 2));
                return true;
            }
        }
        if (!id.isEmpty() && key == GLFW.GLFW_KEY_ESCAPE && focus.keyboard) { focus.blur(); return true; }
        return false;
    }
}
