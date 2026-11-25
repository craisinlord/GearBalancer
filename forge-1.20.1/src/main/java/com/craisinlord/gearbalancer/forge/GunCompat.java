package com.craisinlord.gearbalancer.forge;

import com.craisinlord.gearbalancer.Common;
import com.craisinlord.gearbalancer.core.Guns;
import com.craisinlord.gearbalancer.core.RuleMath;
import com.craisinlord.gearbalancer.sync.Sync;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.Item;
import top.ribs.scguns.Config;
import top.ribs.scguns.common.Gun;
import top.ribs.scguns.common.NetworkGunManager;
import top.ribs.scguns.item.GunItem;
import top.ribs.scguns.network.PacketHandler;
import top.ribs.scguns.network.message.S2CMessageUpdateGuns;

final class GunCompat {
    private static final Field EXTRA_FIELD = field("alternateProjectiles");
    private static final Map<ResourceLocation, Kept> KEPT = new ConcurrentHashMap<>();
    private static Field gunCache;
    private static boolean noGunCache;

    private record Kept(Gun gun, Map<String, Double> values, List<Double> extras) { }

    private GunCompat() {
    }

    static Map<String, Double> read(Item item) {
        if (!(item instanceof GunItem gunItem)) return Map.of();
        Gun gun = gunItem.getGun();
        if (gun == null || gun.getGeneral() == null || gun.getProjectile() == null) return Map.of();
        Map<String, Double> out = values(gun);
        Gun.General general = gun.getGeneral();
        Gun.Projectile projectile = gun.getProjectile();
        out.put(Guns.MULTIPLIER, multiplier());
        out.put(Guns.BURST, (double) general.getBurstAmount());
        if (projectile.isDamageReduceOverLife()) {
            out.put(Guns.FALLOFF_START, (double) projectile.getDamageFalloffStart());
            out.put(Guns.FALLOFF_END, (double) projectile.getDamageFalloffEnd());
            out.put(Guns.FALLOFF_MIN, (double) projectile.getDamageFalloffMinMultiplier());
        }
        out.put(Guns.EXTRA, (double) extras(gun).size());
        out.put(Guns.SCALING, scaling() ? 1.0 : 0.0);
        return out;
    }

    static Map<String, Double> original(Item item) {
        Kept kept = KEPT.get(BuiltInRegistries.ITEM.getKey(item));
        return kept == null ? Map.of() : kept.values();
    }

    static Map<String, Map<String, Double>> originals() {
        Map<String, Map<String, Double>> out = new TreeMap<>();
        KEPT.forEach((id, kept) -> out.put(id.toString(), new TreeMap<>(kept.values())));
        return out;
    }

    static void apply(Map<Item, List<RuleMath.Step>> fields, MinecraftServer server, boolean send) {
        NetworkGunManager manager = NetworkGunManager.get();
        if (manager == null || manager.getRegisteredGuns() == null) return;
        Map<ResourceLocation, Gun> guns = manager.getRegisteredGuns();
        boolean changed = false;
        boolean renewed = false;
        for (Map.Entry<ResourceLocation, Gun> each : guns.entrySet()) {
            Gun gun = each.getValue();
            if (gun == null || gun.getGeneral() == null || gun.getProjectile() == null) continue;
            Kept kept = KEPT.get(each.getKey());
            if (kept == null || kept.gun() != gun) {
                kept = new Kept(gun, values(gun), extras(gun).stream().map(projectile -> (double) projectile.getDamage()).toList());
                KEPT.put(each.getKey(), kept);
                renewed = true;
            }
            Map<String, Double> next = new HashMap<>(kept.values());
            for (RuleMath.Step step : fields.getOrDefault(BuiltInRegistries.ITEM.get(each.getKey()), List.of())) {
                String field = step.change().field();
                if (field != null && next.containsKey(field)) next.put(field, Guns.apply(field, next.get(field), step.change()));
            }
            if (next.equals(values(gun))) continue;
            try {
                write(gun, next, kept);
                changed = true;
            } catch (RuntimeException broken) {
                Common.LOGGER.error("Gear Balancer rules: could not change gun {}: {}", each.getKey(), broken.getMessage());
            }
        }
        if (KEPT.keySet().retainAll(guns.keySet()) || renewed) Sync.originalsChanged();
        if (!changed) return;
        clearCaches();
        if (send && server != null && !server.getPlayerList().getPlayers().isEmpty()) {
            try {
                PacketHandler.getPlayChannel().sendToAll(new S2CMessageUpdateGuns());
            } catch (RuntimeException broken) {
                Common.LOGGER.error("Gear Balancer rules: could not send guns to players: {}", broken.getMessage());
            }
        }
    }

    private static Map<String, Double> values(Gun gun) {
        Map<String, Double> out = new TreeMap<>();
        Gun.General general = gun.getGeneral();
        Gun.Projectile projectile = gun.getProjectile();
        out.put(Guns.DAMAGE, (double) projectile.getDamage());
        out.put(Guns.RATE, (double) general.getRate());
        out.put(Guns.PELLETS, (double) projectile.getProjectileAmount());
        out.put(Guns.PEN, (double) projectile.getArmorPen());
        out.put(Guns.SPREAD, (double) projectile.getSpread());
        out.put(Guns.CRIT, (double) projectile.getCriticalChance());
        return out;
    }

    private static void write(Gun gun, Map<String, Double> next, Kept kept) {
        CompoundTag general = new CompoundTag();
        general.putInt("Rate", (int) Math.round(next.get(Guns.RATE)));
        gun.getGeneral().deserializeNBT(general);
        CompoundTag projectile = new CompoundTag();
        projectile.putInt("ProjectileAmount", (int) Math.round(next.get(Guns.PELLETS)));
        projectile.putFloat("Spread", next.get(Guns.SPREAD).floatValue());
        projectile.putFloat("CriticalChance", next.get(Guns.CRIT).floatValue());
        projectile.putFloat("Damage", next.get(Guns.DAMAGE).floatValue());
        projectile.putFloat("ArmorPen", next.get(Guns.PEN).floatValue());
        gun.getProjectile().deserializeNBT(projectile);
        double before = kept.values().get(Guns.DAMAGE);
        double ratio = before == 0 ? 1 : next.get(Guns.DAMAGE) / before;
        List<Gun.Projectile> extras = extras(gun);
        for (int index = 0; index < extras.size() && index < kept.extras().size(); index++) {
            CompoundTag extra = new CompoundTag();
            extra.putFloat("Damage", (float) (kept.extras().get(index) * ratio));
            extra.putFloat("ArmorPen", next.get(Guns.PEN).floatValue());
            extras.get(index).deserializeNBT(extra);
        }
    }

    private static Field field(String name) {
        try {
            Field field = Gun.class.getDeclaredField(name);
            field.setAccessible(true);
            return field;
        } catch (ReflectiveOperationException | RuntimeException missing) {
            return null;
        }
    }

    private static List<Gun.Projectile> extras(Gun gun) {
        List<Gun.Projectile> out = new ArrayList<>();
        if (EXTRA_FIELD == null) return out;
        try {
            if (EXTRA_FIELD.get(gun) instanceof List<?> list) for (Object each : list) if (each instanceof Gun.Projectile projectile && projectile != gun.getProjectile()) out.add(projectile);
        } catch (ReflectiveOperationException | RuntimeException missing) {
            return out;
        }
        return out;
    }

    @SuppressWarnings("unchecked")
    private static void clearCaches() {
        if (noGunCache) return;
        try {
            if (gunCache == null) {
                gunCache = GunItem.class.getDeclaredField("modifiedGunCache");
                gunCache.setAccessible(true);
            }
            for (Item item : BuiltInRegistries.ITEM) {
                if (item instanceof GunItem gunItem) {
                    WeakHashMap<CompoundTag, Gun> map = (WeakHashMap<CompoundTag, Gun>) gunCache.get(gunItem);
                    if (map != null) map.clear();
                }
            }
        } catch (ReflectiveOperationException | RuntimeException missing) {
            noGunCache = true;
            Common.LOGGER.warn("Gear Balancer: could not clear Scorched Guns' gun cache. Guns with attachments update when their stack changes");
        }
    }

    private static double multiplier() {
        try {
            return Config.COMMON.gameplay.globalDamageMultiplier.get();
        } catch (RuntimeException notLoaded) {
            return 1;
        }
    }

    private static boolean scaling() {
        return false;
    }
}
