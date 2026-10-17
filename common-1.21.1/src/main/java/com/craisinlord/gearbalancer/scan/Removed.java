package com.craisinlord.gearbalancer.scan;

import com.craisinlord.gearbalancer.Common;
import com.craisinlord.gearbalancer.Platform;
import com.craisinlord.gearbalancer.core.RemoverRules;
import com.craisinlord.gearbalancer.rules.Removal;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Consumer;
import java.util.stream.Stream;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

public final class Removed {
    private static final TagKey<Item> HIDDEN = TagKey.create(Registries.ITEM, ResourceLocation.fromNamespaceAndPath("c", "hidden_from_recipe_viewers"));

    private final RemoverRules remover = new RemoverRules();
    private final Map<String, TagKey<Item>> tags = new HashMap<>();

    public Removed() {
        this(Platform.get().configFolder());
    }

    public Removed(Path config) {
        read(config.resolve("reliable_remover.json"), remover::blacklist);
        Path folder = config.resolve("reliable_remover");
        if (Files.isDirectory(folder)) {
            try (Stream<Path> files = Files.list(folder)) {
                files.filter(file -> file.getFileName().toString().endsWith(".json")).sorted().forEach(file -> read(file, remover::rules));
            } catch (IOException broken) {
                Common.LOGGER.warn("Could not list {}", folder, broken);
            }
        }
        for (String tag : remover.tags()) {
            ResourceLocation id = ResourceLocation.tryParse(tag);
            if (id != null) tags.put(tag, TagKey.create(Registries.ITEM, id));
        }
    }

    private void read(Path file, Consumer<String> into) {
        int before = remover.problems().size();
        try {
            into.accept(Common.read(file));
        } catch (RuntimeException broken) {
            Common.LOGGER.warn("Could not read {}", file, broken);
        }
        for (String problem : remover.problems().subList(before, remover.problems().size())) Common.LOGGER.warn("Gear Balancer rules: {} warning: {}", file, problem);
    }

    public boolean test(String id, ItemStack stack) {
        return remover.test(id, tag -> {
            TagKey<Item> key = tags.get(tag);
            return key != null && stack.is(key);
        }) || stack.is(HIDDEN) || Removal.hidden(stack.getItem());
    }
}
