package com.craisinlord.gearbalancer.rules;

import com.craisinlord.gearbalancer.Common;
import com.craisinlord.gearbalancer.core.Once;
import com.craisinlord.gearbalancer.core.RuleMath;
import com.craisinlord.gearbalancer.core.Rules;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import com.craisinlord.gearbalancer.port.Access;
import com.google.gson.JsonParser;
import com.craisinlord.gearbalancer.scan.Reader;
import java.util.Optional;
import net.minecraft.server.packs.resources.Resource;
import net.minecraftforge.common.crafting.conditions.ICondition;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.game.ClientboundUpdateRecipesPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;

public final class WorldRules {
    private static final Map<BlockBehaviour.BlockStateBase, Float> HARDNESS = new IdentityHashMap<>();
    private static final Map<BlockBehaviour, Float> BLAST = new IdentityHashMap<>();
    private static final Once LOGGED = new Once();

    static final class State {
        private volatile Map<Block, Float> mining = Map.of();
        private volatile Map<Block, BlockState> placed = Map.of();
        private volatile boolean warned;
        private RecipeManager lastManager;
        private List<Recipe<?>> originals = List.of();
        private boolean recipesChanged;
        private boolean recipesDone;
        private Set<Item> lastRemoved = Set.of();
        private List<Rules.Rule> lastRecipeRules = List.of();
        private List<Rules.Problem> lastProblems = List.of();
    }

    private WorldRules() {
    }

    static synchronized void blocks(ServerRules live, List<Rules.Rule> rules, List<Rules.Problem> problems) {
        State world = live.world;
        restoreBlocks();
        Map<Block, Float> nextMining = new IdentityHashMap<>();
        Map<Block, BlockState> nextPlaced = new IdentityHashMap<>();
        List<Rules.Rule> blockRules = rules.stream().filter(rule -> rule.select().block()).toList();
        if (blockRules.isEmpty()) {
            world.mining = Map.of();
            world.placed = Map.of();
            return;
        }
        Map<String, Integer> matched = new HashMap<>();
        for (Block block : BuiltInRegistries.BLOCK) {
            ResourceLocation key = BuiltInRegistries.BLOCK.getKey(block);
            String id = key.toString();
            Set<String> tags = Reader.tags(block.builtInRegistryHolder());
            for (Rules.Rule rule : blockRules) {
                if (!rule.select().testBlock(id, key.getNamespace(), tags)) continue;
                matched.merge(rule.id(), 1, Integer::sum);
                for (Rules.Change change : rule.changes()) {
                    switch (change.field()) {
                        case Rules.HARDNESS -> {
                            for (BlockState state : block.getStateDefinition().getPossibleStates()) {
                                float original = HARDNESS.computeIfAbsent(state, k -> Access.destroySpeed(state));
                                float current = Access.destroySpeed(state);
                                if (original < 0 && !change.op().equals("set")) continue;
                                Access.destroySpeed(state, (float) RuleMath.field(current, change));
                            }
                        }
                        case Rules.BLAST -> {
                            BLAST.computeIfAbsent(block, k -> Access.resistance(block));
                            Access.resistance(block, (float) Math.max(0, RuleMath.field(Access.resistance(block), change)));
                        }
                        case Rules.MINING -> nextMining.put(block, (float) (change.op().equals("set") ? change.value() : nextMining.getOrDefault(block, 1F) * change.value()));
                        case Rules.PLACED -> {
                            Block target = change.op().equals("remove") ? Blocks.AIR : BuiltInRegistries.BLOCK.get(new ResourceLocation(change.target()));
                            nextPlaced.put(block, target.defaultBlockState());
                        }
                        default -> {
                        }
                    }
                }
            }
        }
        for (Rules.Rule rule : blockRules) if (!matched.containsKey(rule.id())) problems.add(RuleEngine.unmatched(rule, "blocks"));
        world.mining = nextMining;
        world.placed = nextPlaced;
        world.warned = false;
    }

    static synchronized void restoreBlocks() {
        HARDNESS.forEach(Access::destroySpeed);
        HARDNESS.clear();
        BLAST.forEach(Access::resistance);
        BLAST.clear();
    }

    public static float breakSpeed(BlockState state, float speed) {
        Map<Block, Float> current = ServerRules.current().world.mining;
        if (current.isEmpty()) return speed;
        Float factor = current.get(state.getBlock());
        return factor == null ? speed : speed * factor;
    }

    public static synchronized boolean hardness() {
        return !HARDNESS.isEmpty();
    }

    public static boolean mining() {
        return !ServerRules.current().world.mining.isEmpty();
    }

    public static boolean replacesBlocks() {
        return !ServerRules.current().world.placed.isEmpty();
    }

    public static int convert(LevelChunk chunk, boolean allowed) {
        State world = ServerRules.current().world;
        Map<Block, BlockState> current = world.placed;
        if (current.isEmpty()) return 0;
        if (!allowed) {
            if (!world.warned) Common.LOGGER.warn("Gear Balancer has rules that replace placed blocks, but allow_world_changes is off in config/gear_balancer/server.json. Nothing in the world was changed");
            world.warned = true;
            return 0;
        }
        int changed = 0;
        int minX = chunk.getPos().getMinBlockX();
        int minZ = chunk.getPos().getMinBlockZ();
        LevelChunkSection[] sections = chunk.getSections();
        for (int index = 0; index < sections.length; index++) {
            LevelChunkSection section = sections[index];
            if (section.hasOnlyAir() || !section.maybeHas(state -> current.containsKey(state.getBlock()))) continue;
            int baseY = chunk.getSectionYFromSectionIndex(index) << 4;
            for (int y = 0; y < 16; y++) for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++) {
                BlockState target = current.get(section.getBlockState(x, y, z).getBlock());
                if (target == null) continue;
                chunk.setBlockState(new BlockPos(minX + x, baseY + y, minZ + z), target, false);
                changed++;
            }
        }
        if (changed > 0) {
            chunk.setUnsaved(true);
            Common.LOGGER.debug("Gear Balancer replaced {} placed blocks in chunk {}", changed, chunk.getPos());
        }
        return changed;
    }

    static synchronized void recipes(ServerRules live, MinecraftServer server, List<Rules.Rule> rules, List<Rules.Problem> problems, boolean sendRecipes) {
        if (server == null) return;
        State world = live.world;
        Set<Item> removed = live.removal.sets.removed();
        RecipeManager manager = server.getRecipeManager();
        if (manager != world.lastManager) {
            world.lastManager = manager;
            world.originals = List.copyOf(manager.getRecipes());
            world.recipesChanged = false;
            world.recipesDone = false;
        }
        List<Rules.Rule> recipeRules = rules.stream().filter(rule -> rule.select().recipe()).toList();
        if (world.recipesDone && recipeRules.equals(world.lastRecipeRules) && removed.equals(world.lastRemoved)) {
            problems.addAll(world.lastProblems);
            return;
        }
        int problemsBefore = problems.size();
        world.recipesDone = false;
        if (recipeRules.isEmpty() && removed.isEmpty() && !world.recipesChanged) {
            remember(world, recipeRules, removed, problems, problemsBefore);
            return;
        }
        boolean anyRemoved = false;
        RegistryAccess access = server.registryAccess();
        List<Recipe<?>> out = new ArrayList<>();
        Map<String, Integer> matched = new HashMap<>();
        for (Recipe<?> recipe : world.originals) {
            Recipe<?> holder = recipe;
            ItemStack made;
            try {
                made = Objects.requireNonNullElse(recipe.getResultItem(access), ItemStack.EMPTY);
            } catch (RuntimeException broken) {
                made = ItemStack.EMPTY;
            }
            if (!made.isEmpty() && removed.contains(made.getItem())) {
                anyRemoved = true;
                continue;
            }
            if (recipeRules.isEmpty()) {
                out.add(holder);
                continue;
            }
            Set<String> ingredients = new HashSet<>();
            try {
                for (Ingredient ingredient : recipe.getIngredients()) for (ItemStack stack : ingredient.getItems()) ingredients.add(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString());
            } catch (RuntimeException broken) {
                if (LOGGED.first(recipe.getClass().getName())) Common.LOGGER.warn("Gear Balancer could not read the ingredients of recipe {}", holder.getId(), broken);
            }
            ResourceLocation type = BuiltInRegistries.RECIPE_TYPE.getKey(recipe.getType());
            String result = made.isEmpty() ? "" : BuiltInRegistries.ITEM.getKey(made.getItem()).toString();
            Rules.RecipeFacts facts = new Rules.RecipeFacts(holder.getId().toString(), type == null ? "" : type.toString(), result, ingredients);
            List<Rules.Change> changes = new ArrayList<>();
            for (Rules.Rule rule : recipeRules) if (rule.select().testRecipe(facts)) {
                matched.merge(rule.id(), 1, Integer::sum);
                changes.addAll(rule.changes());
            }
            if (changes.isEmpty()) {
                out.add(holder);
                continue;
            }
            if (changes.stream().anyMatch(change -> change.field().equals(Rules.RECIPE))) continue;
            try {
                JsonElement json = source(server, holder.getId());
                if (json == null) throw new IllegalStateException("its file was not found");
                for (Rules.Change change : changes) {
                    if (change.field().equals(Rules.INGREDIENT)) swap(json, change.target(), change.text(), true);
                    if (change.field().equals(Rules.RESULT) && json.isJsonObject()) {
                        JsonObject object = json.getAsJsonObject();
                        JsonObject output = object.get("result") instanceof JsonObject existing ? existing : new JsonObject();
                        output.remove("id");
                        output.addProperty("item", change.target());
                        if (change.value() >= 1) output.addProperty("count", (int) Math.round(change.value()));
                        object.add("result", output);
                    }
                }
                Recipe<?> next = RecipeManager.fromJson(holder.getId(), json.getAsJsonObject(), ICondition.IContext.EMPTY);
                out.add(next);
            } catch (RuntimeException broken) {
                problems.add(new Rules.Problem("", 0, "recipe " + holder.getId() + " could not be changed: " + broken.getMessage(), false));
                out.add(holder);
            }
        }
        for (Rules.Rule rule : recipeRules) if (!matched.containsKey(rule.id())) problems.add(RuleEngine.unmatched(rule, "recipes"));
        if (recipeRules.isEmpty() && !anyRemoved && !world.recipesChanged) {
            remember(world, recipeRules, removed, problems, problemsBefore);
            return;
        }
        manager.replaceRecipes(out);
        world.recipesChanged = !recipeRules.isEmpty() || anyRemoved;
        if (sendRecipes) send(server, manager);
        remember(world, recipeRules, removed, problems, problemsBefore);
    }

    private static JsonElement source(MinecraftServer server, ResourceLocation id) {
        Optional<Resource> found = server.getResourceManager().getResource(new ResourceLocation(id.getNamespace(), "recipes/" + id.getPath() + ".json"));
        if (found.isEmpty()) return null;
        try (java.io.Reader reader = found.get().openAsReader()) {
            return JsonParser.parseReader(reader);
        } catch (Exception broken) {
            return null;
        }
    }

    private static void send(MinecraftServer server, RecipeManager manager) {
        ClientboundUpdateRecipesPacket packet = new ClientboundUpdateRecipesPacket(manager.getRecipes());
        for (ServerPlayer player : server.getPlayerList().getPlayers()) player.connection.send(packet);
    }

    private static void remember(State world, List<Rules.Rule> recipeRules, Set<Item> removed, List<Rules.Problem> problems, int from) {
        world.recipesDone = true;
        world.lastRecipeRules = recipeRules;
        world.lastRemoved = removed;
        world.lastProblems = List.copyOf(problems.subList(from, problems.size()));
    }

    private static void swap(JsonElement json, String from, String to, boolean top) {
        if (json.isJsonObject()) {
            JsonObject object = json.getAsJsonObject();
            for (String key : new ArrayList<>(object.keySet())) {
                if (top && key.equals("result")) continue;
                JsonElement value = object.get(key);
                if ((key.equals("item") || key.equals("id")) && value.isJsonPrimitive() && value.getAsString().equals(from)) object.addProperty(key, to);
                else if (key.equals("tag") && from.startsWith("#") && value.isJsonPrimitive() && value.getAsString().equals(from.substring(1))) {
                    object.remove("tag");
                    if (to.startsWith("#")) object.addProperty("tag", to.substring(1));
                    else object.addProperty("item", to);
                } else swap(value, from, to, false);
            }
        } else if (json.isJsonArray()) {
            JsonArray array = json.getAsJsonArray();
            for (int index = 0; index < array.size(); index++) {
                JsonElement value = array.get(index);
                if (value.isJsonPrimitive() && value.getAsString().equals(from)) array.set(index, new JsonPrimitive(to));
                else swap(value, from, to, false);
            }
        }
    }
}
