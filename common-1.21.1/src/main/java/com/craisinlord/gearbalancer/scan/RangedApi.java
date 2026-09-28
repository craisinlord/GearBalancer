package com.craisinlord.gearbalancer.scan;

import com.craisinlord.gearbalancer.core.Bows;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemAttributeModifiers;

final class RangedApi {
    static final Set<String> PLAIN = Set.of("getRepairIngredientSupplier");
    private static final Set<String> CUSTOM = Set.of("net.fabric_extras.ranged_weapon.api.CustomBow", "net.fabric_extras.ranged_weapon.api.CustomCrossbow",
            "net.rpg_foundation.ranged_weapon.api.CustomBow", "net.rpg_foundation.ranged_weapon.api.CustomCrossbow");
    private static final ResourceLocation PROPERTIES = ResourceLocation.fromNamespaceAndPath("ranged_weapon", "properties");
    private static final String DAMAGE = "ranged_weapon:damage";
    private static final String HASTE = "ranged_weapon:haste";

    private RangedApi() {
    }

    static boolean custom(Class<?> type) {
        return CUSTOM.contains(type.getName());
    }

    static Map<String, Double> read(Item item) {
        DataComponentType<?> type = BuiltInRegistries.DATA_COMPONENT_TYPE.get(PROPERTIES);
        if (type == null) return null;
        ItemStack stack = new ItemStack(item);
        Object properties = stack.get(type);
        if (properties == null) return null;
        int pull;
        Object fixed;
        try {
            if (!(properties.getClass().getMethod("pull_time").invoke(properties) instanceof Integer ticks) || ticks < 1) return Map.of();
            pull = ticks;
            fixed = properties.getClass().getMethod("damage").invoke(properties);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError broken) {
            return Map.of();
        }
        List<Double> add = new ArrayList<>();
        List<Double> base = new ArrayList<>();
        List<Double> total = new ArrayList<>();
        for (ItemAttributeModifiers.Entry each : stack.getOrDefault(DataComponents.ATTRIBUTE_MODIFIERS, ItemAttributeModifiers.EMPTY).modifiers()) {
            if (!each.slot().test(EquipmentSlot.MAINHAND)) continue;
            ResourceLocation id = BuiltInRegistries.ATTRIBUTE.getKey(each.attribute().value());
            String key = id == null ? "" : id.toString();
            if (key.equals(HASTE)) return Map.of();
            if (!key.equals(DAMAGE)) continue;
            AttributeModifier modifier = each.modifier();
            switch (modifier.operation()) {
                case ADD_VALUE -> add.add(modifier.amount());
                case ADD_MULTIPLIED_BASE -> base.add(modifier.amount());
                case ADD_MULTIPLIED_TOTAL -> total.add(modifier.amount());
            }
        }
        double damage = Bows.attribute(0, add, base, total);
        if (!(damage > 0)) return null;
        boolean crossbow = item instanceof CrossbowItem;
        double baseline = fixed instanceof Optional<?> given && given.orElse(null) instanceof Float value
                ? value : crossbow ? Bows.API_CROSSBOW_DAMAGE : Bows.API_BOW_DAMAGE;
        double speed = Bows.apiSpeed(crossbow, damage, baseline);
        if (!(speed > 0)) return Map.of();
        return crossbow ? Bows.crossbowSpeed(speed, Bows.apiCharge(pull), 1, 0) : Bows.bowSpeed(speed, pull);
    }
}
