package com.craisinlord.gearbalancer.scan;

import com.craisinlord.gearbalancer.Platform;
import com.craisinlord.gearbalancer.core.Bows;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Collection;
import java.util.Map;
import java.util.Set;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ProjectileWeaponItem;

public final class BowRead {
    private static final String ANTARCHY = "com.craisinlord.antarchy.";
    private static final String ULTIMATE_BOW = ANTARCHY + "content.item.ultimate.UltimateBowItem";
    private static final String ULTIMATE_CROSSBOW = ANTARCHY + "content.item.ultimate.UltimateCrossbowItem";
    private static final String PASTEL = "earth.terrarium.pastel.";
    private static final String PASTEL_BEDROCK_BOW = PASTEL + "items.tools.BedrockBowItem";
    private static final String PASTEL_CROSSBOW = PASTEL + "items.ArrowheadCrossbow";
    private static final float PASTEL_BEDROCK_BOW_SPEED = 1.3f;
    private static final String DRAGON_BOW = "com.iafenvoy.iceandfire.item.tool.DragonBowItem";
    private static final Set<String> DRAGON_PLAIN = Set.of("getAllSupportedProjectiles", "releaseUsing");
    private static final double DRAGONBONE_ARROW = 10;
    private static final Set<String> PLAIN = Set.of("isEnchantable", "getEnchantmentValue", "isValidRepairItem", "appendHoverText",
            "initializeClient", "isFoil", "isBarVisible", "getBarWidth", "getBarColor", "getName", "getDescriptionId",
            "shouldCauseReequipAnimation", "getDefaultProjectileRange");
    private static final Set<String> PASTEL_PLAIN = Set.of("getDefaultEnchantments", "getAllSupportedProjectiles",
            "getProjectileVelocityModifier", "getPullTimeModifier", "getDivergenceMod");
    private static final Set<String> SHARED = Set.of(BowItem.class.getName(), CrossbowItem.class.getName(), ProjectileWeaponItem.class.getName());
    private static final Set<String> OWN = Set.of("com.craisinlord.gearbalancer.", "net.fabricmc.", "net.neoforged.");
    private static volatile Boolean clear;

    private BowRead() {
    }

    public static Map<String, Double> read(Item item) {
        Class<?> type = item.getClass();
        String name = type.getName();
        if (name.equals(ULTIMATE_BOW)) {
            Double damage = setting(type, "ultimateBowAttackDamage");
            Double speed = setting(type, "ultimateBowDrawSpeedMultiplier");
            if (damage == null || speed == null || !(speed > 0)) return Map.of();
            return Bows.bow(damage, Bows.BOW_DRAW / speed);
        }
        if (name.equals(ULTIMATE_CROSSBOW)) {
            Double damage = setting(type, "ultimateCrossbowAttackDamage");
            Double speed = setting(type, "ultimateCrossbowChargeSpeedMultiplier");
            if (damage == null || speed == null || !(speed > 0)) return Map.of();
            return Bows.crossbow(damage, Math.max(1, Math.floor(Bows.CROSSBOW_DRAW / speed)), constant(type, "MAX_ARROWS", 16), constant(type, "FIRE_COOLDOWN_TICKS", 5));
        }
        Map<String, Double> known = BowMods.read(item, name);
        if (known != null) return known;
        if (!BowItem.class.isAssignableFrom(type) && !CrossbowItem.class.isAssignableFrom(type)) return Map.of();
        if (name.startsWith(PASTEL)) return pastel(item, type);
        if (name.equals(DRAGON_BOW) && plain(type, DRAGON_PLAIN)) {
            return Bows.withArrow(Bows.bowSpeed(Bows.BOW_SPEED, Bows.BOW_DRAW), DRAGONBONE_ARROW);
        }
        boolean vanilla = type == BowItem.class || type == CrossbowItem.class;
        if (!vanilla && !RangedApi.custom(type) && !plain(type, RangedApi.PLAIN)) return Map.of();
        Map<String, Double> api = RangedApi.read(item);
        if (api != null) return api;
        if (!vanilla && !clear()) return Map.of();
        if (BowItem.class.isAssignableFrom(type)) return Bows.bowSpeed(Bows.BOW_SPEED, Bows.BOW_DRAW);
        if (CrossbowItem.class.isAssignableFrom(type)) return Bows.crossbowSpeed(Bows.CROSSBOW_SPEED, Bows.CROSSBOW_DRAW, 1, 0);
        return Map.of();
    }

    private static Map<String, Double> pastel(Item item, Class<?> type) {
        if (type.getName().equals(PASTEL_BEDROCK_BOW) && plain(type, PASTEL_PLAIN)) {
            return Bows.bowSpeed((float) Bows.BOW_SPEED * PASTEL_BEDROCK_BOW_SPEED, Bows.BOW_DRAW);
        }
        if (!CrossbowItem.class.isAssignableFrom(type) || !plain(type, PASTEL_PLAIN)) return Map.of();
        try {
            Class<?> arrowhead = Class.forName(PASTEL_CROSSBOW, false, type.getClassLoader());
            if (!arrowhead.isInstance(item)) return Map.of();
            Object value = arrowhead.getMethod("getProjectileVelocityModifier", ItemStack.class).invoke(item, new ItemStack(item));
            if (!(value instanceof Float speed) || !(speed > 0)) return Map.of();
            return Bows.crossbowSpeed((float) Bows.CROSSBOW_SPEED * speed, Bows.CROSSBOW_DRAW, 1, 0);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError broken) {
            return Map.of();
        }
    }

    private static boolean plain(Class<?> type, Set<String> allowed) {
        for (Class<?> each = type; each != null; each = each.getSuperclass()) {
            if (each == BowItem.class || each == CrossbowItem.class) return true;
            if (each.getName().startsWith("net.minecraft.")) return false;
            for (Method method : each.getDeclaredMethods()) {
                int flags = method.getModifiers();
                if (Modifier.isStatic(flags) || Modifier.isPrivate(flags) || method.isSynthetic() || method.isBridge()) continue;
                String name = name(method.getName());
                if (!PLAIN.contains(name) && !allowed.contains(name)) return false;
            }
        }
        return false;
    }

    private static String name(String runtime) {
        Platform platform = Platform.get();
        return platform == null ? runtime : platform.methodName(runtime);
    }

    private static boolean clear() {
        Boolean known = clear;
        if (known == null) {
            known = findClear();
            clear = known;
        }
        return known;
    }

    private static boolean findClear() {
        try {
            Class<?> info = Class.forName("org.spongepowered.asm.mixin.transformer.ClassInfo");
            Method forName = info.getMethod("forName", String.class);
            Method applied = info.getMethod("getAppliedMixins");
            Method named = Class.forName("org.spongepowered.asm.mixin.extensibility.IMixinInfo").getMethod("getClassName");
            for (String shared : SHARED) {
                Object target = forName.invoke(null, shared.replace('.', '/'));
                if (target == null) return false;
                if (!(applied.invoke(target) instanceof Collection<?> mixins)) return false;
                for (Object mixin : mixins) {
                    if (!(named.invoke(mixin) instanceof String text) || OWN.stream().noneMatch(text::startsWith)) return false;
                }
            }
            return true;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError broken) {
            return false;
        }
    }

    private static Double setting(Class<?> item, String name) {
        try {
            Method method = Class.forName(ANTARCHY + "config.AntarchySettings", true, item.getClassLoader()).getMethod(name);
            Object value = method.invoke(null);
            return value instanceof Number number ? number.doubleValue() : null;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError broken) {
            return null;
        }
    }

    private static double constant(Class<?> item, String name, double fallback) {
        try {
            Field field = item.getDeclaredField(name);
            field.setAccessible(true);
            return field.getInt(null);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError broken) {
            return fallback;
        }
    }
}
