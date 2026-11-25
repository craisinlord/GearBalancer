package com.craisinlord.gearbalancer.scan;

import com.craisinlord.gearbalancer.Common;
import com.craisinlord.gearbalancer.core.Guns;
import com.craisinlord.gearbalancer.core.Once;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

public final class GunRead {
    static final String TACZ = "com.tacz.guns.api.item.IGun";
    static final String POINT_BLANK = "com.vicmatskiv.pointblank.item.GunItem";
    private static final Map<Class<?>, String> KINDS = new ConcurrentHashMap<>();
    private static final Map<String, Method> METHODS = new ConcurrentHashMap<>();
    private static final Once LOGGED = new Once();

    private GunRead() {
    }

    public static Map<String, Double> read(Item item, ItemStack stack) {
        String kind = KINDS.computeIfAbsent(item.getClass(), GunRead::kind);
        if (kind.isEmpty()) return Map.of();
        try {
            return kind.equals(TACZ) ? tacz(item, stack) : pointBlank(item, stack);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError broken) {
            if (LOGGED.first(kind)) Common.LOGGER.warn("Gear Balancer: could not read guns of {}: {}", item.getClass().getName(), broken.toString());
            return Map.of();
        }
    }

    private static String kind(Class<?> type) {
        for (Class<?> at = type; at != null; at = at.getSuperclass()) {
            if (at.getName().equals(POINT_BLANK)) return POINT_BLANK;
            if (has(at, TACZ)) return TACZ;
        }
        return "";
    }

    private static boolean has(Class<?> type, String name) {
        for (Class<?> face : type.getInterfaces()) {
            if (face.getName().equals(name) || has(face, name)) return true;
        }
        return false;
    }

    private static Map<String, Double> tacz(Item item, ItemStack stack) throws ReflectiveOperationException {
        ClassLoader loader = item.getClass().getClassLoader();
        Object found = call(type(loader, "com.tacz.guns.api.TimelessAPI"), "getCommonGunIndex", call(item, "getGunId", stack));
        if (!(found instanceof Optional<?> index) || index.isEmpty()) return Map.of();
        Object data = call(index.get(), "getGunData");
        Object bullet = data == null ? null : call(data, "getBulletData");
        if (bullet == null) return Map.of();
        double multiplier = number(call(Class.forName("com.tacz.guns.config.sync.SyncConfig", true, loader).getField("DAMAGE_BASE_MULTIPLIER").get(null), "get"));
        double damage = number(call(type(loader, "com.tacz.guns.util.AttachmentDataUtils"), "getDamageWithAttachment", stack, data));
        Map<String, Double> out = new TreeMap<>();
        out.put(Guns.DAMAGE, multiplier == 0 ? 0 : damage / multiplier);
        out.put(Guns.MULTIPLIER, multiplier == 0 ? 1 : multiplier);
        out.put(Guns.PELLETS, Math.max(1, number(call(bullet, "getBulletAmount"))));
        out.put(Guns.FIXED, 1.0);
        if (call(item, "getFireMode", stack) instanceof Enum<?> mode && mode.name().equals("BURST")) {
            Object burst = call(data, "getBurstData");
            if (burst != null) out.put(Guns.BURST, number(call(burst, "getCount")));
        } else if (!Boolean.TRUE.equals(call(data, "hasHeatData"))) {
            int rpm = (int) number(call(item, "getRPM", stack));
            out.put(Guns.RPM, (double) rpm);
            out.put(Guns.PER_SECOND, Guns.tacz(rpm));
        }
        return out;
    }

    private static Map<String, Double> pointBlank(Item item, ItemStack stack) throws ReflectiveOperationException {
        ClassLoader loader = item.getClass().getClassLoader();
        if (call(item, "getExplosion") != null) return Map.of();
        Class<?> gun = type(loader, POINT_BLANK);
        Object mode = call(gun, "getFireModeInstance", stack);
        if (mode == null && call(item, "getMainFireModes") instanceof List<?> modes && !modes.isEmpty()) mode = modes.get(0);
        if (mode == null || projectile(item, mode)) return Map.of();
        double feature = number(call(type(loader, "com.vicmatskiv.pointblank.feature.DamageFeature"), "getHitScanDamageModifier", stack));
        double config = type(loader, "com.vicmatskiv.pointblank.Config").getField("hitscanDamageModifier").getDouble(null);
        Map<String, Double> out = new TreeMap<>();
        out.put(Guns.DAMAGE, number(call(mode, "getDamage")));
        out.put(Guns.MULTIPLIER, feature * config);
        out.put(Guns.PELLETS, Math.max(1, number(call(mode, "getPelletCount"))));
        out.put(Guns.EACH, 1.0);
        out.put(Guns.FIXED, 1.0);
        String type = call(mode, "getType") instanceof Enum<?> each ? each.name() : "";
        if (type.equals("BURST")) {
            out.put(Guns.BURST, number(call(item, "getBurstShots", stack, mode)));
        } else if (!type.equals("AUTOMATIC") || call(type(loader, "com.vicmatskiv.pointblank.feature.DynamicRpmFeature"), "getEnabled", stack) == null) {
            int rpm = (int) number(call(mode, "getRpm"));
            if (rpm == -1) rpm = (int) number(call(item, "getRpm"));
            if (rpm > 0) {
                out.put(Guns.RPM, (double) rpm);
                out.put(Guns.PER_SECOND, rpm / 60.0);
            }
        }
        return out;
    }

    private static boolean projectile(Item item, Object mode) throws ReflectiveOperationException {
        if (!Boolean.TRUE.equals(call(mode, "isUsingDefaultAmmoPool"))) {
            Object ammo = call(mode, "getAmmo");
            return ammo != null && Boolean.TRUE.equals(call(ammo, "isHasProjectile"));
        }
        if (!(call(item, "getCompatibleAmmo") instanceof Iterable<?> bullets)) return true;
        for (Object ammo : bullets) {
            if (ammo == null || Boolean.TRUE.equals(call(ammo, "isHasProjectile"))) return true;
        }
        return false;
    }

    private static Class<?> type(ClassLoader loader, String name) throws ClassNotFoundException {
        return Class.forName(name, false, loader);
    }

    private static double number(Object value) {
        if (value instanceof Number number) return number.doubleValue();
        throw new IllegalStateException("not a number: " + value);
    }

    private static Object call(Object target, String name, Object... args) throws ReflectiveOperationException {
        if (target == null) throw new IllegalStateException("nothing to call " + name + " on");
        boolean statics = target instanceof Class<?>;
        Class<?> type = statics ? (Class<?>) target : target.getClass();
        String key = type.getName() + "#" + name + "/" + args.length + (statics ? "s" : "");
        Method method = METHODS.get(key);
        if (method == null) {
            for (Method each : type.getMethods()) {
                if (each.getName().equals(name) && each.getParameterCount() == args.length && Modifier.isStatic(each.getModifiers()) == statics) {
                    method = each;
                    break;
                }
            }
            if (method == null) throw new NoSuchMethodException(key);
            METHODS.put(key, method);
        }
        return method.invoke(statics ? null : target, args);
    }
}
