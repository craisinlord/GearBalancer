package com.craisinlord.gearbalancer.rules;

import com.craisinlord.gearbalancer.Common;
import com.craisinlord.gearbalancer.core.Projectiles;
import com.craisinlord.gearbalancer.core.RuleMath;
import com.craisinlord.gearbalancer.core.Rules;
import com.craisinlord.gearbalancer.port.ItemFields;
import com.mojang.datafixers.util.Pair;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.Item;

final class FieldPatch {
    private static final Map<Item, ItemFields> ORIGINALS = new IdentityHashMap<>();

    private FieldPatch() {
    }

    static synchronized ItemFields original(Item item) {
        return ORIGINALS.get(item);
    }

    static synchronized ItemFields components(Item item) {
        ItemFields kept = ORIGINALS.get(item);
        return kept != null ? kept : ItemFields.of(item);
    }

    static synchronized boolean patched(Item item) {
        return ORIGINALS.containsKey(item);
    }

    static synchronized boolean any() {
        return !ORIGINALS.isEmpty();
    }

    static synchronized void restore() {
        ToolRules.restore();
        ORIGINALS.forEach((item, fields) -> fields.write(item));
        ORIGINALS.clear();
    }

    static synchronized void apply(RuleEngine.Compiled compiled) {
        Map<Item, ItemFields> keep = new IdentityHashMap<>(ORIGINALS);
        restore();
        compiled.fields().forEach((item, steps) -> patch(item, keep.containsKey(item) ? keep.get(item) : ItemFields.of(item), steps, compiled.ids().get(item)));
        ToolRules.apply(compiled);
    }

    private record Effect(MobEffect effect, int duration, int amplifier, float chance) { }

    private static boolean untouched(String field) {
        return Projectiles.hooked(field) || Rules.REMOVAL.equals(field) || Rules.LIMIT.equals(field);
    }

    private static void patch(Item item, ItemFields original, List<RuleMath.Step> steps, String id) {
        if (steps.stream().allMatch(step -> untouched(step.change().field()))) return;
        Integer damage = original.maxDamage() > 0 ? original.maxDamage() : null;
        boolean hadDamage = damage != null;
        Integer stack = original.maxStack();
        boolean fire = original.fireResistant();
        FoodProperties oldFood = original.food();
        boolean hasFood = oldFood != null;
        int nutrition = hasFood ? oldFood.getNutrition() : 0;
        float saturation = hasFood ? ItemFields.saturation(oldFood) : 0;
        boolean always = hasFood && oldFood.canAlwaysEat();
        boolean meat = hasFood && oldFood.isMeat();
        float seconds = hasFood && oldFood.isFastFood() ? 0.8F : 1.6F;
        List<Effect> effects = new ArrayList<>();
        if (hasFood) for (Pair<MobEffectInstance, Float> each : oldFood.getEffects()) effects.add(new Effect(each.getFirst().getEffect(),
                each.getFirst().getDuration(), each.getFirst().getAmplifier(), each.getSecond()));
        boolean foodTouched = false;
        for (RuleMath.Step step : steps) {
            Rules.Change change = step.change();
            switch (change.field()) {
                case Rules.MAX_DAMAGE -> {
                    if (damage == null && RuleMath.scales(change)) continue;
                    double next = RuleMath.field(damage == null ? 0 : damage, change);
                    damage = Double.isNaN(next) ? null : (int) Math.max(1, Math.round(next));
                }
                case Rules.MAX_STACK_SIZE -> {
                    double next = RuleMath.field(stack == null ? 1 : stack, change);
                    stack = Double.isNaN(next) ? 1 : (int) Math.max(1, Math.min(64, Math.round(next)));
                }
                case Rules.FIRE_RESISTANT -> fire = !change.op().equals("remove") && RuleMath.field(fire ? 1 : 0, change) > 0.5;
                case Rules.FOOD -> {
                    hasFood = false;
                    foodTouched = true;
                }
                case Rules.NUTRITION -> {
                    if (!hasFood && RuleMath.scales(change)) continue;
                    nutrition = (int) Math.max(0, Math.round(RuleMath.field(nutrition, change)));
                    hasFood = foodTouched = true;
                }
                case Rules.SATURATION -> {
                    if (!hasFood && RuleMath.scales(change)) continue;
                    saturation = (float) Math.max(0, RuleMath.field(saturation, change));
                    hasFood = foodTouched = true;
                }
                case Rules.EAT_SECONDS -> {
                    if (!hasFood && RuleMath.scales(change)) continue;
                    seconds = (float) Math.max(0.05, RuleMath.field(seconds, change));
                    hasFood = foodTouched = true;
                }
                case Rules.ALWAYS_EDIBLE -> {
                    always = change.value() > 0.5;
                    hasFood = foodTouched = true;
                }
                case Rules.EFFECT -> {
                    MobEffect effect = BuiltInRegistries.MOB_EFFECT.get(RuleEngine.parse(change.target()));
                    if (effect != null) {
                        effects.removeIf(each -> each.effect() == effect);
                        if (change.op().equals("add")) effects.add(new Effect(effect, change.duration(), change.amplifier(), (float) Math.max(0, Math.min(1, change.value()))));
                    }
                    hasFood = foodTouched = true;
                }
                default -> {
                }
            }
        }
        if (damage != null && stack != null && stack > 1) {
            if (hadDamage) {
                Common.LOGGER.warn("Gear Balancer rules: {} cannot have durability and stack more than 1. Stack size stays 1", id);
                stack = 1;
            } else {
                Common.LOGGER.warn("Gear Balancer rules: {} stacks to {}, so it cannot get durability. Set its stack size to 1 first", id, stack);
                damage = null;
            }
        }
        int maxDamage = damage == null ? 0 : damage;
        int maxStack = damage != null ? 1 : stack == null ? 1 : stack;
        FoodProperties food = oldFood;
        if (foodTouched) food = hasFood ? food(nutrition, saturation, always, meat, seconds, effects) : null;
        try {
            ORIGINALS.put(item, original);
            new ItemFields(maxDamage, maxStack, fire, food).write(item);
        } catch (RuntimeException broken) {
            ORIGINALS.remove(item);
            Common.LOGGER.error("Gear Balancer rules: could not change {}: {}", id, broken.getMessage());
        }
    }

    private static FoodProperties food(int nutrition, float saturation, boolean always, boolean meat, float seconds, List<Effect> effects) {
        FoodProperties.Builder builder = new FoodProperties.Builder().nutrition(nutrition).saturationMod(nutrition > 0 ? saturation / (nutrition * 2.0F) : 0);
        if (always) builder.alwaysEat();
        if (meat) builder.meat();
        if (seconds <= 1.2F) builder.fast();
        for (Effect each : effects) builder.effect(() -> new MobEffectInstance(each.effect(), each.duration(), each.amplifier()), each.chance());
        return builder.build();
    }
}
