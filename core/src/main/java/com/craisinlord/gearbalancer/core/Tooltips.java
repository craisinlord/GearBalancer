package com.craisinlord.gearbalancer.core;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

public final class Tooltips {
    private Tooltips() {
    }

    public static <T> List<T> apply(List<T> lines, List<Rules.Change> changes, Function<T, String> text, Function<String, T> make) {
        List<T> out = new ArrayList<>(lines);
        for (Rules.Change change : changes) {
            if (!change.isTooltip()) continue;
            switch (change.op()) {
                case "add" -> {
                    int at = change.line() < 0 ? out.size() : Math.max(1, Math.min(out.size(), change.line()));
                    out.add(at, make.apply(change.text()));
                }
                case "replace" -> {
                    for (int index = 1; index < out.size(); index++) if (change.match().matcher(text.apply(out.get(index))).find()) out.set(index, make.apply(change.text()));
                }
                case "remove" -> {
                    for (int index = out.size() - 1; index >= 1; index--) if (change.match().matcher(text.apply(out.get(index))).find()) out.remove(index);
                }
                default -> {
                }
            }
        }
        return out;
    }
}
