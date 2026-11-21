package com.craisinlord.gearbalancer.scan;

import java.util.regex.Pattern;
import net.minecraft.core.HolderSet;
import net.minecraft.core.component.DataComponentGetter;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.component.Tool;
import net.minecraft.world.item.enchantment.Repairable;
import net.minecraft.world.item.equipment.Equippable;

public final class Gear {
    private static final Pattern TIER_PREFIX = Pattern.compile("^incorrect_for_");
    private static final Pattern TIER_SUFFIX = Pattern.compile("_tools?$");
    private static final Pattern REPAIRS = Pattern.compile("^repairs_");
    private static final Pattern MATERIALS = Pattern.compile("_(tool|armor)_materials$");
    private static final Pattern ARMOR = Pattern.compile("_armor$");

    private Gear() {
    }

    public static boolean animalArmor(DataComponentGetter components) {
        Equippable equippable = components.get(DataComponents.EQUIPPABLE);
        return equippable != null && equippable.slot() == EquipmentSlot.BODY;
    }

    public static boolean armor(DataComponentGetter components) {
        Equippable equippable = components.get(DataComponents.EQUIPPABLE);
        return equippable != null && equippable.slot().getType() == EquipmentSlot.Type.HUMANOID_ARMOR;
    }

    public static String slot(DataComponentGetter components) {
        Equippable equippable = components.get(DataComponents.EQUIPPABLE);
        return equippable == null ? "" : equippable.slot().getName();
    }

    public static boolean weapon(DataComponentGetter components) {
        return components.get(DataComponents.WEAPON) != null;
    }

    public static boolean tool(DataComponentGetter components) {
        return components.get(DataComponents.TOOL) != null;
    }

    public static boolean glider(DataComponentGetter components) {
        return components.get(DataComponents.GLIDER) != null;
    }

    public static boolean fireResistant(DataComponentGetter components) {
        return components.get(DataComponents.DAMAGE_RESISTANT) != null;
    }

    public static String tier(DataComponentGetter components) {
        Tool tool = components.get(DataComponents.TOOL);
        if (tool != null) {
            for (Tool.Rule rule : tool.rules()) {
                if (rule.correctForDrops().orElse(true)) continue;
                String path = tagPath(rule.blocks());
                if (path.startsWith("incorrect_for_")) return TIER_SUFFIX.matcher(TIER_PREFIX.matcher(path).replaceFirst("")).replaceFirst("");
            }
        }
        Equippable equippable = components.get(DataComponents.EQUIPPABLE);
        if (equippable != null && equippable.slot().getType() == EquipmentSlot.Type.HUMANOID_ARMOR && equippable.assetId().isPresent()) return equippable.assetId().get().identifier().getPath();
        Repairable repairable = components.get(DataComponents.REPAIRABLE);
        if (repairable != null) {
            String path = tagPath(repairable.items());
            if (!path.isEmpty()) return ARMOR.matcher(MATERIALS.matcher(REPAIRS.matcher(path).replaceFirst("")).replaceFirst("")).replaceFirst("");
        }
        return "";
    }

    private static String tagPath(HolderSet<?> set) {
        return set.unwrapKey().map(key -> key.location().getPath()).orElse("");
    }
}
