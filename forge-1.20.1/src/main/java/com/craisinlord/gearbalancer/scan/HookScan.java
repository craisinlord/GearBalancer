package com.craisinlord.gearbalancer.scan;

import com.craisinlord.gearbalancer.port.Srg;
import java.lang.reflect.Method;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

public final class HookScan {
    private record Hook(String mark, String method, Class<?>... parameters) {
    }

    private static final Hook[] HOOKS = {
            new Hook("hit_hook", Srg.method("m_7579_"), ItemStack.class, LivingEntity.class, LivingEntity.class),
            new Hook("attack_hook", "onLeftClickEntity", ItemStack.class, Player.class, Entity.class),
            new Hook("swing_hook", "onEntitySwing", ItemStack.class, LivingEntity.class),
            new Hook("use", Srg.method("m_7203_"), Level.class, Player.class, InteractionHand.class),
            new Hook("use", Srg.method("m_5551_"), ItemStack.class, Level.class, LivingEntity.class, int.class),
            new Hook("tick", Srg.method("m_6883_"), ItemStack.class, Level.class, Entity.class, int.class, boolean.class),
            new Hook("custom_durability", "getMaxDamage", ItemStack.class),
            new Hook("custom_attributes", Srg.method("m_7167_"), EquipmentSlot.class),
            new Hook("custom_attributes", "getAttributeModifiers", EquipmentSlot.class, ItemStack.class),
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
                marks.add("hooks_unread");
            } catch (Throwable broken) {
                marks.add("hooks_unread");
                return marks;
            }
        }
        return marks;
    }

    private static boolean isGame(Class<?> type) {
        String name = type.getName();
        return name.startsWith("net.minecraft.") || name.startsWith("net.minecraftforge.");
    }
}
