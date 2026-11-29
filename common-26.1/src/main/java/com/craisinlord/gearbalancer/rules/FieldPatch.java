package com.craisinlord.gearbalancer.rules;

import com.craisinlord.gearbalancer.Common;
import com.craisinlord.gearbalancer.core.Projectiles;
import com.craisinlord.gearbalancer.core.RuleMath;
import com.craisinlord.gearbalancer.core.Rules;
import com.craisinlord.gearbalancer.core.Tools;
import com.craisinlord.gearbalancer.scan.Gear;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.component.Consumable;
import net.minecraft.world.item.component.Consumables;
import net.minecraft.world.item.component.DamageResistant;
import net.minecraft.world.item.component.UseRemainder;
import net.minecraft.world.item.consume_effects.ApplyStatusEffectsConsumeEffect;
import net.minecraft.world.item.consume_effects.ConsumeEffect;

final class FieldPatch {
    private record Kept(DataComponentMap original, DataComponentMap patched) { }

    private static final Map<Item, Kept> KEPT = new IdentityHashMap<>();
    static volatile HolderLookup.Provider lookup;

    private FieldPatch() {
    }

    private static boolean live(Item item, Kept kept) {
        return kept != null && item.components() == kept.patched();
    }

    static synchronized DataComponentMap original(Item item) {
        Kept kept = KEPT.get(item);
        return live(item, kept) ? kept.original() : null;
    }

    static synchronized DataComponentMap components(Item item) {
        DataComponentMap original = original(item);
        return original != null ? original : item.components();
    }

    static synchronized boolean patched(Item item) {
        return live(item, KEPT.get(item));
    }

    @SuppressWarnings("deprecation")
    private static void bind(Item item, DataComponentMap components) {
        item.builtInRegistryHolder().bindComponents(components);
    }

    static synchronized boolean any() {
        return !KEPT.isEmpty();
    }

    static synchronized void restore() {
        KEPT.forEach((item, kept) -> {
            if (live(item, kept)) bind(item, kept.original());
        });
        KEPT.clear();
    }

    static synchronized void apply(RuleEngine.Compiled compiled) {
        restore();
        compiled.fields().forEach((item, steps) -> {
            if (item.builtInRegistryHolder().areComponentsBound()) patch(item, item.components(), steps, compiled.ids().get(item));
        });
    }

    private static boolean untouched(String field) {
        return Projectiles.hooked(field) && !Tools.SPEED.equals(field) || Rules.REMOVAL.equals(field) || Rules.LIMIT.equals(field);
    }

    private static void patch(Item item, DataComponentMap original, List<RuleMath.Step> steps, String id) {
        if (steps.stream().allMatch(step -> untouched(step.change().field()))) return;
        DataComponentMap.Builder builder = DataComponentMap.builder().addAll(original);
        Integer damage = original.get(DataComponents.MAX_DAMAGE);
        boolean hadDamage = damage != null;
        Integer stack = original.get(DataComponents.MAX_STACK_SIZE);
        boolean fire = Gear.fire(original);
        FoodProperties oldFood = original.get(DataComponents.FOOD);
        Consumable oldConsumable = original.get(DataComponents.CONSUMABLE);
        UseRemainder oldRemainder = original.get(DataComponents.USE_REMAINDER);
        boolean hasFood = oldFood != null;
        int nutrition = hasFood ? oldFood.nutrition() : 0;
        float saturation = hasFood ? oldFood.saturation() : 0;
        boolean always = hasFood && oldFood.canAlwaysEat();
        Consumable consumable = oldConsumable != null ? oldConsumable : Consumables.DEFAULT_FOOD;
        float seconds = consumable.consumeSeconds();
        UseRemainder remainder = oldRemainder;
        List<ConsumeEffect> effects = new ArrayList<>(consumable.onConsumeEffects());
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
                    stack = Double.isNaN(next) ? 1 : (int) Math.max(1, Math.min(99, Math.round(next)));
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
                case Rules.LEFTOVER -> {
                    remainder = change.op().equals("remove") ? null : new UseRemainder(new ItemStackTemplate(BuiltInRegistries.ITEM.getValue(RuleEngine.parse(change.target()))));
                    hasFood = foodTouched = true;
                }
                case Rules.EFFECT -> {
                    Holder<MobEffect> effect = BuiltInRegistries.MOB_EFFECT.get(ResourceKey.create(Registries.MOB_EFFECT, RuleEngine.parse(change.target()))).orElse(null);
                    if (effect != null) {
                        effects = without(effects, effect);
                        if (change.op().equals("add")) {
                            effects.add(new ApplyStatusEffectsConsumeEffect(new MobEffectInstance(effect, change.duration(), change.amplifier()), (float) Math.max(0, Math.min(1, change.value()))));
                        }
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
        if (damage != null) {
            builder.set(DataComponents.MAX_DAMAGE, damage);
            if (!original.has(DataComponents.DAMAGE)) builder.set(DataComponents.DAMAGE, 0);
            builder.set(DataComponents.MAX_STACK_SIZE, 1);
        } else {
            builder.set(DataComponents.MAX_DAMAGE, null);
            builder.set(DataComponents.DAMAGE, null);
            if (stack != null) builder.set(DataComponents.MAX_STACK_SIZE, stack);
        }
        if (fire != Gear.fire(original)) {
            if (!fire) builder.set(DataComponents.DAMAGE_RESISTANT, null);
            else if (lookup != null) builder.set(DataComponents.DAMAGE_RESISTANT, new DamageResistant(lookup.lookupOrThrow(Registries.DAMAGE_TYPE).getOrThrow(DamageTypeTags.IS_FIRE)));
            else Common.LOGGER.warn("Gear Balancer rules: {} could not be made fire resistant before a world is loaded", id);
        }
        if (foodTouched) {
            if (hasFood) {
                builder.set(DataComponents.FOOD, new FoodProperties(nutrition, saturation, always));
                builder.set(DataComponents.CONSUMABLE, new Consumable(seconds, consumable.animation(), consumable.sound(), consumable.hasConsumeParticles(), List.copyOf(effects)));
                builder.set(DataComponents.USE_REMAINDER, remainder);
            } else {
                builder.set(DataComponents.FOOD, null);
                builder.set(DataComponents.CONSUMABLE, null);
                builder.set(DataComponents.USE_REMAINDER, null);
            }
        }
        ToolRules.patch(item, original, steps, builder);
        try {
            DataComponentMap next = builder.build();
            if (next.has(DataComponents.DAMAGE) && next.getOrDefault(DataComponents.MAX_STACK_SIZE, 1) > 1) throw new IllegalStateException("Item cannot have both durability and be stackable");
            KEPT.put(item, new Kept(original, next));
            bind(item, next);
        } catch (RuntimeException broken) {
            Common.LOGGER.error("Gear Balancer rules: could not change {}: {}", id, broken.getMessage());
        }
    }

    private static List<ConsumeEffect> without(List<ConsumeEffect> effects, Holder<MobEffect> effect) {
        List<ConsumeEffect> out = new ArrayList<>();
        for (ConsumeEffect each : effects) {
            if (each instanceof ApplyStatusEffectsConsumeEffect apply) {
                List<MobEffectInstance> kept = apply.effects().stream().filter(instance -> !instance.getEffect().equals(effect)).toList();
                if (kept.isEmpty()) continue;
                if (kept.size() != apply.effects().size()) {
                    out.add(new ApplyStatusEffectsConsumeEffect(kept, apply.probability()));
                    continue;
                }
            }
            out.add(each);
        }
        return out;
    }
}
