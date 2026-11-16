package com.craisinlord.gearbalancer.fabric;

import com.craisinlord.gearbalancer.core.StatLine;
import com.craisinlord.gearbalancer.rules.Hooks;
import com.craisinlord.gearbalancer.rules.RuleEngine;
import com.craisinlord.gearbalancer.scan.Reader;
import io.wispforest.accessories.api.AccessoriesAPI;
import io.wispforest.accessories.api.AccessoriesCapability;
import io.wispforest.accessories.api.AccessoriesContainer;
import io.wispforest.accessories.api.attributes.AccessoryAttributeBuilder;
import io.wispforest.accessories.api.events.AdjustAttributeModifierCallback;
import io.wispforest.accessories.api.slot.SlotEntryReference;
import io.wispforest.accessories.api.slot.SlotReference;
import io.wispforest.accessories.api.slot.SlotType;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.item.ItemStack;

final class AccessoriesCompat {
    private AccessoriesCompat() {
    }

    static void read(ItemStack stack, LivingEntity wearer, List<StatLine> out) {
        boolean first = true;
        for (SlotType type : AccessoriesAPI.getStackSlotTypes(wearer, stack)) {
            String slot = type.name();
            int before = out.size();
            AccessoriesAPI.getAttributeModifiers(stack, wearer, slot, 0).getAttributeModifiers(false).forEach((attribute, modifier) -> out.add(Reader.line("curio:" + slot, attribute, modifier)));
            if (out.size() == before && first) out.add(new StatLine("curio:" + slot, "curio", StatLine.Op.ADD, 0, "gear_balancer:slot"));
            first = false;
        }
    }

    static boolean wear(LivingEntity wearer, String slot, ItemStack stack) {
        AccessoriesCapability capability = AccessoriesCapability.get(wearer);
        AccessoriesContainer container = capability == null ? null : capability.getContainers().get(slot);
        if (container == null || container.getSize() < 1) return false;
        container.getAccessories().setItem(0, stack);
        return true;
    }

    static void clear(LivingEntity wearer) {
        AccessoriesCapability capability = AccessoriesCapability.get(wearer);
        if (capability == null) return;
        for (AccessoriesContainer container : capability.getContainers().values()) {
            Container stacks = container.getAccessories();
            for (int index = 0; index < stacks.getContainerSize(); index++) if (!stacks.getItem(index).isEmpty()) stacks.setItem(index, ItemStack.EMPTY);
        }
    }

    static void refresh(ServerPlayer player, boolean add) {
        AccessoriesCapability capability = AccessoriesCapability.get(player);
        if (capability == null) return;
        for (SlotEntryReference entry : capability.getAllEquipped()) {
            AccessoriesAPI.getAttributeModifiers(entry.stack(), entry.reference()).getAttributeModifiers(false).forEach((attribute, modifier) -> RuleEngine.refit(player, attribute, modifier, add));
        }
        if (add) RuleEngine.capHealth(player);
    }

    static void listen() {
        AdjustAttributeModifierCallback.EVENT.register(AccessoriesCompat::modify);
    }

    private static void modify(ItemStack stack, SlotReference reference, AccessoryAttributeBuilder builder) {
        if (!Hooks.on(Hooks.Kind.CURIOS) || !RuleEngine.curioRules(stack.getItem())) return;
        String slot = reference.slotName();
        List<StatLine> lines = new ArrayList<>();
        builder.getAttributeModifiers(false).forEach((attribute, modifier) -> lines.add(Reader.line("curio:" + slot, attribute, modifier)));
        List<StatLine> out = RuleEngine.modifyCurio(stack, slot, lines);
        if (out == null) return;
        builder.exclusiveAttributes().forEach((attribute, byId) -> List.copyOf(byId.keySet()).forEach(id -> builder.removeExclusive(attribute, id)));
        builder.stackedAttributes().forEach((attribute, data) -> builder.removeStacks(attribute, data.modifier().id()));
        for (StatLine line : out) {
            Holder<Attribute> attribute = RuleEngine.holder(line.attribute());
            if (attribute != null) builder.addExclusive(attribute, new AttributeModifier(ResourceLocation.parse(line.modifierId()), line.amount(), RuleEngine.operation(line.op())));
        }
    }
}
