package com.craisinlord.gearbalancer.rules;

import com.craisinlord.gearbalancer.Common;
import com.craisinlord.gearbalancer.Platform;
import com.craisinlord.gearbalancer.core.Projectiles;
import com.craisinlord.gearbalancer.core.RuleMath;
import com.craisinlord.gearbalancer.core.Rules;
import com.craisinlord.gearbalancer.core.StatLine;
import com.craisinlord.gearbalancer.core.Slots;
import com.craisinlord.gearbalancer.core.Tooltips;
import com.craisinlord.gearbalancer.core.Tools;
import com.craisinlord.gearbalancer.port.Ids;
import com.craisinlord.gearbalancer.port.ItemAttributeModifiers;
import com.craisinlord.gearbalancer.port.ItemFields;
import com.craisinlord.gearbalancer.scan.Reader;
import com.google.common.collect.Multimap;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.function.Supplier;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.DefaultAttributes;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.HorseArmorItem;
import net.minecraft.world.item.AxeItem;
import net.minecraft.world.item.DiggerItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.PotionItem;
import net.minecraft.world.item.ProjectileWeaponItem;
import net.minecraft.world.item.ShieldItem;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.TridentItem;

public final class RuleEngine {
    public record Compiled(Map<Item, List<RuleMath.Step>> attributes, Map<Item, List<RuleMath.Step>> curios, Map<Item, List<RuleMath.Step>> fields, Map<Item, List<RuleMath.Step>> tooltips,
                           List<Rules.Rule> rules, List<Rules.Problem> problems, Map<String, Integer> matched, Map<Item, String> ids, Map<Item, List<Modified>> modified,
                           Map<Item, Gate> gates, boolean tools, boolean trident, boolean arrows) {
        static final Compiled EMPTY = new Compiled(Map.of(), Map.of(), Map.of(), Map.of(), List.of(), List.of(), Map.of(), Map.of(), Map.of(), Map.of(), false, false, false);

        Compiled withProblems(List<Rules.Problem> next) {
            return new Compiled(attributes, curios, fields, tooltips, rules, List.copyOf(next), matched, ids, modified, gates, tools, trident, arrows);
        }
    }

    record Modified(EquipmentSlot slot, long mask, List<ItemAttributeModifiers.Entry> input, List<StatLine> lines, List<ItemAttributeModifiers.Entry> output) {
        boolean matches(EquipmentSlot at, long bits, Multimap<Attribute, AttributeModifier> modifiers) {
            if (slot != at || mask != bits || input.size() != modifiers.size()) return false;
            int index = 0;
            for (Map.Entry<Attribute, AttributeModifier> entry : modifiers.entries()) {
                ItemAttributeModifiers.Entry kept = input.get(index++);
                if (kept.attribute() != entry.getKey() || !same(kept.modifier(), entry.getValue())) return false;
            }
            return true;
        }

        private static boolean same(AttributeModifier one, AttributeModifier two) {
            return one == two || one.getId().equals(two.getId()) && one.getAmount() == two.getAmount() && one.getOperation() == two.getOperation() && Objects.equals(one.getName(), two.getName());
        }
    }

    record Gate(List<String> names, List<String> paths) { }

    public record Report(int files, int rules, int items, List<Rules.Problem> problems, boolean kept) { }

    private static final int KEPT_INPUTS = 16;
    private static final Map<String, Attribute> HOLDERS = new ConcurrentHashMap<>();
    private static final Map<String, Double> BASES = new ConcurrentHashMap<>();
    private static final Set<String> GROUPS = Set.of("any", "mainhand", "offhand", "hand", "feet", "legs", "chest", "head", "armor", "body");
    private static final List<StatLine> WAITING = new ArrayList<>();
    private static final ThreadLocal<List<StatLine>> LAST = new ThreadLocal<>();
    private static final ThreadLocal<Boolean> OFF = ThreadLocal.withInitial(() -> false);


    private RuleEngine() {
    }

    public static Compiled current() {
        return ServerRules.current().compiled;
    }

    public static <T> T withoutRules(Supplier<T> read) {
        boolean was = OFF.get();
        OFF.set(true);
        try {
            return read.get();
        } finally {
            OFF.set(was);
        }
    }

    public static ItemFields original(Item item) {
        return FieldPatch.original(item);
    }

    public static Map<String, String> files() {
        return RuleFiles.files();
    }

    public static List<Rules.Problem> validate(Map<String, String> files) {
        return problems(Rules.read(files));
    }

    public static List<Rules.Problem> validate(Rules rules) {
        return problems(rules);
    }

    public static Report load(Map<String, String> files, MinecraftServer server) {
        return load(files, Rules.read(files), server);
    }

    public static Report loadSynced(Map<String, String> files) {
        Rules rules = Rules.read(files);
        Set<String> bad = new HashSet<>();
        for (Rules.Problem problem : problems(rules)) if (problem.error()) bad.add(problem.file() + ":" + problem.line());
        int before = rules.rules.size();
        rules.rules.removeIf(rule -> bad.contains(rule.file() + ":" + rule.line()));
        rules.problems.removeIf(Rules.Problem::error);
        if (rules.rules.size() < before) Common.LOGGER.warn("Gear Balancer skipped {} server rules this client cannot use", before - rules.rules.size());
        return load(files, rules, null);
    }

    public static Report load(Map<String, String> files, Rules rules, MinecraftServer server) {
        return load(files, rules, server, true);
    }

    public static Report load(Map<String, String> files, Rules rules, MinecraftServer server, boolean sendRecipes) {
        synchronized (ServerRules.class) {
            ServerRules live = ServerRules.open();
            List<Rules.Problem> problems = problems(rules);
            if (problems.stream().anyMatch(Rules.Problem::error)) {
                for (Rules.Problem problem : problems) Common.LOGGER.error("Gear Balancer rules: {}", problem);
                Common.LOGGER.error("Gear Balancer kept the last good rules because a rule file has errors");
                live.compiled = live.compiled.withProblems(problems);
                MobRules.world(live, server);
                Hooks.refresh();
                return new Report(files.size(), rules.rules.size(), 0, problems, true);
            }
            MobRules.set(live, rules.rules, problems);
            MobRules.world(live, server);
            WorldRules.blocks(live, rules.rules, problems);
            Compiled compiled = compile(rules.rules, problems);
            Removal.set(live, compiled, rules.rules);
            WorldRules.recipes(live, server, rules.rules, problems, sendRecipes);
            swap(live, compiled, server);
            MobRules.reapplyAll(server);
            for (Rules.Problem problem : problems) Common.LOGGER.warn("Gear Balancer rules: {}", problem);
            Hooks.refresh();
            Common.LOGGER.info("Gear Balancer applied {} rules from {} files to {} items", rules.rules.size(), files.size(), compiled.ids().size());
            return new Report(files.size(), rules.rules.size(), compiled.ids().size(), problems, false);
        }
    }

    private static List<Rules.Problem> problems(Rules rules) {
        List<Rules.Problem> problems = new ArrayList<>(rules.problems);
        for (Rules.Rule rule : rules.rules) for (Rules.Change change : rule.changes()) {
            boolean linkOp = LinkRunner.linkOp(change);
            if (linkOp && holder(change.target()) == null && !LinkRunner.known(change.target(), true)) problems.add(Rules.Problem.of(rule, "no attribute or source \"" + change.target() + "\"", true));
            if (!change.isField() && holder(change.attribute()) == null && !(linkOp && LinkRunner.known(change.attribute(),
                    false))) problems.add(Rules.Problem.of(rule, "no attribute \"" + change.attribute() + "\"", true));
            if (change.target() != null && (change.op().equals("depends_on") || change.op().equals("convert"))
                    && holder(change.target()) == null) problems.add(Rules.Problem.of(rule, "no attribute \"" + change.target() + "\"", true));
            if (Rules.EFFECT.equals(change.field()) && !BuiltInRegistries.MOB_EFFECT.containsKey(parse(change.target()))) problems.add(Rules.Problem.of(rule, "no effect \"" + change.target() + "\"", true));
            if (Rules.PLACED.equals(change.field()) && change.target() != null
                    && !BuiltInRegistries.BLOCK.containsKey(parse(change.target()))) problems.add(Rules.Problem.of(rule, "no block \"" + change.target() + "\"", true));
            if ((Rules.RESULT.equals(change.field()) && !BuiltInRegistries.ITEM.containsKey(parse(change.target())))
                    || (Rules.INGREDIENT.equals(change.field()) && !change.text().startsWith("#")
                    && !BuiltInRegistries.ITEM.containsKey(parse(change.text())))) problems.add(Rules.Problem.of(rule,
                    "no item \"" + (Rules.RESULT.equals(change.field()) ? change.target() : change.text()) + "\"", true));
            if (Rules.LEFTOVER.equals(change.field()) && change.target() != null
                    && !BuiltInRegistries.ITEM.containsKey(parse(change.target()))) problems.add(Rules.Problem.of(rule, "no item \"" + change.target() + "\"", true));
            if (Rules.LEFTOVER.equals(change.field())) problems.add(Rules.Problem.of(rule, "leftover does not work on Minecraft 1.20.1", false));
            String slot = change.slot();
            if (!change.isField() && !slot.equals("auto") && !slot.startsWith("curio") && !GROUPS.contains(slot)) problems.add(Rules.Problem.of(rule, "unknown slot \"" + slot + "\"", true));
        }
        return problems;
    }

    static Rules.Problem unmatched(Rules.Rule rule, String what) {
        return new Rules.Problem(rule.file(), rule.line(), "rule \"" + rule.id() + "\" matched no " + what, false);
    }

    static ResourceLocation parse(String id) {
        ResourceLocation parsed = id == null ? null : ResourceLocation.tryParse(id);
        return parsed == null ? new ResourceLocation("minecraft", "air") : parsed;
    }

    public static Set<String> kinds(Item item, ItemFields components, Set<String> tags) {
        Set<String> out = new HashSet<>();
        if (item instanceof SwordItem || item instanceof AxeItem || item instanceof TridentItem) out.add("melee");
        if (item instanceof DiggerItem) out.add("tool");
        if (item instanceof HorseArmorItem) out.add("animal_armor");
        else if (item instanceof ArmorItem) out.add("armor");
        if (item instanceof ShieldItem) out.add("shield");
        if (item instanceof ProjectileWeaponItem) out.add("ranged");
        if (!Platform.get().readGun(item).isEmpty()) {
            out.add("ranged");
            out.add("gun");
        }
        if (components.food() != null) out.add("food");
        if (item instanceof PotionItem) out.add("potion");
        if (tags.contains("minecraft:dyeable")) out.add("dyeable");
        if (components.fireResistant()) out.add("fire_resistant");
        return out;
    }

    public static Set<String> componentIds(Item item, ItemFields components) {
        Set<String> out = new HashSet<>();
        out.add("minecraft:max_stack_size");
        if (components.maxDamage() > 0) {
            out.add("minecraft:max_damage");
            out.add("minecraft:damage");
        }
        if (components.food() != null) out.add("minecraft:food");
        if (components.fireResistant()) out.add("minecraft:fire_resistant");
        if (item instanceof DiggerItem) out.add("minecraft:tool");
        return out;
    }

    private static Compiled compile(List<Rules.Rule> rules, List<Rules.Problem> problems) {
        Map<Item, List<RuleMath.Step>> attributes = new IdentityHashMap<>();
        Map<Item, List<RuleMath.Step>> curios = new IdentityHashMap<>();
        Map<Item, List<RuleMath.Step>> fields = new IdentityHashMap<>();
        Map<Item, List<RuleMath.Step>> tooltips = new IdentityHashMap<>();
        Map<Item, String> ids = new IdentityHashMap<>();
        Map<String, Integer> matched = new LinkedHashMap<>();
        List<List<RuleMath.Step>> steps = new ArrayList<>(rules.size());
        Map<String, List<Integer>> byId = new HashMap<>();
        List<Integer> broad = new ArrayList<>();
        for (int index = 0; index < rules.size(); index++) {
            Rules.Rule rule = rules.get(index);
            matched.put(rule.id(), 0);
            steps.add(RuleMath.steps(rule));
            Rules.Select select = rule.select();
            if (select.empty() || select.mob() || select.block() || select.recipe()) continue;
            if (select.items().isEmpty()) broad.add(index);
            else for (String id : select.items()) byId.computeIfAbsent(id, k -> new ArrayList<>()).add(index);
        }
        if (!byId.isEmpty() || !broad.isEmpty()) for (Item item : BuiltInRegistries.ITEM) {
            ResourceLocation key = BuiltInRegistries.ITEM.getKey(item);
            String id = key.toString();
            int[] candidates = merge(byId.getOrDefault(id, List.of()), broad);
            if (candidates.length == 0) continue;
            Set<String> tags = Reader.tags(item.builtInRegistryHolder());
            ItemFields components = FieldPatch.components(item);
            Rules.Facts facts = new Rules.Facts(id, key.getNamespace(), tags, kinds(item, components, tags), componentIds(item, components));
            for (int index : candidates) {
                Rules.Rule rule = rules.get(index);
                if (!rule.select().test(facts)) continue;
                matched.merge(rule.id(), 1, Integer::sum);
                ids.put(item, id);
                Rules.Select narrowed = rule.select().forItem(facts);
                Rules.Rule used = narrowed == rule.select() ? rule : new Rules.Rule(rule.file(), rule.line(), rule.fileIndex(), rule.index(),
                        rule.id(), rule.note(), rule.priority(), narrowed, rule.changes(), rule.was());
                for (RuleMath.Step original : steps.get(index)) {
                    RuleMath.Step step = used == rule ? original : new RuleMath.Step(used, original.change(), original.modifierId());
                    Rules.Change change = step.change();
                    if (change.isField() && rule.select().needsStack()) {
                        problems.add(Rules.Problem.of(rule, "enchanted and stack_component work only with attribute changes", false));
                        continue;
                    }
                    Map<Item, List<RuleMath.Step>> target = change.isTooltip() ? tooltips : change.isField() ? fields : change.slot().startsWith("curio") ? curios : attributes;
                    target.computeIfAbsent(item, k -> new ArrayList<>()).add(step);
                }
            }
        }
        for (Rules.Rule rule : rules) if (matched.get(rule.id()) == 0 && !rule.select().mob() && !rule.select().block() && !rule.select().recipe()) problems.add(unmatched(rule, "items"));
        boolean tools = false;
        boolean trident = false;
        boolean arrows = false;
        for (List<RuleMath.Step> list : fields.values()) for (RuleMath.Step step : list) {
            String field = step.change().field();
            tools |= Tools.is(field);
            trident |= Projectiles.TRIDENT.equals(field);
            arrows |= Projectiles.ARROW.equals(field) || Projectiles.BOW.equals(field);
        }
        return new Compiled(freeze(attributes), freeze(curios), freeze(fields), freeze(tooltips), List.copyOf(rules), List.copyOf(problems),
                Collections.unmodifiableMap(matched), Collections.unmodifiableMap(ids), new ConcurrentHashMap<>(), gates(attributes), tools, trident, arrows);
    }

    private static int[] merge(List<Integer> first, List<Integer> second) {
        int[] out = new int[first.size() + second.size()];
        int a = 0;
        int b = 0;
        int at = 0;
        while (a < first.size() || b < second.size()) {
            if (b >= second.size() || a < first.size() && first.get(a) < second.get(b)) out[at++] = first.get(a++);
            else out[at++] = second.get(b++);
        }
        return out;
    }

    private static Map<Item, List<RuleMath.Step>> freeze(Map<Item, List<RuleMath.Step>> map) {
        Map<Item, List<RuleMath.Step>> out = new IdentityHashMap<>();
        map.forEach((item, steps) -> out.put(item, List.copyOf(steps)));
        return Collections.unmodifiableMap(out);
    }

    private static void swap(ServerRules live, Compiled compiled, MinecraftServer server) {
        List<ServerPlayer> players = server == null ? List.of() : server.getPlayerList().getPlayers();
        for (ServerPlayer player : players) {
            equipment(player, false);
            Platform.get().refreshCurios(player, false);
        }
        live.compiled = compiled;
        Hooks.refresh();
        Set<Item> before = patchedIn(players);
        FieldPatch.apply(compiled);
        if (server != null) Platform.get().applyGuns(compiled.fields(), server, true);
        for (ServerPlayer player : players) {
            rebuild(player.getInventory(), before);
            equipment(player, true);
            Platform.get().refreshCurios(player, true);
            player.inventoryMenu.broadcastFullState();
            player.containerMenu.broadcastFullState();
        }
    }

    public static void clear() {
        ServerRules.stop();
    }

    private static void equipment(ServerPlayer player, boolean add) {
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            ItemStack stack = player.getItemBySlot(slot);
            if (!stack.isEmpty()) stack.getAttributeModifiers(slot).forEach((attribute, modifier) -> refit(player, attribute, modifier, add));
        }
        if (add) capHealth(player);
    }

    public static void refit(LivingEntity entity, Attribute attribute, AttributeModifier modifier, boolean add) {
        AttributeInstance instance = entity.getAttributes().getInstance(attribute);
        if (instance == null) return;
        instance.removeModifier(modifier.getId());
        if (add) instance.addTransientModifier(modifier);
    }

    public static void capHealth(LivingEntity entity) {
        if (entity.getHealth() > entity.getMaxHealth()) entity.setHealth(entity.getMaxHealth());
    }

    public static Set<Item> patchedIn(List<? extends Player> players) {
        Set<Item> out = Collections.newSetFromMap(new IdentityHashMap<>());
        for (Player player : players) {
            Inventory inventory = player.getInventory();
            for (int index = 0; index < inventory.getContainerSize(); index++) {
                Item item = inventory.getItem(index).getItem();
                if (FieldPatch.patched(item)) out.add(item);
            }
        }
        return out;
    }

    public static void rebuild(Inventory inventory, Set<Item> before) {
        for (int index = 0; index < inventory.getContainerSize(); index++) {
            ItemStack stack = inventory.getItem(index);
            if (!stack.isEmpty() && (before.contains(stack.getItem()) || FieldPatch.patched(stack.getItem()))) inventory.setItem(index, fresh(stack));
        }
    }

    private static ItemStack fresh(ItemStack stack) {
        ItemStack copy = stack.copy();
        dropStaleDamage(copy);
        return copy;
    }

    // A stack made while a rule gave its item durability keeps Damage 0, which stops it stacking with new ones
    private static boolean dropStaleDamage(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        if (tag == null || stack.getMaxDamage() > 0 || !tag.contains("Damage", Tag.TAG_ANY_NUMERIC) || tag.getInt("Damage") != 0) return false;
        tag.remove("Damage");
        if (tag.isEmpty()) stack.setTag(null);
        return true;
    }

    public static void dropStaleDamage(ServerPlayer player) {
        boolean changed = false;
        Inventory inventory = player.getInventory();
        for (int index = 0; index < inventory.getContainerSize(); index++) changed |= dropStaleDamage(inventory.getItem(index));
        for (int index = 0; index < player.getEnderChestInventory().getContainerSize(); index++) changed |= dropStaleDamage(player.getEnderChestInventory().getItem(index));
        if (changed) player.inventoryMenu.broadcastFullState();
    }

    public static Attribute holder(String name) {
        Attribute cached = HOLDERS.get(name);
        if (cached != null) return cached;
        ResourceLocation id = ResourceLocation.tryParse(name.startsWith(Reader.APOTHIC) ? Reader.OLD_APOTHIC + name.substring(Reader.APOTHIC.length()) : name);
        if (id == null) return null;
        Attribute found = BuiltInRegistries.ATTRIBUTE.get(id);
        if (found != null) HOLDERS.put(name, found);
        return found;
    }

    static AttributeInstance instance(LivingEntity entity, String name) {
        Attribute attribute = holder(name);
        return attribute == null ? null : entity.getAttribute(attribute);
    }

    public static double base(String name) {
        return BASES.computeIfAbsent(name, key -> {
            Attribute attribute = holder(key);
            if (attribute == null) return 0.0;
            AttributeSupplier player = DefaultAttributes.getSupplier(EntityType.PLAYER);
            return player.hasAttribute(attribute) ? player.getBaseValue(attribute) : attribute.getDefaultValue();
        });
    }

    public static AttributeModifier.Operation operation(StatLine.Op op) {
        return switch (op) {
            case ADD -> AttributeModifier.Operation.ADDITION;
            case MULTIPLY_BASE -> AttributeModifier.Operation.MULTIPLY_BASE;
            case MULTIPLY_TOTAL -> AttributeModifier.Operation.MULTIPLY_TOTAL;
        };
    }

    static String worn(Item item) {
        return item instanceof ArmorItem armor ? armor.getEquipmentSlot().getName() : "";
    }

    public static boolean attributeRules(Item item) {
        return current().attributes().containsKey(item) && !OFF.get();
    }

    public static List<ItemAttributeModifiers.Entry> modify(ItemStack stack, EquipmentSlot slot, Multimap<Attribute, AttributeModifier> modifiers) {
        Compiled compiled = current();
        if (compiled.attributes().isEmpty() || OFF.get()) return null;
        Item item = stack.getItem();
        List<RuleMath.Step> steps = compiled.attributes().get(item);
        if (steps == null) return null;
        Gate gate = compiled.gates().get(item);
        Set<String> present = gate == null ? Set.of() : present(stack, gate);
        boolean enchanted = gate != null && stack.isEnchanted();
        long mask = gate == null ? 0 : mask(steps, present, enchanted);
        if (mask >= 0) for (Modified done : compiled.modified().getOrDefault(item, List.of())) if (done.matches(slot, mask, modifiers)) return seen(done, slot);
        List<RuleMath.Step> live = gate == null ? steps : live(steps, present, enchanted);
        if (live.isEmpty()) return null;
        List<ItemAttributeModifiers.Entry> entries = new ArrayList<>(modifiers.size());
        for (Map.Entry<Attribute, AttributeModifier> entry : modifiers.entries()) entries.add(new ItemAttributeModifiers.Entry(entry.getKey(), entry.getValue(), slot));
        List<StatLine> lines = new ArrayList<>(entries.size());
        for (ItemAttributeModifiers.Entry entry : entries) lines.add(Reader.line(entry));
        List<StatLine> out = RuleMath.apply(lines, live, RuleEngine::base, worn(item), compiled.ids().get(item), null);
        List<ItemAttributeModifiers.Entry> result = new ArrayList<>(out.size());
        for (StatLine line : out) {
            Attribute attribute = holder(line.attribute());
            if (attribute != null && Slots.matches(line.slot(), slot.getName())) result.add(new ItemAttributeModifiers.Entry(attribute,
                    Ids.modifier(line.modifierId(), line.amount(), operation(line.op())), slot));
        }
        Modified next = new Modified(slot, mask, List.copyOf(entries), out, List.copyOf(result));
        if (mask >= 0) compiled.modified().compute(item, (key, kept) -> {
            List<Modified> grown = kept == null || kept.size() >= KEPT_INPUTS ? new ArrayList<>() : new ArrayList<>(kept);
            grown.add(next);
            return List.copyOf(grown);
        });
        return seen(next, slot);
    }

    private static long mask(List<RuleMath.Step> steps, Set<String> present, boolean enchanted) {
        if (steps.size() > 63) return -1;
        long out = 0;
        for (int index = 0; index < steps.size(); index++) if (passes(steps.get(index), present, enchanted)) out |= 1L << index;
        return out;
    }

    private static List<RuleMath.Step> live(List<RuleMath.Step> steps, Set<String> present, boolean enchanted) {
        List<RuleMath.Step> out = new ArrayList<>();
        for (RuleMath.Step step : steps) if (passes(step, present, enchanted)) out.add(step);
        return out;
    }

    private static boolean passes(RuleMath.Step step, Set<String> present, boolean enchanted) {
        Rules.Select select = step.rule().select();
        return !select.needsStack() || select.testStack(present, enchanted);
    }

    private static Set<String> present(ItemStack stack, Gate gate) {
        Set<String> out = Set.of();
        for (int index = 0; index < gate.names().size(); index++) {
            String name = gate.names().get(index);
            if (!hasPart(stack, name, gate.paths().get(index))) continue;
            if (out.isEmpty()) out = new HashSet<>();
            out.add(name);
        }
        return out;
    }

    private static Map<Item, Gate> gates(Map<Item, List<RuleMath.Step>> attributes) {
        Map<Item, Gate> out = new IdentityHashMap<>();
        attributes.forEach((item, steps) -> {
            Set<String> wanted = new LinkedHashSet<>();
            boolean stack = false;
            for (RuleMath.Step step : steps) {
                if (!step.rule().select().needsStack()) continue;
                stack = true;
                for (Rules.Select at = step.rule().select(); at != null; at = at.except()) wanted.addAll(at.stackComponents());
            }
            if (!stack) return;
            List<String> names = new ArrayList<>();
            List<String> paths = new ArrayList<>();
            for (String name : wanted) {
                ResourceLocation id = ResourceLocation.tryParse(name);
                if (id == null) continue;
                names.add(name);
                paths.add(id.getPath());
            }
            out.put(item, new Gate(List.copyOf(names), List.copyOf(paths)));
        });
        return Collections.unmodifiableMap(out);
    }

    private static boolean hasPart(ItemStack stack, String name, String path) {
        return switch (path) {
            case "enchantments" -> stack.isEnchanted();
            case "custom_name" -> stack.hasCustomHoverName();
            case "damage" -> stack.isDamageableItem();
            case "max_damage" -> stack.getMaxDamage() > 0;
            case "max_stack_size" -> true;
            case "food" -> stack.getItem().getFoodProperties() != null;
            case "fire_resistant" -> stack.getItem().isFireResistant();
            default -> {
                CompoundTag tag = stack.getTag();
                yield tag != null && (tag.contains(path) || tag.contains(name));
            }
        };
    }

    private static List<ItemAttributeModifiers.Entry> seen(Modified modified, EquipmentSlot slot) {
        List<StatLine> watching = LAST.get();
        if (watching != null) {
            List<StatLine> next = watching == WAITING ? new ArrayList<>() : watching;
            for (StatLine line : modified.lines()) if (Slots.matches(line.slot(), slot.getName())) next.add(new StatLine(slot.getName(),
                    line.attribute(), line.op(), line.amount(), line.modifierId()));
            LAST.set(next);
        }
        return modified.output();
    }

    static List<StatLine> watch(Runnable read) {
        LAST.set(WAITING);
        try {
            read.run();
            List<StatLine> ours = LAST.get();
            return ours == WAITING ? null : ours;
        } finally {
            LAST.remove();
        }
    }

    public static <T> List<T> tooltip(ItemStack stack, List<T> lines, Function<T, String> text, Function<String, T> make) {
        Compiled compiled = current();
        if (compiled.tooltips().isEmpty()) return null;
        List<RuleMath.Step> steps = compiled.tooltips().get(stack.getItem());
        if (steps == null) return null;
        List<Rules.Change> changes = new ArrayList<>(steps.size());
        for (RuleMath.Step step : steps) changes.add(step.change());
        return Tooltips.apply(lines, changes, text, make);
    }

    public static boolean curioRules(Item item) {
        return !OFF.get() && current().curios().containsKey(item);
    }

    public static List<StatLine> modifyCurio(ItemStack stack, String slot, List<StatLine> lines) {
        Compiled compiled = current();
        if (compiled.curios().isEmpty() || OFF.get()) return null;
        List<RuleMath.Step> steps = compiled.curios().get(stack.getItem());
        if (steps == null) return null;
        String concrete = "curio:" + slot;
        List<RuleMath.Step> here = new ArrayList<>();
        for (RuleMath.Step step : steps) {
            String wanted = step.change().slot();
            if (wanted.equals("curio") || wanted.equals(concrete)) here.add(new RuleMath.Step(step.rule(), step.change().withSlot(concrete), step.modifierId()));
        }
        if (here.isEmpty()) return null;
        return RuleMath.apply(lines, here, RuleEngine::base, concrete, compiled.ids().get(stack.getItem()), null);
    }
}
