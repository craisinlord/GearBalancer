package com.craisinlord.gearbalancer.rules;

import com.craisinlord.gearbalancer.Common;
import com.craisinlord.gearbalancer.core.Projectiles;
import com.craisinlord.gearbalancer.core.RuleMath;
import com.craisinlord.gearbalancer.core.Rules;
import com.craisinlord.gearbalancer.core.Tools;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.Consumable;
import net.minecraft.world.item.component.Consumables;
import net.minecraft.world.item.component.DamageResistant;
import net.minecraft.world.item.component.UseRemainder;
import net.minecraft.world.item.consume_effects.ApplyStatusEffectsConsumeEffect;
import net.minecraft.world.item.consume_effects.ConsumeEffect;

final class FieldPatch {
    private static final Map<Item, DataComponentMap> ORIGINALS = new IdentityHashMap<>();

    private FieldPatch() {
    }

    static synchronized DataComponentMap original(Item item) {
        return ORIGINALS.get(item);
    }

    static synchronized DataComponentMap components(Item item) {
        return ORIGINALS.getOrDefault(item, item.components());
    }

    static synchronized boolean patched(Item item) {
        return ORIGINALS.containsKey(item);
    }

    static synchronized boolean any() {
        return !ORIGINALS.isEmpty();
    }

    static synchronized void restore() {
        ORIGINALS.forEach((item, components) -> item.builtInRegistryHolder().bindComponents(components));
        ORIGINALS.clear();
    }

    static synchronized void apply(RuleEngine.Compiled compiled) {
        Map<Item, DataComponentMap> keep = new IdentityHashMap<>(ORIGINALS);
        restore();
        compiled.fields().forEach((item, steps) -> patch(item, keep.getOrDefault(item, item.components()), steps, compiled.ids().get(item)));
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
        DamageResistant resistant = original.get(DataComponents.DAMAGE_RESISTANT);
        boolean fire = resistant != null;
        FoodProperties oldFood = original.get(DataComponents.FOOD);
        boolean hasFood = oldFood != null;
        int nutrition = hasFood ? oldFood.nutrition() : 0;
        float saturation = hasFood ? oldFood.saturation() : 0;
        boolean always = hasFood && oldFood.canAlwaysEat();
        Consumable oldConsumable = original.get(DataComponents.CONSUMABLE);
        Consumable base = oldConsumable == null ? Consumables.DEFAULT_FOOD : oldConsumable;
        float seconds = base.consumeSeconds();
        UseRemainder oldRemainder = original.get(DataComponents.USE_REMAINDER);
        Optional<ItemStackTemplate> leftover = oldRemainder == null ? Optional.empty() : Optional.of(oldRemainder.convertInto());
        List<ConsumeEffect> effects = new ArrayList<>(base.onConsumeEffects());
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
                    leftover = change.op().equals("remove") ? Optional.empty() : Optional.of(new ItemStackTemplate(BuiltInRegistries.ITEM.getValue(RuleEngine.parse(change.target()))));
                    hasFood = foodTouched = true;
                }
                case Rules.EFFECT -> {
                    Holder<MobEffect> effect = BuiltInRegistries.MOB_EFFECT.get(ResourceKey.create(Registries.MOB_EFFECT, RuleEngine.parse(change.target()))).orElse(null);
                    if (effect != null) {
                        effects.replaceAll(each -> without(each, effect));
                        effects.removeIf(each -> each == null);
                        if (change.op().equals("add")) {
                            int duration = change.duration();
                            int amplifier = change.amplifier();
                            effects.add(new ApplyStatusEffectsConsumeEffect(new MobEffectInstance(effect, duration, amplifier), (float) Math.max(0, Math.min(1, change.value()))));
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
        builder.set(DataComponents.DAMAGE_RESISTANT, fire ? resistant != null ? resistant : fireResistance() : null);
        if (foodTouched) {
            builder.set(DataComponents.FOOD, hasFood ? new FoodProperties(nutrition, saturation, always) : null);
            if (hasFood) {
                builder.set(DataComponents.CONSUMABLE, new Consumable(seconds, base.animation(), base.sound(), base.hasConsumeParticles(), List.copyOf(effects)));
                builder.set(DataComponents.USE_REMAINDER, leftover.map(UseRemainder::new).orElse(null));
            } else if (oldFood != null) {
                builder.set(DataComponents.CONSUMABLE, null);
                builder.set(DataComponents.USE_REMAINDER, null);
            }
        }
        ToolRules.patch(item, original, steps, builder);
        try {
            DataComponentMap next = builder.build();
            ORIGINALS.put(item, original);
            item.builtInRegistryHolder().bindComponents(next);
        } catch (RuntimeException broken) {
            Common.LOGGER.error("Gear Balancer rules: could not change {}: {}", id, broken.getMessage());
        }
    }

    private static ConsumeEffect without(ConsumeEffect effect, Holder<MobEffect> removed) {
        if (!(effect instanceof ApplyStatusEffectsConsumeEffect apply)) return effect;
        List<MobEffectInstance> kept = apply.effects().stream().filter(each -> !each.getEffect().equals(removed)).toList();
        if (kept.size() == apply.effects().size()) return effect;
        return kept.isEmpty() ? null : new ApplyStatusEffectsConsumeEffect(kept, apply.probability());
    }

    private static DamageResistant fireResistance() {
        return Items.NETHERITE_INGOT.components().get(DataComponents.DAMAGE_RESISTANT);
    }
}
