package com.craisinlord.gearbalancer.scan;

import com.craisinlord.gearbalancer.Common;
import com.craisinlord.gearbalancer.Platform;
import com.craisinlord.gearbalancer.core.Bows;
import com.craisinlord.gearbalancer.core.Entry;
import com.craisinlord.gearbalancer.core.Guns;
import com.craisinlord.gearbalancer.core.Keys;
import com.craisinlord.gearbalancer.core.Marks;
import com.craisinlord.gearbalancer.core.Once;
import com.craisinlord.gearbalancer.core.Projectiles;
import com.craisinlord.gearbalancer.core.Slots;
import com.craisinlord.gearbalancer.core.StatLine;
import com.craisinlord.gearbalancer.core.StatMath;
import com.craisinlord.gearbalancer.rules.ProjectileRules;
import com.craisinlord.gearbalancer.rules.RuleEngine;
import com.craisinlord.gearbalancer.rules.ToolRules;
import com.craisinlord.gearbalancer.sync.GunOriginals;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.RangedAttribute;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.AnimalArmorItem;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ArrowItem;
import net.minecraft.world.item.AxeItem;
import net.minecraft.world.item.DiggerItem;
import net.minecraft.world.item.ElytraItem;
import net.minecraft.world.item.Equipable;
import net.minecraft.world.item.HoeItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.MaceItem;
import net.minecraft.world.item.PickaxeItem;
import net.minecraft.world.item.ProjectileWeaponItem;
import net.minecraft.world.item.ShearsItem;
import net.minecraft.world.item.ShieldItem;
import net.minecraft.world.item.ShovelItem;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.TieredItem;
import net.minecraft.world.item.TridentItem;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.level.block.Blocks;

public final class Reader {
    private static final Pattern WEAPON_NAME = Pattern.compile("(Gauntlet|Staff|Scepter|Sceptre|Wand|Weapon|Spear|Sword|Blade|Hammer|Dagger|Scythe|Axe)(?![a-z])");
    private static final Pattern RANGED_NAME = Pattern.compile("(Gun|Blaster|Launcher|Cannon|Rifle|Pistol|Shotgun|Taser|Bow|Crossbow|Shooter|Grenade)(?![a-z])");
    private static final Pattern TIER_PREFIX = Pattern.compile("^incorrect_for_");
    private static final Pattern TIER_SUFFIX = Pattern.compile("_tools?$");
    private static final TagKey<Item> MELEE = tag("tools/melee_weapon");
    private static final TagKey<Item> RANGED = tag("tools/ranged_weapon");
    private static final Once LOGGED = new Once();
    private static final Map<String, Double> BASES = new ConcurrentHashMap<>();
    private static final Map<Attribute, String> NAMES = new ConcurrentHashMap<>();

    private Reader() {
    }

    private static TagKey<Item> tag(String path) {
        return TagKey.create(Registries.ITEM, ResourceLocation.fromNamespaceAndPath("c", path));
    }

    public static Entry read(Item item, ItemStack stack, int variant, LivingEntity wearer) {
        ResourceLocation key = BuiltInRegistries.ITEM.getKey(item);
        Entry entry = new Entry();
        entry.id = key.toString();
        entry.mod = key.getNamespace();
        entry.variant = variant;
        entry.itemClass = item.getClass().getName();
        try {
            entry.marks.addAll(HookScan.marks(item));
            reasons(entry, item, stack);
            attributes(entry, stack);
            curios(entry, stack, wearer);
            gun(entry, item, stack);
            bow(entry, item);
            arrow(entry, item, stack, wearer);
            trident(entry, item);
            ProjectileRules.read(entry, item);
            kinds(entry, item, stack);
            if (!entry.reasons.isEmpty()) details(entry, item, stack, wearer);
            ToolRules.read(entry, item);
        } catch (Throwable broken) {
            fail(entry, "read", broken);
            entry.failed = true;
            if (entry.reasons.isEmpty()) entry.reasons.add("reader_failed");
        }
        return entry;
    }

    private static void fail(Entry entry, String stage, Throwable broken) {
        if (broken instanceof OutOfMemoryError fatal) throw fatal;
        if (entry.error.isEmpty()) entry.error = stage + ": " + broken;
        if (LOGGED.first(stage + " " + entry.itemClass)) Common.LOGGER.warn("Could not read {} ({})", entry.id, stage, broken);
    }

    public static int failuresLogged() {
        return LOGGED.size();
    }

    private static void reasons(Entry entry, Item item, ItemStack stack) {
        if (stack.getMaxDamage() > 0) entry.reasons.add("durability");
        if (stack.has(DataComponents.TOOL)) entry.reasons.add("tool");
        if (item instanceof TieredItem || item instanceof ArmorItem || item instanceof ShieldItem || item instanceof ElytraItem
                || item instanceof ProjectileWeaponItem || item instanceof TridentItem || item instanceof MaceItem || item instanceof ShearsItem) {
            entry.reasons.add("class");
        }
        for (String mark : entry.marks) if (Marks.COMBAT_HOOKS.contains(mark)) entry.reasons.add("hook");
    }

    private static void attributes(Entry entry, ItemStack stack) {
        entry.shownInTooltip = stack.getOrDefault(DataComponents.ATTRIBUTE_MODIFIERS, ItemAttributeModifiers.EMPTY).showInTooltip();
        try {
            entry.before.addAll(lines(Platform.get().baseModifiers(stack)));
        } catch (Throwable broken) {
            fail(entry, "default attributes", broken);
            entry.marks.add(Marks.PARTLY_UNREAD);
        }
        try {
            entry.after.addAll(lines(Platform.get().finalModifiers(stack)));
            if (RuleEngine.current().attributes().containsKey(stack.getItem())) entry.ruleless.addAll(lines(RuleEngine.withoutRules(() -> Platform.get().finalModifiers(stack))));
        } catch (Throwable broken) {
            fail(entry, "attributes", broken);
            entry.failed = true;
        }
        if (!entry.failed && !same(entry.before, entry.after)) entry.marks.add(Marks.CHANGED);
        if (!entry.before.isEmpty() || !entry.after.isEmpty()) entry.reasons.add("attributes");
        if (!entry.failed && stack.isDamageableItem() && stack.getMaxDamage() > 1) {
            try {
                ItemStack worn = stack.copy();
                worn.setDamageValue(worn.getMaxDamage() / 2);
                if (!same(entry.after, lines(Platform.get().finalModifiers(worn)))) entry.marks.add(Marks.STACK);
            } catch (Throwable broken) {
                fail(entry, "damaged attributes", broken);
                entry.marks.add(Marks.PARTLY_UNREAD);
            }
        }
    }

    public static List<StatLine> lines(ItemAttributeModifiers modifiers) {
        List<StatLine> out = new ArrayList<>();
        for (ItemAttributeModifiers.Entry each : modifiers.modifiers()) out.add(line(each));
        return out;
    }

    public static StatLine line(ItemAttributeModifiers.Entry entry) {
        return line(entry.slot().getSerializedName(), entry.attribute(), entry.modifier());
    }

    public static StatLine line(String slot, Holder<Attribute> attribute, AttributeModifier modifier) {
        return new StatLine(slot, name(attribute), op(modifier.operation()), modifier.amount(), modifier.id().toString());
    }

    public static Set<String> tags(Holder<?> holder) {
        Set<String> out = new HashSet<>();
        holder.tags().forEach(tag -> out.add(tag.location().toString()));
        return out;
    }

    public static String name(Holder<Attribute> attribute) {
        String known = NAMES.get(attribute.value());
        if (known != null) return known;
        String name = attribute.unwrapKey().map(key -> key.location().toString()).orElseGet(() -> {
            ResourceLocation id = BuiltInRegistries.ATTRIBUTE.getKey(attribute.value());
            return id == null ? attribute.value().getDescriptionId() : id.toString();
        });
        NAMES.put(attribute.value(), name);
        return name;
    }

    public static StatLine.Op op(AttributeModifier.Operation operation) {
        return switch (operation) {
            case ADD_VALUE -> StatLine.Op.ADD;
            case ADD_MULTIPLIED_BASE -> StatLine.Op.MULTIPLY_BASE;
            case ADD_MULTIPLIED_TOTAL -> StatLine.Op.MULTIPLY_TOTAL;
        };
    }

    private static void curios(Entry entry, ItemStack stack, LivingEntity wearer) {
        if (!Platform.get().hasCurios() || wearer == null) return;
        int before = entry.curios.size();
        try {
            Platform.get().readCurios(stack, wearer, entry.curios);
            if (RuleEngine.current().curios().containsKey(stack.getItem())) {
                List<StatLine> plain = new ArrayList<>();
                RuleEngine.withoutRules(() -> {
                    Platform.get().readCurios(stack, wearer, plain);
                    return null;
                });
                entry.rulelessCurios.addAll(plain);
            }
        } catch (Throwable broken) {
            fail(entry, "curios", broken);
            entry.marks.add(Marks.CURIO_UNREAD);
        }
        if (entry.curios.size() > before) entry.reasons.add("curio");
    }

    private static void gun(Entry entry, Item item, ItemStack stack) {
        try {
            Map<String, Double> values = Platform.get().readGun(item);
            boolean own = values.isEmpty();
            if (own) values = GunRead.read(item, stack);
            if (values.isEmpty()) return;
            values.forEach((key, value) -> plain(entry, key, value));
            Map<String, Double> original = own ? values : Platform.get().gunOriginal(item);
            if (original.isEmpty()) original = GunOriginals.remote(entry.id);
            if (original != null) entry.rulelessPlain.putAll(original);
            entry.reasons.add("gun");
            entry.kinds.add("ranged");
            entry.kinds.add("gun");
        } catch (Throwable broken) {
            fail(entry, "gun", broken);
            entry.marks.add(Marks.PARTLY_UNREAD);
        }
    }

    private static void bow(Entry entry, Item item) {
        if (Guns.is(entry)) return;
        try {
            Map<String, Double> values = BowRead.read(item);
            if (values.isEmpty()) return;
            values.forEach((key, value) -> plain(entry, key, value));
            entry.rulelessPlain.putAll(values);
            entry.kinds.add("ranged");
        } catch (Throwable broken) {
            fail(entry, "bow", broken);
        }
    }

    private static void trident(Entry entry, Item item) {
        if (item.getClass() == TridentItem.class) entry.plain.put(Bows.TRIDENT, Projectiles.TRIDENT_BASE);
    }

    private static void arrow(Entry entry, Item item, ItemStack stack, LivingEntity wearer) {
        if (!(item instanceof ArrowItem arrow) || wearer == null) return;
        try {
            AbstractArrow shot = arrow.createArrow(wearer.level(), stack.copyWithCount(1), wearer, new ItemStack(Items.BOW));
            double base = shot.getBaseDamage();
            if (!(base > 0)) return;
            entry.plain.put(Bows.ARROW_ITEM, base);
            entry.reasons.add("arrow");
        } catch (Throwable broken) {
            fail(entry, "arrow", broken);
        }
    }

    private static boolean bodyOnly(Entry entry) {
        boolean any = false;
        for (StatLine line : entry.after) {
            if (!line.attribute().equals(Keys.ARMOR)) continue;
            if (!line.slot().equals("body")) return false;
            any = true;
        }
        return any;
    }

    private static void kinds(Entry entry, Item item, ItemStack stack) {
        boolean pureTool = item instanceof PickaxeItem || item instanceof ShovelItem || item instanceof HoeItem || item instanceof ShearsItem
                || stack.is(ItemTags.PICKAXES) || stack.is(ItemTags.SHOVELS) || stack.is(ItemTags.HOES);
        boolean hits = entry.after.stream().anyMatch(line -> line.attribute().equals(Keys.DAMAGE) && Slots.matches(line.slot(), "mainhand"));
        boolean guards = entry.after.stream().anyMatch(line -> line.attribute().equals(Keys.ARMOR) && !Slots.matches(line.slot(), "mainhand"));
        if (pureTool || item instanceof DiggerItem || stack.is(ItemTags.AXES) || stack.has(DataComponents.TOOL) && !(item instanceof SwordItem)) entry.kinds.add("tool");
        if (item instanceof SwordItem || item instanceof AxeItem || item instanceof TridentItem || item instanceof MaceItem
                || stack.is(ItemTags.SWORDS) || stack.is(ItemTags.AXES) || stack.is(MELEE) || hits && !pureTool) entry.kinds.add("melee");
        if (item instanceof ProjectileWeaponItem || item instanceof TridentItem || stack.is(RANGED)) entry.kinds.add("ranged");
        if (item instanceof ShieldItem) entry.kinds.add("shield");
        if (entry.reasons.contains("arrow")) entry.kinds.add("arrow");
        if (item instanceof AnimalArmorItem || bodyOnly(entry)) entry.kinds.add("animal_armor");
        else if (item instanceof ArmorItem || guards) entry.kinds.add("armor");
        if (!entry.curios.isEmpty()) entry.kinds.add("curio");
        if (entry.kinds.isEmpty() && named(item.getClass(), RANGED_NAME)) entry.kinds.add("ranged_guess");
        if (entry.kinds.isEmpty() && named(item.getClass(), WEAPON_NAME)) entry.kinds.add("weapon_guess");
        if (entry.kinds.isEmpty()) entry.kinds.add(entry.reasons.contains("hook") ? "hook_only" : "other");
    }

    private static boolean named(Class<?> type, Pattern pattern) {
        for (Class<?> each = type; each != null && each != Item.class; each = each.getSuperclass()) {
            if (pattern.matcher(each.getSimpleName()).find()) return true;
        }
        return false;
    }

    private interface Piece {
        void read();
    }

    private static void soft(Entry entry, String stage, Piece piece) {
        try {
            piece.read();
        } catch (Throwable broken) {
            fail(entry, stage, broken);
        }
    }

    private static void details(Entry entry, Item item, ItemStack stack, LivingEntity wearer) {
        soft(entry, "base values", () -> {
            for (StatLine line : entry.after) {
                if (!Keys.WITH_PLAYER_BASE.contains(line.attribute())) continue;
                entry.bases.put(line.attribute(), base(line.attribute(), wearer));
                Holder<Attribute> attribute = RuleEngine.holder(line.attribute());
                if (attribute != null && attribute.value() instanceof RangedAttribute ranged && ranged.getMaxValue() < Double.MAX_VALUE) entry.caps.put(line.attribute(), ranged.getMaxValue());
            }
            if (entry.bases.containsKey(Keys.DAMAGE)) entry.bases.putIfAbsent(Keys.SPEED, base(Keys.SPEED, wearer));
        });
        soft(entry, "name", () -> entry.name = stack.getHoverName().getString());
        soft(entry, "mod name", () -> entry.modName = Platform.get().modName(entry.mod));
        soft(entry, "tags", () -> stack.getTags().forEach(tag -> entry.tags.add(tag.location().toString())));
        soft(entry, "slot", () -> {
            Equipable equipable = Equipable.get(stack);
            if (equipable != null) entry.wornSlot = equipable.getEquipmentSlot().getName();
        });
        soft(entry, "tier", () -> {
            if (item instanceof TieredItem tiered) {
                if (tiered.getTier() == null || tiered.getTier().getIncorrectBlocksForDrops() == null) return;
                String path = tiered.getTier().getIncorrectBlocksForDrops().location().getPath();
                entry.tier = TIER_SUFFIX.matcher(TIER_PREFIX.matcher(path).replaceFirst("")).replaceFirst("");
            } else if (item instanceof ArmorItem armor) {
                entry.tier = armor.getMaterial().unwrapKey().map(key -> key.location().getPath()).orElse("");
            }
        });
        soft(entry, "durability", () -> {
            if (stack.getMaxDamage() > 0) plain(entry, Keys.DURABILITY, stack.getMaxDamage());
        });
        soft(entry, "stack size", () -> plain(entry, Keys.STACK, stack.getMaxStackSize()));
        soft(entry, "enchantability", () -> {
            int enchantability = Platform.get().enchantability(stack);
            if (enchantability > 0) plain(entry, Keys.ENCHANT, enchantability);
        });
        soft(entry, "food", () -> {
            FoodProperties food = stack.get(DataComponents.FOOD);
            if (food == null) return;
            plain(entry, Keys.FOOD, food.nutrition());
            plain(entry, Keys.SATURATION, food.saturation());
        });
        soft(entry, "fire resistance", () -> {
            if (stack.has(DataComponents.FIRE_RESISTANT)) plain(entry, Keys.FIRE, 1);
        });
        soft(entry, "original fields", () -> {
            DataComponentMap original = RuleEngine.original(stack.getItem());
            if (original == null) return;
            Integer damage = original.get(DataComponents.MAX_DAMAGE);
            if (damage != null) entry.rulelessPlain.put(Keys.DURABILITY, (double) damage);
            entry.rulelessPlain.put(Keys.STACK, (double) original.getOrDefault(DataComponents.MAX_STACK_SIZE, 1));
            FoodProperties food = original.get(DataComponents.FOOD);
            if (food != null) {
                entry.rulelessPlain.put(Keys.FOOD, (double) food.nutrition());
                entry.rulelessPlain.put(Keys.SATURATION, (double) food.saturation());
            }
            entry.rulelessPlain.put(Keys.FIRE, original.has(DataComponents.FIRE_RESISTANT) ? 1.0 : 0.0);
        });
        soft(entry, "mining speed", () -> {
            if (!entry.kinds.contains("tool") && !stack.has(DataComponents.TOOL)) return;
            plain(entry, Keys.MINE_STONE, stack.getDestroySpeed(Blocks.STONE.defaultBlockState()));
            plain(entry, Keys.MINE_LOG, stack.getDestroySpeed(Blocks.OAK_LOG.defaultBlockState()));
            plain(entry, Keys.MINE_DIRT, stack.getDestroySpeed(Blocks.DIRT.defaultBlockState()));
        });
    }

    private static void plain(Entry entry, String key, double value) {
        if (!Double.isNaN(value) && !Double.isInfinite(value)) entry.plain.put(key, value);
    }

    private static double base(String attribute, LivingEntity wearer) {
        Holder<Attribute> holder = RuleEngine.holder(attribute);
        if (holder == null) return 0;
        if (wearer == null || !wearer.getAttributes().hasAttribute(holder)) return BASES.getOrDefault(attribute, attribute.equals(Keys.DAMAGE) ? 1.0 : holder.value().getDefaultValue());
        double value = wearer.getAttributeBaseValue(holder);
        BASES.put(attribute, value);
        return value;
    }

    public static boolean same(List<StatLine> a, List<StatLine> b) {
        if (a.size() != b.size()) return false;
        List<StatLine> rest = new ArrayList<>(b);
        for (StatLine line : a) {
            boolean found = false;
            for (int i = 0; i < rest.size(); i++) {
                StatLine other = rest.get(i);
                if (other.slot().equals(line.slot()) && other.attribute().equals(line.attribute()) && other.op() == line.op() && StatMath.near(other.amount(), line.amount())) {
                    rest.remove(i);
                    found = true;
                    break;
                }
            }
            if (!found) return false;
        }
        return true;
    }
}
