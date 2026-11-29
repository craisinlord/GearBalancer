package com.craisinlord.gearbalancer.client.ui;

import com.craisinlord.gearbalancer.Common;
import com.craisinlord.gearbalancer.Platform;
import com.craisinlord.gearbalancer.core.Csv;
import com.craisinlord.gearbalancer.core.Entry;
import com.craisinlord.gearbalancer.core.Keys;
import com.craisinlord.gearbalancer.core.Marks;
import com.craisinlord.gearbalancer.core.Once;
import com.craisinlord.gearbalancer.core.Sheet;
import com.craisinlord.gearbalancer.core.Stat;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

final class Cells {
    private static final Map<String, Double> SCALES = new ConcurrentHashMap<>();
    private static final Once BROKEN = new Once();
    private static final Set<String> GUESSES = Set.of(Marks.HIT, Marks.BONUS, Marks.ATTACK, Marks.STACK, Marks.VARIES, Marks.PARTLY_UNREAD, Marks.DURABILITY, Marks.RANGED_UNREAD);
    static final List<String> EFFECTS = List.of(Marks.HIT, Marks.BONUS, Marks.ATTACK, Marks.WORN_DIFFERENT, Marks.SWAPS);

    private Cells() {
    }

    static double scale(String column) {
        if (!column.contains(":") || column.endsWith("%") || Sheet.isText(column)) return 0;
        return SCALES.computeIfAbsent(column, key -> {
            try {
                return Platform.get().percentScale(key);
            } catch (RuntimeException broken) {
                if (BROKEN.first(key)) Common.LOGGER.warn("Could not read the percent scale of {}", key, broken);
                return 0.0;
            }
        });
    }

    static double typed(String column) {
        return column.endsWith("%") ? 100 : scale(column);
    }

    static String number(String column, Stat stat) {
        if (!stat.known()) return "?";
        double scale = scale(column);
        if (scale > 0) return Csv.number(Math.round(stat.value() * scale * 100.0) / 100.0) + "%";
        boolean percent = column.endsWith("%");
        double value = percent ? stat.value() * 100 : stat.value();
        if (column.equals(Keys.DPS)) return "~" + Csv.number(value >= 10 ? Math.rint(value) : Math.round(value * 10.0) / 10.0);
        String text = Csv.number(Math.round(value * 100.0) / 100.0);
        if (percent) text = (value >= 0 ? "+" : "") + text + "%";
        return text;
    }

    static List<String> reasons(Stat stat) {
        List<String> out = new ArrayList<>();
        for (String reason : stat.reasons()) {
            int at = reason.indexOf(':');
            if (!guess(at < 0 ? reason : reason.substring(0, at))) out.add(Words.why("reason:" + reason));
        }
        return out;
    }

    static boolean guess(String reason) { return GUESSES.contains(reason); }

    static List<String> effects(Entry entry) {
        List<String> out = new ArrayList<>();
        for (String mark : Marks.facts(entry.liveMarks)) if (EFFECTS.contains(mark)) out.add(mark);
        return out;
    }
}
