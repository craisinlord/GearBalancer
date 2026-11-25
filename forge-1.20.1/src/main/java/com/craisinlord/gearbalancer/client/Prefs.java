package com.craisinlord.gearbalancer.client;

import com.craisinlord.gearbalancer.Common;
import com.craisinlord.gearbalancer.Platform;
import com.craisinlord.gearbalancer.core.Guns;
import com.craisinlord.gearbalancer.core.Keys;
import com.craisinlord.gearbalancer.core.Sheet;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

public final class Prefs {
    public static final class View {
        public List<String> columns = new ArrayList<>();
        public String sort = Sheet.NAME;
        public boolean descending;
    }

    public static final List<String> TABS = List.of("all", "weapons", "ranged", "armor", "tools", "curios", "mobs");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final int LAYOUT = 2;
    private static Prefs current;

    public static List<String> tabs() {
        return Platform.get().hasCurios() ? TABS : TABS.stream().filter(tab -> !tab.equals("curios")).toList();
    }

    public String tab = "weapons";
    public boolean details = true;
    public boolean showRemoved;
    public boolean showHidden;
    public int zoom;
    public boolean differencesOnly;
    public Map<String, View> views = new TreeMap<>();
    public Set<String> charts = new TreeSet<>();
    public boolean logScale = true;
    public double target;
    public boolean farRings;
    public boolean singlePieces;
    public String rankBy = Keys.DPS;
    public String arrow = "";
    public boolean rankHits;
    public boolean rankMods;
    public boolean rankTier;
    public boolean rankCan;
    public int layout;

    public static Prefs get() {
        if (current == null) current = load();
        return current;
    }

    private static Prefs load() {
        try {
            Prefs prefs = GSON.fromJson(Common.read(Common.config().resolve("ui.json")), Prefs.class);
            if (prefs != null) {
                if (prefs.views == null) prefs.views = new TreeMap<>();
                if (prefs.charts == null) prefs.charts = new TreeSet<>();
                if (prefs.rankBy == null) prefs.rankBy = Keys.DPS;
                if (prefs.arrow == null) prefs.arrow = "";
                if (prefs.tab == null || !tabs().contains(prefs.tab)) prefs.tab = "weapons";
                if (prefs.layout < 1) prefs.views.remove("ranged");
                if (prefs.layout < 2) for (View view : prefs.views.values()) if (view != null && view.columns != null) view.columns.remove(Sheet.MARKS);
                prefs.layout = LAYOUT;
                for (View view : prefs.views.values()) if (view != null && view.columns != null) view.columns.remove("confidence");
                return prefs;
            }
        } catch (RuntimeException broken) {
            Common.LOGGER.warn("ui.json was not valid and was reset", broken);
        }
        Prefs fresh = new Prefs();
        fresh.layout = LAYOUT;
        return fresh;
    }

    public void save() {
        Common.write(Common.config().resolve("ui.json"), GSON.toJson(this));
    }

    public View view() {
        View view = views.get(tab);
        if (view == null || view.columns == null || view.columns.isEmpty()) {
            view = standard(tab);
            views.put(tab, view);
        }
        if (view.sort == null) view.sort = Sheet.NAME;
        return view;
    }

    public static View standard(String tab) {
        View view = new View();
        view.columns = new ArrayList<>(switch (tab) {
            case "weapons" -> List.of(Sheet.NAME, Keys.DAMAGE, Keys.SPEED, Keys.DPS, Keys.DURABILITY, Sheet.MOD);
            case "ranged" -> List.of(Sheet.NAME, Keys.RANGED, Guns.PELLETS, Guns.SHOTS, Keys.DPS, Guns.PEN, Guns.CRIT, Keys.DURABILITY, Sheet.MOD);
            case "armor" -> List.of(Sheet.NAME, Keys.ARMOR, Keys.TOUGHNESS, Keys.KNOCKBACK_RESISTANCE, Keys.DURABILITY, Sheet.SLOT, Sheet.MOD);
            case "tools" -> List.of(Sheet.NAME, Sheet.TIER, Keys.MINE_STONE, Keys.MINE_LOG, Keys.MINE_DIRT, Keys.DURABILITY, Keys.ENCHANT, Sheet.MOD);
            case "curios" -> List.of(Sheet.NAME, Sheet.SLOT, Keys.ARMOR, Keys.HEALTH, Keys.DAMAGE, Sheet.MOD);
            case "mobs" -> List.of(Sheet.NAME, Keys.HEALTH, Keys.DAMAGE, Keys.ARMOR, Keys.TOUGHNESS, Keys.MOVE, Sheet.MOD);
            default -> List.of(Sheet.NAME, Sheet.KIND, Keys.DAMAGE, Keys.ARMOR, Keys.DURABILITY, Sheet.MOD);
        });
        switch (tab) {
            case "weapons" -> {
                view.sort = Keys.DPS;
                view.descending = true;
            }
            case "armor" -> {
                view.sort = Keys.ARMOR;
                view.descending = true;
            }
            case "tools" -> {
                view.sort = Keys.MINE_STONE;
                view.descending = true;
            }
            case "mobs" -> {
                view.sort = Keys.HEALTH;
                view.descending = true;
            }
            default -> {
                view.sort = Sheet.NAME;
                view.descending = false;
            }
        }
        return view;
    }
}
