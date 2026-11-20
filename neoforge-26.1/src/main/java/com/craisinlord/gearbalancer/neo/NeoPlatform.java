package com.craisinlord.gearbalancer.neo;

import com.craisinlord.gearbalancer.Platform;
import com.craisinlord.gearbalancer.core.StatLine;
import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.TreeMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.enchantment.Enchantable;
import net.neoforged.fml.ModList;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.common.PercentageAttribute;
import net.neoforged.neoforge.network.PacketDistributor;

final class NeoPlatform implements Platform {
    static Consumer<CustomPacketPayload> toServer = payload -> { };
    private static final Field SCALE = scaleField();

    @Override
    public Path gameFolder() {
        return FMLPaths.GAMEDIR.get();
    }

    @Override
    public Path configFolder() {
        return FMLPaths.CONFIGDIR.get();
    }

    @Override
    public Map<String, String> mods() {
        Map<String, String> out = new TreeMap<>();
        ModList.get().getMods().forEach(mod -> out.put(mod.getModId(), mod.getVersion().toString()));
        return out;
    }

    @Override
    public String modName(String id) {
        return ModList.get().getModContainerById(id).map(mod -> mod.getModInfo().getDisplayName()).orElse(id);
    }

    @Override
    public ItemAttributeModifiers baseModifiers(ItemStack stack) {
        ItemAttributeModifiers component = stack.getOrDefault(DataComponents.ATTRIBUTE_MODIFIERS, ItemAttributeModifiers.EMPTY);
        return component.modifiers().isEmpty() ? stack.getItem().getDefaultAttributeModifiers(stack) : component;
    }

    @Override
    public ItemAttributeModifiers finalModifiers(ItemStack stack) {
        return stack.getAttributeModifiers();
    }

    @Override
    public int enchantability(ItemStack stack) {
        Enchantable enchantable = stack.get(DataComponents.ENCHANTABLE);
        return enchantable == null ? 0 : enchantable.value();
    }

    @Override
    public boolean hasCurios() {
        return false;
    }

    @Override
    public void readCurios(ItemStack stack, LivingEntity wearer, List<StatLine> out) {
    }

    @Override
    public double percentScale(String attribute) {
        Identifier id = Identifier.tryParse(attribute);
        if (id == null || id.getNamespace().equals("minecraft")) return 0;
        Attribute found = BuiltInRegistries.ATTRIBUTE.getValue(id);
        if (!(found instanceof PercentageAttribute percent)) return 0;
        if (SCALE == null) return 100;
        try {
            return SCALE.getDouble(percent);
        } catch (IllegalAccessException | RuntimeException missing) {
            return 100;
        }
    }

    private static Field scaleField() {
        try {
            Field field = PercentageAttribute.class.getDeclaredField("scaleFactor");
            field.setAccessible(true);
            return field;
        } catch (ReflectiveOperationException | RuntimeException missing) {
            return null;
        }
    }

    @Override
    public CompoundTag persistentData(Entity entity) {
        return entity.getPersistentData();
    }

    @Override
    public CompoundTag persistentDataIfPresent(Entity entity) {
        return entity.persistentData;
    }

    @Override
    public boolean hasChannel(ServerPlayer player, CustomPacketPayload.Type<?> type) {
        return player.connection.hasChannel(type);
    }

    @Override
    public void send(ServerPlayer player, CustomPacketPayload payload) {
        PacketDistributor.sendToPlayer(player, payload);
    }

    @Override
    public void sendToServer(CustomPacketPayload payload) {
        toServer.accept(payload);
    }
}
