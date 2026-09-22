package com.craisinlord.gearbalancer.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import org.junit.jupiter.api.Test;

class GunsTest {
    private static Entry rifle() {
        Entry entry = new Entry();
        entry.id = "scguns:rocket_rifle";
        entry.mod = "scguns";
        entry.name = "Rocket Rifle";
        entry.kinds.add("ranged");
        entry.kinds.add("gun");
        entry.plain.put(Guns.DAMAGE, 22.0);
        entry.plain.put(Guns.MULTIPLIER, 2.5);
        entry.plain.put(Guns.RATE, 4.0);
        entry.plain.put(Guns.PELLETS, 1.0);
        entry.plain.put(Guns.CRIT, 0.05);
        entry.plain.put(Guns.PEN, 0.0);
        entry.plain.put(Guns.SPREAD, 2.5);
        return entry;
    }

    @Test
    void statsShowTheMultiplierAsAStep() {
        Entry entry = rifle();
        Judge.apply(entry, new Notes(), null);
        assertEquals(55, entry.stat(Keys.RANGED).value(), 1e-9);
        assertTrue(entry.stat(Keys.RANGED).reasons().contains("gun_multiplier:22 × 2.5"));
        assertEquals(5, entry.stat(Guns.SHOTS).value(), 1e-9);
        assertEquals(275, entry.stat(Keys.DPS).value(), 1e-9);
        assertEquals(5, entry.stat(Guns.CRIT).value(), 1e-9);
        assertFalse(entry.liveMarks.contains(Marks.RANGED_UNREAD));
        entry.plain.put(Guns.PELLETS, 20.0);
        Judge.apply(entry, new Notes(), null);
        assertEquals(55, entry.stat(Keys.RANGED).value(), 1e-9);
        assertEquals(275, entry.stat(Keys.DPS).value(), 1e-9);
        assertTrue(entry.stat(Keys.RANGED).reasons().contains("gun_split:20"));
        assertFalse(entry.liveMarks.contains(Marks.NO_DAMAGE));
        assertEquals("gun_formula:", Judge.why(entry, Keys.DPS).get(0));
    }

    @Test
    void shotsToKill() {
        assertEquals(1, Guns.hits(50, 55));
        assertEquals(2, Guns.hits(50, 30));
        assertEquals(-1, Guns.hits(50, 0));
    }

    @Test
    void cellsTypeWhatTheTableShows() {
        Map<String, Double> plain = rifle().plain;
        assertEquals(new Guns.Edit(Guns.DAMAGE, "set", 30), Guns.cell(Keys.RANGED, "set", 75, plain));
        assertEquals(new Guns.Edit(Guns.RATE, "set", 2), Guns.cell(Guns.SHOTS, "set", 10, plain));
        assertEquals(new Guns.Edit(Guns.RATE, "multiply", 0.5), Guns.cell(Guns.SHOTS, "scale", 2, plain));
        assertEquals(new Guns.Edit(Guns.CRIT, "set", 0.1), Guns.cell(Guns.CRIT, "set", 10, plain));
        assertEquals(new Guns.Edit(Guns.DAMAGE, "offset", 4), Guns.cell(Keys.RANGED, "add", 10, plain));
        assertNull(Guns.cell(Guns.SHOTS, "add", 1, plain));
        assertNull(Guns.cell(Guns.SHOTS, "set", 0, plain));
        assertNull(Guns.cell(Keys.DPS, "set", 1, plain));
    }

    @Test
    void rulesClampAndPreview() {
        Rules rules = Fixtures.rules("{\"id\":\"d\",\"select\":{\"kind\":\"gun\"},\"change\":{\"field\":\"gun.damage\",\"op\":\"multiply\",\"value\":2}},"
                + "{\"id\":\"r\",\"select\":{\"mod\":\"scguns\"},\"change\":{\"field\":\"gun.rate\",\"op\":\"offset\",\"value\":-10}},"
                + "{\"id\":\"c\",\"select\":{\"mod\":\"scguns\"},\"change\":{\"field\":\"gun.crit_chance\",\"op\":\"set\",\"value\":3}}");
        assertTrue(rules.problems.stream().noneMatch(Rules.Problem::error), rules.problems.toString());
        Entry entry = rifle();
        entry.rulelessPlain.put(Guns.DAMAGE, 20.0);
        Entry out = Fixtures.preview(entry, rules);
        assertEquals(40, out.plain.get(Guns.DAMAGE), 1e-9);
        assertEquals(1, out.plain.get(Guns.RATE), 1e-9);
        assertEquals(1, out.plain.get(Guns.CRIT), 1e-9);
        Judge.apply(out, new Notes(), null);
        assertEquals(100, out.stat(Keys.RANGED).value(), 1e-9);
    }

    @Test
    void gunRuleFile() throws IOException {
        String text;
        try (InputStream in = GunsTest.class.getResourceAsStream("/guns-rules.json")) {
            text = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
        Rules rules = Rules.read(Map.of("guns-rules.json", text));
        assertTrue(rules.problems.stream().noneMatch(Rules.Problem::error), rules.problems.toString());
        assertEquals(8, rules.rules.size());
        Entry rifle = rifle();
        Entry out = Fixtures.preview(rifle, rules);
        Judge.apply(out, new Notes(), null);
        assertEquals(75, out.stat(Keys.RANGED).value(), 1e-9);
        assertEquals(1, Guns.hits(50, out.stat(Keys.RANGED).value()));
    }

    @Test
    void unknownGunFieldIsRefused() {
        Rules rules = Fixtures.rules("{\"id\":\"d\",\"select\":{\"mod\":\"scguns\"},\"change\":{\"field\":\"gun.reload\",\"op\":\"set\",\"value\":2}}");
        assertTrue(rules.problems.stream().anyMatch(Rules.Problem::error));
    }

    private static Entry fixed(String id) {
        Entry entry = new Entry();
        entry.id = id;
        entry.mod = id.substring(0, id.indexOf(':'));
        entry.kinds.add("ranged");
        entry.kinds.add("gun");
        entry.plain.put(Guns.FIXED, 1.0);
        return entry;
    }

    @Test
    void pointBlankPelletsEachHit() {
        Entry entry = fixed("pointblank:m870");
        entry.plain.put(Guns.DAMAGE, 4.0);
        entry.plain.put(Guns.MULTIPLIER, 1.5);
        entry.plain.put(Guns.PELLETS, 8.0);
        entry.plain.put(Guns.EACH, 1.0);
        entry.plain.put(Guns.RPM, 90.0);
        entry.plain.put(Guns.PER_SECOND, 1.5);
        Judge.apply(entry, new Notes(), null);
        assertEquals(48, entry.stat(Keys.RANGED).value(), 1e-9);
        assertEquals(1.5, entry.stat(Guns.SHOTS).value(), 1e-9);
        assertEquals(72, entry.stat(Keys.DPS).value(), 1e-9);
        assertTrue(entry.stat(Keys.RANGED).reasons().contains("gun_each:8"));
        assertTrue(entry.stat(Keys.RANGED).reasons().contains("gun_fixed"));
        assertTrue(entry.stat(Guns.SHOTS).reasons().contains("gun_rpm:90"));
    }

    @Test
    void noRateMeansNoShotsOrDps() {
        Entry entry = fixed("tacz:modern_kinetic_gun");
        entry.plain.put(Guns.DAMAGE, 6.0);
        entry.plain.put(Guns.BURST, 3.0);
        Judge.apply(entry, new Notes(), null);
        assertEquals(6, entry.stat(Keys.RANGED).value(), 1e-9);
        assertFalse(entry.stat(Guns.SHOTS).known());
        assertFalse(entry.stat(Keys.DPS).known());
    }

    @Test
    void taczShotIntervalUsesWholeMilliseconds() {
        assertEquals(10, Guns.tacz(600), 1e-9);
        assertEquals(1000.0 / 92, Guns.tacz(650), 1e-9);
        assertEquals(20, Guns.tacz(1200), 1e-9);
        assertEquals(20, Guns.tacz(5000), 1e-9);
        assertEquals(1000.0 / 60000, Guns.tacz(0), 1e-12);
    }

    @Test
    void fixedGunsAreNotEditable() {
        Entry entry = fixed("pointblank:glock17");
        entry.plain.put(Guns.DAMAGE, 5.0);
        assertNull(Projectiles.field(entry, Keys.RANGED));
        assertNull(Projectiles.edit(entry, Keys.RANGED, "set", 10));
        assertEquals(Guns.DAMAGE, Projectiles.field(rifle(), Keys.RANGED));
        Rules rules = Fixtures.rules("{\"id\":\"d\",\"select\":{\"items\":[\"pointblank:glock17\"]},\"change\":{\"field\":\"gun.damage\",\"op\":\"set\",\"value\":9}}");
        entry.rulelessPlain.putAll(entry.plain);
        Entry out = Fixtures.preview(entry, rules);
        assertEquals(5, out.plain.get(Guns.DAMAGE), 1e-9);
    }
}
