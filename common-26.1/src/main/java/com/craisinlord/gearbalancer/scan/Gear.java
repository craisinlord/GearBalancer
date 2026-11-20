package com.craisinlord.gearbalancer.scan;

import java.util.regex.Pattern;
import net.minecraft.core.HolderSet;
import net.minecraft.core.component.DataComponentGetter;
import net.minecraft.core.component.DataComponents;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.component.DamageResistant;
import net.minecraft.world.item.component.Tool;
import net.minecraft.world.item.enchantment.Repairable;
import net.minecraft.world.item.equipment.Equippable;

public final class Gear {
    private static final Pattern TOOL_PREFIX = Pattern.compile("^incorrect_for_");
    private static final Pattern TOOL_SUFFIX = Pattern.compile("_tools?$");
    private static final Pattern REPAIR_PREFIX = Pattern.compile("^repairs_");
    private static final Pattern REPAIR_SUFFIX = Pattern.compile("_(tool_materials|armor|tools)$");
    private Gear() {
    }

    public static boolean animalArmor(DataComponentGetter components) {
        Equippable equippable = components.get(DataComponents.EQUIPPABLE);
        return equippable != null && equippable.slot() == EquipmentSlot.BODY;
    }

    public static boolean armor(DataComponentGetter components) {
        Equippable equippable = components.get(DataComponents.EQUIPPABLE);
        return equippable != null && equippable.slot().isArmor() && equippable.assetId().isPresent() && components.get(DataComponents.GLIDER) == null;
    }

    public static boolean sword(DataComponentGetter components) {
        Tool tool = components.get(DataComponents.TOOL);
        return tool != null && !tool.canDestroyBlocksInCreative();
    }

    public static String slot(DataComponentGetter components) {
        Equippable equippable = components.get(DataComponents.EQUIPPABLE);
        return equippable == null ? "" : equippable.slot().getName();
    }

    public static boolean fire(DataComponentGetter components) {
        DamageResistant resistant = components.get(DataComponents.DAMAGE_RESISTANT);
        if (resistant == null) return false;
        HolderSet<DamageType> types = resistant.types();
        return types.unwrapKey().map(key -> key.equals(DamageTypeTags.IS_FIRE)).orElse(false) || types.stream().anyMatch(type -> type.is(DamageTypeTags.IS_FIRE));
    }

    public static String tier(DataComponentGetter components) {
        Tool tool = components.get(DataComponents.TOOL);
        if (tool != null) for (Tool.Rule rule : tool.rules()) {
            if (rule.correctForDrops().orElse(true)) continue;
            String path = rule.blocks().unwrapKey().map(key -> key.location().getPath()).orElse("");
            if (path.startsWith("incorrect_for_")) return TOOL_SUFFIX.matcher(TOOL_PREFIX.matcher(path).replaceFirst("")).replaceFirst("");
        }
        Equippable equippable = components.get(DataComponents.EQUIPPABLE);
        if (armor(components)) return equippable.assetId().map(key -> key.identifier().getPath()).orElse("");
        Repairable repairable = components.get(DataComponents.REPAIRABLE);
        if (repairable == null) return "";
        return repairable.items().unwrapKey().map(TagKey::location).map(id -> REPAIR_SUFFIX.matcher(REPAIR_PREFIX.matcher(id.getPath()).replaceFirst("")).replaceFirst("")).orElse("");
    }
}
