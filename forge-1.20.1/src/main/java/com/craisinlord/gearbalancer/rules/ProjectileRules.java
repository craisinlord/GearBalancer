package com.craisinlord.gearbalancer.rules;

import com.craisinlord.gearbalancer.Common;
import com.craisinlord.gearbalancer.Platform;
import com.craisinlord.gearbalancer.core.Bows;
import com.craisinlord.gearbalancer.core.Entry;
import com.craisinlord.gearbalancer.core.Projectiles;
import com.craisinlord.gearbalancer.core.RuleMath;
import com.craisinlord.gearbalancer.core.Rules;
import com.craisinlord.gearbalancer.scan.BowRead;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.ThrownTrident;
import net.minecraft.world.item.ArrowItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ProjectileWeaponItem;
import net.minecraftforge.fml.util.ObfuscationReflectionHelper;

public final class ProjectileRules {
    private static final String DONE = Common.ID + ":projectile";
    private static final Map<Item, Double> ARROWS = new ConcurrentHashMap<>();
    private static final Map<Item, Double> BOWS = new ConcurrentHashMap<>();
    private static final Method PICKUP = pickupMethod();
    private static volatile RuleEngine.Compiled seen;

    private ProjectileRules() {
    }

    public static List<Rules.Change> changes(Item item) {
        List<RuleMath.Step> steps = RuleEngine.current().fields().get(item);
        if (steps == null || steps.isEmpty()) return List.of();
        List<Rules.Change> out = new ArrayList<>();
        for (RuleMath.Step step : steps) if (Projectiles.is(step.change().field())) out.add(step.change());
        return out;
    }

    public static void read(Entry entry, Item item) {
        Projectiles.read(entry.plain, entry.rulelessPlain, changes(item));
    }

    public static void joined(Entity entity) {
        if (!(entity instanceof AbstractArrow arrow) || entity instanceof ThrownTrident || entity.level().isClientSide()) return;
        if (!RuleEngine.current().arrows()) return;
        fresh();
        double factor = arrowFactor(arrow) * bowFactor(arrow);
        if (factor == 1) return;
        CompoundTag data = Platform.get().persistentData(entity);
        if (data.getBoolean(DONE)) return;
        arrow.setBaseDamage(arrow.getBaseDamage() * Projectiles.shave(factor));
        data.putBoolean(DONE, true);
    }

    public static double damage(AbstractArrow arrow) {
        return arrow.getBaseDamage();
    }

    public static float thrown(ItemStack weapon) {
        if (weapon == null || weapon.isEmpty()) return (float) Projectiles.TRIDENT_BASE;
        return (float) Projectiles.apply(Projectiles.TRIDENT_BASE, changes(weapon.getItem()), Projectiles.TRIDENT);
    }

    public static float hurt(DamageSource source, float amount) {
        if (!source.is(DamageTypes.TRIDENT) || !(source.getDirectEntity() instanceof ThrownTrident trident) || !RuleEngine.current().trident()) return amount;
        return Math.max(0, amount + thrown(pickup(trident)) - (float) Projectiles.TRIDENT_BASE);
    }

    private static void fresh() {
        RuleEngine.Compiled now = RuleEngine.current();
        if (seen == now) return;
        seen = now;
        ARROWS.clear();
        BOWS.clear();
    }

    private static double arrowFactor(AbstractArrow arrow) {
        ItemStack ammo = pickup(arrow);
        if (ammo.isEmpty()) return 1;
        List<Rules.Change> changes = changes(ammo.getItem());
        if (!Projectiles.touches(changes, Projectiles.ARROW)) return 1;
        Double original = original(arrow, ammo);
        return original == null ? 1 : Projectiles.factor(original, changes, Projectiles.ARROW);
    }

    private static Double original(AbstractArrow arrow, ItemStack ammo) {
        Double known = ARROWS.get(ammo.getItem());
        if (known != null) return known;
        if (!(ammo.getItem() instanceof ArrowItem item) || !(arrow.getOwner() instanceof LivingEntity owner)) return arrow.getBaseDamage();
        try {
            double base = item.createArrow(arrow.level(), ammo.copyWithCount(1), owner).getBaseDamage();
            if (!(base > 0)) return null;
            ARROWS.put(ammo.getItem(), base);
            return base;
        } catch (RuntimeException | LinkageError broken) {
            return arrow.getBaseDamage();
        }
    }

    private static double bowFactor(AbstractArrow arrow) {
        ItemStack weapon = weapon(arrow);
        if (weapon == null || weapon.isEmpty()) return 1;
        Item item = weapon.getItem();
        List<Rules.Change> changes = changes(item);
        if (!Projectiles.touches(changes, Projectiles.BOW)) return 1;
        double normal = BOWS.computeIfAbsent(item, each -> Bows.normal(BowRead.read(each)));
        return Projectiles.factor(normal, changes, Projectiles.BOW);
    }

    private static Method pickupMethod() {
        try {
            Method method = ObfuscationReflectionHelper.findMethod(AbstractArrow.class, "m_7941_");
            method.setAccessible(true);
            return method;
        } catch (RuntimeException broken) {
            return null;
        }
    }

    private static ItemStack pickup(AbstractArrow arrow) {
        if (PICKUP == null) return ItemStack.EMPTY;
        try {
            return PICKUP.invoke(arrow) instanceof ItemStack stack ? stack : ItemStack.EMPTY;
        } catch (ReflectiveOperationException | RuntimeException broken) {
            return ItemStack.EMPTY;
        }
    }

    private static ItemStack weapon(AbstractArrow arrow) {
        if (!(arrow.getOwner() instanceof LivingEntity owner)) return null;
        for (ItemStack held : List.of(owner.getUseItem(), owner.getMainHandItem(), owner.getOffhandItem())) if (held.getItem() instanceof ProjectileWeaponItem) return held;
        return null;
    }
}
