package com.craisinlord.gearbalancer;

import com.craisinlord.gearbalancer.core.RuleMath;
import com.craisinlord.gearbalancer.core.StatLine;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemAttributeModifiers;

public interface Platform {
    Path gameFolder();

    Path configFolder();

    Map<String, String> mods();

    String modName(String id);

    ItemAttributeModifiers baseModifiers(ItemStack stack);

    ItemAttributeModifiers finalModifiers(ItemStack stack);

    int enchantability(ItemStack stack);

    boolean hasCurios();

    void readCurios(ItemStack stack, LivingEntity wearer, List<StatLine> out);

    default boolean wearCurio(LivingEntity wearer, String slot, ItemStack stack) {
        return false;
    }

    default void clearCurios(LivingEntity wearer) {
    }

    default void refreshCurios(ServerPlayer player, boolean add) {
    }

    default double percentScale(String attribute) {
        return 0;
    }

    default String methodName(String name) {
        return name;
    }

    default Map<String, Double> readGun(Item item) {
        return Map.of();
    }

    default Map<String, Double> gunOriginal(Item item) {
        return Map.of();
    }

    default Map<String, Map<String, Double>> gunOriginals() {
        return Map.of();
    }

    default void applyGuns(Map<Item, List<RuleMath.Step>> fields, MinecraftServer server, boolean send) {
    }

    CompoundTag persistentData(Entity entity);

    CompoundTag persistentDataIfPresent(Entity entity);

    boolean hasChannel(ServerPlayer player, CustomPacketPayload.Type<?> type);

    void send(ServerPlayer player, CustomPacketPayload payload);

    void sendToServer(CustomPacketPayload payload);

    static void set(Platform platform) {
        Common.platform = platform;
    }

    static Platform get() {
        return Common.platform;
    }
}
