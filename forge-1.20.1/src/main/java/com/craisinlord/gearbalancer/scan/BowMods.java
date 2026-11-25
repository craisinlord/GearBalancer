package com.craisinlord.gearbalancer.scan;

import com.craisinlord.gearbalancer.core.Bows;
import java.util.Map;
import net.minecraft.world.item.Item;

final class BowMods {
    private static final String TWILIGHT = "twilightforest.item.";
    private static final String ENDER_BOW = TWILIGHT + "EnderBowItem";
    private static final String ICE_BOW = TWILIGHT + "IceBowItem";
    private static final String PHOENIX_BOW = "com.aetherteam.aether.item.combat.loot.PhoenixBowItem";
    private static final String SPELL_BOW = "com.hollingsworth.arsnouveau.common.items.SpellBow";
    private static final String SPELL_CROSSBOW = "com.hollingsworth.arsnouveau.common.items.SpellCrossbow";
    private static final String AUTOLOADER = "io.redspace.ironsspellbooks.item.weapons.AutoloaderCrossbow";
    private static final String BLOWGUN = "com.bobmowzie.mowziesmobs.server.item.ItemBlowgun";
    private static final String MOWZIE_CONFIG = "com.bobmowzie.mowziesmobs.server.config.ConfigHandler";
    private static final double ICE_ARROW = 2;
    private static final double AUTOLOADER_SPEED = Bows.CROSSBOW_SPEED;
    private static final double BLOWGUN_SPEED = 1.1f;
    private static final double BLOWGUN_DRAW = 5;

    private BowMods() {
    }

    static Map<String, Double> read(Item item, String name) {
        return switch (name) {
            case ENDER_BOW, PHOENIX_BOW, SPELL_BOW -> Bows.bowSpeed(Bows.BOW_SPEED, Bows.BOW_DRAW);
            case ICE_BOW -> Bows.withArrow(Bows.bowSpeed(Bows.BOW_SPEED, Bows.BOW_DRAW), ICE_ARROW);
            case SPELL_CROSSBOW -> Bows.crossbowSpeed(Bows.CROSSBOW_SPEED, Bows.CROSSBOW_DRAW, 1, 0);
            case AUTOLOADER -> Bows.crossbowSpeed(AUTOLOADER_SPEED, Bows.reload(Bows.CROSSBOW_DRAW * 3), 1, 0);
            case BLOWGUN -> blowgun(item);
            default -> null;
        };
    }

    private static Map<String, Double> blowgun(Item item) {
        try {
            Object common = Class.forName(MOWZIE_CONFIG, true, item.getClass().getClassLoader()).getField("COMMON").get(null);
            Object tools = common.getClass().getField("TOOLS_AND_ABILITIES").get(common);
            Object gun = tools.getClass().getField("BLOW_GUN").get(tools);
            Object setting = gun.getClass().getField("attackDamage").get(gun);
            Object dart = setting.getClass().getMethod("get").invoke(setting);
            if (!(dart instanceof Number number) || !(number.doubleValue() > 0)) return Map.of();
            return Bows.withArrow(Bows.bowSpeed(BLOWGUN_SPEED, BLOWGUN_DRAW), number.doubleValue());
        } catch (ReflectiveOperationException | RuntimeException | LinkageError broken) {
            return Map.of();
        }
    }
}
