package com.craisinlord.gearbalancer.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class BowsTest {
    private static Entry entry(java.util.Map<String, Double> values) {
        Entry entry = new Entry();
        entry.id = "a:bow";
        entry.plain.putAll(values);
        Bows.stats(entry);
        return entry;
    }

    @Test
    void vanillaBowIsOneShotASecond() {
        Entry bow = entry(Bows.bow(Bows.BOW_DAMAGE, Bows.BOW_DRAW));
        assertTrue(Bows.is(bow));
        assertEquals(6, bow.stat(Keys.RANGED).value(), 1.0e-9);
        assertEquals(1, bow.stat(Guns.SHOTS).value(), 1.0e-9);
        assertEquals(6, bow.stat(Keys.DPS).value(), 1.0e-9);
    }

    @Test
    void repeatingCrossbowCountsTheWholeLoad() {
        Entry crossbow = entry(Bows.crossbow(30, 12, 16, 5));
        assertEquals(16 * 20.0 / (12 + 16 * 5), crossbow.stat(Guns.SHOTS).value(), 1.0e-9);
        assertEquals(30 * 16 * 20.0 / 92, crossbow.stat(Keys.DPS).value(), 1.0e-9);
        assertEquals(List.of("bow_draw:12", "bow_load:16", "bow_gap:5"), crossbow.stat(Guns.SHOTS).reasons());
    }

    @Test
    void fasterDrawMeansMoreShots() {
        Entry quick = entry(Bows.bow(10, Bows.BOW_DRAW / 2));
        assertEquals(2, quick.stat(Guns.SHOTS).value(), 1.0e-9);
        assertEquals(0.8, entry(Bows.crossbow(Bows.CROSSBOW_DAMAGE, Bows.CROSSBOW_DRAW, 1, 0)).stat(Guns.SHOTS).value(), 1.0e-9);
    }

    @Test
    void arrowDamageRoundsUpFromSpeed() {
        assertEquals(Bows.BOW_DAMAGE, Bows.arrow(Bows.BOW_SPEED), 1.0e-9);
        assertEquals(Bows.CROSSBOW_DAMAGE, Bows.arrow(Bows.CROSSBOW_SPEED), 1.0e-9);
        assertEquals(8, Bows.arrow(Bows.BOW_SPEED * 1.3f), 1.0e-9);
        assertEquals(10, Bows.arrow(Bows.CROSSBOW_SPEED * 1.5f), 1.0e-9);
    }

    @Test
    void specialArrowIsListed() {
        Entry dragon = entry(Bows.withArrow(Bows.bowSpeed(Bows.BOW_SPEED, Bows.BOW_DRAW), 10));
        assertEquals(30, dragon.stat(Keys.RANGED).value(), 1.0e-9);
        assertEquals(List.of("bow_full_draw", "bow_arrow:10"), dragon.stat(Keys.RANGED).reasons());
        assertEquals(List.of("bow_full_draw"), entry(Bows.bow(Bows.BOW_DAMAGE, Bows.BOW_DRAW)).stat(Keys.RANGED).reasons());
    }

    @Test
    void chosenArrowChangesSpeedBowsOnly() {
        try {
            Bows.choose(10);
            assertEquals(30, entry(Bows.bowSpeed(Bows.BOW_SPEED, Bows.BOW_DRAW)).stat(Keys.RANGED).value(), 1.0e-9);
            assertEquals(List.of("bow_full_draw", "bow_arrow:10"), entry(Bows.bowSpeed(Bows.BOW_SPEED, Bows.BOW_DRAW)).stat(Keys.RANGED).reasons());
            assertEquals(60, entry(Bows.bow(60, Bows.BOW_DRAW)).stat(Keys.RANGED).value(), 1.0e-9);
            assertEquals(3, entry(Bows.withArrow(Bows.bowSpeed(1, Bows.BOW_DRAW), 2.5)).stat(Keys.RANGED).value(), 1.0e-9);
            Bows.choose(Bows.ARROW_BASE);
            assertEquals(6, entry(Bows.bowSpeed(Bows.BOW_SPEED, Bows.BOW_DRAW)).stat(Keys.RANGED).value(), 1.0e-9);
            assertEquals(List.of("bow_full_draw"), entry(Bows.bowSpeed(Bows.BOW_SPEED, Bows.BOW_DRAW)).stat(Keys.RANGED).reasons());
        } finally {
            Bows.choose(Bows.ARROW_BASE);
        }
    }

    @Test
    void rangedApiDamageIsTheAttributeOverTheBaseline() {
        assertEquals(6, Bows.arrow(Bows.apiSpeed(false, Bows.API_BOW_DAMAGE, Bows.API_BOW_DAMAGE)), 1.0e-9);
        assertEquals(7, Bows.arrow(Bows.apiSpeed(true, Bows.API_CROSSBOW_DAMAGE, Bows.API_CROSSBOW_DAMAGE)), 1.0e-9);
        assertEquals(9, Bows.arrow(Bows.apiSpeed(false, 9, Bows.API_BOW_DAMAGE)), 1.0e-9);
        assertEquals(10, Bows.arrow(Bows.apiSpeed(false, 9.5, Bows.API_BOW_DAMAGE)), 1.0e-9);
        assertEquals(10, Bows.arrow(Bows.apiSpeed(true, 13.5, Bows.API_CROSSBOW_DAMAGE)), 1.0e-9);
        assertEquals(0, Bows.apiSpeed(false, 6, 0), 1.0e-9);
    }

    @Test
    void rangedApiChargeKeepsFloatRounding() {
        assertEquals(25, Bows.apiCharge(25));
        assertEquals(20, Bows.apiCharge(20));
        for (int pull = 1; pull <= 100; pull++) assertEquals((int) Math.floor(pull / 20f * 20f), Bows.apiCharge(pull));
    }

    @Test
    void attributeFollowsTheOperationOrder() {
        assertEquals(6, Bows.attribute(0, List.of(6.0), List.of(), List.of()), 1.0e-9);
        assertEquals(9, Bows.attribute(0, List.of(6.0), List.of(0.5), List.of()), 1.0e-9);
        assertEquals(13.5, Bows.attribute(0, List.of(6.0), List.of(0.5), List.of(0.5)), 1.0e-9);
        assertEquals(0, Bows.attribute(0, List.of(), List.of(0.5), List.of(0.5)), 1.0e-9);
    }

    @Test
    void autoloaderReloadsTwoTicksAfterTheCount() {
        assertEquals(77, Bows.reload(Bows.CROSSBOW_DRAW * 3), 1.0e-9);
        Entry loader = entry(Bows.crossbowSpeed(3.0, Bows.reload(75), 1, 0));
        assertEquals(6, loader.stat(Keys.RANGED).value(), 1.0e-9);
        assertEquals(20.0 / 77, loader.stat(Guns.SHOTS).value(), 1.0e-9);
    }

    @Test
    void blowgunUsesItsDart() {
        Entry blowgun = entry(Bows.withArrow(Bows.bowSpeed(3.0, 5), 1));
        assertEquals(3, blowgun.stat(Keys.RANGED).value(), 1.0e-9);
        assertEquals(4, blowgun.stat(Guns.SHOTS).value(), 1.0e-9);
        assertEquals(List.of("bow_full_draw", "bow_arrow:1"), blowgun.stat(Keys.RANGED).reasons());
        assertEquals(2, entry(Bows.withArrow(Bows.bowSpeed(1.1f, 5), 1)).stat(Keys.RANGED).value(), 1.0e-9);
    }

    @Test
    void arrowRowShowsVanillaBowDamage() {
        Entry arrow = new Entry();
        arrow.id = "a:arrow";
        arrow.plain.put(Bows.ARROW_ITEM, 10.0);
        Bows.arrowStats(arrow);
        assertTrue(Bows.isArrow(arrow) && !Bows.is(arrow));
        assertEquals(30, arrow.stat(Keys.RANGED).value(), 1.0e-9);
        assertEquals(List.of("arrow_from_bow", "bow_arrow:10"), arrow.stat(Keys.RANGED).reasons());
    }
}
