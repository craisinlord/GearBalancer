package com.craisinlord.gearbalancer.client.ui;

import com.craisinlord.gearbalancer.Common;
import com.craisinlord.gearbalancer.core.Once;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.item.ItemStack;

final class Icon {
    private static final Once BROKEN = new Once();

    private Icon() {
    }

    private static void unknown(Kit kit, int x, int y, int size) {
        kit.outline(x + 1, y + 1, size - 2, size - 2, Theme.strongLine);
        if (size >= 9) kit.g().drawString(kit.font(), "?", x + (size - 5) / 2, y + (size - 8) / 2, Theme.soft, false);
    }

    static void drawStack(Kit kit, ItemStack stack, int x, int y, int size) {
        if (stack.isEmpty()) {
            unknown(kit, x, y, size);
            return;
        }
        GuiGraphics g = kit.g();
        g.pose().pushPose();
        try {
            float scale = size / 16.0F;
            g.pose().translate(x, y, 150.0F - 150.0F * scale);
            g.pose().scale(scale, scale, scale);
            g.renderItem(stack, 0, 0);
        } catch (RuntimeException broken) {
            if (BROKEN.first(stack.getItem().toString())) Common.LOGGER.warn("Could not draw {}", stack.getItem(), broken);
            unknown(kit, 0, 0, 16);
        } finally {
            g.pose().popPose();
        }
    }
}
