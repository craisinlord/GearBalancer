package com.craisinlord.gearbalancer.fabric.mixin;

import com.craisinlord.gearbalancer.rules.ProjectileRules;
import net.minecraft.world.entity.projectile.arrow.ThrownTrident;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

@Mixin(ThrownTrident.class)
public abstract class ThrownTridentMixin {
    // vanilla hardcodes 8 dmg here. require 0 so if mojang moves it we just no-op
    @ModifyConstant(method = "onHitEntity", constant = @Constant(floatValue = 8.0F), require = 0)
    private float gearBalancer$thrown(float damage) {
        return ProjectileRules.thrown(((ThrownTrident) (Object) this).getWeaponItem());
    }
}
