package com.craisinlord.gearbalancer.client;

import com.craisinlord.gearbalancer.Common;
import com.craisinlord.gearbalancer.client.ui.BalanceScreen;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.AlertScreen;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;

public final class MenuButton {
    private static final ResourceLocation ICON = new ResourceLocation(Common.ID, "textures/gui/sprites/icon.png");
    private static final int SIZE = 20;
    private static final int GAP = 4;

    private MenuButton() {
    }

    public static AbstractWidget pause(Screen screen, List<? extends GuiEventListener> children) {
        if (!(screen instanceof PauseScreen) || !ClientSettings.get().pause_menu_button) return null;
        AbstractWidget options = null;
        for (GuiEventListener child : children) {
            if (child instanceof AbstractWidget widget && widget.getMessage().getContents() instanceof TranslatableContents text && text.getKey().equals("menu.options")) options = widget;
        }
        if (options == null) return null;
        boolean view = SyncClient.canView();
        Button button = new Button(0, 0, SIZE, SIZE, Component.translatable("gear_balancer.title"),
                pressed -> Minecraft.getInstance().setScreen(new BalanceScreen(screen)), narration -> narration.get()) {
            @Override
            public void renderString(GuiGraphics graphics, Font font, int color) {
                graphics.blit(ICON, getX() + (SIZE - 16) / 2, getY() + (SIZE - 16) / 2, 0, 0, 16, 16, 16, 16);
            }
        };
        int y = options.getY() + (options.getHeight() - SIZE) / 2;
        button.setPosition(options.getX() - GAP - SIZE, y);
        if (overlaps(button, children)) {
            int right = options.getX() + options.getWidth();
            for (GuiEventListener child : children) {
                if (child instanceof AbstractWidget widget && widget.visible && widget.getY() < y + SIZE
                        && widget.getY() + widget.getHeight() > y) right = Math.max(right, widget.getX() + widget.getWidth());
            }
            button.setPosition(right + GAP, y);
        }
        MutableComponent tip = Component.translatable("gear_balancer.title").withStyle(ChatFormatting.YELLOW).append("\n").append(Component.translatable("gear_balancer.menu.tooltip").withStyle(ChatFormatting.WHITE));
        if (!view) tip.append("\n").append(Component.translatable("gear_balancer.view.off").withStyle(ChatFormatting.RED));
        button.setTooltip(Tooltip.create(tip));
        button.active = view;
        return button;
    }

    public static Screen config(Screen parent) {
        Minecraft game = Minecraft.getInstance();
        Component title = Component.translatable("gear_balancer.title");
        if (game.level == null) return new AlertScreen(() -> game.setScreen(parent), title, Component.translatable("gear_balancer.menu.world"));
        if (!SyncClient.canView()) return new AlertScreen(() -> game.setScreen(parent), title, Component.translatable("gear_balancer.view.off"));
        return new BalanceScreen(parent);
    }

    private static boolean overlaps(AbstractWidget button, List<? extends GuiEventListener> children) {
        for (GuiEventListener child : children) {
            if (child instanceof AbstractWidget widget && widget.visible && widget.getX() < button.getX() + button.getWidth()
                    && widget.getX() + widget.getWidth() > button.getX() && widget.getY() < button.getY() + button.getHeight()
                    && widget.getY() + widget.getHeight() > button.getY()) return true;
        }
        return false;
    }
}
