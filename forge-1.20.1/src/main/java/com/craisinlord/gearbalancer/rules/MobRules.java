package com.craisinlord.gearbalancer.rules;

import com.craisinlord.gearbalancer.port.Access;
import com.craisinlord.gearbalancer.port.Ids;

import com.craisinlord.gearbalancer.Common;
import com.craisinlord.gearbalancer.Platform;
import com.craisinlord.gearbalancer.core.MobMath;
import com.craisinlord.gearbalancer.core.RuleMath;
import com.craisinlord.gearbalancer.core.Rules;
import com.craisinlord.gearbalancer.scan.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.level.storage.LevelResource;

public final class MobRules {
    private static final String KEY = "gear_balancer";

    record State(List<Rules.Rule> rules, Map<EntityType<?>, Rules.MobFacts> facts, Map<EntityType<?>, List<RuleMath.Step>> plain, Map<EntityType<?>, List<RuleMath.Step>> enemies) {
        static final State EMPTY = new State(List.of(), Map.of());

        State(List<Rules.Rule> rules, Map<EntityType<?>, Rules.MobFacts> facts) {
            this(rules, facts, new IdentityHashMap<>(), new IdentityHashMap<>());
        }
    }

    private MobRules() {
    }

    static void set(ServerRules live, List<Rules.Rule> all, List<Rules.Problem> problems) {
        List<Rules.Rule> mobs = new ArrayList<>();
        for (Rules.Rule rule : all) if (rule.select().mob()) mobs.add(rule);
        Map<EntityType<?>, Rules.MobFacts> facts = new IdentityHashMap<>();
        if (!mobs.isEmpty()) for (EntityType<?> type : BuiltInRegistries.ENTITY_TYPE) facts.put(type, facts(type, false));
        live.mobs = new State(List.copyOf(mobs), facts);
        for (Rules.Rule rule : mobs) if (facts.values().stream().noneMatch(rule.select()::testMob)) problems.add(RuleEngine.unmatched(rule, "mobs"));
    }

    static void world(ServerRules live, MinecraftServer server) {
        live.mobData = server != null && Files.exists(marker(server));
    }

    private static Path marker(MinecraftServer server) {
        return server.getWorldPath(LevelResource.ROOT).resolve(Common.ID).resolve("mob-data");
    }

    private static void mark(LivingEntity entity) {
        ServerRules live = ServerRules.current();
        if (live.empty() || live.mobData || !(entity.level() instanceof ServerLevel level)) return;
        live.mobData = true;
        Common.write(marker(level.getServer()), "");
    }

    public static Rules.MobFacts facts(EntityType<?> type, boolean enemy) {
        ResourceLocation id = BuiltInRegistries.ENTITY_TYPE.getKey(type);
        MobCategory category = type.getCategory();
        return new Rules.MobFacts(id.toString(), id.getNamespace(), Reader.tags(type.builtInRegistryHolder()), category.getName(), enemy || category == MobCategory.MONSTER);
    }

    static List<RuleMath.Step> steps(LivingEntity entity) {
        State now = ServerRules.current().mobs;
        if (now.rules().isEmpty()) return List.of();
        boolean enemy = entity instanceof Enemy;
        Map<EntityType<?>, List<RuleMath.Step>> cache = enemy ? now.enemies() : now.plain();
        return cache.computeIfAbsent(entity.getType(), type -> {
            Rules.MobFacts facts = now.facts().get(type);
            if (facts == null) facts = facts(type, false);
            if (enemy && !facts.hostile()) facts = new Rules.MobFacts(facts.id(), facts.mod(), facts.tags(), facts.category(), true);
            return List.copyOf(MobMath.steps(now.rules(), facts));
        });
    }

    static void reapplyAll(MinecraftServer server) {
        if (server == null) return;
        for (ServerLevel level : server.getAllLevels()) for (Entity entity : level.getAllEntities()) if (entity instanceof LivingEntity living) apply(living);
    }

    public static void apply(LivingEntity entity) {
        if (entity.level().isClientSide() || ServerRules.current().mobs.rules().isEmpty() && !hasData(entity)) return;
        try {
            one(entity);
        } catch (RuntimeException broken) {
            Common.LOGGER.warn("Gear Balancer could not apply mob rules to {}", entity, broken);
        }
    }

    private static boolean hasData(LivingEntity entity) {
        CompoundTag root = Platform.get().persistentDataIfPresent(entity);
        return root != null && root.contains(KEY);
    }

    private static void one(LivingEntity entity) {
        CompoundTag root = Platform.get().persistentDataIfPresent(entity);
        CompoundTag data = root == null ? new CompoundTag() : root.getCompound(KEY);
        boolean had = !data.isEmpty();
        List<RuleMath.Step> steps = steps(entity);
        if (!had && steps.isEmpty()) return;
        double health = entity.getHealth();
        double oldMax = entity.getMaxHealth();
        CompoundTag bases = data.getCompound("bases");
        for (String name : bases.getAllKeys()) {
            AttributeInstance instance = RuleEngine.instance(entity, name);
            if (instance != null) instance.setBaseValue(bases.getDouble(name));
        }
        ListTag added = data.getList("modifiers", Tag.TAG_STRING);
        for (int index = 0; index < added.size(); index++) {
            String[] parts = added.getString(index).split("\\|", 2);
            AttributeInstance instance = parts.length == 2 ? RuleEngine.instance(entity, parts[0]) : null;
            if (instance != null) instance.removeModifier(Ids.uuid(parts[1]));
        }
        if (entity instanceof Creeper creeper && data.contains("explosion")) Access.explosionRadius(creeper, data.getInt("explosion"));
        CompoundTag next = new CompoundTag();
        if (!steps.isEmpty()) {
            Map<String, Double> originals = new LinkedHashMap<>();
            for (RuleMath.Step step : steps) {
                if (step.change().isField()) continue;
                AttributeInstance instance = RuleEngine.instance(entity, step.change().attribute());
                if (instance != null) originals.putIfAbsent(step.change().attribute(), instance.getBaseValue());
            }
            Integer explosion = entity instanceof Creeper creeper ? Access.explosionRadius(creeper) : null;
            MobMath.Result result = MobMath.apply(originals, explosion == null ? null : explosion.doubleValue(), steps);
            CompoundTag keep = new CompoundTag();
            result.bases().forEach((name, value) -> {
                AttributeInstance instance = RuleEngine.instance(entity, name);
                if (instance == null) return;
                keep.putDouble(name, originals.get(name));
                instance.setBaseValue(value);
            });
            next.put("bases", keep);
            ListTag ids = new ListTag();
            for (MobMath.Modifier modifier : result.modifiers()) {
                AttributeInstance instance = RuleEngine.instance(entity, modifier.attribute());
                if (instance == null) continue;
                AttributeModifier made = Ids.modifier(modifier.id(), modifier.amount(), RuleEngine.operation(modifier.op()));
                instance.removeModifier(made.getId());
                instance.addTransientModifier(made);
                ids.add(StringTag.valueOf(modifier.attribute() + "|" + modifier.id()));
            }
            next.put("modifiers", ids);
            if (result.explosion() != null && entity instanceof Creeper creeper) {
                next.putInt("explosion", explosion);
                Access.explosionRadius(creeper, (int) Math.round(result.explosion()));
            }
        }
        if (!(next.getCompound("bases").isEmpty() && next.getList("modifiers", Tag.TAG_STRING).isEmpty() && !next.contains("explosion"))) {
            Platform.get().persistentData(entity).put(KEY, next);
            mark(entity);
        } else if (root != null) root.remove(KEY);
        double newMax = entity.getMaxHealth();
        if (newMax != oldMax) entity.setHealth((float) MobMath.keepShare(health, oldMax, newMax));
    }
}
