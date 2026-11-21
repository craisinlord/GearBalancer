package com.craisinlord.gearbalancer.scan;

import com.craisinlord.gearbalancer.Common;
import com.craisinlord.gearbalancer.Platform;
import com.craisinlord.gearbalancer.core.Entry;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.attributes.DefaultAttributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SpawnEggItem;

public final class MobScan {
    private static final List<Holder<Attribute>> SHOWN = List.of(Attributes.MAX_HEALTH, Attributes.ATTACK_DAMAGE, Attributes.ARMOR, Attributes.ARMOR_TOUGHNESS, Attributes.MOVEMENT_SPEED,
            Attributes.KNOCKBACK_RESISTANCE, Attributes.FOLLOW_RANGE);

    private MobScan() {
    }

    @SuppressWarnings("unchecked")
    public static List<Entry> entries(Map<String, ItemStack> stacks) {
        List<Entry> out = new ArrayList<>();
        for (EntityType<?> type : BuiltInRegistries.ENTITY_TYPE) {
            try {
                if (type == EntityTypes.PLAYER || !DefaultAttributes.hasSupplier(type)) continue;
                AttributeSupplier supplier = DefaultAttributes.getSupplier((EntityType<? extends LivingEntity>) type);
                Identifier id = BuiltInRegistries.ENTITY_TYPE.getKey(type);
                Entry entry = new Entry();
                entry.id = id.toString();
                entry.mod = id.getNamespace();
                entry.name = type.getDescription().getString();
                entry.modName = Platform.get().modName(entry.mod);
                entry.itemClass = "entity";
                entry.kinds.add("mob");
                entry.tags.addAll(Reader.tags(type.builtInRegistryHolder()));
                for (Holder<Attribute> attribute : SHOWN) if (supplier.hasAttribute(attribute)) entry.plain.put(Reader.name(attribute), supplier.getBaseValue(attribute));
                SpawnEggItem.byId(type).ifPresent(egg -> stacks.put(entry.key(), new ItemStack(egg)));
                out.add(entry);
            } catch (RuntimeException broken) {
                Common.LOGGER.debug("Gear Balancer skipped mob {}", type, broken);
            }
        }
        return out;
    }
}
