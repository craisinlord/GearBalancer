package com.craisinlord.gearbalancer.core;

public enum Confidence {
    EXACT,
    PARTIAL,
    UNKNOWN;

    public Confidence worse(Confidence other) {
        return ordinal() >= other.ordinal() ? this : other;
    }
}
