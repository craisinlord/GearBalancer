package com.craisinlord.gearbalancer.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

class ChartTest {
    private static final Map<String, List<Entry>> PACKS = new HashMap<>();

    private static Entry item(String id, double damage, double speed) {
        Entry entry = Fixtures.entry(id);
        entry.overall = Confidence.EXACT;
        if (!Double.isNaN(damage)) entry.stats.put(Keys.DAMAGE, new Stat(damage, damage, Confidence.EXACT, List.of()));
        else entry.stats.put(Keys.DAMAGE, Stat.unknown("no_number"));
        entry.stats.put(Keys.SPEED, new Stat(speed, speed, Confidence.EXACT, List.of()));
        return entry;
    }

    private static Entry piece(String id, String name, String slot, double armor, double toughness) {
        Entry entry = Fixtures.entry(id);
        entry.name = name;
        entry.after.add(new StatLine(slot, Keys.ARMOR, StatLine.Op.ADD, armor, "a:b"));
        entry.stats.put(Keys.ARMOR, new Stat(armor, armor, Confidence.EXACT, List.of()));
        entry.stats.put(Keys.TOUGHNESS, new Stat(toughness, toughness, Confidence.EXACT, List.of()));
        return entry;
    }

    @Test
    void logScaleMapsEvenly() {
        Scale scale = new Scale(1, 1000, true);
        assertEquals(0, scale.at(1), 1.0e-9);
        assertEquals(1.0 / 3, scale.at(10), 1.0e-9);
        assertEquals(100, scale.value(2.0 / 3), 1.0e-6);
        assertTrue(scale.ticks(12).containsAll(List.of(1.0, 2.0, 5.0, 10.0, 100.0, 500.0, 1000.0)));
        assertEquals(List.of(1.0, 10.0, 100.0, 1000.0), scale.ticks(4));
        assertEquals(List.of(0.5, 0.6, 0.7, 0.8, 0.9, 1.0, 2.0, 3.0, 4.0), new Scale(0.45, 4.3, true).ticks(18));
    }

    @Test
    void linearTicksAreRound() {
        Scale scale = new Scale(0, 9.3, false);
        assertEquals(List.of(0.0, 2.0, 4.0, 6.0, 8.0), scale.ticks(5));
        assertEquals(1.0, Scale.niceStep(9, 10), 1.0e-9);
        assertEquals(List.of(1.2, 1.4, 1.6), new Scale(1.1, 1.7, true).ticks(4));
    }

    @Test
    void fitPadsAndSkipsBadValues() {
        Scale scale = Scale.fit(List.of(9.0, 680.0, Double.NaN, 0.0, -4.0), true);
        assertTrue(scale.min() < 9 && scale.min() > 7);
        assertTrue(scale.max() > 680 && scale.max() < 900);
        Scale single = Scale.fit(List.of(5.0), false);
        assertTrue(single.min() < 5 && single.max() > 5);
        assertEquals(new Scale(1, 10, true), Scale.fit(List.of(), true));
    }

    @Test
    void zoomKeepsThePointUnderTheMouse() {
        Scale scale = new Scale(1, 1000, true);
        Scale closer = scale.zoom(0.5, 0.5);
        assertEquals(scale.value(0.5), closer.value(0.5), 1.0e-6);
        assertTrue(closer.max() < scale.max() && closer.min() > scale.min());
        Scale moved = new Scale(0, 10, false).pan(0.1);
        assertEquals(1, moved.min(), 1.0e-9);
        assertEquals(11, moved.max(), 1.0e-9);
    }

    @Test
    void unknownGoesToTheTrayNeverToZero() {
        List<Entry> entries = List.of(item("a:sword", 10, 1.6), item("a:staff", Double.NaN, 1.6), item("a:stick", 0, 1.6));
        Plot plot = Plot.of(entries, Keys.SPEED, Keys.DAMAGE, false, true);
        assertEquals(1, plot.points.size());
        assertEquals(2, plot.tray.size());
        assertEquals(Plot.NO_NUMBER, plot.tray.get(0).reason());
        assertEquals(Plot.NOT_POSITIVE, plot.tray.get(1).reason());
        Plot linear = Plot.of(entries, Keys.SPEED, Keys.DAMAGE, false, false);
        assertEquals(2, linear.points.size());
    }

    @Test
    void hollowWhenSomethingElseCanChangeIt() {
        Entry plain = item("a:plain", 8, 1.6);
        Entry hook = item("a:hook", 8, 1.6);
        hook.overall = Confidence.PARTIAL;
        Plot plot = Plot.of(List.of(plain, hook), Keys.SPEED, Keys.DAMAGE, false, true);
        assertFalse(plot.points.get(0).hollow());
        assertTrue(plot.points.get(1).hollow());
    }

    @Test
    void farFromGroupUsesTheMiddle() {
        List<Entry> entries = new ArrayList<>();
        for (int index = 0; index < 5; index++) entries.add(item("a:s" + index, 10 + index, 1.6));
        entries.add(item("a:big", 100, 1.6));
        entries.add(item("b:alone", 500, 1.6));
        Plot plot = Plot.of(entries, Keys.SPEED, Keys.DAMAGE, false, true);
        Map<String, Plot.Far> far = Plot.far(plot.points, entry -> entry.mod, 4, 3);
        assertEquals(1, far.size());
        Plot.Far big = far.get("a:big");
        assertNotNull(big);
        assertEquals(12.5, big.middle(), 0.6);
        assertTrue(big.times() > 7);
    }

    @Test
    void bestPicksTheHighestListedNumber() {
        Entry axe = item("a:axe", 5, 1);
        axe.stats.put(Keys.MINE_STONE, new Stat(1, 1, Confidence.EXACT, List.of()));
        axe.stats.put(Keys.MINE_LOG, new Stat(8, 8, Confidence.EXACT, List.of()));
        List<String> mining = List.of(Keys.MINE_STONE, Keys.MINE_LOG, Keys.MINE_DIRT);
        assertEquals(8, Plot.best(axe, mining).value());
        assertTrue(Plot.best(item("a:x", 1, 1), mining) == Stat.MISSING);
    }

    @Test
    void hitsToKill() {
        assertEquals(5, Plot.hits(50, 10));
        assertEquals(6, Plot.hits(50, 9.9));
        assertEquals(1, Plot.hits(50, 680));
        assertEquals(-1, Plot.hits(50, 0));
    }

    @Test
    void armorGroupsBySet() {
        List<Entry> entries = List.of(
                piece("minecraft:netherite_helmet", "Netherite Helmet", "head", 3, 3),
                piece("minecraft:netherite_chestplate", "Netherite Chestplate", "chest", 8, 3),
                piece("minecraft:netherite_leggings", "Netherite Leggings", "legs", 6, 3),
                piece("minecraft:netherite_boots", "Netherite Boots", "feet", 3, 3),
                piece("minecraft:iron_helmet", "Iron Helmet", "head", 2, 0),
                piece("other:odd_hat", "Odd Hat", "head", 1, 0),
                piece("other:odd_hat_two", "Odd Hat Two", "head", 1, 0));
        List<ArmorSets.Group> groups = ArmorSets.of(entries);
        ArmorSets.Group netherite = groups.get(0);
        assertEquals("Netherite", netherite.name());
        assertEquals(20, netherite.armor(), 1.0e-9);
        assertEquals(12, netherite.toughness(), 1.0e-9);
        assertEquals(List.of("head", "chest", "legs", "feet"), List.copyOf(netherite.pieces().keySet()));
        assertEquals(4, groups.size());
        assertEquals("minecraft:iron", ArmorSets.setKey(entries.get(4)));
    }

    @Test
    void sameSlotTwiceMakesASecondSet() {
        Entry first = piece("a:gold_helmet", "Gold Helmet", "head", 2, 0);
        Entry second = piece("a:gold_hat", "Gold Hat", "head", 1, 0);
        List<ArmorSets.Group> groups = ArmorSets.of(List.of(first, second));
        assertEquals(2, groups.size());
    }

    @Test
    void diffCountsAddedRemovedAndChanged() {
        Entry sword = item("a:sword", 100, 1.6);
        Entry axe = item("a:axe", 50, 1);
        Entry old = item("a:old", 5, 1);
        Entry newSword = item("a:sword", 80, 1.6);
        Entry newAxe = item("a:axe", 50, 1);
        Entry fresh = item("a:fresh", 7, 1);
        Diff diff = Diff.of(List.of(sword, axe, old), List.of(newSword, newAxe, fresh), List.of(Keys.DAMAGE, Keys.SPEED));
        assertEquals(List.of(fresh), diff.added);
        assertEquals(List.of(old), diff.removed);
        assertEquals(1, diff.changes.size());
        assertEquals(1, diff.same);
        assertEquals(1, diff.changedItems());
        Diff.Change change = diff.change(newSword, Keys.DAMAGE);
        assertEquals(100, change.was());
        assertEquals(80, change.now());
        assertNull(diff.change(newAxe, Keys.DAMAGE));
    }

    @Test
    void diffSeesANumberThatWentMissing() {
        Diff diff = Diff.of(List.of(item("a:x", 10, 1)), List.of(item("a:x", Double.NaN, 1)), List.of(Keys.DAMAGE));
        assertEquals(1, diff.changes.size());
        assertTrue(Double.isNaN(diff.changes.get(0).now()));
    }

    private static List<Entry> pack(String name) throws IOException {
        Path file = Path.of("..", "handoff", "pack-data", name, "snapshot.json");
        Assumptions.assumeTrue(Files.exists(file), "No pack data on this computer");
        List<Entry> cached = PACKS.get(name);
        if (cached != null) return cached;
        Snapshot snapshot = Snapshot.load(file);
        for (Entry entry : snapshot.entries) Judge.apply(entry, new Notes(), null);
        PACKS.put(name, snapshot.entries);
        return snapshot.entries;
    }

    private static boolean melee(Entry entry) {
        return !entry.removed && (entry.liveKinds.contains("melee") || entry.liveKinds.contains("weapon_guess") || entry.liveKinds.contains("hook_only"));
    }

    @Test
    void boogalooShowsTwoClusters() throws Exception {
        List<Entry> weapons = pack("boogaloo").stream().filter(ChartTest::melee).toList();
        Plot plot = Plot.of(weapons, Keys.SPEED, Keys.DAMAGE, true, true);
        int low = 0;
        int high = 0;
        for (Plot.Point point : plot.points) {
            if (point.y() >= 9 && point.y() <= 18) low++;
            else if (point.y() >= 80 && point.y() <= 680) high++;
        }
        Scale scale = Scale.fit(plot.ys(), true);
        assertTrue(low > 0 && high > 0);
        assertTrue(scale.shows(9) && scale.shows(680));
        long valley = plot.points.stream().filter(point -> point.y() >= 60 && point.y() < 100).count();
        assertTrue(valley * 4 < high && valley * 4 < low);
    }

    @Test
    void imcSnapshotComparesWithBoogaloo() throws Exception {
        List<Entry> imc = pack("imc-2.0");
        List<Entry> boogaloo = pack("boogaloo");
        Diff diff = Diff.of(imc, boogaloo, List.of(Keys.DAMAGE, Keys.SPEED, Keys.ARMOR));
        assertEquals(boogaloo.stream().map(Entry::key).distinct().count(), diff.added.size() + diff.changedItems() + diff.same);
        List<ArmorSets.Group> sets = ArmorSets.of(boogaloo.stream().filter(entry -> entry.liveKinds.contains("armor")).toList());
        assertFalse(sets.isEmpty());
    }
    @Test
    void rankSortsStrongestFirstAndTraysMissing() {
        Entry hollow = item("a:hollow", 8, 1);
        hollow.overall = Confidence.PARTIAL;
        Rank rank = Rank.of(List.of(item("a:weak", 2, 1), item("a:strong", 40, 1), hollow, item("a:none", Double.NaN, 1), item("b:also", 8, 1)), Keys.DAMAGE, entry -> true);
        assertEquals(List.of("a:strong", "b:also", "a:hollow", "a:weak"), rank.rows.stream().map(row -> row.entry().id).toList());
        assertEquals(1, rank.tray.size());
        assertTrue(rank.rows.get(2).hollow());
        assertFalse(rank.rows.get(1).hollow());
        assertEquals(40, rank.most(), 1.0e-9);
        assertEquals(0.5, Rank.share(10, 40), 1.0e-9);
        assertEquals(0, Rank.share(-1, 40), 1.0e-9);
        assertEquals(1, Rank.share(80, 40), 1.0e-9);
    }

    @Test
    void rankFindsOutliersForTier() {
        List<Entry> swords = new ArrayList<>();
        for (int index = 0; index < 4; index++) swords.add(item("a:diamond" + index, 7, 1.6));
        swords.add(item("a:broken", 40, 1.6));
        Rank rank = Rank.of(swords, Keys.DAMAGE, entry -> true);
        Map<String, Plot.Far> far = rank.outliers(entry -> "diamond", 4, 3);
        assertEquals(1, far.size());
        assertEquals(40 / 7.0, far.get("a:broken").times(), 1.0e-9);
        assertTrue(rank.outliers(entry -> "diamond", 6, 3).isEmpty());
    }

    @Test
    void boogalooRankHasBothEnds() throws Exception {
        Rank rank = Rank.of(pack("boogaloo").stream().filter(ChartTest::melee).toList(), Keys.DPS, entry -> true);
        assertFalse(rank.rows.isEmpty());
        for (int index = 1; index < rank.rows.size(); index++) assertTrue(rank.rows.get(index - 1).value() >= rank.rows.get(index).value());
        assertTrue(rank.rows.get(0).value() > rank.rows.get(rank.rows.size() - 1).value() * 10);
    }
}
