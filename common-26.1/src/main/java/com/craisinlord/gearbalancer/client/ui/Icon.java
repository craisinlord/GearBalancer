package com.craisinlord.gearbalancer.client.ui;

import com.craisinlord.gearbalancer.Common;
import com.craisinlord.gearbalancer.core.Once;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.item.ItemStack;

final class Icon {
    private static final Once BROKEN = new Once();

    private Icon() {
    }

    private static void unknown(Kit kit, int x, int y, int size) {
        kit.outline(x + 1, y + 1, size - 2, size - 2, Theme.strongLine);
        if (size >= 9) kit.g().text(kit.font(), "?", x + (size - 5) / 2, y + (size - 8) / 2, Theme.soft, false);
    }

    static void drawStack(Kit kit, ItemStack stack, int x, int y, int size) {
        if (stack.isEmpty()) {
            unknown(kit, x, y, size);
            return;
        }
        GuiGraphicsExtractor g = kit.g();
        g.pose().pushMatrix();
        try {
            float scale = size / 16.0F;
            g.pose().translate(x, y);
            g.pose().scale(scale, scale);
            g.item(stack, 0, 0);
        } catch (RuntimeException broken) {
            if (BROKEN.first(stack.getItem().toString())) Common.LOGGER.warn("Could not draw {}", stack.getItem(), broken);
            unknown(kit, 0, 0, 16);
        } finally {
            g.pose().popMatrix();
        }
    }
}
