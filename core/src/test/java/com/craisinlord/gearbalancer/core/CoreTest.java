package com.craisinlord.gearbalancer.core;

import static com.craisinlord.gearbalancer.core.Fixtures.line;
import static com.craisinlord.gearbalancer.core.Fixtures.sword;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class CoreTest {
    private static Entry judged(Entry entry) {
        Judge.apply(entry, new Notes(), null);
        return entry;
    }

    @Test
    void totalFollowsTheGameOrder() {
        double total = StatMath.total(1, List.of(
                line(Keys.DAMAGE, StatLine.Op.MULTIPLY_TOTAL, 0.5, "a:a"),
                line(Keys.DAMAGE, StatLine.Op.ADD, 7, "a:b"),
                line(Keys.DAMAGE, StatLine.Op.MULTIPLY_BASE, 0.25, "a:c")));
        assertEquals(15.0, total, 1.0e-9);
    }

    @Test
    void csvCells() {
        assertEquals("105", Csv.cell(105.0));
        assertEquals("0.1", Csv.cell(0.1));
        assertEquals("-3.5", Csv.cell(-3.5));
        assertEquals("0", Csv.cell(-0.0));
        assertEquals("", Csv.cell(Double.NaN));
        assertEquals("\"a,b\"", Csv.cell("a,b"));
        assertEquals("'=1+1", Csv.cell("=1+1"));
        assertEquals("\"say \"\"x\"\"\"", Csv.cell("say \"x\""));
    }

    @Test
    void tooltipNumbers() {
        assertEquals(1050.5, TooltipCheck.numbers(" 1,050.5 Attack Damage").get(0).value());
        assertEquals(-2.4, TooltipCheck.numbers("-2.4 Attack Speed").get(0).value());
        assertTrue(TooltipCheck.numbers("+10% Armor").get(0).percent());
    }

    @Test
    void tooltipLines() {
        List<String> lines = List.of(" 8 Attack Damage", " 1.6 Attack Speed", "+10% Luck");
        assertEquals(TooltipCheck.Result.MATCH, TooltipCheck.check(lines, "Attack Damage", 8));
        assertEquals(TooltipCheck.Result.MISMATCH, TooltipCheck.check(lines, "Attack Damage", 9));
        assertEquals(TooltipCheck.Result.NO_LINE, TooltipCheck.check(lines, "Armor", 3));
        assertEquals(TooltipCheck.Result.MATCH, TooltipCheck.check(lines, "Luck", 0.1));
    }

    @Test
    void normalSwordIsExact() {
        Entry entry = judged(sword("a:plain", 6));
        assertEquals(6.0, entry.stat(Keys.DAMAGE).value(), 1.0e-9);
        assertEquals(5.0, entry.stat(Keys.DAMAGE).raw(), 1.0e-9);
        assertEquals(1.6, entry.stat(Keys.SPEED).value(), 1.0e-9);
        assertEquals(9.6, entry.stat(Keys.DPS).value(), 1.0e-9);
        assertEquals(Confidence.EXACT, entry.overall);
    }

    @Test
    void eventChangedSwordIsExactAndExplained() {
        Entry entry = sword("a:event", 6);
        entry.after.remove(0);
        entry.after.add(line(Keys.DAMAGE, StatLine.Op.ADD, 449, "marvel:mjolnir"));
        entry.marks.add(Marks.CHANGED);
        judged(entry);
        assertEquals(450.0, entry.stat(Keys.DAMAGE).value(), 1.0e-9);
        assertEquals(Confidence.EXACT, entry.stat(Keys.DAMAGE).confidence());
        List<String> why = Judge.why(entry, Keys.DAMAGE);
        assertTrue(why.contains("base:1"), why.toString());
        assertTrue(why.stream().anyMatch(step -> step.startsWith("dropped:+5")), why.toString());
        assertTrue(why.stream().anyMatch(step -> step.startsWith("added:+449") && step.contains("looks like marvel")), why.toString());
    }

    @Test
    void hitHookOnlyTouchesDamage() {
        Entry entry = sword("a:hook", 6);
        entry.marks.add(Marks.HIT);
        judged(entry);
        assertEquals(Confidence.PARTIAL, entry.stat(Keys.DAMAGE).confidence());
        assertEquals(Confidence.EXACT, entry.stat(Keys.SPEED).confidence());
        assertEquals(Confidence.EXACT, entry.stat(Keys.DURABILITY).confidence());
        assertEquals(Confidence.PARTIAL, entry.stat(Keys.DPS).confidence());
        assertEquals(Confidence.PARTIAL, entry.overall);
    }

    @Test
    void cosmeticAnswersWorkPerItemClassAndMod() {
        for (Notes.Scope scope : Notes.Scope.values()) {
            Entry entry = sword("a:hook", 6);
            entry.marks.add(Marks.HIT);
            Notes notes = new Notes();
            notes.setCosmetic(scope, entry, Marks.HIT, true);
            notes = Notes.read(notes.write());
            Judge.apply(entry, notes, null);
            assertEquals(Confidence.EXACT, entry.overall, scope.name());
            assertEquals(scope, notes.cosmeticScope(entry, Marks.HIT));
            notes.setCosmetic(scope, entry, Marks.HIT, false);
            Judge.apply(entry, notes, null);
            assertEquals(Confidence.PARTIAL, entry.overall, scope.name());
        }
    }

    @Test
    void stackDependentIsPartial() {
        Entry entry = sword("a:stack", 6);
        entry.marks.add(Marks.STACK);
        judged(entry);
        assertEquals(Confidence.PARTIAL, entry.stat(Keys.DAMAGE).confidence());
        assertEquals(Confidence.PARTIAL, entry.stat(Keys.SPEED).confidence());
        assertEquals(Confidence.EXACT, entry.stat(Keys.DURABILITY).confidence());
    }

    @Test
    void failedReaderIsUnknown() {
        Entry entry = sword("a:broken", 6);
        entry.failed = true;
        entry.error = "boom";
        judged(entry);
        assertEquals(Confidence.UNKNOWN, entry.overall);
        assertFalse(entry.stat(Keys.DAMAGE).known());
        assertTrue(Judge.why(entry, Keys.DAMAGE).contains("error:boom"));
    }

    @Test
    void bowsAndGuessesAreUnknownUntilAnswered() {
        Entry bow = new Entry();
        bow.id = "a:bow";
        bow.kinds.add("ranged");
        judged(bow);
        assertEquals(Confidence.UNKNOWN, bow.overall);
        assertTrue(bow.has(Keys.RANGED));
        Entry wand = new Entry();
        wand.id = "a:construction_wand";
        wand.kinds.add("weapon_guess");
        judged(wand);
        assertEquals(Confidence.UNKNOWN, wand.overall);
        Notes notes = new Notes();
        notes.edit(Notes.Scope.ITEM, wand).weapon = false;
        Judge.apply(wand, notes, null);
        assertEquals(Confidence.EXACT, wand.overall);
        assertTrue(wand.liveKinds.contains("other"));
    }

    @Test
    void tridentKeepsItsMeleeNumber() {
        Entry entry = sword("a:trident", 9);
        entry.kinds.add("ranged");
        judged(entry);
        assertEquals(9.0, entry.stat(Keys.DAMAGE).value(), 1.0e-9);
        assertEquals(Confidence.EXACT, entry.stat(Keys.DAMAGE).confidence());
        assertEquals(Confidence.PARTIAL, entry.overall);
        assertFalse(entry.stat(Keys.RANGED).known());
    }

    @Test
    void wornResultsChangeConfidencePerStat() {
        Entry suit = new Entry();
        suit.id = "a:suit";
        suit.wornSlot = "chest";
        suit.kinds.add("armor");
        suit.after.add(new StatLine("chest", Keys.ARMOR, StatLine.Op.ADD, 8, "minecraft:armor.chest"));
        Worn worn = new Worn();
        worn.add("a:suit", new Worn.Row("chest", Keys.ARMOR, 8, 8, 0, Worn.MATCH));
        worn.add("a:suit", new Worn.Row("chest", Keys.MOVE, 0.1, 0.189286, 0.1, Worn.EXTRA));
        worn = Worn.read(worn.write());
        Judge.apply(suit, new Notes(), worn);
        assertEquals(Confidence.EXACT, suit.stat(Keys.ARMOR).confidence());
        assertEquals(Confidence.PARTIAL, suit.overall);
        assertEquals(1, suit.also.size());

        Entry blade = sword("a:lichblade", 13);
        worn.add("a:lichblade", new Worn.Row("mainhand", Keys.DAMAGE, 13, 6.5, 1, Worn.MISMATCH));
        Judge.apply(blade, new Notes(), worn);
        assertEquals(Confidence.PARTIAL, blade.stat(Keys.DAMAGE).confidence());
        assertTrue(blade.stat(Keys.DAMAGE).reasons().contains(Marks.WORN_DIFFERENT + ":6.5"));
        assertEquals(Confidence.EXACT, blade.stat(Keys.SPEED).confidence());
    }

    @Test
    void armorUsesItsSlotAndNoPlayerBase() {
        Entry entry = new Entry();
        entry.id = "a:boots";
        entry.wornSlot = "feet";
        entry.kinds.add("armor");
        entry.bases.put(Keys.HEALTH, 20.0);
        entry.after.add(new StatLine("armor", Keys.ARMOR, StatLine.Op.ADD, 3, "a:x"));
        entry.after.add(new StatLine("feet", Keys.HEALTH, StatLine.Op.ADD, 4, "a:y"));
        entry.after.add(new StatLine("feet", Keys.MOVE, StatLine.Op.MULTIPLY_BASE, 0.2, "a:z"));
        judged(entry);
        assertEquals(3.0, entry.stat(Keys.ARMOR).value(), 1.0e-9);
        assertEquals(4.0, entry.stat(Keys.HEALTH).value(), 1.0e-9);
        assertEquals(0.2, entry.stat(Keys.percent(Keys.MOVE)).value(), 1.0e-9);
        assertFalse(entry.has(Keys.MOVE));
        assertFalse(entry.has(Keys.DPS));
    }

    @Test
    void searchGrammar() {
        Entry strong = judged(sword("antarchy:ultimate_sword", 81));
        strong.tags.add("minecraft:swords");
        Entry weak = judged(sword("minecraft:iron_sword", 6));
        Entry hidden = sword("x:mystery", 6);
        hidden.after.clear();
        hidden.before.clear();
        judged(hidden);
        Set<String> known = Sheet.statKeys(List.of(strong, weak, hidden));
        assertTrue(Query.parse("dps>20", known).test(strong));
        assertFalse(Query.parse("dps>20", known).test(weak));
        assertFalse(Query.parse("dps>-1", known).test(hidden));
        assertTrue(Query.parse("damage=?", known).test(hidden));
        assertFalse(Query.parse("damage=?", known).test(weak));
        assertTrue(Query.parse("damage>=6 damage<=6", known).test(weak));
        assertTrue(Query.parse("@antarchy sword", known).test(strong));
        assertFalse(Query.parse("@antarchy", known).test(weak));
        assertTrue(Query.parse("#swords", known).test(strong));
        assertFalse(Query.parse("-iron", known).test(weak));
        assertTrue(Query.parse("slot:main kind:melee has:nothing", known).test(weak));
        assertTrue(Query.parse("\"iron_sword\"", known).test(weak));
        assertEquals(List.of("nonsense"), Query.parse("nonsense>3", known).problems);
        assertTrue(Query.parse("", known).test(weak));
    }

    @Test
    void unknownAlwaysSortsLast() {
        Entry low = judged(sword("a:low", 2));
        Entry high = judged(sword("a:high", 50));
        Entry unknown = sword("a:unknown", 1);
        unknown.after.clear();
        judged(unknown);
        Entry none = new Entry();
        none.id = "a:none";
        none.kinds.add("armor");
        judged(none);
        for (boolean descending : new boolean[]{true, false}) {
            List<Entry> rows = new ArrayList<>(List.of(unknown, none, low, high));
            rows.sort(Sheet.order(Keys.DAMAGE, descending, new Notes()));
            assertEquals(descending ? high : low, rows.get(0));
            assertEquals(unknown, rows.get(2));
            assertEquals(none, rows.get(3));
        }
        assertEquals("?", Sheet.cell(unknown, Keys.DAMAGE, new Notes()));
        assertEquals("", Sheet.cell(none, Keys.DAMAGE, new Notes()));
    }

    @Test
    void csvTableAndCompare() {
        Entry a = judged(sword("a:a", 6));
        Entry b = judged(sword("a:b", 8));
        a.name = "=cmd";
        String csv = Sheet.csv(List.of(a, b), List.of(Sheet.NAME, Keys.DAMAGE), List.of("Name", "Damage"), new Notes());
        assertEquals("Name,Damage\n'=cmd,6\nb,8\n", csv);
        assertTrue(Sheet.differs(List.of(a, b), Keys.DAMAGE));
        assertFalse(Sheet.differs(List.of(a, b), Keys.SPEED));
        assertEquals(b, Sheet.best(List.of(a, b), Keys.DAMAGE));
        assertNull(Sheet.best(List.of(judged(sword("a:x", 6)), judged(sword("a:y", 6))), Keys.DAMAGE));
        Entry negative = judged(sword("a:n", -3));
        assertTrue(Sheet.csv(List.of(negative), List.of(Keys.DAMAGE), List.of("Damage"), new Notes()).contains("\n-3\n"));
    }

    @Test
    void cappedValuesShowTheCap() {
        Entry entry = sword("a:huge", 10000);
        entry.caps.put(Keys.DAMAGE, 2048.0);
        judged(entry);
        assertEquals(2048.0, entry.stat(Keys.DAMAGE).value(), 1.0e-9);
        assertTrue(entry.stat(Keys.DAMAGE).reasons().contains("capped:10000"));
        assertEquals(Confidence.EXACT, entry.stat(Keys.DAMAGE).confidence());
    }

    @Test
    void fastWeaponsAreLimitedToTwoHitsASecond() {
        Entry entry = sword("a:rapier", 21);
        entry.after.set(1, line(Keys.SPEED, StatLine.Op.ADD, -1.8, "minecraft:base_attack_speed"));
        judged(entry);
        assertEquals(42.0, entry.stat(Keys.DPS).value(), 1.0e-9);
        assertTrue(entry.stat(Keys.DPS).reasons().contains("hit_limit:2.2"));
    }

    @Test
    void factsSayWhatIsKnown() {
        assertTrue(judged(sword("a:plain", 6)).liveMarks.isEmpty());
        Entry bow = new Entry();
        bow.id = "a:bow";
        bow.kinds.add("ranged");
        assertEquals(Set.of(Marks.RANGED_UNREAD), judged(bow).liveMarks);
        Entry silent = new Entry();
        silent.id = "a:silent";
        silent.kinds.add("weapon_guess");
        assertEquals(Set.of(Marks.NO_DAMAGE), judged(silent).liveMarks);
        Entry broken = sword("a:broken", 6);
        broken.failed = true;
        assertEquals(Set.of(Marks.UNREADABLE), judged(broken).liveMarks);
        Entry hook = sword("a:hook", 6);
        hook.marks.add(Marks.HIT);
        assertTrue(Query.parse("has:hit", Set.of()).test(judged(hook)));
        assertFalse(Query.parse("has:nothing", Set.of()).test(hook));
        hook.liveMarks.add(Marks.CHANGED);
        hook.liveMarks.add(Marks.USE);
        assertEquals(List.of(Marks.HIT, Marks.USE), Marks.facts(hook.liveMarks));
    }

    @Test
    void snapshotsRoundTrip(@TempDir Path folder) throws IOException {
        Entry entry = sword("a:plain", 6);
        entry.marks.add(Marks.HIT);
        Snapshot snapshot = new Snapshot();
        snapshot.name = "test";
        snapshot.mods.put("a", "1");
        snapshot.entries.add(entry);
        Path file = folder.resolve("x/test.json");
        snapshot.save(file);
        Snapshot loaded = Snapshot.load(file);
        Entry back = judged(loaded.entries.get(0));
        judged(entry);
        assertEquals(entry.stats, back.stats);
        assertEquals(entry.overall, back.overall);
        Files.writeString(file, "{ not json");
        assertThrows(IOException.class, () -> Snapshot.load(file));
        Files.writeString(file, "{\"format\":99,\"entries\":[]}");
        assertThrows(IOException.class, () -> Snapshot.load(file));
    }

    @Test
    void fingerprintIgnoresOrder() {
        assertEquals("4a73850fde34aad40ff8649b", Snapshot.fingerprint(Map.of("a", "1", "b", "2")));
        assertEquals(Snapshot.fingerprint(Map.of("a", "1", "b", "2")), Snapshot.fingerprint(Map.of("b", "2", "a", "1")));
        assertFalse(Snapshot.fingerprint(Map.of("a", "1")).equals(Snapshot.fingerprint(Map.of("a", "2"))));
    }

    @Test
    void notesSurviveBadOrEmptyFiles() {
        assertFalse(Notes.read("").hidden(sword("a:a", 1)));
        assertFalse(Notes.read("{}").hidden(sword("a:a", 1)));
        assertNull(Notes.read("{\"items\":{\"a:b\":{}}}").weapon(sword("a:b", 1)));
        assertEquals("{\n  \"format\": 1,\n  \"items\": {},\n  \"classes\": {},\n  \"mods\": {}\n}", Notes.read("{\"items\":{\"a:b\":{}}}").write());
    }

    @Test
    void onceLogsOnce() {
        Once once = new Once();
        assertTrue(once.first("a"));
        assertFalse(once.first("a"));
        assertTrue(once.first("b"));
    }
}
