package com.craisinlord.gearbalancer.fabric;

import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemAttributeModifiers;

public final class FabricHooks {
    private FabricHooks() {
    }

    public static Object modifiers(ItemStack stack, Object value) {
        return value instanceof ItemAttributeModifiers modifiers ? FabricPlatform.modify(stack, modifiers) : value;
    }
}
