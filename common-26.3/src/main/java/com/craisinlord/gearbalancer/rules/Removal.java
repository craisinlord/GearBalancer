package com.craisinlord.gearbalancer.rules;

import com.craisinlord.gearbalancer.Common;
import com.craisinlord.gearbalancer.Platform;
import com.craisinlord.gearbalancer.core.RuleMath;
import com.craisinlord.gearbalancer.core.Rules;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.level.storage.LevelResource;

public final class Removal {
    private static final String MARK = "gear_balancer_unique";
    private static final CompoundTag MARKED = marked();
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    public record Limit(String group, int limit, boolean broadcast, String message) { }

    record Sets(Set<Item> hidden, Set<Item> removed, Set<Item> purged, Set<EntityType<?>> mobs, Map<Item, Limit> itemLimits, Map<EntityType<?>, Limit> mobLimits) {
        static final Sets NONE = new Sets(Set.of(), Set.of(), Set.of(), Set.of(), Map.of(), Map.of());
    }

    static final class State {
        volatile Sets sets = Sets.NONE;
        private Map<Item, List<Rules.Change>> fields = Map.of();
        private Map<String, Integer> counts = new TreeMap<>();
        private Path countFile;
        private boolean dirty;
    }

    public static volatile Runnable changed = () -> { };

    private Removal() {
    }

    private static Sets sets() {
        return ServerRules.current().removal.sets;
    }

    static void set(ServerRules live, RuleEngine.Compiled compiled, List<Rules.Rule> rules) {
        Set<Item> nextHidden = Collections.newSetFromMap(new IdentityHashMap<>());
        Set<Item> nextRemoved = Collections.newSetFromMap(new IdentityHashMap<>());
        Set<Item> nextPurged = Collections.newSetFromMap(new IdentityHashMap<>());
        Map<Item, Limit> nextItems = new IdentityHashMap<>();
        compiled.fields().forEach((item, steps) -> {
            for (RuleMath.Step step : steps) {
                Rules.Change change = step.change();
                if (change.field().equals(Rules.REMOVAL)) {
                    nextHidden.add(item);
                    if (change.op().equals("remove")) nextRemoved.add(item);
                    if (change.duration() == 1) nextPurged.add(item);
                }
                if (change.field().equals(Rules.LIMIT)) nextItems.put(item, limit(step.rule(), change));
            }
        });
        Set<EntityType<?>> nextMobs = Collections.newSetFromMap(new IdentityHashMap<>());
        Map<EntityType<?>, Limit> nextMobLimits = new IdentityHashMap<>();
        List<Rules.Rule> mobRules = rules.stream().filter(rule -> rule.select().mob()
                && rule.changes().stream().anyMatch(change -> Rules.REMOVAL.equals(change.field()) || Rules.LIMIT.equals(change.field()))).toList();
        if (!mobRules.isEmpty()) live.mobs.facts().forEach((type, facts) -> {
            for (Rules.Rule rule : mobRules) {
                if (!rule.select().testMob(facts)) continue;
                for (Rules.Change change : rule.changes()) {
                    if (Rules.REMOVAL.equals(change.field())) nextMobs.add(type);
                    if (Rules.LIMIT.equals(change.field())) nextMobLimits.put(type, limit(rule, change));
                }
            }
        });
        Map<Item, List<Rules.Change>> nextFields = new HashMap<>();
        compiled.fields().forEach((item, steps) -> nextFields.put(item, steps.stream().map(RuleMath.Step::change).toList()));
        boolean tabs = !live.removal.sets.hidden().equals(nextHidden) || !live.removal.fields.equals(nextFields);
        live.removal.sets = new Sets(nextHidden, nextRemoved, nextPurged, nextMobs, nextItems, nextMobLimits);
        live.removal.fields = nextFields;
        if (tabs) changed.run();
    }

    private static Limit limit(Rules.Rule rule, Rules.Change change) {
        String group = change.target() == null ? rule.id() : change.target();
        return new Limit(group, (int) Math.max(0, Math.round(change.value())), change.amplifier() == 1, change.text());
    }

    public static boolean hidden(Item item) {
        return sets().hidden().contains(item);
    }

    public static boolean removed(Item item) {
        return sets().removed().contains(item);
    }

    public static boolean offerRemoved(MerchantOffer offer) {
        Set<Item> removed = sets().removed();
        if (offer == null || removed.isEmpty()) return false;
        return removed.contains(offer.getResult().getItem()) || removed.contains(offer.getCostA().getItem()) || removed.contains(offer.getCostB().getItem());
    }

    public static boolean anyRemoved() {
        return !sets().removed().isEmpty();
    }

    public static boolean blocksMob(Entity entity) {
        return sets().mobs().contains(entity.getType());
    }

    public static boolean anyItems() {
        Sets now = sets();
        return !now.purged().isEmpty() || !now.itemLimits().isEmpty();
    }

    private static State open(MinecraftServer server) {
        State state = ServerRules.current().removal;
        Path file = server.getWorldPath(LevelResource.ROOT).resolve(Common.ID).resolve("limits.json");
        if (file.equals(state.countFile)) return state;
        save(state);
        state.countFile = file;
        state.counts = new TreeMap<>();
        if (!Files.exists(file)) return state;
        try {
            Map<String, Integer> read = GSON.fromJson(Common.read(file), new TypeToken<Map<String, Integer>>() { }.getType());
            if (read != null) state.counts.putAll(read);
        } catch (RuntimeException broken) {
            Common.LOGGER.error("Gear Balancer could not read {}. Limits start from the counts it can read", file, broken);
        }
        return state;
    }

    public static synchronized Map<String, Integer> counts(MinecraftServer server) {
        return new TreeMap<>(open(server).counts);
    }

    public static synchronized void setCount(MinecraftServer server, String group, int count) {
        State state = open(server);
        if (count <= 0) state.counts.remove(group);
        else state.counts.put(group, count);
        state.dirty = true;
        save(state);
    }

    public static void save() {
        save(ServerRules.current().removal);
    }

    static synchronized void save(State state) {
        if (!state.dirty || state.countFile == null) return;
        Common.write(state.countFile, GSON.toJson(state.counts));
        state.dirty = false;
    }

    public static Map<String, Integer> limits() {
        Sets now = sets();
        Map<String, Integer> out = new TreeMap<>();
        now.itemLimits().values().forEach(limit -> out.put(limit.group(), limit.limit()));
        now.mobLimits().values().forEach(limit -> out.put(limit.group(), limit.limit()));
        return out;
    }

    private static synchronized int take(MinecraftServer server, Limit limit, String name, int wanted) {
        State state = open(server);
        int count = state.counts.getOrDefault(limit.group(), 0);
        int amount = Math.min(wanted, limit.limit() - count);
        if (amount <= 0) return 0;
        state.counts.put(limit.group(), count + amount);
        state.dirty = true;
        if (count + amount >= limit.limit() && limit.broadcast()) {
            String text = limit.message() != null ? limit.message() : "%name% has reached its limit of %limit%";
            Component message = Component.literal(text.replace("%name%", name).replace("%limit%", Integer.toString(limit.limit())).replace("%count%",
                    Integer.toString(count + amount))).withStyle(ChatFormatting.GOLD);
            server.getPlayerList().broadcastSystemMessage(message, false);
        }
        return amount;
    }

    public static boolean allowMob(Entity entity, MinecraftServer server) {
        Limit limit = sets().mobLimits().get(entity.getType());
        if (limit == null) return true;
        CompoundTag data = Platform.get().persistentData(entity);
        if (data.getBooleanOr(MARK, false)) return true;
        if (take(server, limit, entity.getType().getDescription().getString(), 1) == 0) return false;
        data.putBoolean(MARK, true);
        return true;
    }

    public static void scan(ServerPlayer player) {
        Sets now = sets();
        if (now.purged().isEmpty() && now.itemLimits().isEmpty()) return;
        Inventory inventory = player.getInventory();
        for (int index = 0; index < inventory.getContainerSize(); index++) {
            ItemStack stack = inventory.getItem(index);
            if (stack.isEmpty()) continue;
            Item item = stack.getItem();
            if (now.purged().contains(item)) {
                inventory.setItem(index, ItemStack.EMPTY);
                player.sendOverlayMessage(Component.translatable("gear_balancer.removal.purged", stack.getHoverName()));
                continue;
            }
            Limit limit = now.itemLimits().get(item);
            if (limit == null) continue;
            CustomData data = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY);
            if (data.matchedBy(MARKED)) continue;
            int allowed = take(player.level().getServer(), limit, stack.getHoverName().getString(), stack.getCount());
            if (allowed == 0) {
                inventory.setItem(index, ItemStack.EMPTY);
                player.sendOverlayMessage(Component.translatable("gear_balancer.limit.reached", stack.getHoverName(), limit.limit()));
                continue;
            }
            stack.setCount(allowed);
            CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> tag.putBoolean(MARK, true));
        }
    }

    private static CompoundTag marked() {
        CompoundTag tag = new CompoundTag();
        tag.putBoolean(MARK, true);
        return tag;
    }
}
