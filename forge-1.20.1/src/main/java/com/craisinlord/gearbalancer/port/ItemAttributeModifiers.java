package com.craisinlord.gearbalancer.port;

import com.google.common.collect.Multimap;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.item.ItemStack;

public record ItemAttributeModifiers(List<Entry> modifiers) {
    public static final ItemAttributeModifiers EMPTY = new ItemAttributeModifiers(List.of());
    private static final String TAG = "AttributeModifiers";

    public record Entry(Attribute attribute, AttributeModifier modifier, EquipmentSlot slot) { }

    public static ItemAttributeModifiers of(Function<EquipmentSlot, Multimap<Attribute, AttributeModifier>> read) {
        List<Entry> out = new ArrayList<>();
        for (EquipmentSlot slot : EquipmentSlot.values()) read.apply(slot).forEach((attribute, modifier) -> out.add(new Entry(attribute, modifier, slot)));
        return new ItemAttributeModifiers(List.copyOf(out));
    }

    public static ItemAttributeModifiers finals(ItemStack stack) {
        return of(stack::getAttributeModifiers);
    }

    public static ItemAttributeModifiers base(ItemStack stack) {
        if (!stack.hasTag() || !stack.getTag().contains(TAG, Tag.TAG_LIST)) return of(slot -> stack.getItem().getAttributeModifiers(slot, stack));
        List<Entry> out = new ArrayList<>();
        ListTag list = stack.getTag().getList(TAG, Tag.TAG_COMPOUND);
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            for (int index = 0; index < list.size(); index++) {
                CompoundTag tag = list.getCompound(index);
                if (tag.contains("Slot", Tag.TAG_STRING) && !tag.getString("Slot").equals(slot.getName())) continue;
                Optional<Attribute> attribute = BuiltInRegistries.ATTRIBUTE.getOptional(ResourceLocation.tryParse(tag.getString("AttributeName")));
                AttributeModifier modifier = AttributeModifier.load(tag);
                if (attribute.isEmpty() || modifier == null) continue;
                UUID id = modifier.getId();
                if (id.getLeastSignificantBits() != 0L && id.getMostSignificantBits() != 0L) out.add(new Entry(attribute.get(), modifier, slot));
            }
        }
        return new ItemAttributeModifiers(List.copyOf(out));
    }

    public static boolean shown(ItemStack stack) {
        return !stack.hasTag() || (stack.getTag().getInt("HideFlags") & ItemStack.TooltipPart.MODIFIERS.getMask()) == 0;
    }
}
