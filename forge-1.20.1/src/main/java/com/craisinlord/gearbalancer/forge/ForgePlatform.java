package com.craisinlord.gearbalancer.forge;

import com.craisinlord.gearbalancer.Platform;
import com.craisinlord.gearbalancer.core.RuleMath;
import com.craisinlord.gearbalancer.core.StatLine;
import com.craisinlord.gearbalancer.port.Access;
import com.craisinlord.gearbalancer.port.ItemAttributeModifiers;
import com.craisinlord.gearbalancer.rules.RuleEngine;
import com.craisinlord.gearbalancer.sync.Payloads;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.loading.FMLPaths;

final class ForgePlatform implements Platform {
    private static final String PERCENT = "dev.shadowsoffire.attributeslib.impl.PercentBasedAttribute";
    private final boolean curios = ModList.get().isLoaded("curios");
    private final boolean guns = ModList.get().isLoaded("scguns");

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
        return ItemAttributeModifiers.base(stack);
    }

    @Override
    public ItemAttributeModifiers finalModifiers(ItemStack stack) {
        return ItemAttributeModifiers.finals(stack);
    }

    @Override
    public int enchantability(ItemStack stack) {
        return stack.getEnchantmentValue();
    }

    @Override
    public boolean hasCurios() {
        return curios;
    }

    @Override
    public void readCurios(ItemStack stack, LivingEntity wearer, List<StatLine> out) {
        if (curios) CuriosCompat.read(stack, wearer, out);
    }

    @Override
    public boolean wearCurio(LivingEntity wearer, String slot, ItemStack stack) {
        return curios && CuriosCompat.wear(wearer, slot, stack);
    }

    @Override
    public void clearCurios(LivingEntity wearer) {
        if (curios) CuriosCompat.clear(wearer);
    }

    @Override
    public void refreshCurios(ServerPlayer player, boolean add) {
        if (curios) CuriosCompat.refresh(player, add);
    }

    @Override
    public double percentScale(String attribute) {
        if (attribute.startsWith("minecraft:")) return 0;
        Attribute found = RuleEngine.holder(attribute);
        if (found == null) return 0;
        for (Class<?> type = found.getClass(); type != null && type != Attribute.class; type = type.getSuperclass()) if (type.getName().equals(PERCENT)) return 100;
        return 0;
    }

    @Override
    public Map<String, Double> readGun(Item item) {
        return guns ? GunCompat.read(item) : Map.of();
    }

    @Override
    public Map<String, Double> gunOriginal(Item item) {
        return guns ? GunCompat.original(item) : Map.of();
    }

    @Override
    public Map<String, Map<String, Double>> gunOriginals() {
        return guns ? GunCompat.originals() : Map.of();
    }

    @Override
    public void applyGuns(Map<Item, List<RuleMath.Step>> fields, MinecraftServer server, boolean send) {
        if (guns) GunCompat.apply(fields, server, send);
    }

    @Override
    public CompoundTag persistentData(Entity entity) {
        return entity.getPersistentData();
    }

    @Override
    public CompoundTag persistentDataIfPresent(Entity entity) {
        return Access.persistentData(entity);
    }

    @Override
    public boolean hasChannel(ServerPlayer player, Payloads.Kind<?> type) {
        return ForgeNetwork.present(player);
    }

    @Override
    public void send(ServerPlayer player, Payloads.Payload payload) {
        ForgeNetwork.send(player, payload);
    }

    @Override
    public void sendToServer(Payloads.Payload payload) {
        ForgeNetwork.sendToServer(payload);
    }
}
