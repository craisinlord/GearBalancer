package com.craisinlord.gearbalancer.fabric;

import com.craisinlord.gearbalancer.Common;
import com.craisinlord.gearbalancer.Platform;
import com.craisinlord.gearbalancer.rules.RuleEngine;
import java.nio.file.Path;
import java.util.Map;
import java.util.function.Consumer;
import java.util.TreeMap;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.enchantment.Enchantable;

final class FabricPlatform implements Platform {
    static Consumer<CustomPacketPayload> toServer = payload -> { };
    static final AttachmentType<CompoundTag> DATA = AttachmentRegistry.create(Identifier.fromNamespaceAndPath(Common.ID, "data"),
            builder -> builder.persistent(CompoundTag.CODEC).initializer(CompoundTag::new));

    @Override
    public Path gameFolder() {
        return FabricLoader.getInstance().getGameDir();
    }

    @Override
    public Path configFolder() {
        return FabricLoader.getInstance().getConfigDir();
    }

    @Override
    public Map<String, String> mods() {
        Map<String, String> out = new TreeMap<>();
        FabricLoader.getInstance().getAllMods().forEach(mod -> out.put(mod.getMetadata().getId(), mod.getMetadata().getVersion().getFriendlyString()));
        return out;
    }

    @Override
    public String modName(String id) {
        return FabricLoader.getInstance().getModContainer(id).map(mod -> mod.getMetadata().getName()).orElse(id);
    }

    @Override
    public ItemAttributeModifiers baseModifiers(ItemStack stack) {
        return stack.getOrDefault(DataComponents.ATTRIBUTE_MODIFIERS, ItemAttributeModifiers.EMPTY);
    }

    @Override
    public ItemAttributeModifiers finalModifiers(ItemStack stack) {
        return modify(stack, baseModifiers(stack));
    }

    static ItemAttributeModifiers modify(ItemStack stack, ItemAttributeModifiers modifiers) {
        return RuleEngine.modify(stack, modifiers);
    }

    @Override
    public int enchantability(ItemStack stack) {
        Enchantable enchantable = stack.get(DataComponents.ENCHANTABLE);
        return enchantable == null ? 0 : enchantable.value();
    }

    @Override
    public CompoundTag persistentData(Entity entity) {
        return entity.getAttachedOrCreate(DATA);
    }

    @Override
    public CompoundTag persistentDataIfPresent(Entity entity) {
        return entity.getAttached(DATA);
    }

    @Override
    public boolean hasChannel(ServerPlayer player, CustomPacketPayload.Type<?> type) {
        return ServerPlayNetworking.canSend(player, type);
    }

    @Override
    public void send(ServerPlayer player, CustomPacketPayload payload) {
        ServerPlayNetworking.send(player, payload);
    }

    @Override
    public void sendToServer(CustomPacketPayload payload) {
        toServer.accept(payload);
    }
}
