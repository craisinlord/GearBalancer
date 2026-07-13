package com.craisinlord.gearbalancer.core;

import com.google.gson.Gson;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

public final class Worn {
    public static final String MATCH = "match";
    public static final String MISMATCH = "mismatch";
    public static final String EXTRA = "extra";
    public static final String GONE = "gone";
    public static final String LACKS = "player_lacks_attribute";
    public static final String ERROR = "error";

    public static final class Row {
        public String slot = "";
        public String attribute = "";
        public double expected;
        public double actual;
        public double before;
        public String result = "";

        public Row() {
        }

        public Row(String slot, String attribute, double expected, double actual, double before, String result) {
            this.slot = slot;
            this.attribute = attribute;
            this.expected = expected;
            this.actual = actual;
            this.before = before;
            this.result = result;
        }
    }

    private static final Gson GSON = new Gson();

    public int format = 1;
    public String fingerprint = "";
    public String created = "";
    public boolean complete;
    public Map<String, List<Row>> items = new TreeMap<>();

    public static Worn read(String json) {
        Worn worn = GSON.fromJson(json, Worn.class);
        if (worn == null) return new Worn();
        if (worn.items == null) worn.items = new TreeMap<>();
        return worn;
    }

    public String write() {
        return GSON.toJson(this);
    }

    public void add(String item, Row row) {
        items.computeIfAbsent(item, k -> new ArrayList<>()).add(row);
    }

    public List<Row> rows(String item) {
        return items.getOrDefault(item, List.of());
    }
}
