package com.craisinlord.gearbalancer.rules;

import com.craisinlord.gearbalancer.core.Entry;
import com.craisinlord.gearbalancer.core.Keys;
import com.craisinlord.gearbalancer.core.Projectiles;
import com.craisinlord.gearbalancer.core.RuleMath;
import com.craisinlord.gearbalancer.core.Rules;
import com.craisinlord.gearbalancer.core.Tools;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.Tool;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

public final class ToolRules {
    private static final List<TagKey<Block>> INCORRECT = List.of(BlockTags.INCORRECT_FOR_WOODEN_TOOL, BlockTags.INCORRECT_FOR_STONE_TOOL, BlockTags.INCORRECT_FOR_IRON_TOOL,
            BlockTags.INCORRECT_FOR_DIAMOND_TOOL, BlockTags.INCORRECT_FOR_NETHERITE_TOOL);
    // one block per tool type (pick, axe, shovel)
    private static final List<BlockState> PROBES = List.of(Blocks.STONE.defaultBlockState(), Blocks.OAK_LOG.defaultBlockState(), Blocks.DIRT.defaultBlockState());
    private static final Map<Item, Double> NORMAL = new ConcurrentHashMap<>();
    private static volatile Map<Tool, Origin> origins = new IdentityHashMap<>();
    private static volatile RuleEngine.Compiled seen;

    private static final class Origin {
        final Tool from;
        volatile Boolean driven;

        Origin(Tool from) {
            this.from = from;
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
        Tool from = driven(item, item.components().get(DataComponents.TOOL));
        if (from != null) {
            for (int index = 0; index < PROBES.size(); index++) {
                String key = Tools.MINING.get(index);
                if (entry.plain.containsKey(key)) entry.plain.put(key, (double) from.getMiningSpeed(PROBES.get(index)));
            }
        }
        Tools.read(entry, changes(item));
    }

    static void patch(Item item, DataComponentMap original, List<RuleMath.Step> steps, DataComponentMap.Builder builder) {
        Tool tool = original.get(DataComponents.TOOL);
        List<Rules.Change> changes = changes(steps);
        if (tool == null || !Projectiles.touches(changes, Tools.SPEED)) return;
        Tool from = origin(tool) != null ? origin(tool) : tool;
        double factor;
        try {
            factor = Tools.factor(normal(item, from), changes);
        } catch (RuntimeException broken) {
            return;
        }
        if (factor == 1) return;
        List<Tool.Rule> rules = new ArrayList<>();
        for (Tool.Rule rule : from.rules()) rules.add(new Tool.Rule(rule.blocks(), rule.speed().map(speed -> scale(speed, factor)), rule.correctForDrops()));
        Tool next = new Tool(rules, scale(from.defaultMiningSpeed(), factor), from.damagePerBlock(), from.canDestroyBlocksInCreative());
        Map<Tool, Origin> more = new IdentityHashMap<>(origins);
        more.put(next, new Origin(from));
        origins = more;
        builder.set(DataComponents.TOOL, next);
    }

    private static float scale(float speed, double factor) {
        return speed > 1 ? (float) (speed * factor) : speed;
    }

    private static Tool origin(Tool tool) {
        Origin origin = tool == null ? null : origins.get(tool);
        return origin == null ? null : origin.from;
    }

    public static float speed(Player player, BlockState state, float speed) {
        if (!RuleEngine.current().tools()) return speed;
        ItemStack held = player.getMainHandItem();
        if (held.isEmpty()) return speed;
        List<Rules.Change> changes = changes(held.getItem());
        if (!Projectiles.touches(changes, Tools.SPEED)) return speed;
        double observed = held.getDestroySpeed(state);
        double base = base(held, state, observed);
        double factor = Tools.factor(normal(held.getItem()), changes);
        return (float) (speed * Tools.corrected(base, observed, factor, player.getAttributeValue(Attributes.MINING_EFFICIENCY)));
    }

    public static boolean harvest(Player player, BlockState state, boolean can) {
        if (!RuleEngine.current().tools() || !state.requiresCorrectToolForDrops()) return can;
        ItemStack held = player.getMainHandItem();
        if (held.isEmpty()) return can;
        int level = Tools.level(changes(held.getItem()));
        if (level < 0) return can;
        return base(held, state, held.getDestroySpeed(state)) > 1 && !state.is(INCORRECT.get(level));
    }

    private static double base(ItemStack held, BlockState state, double observed) {
        Tool from = driven(held.getItem(), held.get(DataComponents.TOOL));
        return from != null ? from.getMiningSpeed(state) : observed;
    }

    private static Tool driven(Item item, Tool tool) {
        Origin origin = tool == null ? null : origins.get(tool);
        if (origin == null) return null;
        Boolean driven = origin.driven;
        if (driven == null) {
            driven = true;
            try {
                ItemStack stack = new ItemStack(item);
                stack.set(DataComponents.TOOL, tool);
                for (BlockState state : PROBES) if (stack.getDestroySpeed(state) != tool.getMiningSpeed(state)) driven = false;
            } catch (RuntimeException broken) {
                driven = false;
            }
            origin.driven = driven;
        }
        return driven ? origin.from : null;
    }

    private static double normal(Item item) {
        RuleEngine.Compiled now = RuleEngine.current();
        if (seen != now) {
            seen = now;
            NORMAL.clear();
        }
        return NORMAL.computeIfAbsent(item, each -> normal(each, FieldPatch.components(each).get(DataComponents.TOOL)));
    }

    private static double normal(Item item, Tool tool) {
        ItemStack stack = new ItemStack(item);
        Tool from = origin(tool);
        if (tool != null) stack.set(DataComponents.TOOL, from != null ? from : tool);
        return Tools.normal(Map.of(Keys.MINE_STONE, (double) stack.getDestroySpeed(PROBES.get(0)),
                Keys.MINE_LOG, (double) stack.getDestroySpeed(PROBES.get(1)),
                Keys.MINE_DIRT, (double) stack.getDestroySpeed(PROBES.get(2))));
    }
}
