package com.craisinlord.gearbalancer.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class Links {
    private Links() {
    }

    public static List<String> loop(Map<String, List<String>> graph) {
        Map<String, Integer> state = new HashMap<>();
        for (String start : graph.keySet()) {
            List<String> path = new ArrayList<>();
            List<String> found = visit(start, graph, state, path);
            if (!found.isEmpty()) return found;
        }
        return List.of();
    }

    private static List<String> visit(String node, Map<String, List<String>> graph, Map<String, Integer> state, List<String> path) {
        Integer seen = state.get(node);
        if (seen != null && seen == 2) return List.of();
        if (seen != null && seen == 1) {
            List<String> loop = new ArrayList<>(path.subList(path.indexOf(node), path.size()));
            loop.add(node);
            return loop;
        }
        state.put(node, 1);
        path.add(node);
        for (String next : graph.getOrDefault(node, List.of())) {
            List<String> found = visit(next, graph, state, path);
            if (!found.isEmpty()) return found;
        }
        path.remove(path.size() - 1);
        state.put(node, 2);
        return List.of();
    }

    public static List<String> order(Map<String, List<String>> graph) {
        Set<String> done = new LinkedHashSet<>();
        for (String node : graph.keySet()) place(node, graph, done, new LinkedHashSet<>());
        List<String> out = new ArrayList<>(done);
        Collections.reverse(out);
        return out;
    }

    private static void place(String node, Map<String, List<String>> graph, Set<String> done, Set<String> walking) {
        if (done.contains(node) || !walking.add(node)) return;
        for (String next : graph.getOrDefault(node, List.of())) place(next, graph, done, walking);
        done.add(node);
    }

    public static double value(double source, double factor) {
        return source * factor;
    }
}
