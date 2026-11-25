package com.craisinlord.gearbalancer.rules;

import com.craisinlord.gearbalancer.Common;
import com.craisinlord.gearbalancer.core.Entry;
import com.craisinlord.gearbalancer.core.Keys;
import com.craisinlord.gearbalancer.core.Projectiles;
import com.craisinlord.gearbalancer.core.RuleMath;
import com.craisinlord.gearbalancer.core.Rules;
import com.craisinlord.gearbalancer.core.Tools;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.DiggerItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Tier;
import net.minecraft.world.item.Tiers;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.TierSortingRegistry;
import net.minecraftforge.fml.util.ObfuscationReflectionHelper;

public final class ToolRules {
    private static final List<Tier> TIERS = List.of(Tiers.WOOD, Tiers.STONE, Tiers.IRON, Tiers.DIAMOND, Tiers.NETHERITE);
    // one block per tool type (pick, axe, shovel)
    private static final List<BlockState> PROBES = List.of(Blocks.STONE.defaultBlockState(), Blocks.OAK_LOG.defaultBlockState(), Blocks.DIRT.defaultBlockState());
    private static final Map<Item, Double> NORMAL = new ConcurrentHashMap<>();
    private static volatile Map<Item, Kept> kept = new IdentityHashMap<>();
    private static volatile RuleEngine.Compiled seen;
    private static Field speedField;
    private static Field blocksField;

    private record Kept(float speed, float patched, TagKey<Block> blocks, double normal) {
        double base(BlockState state, double observed) {
            return observed == patched && (patched != 1 || state.is(blocks)) ? speed : observed;
        }
    }

    private ToolRules() {
    }

    public static List<Rules.Change> changes(Item item) {
        List<RuleMath.Step> steps = RuleEngine.current().fields().get(item);
        return steps == null ? List.of() : changes(steps);
    }

    private static List<Rules.Change> changes(List<RuleMath.Step> steps) {
        if (steps.isEmpty()) return List.of();
        List<Rules.Change> out = new ArrayList<>();
        for (RuleMath.Step step : steps) if (Tools.is(step.change().field())) out.add(step.change());
        return out;
    }

    public static void read(Entry entry, Item item) {
        Kept each = kept.get(item);
        if (each != null) {
            for (int index = 0; index < PROBES.size(); index++) {
                String key = Tools.MINING.get(index);
                Double value = entry.plain.get(key);
                if (value != null) entry.plain.put(key, each.base(PROBES.get(index), value));
            }
        }
        Tools.read(entry, changes(item));
    }

    static synchronized void restore() {
        kept.forEach((item, each) -> write(item, each.speed()));
        kept = new IdentityHashMap<>();
    }

    static synchronized void apply(RuleEngine.Compiled compiled) {
        restore();
        Map<Item, Kept> next = new IdentityHashMap<>();
        compiled.fields().forEach((item, steps) -> {
            List<Rules.Change> changes = changes(steps);
            if (!(item instanceof DiggerItem) || !Projectiles.touches(changes, Tools.SPEED)) return;
            try {
                float speed = (float) field().get(item);
                double normal = measure(item);
                double factor = Tools.factor(normal, changes);
                if (factor == 1 || !(speed > 1)) return;
                float patched = (float) (speed * factor);
                @SuppressWarnings("unchecked")
                TagKey<Block> blocks = (TagKey<Block>) blocksField.get(item);
                write(item, patched);
                next.put(item, new Kept(speed, patched, blocks, normal));
            } catch (ReflectiveOperationException | RuntimeException broken) {
                Common.LOGGER.error("Gear Balancer rules: could not change the mining speed of {}: {}", compiled.ids().get(item), broken.getMessage());
            }
        });
        kept = next;
    }

    private static Field field() {
        if (speedField == null) {
            blocksField = ObfuscationReflectionHelper.findField(DiggerItem.class, "f_40979_");
            blocksField.setAccessible(true);
            speedField = ObfuscationReflectionHelper.findField(DiggerItem.class, "f_40980_");
            speedField.setAccessible(true);
        }
        return speedField;
    }

    private static void write(Item item, float speed) {
        try {
            field().setFloat(item, speed);
        } catch (IllegalAccessException broken) {
            throw new IllegalStateException(broken);
        }
    }

    public static float speed(Player player, BlockState state, float speed) {
        if (!RuleEngine.current().tools()) return speed;
        ItemStack held = player.getMainHandItem();
        if (held.isEmpty()) return speed;
        List<Rules.Change> changes = changes(held.getItem());
        if (!Projectiles.touches(changes, Tools.SPEED)) return speed;
        double observed = held.getDestroySpeed(state);
        double base = base(held.getItem(), state, observed);
        int efficiency = EnchantmentHelper.getBlockEfficiency(player);
        double factor = Tools.factor(normal(held.getItem()), changes);
        return (float) (speed * Tools.corrected(base, observed, factor, efficiency > 0 ? efficiency * efficiency + 1 : 0));
    }

    public static boolean harvest(Player player, BlockState state, boolean can) {
        if (!RuleEngine.current().tools() || !state.requiresCorrectToolForDrops()) return can;
        ItemStack held = player.getMainHandItem();
        if (held.isEmpty()) return can;
        int level = Tools.level(changes(held.getItem()));
        if (level < 0) return can;
        return base(held.getItem(), state, held.getDestroySpeed(state)) > 1 && TierSortingRegistry.isCorrectTierForDrops(TIERS.get(level), state);
    }

    private static double base(Item item, BlockState state, double observed) {
        Kept each = kept.get(item);
        return each == null ? observed : each.base(state, observed);
    }

    private static double normal(Item item) {
        Kept each = kept.get(item);
        if (each != null) return each.normal();
        RuleEngine.Compiled now = RuleEngine.current();
        if (seen != now) {
            seen = now;
            NORMAL.clear();
        }
        return NORMAL.computeIfAbsent(item, ToolRules::measure);
    }

    private static double measure(Item item) {
        ItemStack stack = new ItemStack(item);
        return Tools.normal(Map.of(Keys.MINE_STONE, (double) stack.getDestroySpeed(PROBES.get(0)),
                Keys.MINE_LOG, (double) stack.getDestroySpeed(PROBES.get(1)),
                Keys.MINE_DIRT, (double) stack.getDestroySpeed(PROBES.get(2))));
    }
}
