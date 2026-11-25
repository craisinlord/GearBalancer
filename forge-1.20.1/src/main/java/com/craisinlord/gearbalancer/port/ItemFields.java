package com.craisinlord.gearbalancer.port;

import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.Item;

public record ItemFields(int maxDamage, int maxStack, boolean fireResistant, FoodProperties food) {
    public static ItemFields of(Item item) {
        return new ItemFields(item.getMaxDamage(), item.getMaxStackSize(), item.isFireResistant(), item.getFoodProperties());
    }

    public void write(Item item) {
        Access.item(item, maxDamage, maxStack, food, fireResistant);
    }

    public static float saturation(FoodProperties food) {
        return food.getNutrition() * food.getSaturationModifier() * 2.0F;
    }
}
