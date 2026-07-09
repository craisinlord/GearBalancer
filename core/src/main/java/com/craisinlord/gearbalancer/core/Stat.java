package com.craisinlord.gearbalancer.core;

import java.util.List;

public record Stat(double value, double raw, Confidence confidence, List<String> reasons) {
    public static final Stat MISSING = new Stat(Double.NaN, Double.NaN, Confidence.UNKNOWN, List.of());

    public static Stat unknown(String reason) {
        return new Stat(Double.NaN, Double.NaN, Confidence.UNKNOWN, List.of(reason));
    }

    public boolean known() {
        return !Double.isNaN(value);
    }
}
