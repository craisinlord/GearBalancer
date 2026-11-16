package com.craisinlord.gearbalancer.fabric.mixin;

import com.craisinlord.gearbalancer.rules.Removal;
import java.util.function.Consumer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.LootTable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(LootTable.class)
public abstract class LootTableMixin {
    @ModifyVariable(method = "getRandomItemsRaw(Lnet/minecraft/world/level/storage/loot/LootContext;Ljava/util/function/Consumer;)V", at = @At("HEAD"), argsOnly = true)
    private Consumer<ItemStack> gearBalancer$removed(Consumer<ItemStack> output) {
        if (!Removal.anyRemoved()) return output;
        return stack -> {
            if (!Removal.removed(stack.getItem())) output.accept(stack);
        };
    }
}
