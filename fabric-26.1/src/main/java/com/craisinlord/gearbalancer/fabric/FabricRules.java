package com.craisinlord.gearbalancer.fabric;

import com.craisinlord.gearbalancer.rules.RuleEngine;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemAttributeModifiers;

public final class FabricRules {
    private FabricRules() {
    }

    public static ItemAttributeModifiers apply(ItemStack stack, ItemAttributeModifiers modifiers) {
        return RuleEngine.modify(stack, modifiers);
    }
}
