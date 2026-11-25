package com.craisinlord.gearbalancer.client.ui;

abstract class Popup {
    int x;
    int y;
    int w;
    int h;

    abstract void layout(Kit kit);
    abstract void render(Kit kit);
    boolean shade() { return false; }
    boolean key(int key, int modifiers) { return false; }
    void closed() { }
    String field() { return ""; }

    void near(Kit kit, int anchorX, int anchorY, int anchorH, int width, int height) {
        w = Math.min(width, kit.width - 8);
        h = Math.min(height, kit.height - 8);
        x = Math.max(4, Math.min(kit.width - w - 4, anchorX));
        int below = kit.height - 4 - (anchorY + anchorH + 2);
        int above = anchorY - 6;
        if (h <= below || below >= above) {
            y = anchorY + anchorH + 2;
            if (h > below) y = Math.max(4, kit.height - 4 - h);
        } else y = Math.max(4, anchorY - 2 - h);
    }

    void center(Kit kit, int width, int height) {
        w = Math.min(width, kit.width - 16);
        h = Math.min(height, kit.height - 16);
        x = (kit.width - w) / 2;
        y = (kit.height - h) / 2;
    }

    int primary(Kit kit, String label, boolean enabled, Runnable action) {
        int size = kit.controls.buttonWidth(label);
        kit.controls.button(x + w - size - 8, y + h - 22, size, Kit.CONTROL, label, Controls.PRIMARY, enabled, "", action);
        return size;
    }

    int buttons(Kit kit, BalanceScreen screen, String label, boolean enabled, Runnable action) {
        int size = primary(kit, label, enabled, action);
        String cancel = Words.t("cancel");
        int other = kit.controls.buttonWidth(cancel);
        kit.controls.button(x + w - size - other - 12, y + h - 22, other, Kit.CONTROL, cancel, Controls.NORMAL, true, "", () -> screen.closePopup(this));
        return size + other;
    }
}
