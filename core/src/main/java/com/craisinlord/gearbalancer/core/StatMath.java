package com.craisinlord.gearbalancer.core;

import java.util.List;

public final class StatMath {
    private StatMath() {
    }

    public static double total(double base, List<StatLine> lines) {
        double value = base;
        for (StatLine line : lines) {
            if (line.op() == StatLine.Op.ADD) value += line.amount();
        }
        double result = value;
        for (StatLine line : lines) {
            if (line.op() == StatLine.Op.MULTIPLY_BASE) result += value * line.amount();
        }
        for (StatLine line : lines) {
            if (line.op() == StatLine.Op.MULTIPLY_TOTAL) result *= 1 + line.amount();
        }
        return result;
    }

    public static double round(double value) {
        return Math.round(value * 1000.0) / 1000.0;
    }

    public static boolean near(double a, double b) {
        return Math.abs(a - b) <= 1.0e-6 * Math.max(1, Math.max(Math.abs(a), Math.abs(b)));
    }

    public static boolean nearShown(double value, double shown, int decimals) {
        double half = 0.5 * Math.pow(10, -decimals);
        return Math.abs(value - shown) <= half + 1.0e-6 * Math.max(1, Math.abs(value));
    }
}
