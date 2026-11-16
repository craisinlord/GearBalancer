package com.craisinlord.gearbalancer.fabric;

import com.craisinlord.gearbalancer.Common;
import com.craisinlord.gearbalancer.Platform;
import com.craisinlord.gearbalancer.core.StatLine;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemAttributeModifiers;

final class FabricPlatform implements Platform {
    static final AttachmentType<CompoundTag> DATA = AttachmentRegistry.createPersistent(ResourceLocation.fromNamespaceAndPath(Common.ID, "data"), CompoundTag.CODEC);
    static final boolean ACCESSORIES = FabricLoader.getInstance().isModLoaded("accessories");
    static Consumer<CustomPacketPayload> toServer = payload -> { };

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
    public String methodName(String name) {
        return Intermediary.METHODS.getOrDefault(name, name);
    }

    @Override
    @SuppressWarnings("deprecation")
    public ItemAttributeModifiers baseModifiers(ItemStack stack) {
        ItemAttributeModifiers component = stack.getOrDefault(DataComponents.ATTRIBUTE_MODIFIERS, ItemAttributeModifiers.EMPTY);
        return component.modifiers().isEmpty() ? stack.getItem().getDefaultAttributeModifiers() : component;
    }

    @Override
    public ItemAttributeModifiers finalModifiers(ItemStack stack) {
        return FabricRules.apply(stack, baseModifiers(stack));
    }

    @Override
    public int enchantability(ItemStack stack) {
        return stack.getItem().getEnchantmentValue();
    }

    @Override
    public boolean hasCurios() {
        return ACCESSORIES;
    }

    @Override
    public void readCurios(ItemStack stack, LivingEntity wearer, List<StatLine> out) {
        if (ACCESSORIES) AccessoriesCompat.read(stack, wearer, out);
    }

    @Override
    public boolean wearCurio(LivingEntity wearer, String slot, ItemStack stack) {
        return ACCESSORIES && AccessoriesCompat.wear(wearer, slot, stack);
    }

    @Override
    public void clearCurios(LivingEntity wearer) {
        if (ACCESSORIES) AccessoriesCompat.clear(wearer);
    }

    @Override
    public void refreshCurios(ServerPlayer player, boolean add) {
        if (ACCESSORIES) AccessoriesCompat.refresh(player, add);
    }

    @Override
    public CompoundTag persistentData(Entity entity) {
        CompoundTag data = entity.getAttached(DATA);
        if (data == null) {
            data = new CompoundTag();
            entity.setAttached(DATA, data);
        }
        return data;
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
