package com.craisinlord.gearbalancer.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class RulesTest {
    private static final String DAMAGE = Keys.DAMAGE;

    private static Rules read(String... files) {
        Map<String, String> map = new LinkedHashMap<>();
        for (int index = 0; index < files.length; index++) map.put("f" + index + ".json", files[index]);
        return Rules.read(map);
    }

    private static Rules one(String change) {
        Rules rules = Fixtures.rules("{\"id\":\"r\",\"select\":{\"items\":[\"a:sword\"]},\"change\":" + change + "}");
        assertFalse(rules.hasErrors(), rules.problems.toString());
        return rules;
    }

    private static List<StatLine> sword(double damage) {
        List<StatLine> lines = new ArrayList<>();
        lines.add(new StatLine("mainhand", DAMAGE, StatLine.Op.ADD, damage - 1, "minecraft:base_attack_damage"));
        lines.add(new StatLine("mainhand", Keys.SPEED, StatLine.Op.ADD, -2.4, "minecraft:base_attack_speed"));
        return lines;
    }

    private static List<RuleMath.Step> steps(Rules rules) {
        List<RuleMath.Step> out = new ArrayList<>();
        for (Rules.Rule rule : rules.rules) out.addAll(RuleMath.steps(rule));
        return out;
    }

    private static List<StatLine> run(Rules rules, List<StatLine> lines) {
        return RuleMath.apply(lines, steps(rules), Fixtures::base, "", "a:sword", null);
    }

    private static double damage(List<StatLine> lines) {
        return RuleMath.shown(lines, DAMAGE, "mainhand", 1);
    }

    @Test
    void setShownFoldsIntoTheBaseLine() {
        List<StatLine> out = run(one("{\"attribute\":\"" + DAMAGE + "\",\"op\":\"set_shown\",\"value\":105}"), sword(9));
        assertEquals(105, damage(out), 1.0e-9);
        assertEquals(2, out.size());
        assertEquals("minecraft:base_attack_damage", out.get(0).modifierId());
    }

    @Test
    void setShownKeepsMultipliers() {
        List<StatLine> lines = sword(9);
        lines.add(new StatLine("mainhand", DAMAGE, StatLine.Op.MULTIPLY_BASE, 0.5, "x:base"));
        lines.add(new StatLine("mainhand", DAMAGE, StatLine.Op.MULTIPLY_TOTAL, 1, "x:total"));
        List<StatLine> out = run(one("{\"attribute\":\"" + DAMAGE + "\",\"op\":\"set_shown\",\"value\":105}"), lines);
        assertEquals(105, damage(out), 1.0e-9);
        assertEquals(4, out.size());
    }

    @Test
    void scaleShownMatchesJobA() {
        Rules rules = one("{\"attribute\":\"" + DAMAGE + "\",\"slot\":\"mainhand\",\"op\":\"scale_shown\",\"value\":0.8}");
        assertEquals(80, damage(run(rules, sword(100))), 1.0e-9);
        assertEquals(101.36, damage(run(rules, sword(126.7))), 1.0e-9);
        assertEquals(21.36, damage(run(rules, sword(26.7))), 1.0e-9);
    }

    @Test
    void addMultiplyRemoveAndSetRaw() {
        assertEquals(14, damage(run(one("{\"attribute\":\"" + DAMAGE + "\",\"op\":\"add\",\"value\":5}"), sword(9))), 1.0e-9);
        assertEquals(13.5, damage(run(one("{\"attribute\":\"" + DAMAGE + "\",\"op\":\"multiply_base\",\"value\":0.5}"), sword(9))), 1.0e-9);
        assertEquals(18, damage(run(one("{\"attribute\":\"" + DAMAGE + "\",\"op\":\"multiply_total\",\"value\":1}"), sword(9))), 1.0e-9);
        List<StatLine> removed = run(one("{\"attribute\":\"" + DAMAGE + "\",\"op\":\"remove\"}"), sword(9));
        assertEquals(1, removed.size());
        List<StatLine> raw = run(one("{\"attribute\":\"" + DAMAGE + "\",\"op\":\"set_raw\",\"value\":7}"), sword(9));
        assertEquals(8, damage(raw), 1.0e-9);
        assertEquals("minecraft:base_attack_damage", raw.get(raw.size() - 1).modifierId());
    }

    @Test
    void newAttributeGoesToTheItemsSlot() {
        List<StatLine> out = run(one("{\"attribute\":\"minecraft:generic.max_health\",\"op\":\"add\",\"value\":4}"), sword(9));
        StatLine added = out.get(out.size() - 1);
        assertEquals("mainhand", added.slot());
        assertEquals("gear_balancer:r/0/mainhand", added.modifierId());
        List<StatLine> armor = List.of(new StatLine("head", Keys.ARMOR, StatLine.Op.ADD, 3, "minecraft:armor.helmet"));
        List<StatLine> outArmor = RuleMath.apply(armor, steps(one("{\"attribute\":\"minecraft:generic.max_health\",\"op\":\"add\",\"value\":4}")), Fixtures::base, "head", "a:sword", null);
        assertEquals("head", outArmor.get(1).slot());
    }

    @Test
    void laterSetWinsAndPriorityRunsLater() {
        Rules rules = read("{\"rules\":[" +
                "{\"id\":\"late\",\"priority\":5,\"select\":{\"items\":\"a:sword\"},\"change\":{\"attribute\":\"" + DAMAGE + "\",\"op\":\"set_shown\",\"value\":50}}," +
                "{\"id\":\"item\",\"select\":{\"items\":\"a:sword\"},\"change\":{\"attribute\":\"" + DAMAGE + "\",\"op\":\"set_shown\",\"value\":20}}," +
                "{\"id\":\"broad\",\"select\":{\"mod\":\"a\"},\"change\":{\"attribute\":\"" + DAMAGE + "\",\"op\":\"set_shown\",\"value\":10}}]}");
        assertEquals(List.of("broad", "item", "late"), rules.rules.stream().map(Rules.Rule::id).toList());
        assertEquals(50, damage(run(rules, sword(9))), 1.0e-9);
    }

    @Test
    void selectorsAndExcept() {
        Rules rules = read("{\"rules\":[{\"id\":\"x\",\"select\":{\"mod\":\"a\",\"tag\":\"#c:swords\",\"regex\":\"a:.*sword\",\"except\":{\"items\":[\"a:old_sword\"]}},\"change\":{\"field\":\"max_damage\",\"op\":\"multiply\",\"value\":2}}]}");
        Rules.Select select = rules.rules.get(0).select();
        assertTrue(select.test(new Rules.Facts("a:iron_sword", "a", Set.of("c:swords"))));
        assertFalse(select.test(new Rules.Facts("a:old_sword", "a", Set.of("c:swords"))));
        assertFalse(select.test(new Rules.Facts("a:iron_sword", "a", Set.of())));
        assertFalse(select.test(new Rules.Facts("b:iron_sword", "b", Set.of("c:swords"))));
        assertTrue(select.broad());
    }

    @Test
    void driftIsReportedAndTheRuleStillApplies() {
        Rules rules = read("{\"rules\":[{\"id\":\"d\",\"select\":{\"items\":\"a:sword\"},\"change\":{\"attribute\":\"" + DAMAGE + "\",\"op\":\"set_shown\",\"value\":80},\"was\":{\"a:sword\":100}}]}");
        List<RuleMath.Drift> drifts = new ArrayList<>();
        List<StatLine> out = RuleMath.apply(sword(110), steps(rules), Fixtures::base, "", "a:sword", drifts::add);
        assertEquals(1, drifts.size());
        assertEquals(110, drifts.get(0).now(), 1.0e-9);
        assertEquals(80, damage(out), 1.0e-9);
        drifts.clear();
        RuleMath.apply(sword(100), steps(rules), Fixtures::base, "", "a:sword", drifts::add);
        assertTrue(drifts.isEmpty());
    }

    @Test
    void fieldOps() {
        Rules.Change set = new Rules.Change(null, Rules.MAX_DAMAGE, "auto", "set", 500);
        assertEquals(500, RuleMath.field(250, set));
        assertEquals(500, RuleMath.field(250, new Rules.Change(null, Rules.MAX_DAMAGE, "auto", "multiply", 2)));
        assertEquals(260, RuleMath.field(250, new Rules.Change(null, Rules.MAX_DAMAGE, "auto", "offset", 10)));
        assertTrue(Double.isNaN(RuleMath.field(250, new Rules.Change(null, Rules.MAX_DAMAGE, "auto", "remove", 0))));
        Rules fire = one("{\"field\":\"fire_resistant\",\"op\":\"set\",\"value\":true}");
        assertEquals(1, fire.rules.get(0).changes().get(0).value());
    }

    @Test
    void badFilesAreReportedWithLines() {
        Rules broken = read("{\"rules\":[\n{\"id\":\"a\",\n\"select\":{\"items\":\"a:x\"},\n\"change\":{\"attribute\":\"x\",\"op\":\"double\",\"value\":1}}\n]}", "{\"rules\": [ oops");
        assertTrue(broken.hasErrors());
        assertEquals(2, broken.problems.size(), broken.problems.toString());
        assertEquals(2, broken.problems.get(0).line());
        assertTrue(broken.problems.get(0).message().contains("unknown op"));
        assertEquals("f1.json", broken.problems.get(1).file());
        assertTrue(broken.problems.get(1).message().startsWith("Not valid JSON"));
        Rules missing = read("{\"rules\":[{\"select\":{},\"change\":{\"field\":\"max_damage\",\"op\":\"set\",\"value\":1}},{\"select\":{\"items\":\"a:x\"},\"change\":{\"field\":\"max_damage\",\"op\":\"set\"}}]}");
        assertEquals(2, missing.problems.size(), missing.problems.toString());
        Rules warn = read("{\"rules\":[],\"extra\":1}");
        assertFalse(warn.hasErrors());
        assertEquals(1, warn.problems.size());
    }

    @Test
    void newerFormatIsRefused() {
        assertTrue(read("{\"format\":2,\"rules\":[]}").hasErrors());
    }

    @Test
    void dependsOnAndConvert() {
        List<StatLine> depends = run(one("{\"attribute\":\"minecraft:generic.max_health\",\"op\":\"depends_on\",\"from\":\"" + DAMAGE + "\",\"value\":0.5}"), sword(9));
        assertEquals(4, RuleMath.shown(depends, "minecraft:generic.max_health", "mainhand", 0), 1.0e-9);
        assertEquals(9, damage(depends), 1.0e-9);
        List<StatLine> convert = run(one("{\"attribute\":\"" + DAMAGE + "\",\"op\":\"convert\",\"to\":\"minecraft:generic.armor\",\"value\":2}"), sword(9));
        assertEquals(1, damage(convert), 1.0e-9);
        assertEquals(16, RuleMath.shown(convert, Keys.ARMOR, "mainhand", 0), 1.0e-9);
        Rules missing = read("{\"rules\":[{\"select\":{\"items\":\"a:x\"},\"change\":{\"attribute\":\"a:b\",\"op\":\"convert\"}}]}");
        assertTrue(missing.hasErrors());
    }

    @Test
    void tooltipChanges() {
        Rules rules = read("{\"rules\":[{\"select\":{\"items\":\"a:x\"},\"change\":["
                + "{\"field\":\"tooltip\",\"op\":\"add\",\"text\":\"Last\"},"
                + "{\"field\":\"tooltip\",\"op\":\"add\",\"text\":\"First\",\"line\":1},"
                + "{\"field\":\"tooltip\",\"op\":\"replace\",\"match\":\"^Old\",\"text\":\"New\"},"
                + "{\"field\":\"tooltip\",\"op\":\"remove\",\"match\":\"secret\"}]}]}");
        assertFalse(rules.hasErrors(), rules.problems.toString());
        List<String> out = Tooltips.apply(List.of("Name", "Old line", "a secret", "Name again"), rules.rules.get(0).changes(), text -> text, text -> text);
        assertEquals(List.of("Name", "First", "New", "Name again", "Last"), out);
        assertTrue(read("{\"rules\":[{\"select\":{\"items\":\"a:x\"},\"change\":{\"field\":\"tooltip\",\"op\":\"remove\"}}]}").hasErrors());
    }

    @Test
    void foodChangesParse() {
        Rules rules = read("{\"rules\":[{\"select\":{\"kind\":\"food\"},\"change\":["
                + "{\"field\":\"food.nutrition\",\"op\":\"multiply\",\"value\":2},"
                + "{\"field\":\"food.effect\",\"op\":\"add\",\"effect\":\"minecraft:regeneration\",\"duration\":100,\"value\":0.5},"
                + "{\"field\":\"food.leftover\",\"op\":\"set\",\"item\":\"minecraft:bowl\"}]}]}");
        assertFalse(rules.hasErrors(), rules.problems.toString());
        Rules.Change effect = rules.rules.get(0).changes().get(1);
        assertEquals("minecraft:regeneration", effect.target());
        assertEquals(100, effect.duration());
        assertEquals(0.5, effect.value());
        assertTrue(read("{\"rules\":[{\"select\":{\"kind\":\"food\"},\"change\":{\"field\":\"food.effect\",\"op\":\"add\",\"effect\":\"a:b\"}}]}").hasErrors());
        assertTrue(read("{\"rules\":[{\"select\":{\"kind\":\"snack\"},\"change\":{\"field\":\"food\",\"op\":\"remove\"}}]}").hasErrors());
    }

    @Test
    void kindComponentAndStackSelectors() {
        Rules rules = read("{\"rules\":[{\"select\":{\"kind\":[\"melee\",\"tool\"],\"component\":\"minecraft:max_damage\",\"enchanted\":true},\"change\":{\"attribute\":\"" + DAMAGE + "\",\"op\":\"add\",\"value\":1}}]}");
        Rules.Select select = rules.rules.get(0).select();
        Rules.Facts sword = new Rules.Facts("a:s", "a", Set.of(), Set.of("melee"), Set.of("minecraft:max_damage"));
        assertTrue(select.test(sword));
        assertFalse(select.test(new Rules.Facts("a:s", "a", Set.of(), Set.of("armor"), Set.of("minecraft:max_damage"))));
        assertFalse(select.test(new Rules.Facts("a:s", "a", Set.of(), Set.of("melee"), Set.of())));
        assertTrue(select.needsStack());
        assertTrue(select.testStack(Set.of(), true));
        assertFalse(select.testStack(Set.of(), false));
    }

    @Test
    void mobRulesParseAndMatch() {
        Rules rules = read("{\"rules\":[{\"id\":\"z\",\"select\":{\"entity\":\"minecraft:zombie\"},\"change\":[{\"attribute\":\"minecraft:generic.max_health\",\"op\":\"scale_base\",\"value\":2.5},"
                + "{\"attribute\":\"" + DAMAGE + "\",\"op\":\"add\",\"value\":3}]},"
                + "{\"id\":\"c\",\"select\":{\"entity\":\"minecraft:creeper\"},\"change\":{\"field\":\"explosion_power\",\"op\":\"multiply\",\"value\":2}},"
                + "{\"id\":\"h\",\"select\":{\"hostile\":true,\"mod\":\"minecraft\",\"entity\":\"*\"},\"change\":{\"attribute\":\"minecraft:generic.armor\",\"op\":\"offset_base\",\"value\":2}}]}");
        assertFalse(rules.hasErrors(), rules.problems.toString());
        Rules.MobFacts zombie = new Rules.MobFacts("minecraft:zombie", "minecraft", Set.of(), "monster", true);
        Rules.MobFacts cow = new Rules.MobFacts("minecraft:cow", "minecraft", Set.of(), "creature", false);
        List<RuleMath.Step> steps = MobMath.steps(rules.rules, zombie);
        assertEquals(3, steps.size());
        assertEquals(0, MobMath.steps(rules.rules, cow).size());
        MobMath.Result result = MobMath.apply(Map.of("minecraft:generic.max_health", 20.0, "minecraft:generic.armor", 2.0), null, steps);
        assertEquals(50, result.bases().get("minecraft:generic.max_health"), 1.0e-9);
        assertEquals(4, result.bases().get("minecraft:generic.armor"), 1.0e-9);
        assertEquals(1, result.modifiers().size());
        MobMath.Result creeper = MobMath.apply(Map.of(), 3.0, MobMath.steps(rules.rules, new Rules.MobFacts("minecraft:creeper", "minecraft", Set.of(), "monster", true)));
        assertEquals(6, creeper.explosion(), 1.0e-9);
        assertFalse(rules.rules.get(0).select().test(new Rules.Facts("minecraft:zombie", "minecraft", Set.of())));
    }

    @Test
    void mobAndItemSelectorsDoNotMix() {
        assertTrue(read("{\"rules\":[{\"select\":{\"entity\":\"a:b\",\"items\":\"a:c\"},\"change\":{\"attribute\":\"a:d\",\"op\":\"add\",\"value\":1}}]}").hasErrors());
        assertTrue(read("{\"rules\":[{\"select\":{\"entity\":\"a:b\"},\"change\":{\"attribute\":\"a:d\",\"op\":\"set_shown\",\"value\":1}}]}").hasErrors());
        assertTrue(read("{\"rules\":[{\"select\":{\"items\":\"a:b\"},\"change\":{\"field\":\"explosion_power\",\"op\":\"set\",\"value\":1}}]}").hasErrors());
    }

    @Test
    void healthKeepsItsShare() {
        assertEquals(25, MobMath.keepShare(10, 20, 50), 1.0e-9);
        assertEquals(50, MobMath.keepShare(20, 20, 50), 1.0e-9);
        assertEquals(4, MobMath.keepShare(20, 20, 4), 1.0e-9);
    }

    @Test
    void aLoopOfThreeLinksIsRefused() {
        Rules rules = read("{\"rules\":[{\"id\":\"l\",\"select\":{\"entity\":\"*\"},\"change\":["
                + "{\"attribute\":\"a:b\",\"op\":\"inject\",\"from\":\"a:a\"},"
                + "{\"attribute\":\"a:c\",\"op\":\"copy\",\"from\":\"a:b\",\"source\":\"base\"},"
                + "{\"attribute\":\"a:a\",\"op\":\"inject\",\"from\":\"a:c\",\"value\":0.5}]}]}");
        assertTrue(rules.hasErrors());
        Rules.Problem loop = rules.problems.stream().filter(Rules.Problem::error).findFirst().orElseThrow();
        assertTrue(loop.message().contains("a:a > a:b > a:c > a:a"), loop.message());
        Rules fine = read("{\"rules\":[{\"id\":\"l\",\"select\":{\"entity\":\"*\"},\"change\":[{\"attribute\":\"a:b\",\"op\":\"inject\",\"from\":\"a:a\"},{\"attribute\":\"a:c\",\"op\":\"copy\",\"from\":\"a:b\"}]}]}");
        assertFalse(fine.hasErrors(), fine.problems.toString());
        assertTrue(read("{\"rules\":[{\"select\":{\"entity\":\"*\"},\"change\":{\"attribute\":\"a:b\",\"op\":\"inject\",\"from\":\"a:a\",\"source\":\"middle\"}}]}").hasErrors());
        assertEquals(List.of("a:a", "a:b", "a:c"), Links.order(Map.of("a:a", List.of("a:b"), "a:b", List.of("a:c"))));
    }
    @Test
    void scaleShownLeavesAnItemWithoutTheAttributeAlone() {
        Rules rules = one("{\"attribute\":\"" + DAMAGE + "\",\"op\":\"scale_shown\",\"value\":2}");
        assertTrue(run(rules, new ArrayList<>()).isEmpty());
        assertEquals(12, damage(run(rules, sword(6))), 1.0e-9);
        Rules set = one("{\"attribute\":\"" + DAMAGE + "\",\"slot\":\"mainhand\",\"op\":\"set_shown\",\"value\":4}");
        assertEquals(4, damage(run(set, new ArrayList<>())), 1.0e-9);
    }
    private static final String POWER = "irons_spellbooks:spell_power";

    private static double sum(List<StatLine> lines, StatLine.Op op) {
        double out = 0;
        for (StatLine line : lines) if (line.attribute().equals(POWER) && line.op() == op) out += line.amount();
        return out;
    }

    @Test
    void operationWorksOnThatOperationsLines() {
        List<StatLine> staff = new ArrayList<>(sword(5));
        staff.add(new StatLine("mainhand", POWER, StatLine.Op.MULTIPLY_BASE, 0.1, "irons:staff_power"));
        List<StatLine> set = run(one("{\"attribute\":\"" + POWER + "\",\"op\":\"set_shown\",\"operation\":\"add_multiplied_base\",\"value\":0.25}"), staff);
        assertEquals(0.25, sum(set, StatLine.Op.MULTIPLY_BASE), 1.0e-9);
        assertEquals(1, set.stream().filter(line -> line.attribute().equals(POWER)).count());
        assertEquals("irons:staff_power", set.stream().filter(line -> line.attribute().equals(POWER)).findFirst().orElseThrow().modifierId());
        assertEquals(0.2, sum(run(one("{\"attribute\":\"" + POWER + "\",\"op\":\"scale_shown\",\"operation\":\"multiply_base\",\"value\":2}"), staff), StatLine.Op.MULTIPLY_BASE), 1.0e-9);
        List<StatLine> total = run(one("{\"attribute\":\"" + POWER + "\",\"op\":\"add\",\"operation\":\"add_multiplied_total\",\"value\":0.5}"), staff);
        assertEquals(0.5, sum(total, StatLine.Op.MULTIPLY_TOTAL), 1.0e-9);
        assertEquals(0.1, sum(total, StatLine.Op.MULTIPLY_BASE), 1.0e-9);
        assertTrue(run(one("{\"attribute\":\"" + POWER + "\",\"op\":\"scale_shown\",\"operation\":\"add_multiplied_total\",\"value\":2}"), staff).stream()
                .noneMatch(line -> line.op() == StatLine.Op.MULTIPLY_TOTAL));
        List<StatLine> armor = List.of(new StatLine("chest", Keys.ARMOR, StatLine.Op.ADD, 6, "minecraft:armor.chestplate"));
        List<StatLine> multiplied = RuleMath.apply(armor, steps(one("{\"attribute\":\"" + Keys.ARMOR + "\",\"op\":\"set_shown\",\"operation\":\"add_multiplied_total\",\"value\":0.1}")),
                Fixtures::base, "chest", "a:sword", null);
        assertEquals(2, multiplied.size());
        assertEquals(6, multiplied.get(0).amount(), 1.0e-9);
        assertEquals(StatLine.Op.MULTIPLY_TOTAL, multiplied.get(1).op());
    }

    @Test
    void ownModifierIdGetsItsOwnLine() {
        List<StatLine> added = run(one("{\"attribute\":\"" + DAMAGE + "\",\"op\":\"add\",\"modifier_id\":\"mypack:bonus\",\"value\":2}"), sword(9));
        assertEquals(3, added.size());
        assertEquals("mypack:bonus", added.get(2).modifierId());
        assertEquals(2, added.get(2).amount(), 1.0e-9);
        assertEquals(11, damage(added), 1.0e-9);
        List<StatLine> bare = run(one("{\"attribute\":\"" + DAMAGE + "\",\"op\":\"add\",\"modifier_id\":\"bonus\",\"value\":2}"), sword(9));
        assertEquals("minecraft:bonus", bare.get(2).modifierId());
        List<StatLine> twice = new ArrayList<>(added);
        List<StatLine> set = run(one("{\"attribute\":\"" + DAMAGE + "\",\"op\":\"set_shown\",\"modifier_id\":\"mypack:bonus\",\"value\":15}"), twice);
        assertEquals(15, damage(set), 1.0e-9);
        assertEquals(8, set.get(0).amount(), 1.0e-9);
        List<StatLine> gone = run(one("{\"attribute\":\"" + DAMAGE + "\",\"op\":\"remove\",\"modifier_id\":\"mypack:bonus\"}"), added);
        assertEquals(9, damage(gone), 1.0e-9);
    }

    @Test
    void oneRuleOnSeveralSlotsMakesSeparateIds() {
        Rules rules = Fixtures.rules("{\"id\":\"luck\",\"select\":{\"items\":[\"a:helmet\",\"a:boots\"]},\"change\":{\"attribute\":\"minecraft:generic.luck\",\"op\":\"add\",\"value\":1}}");
        String head = RuleMath.apply(List.of(new StatLine("head", Keys.ARMOR, StatLine.Op.ADD, 2, "minecraft:armor.helmet")), steps(rules), Fixtures::base, "head", "a:helmet", null).get(1).modifierId();
        String feet = RuleMath.apply(List.of(new StatLine("feet", Keys.ARMOR, StatLine.Op.ADD, 1, "minecraft:armor.boots")), steps(rules), Fixtures::base, "feet", "a:boots", null).get(1).modifierId();
        assertFalse(head.equals(feet), head);
    }

    @Test
    void badOperationsAndIdsAreRefused() {
        assertTrue(Fixtures.rules("{\"id\":\"r\",\"select\":{\"items\":[\"a:sword\"]},\"change\":{\"attribute\":\"" + DAMAGE + "\",\"op\":\"add\",\"operation\":\"double\",\"value\":1}}").hasErrors());
        assertTrue(Fixtures.rules("{\"id\":\"r\",\"select\":{\"items\":[\"a:sword\"]},\"change\":{\"attribute\":\"" + DAMAGE + "\",\"op\":\"remove\",\"operation\":\"add_multiplied_base\"}}").hasErrors());
        assertTrue(Fixtures.rules("{\"id\":\"r\",\"select\":{\"items\":[\"a:sword\"]},\"change\":{\"attribute\":\"" + DAMAGE + "\",\"op\":\"add\",\"modifier_id\":\"Bad Id\",\"value\":1}}").hasErrors());
        assertTrue(Fixtures.rules("{\"id\":\"r\",\"select\":{\"items\":[\"a:sword\"]},\"change\":{\"field\":\"max_damage\",\"op\":\"set\",\"operation\":\"add_value\",\"value\":1}}").hasErrors());
        assertTrue(Fixtures.rules("{\"id\":\"r\",\"select\":{\"entity\":[\"minecraft:zombie\"]},\"change\":{\"attribute\":\"" + DAMAGE + "\",\"op\":\"add\",\"modifier_id\":\"a:b\",\"value\":1}}").hasErrors());
    }

    @Test
    void draftWritesOperationAndIdThatReadBack() {
        String text = Draft.text(List.of(Draft.attributeRule("d", List.of("a:sword"), POWER, "mainhand", "set_shown", 0.2, null, StatLine.Op.MULTIPLY_BASE, "mypack:power")));
        Rules rules = Rules.read(Map.of(Draft.FILE, text));
        assertFalse(rules.hasErrors(), rules.problems.toString());
        Rules.Change change = rules.rules.get(0).changes().get(0);
        assertEquals(StatLine.Op.MULTIPLY_BASE, change.operation());
        assertEquals("mypack:power", change.modifier());
    }
}
