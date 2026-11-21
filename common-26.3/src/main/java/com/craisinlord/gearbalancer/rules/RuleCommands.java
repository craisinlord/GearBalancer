package com.craisinlord.gearbalancer.rules;

import com.craisinlord.gearbalancer.Common;
import com.craisinlord.gearbalancer.core.Csv;
import com.craisinlord.gearbalancer.core.RuleMath;
import com.craisinlord.gearbalancer.core.Rules;
import com.craisinlord.gearbalancer.sync.Sync;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;

public final class RuleCommands {
    private RuleCommands() {
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("gearbalancer").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                .then(Commands.literal("reload").executes(context -> reload(context.getSource())))
                .then(Commands.literal("check").executes(context -> check(context.getSource())))
                .then(Commands.literal("limits").executes(context -> limits(context.getSource()))
                        .then(Commands.literal("set").then(Commands.argument("group", StringArgumentType.word()).then(Commands.argument("count", IntegerArgumentType.integer(0))
                                .executes(context -> setLimit(context.getSource(), StringArgumentType.getString(context, "group"), IntegerArgumentType.getInteger(context, "count"))))))
                        .then(Commands.literal("reset").then(Commands.argument("group", StringArgumentType.word())
                                .executes(context -> setLimit(context.getSource(), StringArgumentType.getString(context, "group"), 0))))));
    }

    private static int reload(CommandSourceStack source) {
        Sync.reloadSettings();
        RuleEngine.Report report = Sync.reload(source.getServer());
        long errors = report.problems().stream().filter(Rules.Problem::error).count();
        long warnings = report.problems().size() - errors;
        if (report.kept()) source.sendFailure(Component.translatable("gear_balancer.command.reload.kept", errors));
        else if (warnings > 0) source.sendSuccess(() -> Component.translatable("gear_balancer.command.reload.warnings", report.rules(), report.files(), report.items(), warnings), true);
        else source.sendSuccess(() -> Component.translatable("gear_balancer.command.reload.done", report.rules(), report.files(), report.items()), true);
        return report.kept() ? 0 : 1;
    }

    private static int limits(CommandSourceStack source) {
        Map<String, Integer> counts = Removal.counts(source.getServer());
        Map<String, Integer> limits = Removal.limits();
        Set<String> groups = new TreeSet<>(limits.keySet());
        groups.addAll(counts.keySet());
        if (groups.isEmpty()) {
            source.sendSuccess(() -> Component.translatable("gear_balancer.command.limits.none"), false);
            return 0;
        }
        for (String group : groups) {
            Object limit = limits.containsKey(group) ? limits.get(group) : Component.translatable("gear_balancer.command.limits.unset");
            source.sendSuccess(() -> Component.translatable("gear_balancer.command.limits.line", group, counts.getOrDefault(group, 0), limit), false);
        }
        return groups.size();
    }

    private static int setLimit(CommandSourceStack source, String group, int count) {
        Removal.setCount(source.getServer(), group, count);
        source.sendSuccess(() -> Component.translatable("gear_balancer.command.limits.set", group, count), true);
        return 1;
    }

    private static int check(CommandSourceStack source) {
        RuleCheck check = RuleCheck.run();
        List<String> lines = new ArrayList<>();
        lines.add("Gear Balancer rule check");
        lines.add("Items with rules: " + check.items());
        lines.add("");
        lines.add("Problems: " + check.problems().size());
        for (Rules.Problem problem : check.problems()) lines.add("  " + problem);
        lines.add("");
        lines.add("Drift (the value before the rule is not what \"was\" says): " + check.drift().size());
        for (RuleMath.Drift drift : check.drift()) lines.add("  " + drift.rule() + " " + drift.item() + " " + drift.attribute() + ": was " + Csv.number(drift.was()) + ", now " + Csv.number(drift.now()));
        lines.add("");
        lines.add("Changed after Gear Balancer by another mod: " + check.missed().size());
        for (String missed : check.missed()) lines.add("  " + missed);
        Path file = Common.data().resolve("rules-report.txt");
        Common.write(file, String.join("\n", lines) + "\n");
        boolean clean = check.problems().isEmpty() && check.drift().isEmpty() && check.missed().isEmpty();
        Component text = Component.translatable("gear_balancer.command.check", check.problems().size(), check.drift().size(), check.missed().size(), "gear_balancer/rules-report.txt")
                .withStyle(clean ? ChatFormatting.GREEN : ChatFormatting.YELLOW);
        source.sendSuccess(() -> text, false);
        return clean ? 1 : 0;
    }
}
