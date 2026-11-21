package com.craisinlord.gearbalancer.client.ui;

import java.util.function.Consumer;
import net.minecraft.network.chat.Component;
import com.mojang.blaze3d.platform.InputConstants;

final class Dialogs {
    private Dialogs() { }

    static final class Confirm extends Popup {
        private final BalanceScreen screen;
        private final String message;
        private final String yes;
        private final Runnable action;
        private final boolean cancels;

        Confirm(BalanceScreen screen, String message, String yes, boolean cancels, Runnable action) {
            this.screen = screen;
            this.message = message;
            this.yes = yes;
            this.cancels = cancels;
            this.action = action;
        }

        @Override
        boolean shade() { return true; }

        @Override
        void layout(Kit kit) { center(kit, 250, 44 + kit.wrapHeight(Component.literal(message), 232, 11)); }

        @Override
        void render(Kit kit) {
            kit.box(x, y, w, h, Theme.window, Theme.accent);
            kit.wrap(message, x + 9, y + 10, w - 18, Theme.text);
            if (cancels) buttons(kit, screen, yes, true, this::accept);
            else primary(kit, yes, true, this::accept);
        }

        void accept() {
            screen.closePopup(this);
            action.run();
        }

        @Override
        boolean key(int key, int modifiers) {
            if (key != InputConstants.KEY_RETURN && key != InputConstants.KEY_NUMPADENTER) return false;
            accept();
            return true;
        }
    }

    static final class Prompt extends Popup {
        private final BalanceScreen screen;
        private final String title;
        private final String note;
        private final Consumer<String> action;
        private String value;
        private int most = 240;
        private int wide = 260;

        Prompt(BalanceScreen screen, String title, String note, String value, Consumer<String> action) {
            this.screen = screen;
            this.title = title;
            this.note = note;
            this.value = value;
            this.action = action;
        }

        Prompt longer() {
            most = 8000;
            wide = 420;
            return this;
        }

        @Override
        String field() { return "prompt"; }

        @Override
        boolean shade() { return true; }

        @Override
        void layout(Kit kit) { center(kit, wide, 72 + kit.wrapHeight(Component.literal(note), wide - 18, 11)); }

        @Override
        void render(Kit kit) {
            kit.box(x, y, w, h, Theme.window, Theme.accent);
            kit.text(title, x + 9, y + 9, w - 18, Theme.strong);
            int end = kit.wrap(note, x + 9, y + 23, w - 18, Theme.soft);
            kit.focus.field(field(), x + 9, end + 2, w - 18, value, new Focus.Field().max(most).enter(this::accept), text -> value = text);
            buttons(kit, screen, Words.t("set"), !value.isBlank(), this::accept);
        }

        void accept() {
            screen.closePopup(this);
            action.accept(value.trim());
        }

        void type(String text) {
            value = text;
            accept();
        }
    }
}
