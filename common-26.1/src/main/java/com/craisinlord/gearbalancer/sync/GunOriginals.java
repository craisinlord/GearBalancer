package com.craisinlord.gearbalancer.sync;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import com.google.gson.reflect.TypeToken;
import java.util.Map;

public final class GunOriginals {
    private static final Gson GSON = new Gson();
    private static volatile Map<String, Map<String, Double>> remote = Map.of();

    private GunOriginals() {
    }

    public static String write(Map<String, Map<String, Double>> guns) {
        return GSON.toJson(guns);
    }

    public static Map<String, Map<String, Double>> read(String json) {
        try {
            Map<String, Map<String, Double>> out = GSON.fromJson(json, new TypeToken<Map<String, Map<String, Double>>>() { }.getType());
            return out == null ? Map.of() : Map.copyOf(out);
        } catch (JsonParseException broken) {
            return Map.of();
        }
    }

    public static void received(String json) {
        remote = read(json);
    }

    public static Map<String, Double> remote(String id) {
        return remote.get(id);
    }

    public static void clear() {
        remote = Map.of();
    }
}
