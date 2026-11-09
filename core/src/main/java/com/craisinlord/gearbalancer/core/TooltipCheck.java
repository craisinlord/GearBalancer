package com.craisinlord.gearbalancer.core;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class TooltipCheck {
    private static final Pattern NUMBER = Pattern.compile("([+-]?)\\s*(\\d{1,3}(?:,\\d{3})+(?:\\.\\d+)?|\\d+(?:\\.\\d+)?)\\s*(%?)");

    private TooltipCheck() {
    }

    public record Found(double value, int decimals, boolean percent) {
    }

    public enum Result {
        MATCH,
        MISMATCH,
        NO_LINE
    }

    public static List<Found> numbers(String line) {
        List<Found> found = new ArrayList<>();
        Matcher matcher = NUMBER.matcher(line);
        while (matcher.find()) {
            String text = matcher.group(2).replace(",", "");
            int dot = text.indexOf('.');
            double value = Double.parseDouble(text);
            if (matcher.group(1).equals("-")) value = -value;
            found.add(new Found(value, dot < 0 ? 0 : text.length() - dot - 1, !matcher.group(3).isEmpty()));
        }
        return found;
    }

    public static Result check(List<String> lines, String attributeName, double... accepted) {
        boolean any = false;
        for (String line : lines) {
            if (!line.contains(attributeName)) continue;
            for (Found found : numbers(line)) {
                any = true;
                int decimals = Math.max(found.decimals(), 2);
                for (double value : accepted) {
                    if (StatMath.nearShown(found.percent() ? value * 100 : value, found.value(), decimals)) return Result.MATCH;
                }
            }
        }
        return any ? Result.MISMATCH : Result.NO_LINE;
    }
}
