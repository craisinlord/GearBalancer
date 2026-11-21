package com.craisinlord.gearbalancer.fabric.mixin;

import com.craisinlord.gearbalancer.rules.ToolRules;
import com.craisinlord.gearbalancer.rules.WorldRules;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(Player.class)
public abstract class PlayerMixin {
    @ModifyReturnValue(method = "getDestroySpeed(Lnet/minecraft/world/level/block/state/BlockState;)F", at = @At("RETURN"))
    private float gearBalancer$breakSpeed(float speed, BlockState state) {
        return WorldRules.breakSpeed(state, ToolRules.speed((Player) (Object) this, state, speed));
    }

    @ModifyReturnValue(method = "hasCorrectToolForDrops(Lnet/minecraft/world/level/block/state/BlockState;)Z", at = @At("RETURN"))
    private boolean gearBalancer$harvest(boolean can, BlockState state) {
        return ToolRules.harvest((Player) (Object) this, state, can);
    }
}
