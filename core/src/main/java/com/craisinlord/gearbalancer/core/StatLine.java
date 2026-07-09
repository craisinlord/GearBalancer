package com.craisinlord.gearbalancer.core;

public record StatLine(String slot, String attribute, Op op, double amount, String modifierId) {
    public enum Op {
        ADD,
        MULTIPLY_BASE,
        MULTIPLY_TOTAL
    }
}
