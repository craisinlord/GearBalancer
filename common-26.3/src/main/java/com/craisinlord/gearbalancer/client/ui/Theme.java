package com.craisinlord.gearbalancer.client.ui;

public final class Theme {
    public static final int window = 0xFF202124;
    public static final int desk = 0xFF141518;
    public static final int panel = 0xFF191A1D;
    public static final int text = 0xFFDBDEE1;
    public static final int muted = 0xFFB5BAC1;
    public static final int accent = 0xFF6FB7FF;
    public static final int error = 0xFFFA777C;
    public static final int warning = 0xFFFFC23A;
    public static final int good = 0xFF7BE08A;
    public static final int ink = 0xFF101010;
    public static final int shadow = 0xA8000000;
    public static final int button = mix(window, text, 0.05F);
    public static final int section = mix(window, text, 0.03F);
    public static final int hover = mix(window, text, 0.10F);
    public static final int selected = mix(window, accent, 0.22F);
    public static final int line = mix(window, text, 0.16F);
    public static final int strongLine = mix(window, text, 0.30F);
    public static final int strong = mix(text, 0xFFFFFFFF, 0.6F);
    public static final int soft = mix(muted, window, 0.12F);
    public static final int picked = mix(desk, accent, 0.12F);
    public static final int stripe = mix(desk, text, 0.02F);

    private Theme() {
    }

    public static int mix(int first, int second, float amount) {
        int r = Math.round(((first >> 16) & 255) * (1 - amount) + ((second >> 16) & 255) * amount);
        int g = Math.round(((first >> 8) & 255) * (1 - amount) + ((second >> 8) & 255) * amount);
        int b = Math.round((first & 255) * (1 - amount) + (second & 255) * amount);
        return first & 0xFF000000 | r << 16 | g << 8 | b;
    }

    public static int alpha(int color, int alpha) { return alpha << 24 | color & 0xFFFFFF; }
}
