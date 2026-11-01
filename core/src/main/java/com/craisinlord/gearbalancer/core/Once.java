package com.craisinlord.gearbalancer.core;

import java.util.HashSet;
import java.util.Set;

public final class Once {
    private final Set<String> seen = new HashSet<>();

    public synchronized boolean first(String key) {
        return seen.add(key);
    }

    public synchronized int size() {
        return seen.size();
    }
}
