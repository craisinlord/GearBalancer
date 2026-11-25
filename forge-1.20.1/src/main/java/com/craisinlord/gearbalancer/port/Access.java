package com.craisinlord.gearbalancer.port;

import java.lang.reflect.Field;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraftforge.fml.util.ObfuscationReflectionHelper;

public final class Access {
    private static final Field MAX_DAMAGE = field(Item.class, "f_41371_");
    private static final Field MAX_STACK = field(Item.class, "f_41370_");
    private static final Field FOOD = field(Item.class, "f_41380_");
    private static final Field FIRE = field(Item.class, "f_41372_");
    private static final Field EXPLOSION_RADIUS = field(Creeper.class, "f_32272_");
    private static final Field DESTROY_SPEED = field(BlockBehaviour.BlockStateBase.class, "f_60599_");
    private static final Field RESISTANCE = field(BlockBehaviour.class, "f_60444_");
    private static final Field TAB_PARAMETERS = field(CreativeModeTabs.class, "f_268496_");
    private static final Field PERSISTENT_DATA = field(Entity.class, "persistentData");

    private Access() {
    }

    private static Field field(Class<?> owner, String name) {
        Field field = ObfuscationReflectionHelper.findField(owner, name);
        field.setAccessible(true);
        return field;
    }

    private static void set(Field field, Object owner, Object value) {
        try {
            field.set(owner, value);
        } catch (IllegalAccessException broken) {
            throw new IllegalStateException(broken);
        }
    }

    private static Object get(Field field, Object owner) {
        try {
            return field.get(owner);
        } catch (IllegalAccessException broken) {
            throw new IllegalStateException(broken);
        }
    }

    public static void item(Item item, int maxDamage, int maxStack, FoodProperties food, boolean fire) {
        set(MAX_DAMAGE, item, maxDamage);
        set(MAX_STACK, item, maxStack);
        set(FOOD, item, food);
        set(FIRE, item, fire);
    }

    public static CompoundTag persistentData(Entity entity) {
        return (CompoundTag) get(PERSISTENT_DATA, entity);
    }

    public static int explosionRadius(Creeper creeper) {
        return (int) get(EXPLOSION_RADIUS, creeper);
    }

    public static void explosionRadius(Creeper creeper, int radius) {
        set(EXPLOSION_RADIUS, creeper, radius);
    }

    public static float destroySpeed(BlockBehaviour.BlockStateBase state) {
        return (float) get(DESTROY_SPEED, state);
    }

    public static void destroySpeed(BlockBehaviour.BlockStateBase state, float speed) {
        set(DESTROY_SPEED, state, speed);
    }

    public static float resistance(BlockBehaviour block) {
        return (float) get(RESISTANCE, block);
    }

    public static void resistance(BlockBehaviour block, float value) {
        set(RESISTANCE, block, value);
    }

    public static void clearTabParameters() {
        set(TAB_PARAMETERS, null, null);
    }
}
