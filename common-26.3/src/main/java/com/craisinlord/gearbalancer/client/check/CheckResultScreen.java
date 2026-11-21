package com.craisinlord.gearbalancer.client.check;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

public final class CheckResultScreen extends Screen {
    private final Component message;

    CheckResultScreen(Component message) {
        super(Component.translatable("gear_balancer.check.title"));
        this.message = message;
    }

    @Override
    protected void init() {
        addRenderableWidget(Button.builder(Component.translatable("gear_balancer.ok"), button -> onClose()).bounds(width / 2 - 60, height / 2 + 30, 120, 20).build());
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(graphics, mouseX, mouseY, partialTick);
        graphics.centeredText(font, title, width / 2, height / 2 - 40, 0xFFFFFFFF);
        int y = height / 2 - 20;
        for (FormattedCharSequence line : font.split(message, 300)) {
            graphics.centeredText(font, line, width / 2, y, 0xFFC0C0C0);
            y += 12;
        }
    }

    @Override
    public void onClose() {
        minecraft.gui.setScreen(new TitleScreen());
    }
}
