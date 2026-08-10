package com.craisinlord.gearbalancer.core;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;

public record Scale(double min, double max, boolean log) {
    public Scale {
        if (log) {
            min = Math.max(min, 1.0e-6);
            max = Math.max(max, min * 1.0001);
        } else if (!(max > min)) max = min + 1;
        else max = Math.max(max, min + Math.max(1.0e-9, Math.ulp(Math.max(Math.abs(min), Math.abs(max))) * 1.0e6));
    }

    public static Scale fit(Collection<Double> values, boolean log) {
        double low = Double.POSITIVE_INFINITY;
        double high = Double.NEGATIVE_INFINITY;
        for (double value : values) {
            if (Double.isNaN(value) || Double.isInfinite(value) || log && value <= 0) continue;
            low = Math.min(low, value);
            high = Math.max(high, value);
        }
        if (low > high) return log ? new Scale(1, 10, true) : new Scale(0, 1, false);
        if (log) {
            if (StatMath.near(low, high)) return new Scale(low / 2, high * 2, true);
            double pad = Math.pow(high / low, 0.05);
            return new Scale(low / pad, high * pad, true);
        }
        if (StatMath.near(low, high)) {
            double half = Math.max(1, Math.abs(low) * 0.5);
            return new Scale(low - half, high + half, false);
        }
        double pad = (high - low) * 0.05;
        return new Scale(low >= 0 && low - pad < 0 ? 0 : low - pad, high + pad, false);
    }

    public double at(double value) {
        if (log) return (Math.log(value) - Math.log(min)) / (Math.log(max) - Math.log(min));
        return (value - min) / (max - min);
    }

    public double value(double at) {
        if (log) return Math.exp(Math.log(min) + at * (Math.log(max) - Math.log(min)));
        return min + at * (max - min);
    }

    public boolean shows(double value) {
        return !Double.isNaN(value) && (!log || value > 0) && value >= min && value <= max;
    }

    public Scale zoom(double at, double factor) {
        double low = -at * factor + at;
        double high = (1 - at) * factor + at;
        return new Scale(value(low), value(high), log);
    }

    public Scale pan(double by) {
        return new Scale(value(by), value(1 + by), log);
    }

    public List<Double> ticks(int most) {
        List<Double> out = new ArrayList<>();
        if (most < 1) return out;
        if (log) {
            int first = (int) Math.floor(Math.log10(min));
            int last = (int) Math.ceil(Math.log10(max));
            int decades = last - first;
            double[] steps = decades * 9 <= most ? new double[] {1, 2, 3, 4, 5, 6, 7, 8, 9} : decades * 3 <= most ? new double[] {1, 2, 5} : decades <= most ? new double[] {1} : new double[0];
            if (steps.length == 0) {
                int skip = (int) Math.ceil(decades / (double) most);
                for (int power = first; power <= last; power += skip) add(out, Math.pow(10, power));
                return out;
            }
            for (int power = first; power <= last; power++) for (double step : steps) add(out, step * Math.pow(10, power));
            if (out.size() < 2) {
                out.clear();
                double step = niceStep(max - min, most);
                for (double value = Math.ceil(min / step) * step; value <= max && value + step != value; value += step) add(out, value);
            }
            return out;
        }
        double step = niceStep(max - min, most);
        for (double value = Math.ceil(min / step) * step; value <= max + step * 1.0e-9 && value + step != value; value += step) add(out, Math.abs(value) < step * 1.0e-9 ? 0 : value);
        return out;
    }

    private void add(List<Double> out, double value) {
        double clean = Double.parseDouble(String.format(Locale.ROOT, "%.6g", value));
        if (shows(clean) || StatMath.near(clean, min) || StatMath.near(clean, max)) out.add(clean);
    }

    static double niceStep(double span, int most) {
        double rough = span / Math.max(1, most);
        double power = Math.pow(10, Math.floor(Math.log10(rough)));
        for (double step : new double[] {1, 2, 5, 10}) if (step * power >= rough) return step * power;
        return 10 * power;
    }
}
