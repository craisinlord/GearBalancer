package com.craisinlord.gearbalancer.rules;

import com.craisinlord.gearbalancer.Platform;
import com.craisinlord.gearbalancer.core.Csv;
import com.craisinlord.gearbalancer.core.RuleMath;
import com.craisinlord.gearbalancer.core.Rules;
import com.craisinlord.gearbalancer.core.StatLine;
import com.craisinlord.gearbalancer.core.StatMath;
import com.craisinlord.gearbalancer.scan.Reader;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

public record RuleCheck(List<RuleMath.Drift> drift, List<String> missed, List<Rules.Problem> problems, int items) {
    public static RuleCheck run() {
        RuleEngine.Compiled compiled = RuleEngine.current();
        List<RuleMath.Drift> drift = new ArrayList<>();
        List<String> missed = new ArrayList<>();
        for (Map.Entry<Item, List<RuleMath.Step>> each : compiled.attributes().entrySet()) {
            Item item = each.getKey();
            String id = compiled.ids().get(item);
            try {
                ItemStack stack = new ItemStack(item);
                List<StatLine> lines = Reader.lines(RuleEngine.withoutRules(() -> Platform.get().finalModifiers(stack)));
                RuleMath.apply(lines, each.getValue(), RuleEngine::base, RuleEngine.worn(item), id, drift::add);
                List<StatLine> real = new ArrayList<>();
                List<StatLine> ours = RuleEngine.watch(() -> real.addAll(Reader.lines(Platform.get().finalModifiers(stack))));
                if (ours == null) {
                    missed.add(id + ": Gear Balancer did not run for this item");
                    continue;
                }
                Set<String> attributes = new HashSet<>();
                for (RuleMath.Step step : each.getValue()) attributes.add(step.change().attribute());
                for (String attribute : attributes) {
                    String slot = RuleMath.slotFor(ours, attribute, "auto", RuleEngine.worn(item));
                    double wanted = RuleMath.shown(ours, attribute, slot, RuleEngine.base(attribute));
                    double got = RuleMath.shown(real, attribute, slot, RuleEngine.base(attribute));
                    if (!StatMath.near(wanted, got)) missed.add(id + " " + attribute + ": Gear Balancer set " + Csv.number(wanted) + ", another mod changed it to " + Csv.number(got) + " afterwards");
                }
            } catch (RuntimeException broken) {
                missed.add(id + ": could not be checked: " + broken.getMessage());
            }
        }
        return new RuleCheck(drift, missed, compiled.problems(), compiled.ids().size());
    }
}
