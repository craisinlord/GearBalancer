package com.craisinlord.gearbalancer.scan;

import java.lang.reflect.Method;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

public final class HookScan {
    private record Hook(String mark, boolean loader, String method, Class<?>... parameters) {
    }

    private static final Hook[] HOOKS = {
            new Hook("hit_hook", false, "hurtEnemy", ItemStack.class, LivingEntity.class, LivingEntity.class),
            new Hook("hit_hook", false, "postHurtEnemy", ItemStack.class, LivingEntity.class, LivingEntity.class),
            new Hook("damage_bonus", false, "getAttackDamageBonus", Entity.class, float.class, DamageSource.class),
            new Hook("attack_hook", true, "onLeftClickEntity", ItemStack.class, Player.class, Entity.class),
            new Hook("swing_hook", true, "onEntitySwing", ItemStack.class, LivingEntity.class, InteractionHand.class),
            new Hook("use", false, "use", Level.class, Player.class, InteractionHand.class),
            new Hook("use", false, "releaseUsing", ItemStack.class, Level.class, LivingEntity.class, int.class),
            new Hook("tick", false, "inventoryTick", ItemStack.class, ServerLevel.class, Entity.class, EquipmentSlot.class),
            new Hook("custom_durability", true, "getMaxDamage", ItemStack.class),
            new Hook("custom_attributes", true, "getDefaultAttributeModifiers", ItemStack.class),
    };

    private static final Map<Class<?>, Set<String>> CACHE = new ConcurrentHashMap<>();

    private HookScan() {
    }

    public static Set<String> marks(Item item) {
        return CACHE.computeIfAbsent(item.getClass(), HookScan::scan);
    }

    private static Set<String> scan(Class<?> type) {
        Set<String> marks = new TreeSet<>();
        for (Hook hook : HOOKS) {
            try {
                Method method = type.getMethod(hook.method(), hook.parameters());
                if (!isGame(method.getDeclaringClass())) marks.add(hook.mark());
            } catch (NoSuchMethodException missing) {
                if (!hook.loader()) marks.add("hooks_unread");
            } catch (Throwable broken) {
                marks.add("hooks_unread");
                return marks;
            }
        }
        return marks;
    }

    private static boolean isGame(Class<?> type) {
        String name = type.getName();
        return name.startsWith("net.minecraft.") || name.startsWith("net.neoforged.") || name.startsWith("net.fabricmc.");
    }
}
