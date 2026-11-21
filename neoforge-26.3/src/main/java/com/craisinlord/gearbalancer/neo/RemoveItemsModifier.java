package com.craisinlord.gearbalancer.neo;

import com.craisinlord.gearbalancer.rules.Removal;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import java.util.Optional;
import net.minecraft.core.Holder;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import net.neoforged.neoforge.common.loot.IGlobalLootModifier;
import net.neoforged.neoforge.common.loot.LootModifier;

public final class RemoveItemsModifier extends LootModifier {
    public static final MapCodec<RemoveItemsModifier> CODEC = RecordCodecBuilder.mapCodec(instance -> codecStart(instance).apply(instance, RemoveItemsModifier::new));

    public RemoveItemsModifier(Optional<Holder<LootItemCondition>> condition, int priority) {
        super(condition, priority);
    }

    @Override
    protected ObjectArrayList<ItemStack> doApply(ObjectArrayList<ItemStack> loot, LootContext context) {
        return filter(loot);
    }

    public static ObjectArrayList<ItemStack> filter(ObjectArrayList<ItemStack> loot) {
        if (Removal.anyRemoved()) loot.removeIf(stack -> Removal.removed(stack.getItem()));
        return loot;
    }

    @Override
    public MapCodec<? extends IGlobalLootModifier> codec() {
        return CODEC;
    }
}
