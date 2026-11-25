package com.craisinlord.gearbalancer.api;

import com.craisinlord.gearbalancer.rules.LinkRunner;
import java.util.function.ObjDoubleConsumer;
import java.util.function.ToDoubleFunction;
import net.minecraft.world.entity.LivingEntity;

public final class GearBalancerApi {
    private GearBalancerApi() {
    }

    public static void registerSource(String name, ToDoubleFunction<LivingEntity> source) {
        LinkRunner.SOURCES.put(name, source);
    }

    public static void registerTarget(String name, ObjDoubleConsumer<LivingEntity> target) {
        LinkRunner.TARGETS.put(name, target);
    }

    public static String inject(LivingEntity entity, String from, String to, double factor, boolean fromBase, int ticks) {
        return LinkRunner.inject(entity, from, to, factor, fromBase, ticks);
    }
}
