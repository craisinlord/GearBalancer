package com.craisinlord.gearbalancer.client.ui;

import com.craisinlord.gearbalancer.core.Entry;
import com.craisinlord.gearbalancer.core.Keys;
import com.craisinlord.gearbalancer.scan.Attrs;
import com.craisinlord.gearbalancer.core.Marks;
import com.craisinlord.gearbalancer.core.Sheet;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.ai.attributes.Attribute;

final class Words {
    private static final Map<String, String> COLUMNS = new HashMap<>();
    private static final Map<String, List<String>> LISTS = new HashMap<>();
    private static Language language;

    private Words() {
    }

    static String t(String key, Object... arguments) {
        String full = "gear_balancer." + key;
        if (arguments.length == 0) {
            String text = Language.getInstance().getOrDefault(full);
            if (text.indexOf('%') < 0) return text;
        }
        return Component.translatable(full, arguments).getString();
    }

    static boolean has(String key) {
        return Language.getInstance().has("gear_balancer." + key);
    }

    private static void fresh() {
        if (language == Language.getInstance()) return;
        language = Language.getInstance();
        COLUMNS.clear();
        LISTS.clear();
    }

    static List<String> all(String prefix, List<String> keys) {
        fresh();
        return LISTS.computeIfAbsent(prefix, ignored -> keys.stream().map(key -> t(prefix + key)).toList());
    }

    static String column(String key) {
        fresh();
        String known = COLUMNS.get(key);
        if (known != null) return known;
        String made = name(key);
        COLUMNS.put(key, made);
        return made;
    }

    private static String name(String key) {
        if (Sheet.isText(key)) return t("column." + key);
        String plain = key.endsWith("%") ? key.substring(0, key.length() - 1) : key;
        String tail = Keys.tail(plain);
        String end = key.endsWith("%") ? " %" : "";
        if (has("stat." + tail)) return t("stat." + tail) + end;
        Identifier id = Attrs.id(plain);
        Attribute attribute = id == null ? null : BuiltInRegistries.ATTRIBUTE.getValue(id);
        if (attribute != null && Language.getInstance().has(attribute.getDescriptionId())) return I18n.get(attribute.getDescriptionId()) + end;
        return pretty(tail) + end;
    }

    static String mark(String mark) {
        return has("mark." + mark) ? t("mark." + mark) : pretty(mark);
    }

    static String facts(Entry entry) {
        List<String> facts = Marks.facts(entry.liveMarks);
        return facts.isEmpty() ? t("mark.nothing") : String.join(", ", facts.stream().map(Words::mark).toList());
    }

    static String kind(String kind) {
        return has("kind." + kind) ? t("kind." + kind) : pretty(kind);
    }

    static String pretty(String path) {
        String value = path.replace('_', ' ').replace('-', ' ').trim();
        return value.isEmpty() ? path : Character.toUpperCase(value.charAt(0)) + value.substring(1).toLowerCase(Locale.ROOT);
    }

    static String why(String step) {
        int at = step.indexOf(':');
        String kind = at < 0 ? step : step.substring(0, at);
        String rest = at < 0 ? "" : step.substring(at + 1);
        if (kind.equals("reason")) {
            int value = rest.indexOf(':');
            String reason = value < 0 ? rest : rest.substring(0, value);
            String text = has("reason." + reason) ? t("reason." + reason) : pretty(reason);
            return value < 0 ? text : text + " " + rest.substring(value + 1);
        }
        return has("why." + kind) ? t("why." + kind, rest) : step;
    }
}
