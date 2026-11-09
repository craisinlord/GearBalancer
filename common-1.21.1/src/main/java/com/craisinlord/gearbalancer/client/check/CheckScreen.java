package com.craisinlord.gearbalancer.client.check;

import com.craisinlord.gearbalancer.client.ui.Theme;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

final class CheckScreen extends Screen {
    CheckScreen() {
        super(Component.translatable("gear_balancer.check.title"));
    }

    @Override
    protected void init() {
        addRenderableWidget(Button.builder(Component.translatable("gear_balancer.cancel"), button -> CheckRunner.cancel()).bounds(width / 2 - 60, height / 2 + 30, 120, 20).build());
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        graphics.drawCenteredString(font, title, width / 2, height / 2 - 30, 0xFFFFFF);
        int total = CheckRunner.total();
        int checked = CheckRunner.checked();
        Component progress = total == 0 ? Component.translatable("gear_balancer.check.starting") : Component.translatable("gear_balancer.check.progress", checked, total);
        graphics.drawCenteredString(font, progress, width / 2, height / 2 - 12, 0xC0C0C0);
        int size = 200;
        graphics.fill(width / 2 - size / 2, height / 2 + 4, width / 2 + size / 2, height / 2 + 10, 0xFF303030);
        if (total > 0) graphics.fill(width / 2 - size / 2, height / 2 + 4, width / 2 - size / 2 + size * checked / total, height / 2 + 10, Theme.accent);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public boolean shouldCloseOnEsc() {
        return false;
    }
}
