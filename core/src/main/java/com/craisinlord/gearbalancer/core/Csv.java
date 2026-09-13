package com.craisinlord.gearbalancer.core;

import java.math.BigDecimal;
import java.math.RoundingMode;

public final class Csv {
    private Csv() {
    }

    public static String cell(Object value) {
        if (value == null) return "";
        if (value instanceof Double d) return number(d);
        if (value instanceof Float f) return number(f.doubleValue());
        if (value instanceof Number || value instanceof Boolean) return value.toString();
        String text = value.toString();
        if (!text.isEmpty() && "=+-@\t\r".indexOf(text.charAt(0)) >= 0) text = "'" + text;
        if (text.contains(",") || text.contains("\"") || text.contains("\n") || text.contains("\r")) {
            return '"' + text.replace("\"", "\"\"") + '"';
        }
        return text;
    }

    public static String number(double value) {
        if (Double.isNaN(value) || Double.isInfinite(value)) return "";
        BigDecimal rounded = BigDecimal.valueOf(value).setScale(6, RoundingMode.HALF_UP).stripTrailingZeros();
        return rounded.signum() == 0 ? "0" : rounded.toPlainString();
    }
}
